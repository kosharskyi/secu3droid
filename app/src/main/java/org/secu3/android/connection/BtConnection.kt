/*
 *    SecuDroid  - An open source, free manager for SECU-3 engine control unit
 *    Copyright (C) 2026 Vitalii O. Kosharskyi. Ukraine, Kyiv
 *
 *    SECU-3  - An open source, free engine control unit
 *    Copyright (C) 2007-2026 Alexey A. Shabelnikov. Ukraine, Kyiv
 *
 *    This program is free software: you can redistribute it and/or modify
 *    it under the terms of the GNU General Public License as published by
 *    the Free Software Foundation, either version 3 of the License, or
 *    (at your option) any later version.
 *
 *    This program is distributed in the hope that it will be useful,
 *    but WITHOUT ANY WARRANTY; without even the implied warranty of
 *    MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 *    GNU General Public License for more details.
 *
 *    You should have received a copy of the GNU General Public License
 *    along with this program.  If not, see <http://www.gnu.org/licenses/>.
 *
 *    contacts:
 *                    http://secu-3.org
 *                    email: vetalkosharskiy@gmail.com
 */
package org.secu3.android.connection

import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothSocket
import android.util.Log
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import org.secu3.android.models.RawPacket
import org.secu3.android.utils.prefs.UserPrefs
import java.io.IOException
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/** Only a watchdog retry retains the original connected time across socket opens. */
internal data class BluetoothLiveness(
    val openedAt: Long,
    val connectedSince: Long = openedAt,
    val lastFrameAt: Long? = null,
    val retrying: Boolean = false,
) {
    fun remainingMillis(now: Long) = 6_000L - (now - (lastFrameAt ?: openedAt))
}

/** Open, frame acceptance and loss share the transport's lock with expiry. */
internal class BluetoothWatchdog(
    private val connectionLock: Any,
    private val nowMillis: () -> Long = { System.nanoTime() / 1_000_000L },
) {
    private val status = MutableStateFlow<BluetoothLiveness?>(null)
    val liveness = status.asStateFlow()

    fun opened() {
        val now = nowMillis()
        status.value = BluetoothLiveness(now, status.value?.connectedSince ?: now)
    }

    fun clear() {
        status.value = null
    }

    fun received(): Boolean {
        val now = nowMillis()
        val active = status.value ?: return false
        if (active.retrying || active.remainingMillis(now) <= 0) return false
        status.value = active.copy(lastFrameAt = now)
        return true
    }

    suspend fun watch(isCurrent: () -> Boolean, invalidate: () -> Unit, close: () -> Unit) {
        while (true) {
            val remaining = synchronized(connectionLock) {
                if (!isCurrent()) return
                val active = status.value ?: return
                val wait = active.remainingMillis(nowMillis())
                if (wait <= 0) {
                    status.value = active.copy(retrying = true)
                    invalidate()
                }
                wait
            }
            if (remaining <= 0) {
                close()
                return
            }
            delay(remaining)
        }
    }
}

@Singleton
class BtConnection @Inject constructor(
    private val prefs: UserPrefs,
    bluetoothManager: BluetoothManager,
) : Connection<BluetoothSocket>() {
    private val watchdog = BluetoothWatchdog(connectionLock)
    internal val bluetoothLiveness = watchdog.liveness

    override fun stopConnection() = synchronized(connectionLock) {
        watchdog.clear()
        super.stopConnection()
    }

    private fun clearLiveness(job: Job) = synchronized(connectionLock) {
        if (isCurrent(job)) watchdog.clear()
    }

    internal fun stopIfPending(): Boolean = synchronized(connectionLock) {
        if (currentConnectionState == Connected) return false
        stopConnection()
        true
    }

    private val bluetoothAdapter: BluetoothAdapter? = bluetoothManager.adapter
    init { observePacketCalibration(prefs) }

    suspend fun startConnection(expectedAddress: String? = null) {
        val prepared = CompletableDeferred<Unit>()
        val owner = launchConnection { job ->
            try {
                val settings = prefs.settings.first()
                currentCoroutineContext().ensureActive()
                if (!isCurrent(job)) return@launchConnection
                val address = BluetoothDeviceAddress.normalize(settings.bluetoothDeviceAddress)
                if (address == null || (expectedAddress != null && address != expectedAddress) ||
                    runCatching { bluetoothAdapter?.isEnabled != true }.getOrDefault(true)) {
                    finishAttempt(job, Disconnected, ConnectionEvent.End.STOPPED)
                    prepared.complete(Unit)
                    return@launchConnection
                }
                prepared.complete(Unit)
                runConnection(job, address, automatic = expectedAddress != null)
            } catch (failure: IOException) {
                currentCoroutineContext().ensureActive()
                finishAttempt(job, ConnectionFailed(failure), ConnectionEvent.End.STOPPED)
                prepared.completeExceptionally(failure)
            } finally {
                synchronized(connectionLock) {
                    if (connectionJob === job) watchdog.clear()
                }
                if (!prepared.isCompleted) prepared.cancel()
            }
        }
        try { prepared.await() } catch (cancelled: CancellationException) {
            synchronized(connectionLock) { if (connectionJob === owner) stopConnection() }
            throw cancelled
        }
    }

    private suspend fun runConnection(job: Job, address: String, automatic: Boolean) {
        var attempts = 0
        var established = false
        while (isCurrent(job)) {
            if (automatic) {
                val settings = try {
                    prefs.settings.first()
                } catch (failure: IOException) {
                    currentCoroutineContext().ensureActive()
                    if (!isCurrent(job)) return
                    clearLiveness(job)
                    publishState(job, ConnectionFailed(failure))
                    delay(RETRY_DELAY_MS)
                    continue
                }
                if (!BluetoothDeviceAddress.matches(address, settings.bluetoothDeviceAddress) ||
                    (!established && !settings.isAutoConnectEnabled)
                ) {
                    finishAttempt(job, Disconnected, ConnectionEvent.End.STOPPED)
                    return
                }
            }
            publishState(job, if (established) Reconnecting else Connecting)
            attempts++
            if (attempts > 1 && !established) publishState(job, ConnectionAttempt(attempts))
            val socket = try { connectToDevice(job, address) } catch (failure: IOException) {
                currentCoroutineContext().ensureActive()
                if (!isCurrent(job)) return
                clearLiveness(job)
                finishAttempt(job, ConnectionFailed(failure))
                if (!awaitRetry(prefs, automatic, attempts)) {
                    publishState(job, Disconnected)
                    finishAttempt(job, ConnectionTimeout, ConnectionEvent.End.STOPPED)
                    return
                }
                continue
            }
            synchronized(connectionLock) {
                if (!isCurrent(job)) return
                watchdog.opened()
                requestFirmware()
                publishState(job, Connected)
            }
            established = true
            try {
                readSocket(job, socket)
                if (isCurrent(job)) throw IOException("Bluetooth socket closed")
            } catch (failure: IOException) {
                currentCoroutineContext().ensureActive()
                if (!isCurrent(job)) return
                if (currentConnectionState == Connected) {
                    clearLiveness(job)
                    finishAttempt(job, Reconnecting, ConnectionEvent.End.RETRYING)
                }
                attempts = 0
            }
        }
    }

    private fun connectToDevice(job: Job, address: String): BluetoothSocket {
        var socket: BluetoothSocket? = null
        try {
            if (!isCurrent(job)) throw IOException("Bluetooth connection was stopped")
            val device = bluetoothAdapter?.bondedDevices?.let {
                BluetoothDeviceAddress.find(address, it) { device -> device.address }
            }
                ?: throw IOException("Paired device address is unavailable")

            val newSocket = device.createRfcommSocketToServiceRecord(UUID.fromString("00001101-0000-1000-8000-00805F9B34FB"))
            socket = newSocket
            val installed = synchronized(connectionLock) {
                connectionJob === job && installEndpoint(newSocket)
            }
            if (!installed) throw IOException("Bluetooth connection is no longer current")
            bluetoothAdapter.cancelDiscovery()
            newSocket.connect()
            if (!isCurrentEndpoint(newSocket) || !isCurrent(job)) throw IOException("Bluetooth connection was stopped while connecting")
            return newSocket
        } catch (e: SecurityException) {
            socket?.let(::discardEndpoint)
            throw IOException("Missing Bluetooth permission", e)
        } catch (e: IOException) {
            socket?.let(::discardEndpoint)
            throw e
        }
    }

    private suspend fun readSocket(job: Job, socket: BluetoothSocket) {
        val timer = scope.launch {
            watchdog.watch(
                isCurrent = { isCurrent(job) && isCurrentEndpoint(socket) },
                invalidate = { invalidateAttempt(job, Reconnecting, ConnectionEvent.End.RETRYING) },
                close = { closeEndpoint(socket) },
            )
        }
        try {
            readFrames(job, socket)
        } finally {
            timer.cancelAndJoin()
        }
    }

    private suspend fun readFrames(job: Job, socket: BluetoothSocket) {
        if (!isCurrentEndpoint(socket) || !isCurrent(job)) return
        val receiver = PacketReceiver()
        val input = socket.inputStream.buffered()
        while (isCurrentEndpoint(socket) && isCurrent(job)) {
            val packet = receiver.readNext(input)
            currentCoroutineContext().ensureActive()
            synchronized(connectionLock) {
                if (!isCurrentEndpoint(socket) || !isCurrent(job)) return
                if (watchdog.received()) enqueuePacket(RawPacket(packet))
            }
        }
    }

    override fun isEndpointOpen(endpoint: BluetoothSocket): Boolean = endpoint.isConnected

    override fun writeEndpoint(endpoint: BluetoothSocket, bytes: ByteArray) {
        endpoint.outputStream.write(bytes)
    }

    override fun closeEndpoint(endpoint: BluetoothSocket) {
        try {
            endpoint.close()
        } catch (failure: IOException) {
            Log.e(javaClass.simpleName, "Error while closing failed Bluetooth socket: ${failure.message}")
        }
    }

    override suspend fun afterEndpointWrite() {
        delay(20)
    }

    private companion object { const val RETRY_DELAY_MS = 2_000L }
}
