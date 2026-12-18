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
import org.secu3.android.ui.compose.SecuComposeTheme
import org.secu3.android.ui.compose.rememberBluetoothAssociationLauncher
import org.secu3.android.R
import org.secu3.android.ui.messages.UiMessageDuration
import kotlinx.coroutines.launch
import java.io.IOException


@Composable
internal fun StartRoute(entry: NavBackStackEntry, activity: MainActivity) {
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
        .connectionPermissions(systemPicker = vm.bluetoothSetup.supportsSystemPicker)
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
    val launchAssociation = rememberBluetoothAssociationLauncher(activity, vm.bluetoothSetup, {
        activity.uiMessageQueue.publish(R.string.bluetooth_setup_failed, UiMessageDuration.LONG)
    }, vm::onCompanionSelected)
    val checkBluetoothConfiguration: () -> Unit = {
        when {
            !vm.isStartRouteActive || vm.selectedUsbDevice() != null -> Unit
            !vm.isBtEnabled() -> {
                vm.markBluetoothEnableRequested()
                btEnableLauncher.launch(Intent(android.bluetooth.BluetoothAdapter.ACTION_REQUEST_ENABLE))
            }
            !vm.bluetoothSetup.supportsSystemPicker && !vm.isLocationEnabled() -> {
                vm.markLocationSettingsLaunched()
                context.startActivity(Intent(android.provider.Settings.ACTION_LOCATION_SOURCE_SETTINGS))
            }
            else -> vm.startBluetoothConnection {
                if (vm.bluetoothSetup.supportsSystemPicker) launchAssociation(null)
                else vm.startBtDiscovery()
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
    }
    val resumeStartRoute: () -> Unit = {
        activity.applyKeepScreenOnPreference()
        val visibleStart = startRouteIsCurrent()
        if (visibleStart && vm.isStartRouteActive && pendingBluetoothContinuation.value) {
            pendingBluetoothContinuation.value = false
            coroutineScope.launch { continueBluetooth.value?.invoke() }
        }
        if (visibleStart) vm.resumePendingBluetoothBond()
        if (vm.locationSettingsReturned()) coroutineScope.launch { continueBluetooth.value?.invoke() }
        val scanPermissions = vm.bluetoothPermissionPolicy.discoveryPermissions()
        val hasScanPermissions = scanPermissions.all {
            ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED
        }
        vm.resumeBtDiscoveryIfPickerVisible(hasScanPermissions)
    }

    DisposableEffect(lifecycle, context, vm) {
        val btReceiver = object : BroadcastReceiver() {
            override fun onReceive(c: Context, intent: Intent) {
                val device = IntentCompat.getParcelableExtra(intent, BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java) ?: return
                when (intent.action) {
                    BluetoothDevice.ACTION_FOUND -> vm.addDiscoveredDevice(device)
                    BluetoothDevice.ACTION_BOND_STATE_CHANGED -> vm.onBondStateChanged(device)
                }
            }
        }
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                resumeStartRoute()
            }
            if (event == Lifecycle.Event.ON_PAUSE) vm.cancelBtDiscovery()
        }
        ContextCompat.registerReceiver(context, btReceiver, IntentFilter().apply {
            addAction(BluetoothDevice.ACTION_FOUND); addAction(BluetoothDevice.ACTION_BOND_STATE_CHANGED)
        }, ContextCompat.RECEIVER_EXPORTED)
        lifecycle.addObserver(observer)
        if (lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) resumeStartRoute()
        onDispose {
            lifecycle.removeObserver(observer)
            runCatching { context.unregisterReceiver(btReceiver) }
        }
    }
    SecuComposeTheme {
        StartScreenContent(
            state,
            StartScreenActions(
                onConnectOrCancel = { inProgress ->
                    if (inProgress) vm.cancelConnection()
                    else if (vm.selectedUsbDevice() != null) requestUsbPermissionOrConnect(vm.selectedUsbDevice())
                    else if (vm.uiState.value.bluetoothPermissionStep == null && requestId == vm.uiState.value.bluetoothPermissionRequestId) {
                        requestBluetoothPermissions(explain = true)
                    }
                },
                onLogs = { activity.openLogs() }, onSettings = { activity.openSettings() },
                onBluetoothDeviceSelected = { address -> vm.selectBluetoothDevice(address) },
                onBluetoothSheetDismissed = { vm.cancelBtDiscovery(); vm.dismissBluetoothDevices() },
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
                    if (vm.selectedUsbDevice() == null) {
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
        vm.synchronizeUsbAttachments()?.let(requestUsbPermission)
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
        activity.setUsbAttachmentHandler {
            synchronizeUsb()
            scope.launch { connectAutomatically() }
        }
        onDispose {
            if (!activity.isChangingConfigurations) vm.onStartRouteActive(false)
            activity.setStartRouteForegroundHandler(null)
            activity.setStartRouteActivityHandler(null)
            activity.setUsbAttachmentHandler(null)
            runCatching { context.unregisterReceiver(bluetoothReceiver) }
            runCatching { context.unregisterReceiver(usbPermissionReceiver) }
        }
    }
    LaunchedEffect(entry, activity, vm) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            synchronizeUsb()
            connectAutomatically()
        }
    }
    return { device -> if (device != null) vm.requestUsbConnection(device)?.let(requestUsbPermission) }
}
