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

import android.hardware.usb.UsbDevice
import android.os.SystemClock
import android.util.Log
import com.hoho.android.usbserial.driver.UsbSerialPort
import kotlinx.coroutines.*
import org.secu3.android.models.RawPacket
import org.secu3.android.utils.prefs.UserPrefs
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

internal class UsbEcuResponseTimeoutException : IOException("ECU stopped sending valid USB packets")

@Singleton
open class UsbConnection @Inject constructor(
    private val transport: UsbSerialTransport,
    private val prefs: UserPrefs,
) : Connection<UsbSerialPort>() {
    internal fun stopIfPending(): Boolean = synchronized(connectionLock) {
        if (currentConnectionState == Connected) return false
        stopConnection()
        true
    }

    private var activeDevice: UsbDevice? = null

    init { observePacketCalibration(prefs) }

    fun attachedDevicesSnapshot() = transport.attachedDevicesSnapshot()
    open fun attachedDevice(device: UsbDevice) = transport.attachedDevice(device)
    open fun supportsSerialConnection(device: UsbDevice) = transport.supportsSerialConnection(device)

    fun reconcileAttachments(snapshot: Result<List<UsbDevice>>) {
        synchronized(connectionLock) {
            val devices = snapshot.getOrNull() ?: return
            val active = activeDevice ?: return
            if (devices.none { transport.samePhysicalDevice(it, active) }) stopConnection()
        }
    }

    fun onDeviceDetached(deviceId: Int): Boolean = synchronized(connectionLock) {
        if (activeDevice?.deviceId != deviceId) return false
        stopConnection()
        true
    }

    internal fun eligibleDevice(device: UsbDevice): UsbDevice? = attachedDevice(device)?.takeIf {
        !isRunning && supportsSerialConnection(it) && hasUsbPermission(it)
    }

    internal fun startConnection(device: UsbDevice, automatic: Boolean): Boolean = synchronized(connectionLock) {
        val attached = eligibleDevice(device) ?: return false
        launchConnection { job -> runConnection(job, attached, automatic) }
        activeDevice = attached
        true
    }

    protected open fun hasUsbPermission(device: UsbDevice): Boolean =
        transport.hasUsbPermission(device)

    override fun stopConnection() = synchronized(connectionLock) {
        activeDevice = null
        super.stopConnection()
    }

    private suspend fun runConnection(job: Job, device: UsbDevice, automatic: Boolean) {
        var failures = 0
        var established = false
        while (isCurrent(job)) {
            if (!hasUsbPermission(device)) {
                stopAttemptForPermissionFailure(job)
                return
            }
            if (currentConnectionState != UsbAwaitingEcu && currentConnectionState != UsbReconnecting &&
                currentConnectionState != UsbReconnectingAwaitingEcu
            ) {
                publishState(job, if (established) UsbReconnecting else Connecting)
            }
            var openingExpired = false
            val handshakeTimeout = scope.launch {
                delay(ECU_PACKET_TIMEOUT_MS)
                val target = synchronized(connectionLock) {
                    if (!isCurrent(job) || currentConnectionState == Connected) return@launch
                    openingExpired = true
                    invalidateAttempt(job, if (established) UsbReconnectingAwaitingEcu else UsbAwaitingEcu)
                }
                target?.let(::closeEndpoint)
            }
            try {
                try {
                    val port = connectToDevice(device) { endpoint ->
                        synchronized(connectionLock) {
                            !openingExpired && isCurrent(job) && installEndpoint(endpoint)
                        }
                    }
                    currentCoroutineContext().ensureActive()
                    if (!isCurrent(job)) return
                    if (synchronized(connectionLock) { openingExpired || !isCurrentEndpoint(port) }) {
                        throw IOException("USB opening expired")
                    }
                    requestFirmware()
                    readPort(job, port)
                } finally {
                    handshakeTimeout.cancelAndJoin()
                }
            } catch (failure: Exception) {
                currentCoroutineContext().ensureActive()
                if (!isCurrent(job)) return
                if (failure is SecurityException || !hasUsbPermission(device)) {
                    stopAttemptForPermissionFailure(job)
                    Log.e(javaClass.simpleName, "USB permission was revoked during an attempt", failure)
                    return
                }
                val end = if (currentConnectionState == Connected) ConnectionEvent.End.RETRYING else null
                if (end == ConnectionEvent.End.RETRYING) {
                    established = true
                    failures = 0
                } else {
                    failures++
                }
                val state = when {
                    failure is UsbEcuResponseTimeoutException || currentConnectionState == UsbAwaitingEcu ||
                        currentConnectionState == UsbReconnectingAwaitingEcu ->
                        if (established) UsbReconnectingAwaitingEcu else UsbAwaitingEcu
                    established -> UsbReconnecting
                    else -> Connecting
                }
                finishAttempt(job, state, end)
                Log.e(javaClass.simpleName, "USB attempt failed: ${failure.message}")
            }
            if (!awaitRetry(prefs, automatic, failures)) {
                synchronized(connectionLock) {
                    if (!isCurrent(job)) return
                    activeDevice = null
                    finishAttempt(job, ConnectionTimeout, ConnectionEvent.End.STOPPED)
                }
                return
            }
        }
    }

    private suspend fun readPort(job: Job, port: UsbSerialPort) {
        val receiver = PacketReceiver()
        var lastPacketAt = SystemClock.elapsedRealtime()
        val buffer = ByteArray(PacketReceiver.MAX_PACKET_SIZE)
        while (isCurrent(job) && isCurrentEndpoint(port)) {
            val count = port.read(buffer, 1_000)
            currentCoroutineContext().ensureActive()
            if (!isCurrent(job)) return
            if (!isCurrentEndpoint(port)) throw IOException("USB serial port closed")
            for (index in 0 until count) {
                receiver.receive(buffer[index].toInt() and 255)?.let {
                    lastPacketAt = SystemClock.elapsedRealtime()
                    enqueuePacket(RawPacket(it))
                }
            }
            if (SystemClock.elapsedRealtime() - lastPacketAt >= ECU_PACKET_TIMEOUT_MS) throw UsbEcuResponseTimeoutException()
        }
        if (isCurrent(job)) throw IOException("USB serial port closed")
    }

    override fun onFirmwarePacket(job: Job) {
        if (isConnected) publishState(job, Connected)
    }

    private fun stopAttemptForPermissionFailure(job: Job) {
        synchronized(connectionLock) {
            if (!isCurrent(job)) return
            stopConnection()
        }
    }

    protected open fun connectToDevice(device: UsbDevice, install: (UsbSerialPort) -> Boolean): UsbSerialPort =
        transport.open(device, install)

    override fun isEndpointOpen(endpoint: UsbSerialPort): Boolean = endpoint.isOpen

    override fun writeEndpoint(endpoint: UsbSerialPort, bytes: ByteArray) {
        transport.write(endpoint, bytes)
    }

    override fun closeEndpoint(endpoint: UsbSerialPort) {
        transport.close(endpoint)
    }

    private companion object {
        const val ECU_PACKET_TIMEOUT_MS = 5_000L
    }
}
