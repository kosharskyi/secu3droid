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
package org.secu3.android.ui.home

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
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
    onAppUpdate: (() -> Unit)?, onBannerBlocked: (Boolean) -> Unit,
    onStart: () -> Boolean, onDashboard: () -> Unit, onSensors: () -> Unit,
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
    SideEffect { onBannerBlocked(ui.dialog != null) }
    HomeScreen(
        state = HomeScreenState(
            connectionStatus = ui.connectionStatus,
            firmwareAvailable = ui.firmwareAvailable,
            connectionRunning = vm.isConnectionRunning,
            usbSessionLocked = ui.usbSessionLocked,
            dialog = ui.dialog,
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
            onAppUpdate = onAppUpdate,
        ),
    )
}
