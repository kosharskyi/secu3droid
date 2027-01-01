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
import android.util.Log
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.secu3.android.models.packets.base.InputPacket
import org.secu3.android.models.packets.base.OutputPacket
import org.secu3.android.models.packets.input.FirmwareInfoPacket
import org.secu3.android.models.packets.input.SensorsPacket
import org.secu3.android.utils.logger.SecuLogger
import org.secu3.android.utils.logger.SecuLogger.RecordingOrigin
import org.secu3.android.utils.Task
import org.secu3.android.utils.isMassStorageOnly
import org.secu3.android.utils.prefs.UserPrefs
import org.secu3.android.utils.analytics.UsageAnalytics
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class Secu3ConnectionManager @Inject constructor(
    private val usbConnection: UsbConnection,
    private val btConnection: BtConnection,
    private val mPrefs: UserPrefs,
    private val secuLogger: SecuLogger,
    private val serviceManager: ServiceManager,
    private val notificationPublisher: ConnectionNotificationPublisher,
    private val usageAnalytics: UsageAnalytics,
) {
    private val scope = CoroutineScope(Dispatchers.Default + SupervisorJob())
    @Volatile private var currentConnection: Connection<*>? = null
    private var automaticStart = false
    private val automaticBluetoothStart get() = automaticStart && currentConnection === btConnection
    private val _autoConnectEnabled = MutableStateFlow(false)
    val autoConnectEnabled = _autoConnectEnabled.asStateFlow()
    val canAutoConnect get() = autoConnectEnabled.value && !automaticConnectionCancelled
    @Volatile var automaticConnectionCancelled = false
        private set
    private var appVisible = false
    private val backgroundWorkEnabled = MutableStateFlow<Boolean?>(null)
    private var automaticLoggingEnabled: Boolean? = null
    private var hasConnected = false
    private val initialSettingsHandled = CompletableDeferred<Unit>()
    private val backgroundPreferenceMutex = Mutex()
    private val _connectionState = MutableSharedFlow<ConnectionState>(replay = 1, extraBufferCapacity = 32).also { it.tryEmit(Disconnected) }
    @Volatile var currentConnectionState: ConnectionState = Disconnected
        private set
    val connectionStateFlow = _connectionState.asSharedFlow()
    internal val bluetoothLiveness = btConnection.bluetoothLiveness
    private val _firmwareInfo = MutableStateFlow<FirmwareInfoPacket?>(null)
    val firmwareInfo = _firmwareInfo.asStateFlow()
    val fwInfo: FirmwareInfoPacket? get() = firmwareInfo.value

    val receivedPacketFlow: Flow<InputPacket> = merge(
        usbConnection.receivedPacketFlow,
        btConnection.receivedPacketFlow,
    ).shareIn(scope, SharingStarted.WhileSubscribed(5_000), replay = 0)

    fun receivedPacketFlow(onSubscribed: () -> Unit): Flow<InputPacket> = flow {
        val connection = currentConnection ?: return@flow awaitCancellation()
        emitAll(connection.receivedPacketFlow(onSubscribed))
    }

    val isConnectionRunning get() = currentConnection?.isRunning == true
    val isConnected get() = currentConnection?.isReady == true
    val isUsbReady get() = currentConnection === usbConnection && usbConnection.currentConnectionState == Connected

    fun supportsUsbDevice(device: UsbDevice): Boolean = usbConnection.supportsSerialConnection(device)

    @Synchronized fun canStartUsbConnection(): Boolean =
        currentConnection == null || (automaticBluetoothStart && btConnection.currentConnectionState != Connected)

    @Synchronized fun startUsbConnection(device: UsbDevice, automatic: Boolean = false) {
        reconcileUsbAttachments(usbConnection.attachedDevicesSnapshot())
        drainCurrentConnectionOutcome()
        if (automatic && !canAutoConnect) return
        if (automaticBluetoothStart) {
            if (usbConnection.eligibleDevice(device) == null || !canStartUsbConnection()) return
            stopConnection()
        }
        if (currentConnection != null || !usbConnection.startConnection(device, automatic)) return
        usageAnalytics.logConnectionAttempt("usb")
        usageAnalytics.connectionRunStarted("usb")
        if (automaticLoggingEnabled == true) secuLogger.startLogging(RecordingOrigin.AUTOMATIC)
        selectConnection(usbConnection, automatic)
    }

    /** Reconcile physical attachment changes without starting a newly discovered device. */
    @Synchronized fun reconcileUsbAttachments() = reconcileUsbAttachments(usbConnection.attachedDevicesSnapshot())
    @Synchronized internal fun reconcileUsbAttachments(snapshot: Result<List<UsbDevice>>) {
        usbConnection.reconcileAttachments(snapshot)
        drainPendingEvents(usbConnection)
    }

    @Synchronized fun onUsbDeviceDetached(deviceId: Int): Boolean {
        val detached = usbConnection.onDeviceDetached(deviceId)
        if (detached) drainPendingEvents(usbConnection)
        return detached
    }

    private fun drainCurrentConnectionOutcome() {
        currentConnection?.let(::drainPendingEvents)
    }

    suspend fun startBtConnection(expectedAddress: String? = null) = coroutineScope {
        if (expectedAddress != null) initialSettingsHandled.await()
        val callerContext = currentCoroutineContext()
        val start = synchronized(this@Secu3ConnectionManager) {
            drainCurrentConnectionOutcome()
            if (currentConnection != null) return@coroutineScope
            if (expectedAddress != null) {
                if (!canAutoConnect) return@coroutineScope
                val devices = usbConnection.attachedDevicesSnapshot().getOrNull() ?: return@coroutineScope
                if (devices.any { !it.isMassStorageOnly() && supportsUsbDevice(it) }) return@coroutineScope
            }
            callerContext.ensureActive()
            usageAnalytics.logConnectionAttempt("bluetooth")
            usageAnalytics.connectionRunStarted("bluetooth")
            if (automaticLoggingEnabled == true) secuLogger.startLogging(RecordingOrigin.AUTOMATIC)
            launch(start = CoroutineStart.UNDISPATCHED) { btConnection.startConnection(expectedAddress) }
                .also {
                    selectConnection(btConnection, automatic = expectedAddress != null)
                }
        }
        start.join()
    }

    private fun selectConnection(connection: Connection<*>, automatic: Boolean) {
        automaticStart = automatic
        hasConnected = false
        currentConnection = connection
        _firmwareInfo.value = null
        publishConnectionState(Connecting)
        reconcileConnectionService()
        drainPendingEvents(connection)
    }

    @Synchronized fun onAppLaunch() {
        automaticConnectionCancelled = false
    }

    @Synchronized fun cancelConnection() {
        automaticConnectionCancelled = true
        stopConnection()
    }

    @Synchronized fun stopPendingConnection(): Boolean {
        val active = currentConnection ?: return true
        val stopped = when (active) {
            usbConnection -> usbConnection.stopIfPending()
            btConnection -> btConnection.stopIfPending()
            else -> false
        }
        if (stopped) {
            drainPendingEvents(active)
            if (currentConnection != null || currentConnectionState != Disconnected || _firmwareInfo.value != null) finishConnection()
        }
        return stopped
    }

    @Synchronized fun stopConnection() {
        currentConnection?.let { active ->
            active.stopConnection()
            drainPendingEvents(active)
        }
        if (currentConnection != null || currentConnectionState != Disconnected || _firmwareInfo.value != null) {
            finishConnection()
        }
    }

    /** UI reports visibility; the manager applies the shared USB/Bluetooth background policy. */
    @Synchronized fun onAppForegrounded() {
        appVisible = true
        reconcileConnectionService()
    }

    /** Stop active work only when the app truly leaves the foreground and background work is disabled. */
    @Synchronized fun onAppBackgrounded() {
        appVisible = false
        if (currentConnection == null) return
        if (backgroundWorkEnabled.value != false) return
        stopConnection()
    }

    /** Preference changes update service use immediately without ending a live connection. */
    suspend fun onBackgroundWorkPreferenceChanged(enabled: Boolean) =
        updateBackgroundPolicy { mPrefs.setBackgroundWorkEnabled(enabled) }

    internal suspend fun resetConnectionSettings() =
        updateBackgroundPolicy { mPrefs.resetConnectionSettings() }

    private suspend fun updateBackgroundPolicy(write: suspend () -> Unit) {
        backgroundPreferenceMutex.withLock {
            write()
            val persistedValue = mPrefs.settings.first().isBackgroundWorkEnabled
            backgroundWorkEnabled.first { it == persistedValue }
        }
    }

    /** Re-posts the active notification after the user grants Android's notification permission. */
    @Synchronized fun refreshConnectionNotification() {
        val state = currentConnectionState
        if (backgroundWorkEnabled.value == true && isServiceEligibleState(state)) {
            notificationPublisher.refreshPostedNotification()
        }
    }

    @Synchronized private fun reconcileConnectionService() {
        if (!isServiceEligibleState(currentConnectionState)) {
            serviceManager.stopService()
            return
        }
        when (backgroundWorkEnabled.value) {
            true -> try {
                serviceManager.startForegroundService()
            } catch (failure: Exception) {
                Log.e(javaClass.simpleName, "Could not start connection service", failure)
            }
            false -> serviceManager.stopService()
            null -> Unit
        }
    }

    fun sendNewTask(task: Task) {
        sendOutPacket(task.getPacket())
    }

    fun sendOutPacket(packet: OutputPacket): Deferred<WriteOutcome>? {
        return currentConnection?.takeIf { it.isReady }?.sendData(packet)
    }

    private fun handleConnectionEvent(connection: Connection<*>, event: ConnectionEvent) {
        if (connection !== currentConnection) return
        _firmwareInfo.value = event.firmware
        val transport = if (connection === usbConnection) "usb" else "bluetooth"
        val stateChanged = event.state != currentConnectionState
        if (event.state == Connected) usageAnalytics.connectionBecameConnected()
        if (event.end == ConnectionEvent.End.RETRYING) usageAnalytics.connectionRetrying()
        when {
            stateChanged && event.state == Connected && !hasConnected -> {
                usageAnalytics.logConnectionResult(transport, "success", "connected", "request")
                hasConnected = true
            }
            stateChanged && event.state is ConnectionFailed -> usageAnalytics.logConnectionResult(
                transport, "failure", "connection_error", "attempt",
            )
            stateChanged && event.state == ConnectionTimeout -> usageAnalytics.logConnectionResult(
                transport,
                "failure",
                "retries_exhausted",
                if (hasConnected) "recovery" else "request",
            )
            stateChanged && (event.state == UsbAwaitingEcu || event.state == UsbReconnectingAwaitingEcu) ->
                usageAnalytics.logConnectionResult(transport, "failure", "ecu_timeout", "attempt")
            stateChanged && (event.state == Reconnecting || event.state == UsbReconnecting ||
                event.state == UsbReconnectingAwaitingEcu) && event.end == ConnectionEvent.End.RETRYING ->
                usageAnalytics.logConnectionResult(transport, "failure", "connection_lost", "attempt")
        }
        when (event.end) {
            ConnectionEvent.End.STOPPED -> {
                if (event.state == ConnectionTimeout) automaticConnectionCancelled = true
                finishConnection()
                if (event.state == Disconnected) return
            }
            ConnectionEvent.End.RETRYING -> {
                if (automaticLoggingEnabled != true) secuLogger.stopLogging()
                if (connection === usbConnection) {
                    publishConnectionState(Disconnected)
                    reconcileConnectionService()
                }
            }
            null -> Unit
        }
        publishConnectionState(event.state)
        reconcileConnectionService()
    }

    private fun publishConnectionState(state: ConnectionState) {
        if (currentConnectionState == state) return
        currentConnectionState = state
        _connectionState.tryEmit(state)
    }

    private fun finishConnection() {
        usageAnalytics.connectionRunEnded()
        currentConnection = null
        automaticStart = false
        _firmwareInfo.value = null
        secuLogger.stopLogging()
        publishConnectionState(Disconnected)
        reconcileConnectionService()
    }

    init {
        scope.launch {
            mPrefs.observeSettings { failure ->
                synchronized(this@Secu3ConnectionManager) {
                    _autoConnectEnabled.value = false
                    backgroundWorkEnabled.value = null
                    initialSettingsHandled.complete(Unit)
                    reconcileConnectionService()
                }
                Log.e(javaClass.simpleName, "Could not read background connection preference", failure)
            }.collect { settings ->
                synchronized(this@Secu3ConnectionManager) {
                    _autoConnectEnabled.value = settings.isAutoConnectEnabled
                    if (automaticStart && !settings.isAutoConnectEnabled) {
                        drainCurrentConnectionOutcome()
                        if (!hasConnected) stopPendingConnection()
                    }
                    val previousAutomaticLogging = automaticLoggingEnabled
                    val currentAutomaticLogging = settings.isAutoLoggingEnabled
                    backgroundWorkEnabled.value = settings.isBackgroundWorkEnabled
                    automaticLoggingEnabled = currentAutomaticLogging
                    if (currentConnection != null && previousAutomaticLogging != currentAutomaticLogging) {
                        if (currentAutomaticLogging) secuLogger.startLogging(RecordingOrigin.AUTOMATIC)
                        else if (previousAutomaticLogging == true) secuLogger.stopAutomaticLogging()
                    }
                    initialSettingsHandled.complete(Unit)
                    applyBackgroundWorkPolicy(settings.isBackgroundWorkEnabled)
                }
            }
        }
        scope.launch(start = CoroutineStart.UNDISPATCHED) { usbConnection.eventAvailable.collect { drainPendingEvents(usbConnection) } }
        scope.launch(start = CoroutineStart.UNDISPATCHED) { btConnection.eventAvailable.collect { drainPendingEvents(btConnection) } }
        scope.launch {
            receivedPacketFlow.filterIsInstance<SensorsPacket>().collect {
                initialSettingsHandled.await()
                // Admission and selection happen under this lock; release it before the suspending write.
                val selected = synchronized(this@Secu3ConnectionManager) { currentConnection != null }
                if (selected) secuLogger.logPacket(it)
            }
        }
    }

    private fun applyBackgroundWorkPolicy(enabled: Boolean) {
        if (!enabled && !appVisible && currentConnection != null) {
            stopConnection()
        } else {
            reconcileConnectionService()
        }
    }

    @Synchronized private fun drainPendingEvents(connection: Connection<*>) {
        connection.consumePendingEvents { handleConnectionEvent(connection, it) }
    }

    private fun isServiceEligibleState(state: ConnectionState) = (automaticBluetoothStart && state != Disconnected && state != ConnectionTimeout) ||
        state == Connected || state == Reconnecting ||
        state == UsbReconnecting || state == UsbReconnectingAwaitingEcu
}
