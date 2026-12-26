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

import android.util.Log
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.*
import org.secu3.android.models.RawPacket
import org.secu3.android.models.packets.base.InputPacket
import org.secu3.android.models.packets.base.OutputPacket
import org.secu3.android.models.packets.input.FirmwareInfoPacket
import org.secu3.android.models.packets.out.ChangeModePacket
import org.secu3.android.utils.Task
import org.secu3.android.utils.prefs.UserPrefs

abstract class Connection<E : Any> {
    protected val OUTPUT_PACKET_SYMBOL = 0x21
    protected val END_PACKET_SYMBOL = 0x0D
    protected val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    // Preference observation, endpoint cleanup and writes survive individual stop/start cycles.
    protected val backgroundScope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    protected val connectionLock = Any()
    @Volatile protected var connectionJob: Job? = null
    @Volatile var isRunning = false
        protected set
    private val pendingEvents = ArrayDeque<ConnectionEvent>()
    private val _eventAvailable = MutableSharedFlow<Unit>(extraBufferCapacity = 1, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    internal val eventAvailable: Flow<Unit> = _eventAvailable.asSharedFlow()
    @Volatile var currentConnectionState: ConnectionState = Disconnected
        protected set
    @Volatile private var currentFuelFlowPulsesPerLitre: Int? = null
    private var firmware: FirmwareInfoPacket? = null
    private var incomingPackets: Channel<RawPacket>? = null
    private val _packets = MutableSharedFlow<InputPacket>()
    val receivedPacketFlow: Flow<InputPacket> = _packets.asSharedFlow()

    private val endpointLock = Any()
    private var endpoint: E? = null
    private val outboundWrites by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        SerialWriteQueue(
            scope = backgroundScope,
            isCurrentEndpoint = ::isCurrentEndpoint,
            write = ::writeEndpoint,
            afterWrite = { afterEndpointWrite() },
            onFailure = ::onOutboundWriteFailure,
        )
    }
    val isConnected: Boolean
        get() = synchronized(endpointLock) { endpoint?.let(::isEndpointOpen) == true }
    val isReady: Boolean get() = synchronized(connectionLock) { currentConnectionState == Connected && isConnected }
    fun receivedPacketFlow(onSubscribed: () -> Unit): Flow<InputPacket> =
        _packets.onSubscription { if (isRunning) onSubscribed() }

    protected fun observePacketCalibration(prefs: UserPrefs) {
        backgroundScope.launch {
            prefs.observeSettings { Log.e(javaClass.simpleName, "Could not read packet calibration", it) }
                .collect { currentFuelFlowPulsesPerLitre = it.fuelFlowPulsesPerLitre }
        }
    }

    protected suspend fun awaitRetry(prefs: UserPrefs, automatic: Boolean, failures: Int): Boolean {
        suspend fun exhausted() = !automatic && failures > 0 && failures >= prefs.observeSettings {
            Log.e(javaClass.simpleName, "Cannot read connection attempt limit", it)
        }.first().connectionRetries

        if (exhausted()) return false
        delay(2_000L)
        // The user may lower the limit during the retry pause.
        return !exhausted()
    }

    protected fun launchConnection(run: suspend (Job) -> Unit): Job {
        stopConnection()
        val incoming = Channel<RawPacket>(Channel.UNLIMITED)
        val job = scope.launch(start = CoroutineStart.LAZY) {
            val owner = currentCoroutineContext()[Job]!!
            val parser = launch {
                for (raw in incoming) receivePacket(owner, raw)
            }
            publishState(owner, Connecting)
            try { run(owner) } finally {
                parser.cancel()
                incoming.cancel()
                synchronized(connectionLock) {
                    if (connectionJob === owner) {
                        connectionJob = null
                        incomingPackets = null
                    }
                }
            }
        }
        synchronized(connectionLock) {
            pendingEvents.clear()
            connectionJob = job
            incomingPackets = incoming
            isRunning = true
        }
        job.start()
        return job
    }

    protected fun isCurrent(job: Job): Boolean = synchronized(connectionLock) {
        connectionJob === job && job.isActive && isRunning
    }

    protected fun publishState(job: Job, state: ConnectionState, end: ConnectionEvent.End? = null) {
        synchronized(connectionLock) {
            if (connectionJob !== job || !job.isActive) return
            currentConnectionState = state
            enqueueEventLocked(ConnectionEvent(state, firmware, end))
        }
    }

    protected fun finishAttempt(job: Job, state: ConnectionState, end: ConnectionEvent.End? = null) {
        invalidateAttempt(job, state, end)?.let(::closeEndpoint)
    }

    /** State invalidation is atomic; closing the captured resource happens outside the lock. */
    protected fun invalidateAttempt(job: Job, state: ConnectionState, end: ConnectionEvent.End? = null): E? = synchronized(connectionLock) {
        if (!isCurrent(job)) return null
        firmware = null
        val target = detachCurrentEndpoint()
        publishState(job, state, end)
        if (end == ConnectionEvent.End.STOPPED) isRunning = false
        target
    }

    protected fun enqueuePacket(raw: RawPacket) {
        synchronized(connectionLock) {
            incomingPackets?.trySend(raw)
        }
    }

    internal suspend fun receivePacket(job: Job, raw: RawPacket) {
        val packet = raw.parse(currentFuelFlowPulsesPerLitre) ?: return
        if (packet is FirmwareInfoPacket) {
            synchronized(connectionLock) {
                firmware = packet
                onFirmwarePacket(job)
            }
        }
        _packets.emit(packet)
    }

    protected open fun onFirmwarePacket(job: Job) {
        if (currentConnectionState == Connected) publishState(job, Connected)
    }

    protected fun requestFirmware() = sendData(ChangeModePacket.getPacket(Task.Secu3ReadFirmwareInfo))

    open fun stopConnection() {
        val wasRunning: Boolean
        val job: Job?
        synchronized(connectionLock) {
            wasRunning = isRunning
            isRunning = false
            job = connectionJob
            connectionJob = null
            incomingPackets?.cancel()
            incomingPackets = null
            firmware = null
            currentConnectionState = Disconnected
            if (wasRunning) enqueueEventLocked(ConnectionEvent(Disconnected, end = ConnectionEvent.End.STOPPED))
        }
        job?.cancel()
        scope.coroutineContext.cancelChildren()
        if (wasRunning) disconnect()
    }

    protected open fun disconnect() {
        val target = detachCurrentEndpoint()
        backgroundScope.launch { target?.let(::closeEndpoint) }
    }

    /** The manager drains ordered transport outcomes while holding its own state lock. */
    internal fun consumePendingEvents(consume: (ConnectionEvent) -> Unit) = synchronized(connectionLock) {
        while (pendingEvents.isNotEmpty()) consume(pendingEvents.removeFirst())
    }

    private fun enqueueEventLocked(event: ConnectionEvent) {
        pendingEvents.addLast(event)
        _eventAvailable.tryEmit(Unit)
    }

    final fun sendData(packet: OutputPacket): Deferred<WriteOutcome>? {
        val target = currentEndpoint() ?: return null
        return outboundWrites.enqueue(target, encode(packet))
    }
    protected abstract fun isEndpointOpen(endpoint: E): Boolean
    protected abstract fun writeEndpoint(endpoint: E, bytes: ByteArray)
    protected abstract fun closeEndpoint(endpoint: E)
    protected open suspend fun afterEndpointWrite() = Unit
    protected open fun onOutboundWriteFailure(failure: Exception) {
        Log.e(javaClass.simpleName, "Error while sending data: ${failure.message}")
    }

    protected fun installEndpoint(endpoint: E): Boolean = synchronized(endpointLock) {
        if (!isRunning || this.endpoint != null) false
        else {
            this.endpoint = endpoint
            true
        }
    }

    protected fun currentEndpoint(): E? = synchronized(endpointLock) {
        endpoint?.takeIf { isRunning && isEndpointOpen(it) }
    }

    protected fun isCurrentEndpoint(endpoint: E): Boolean = synchronized(endpointLock) {
        isRunning && this.endpoint === endpoint && isEndpointOpen(endpoint)
    }

    protected fun detachCurrentEndpoint(): E? = synchronized(endpointLock) {
        endpoint.also { endpoint = null }
    }

    protected fun detachEndpoint(endpoint: E): Boolean = synchronized(endpointLock) {
        if (this.endpoint !== endpoint) false
        else {
            this.endpoint = null
            true
        }
    }

    protected fun discardEndpoint(endpoint: E) {
        detachEndpoint(endpoint)
        closeEndpoint(endpoint)
    }

    private fun encode(packet: OutputPacket): ByteArray {
        val frame = intArrayOf(OUTPUT_PACKET_SYMBOL) + packet.pack()
        val checksum = PacketReceiver.calculateChecksum(frame.copyOfRange(2, frame.size))
        val checksummed = frame + checksum[1] + checksum[0]
        return (PacketReceiver.escapeTx(checksummed) + END_PACKET_SYMBOL)
            .map { it.toByte() }
            .toByteArray()
    }

}
