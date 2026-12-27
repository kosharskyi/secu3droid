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
package org.secu3.android.ui

import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.secu3.android.utils.prefs.UserPrefs
import org.junit.Assert.assertEquals
import org.junit.Test
import org.secu3.android.R
import org.secu3.android.connection.Connected
import org.secu3.android.connection.ConnectionState
import org.secu3.android.connection.ConnectionTimeout
import org.secu3.android.domain.dashboard.DashboardLayoutRepository.Companion.DEFAULT_DESIGN_ID
import org.secu3.android.connection.Disconnected
import org.secu3.android.connection.Connecting
import org.secu3.android.connection.Reconnecting
import org.secu3.android.connection.UsbAwaitingEcu
import org.secu3.android.connection.UsbReconnecting
import org.secu3.android.connection.UsbReconnectingAwaitingEcu
import org.secu3.android.ui.start.BluetoothPermissionStep
import org.secu3.android.ui.start.StartScreenViewModel

class ActivityNavigationResumeTest {
    @Test fun retryExhaustionMessageIsNotRepeatedOnResume() = withActivity { scenario ->
        scenario.moveToState(Lifecycle.State.STARTED)
        scenario.onActivity { publish(it, ConnectionTimeout) }
        idle()
        scenario.onActivity { activity ->
            val queue = activity.uiMessageQueue
            val message = queue.pending.value.single { it.textRes == R.string.connection_attempts_exhausted }
            queue.acknowledge(message.id)
        }
        scenario.moveToState(Lifecycle.State.RESUMED)
        idle()
        scenario.moveToState(Lifecycle.State.STARTED)
        scenario.onActivity { activity ->
            assertEquals(0, activity.uiMessageQueue.pending.value.count { it.textRes == R.string.connection_attempts_exhausted })
        }
    }

    @Test fun offlineDashboardEditingSurvivesConnectionChanges() = withActivity { scenario ->
        scenario.onActivity { requireNotNull(it.rootNavigationController).navigate(OFFLINE_DASHBOARDS_ROUTE) }
        idle()
        for (route in listOf(OFFLINE_DASHBOARDS_ROUTE, DASHBOARD_EDITOR_ROUTE)) {
            if (route == DASHBOARD_EDITOR_ROUTE) {
                scenario.onActivity {
                    requireNotNull(it.rootNavigationController).navigate("$DASHBOARD_EDITOR_PATH/$DEFAULT_DESIGN_ID")
                }
                idle()
            }
            for (state in listOf(Connected, Disconnected, ConnectionTimeout, UsbReconnecting)) {
                scenario.onActivity { publish(it, state) }
                idle()
                scenario.onActivity { assertRoute(it, route) }
            }
        }
        scenario.onActivity { publish(it, Connected) }
        idle()
        scenario.onActivity {
            assertRoute(it, DASHBOARD_EDITOR_ROUTE)
            requireNotNull(it.rootNavigationController).popBackStack()
        }
        idle()
        scenario.onActivity {
            assertRoute(it, OFFLINE_DASHBOARDS_ROUTE)
            requireNotNull(it.rootNavigationController).popBackStack()
        }
        // Start processes the deferred connection request after its next Compose frame.
        lateinit var controller: androidx.navigation.NavHostController
        scenario.onActivity { controller = requireNotNull(it.rootNavigationController) }
        runBlocking {
            withTimeout(5_000) { controller.currentBackStackEntryFlow.first { it.destination.route == HOME_ROUTE } }
        }
    }

    @Test fun dashboardRoutesFollowDashboardModeAfterRetriesEnd() {
        lateinit var prefs: UserPrefs
        withActivity { scenario -> scenario.onActivity { prefs = it.userPrefs } }
        val original = runBlocking { prefs.settings.first().isDashboardModeEnabled }
        try {
            for (enabled in listOf(false, true)) {
                runBlocking { prefs.setDashboardModeEnabled(enabled) }
                withActivity { scenario ->
                    for (route in listOf(DASHBOARD_ROUTE, DASHBOARD_SETTINGS_ROUTE, DASHBOARD_EDITOR_ROUTE)) {
                        scenario.onActivity { publish(it, Connected) }
                        idle()
                        scenario.onActivity {
                            val controller = requireNotNull(it.rootNavigationController)
                            if (!enabled) it.openDashboard()
                            if (route != DASHBOARD_ROUTE && controller.currentDestination?.route == DASHBOARD_ROUTE) {
                                controller.navigate(DASHBOARD_SETTINGS_ROUTE)
                            }
                            if (route == DASHBOARD_EDITOR_ROUTE) controller.navigate("$DASHBOARD_EDITOR_PATH/$DEFAULT_DESIGN_ID")
                        }
                        idle()
                        scenario.onActivity { publish(it, Reconnecting) }
                        idle()
                        scenario.onActivity { assertRoute(it, route); publish(it, ConnectionTimeout) }
                        idle()
                        scenario.onActivity { assertRoute(it, if (enabled) route else START_ROUTE) }
                    }
                }
            }
        } finally {
            runBlocking { prefs.setDashboardModeEnabled(original) }
        }
    }

    @Test fun dashboardModeAcceptsUsbAndStaysOpenAcrossLossAndRecovery() {
        lateinit var prefs: UserPrefs
        withActivity { scenario -> scenario.onActivity { prefs = it.userPrefs } }
        val original = runBlocking { prefs.settings.first().isDashboardModeEnabled }
        try {
            runBlocking { prefs.setDashboardModeEnabled(true) }
            withActivity { scenario ->
                scenario.onActivity { activity ->
                    assertRoute(activity, DASHBOARD_ROUTE)
                    val entry = requireNotNull(activity.rootNavigationController?.currentBackStackEntry)
                    val vm = ViewModelProvider(
                        entry.viewModelStore, activity.defaultViewModelProviderFactory, entry.defaultViewModelCreationExtras,
                    )[StartScreenViewModel::class.java]
                    assertEquals(true, vm.isStartRouteActive)
                }
                for (state in listOf(Connected, Disconnected, UsbReconnectingAwaitingEcu, Connected)) {
                    scenario.onActivity { publish(it, state) }
                    idle()
                    scenario.onActivity { assertRoute(it, DASHBOARD_ROUTE) }
                }
                scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
                idle()
                scenario.onActivity { assertRoute(it, HOME_ROUTE) }
            }
        } finally {
            runBlocking { prefs.setDashboardModeEnabled(original) }
        }
    }

    @Test fun enablingDashboardInSettingsOpensItOnSuccessfulConnectionFromStart() = withActivity { scenario ->
        lateinit var prefs: UserPrefs
        scenario.onActivity {
            prefs = it.userPrefs
            it.openSettings()
        }
        val original = runBlocking { prefs.settings.first().isDashboardModeEnabled }
        try {
            runBlocking { prefs.setDashboardModeEnabled(true) }
            lateinit var controller: androidx.navigation.NavHostController
            scenario.onActivity { controller = requireNotNull(it.rootNavigationController) }
            runBlocking(Dispatchers.Main) {
                withTimeout(5_000) {
                    controller.currentBackStackEntryFlow.first { it.destination.route == SETTINGS_ROUTE }
                        .lifecycle.currentStateFlow.first { it == Lifecycle.State.RESUMED }
                }
            }
            scenario.onActivity {
                assertRoute(it, SETTINGS_ROUTE)
                it.onBackPressedDispatcher.onBackPressed()
            }
            runBlocking { withTimeout(5_000) { controller.currentBackStackEntryFlow.first { it.destination.route == START_ROUTE } } }
            scenario.onActivity { publish(it, Connecting) }
            idle()
            scenario.onActivity {
                assertRoute(it, START_ROUTE)
                publish(it, Connected)
            }
            runBlocking(Dispatchers.Main) {
                withTimeout(5_000) {
                    controller.currentBackStackEntryFlow.first { it.destination.route == DASHBOARD_ROUTE }
                        .savedStateHandle.getStateFlow(DASHBOARD_WAKE_HANDLED, false).first { it }
                }
            }
            scenario.onActivity {
                assertRoute(it, DASHBOARD_ROUTE)
                assertEquals(null, it.rootNavigationController?.previousBackStackEntry)
            }
        } finally {
            runBlocking { prefs.setDashboardModeEnabled(original) }
        }
    }

    @Test fun queuedNavigationDrainsWhenActivityReturnsToResumed() = withActivity { scenario ->
        scenario.moveToState(Lifecycle.State.STARTED)
        scenario.onActivity { activity ->
            activity.openSettings()
            assertRoute(activity, START_ROUTE)
        }
        scenario.moveToState(Lifecycle.State.RESUMED)
        scenario.onActivity { assertRoute(it, SETTINGS_ROUTE) }
    }

    @Test fun disconnectedReturnsFromFeatureRouteToStartAfterResume() = withActivity { scenario ->
        scenario.onActivity { it.openSettings() }
        scenario.moveToState(Lifecycle.State.STARTED)
        scenario.onActivity { disconnect(it) }
        idle()
        scenario.onActivity { assertRoute(it, SETTINGS_ROUTE) }

        scenario.moveToState(Lifecycle.State.RESUMED)
        scenario.onActivity { assertRoute(it, START_ROUTE) }
    }

    @Test fun latestConnectedOnlyNavigatesHomeFromStart() = withActivity { scenario ->
        scenario.onActivity { it.openSettings() }
        scenario.moveToState(Lifecycle.State.STARTED)
        scenario.onActivity { disconnect(it) }
        idle()
        scenario.onActivity { publish(it, Connected) }
        idle()

        scenario.moveToState(Lifecycle.State.RESUMED)
        scenario.onActivity { assertRoute(it, SETTINGS_ROUTE) }
    }

    @Test fun explicitHomeNavigationWorksFromFeatureRoute() = withActivity { scenario ->
        scenario.onActivity { it.openSettings(); it.openHome() }
        idle()
        scenario.onActivity { assertRoute(it, HOME_ROUTE) }
    }

    @Test fun startViewModelIgnoresBluetoothStartAfterLeavingStart() = withActivity { scenario ->
        scenario.onActivity { activity ->
            val startViewModel = startViewModel(activity)
            assertEquals(true, startViewModel.isStartRouteActive)
            activity.openSettings()
            assertRoute(activity, SETTINGS_ROUTE)
            assertEquals(false, startViewModel.isStartRouteActive)
            startViewModel.startBluetoothConnection()
            assertEquals(false, viewModel(activity).connectionManager.isConnectionRunning)
        }
    }

    @Test fun startViewModelDoesNotForwardUsbScanAfterLeavingStart() = withActivity { scenario ->
        scenario.onActivity { activity ->
            val startViewModel = startViewModel(activity)
            activity.openSettings()
            val manager = viewModel(activity).connectionManager
            assertEquals(null, startViewModel.synchronizeUsbAttachments())
            assertEquals(false, manager.isConnectionRunning)
        }
    }

    @Test fun bluetoothPermissionReturnsAreConsumedOnceAndExpireOnLeave() = withActivity { scenario ->
        scenario.onActivity { activity ->
            startViewModel(activity).setBluetoothPermissionStep(BluetoothPermissionStep.IN_SETTINGS)
        }
        scenario.recreate()
        idle()
        scenario.onActivity { activity ->
            val vm = startViewModel(activity)
            val settingsId = vm.uiState.value.bluetoothPermissionRequestId
            assertEquals(false, vm.consumeBluetoothPermissionStep(BluetoothPermissionStep.REQUESTING, settingsId))
            assertEquals(true, vm.consumeBluetoothPermissionStep(BluetoothPermissionStep.IN_SETTINGS, settingsId))
            assertEquals(false, vm.consumeBluetoothPermissionStep(BluetoothPermissionStep.IN_SETTINGS, settingsId))
            vm.setBluetoothPermissionStep(BluetoothPermissionStep.REQUESTING)
            val oldId = vm.uiState.value.bluetoothPermissionRequestId
            vm.onStartRouteActive(false)
            assertEquals(null, vm.uiState.value.bluetoothPermissionStep)
            vm.onStartRouteActive(true)
            vm.setBluetoothPermissionStep(BluetoothPermissionStep.REQUESTING)
            assertEquals(false, vm.consumeBluetoothPermissionStep(BluetoothPermissionStep.REQUESTING, oldId))
            assertEquals(true, vm.consumeBluetoothPermissionStep(BluetoothPermissionStep.REQUESTING, vm.uiState.value.bluetoothPermissionRequestId))
        }
    }

    @Test fun temporaryActivityBackgroundPreservesStartPermissionContinuations() = withActivity { scenario ->
        scenario.onActivity { activity ->
            val startViewModel = startViewModel(activity)
            startViewModel.setBluetoothPermissionStep(BluetoothPermissionStep.REQUESTING)

            startViewModel.onStartActivityForegrounded(false)

            assertEquals(BluetoothPermissionStep.REQUESTING, startViewModel.uiState.value.bluetoothPermissionStep)
            startViewModel.onStartActivityForegrounded(true)
        }
    }

    @Test fun bluetoothReconnectingKeepsFeatureRoute() = withActivity { scenario ->
        scenario.onActivity { publish(it, Connected) }
        idle()
        scenario.onActivity { it.openSettings(); publish(it, Reconnecting) }
        idle()
        scenario.onActivity { assertRoute(it, SETTINGS_ROUTE) }
    }

    @Test fun handledDisconnectedDoesNotPullUserBackAfterRecreation() = withActivity { scenario ->
        scenario.onActivity { it.openSettings(); disconnect(it) }
        idle()
        scenario.onActivity { assertRoute(it, START_ROUTE); it.openSettings() }

        scenario.recreate()
        idle()
        scenario.onActivity { assertRoute(it, SETTINGS_ROUTE) }
    }

    @Test fun anotherLossReturnsToStartAfterHomeRecovery() = withActivity { scenario ->
        scenario.onActivity { publish(it, Connected) }
        idle()
        scenario.onActivity { assertRoute(it, HOME_ROUTE); publish(it, Disconnected) }
        idle()
        scenario.onActivity { assertRoute(it, START_ROUTE); publish(it, Connected) }
        idle()
        scenario.onActivity { assertRoute(it, HOME_ROUTE) }

        scenario.moveToState(Lifecycle.State.STARTED)
        scenario.onActivity { publish(it, Disconnected) }
        idle()
        scenario.moveToState(Lifecycle.State.RESUMED)
        scenario.onActivity { assertRoute(it, START_ROUTE) }
    }

    @Test fun cableRemovalAfterHandledEcuTimeoutReturnsFromLogsToStart() = withActivity { scenario ->
        scenario.onActivity { disconnect(it); publish(it, UsbReconnectingAwaitingEcu) }
        idle()
        scenario.onActivity { assertRoute(it, START_ROUTE); it.openLogs() }
        idle()
        scenario.onActivity { assertRoute(it, LOGS_ROUTE); publish(it, Disconnected) }
        idle()
        scenario.onActivity { assertRoute(it, START_ROUTE) }
    }

    @Test fun rapidLossAndRecoveryUsesOnlyLatestStateAfterResume() = withActivity { scenario ->
        scenario.onActivity { it.openSettings() }
        scenario.moveToState(Lifecycle.State.STARTED)
        scenario.onActivity { activity ->
            publish(activity, Connected)
            publish(activity, Disconnected)
            publish(activity, UsbAwaitingEcu)
            publish(activity, Connected)
        }
        idle()
        scenario.moveToState(Lifecycle.State.RESUMED)
        idle()
        scenario.onActivity { assertRoute(it, SETTINGS_ROUTE) }
    }

    @Test fun queuedDisconnectedNavigationSurvivesActivityRecreation() = withActivity { scenario ->
        scenario.onActivity { it.openSettings() }
        scenario.moveToState(Lifecycle.State.STARTED)
        scenario.onActivity { disconnect(it) }
        idle()
        scenario.onActivity { activity ->
            assertRoute(activity, SETTINGS_ROUTE)
            assertEquals(null, viewModel(activity).pendingNavigation.value)
        }

        scenario.recreate()
        scenario.moveToState(Lifecycle.State.RESUMED)
        idle()
        scenario.onActivity { activity ->
            assertRoute(activity, START_ROUTE)
            assertEquals(null, viewModel(activity).pendingNavigation.value)
        }
    }

    @Test fun usbHandshakeStatusAfterResumeDoesNotInferAnEstablishedLoss() = withActivity { scenario ->
        scenario.onActivity { it.openSettings() }
        scenario.moveToState(Lifecycle.State.STARTED)
        scenario.onActivity { publish(it, Connected) }
        idle()
        scenario.onActivity { publish(it, Disconnected); publish(it, UsbAwaitingEcu) }
        idle()
        scenario.moveToState(Lifecycle.State.RESUMED)
        scenario.onActivity { assertRoute(it, SETTINGS_ROUTE) }
    }

    @Test fun initialUsbHandshakeTimeoutDoesNotNavigateAwayFromSettings() = withActivity { scenario ->
        scenario.onActivity { it.openSettings(); publish(it, Connecting); publish(it, UsbAwaitingEcu) }
        idle()
        scenario.onActivity { assertRoute(it, SETTINGS_ROUTE) }
    }

    @Test fun establishedUsbRetryStatusReturnsToStartWithoutSessionSnapshot() = withActivity { scenario ->
        scenario.onActivity { it.openSettings(); publish(it, UsbReconnecting) }
        idle()
        scenario.onActivity { assertRoute(it, START_ROUTE) }
    }

    @Test fun connectedReplayDoesNotInterruptFeatureRouteAfterRecreation() = withActivity { scenario ->
        scenario.onActivity { publish(it, Connected) }
        idle()
        scenario.onActivity { assertRoute(it, HOME_ROUTE); it.openSettings() }
        scenario.recreate()
        idle()
        scenario.onActivity { assertRoute(it, SETTINGS_ROUTE) }
    }

    @Test fun pendingHomeIsDiscardedWhenConnectionPreparationRestarts() = withActivity { scenario ->
        scenario.onActivity { it.openSettings() }
        scenario.moveToState(Lifecycle.State.STARTED)
        scenario.onActivity { publish(it, Connected) }
        idle()
        scenario.onActivity { publish(it, Connecting) }
        idle()
        scenario.moveToState(Lifecycle.State.RESUMED)
        scenario.onActivity { assertRoute(it, SETTINGS_ROUTE) }
    }

    private fun withActivity(block: (ActivityScenario<MainActivity>) -> Unit) {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            try {
                scenario.onActivity { disconnect(it) }
                idle()
                block(scenario)
            } finally {
                scenario.onActivity { disconnect(it) }
                idle()
            }
        }
    }

    private fun disconnect(activity: MainActivity) {
        publish(activity, Connecting)
        publish(activity, Disconnected)
    }

    private fun publish(activity: MainActivity, state: ConnectionState) {
        val manager = viewModel(activity).connectionManager
        manager.javaClass.getDeclaredMethod("publishConnectionState", ConnectionState::class.java)
            .apply { isAccessible = true }.invoke(manager, state)
    }

    private fun viewModel(activity: MainActivity) = ViewModelProvider(activity)[MainActivityViewModel::class.java]
    private fun startViewModel(activity: MainActivity): StartScreenViewModel {
        val entry = requireNotNull(activity.rootNavigationController).getBackStackEntry(START_ROUTE)
        return ViewModelProvider(entry.viewModelStore, activity.defaultViewModelProviderFactory, entry.defaultViewModelCreationExtras)[StartScreenViewModel::class.java]
    }
    private fun assertRoute(activity: MainActivity, expected: String) = assertEquals(expected, activity.rootNavigationController?.currentDestination?.route)
    private fun idle() = InstrumentationRegistry.getInstrumentation().waitForIdleSync()
}
