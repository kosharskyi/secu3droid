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
package org.secu3.android.ui.start

import android.bluetooth.BluetoothDevice
import android.content.pm.PackageManager
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbManager
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.collect
import java.io.IOException
import java.util.UUID
import org.secu3.android.R
import org.secu3.android.ui.messages.UiMessageDuration
import org.secu3.android.ui.messages.UiMessageQueue
import org.secu3.android.connection.BluetoothPermissionPolicy
import org.secu3.android.connection.ConnectionTimeout
import org.secu3.android.utils.isMassStorageOnly
import org.secu3.android.connection.UsbAwaitingEcu
import org.secu3.android.connection.UsbReconnecting
import org.secu3.android.connection.UsbReconnectingAwaitingEcu
import org.secu3.android.connection.Connected
import org.secu3.android.connection.Disconnected
import org.secu3.android.connection.Secu3ConnectionManager
import org.secu3.android.connection.BluetoothDeviceSetup
import javax.inject.Inject

internal data class UsbPermissionRequest(val device: UsbDevice, val token: String, val automatic: Boolean)

@HiltViewModel
internal open class StartScreenViewModel @Inject constructor(
    val bluetoothSetup: BluetoothDeviceSetup,
    private val connectionManager: Secu3ConnectionManager,
    private val packageManager: PackageManager,
    val usbManager: UsbManager,
    val bluetoothPermissionPolicy: BluetoothPermissionPolicy,
    private val uiMessageQueue: UiMessageQueue,
) : ViewModel() {
    private val _uiState = MutableStateFlow(StartScreenState())
    val uiState = _uiState.asStateFlow()
    val autoConnectEnabled = connectionManager.autoConnectEnabled
    private val connectionState = connectionManager.connectionStateFlow
    private var selectedCompanion: BluetoothDevice? = null
    private var usbDevice: UsbDevice? = null
    private val bluetoothBondGate = BluetoothBondRequestGate()
    private var pendingBluetoothBondDevice: BluetoothDevice? = null
    private var connectionJob: Job? = null
    private var startRouteCurrent = false
    private var startActivityForeground = false
    private var pendingUsbPermission: UsbPermissionRequest? = null
    private var promptedUsbAttachment: UsbDevice? = null
    private var waitingForBluetoothEnableResult = false
    val isUsbHostSupported get() = packageManager.hasSystemFeature(PackageManager.FEATURE_USB_HOST)
    val isStartRouteActive get() = startRouteCurrent && startActivityForeground

    init {
        if (isUsbHostSupported) {
            runCatching { usbManager.deviceList.values.firstOrNull() }.getOrNull()?.let(::newUsbDeviceAttached)
        }
        viewModelScope.launch {
            connectionState.collect { refreshConnecting() }
        }
    }

    fun isBtEnabled() = bluetoothSetup.isEnabled
    fun selectedUsbDevice(): UsbDevice? = usbDevice.takeIf { uiState.value.usbSelected }

    fun selectUsb(selected: Boolean) {
        val state = uiState.value
        if (!isStartRouteActive || !state.usbDeviceDetected || state.connecting || state.usbSelected == selected) return
        if (selected) {
            selectUsbAdapter()
        } else {
            cancelPendingUsbPermission()
            _uiState.value = state.copy(usbSelected = false)
        }
    }

    private fun selectUsbAdapter() {
        clearBluetoothPermission()
        waitingForBluetoothEnableResult = false
        _uiState.value = uiState.value.copy(bluetoothDevices = null, usbDeviceDetected = true, usbSelected = true)
    }

    private fun getBluetoothDeviceName(device: BluetoothDevice): String? = try { device.name } catch (_: SecurityException) { null }
    private fun bluetoothAddress(device: BluetoothDevice): String? = try { device.address } catch (_: SecurityException) { null }

    fun markBluetoothEnableRequested() { waitingForBluetoothEnableResult = isStartRouteActive }

    fun consumeBluetoothEnableRequest(): Boolean = waitingForBluetoothEnableResult.also {
        waitingForBluetoothEnableResult = false
    }

    fun onStartRouteActive(active: Boolean) {
        if (startRouteCurrent == active) return
        startRouteCurrent = active
        if (!active) {
            cancelStartPreparation(clearPendingBond = true)
            clearBluetoothPermission()
            waitingForBluetoothEnableResult = false
            dismissBluetoothDevices()
            pendingUsbPermission = null
        }
    }

    fun onStartActivityForegrounded(foreground: Boolean) {
        if (startActivityForeground == foreground) return
        startActivityForeground = foreground
        if (!foreground) {
            cancelStartPreparation(clearPendingBond = false)
            pendingUsbPermission = null
        } else refreshConnecting()
    }

    private fun cancelStartPreparation(clearPendingBond: Boolean) {
        connectionJob?.cancel()
        connectionJob = null
        if (clearPendingBond) {
            (selectedCompanion ?: pendingBluetoothBondDevice)?.let(::discardSelection)
            selectedCompanion = null
            bluetoothBondGate.cancel()
            pendingBluetoothBondDevice = null
        }
        refreshConnecting()
    }

    fun requestUsbConnection(device: UsbDevice): UsbPermissionRequest? {
        if (!isStartRouteActive) return null
        val devices = attachedUsbDevicesSnapshot().getOrNull() ?: return null
        reconcileUsbAttachments(devices)
        val attached = devices.firstOrNull { sameUsbAttachment(it, device) } ?: return null
        if (attached.isMassStorageOnly()) return null
        return requestUsbConnectionForAttached(attached, automatic = false)
    }

    private fun requestUsbConnectionForAttached(
        attached: UsbDevice,
        automatic: Boolean,
        allowPrompt: Boolean = true,
    ): UsbPermissionRequest? {
        if (!isStartRouteActive || !connectionManager.supportsUsbDevice(attached) || !connectionManager.canStartUsbConnection()) return null
        if (pendingUsbPermission != null) return null
        if (promptedUsbAttachment?.let { !sameUsbAttachment(it, attached) } == true) promptedUsbAttachment = null
        if (hasUsbPermission(attached)) {
            connectionManager.startUsbConnection(attached, automatic)
            return null
        }
        if (!allowPrompt) return null
        if (automatic && promptedUsbAttachment?.let { sameUsbAttachment(it, attached) } == true) return null
        return UsbPermissionRequest(attached, UUID.randomUUID().toString(), automatic).also {
            promptedUsbAttachment = attached
            pendingUsbPermission = it
        }
    }

    fun synchronizeUsbAttachments(allowPrompt: Boolean = true): UsbPermissionRequest? {
        if (!isStartRouteActive) return null
        val devices = attachedUsbDevicesSnapshot().getOrNull() ?: return null
        reconcileUsbAttachments(devices)
        val adapter = devices.firstOrNull { !it.isMassStorageOnly() && connectionManager.supportsUsbDevice(it) }
        if (adapter == null) {
            newUsbDeviceDetached()
            return null
        }
        newUsbDeviceAttached(adapter)
        if (!uiState.value.usbSelected || !connectionManager.canAutoConnect) return null
        return requestUsbConnectionForAttached(adapter, automatic = true, allowPrompt = allowPrompt)
    }

    fun completeUsbPermissionRequest(device: UsbDevice, token: String, permissionGranted: Boolean) {
        val request = pendingUsbPermission?.takeIf { it.token == token } ?: return
        if (!isStartRouteActive || !sameUsbAttachment(request.device, device)) return
        pendingUsbPermission = null
        if (!permissionGranted) return
        val devices = attachedUsbDevicesSnapshot().getOrNull() ?: return
        reconcileUsbAttachments(devices)
        val attached = devices.firstOrNull { sameUsbAttachment(it, request.device) } ?: return
        if (!hasUsbPermission(attached) || !connectionManager.canStartUsbConnection()) return
        connectionManager.startUsbConnection(attached, request.automatic)
    }

    fun cancelUsbPermissionRequest(token: String) {
        if (pendingUsbPermission?.token == token) pendingUsbPermission = null
    }

    internal open fun attachedUsbDevicesSnapshot(): Result<List<UsbDevice>> = runCatching { usbManager.deviceList.values.toList() }
    internal open fun hasUsbPermission(device: UsbDevice): Boolean =
        try { usbManager.hasPermission(device) } catch (_: SecurityException) { false }

    private fun reconcileUsbAttachments(devices: List<UsbDevice>) {
        connectionManager.reconcileUsbAttachments(Result.success(devices))
        promptedUsbAttachment?.takeIf { prompted -> devices.none { sameUsbAttachment(it, prompted) } }?.let {
            promptedUsbAttachment = null
        }
        pendingUsbPermission?.takeIf { request -> devices.none { sameUsbAttachment(it, request.device) } }?.let {
            pendingUsbPermission = null
        }
    }

    private fun sameUsbAttachment(first: UsbDevice, second: UsbDevice): Boolean =
        first.deviceId == second.deviceId && first.deviceName == second.deviceName &&
            first.vendorId == second.vendorId && first.productId == second.productId

    private fun cancelPendingUsbPermission() {
        pendingUsbPermission = null
    }

    private fun currentBonds(): Set<BluetoothDevice>? {
        val devices = bluetoothSetup.bondedDevices()
        if (devices == null) {
            dismissBluetoothDevices()
            uiMessageQueue.publish(R.string.auto_connect_bluetooth_unavailable, UiMessageDuration.LONG)
        }
        return devices
    }

    fun showPairedDevices() {
        if (!isStartRouteActive || uiState.value.usbSelected) return
        val devices = currentBonds() ?: return
        val rows = devices.mapNotNull { device ->
            val address = bluetoothAddress(device) ?: return@mapNotNull null
            StartBluetoothDevice(address, getBluetoothDeviceName(device).orEmpty())
        }.sortedBy { it.id }
        _uiState.value = _uiState.value.copy(bluetoothDevices = rows)
    }

    fun dismissBluetoothDevices() {
        _uiState.value = _uiState.value.copy(bluetoothDevices = null)
    }

    fun selectBluetoothDevice(address: String) {
        val rows = _uiState.value.bluetoothDevices ?: return
        if (!isStartRouteActive || rows.none { it.id == address }) return
        val devices = currentBonds() ?: return
        val device = devices.firstOrNull { bluetoothAddress(it) == address }
        if (device == null) {
            showPairedDevices()
            return
        }
        dismissBluetoothDevices()
        startBluetoothConnection(device)
    }

    fun onCompanionSelected(device: BluetoothDevice?) {
        if (!startRouteCurrent) return
        selectedCompanion = device
        resumePendingBluetoothBond()
    }

    private fun selectDevice(device: BluetoothDevice) {
        val address = bluetoothAddress(device) ?: return
        when (bluetoothSetup.ensureBond(device)) {
            BluetoothDevice.BOND_BONDED -> startBluetoothConnection(device)
            BluetoothDevice.BOND_BONDING -> {
                bluetoothBondGate.begin(address)
                pendingBluetoothBondDevice = device
                setConnecting(true)
            }
            else -> discardSelection(device)
        }
    }
    private fun discardSelection(device: BluetoothDevice) {
        val address = bluetoothAddress(device) ?: return
        viewModelScope.launch {
            try {
                bluetoothSetup.discardUnselectedAssociation(address)
            } catch (_: IOException) {
                uiMessageQueue.publish(R.string.preferences_storage_error, UiMessageDuration.LONG)
            }
        }
    }

    fun onBondStateChanged(device: BluetoothDevice) {
        if (!isStartRouteActive) return
        val address = bluetoothAddress(device) ?: return
        if (!bluetoothBondGate.matches(address)) return
        when (bluetoothSetup.bondState(device)) {
            BluetoothDevice.BOND_BONDED -> { bluetoothBondGate.complete(address); pendingBluetoothBondDevice = null; startBluetoothConnection(device) }
            BluetoothDevice.BOND_BONDING -> setConnecting(true)
            else -> { bluetoothBondGate.complete(address); pendingBluetoothBondDevice = null; discardSelection(device); setConnecting(false) }
        }
    }
    fun resumePendingBluetoothBond() {
        if (!isStartRouteActive) return
        selectedCompanion?.let {
            selectedCompanion = null
            selectDevice(it)
            return
        }
        val device = pendingBluetoothBondDevice ?: return
        if (bluetoothSetup.bondState(device) != null) onBondStateChanged(device)
    }
    fun setBluetoothPermissionStep(step: BluetoothPermissionStep) {
        _uiState.value = _uiState.value.copy(bluetoothPermissionStep = step)
    }

    fun clearBluetoothPermission() {
        val state = _uiState.value
        if (state.bluetoothPermissionStep == null) return
        _uiState.value = state.copy(
            bluetoothPermissionStep = null,
            bluetoothPermissionRequestId = state.bluetoothPermissionRequestId + 1,
        )
    }

    fun consumeBluetoothPermissionStep(expected: BluetoothPermissionStep, requestId: Long): Boolean {
        val state = _uiState.value
        if (state.bluetoothPermissionStep != expected || state.bluetoothPermissionRequestId != requestId) return false
        clearBluetoothPermission()
        return true
    }

    private fun setConnecting(value: Boolean) { _uiState.value = _uiState.value.copy(connecting = value) }
    private fun refreshConnecting() {
        val connectionState = connectionManager.currentConnectionState
        val managerConnectionInProgress = when (connectionState) {
            Disconnected, Connected, ConnectionTimeout -> false
            UsbAwaitingEcu, UsbReconnecting, UsbReconnectingAwaitingEcu -> true
            else -> connectionManager.isConnectionRunning && !connectionManager.isConnected
        }
        val usbAwaitingEcu = uiState.value.usbSelected &&
            (connectionState == UsbAwaitingEcu || connectionState == UsbReconnectingAwaitingEcu)
        setConnecting(
            connectionJob?.isActive == true ||
                bluetoothBondGate.isPending() ||
                managerConnectionInProgress,
        )
        _uiState.value = _uiState.value.copy(usbAwaitingEcu = usbAwaitingEcu)
    }
    fun startBluetoothConnection(selectedDevice: BluetoothDevice? = null, onSelect: () -> Unit = ::showPairedDevices) {
        if (!isStartRouteActive) return
        if (connectionJob?.isActive == true) return
        cancelPendingUsbPermission()
        val job = viewModelScope.launch(start = CoroutineStart.LAZY) {
            try {
                if (selectedDevice != null && !bluetoothSetup.saveBondedDevice(selectedDevice)) {
                    discardSelection(selectedDevice)
                    uiMessageQueue.publish(R.string.bluetooth_setup_failed, UiMessageDuration.LONG)
                    return@launch
                }
                if (bluetoothSetup.savedBondedDevice() == null) {
                    if (selectedDevice != null) {
                        uiMessageQueue.publish(R.string.bluetooth_setup_failed, UiMessageDuration.LONG)
                        return@launch
                    }
                    if (!isStartRouteActive) return@launch
                    onSelect()
                    return@launch
                }
                if (!isStartRouteActive) return@launch
                connectionManager.startBtConnection()
            } catch (failure: IOException) {
                uiMessageQueue.publish(R.string.preferences_storage_error, UiMessageDuration.LONG)
            } finally {
                if (connectionJob === currentCoroutineContext()[Job]) {
                    connectionJob = null
                    refreshConnecting()
                }
            }
        }
        connectionJob = job
        job.start()
        refreshConnecting()
    }
    fun prepareFirmwareNavigation(): Boolean {
        if (!isStartRouteActive || connectionManager.isConnected || connectionManager.isUsbReady) return false
        cancelStartPreparation(clearPendingBond = true)
        clearBluetoothPermission()
        pendingUsbPermission = null
        return connectionManager.stopPendingConnection()
    }

    fun cancelConnection() {
        if (connectionManager.isUsbReady) return
        clearBluetoothPermission()
        cancelPendingUsbPermission()
        connectionJob?.cancel()
        connectionJob = null
        pendingBluetoothBondDevice?.let(::discardSelection)
        bluetoothBondGate.cancel()
        pendingBluetoothBondDevice = null
        connectionManager.cancelConnection()
        refreshConnecting()
    }
    fun newUsbDeviceAttached(device: UsbDevice) {
        if (!isStartRouteActive || device.isMassStorageOnly() || !connectionManager.supportsUsbDevice(device)) return
        val sameAdapter = usbDevice?.let { sameUsbAttachment(it, device) } == true
        usbDevice = device
        if (!sameAdapter) selectUsbAdapter()
        refreshConnecting()
    }
    fun newUsbDeviceDetached(device: UsbDevice? = usbDevice) {
        if (!isStartRouteActive) return
        if (device == null) {
            usbDevice = null
            promptedUsbAttachment = null
            pendingUsbPermission = null
            _uiState.value = _uiState.value.copy(usbDeviceDetected = false, usbSelected = false, usbAwaitingEcu = false)
            return
        }
        if (promptedUsbAttachment?.let { sameUsbAttachment(it, device) } == true) promptedUsbAttachment = null
        if (pendingUsbPermission?.device?.let { sameUsbAttachment(it, device) } == true) pendingUsbPermission = null
        if (usbDevice?.let { sameUsbAttachment(it, device) } == true) {
            usbDevice = null
            _uiState.value = _uiState.value.copy(usbDeviceDetected = false, usbSelected = false, usbAwaitingEcu = false)
        }
    }
}
