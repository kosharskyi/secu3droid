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

import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.content.ActivityNotFoundException
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbManager
import android.app.PendingIntent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.core.content.IntentCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavBackStackEntry
import org.secu3.android.ui.MainActivity
import org.secu3.android.ui.START_ROUTE
import org.secu3.android.ui.compose.ConfirmationDialog
import org.secu3.android.ui.compose.SecuComposeTheme
import org.secu3.android.ui.compose.rememberBluetoothAssociationLauncher
import org.secu3.android.R
import org.secu3.android.ui.messages.UiMessageDuration
import kotlinx.coroutines.launch
import java.io.IOException


@Composable
internal fun StartRoute(
    entry: NavBackStackEntry,
    activity: MainActivity,
    onDashboards: () -> Unit,
    onAppUpdate: (() -> Unit)?,
    onBannerBlocked: (Boolean) -> Unit,
) {
    val vm: StartScreenViewModel = viewModel(viewModelStoreOwner = entry, factory = activity.defaultViewModelProviderFactory, extras = entry.defaultViewModelCreationExtras)
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val coroutineScope = rememberCoroutineScope()
    val state by vm.uiState.collectAsStateWithLifecycle()
    val continueBluetooth = remember { mutableStateOf<(() -> Unit)?>(null) }
    val pendingBluetoothContinuation = rememberSaveable { mutableStateOf(false) }
    val startRouteIsCurrent: () -> Boolean = {
        activity.rootNavigationController?.currentBackStackEntry === entry
    }
    fun missingPermissions() = vm.bluetoothPermissionPolicy
        .connectionPermissions()
        .filter { ContextCompat.checkSelfPermission(context, it) != PackageManager.PERMISSION_GRANTED }

    fun permissionMessage(message: Int) {
        activity.uiMessageQueue.publish(message, UiMessageDuration.SHORT, scope = START_ROUTE)
    }

    val requestId = state.bluetoothPermissionRequestId
    fun finishPermissionRequest(step: BluetoothPermissionStep, grants: Map<String, Boolean>? = null) {
        if (!vm.consumeBluetoothPermissionStep(step, requestId) || !startRouteIsCurrent() || grants?.isEmpty() == true) return
        val missing = missingPermissions()
        when {
            missing.isEmpty() -> {
                if (vm.isStartRouteActive) coroutineScope.launch { continueBluetooth.value?.invoke() }
                else pendingBluetoothContinuation.value = true
            }
            missing.any { grants?.get(it) == false && !activity.shouldShowRequestPermissionRationale(it) } ->
                vm.setBluetoothPermissionStep(BluetoothPermissionStep.SETTINGS)
            else -> permissionMessage(R.string.bluetooth_permission_denied)
        }
    }

    val btPermissionLauncher = key(requestId) {
        rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { grants ->
            finishPermissionRequest(BluetoothPermissionStep.REQUESTING, grants)
        }
    }
    val permissionSettingsLauncher = key(requestId) {
        rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
            finishPermissionRequest(BluetoothPermissionStep.IN_SETTINGS)
        }
    }
    val btEnableLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        if (vm.consumeBluetoothEnableRequest() && startRouteIsCurrent() && vm.isBtEnabled()) {
            if (vm.isStartRouteActive) coroutineScope.launch { continueBluetooth.value?.invoke() }
            else pendingBluetoothContinuation.value = true
        }
    }
    val searchTimedOut = rememberSaveable(state.usbSelected) { mutableStateOf(false) }
    val launchAssociation = rememberBluetoothAssociationLauncher(
        activity, vm.bluetoothSetup,
        onError = { activity.uiMessageQueue.publish(R.string.bluetooth_setup_failed, UiMessageDuration.LONG, scope = START_ROUTE) },
        onTimeout = { if (startRouteIsCurrent()) searchTimedOut.value = true },
        onSelection = vm::onCompanionSelected,
    )
    val checkBluetoothConfiguration: () -> Unit = {
        when {
            !vm.isStartRouteActive || vm.selectedUsbDevice() != null -> Unit
            !vm.isBtEnabled() -> {
                vm.markBluetoothEnableRequested()
                btEnableLauncher.launch(Intent(android.bluetooth.BluetoothAdapter.ACTION_REQUEST_ENABLE))
            }
            else -> vm.startBluetoothConnection {
                if (vm.bluetoothSetup.supportsSystemPicker) launchAssociation()
                else vm.showPairedDevices()
            }
        }
    }
    fun requestBluetoothPermissions(explain: Boolean) {
        val missing = missingPermissions()
        when {
            missing.isEmpty() -> {
                vm.clearBluetoothPermission()
                checkBluetoothConfiguration()
            }
            explain && missing.any(activity::shouldShowRequestPermissionRationale) ->
                vm.setBluetoothPermissionStep(BluetoothPermissionStep.RATIONALE)
            else -> {
                vm.setBluetoothPermissionStep(BluetoothPermissionStep.REQUESTING)
                btPermissionLauncher.launch(missing.toTypedArray())
            }
        }
    }

    fun openBluetoothSettings() {
        try {
            activity.startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS))
        } catch (_: ActivityNotFoundException) {
            permissionMessage(R.string.bluetooth_system_settings_unavailable)
        } catch (_: SecurityException) {
            permissionMessage(R.string.bluetooth_system_settings_unavailable)
        }
    }

    fun openPermissionSettings() {
        vm.setBluetoothPermissionStep(BluetoothPermissionStep.IN_SETTINGS)
        try {
            permissionSettingsLauncher.launch(
                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null)),
            )
        } catch (_: ActivityNotFoundException) {
            vm.clearBluetoothPermission()
            permissionMessage(R.string.bluetooth_settings_unavailable)
        } catch (_: SecurityException) {
            vm.clearBluetoothPermission()
            permissionMessage(R.string.bluetooth_settings_unavailable)
        }
    }

    SideEffect { continueBluetooth.value = checkBluetoothConfiguration }
    val requestUsbPermissionOrConnect = ConnectionEntryEffect(entry, activity, vm) {
        pendingBluetoothContinuation.value = false
        searchTimedOut.value = false
    }
    fun refreshPairedDevices() {
        if (vm.uiState.value.bluetoothDevices == null) return
        if (missingPermissions().isEmpty()) vm.showPairedDevices()
        else {
            vm.dismissBluetoothDevices()
            permissionMessage(R.string.bluetooth_permission_denied)
        }
    }
    val resumeStartRoute: () -> Unit = {
        val visibleStart = startRouteIsCurrent()
        if (visibleStart && vm.isStartRouteActive && pendingBluetoothContinuation.value) {
            pendingBluetoothContinuation.value = false
            coroutineScope.launch { continueBluetooth.value?.invoke() }
        }
        if (visibleStart) {
            vm.resumePendingBluetoothBond()
            refreshPairedDevices()
        }
    }

    DisposableEffect(lifecycle, context, vm) {
        val btReceiver = object : BroadcastReceiver() {
            override fun onReceive(c: Context, intent: Intent) {
                val device = IntentCompat.getParcelableExtra(intent, BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java) ?: return
                vm.onBondStateChanged(device)
                refreshPairedDevices()
            }
        }
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                resumeStartRoute()
            }
        }
        ContextCompat.registerReceiver(context, btReceiver, IntentFilter(BluetoothDevice.ACTION_BOND_STATE_CHANGED), ContextCompat.RECEIVER_EXPORTED)
        lifecycle.addObserver(observer)
        if (lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) resumeStartRoute()
        onDispose {
            lifecycle.removeObserver(observer)
            runCatching { context.unregisterReceiver(btReceiver) }
        }
    }
    val showTimeout = searchTimedOut.value && !state.usbSelected
    SideEffect {
        onBannerBlocked(showTimeout || state.bluetoothDevices != null || state.bluetoothPermissionStep != null)
    }
    SecuComposeTheme {
        if (showTimeout) {
            ConfirmationDialog(
                title = R.string.bluetooth_search_timeout_title,
                message = R.string.bluetooth_search_timeout_message,
                confirmLabel = R.string.retry,
                onConfirm = {
                    searchTimedOut.value = false
                    requestBluetoothPermissions(explain = true)
                },
                onCancel = { searchTimedOut.value = false },
            )
        }
        StartScreenContent(
            state,
            StartScreenActions(
                onAppUpdate = onAppUpdate,
                onUsbSelected = vm::selectUsb,
                onConnectOrCancel = { inProgress ->
                    if (inProgress) vm.cancelConnection()
                    else if (vm.selectedUsbDevice() != null) requestUsbPermissionOrConnect(vm.selectedUsbDevice())
                    else if (vm.uiState.value.bluetoothPermissionStep == null && requestId == vm.uiState.value.bluetoothPermissionRequestId) {
                        requestBluetoothPermissions(explain = true)
                    }
                },
                onDashboards = onDashboards,
                onFirmware = { if (vm.prepareFirmwareNavigation()) activity.openFirmwareTools() },
                onLogs = { activity.openLogs() }, onSettings = { activity.openSettings() },
                onBluetoothDeviceSelected = { address -> vm.selectBluetoothDevice(address) },
                onBluetoothSheetDismissed = vm::dismissBluetoothDevices,
                onOpenBluetoothSettings = ::openBluetoothSettings,
                onPermissionConfirmed = {
                    when (vm.uiState.value.bluetoothPermissionStep) {
                        BluetoothPermissionStep.RATIONALE -> requestBluetoothPermissions(explain = false)
                        BluetoothPermissionStep.SETTINGS -> openPermissionSettings()
                        else -> Unit
                    }
                },
                onPermissionCancelled = vm::clearBluetoothPermission,
            ),
        )
    }
}

@Composable
internal fun ConnectionEntryEffect(
    entry: NavBackStackEntry,
    activity: MainActivity,
    vm: StartScreenViewModel = viewModel(
        viewModelStoreOwner = entry,
        factory = activity.defaultViewModelProviderFactory,
        extras = entry.defaultViewModelCreationExtras,
    ),
    onLeave: () -> Unit = {},
): (UsbDevice?) -> Unit {
    val context = LocalContext.current
    val lifecycle = entry.lifecycle
    val scope = rememberCoroutineScope()
    val connectAutomatically: suspend () -> Unit = {
        if (vm.isStartRouteActive && lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
            try {
                activity.autoLaunch.connectOnStart {
                    if (!vm.uiState.value.usbDeviceDetected) {
                        activity.uiMessageQueue.publish(R.string.auto_connect_bluetooth_unavailable, UiMessageDuration.LONG)
                    }
                }
            } catch (_: IOException) {
                activity.uiMessageQueue.publish(R.string.preferences_storage_error, UiMessageDuration.LONG)
            }
        }
    }
    val requestUsbPermission: (UsbPermissionRequest) -> Unit = { request ->
        val usbManager = context.getSystemService(Context.USB_SERVICE) as UsbManager
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0
        val permissionIntent = Intent("org.secu3.android.USB_PERMISSION")
            .setPackage(context.packageName)
            .setData(Uri.parse("secu3droid://usb-permission/${request.token}"))
            .putExtra("usb_permission_token", request.token)
        try {
            usbManager.requestPermission(request.device, PendingIntent.getBroadcast(context, request.token.hashCode(), permissionIntent, flags))
        } catch (_: SecurityException) {
            vm.cancelUsbPermissionRequest(request.token)
        }
    }
    val synchronizeUsb: () -> Unit = {
        vm.synchronizeUsbAttachments(allowPrompt = !activity.lockedDashboard)?.let(requestUsbPermission)
    }
    DisposableEffect(entry, activity, vm) {
        val bluetoothReceiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                if (intent.getIntExtra(BluetoothAdapter.EXTRA_STATE, BluetoothAdapter.ERROR) == BluetoothAdapter.STATE_ON) {
                    scope.launch { connectAutomatically() }
                }
            }
        }
        val usbPermissionReceiver = object : BroadcastReceiver() {
            override fun onReceive(c: Context, intent: Intent) {
                if (intent.action != "org.secu3.android.USB_PERMISSION") return
                val device = IntentCompat.getParcelableExtra(intent, UsbManager.EXTRA_DEVICE, UsbDevice::class.java) ?: return
                vm.completeUsbPermissionRequest(
                    device,
                    intent.getStringExtra("usb_permission_token") ?: return,
                    intent.getBooleanExtra(UsbManager.EXTRA_PERMISSION_GRANTED, false),
                )
            }
        }
        activity.setStartRouteActivityHandler {
            val current = activity.rootNavigationController?.currentBackStackEntry === entry
            vm.onStartRouteActive(current)
            if (!current) onLeave()
        }
        activity.setStartRouteForegroundHandler(vm::onStartActivityForegrounded)
        ContextCompat.registerReceiver(context, bluetoothReceiver, IntentFilter(BluetoothAdapter.ACTION_STATE_CHANGED), ContextCompat.RECEIVER_EXPORTED)
        ContextCompat.registerReceiver(context, usbPermissionReceiver, IntentFilter("org.secu3.android.USB_PERMISSION"), ContextCompat.RECEIVER_NOT_EXPORTED)
        activity.setConnectionRefreshHandler {
            synchronizeUsb()
            scope.launch { connectAutomatically() }
        }
        onDispose {
            if (!activity.isChangingConfigurations) vm.onStartRouteActive(false)
            activity.setStartRouteForegroundHandler(null)
            activity.setStartRouteActivityHandler(null)
            activity.setConnectionRefreshHandler(null)
            runCatching { context.unregisterReceiver(bluetoothReceiver) }
            runCatching { context.unregisterReceiver(usbPermissionReceiver) }
        }
    }
    LaunchedEffect(entry, activity, vm, activity.lockedDashboard) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            vm.autoConnectEnabled.collect { enabled ->
                synchronizeUsb()
                if (enabled) connectAutomatically()
            }
        }
    }
    return { device -> if (device != null) vm.requestUsbConnection(device)?.let(requestUsbPermission) }
}
