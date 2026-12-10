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

internal data class ConnectionPacket(val attemptId: Long, val packet: InputPacket)

abstract class Connection<E : Any> {
    private data class ReceivedFrame(val attemptId: Long, val raw: RawPacket)

    protected val OUTPUT_PACKET_SYMBOL = 0x21
    protected val END_PACKET_SYMBOL = 0x0D
    protected val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    // Preference observation, endpoint cleanup and writes survive individual stop/start cycles.
    protected val backgroundScope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    protected val connectionLock = Any()
    @Volatile protected var connectionJob: Job? = null
    @Volatile var isRunning = false
        protected set
    private var nextAttemptId = 0L
    private val pendingEvents = ArrayDeque<ConnectionEvent>()
    private val _eventAvailable = MutableSharedFlow<Unit>(extraBufferCapacity = 1, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    internal val eventAvailable: Flow<Unit> = _eventAvailable.asSharedFlow()
    @Volatile internal var activeAttemptId: Long? = null
        private set
    internal val readyAttemptId: Long? get() = activeAttemptId.takeIf { currentConnectionState == Connected }
    @Volatile var currentConnectionState: ConnectionState = Disconnected
        protected set
    @Volatile private var currentFuelFlowPulsesPerLitre: Int? = null
    @Volatile private var firmware: FirmwareInfoPacket? = null
    private var incomingPackets: Channel<ReceivedFrame>? = null
    private val _packets = MutableSharedFlow<ConnectionPacket>()
    val receivedPacketFlow: Flow<InputPacket> = _packets
        .filter { it.attemptId == activeAttemptId }.map { it.packet }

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
    val isReady: Boolean get() = synchronized(connectionLock) { readyAttemptId != null && isConnected }
    /** A one-shot response cannot cross a reconnect, even on the same transport. */
    fun receivedPacketFlow(onSubscribed: () -> Unit): Flow<InputPacket> = flow {
        val attempt = activeAttemptId ?: return@flow awaitCancellation()
        emitAll(_packets.onSubscription {
            if (activeAttemptId == attempt) onSubscribed()
        }.filter { it.attemptId == attempt && activeAttemptId == attempt }.map { it.packet })
    }

    protected fun observePacketCalibration(prefs: UserPrefs) {
        backgroundScope.launch {
            prefs.observeSettings { Log.e(javaClass.simpleName, "Could not read packet calibration", it) }
                .collect { currentFuelFlowPulsesPerLitre = it.fuelFlowPulsesPerLitre }
        }
    }

    protected fun launchConnection(run: suspend (Job) -> Unit): Job {
        stopConnection()
        val incoming = Channel<ReceivedFrame>(Channel.UNLIMITED)
        val job = scope.launch(start = CoroutineStart.LAZY) {
            val owner = currentCoroutineContext()[Job]!!
            val parser = launch {
                for (frame in incoming) receivePacket(frame.attemptId, frame.raw)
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

    protected fun beginAttempt(job: Job): Long? = synchronized(connectionLock) {
        if (!isCurrent(job)) return null
        (++nextAttemptId).also {
            activeAttemptId = it
            firmware = null
        }
    }

    protected fun isCurrentAttempt(attempt: Long): Boolean = isRunning && activeAttemptId == attempt

    protected fun publishState(job: Job, state: ConnectionState, end: ConnectionEvent.End? = null) {
        synchronized(connectionLock) {
            if (connectionJob !== job || !job.isActive) return
            currentConnectionState = state
            enqueueEventLocked(ConnectionEvent(state, firmware, end))
        }
    }

    protected fun markConnected(job: Job, attempt: Long) {
        synchronized(connectionLock) {
            if (!isCurrent(job) || !isCurrentAttempt(attempt)) return
            publishState(job, Connected)
        }
    }

    /** Invalidating before cleanup prevents a late parsed reply from reopening the attempt. */
    protected fun finishAttempt(job: Job, state: ConnectionState, end: ConnectionEvent.End? = null) {
        invalidateAttempt(job, activeAttemptId, state, end)?.let(::closeEndpoint)
    }

    /** State invalidation is atomic; closing the captured resource happens outside the lock. */
    protected fun invalidateAttempt(job: Job, attempt: Long?, state: ConnectionState, end: ConnectionEvent.End? = null): E? = synchronized(connectionLock) {
        if (!isCurrent(job) || activeAttemptId != attempt) return null
        activeAttemptId = null
        firmware = null
        val target = detachCurrentEndpoint()
        publishState(job, state, end)
        if (end == ConnectionEvent.End.STOPPED) isRunning = false
        target
    }

    protected fun enqueuePacket(attempt: Long, raw: RawPacket) {
        synchronized(connectionLock) {
            if (isCurrentAttempt(attempt)) incomingPackets?.trySend(ReceivedFrame(attempt, raw))
        }
    }

    internal suspend fun receivePacket(attempt: Long, raw: RawPacket) {
        val job = connectionJob ?: return
        if (!isCurrentAttempt(attempt) || !isCurrent(job)) return
        val packet = raw.parse(firmware, currentFuelFlowPulsesPerLitre) ?: return
        synchronized(connectionLock) {
            if (!isCurrentAttempt(attempt) || !isCurrent(job)) return
            if (packet is FirmwareInfoPacket) {
                firmware = packet
                onFirmwarePacket(job, attempt)
            }
        }
        if (isCurrentAttempt(attempt) && isCurrent(job)) _packets.emit(ConnectionPacket(attempt, packet))
    }

    protected open fun onFirmwarePacket(job: Job, attempt: Long) {
        if (readyAttemptId == attempt) publishState(job, Connected)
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
            activeAttemptId = null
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

    final fun sendData(packet: OutputPacket) {
        val target = currentEndpoint() ?: return
        outboundWrites.enqueue(target, encode(packet))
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

    companion object {
        internal const val MAX_PACKET_SIZE = PacketReceiver.MAX_PACKET_SIZE
    }

}
