package org.secu3.android.ui.home

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavBackStackEntry
import org.secu3.android.R
import org.secu3.android.ui.MainActivity
import org.secu3.android.ui.HOME_ROUTE
import org.secu3.android.ui.messages.UiMessageDuration

@Composable
internal fun HomeRoute(
    entry: NavBackStackEntry, activity: MainActivity, activeRoute: String?,
    onAppUpdate: () -> Unit, onStart: () -> Boolean, onDashboard: () -> Unit, onSensors: () -> Unit,
    onParameters: () -> Unit, onErrors: () -> Unit, onLogs: () -> Unit,
    onSettings: () -> Unit, onFirmware: () -> Unit, onDiagnostics: () -> Unit,
) {
    val vm: HomeViewModel = viewModel(viewModelStoreOwner = entry, factory = activity.defaultViewModelProviderFactory, extras = entry.defaultViewModelCreationExtras)
    val ui by vm.uiState.collectAsStateWithLifecycle()
    val firmware by vm.firmwareInfo.collectAsStateWithLifecycle()
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var resumed by remember { mutableStateOf(lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) }
    DisposableEffect(lifecycle, vm) {
        val observer = LifecycleEventObserver { _, _ ->
            resumed = lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    BackHandler(enabled = resumed) {
        if (!ui.usbSessionLocked) {
            if (vm.isConnectionRunning) vm.requestExit() else vm.confirmExit()
        }
    }
    LaunchedEffect(vm, resumed, activeRoute) {
        if (!resumed) return@LaunchedEffect
        vm.returnToStart.collect { shouldReturn ->
            if (shouldReturn && onStart()) vm.consumeReturnToStart()
        }
    }
    var bannerTag by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(resumed, activeRoute, ui.releaseChecked) {
        bannerTag = if (resumed && activeRoute == HOME_ROUTE && ui.releaseChecked) vm.pendingBannerTag() else null
    }
    HomeScreen(
        state = HomeScreenState(
            connectionStatus = ui.connectionStatus,
            firmwareAvailable = ui.firmwareAvailable,
            connectionRunning = vm.isConnectionRunning,
            usbSessionLocked = ui.usbSessionLocked,
            dialog = ui.dialog,
            releaseTag = ui.releaseTag,
            showBanner = resumed && activeRoute == HOME_ROUTE && bannerTag != null && bannerTag == ui.releaseTag,
        ),
        actions = HomeScreenActions(
            onDashboard = onDashboard, onSensors = onSensors, onParameters = onParameters,
            onErrors = onErrors, onLogs = onLogs, onSettings = onSettings, onFirmware = onFirmware,
            onExitImmediately = vm::confirmExit, onExitRequested = vm::requestExit,
            onExitCancelled = vm::dismissDialog, onExitConfirmed = vm::confirmExit,
            onDiagnosticsRequested = vm::requestDiagnostics,
            onDialogDismissed = vm::dismissDialog,
            onDiagnosticsConfirmed = {
                vm.dismissDialog()
                if (firmware?.isDiagnosticsEnabled == true) onDiagnostics()
                else activity.uiMessageQueue.publish(R.string.diagnostics_not_supported_title, UiMessageDuration.LONG, scope = HOME_ROUTE)
            },
            onBannerShown = vm::markShown,
            onBannerDismissed = {
                bannerTag?.let(vm::markShown)
                bannerTag = null
            },
            onAppUpdate = {
                ui.releaseTag?.let(vm::markShown)
                bannerTag = null
                onAppUpdate()
            },
        ),
    )
}
