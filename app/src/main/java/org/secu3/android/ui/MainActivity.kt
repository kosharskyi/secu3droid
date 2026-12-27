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

import java.io.IOException
import android.content.Intent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.IntentFilter
import android.hardware.usb.UsbDevice
import android.os.BatteryManager
import android.os.PowerManager
import android.view.View
import android.os.Bundle
import android.view.WindowManager
import android.graphics.drawable.ColorDrawable
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.core.content.IntentCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import android.widget.Toast
import android.os.SystemClock
import android.view.accessibility.AccessibilityManager
import javax.inject.Inject
import android.hardware.usb.UsbManager
import android.app.KeyguardManager
import android.os.Build
import org.secu3.android.R
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.delay
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import androidx.navigation.NavDestination
import androidx.navigation.NavHostController
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.Job
import org.secu3.android.autolaunch.AutoLaunchController
import org.secu3.android.connection.Connected
import org.secu3.android.connection.ConnectionState
import org.secu3.android.domain.firmware.FirmwareTransferService
import org.secu3.android.domain.firmware.FirmwareTransferSession
import org.secu3.android.ui.dashboard.DashboardTransferViewModel
import org.secu3.android.ui.messages.UiMessageQueue
import org.secu3.android.ui.messages.UiMessageDuration
import org.secu3.android.utils.analytics.UsageAnalytics

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    @Inject lateinit var uiMessageQueue: UiMessageQueue
    @Inject lateinit var usageAnalytics: UsageAnalytics
    @Inject internal lateinit var firmwareSession: FirmwareTransferSession
    @Inject lateinit var autoLaunch: AutoLaunchController
    internal val dashboardTransfer: DashboardTransferViewModel by viewModels()
    private val viewModel: MainActivityViewModel by viewModels()
    internal val userPrefs get() = viewModel.prefs
    // This exported Activity accepts a navigation hint only. Never start USB or displace a connection.
    internal val restoreFirmwareTools get() = firmwareSession.restoreTools ||
        (intent.action == FirmwareTransferService.SHOW_FIRMWARE &&
            !viewModel.connectionManager.isConnectionRunning && !viewModel.connectionManager.isConnected)
    private var rootNavController: NavHostController? = null
    internal val rootNavigationController: NavHostController? get() = rootNavController
    private var pendingAutomaticToken: String? = null
    private var automaticStartJob: Job? = null
    private var connectionRefreshHandler: (() -> Unit)? = null
    private var startRouteActivityHandler: (() -> Unit)? = null
    private var startRouteForegroundHandler: ((Boolean) -> Unit)? = null
    private var activeComposeRoute: String? = null
    internal val lockedDashboard get() = viewModel.lockedDashboard
    private var dismissalPending = false
    private var wakingScreen = false
    private var dashboardMode = false
    private lateinit var usbReceiver: BroadcastReceiver

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) { observeScreenPower() }
        }
        uiMessageQueue.onActivityAttached()
        registerUsbLifecycle()
        lifecycle.addObserver(LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                processPendingNavigation()
                resumeAutomaticConnection()
            }
        })
        lifecycleScope.launch {
            userPrefs.observeSettings {
                uiMessageQueue.publish(R.string.preferences_storage_error, UiMessageDuration.LONG)
            }.collect { settings ->
                dashboardMode = settings.isDashboardModeEnabled
            }
        }
        lifecycleScope.launch {
            lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
                while (true) {
                    uiMessageQueue.discardExpired()
                    val message = uiMessageQueue.availableMessages.first { it.isNotEmpty() }.first()
                    if (message.expiresAtMillis <= SystemClock.elapsedRealtime()) {
                        uiMessageQueue.discardExpired()
                        continue
                    }
                    if (lockedDashboard) {
                        uiMessageQueue.acknowledge(message.id)
                        continue
                    }
                    val text = getString(message.textRes)
                    val toast = Toast.makeText(this@MainActivity, text, toastLength(message.duration))
                    try {
                        toast.show()
                        uiMessageQueue.acknowledge(message.id)
                        delay(toastPacingMillis(message.duration))
                    } catch (cancelled: CancellationException) {
                        toast.cancel()
                        throw cancelled
                    }
                }
            }
        }
        if (savedInstanceState == null && intent.action == Intent.ACTION_VIEW) {
            intent.data?.let { dashboardTransfer.open(it, external = true) }
        }
        pendingAutomaticToken = savedInstanceState?.getString(AutoLaunchController.EXTRA_CONNECTION_REQUEST)
            ?: intent.takeUnless { it.action == Intent.ACTION_VIEW }?.getStringExtra(AutoLaunchController.EXTRA_CONNECTION_REQUEST)
        if (savedInstanceState == null && !handleScreenWake(intent)) {
            viewModel.connectionManager.onAppLaunch()
        }
        setContent { RootNavigation(this) }
        lifecycleScope.launch {
            viewModel.pendingNavigation.collect { processPendingNavigation() }
        }
    }

    private fun handleScreenWake(source: Intent): Boolean {
        if (source.action != AutoLaunchController.ACTION_OPEN_APP) return false
        val token = source.getStringExtra(AutoLaunchController.EXTRA_SCREEN_WAKE) ?: return false
        lifecycleScope.launch {
            val settings = try {
                autoLaunch.consumeScreenWake(token)
            } catch (_: IOException) {
                uiMessageQueue.publish(R.string.preferences_storage_error, UiMessageDuration.LONG)
                null
            } ?: return@launch
            if (isFinishing || isDestroyed || restoreFirmwareTools) return@launch
            val route = rootNavController?.currentDestination?.route
            if (route != null && route != START_ROUTE && route != HOME_ROUTE && route != DASHBOARD_ROUTE) return@launch

            viewModel.connectionManager.onAppLaunch()
            val keyguard = getSystemService(KeyguardManager::class.java) ?: return@launch
            val sleeping = getSystemService(PowerManager::class.java)?.isInteractive == false
            if (!lockedDashboard && (sleeping || keyguard.isKeyguardLocked)) {
                setWakeOnResume(true)
                if (settings.canShowLockedDashboard && keyguard.isDeviceLocked) {
                    // Conceal the previous frame until Compose has committed the restricted dashboard.
                    findViewById<View>(android.R.id.content).visibility = View.INVISIBLE
                    viewModel.lockedDashboard = true
                    showDashboardOverKeyguard(true)
                } else {
                    // A dozing display can need the dismissal request even without a visible keyguard.
                    requestUnlock()
                }
            }
            if (settings.isDashboardModeEnabled && (route == START_ROUTE || route == HOME_ROUTE)) {
                rootNavController?.navigate(DASHBOARD_ROUTE) { launchSingleTop = true }
            } else if (connectionEntryVisible() && !viewModel.connectionManager.isConnectionRunning) {
                // Resume may have checked admission before the wake token was validated.
                connectionRefreshHandler?.invoke()
            }
        }
        return true
    }

    @Suppress("DEPRECATION")
    private fun setWakeOnResume(enabled: Boolean) {
        wakingScreen = enabled
        if (Build.VERSION.SDK_INT >= 27) setTurnScreenOn(enabled)
        else if (enabled) window.addFlags(WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON)
        else window.clearFlags(WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON)
    }

    @Suppress("DEPRECATION")
    internal fun showDashboardOverKeyguard(show: Boolean) {
        if (Build.VERSION.SDK_INT >= 27) setShowWhenLocked(show)
        else if (show) window.addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED)
        else window.clearFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED)
    }

    internal fun revealDashboard() {
        findViewById<View>(android.R.id.content).visibility = View.VISIBLE
    }

    internal fun requestUnlock(afterUnlock: () -> Unit = {}) {
        if (dismissalPending) return
        val keyguard = getSystemService(KeyguardManager::class.java) ?: return
        dismissalPending = true
        keyguard.requestDismissKeyguard(this, object : KeyguardManager.KeyguardDismissCallback() {
            override fun onDismissCancelled() { dismissalPending = false }
            override fun onDismissError() { dismissalPending = false }
            override fun onDismissSucceeded() {
                dismissalPending = false
                if (isDestroyed || isFinishing || !isDeviceUnlocked()) return
                updateKeyguard()
                afterUnlock()
            }
        })
    }

    private fun updateKeyguard() {
        if (lockedDashboard && isDeviceUnlocked()) leaveLockedDashboard()
    }

    private fun leaveLockedDashboard() {
        showDashboardOverKeyguard(false)
        viewModel.lockedDashboard = false
        revealDashboard()
    }

    private suspend fun observeScreenPower() {
        val manager = viewModel.connectionManager
        fun isPlugged(intent: Intent?) = (intent?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0) != 0

        var plugged: Boolean
        val batteryReceiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                plugged = isPlugged(intent)
                updateScreenOn(manager.currentConnectionState, plugged)
            }
        }
        val battery = ContextCompat.registerReceiver(
            this, batteryReceiver, IntentFilter(Intent.ACTION_BATTERY_CHANGED), ContextCompat.RECEIVER_NOT_EXPORTED,
        )
        try {
            plugged = isPlugged(battery)
            manager.connectionStateFlow.collect { updateScreenOn(it, plugged) }
        } finally {
            unregisterReceiver(batteryReceiver)
        }
    }

    internal fun updateScreenOn(state: ConnectionState, plugged: Boolean) {
        val flag = WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
        val keepOn = state == Connected || plugged
        if (keepOn == (window.attributes.flags and flag != 0)) return
        if (keepOn) window.addFlags(flag) else window.clearFlags(flag)
    }

    fun openHome() = navigateTo(HOME_ROUTE)
    fun openParameters() = navigateTo(PARAMETERS_ROUTE)
    fun openSettings() = navigateTo(SETTINGS_ROUTE)
    fun openErrors() = navigateTo(ERRORS_ROUTE)
    fun openDiagnostics() {
        if (!isInsideDiagnosticsGraph(rootNavController?.currentDestination)) navigateTo(DIAGNOSTICS_GRAPH_ROUTE)
    }
    fun openLogs() = navigateTo(LOGS_ROUTE)
    fun openFirmwareTools() = navigateTo(FIRMWARE_TOOLS_ROUTE)
    fun openFirmware() = navigateTo(FIRMWARE_ROUTE)
    fun openDashboard() = navigateTo(DASHBOARD_ROUTE)
    internal fun leaveStartupDashboard() {
        if (viewModel.connectionManager.currentConnectionState == Connected) openHome()
        else openStart()
    }
    fun openSensors() = navigateTo(SENSORS_ROUTE)
    internal suspend fun onBackgroundWorkPreferenceChanged(enabled: Boolean) {
        viewModel.connectionManager.onBackgroundWorkPreferenceChanged(enabled)
    }

    internal fun refreshConnectionNotification() {
        viewModel.connectionManager.refreshConnectionNotification()
    }

    fun openStart(): Boolean {
        navigateTo(START_ROUTE)
        return viewModel.pendingNavigation.value?.route != START_ROUTE
    }

    private fun navigateTo(route: String) {
        viewModel.requestNavigation(route)
        processPendingNavigation()
    }

    internal fun attachRootNavController(controller: NavHostController) {
        rootNavController = controller
        processPendingNavigation()
    }

    internal fun onRootDestinationChanged(destination: NavDestination?) {
        updateActiveComposeRoute(destination?.route)
        syncVisibility()
        processPendingNavigation()
    }

    internal fun detachRootNavController(controller: NavHostController) {
        if (rootNavController === controller) rootNavController = null
    }

    private fun processPendingNavigation() {
        if (lockedDashboard || !lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED) || !isDeviceUnlocked()) return
        val controller = rootNavController ?: return
        val destination = controller.currentDestination ?: return
        val request = viewModel.pendingNavigation.value ?: return
        val offlineFirmware = destination.route == FIRMWARE_TOOLS_ROUTE || destination.route == FIRMWARE_EDITOR_ROUTE ||
            destination.route == FIRMWARE_PARAMETERS_ROUTE ||
            (destination.route == PARAMETER_SETTINGS_ROUTE &&
                controller.previousBackStackEntry?.destination?.route == FIRMWARE_PARAMETERS_ROUTE)
        if (firmwareSession.restoreTools && offlineFirmware) {
            viewModel.completeNavigation(request)
            return
        }
        val offlineDashboards = destination.route == OFFLINE_DASHBOARDS_ROUTE ||
            (destination.route == DASHBOARD_EDITOR_ROUTE &&
                controller.previousBackStackEntry?.destination?.route == OFFLINE_DASHBOARDS_ROUTE)
        if (!request.userInitiated && (offlineDashboards || (dashboardMode && isDashboardRoute(destination.route)))) return
        viewModel.completeNavigation(request)
        if (request.automaticHomeOnlyFromStart && destination.route != START_ROUTE) return
        if (!request.userInitiated && request.route == START_ROUTE && offlineFirmware) return
        val route = request.route
        if (destination.route == route) return
        when (route) {
            START_ROUTE -> if (!controller.popBackStack(START_ROUTE, inclusive = false)) {
                controller.navigate(START_ROUTE) { popUpTo(controller.graph.id) { inclusive = true }; launchSingleTop = true }
            }
            HOME_ROUTE -> {
                val target = if (request.automaticHomeOnlyFromStart && dashboardMode) DASHBOARD_ROUTE else HOME_ROUTE
                controller.navigate(target) {
                    popUpTo(controller.graph.id) { inclusive = true }
                    launchSingleTop = true
                }
            }
            else -> if (route != DIAGNOSTICS_GRAPH_ROUTE || !isInsideDiagnosticsGraph(destination)) {
                controller.navigate(route) { launchSingleTop = true }
            }
        }
        startRouteActivityHandler?.invoke()
        startRouteForegroundHandler?.invoke(lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED) && isDeviceUnlocked())
    }

    internal fun setConnectionRefreshHandler(handler: (() -> Unit)?) {
        connectionRefreshHandler = handler
    }

    internal fun setStartRouteActivityHandler(handler: (() -> Unit)?) {
        startRouteActivityHandler = handler
        handler?.invoke()
    }

    internal fun setStartRouteForegroundHandler(handler: ((Boolean) -> Unit)?) {
        startRouteForegroundHandler = handler
        handler?.invoke(connectionEntryVisible())
    }

    @Suppress("OVERRIDE_DEPRECATION")
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (handleScreenWake(intent)) return
        if (lockedDashboard && !isDeviceUnlocked()) return
        if (intent.action == Intent.ACTION_VIEW) {
            intent.data?.let { dashboardTransfer.open(it, external = true) }
            return
        }
        if (intent.action == UsbManager.ACTION_USB_DEVICE_ATTACHED) {
            if (connectionEntryVisible()) {
                connectionRefreshHandler?.invoke()
            }
        } else if (intent.action == Intent.ACTION_MAIN || intent.action == AutoLaunchController.ACTION_OPEN_APP) {
            viewModel.connectionManager.onAppLaunch()
            if (dashboardMode && rootNavController?.currentDestination?.route in listOf(START_ROUTE, HOME_ROUTE)) {
                openDashboard()
            }
        }
        intent.getStringExtra(AutoLaunchController.EXTRA_CONNECTION_REQUEST)?.let { pendingAutomaticToken = it }
        resumeAutomaticConnection()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        pendingAutomaticToken?.let { outState.putString(AutoLaunchController.EXTRA_CONNECTION_REQUEST, it) }
        super.onSaveInstanceState(outState)
    }

    private fun resumeAutomaticConnection() {
        if (pendingAutomaticToken == null || !isDeviceUnlocked() || !lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) return
        if (automaticStartJob?.isActive == true) return
        automaticStartJob = lifecycleScope.launch {
            try {
                while (true) {
                    val token = pendingAutomaticToken ?: break
                    autoLaunch.onAutomaticLaunchResumed(token)
                    if (pendingAutomaticToken == token) pendingAutomaticToken = null
                }
            } catch (_: IOException) {
                uiMessageQueue.publish(R.string.preferences_storage_error, UiMessageDuration.LONG)
            }
        }
    }

    private fun registerUsbLifecycle() {
        usbReceiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                val device = IntentCompat.getParcelableExtra(intent, UsbManager.EXTRA_DEVICE, UsbDevice::class.java) ?: return
                if (intent.action == UsbManager.ACTION_USB_DEVICE_DETACHED) {
                    viewModel.connectionManager.onUsbDeviceDetached(device.deviceId)
                }
                if (connectionEntryVisible()) {
                    connectionRefreshHandler?.invoke()
                }
            }
        }
        ContextCompat.registerReceiver(this, usbReceiver, IntentFilter().apply {
            addAction(UsbManager.ACTION_USB_DEVICE_ATTACHED)
            addAction(UsbManager.ACTION_USB_DEVICE_DETACHED)
        }, ContextCompat.RECEIVER_EXPORTED)
    }

    private fun reconcileUsbAttachments() = viewModel.connectionManager.reconcileUsbAttachments()

    override fun onDestroy() {
        runCatching { unregisterReceiver(usbReceiver) }
        super.onDestroy()
    }

    override fun onResume() {
        super.onResume()
        lifecycleScope.launch { autoLaunch.onAppResumed() }
        updateKeyguard()
        syncVisibility(resumed = true)
        processPendingNavigation()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        updateKeyguard()
        if (hasFocus && wakingScreen) setWakeOnResume(false)
        if (!isDeviceUnlocked() || (hasFocus && lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED))) {
            syncVisibility()
            processPendingNavigation()
            resumeAutomaticConnection()
        }
    }

    private val dashboardVisibleOverLock get() = lockedDashboard && activeComposeRoute == DASHBOARD_ROUTE

    private fun connectionEntryVisible() = lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED) &&
        (isDeviceUnlocked() || dashboardVisibleOverLock)

    private fun syncVisibility(resumed: Boolean = lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
        val unlocked = isDeviceUnlocked()
        val visible = unlocked || dashboardVisibleOverLock
        if (!visible) {
            automaticStartJob?.cancel()
            viewModel.connectionManager.onAppBackgrounded()
        } else if (resumed) {
            viewModel.connectionManager.onAppForegrounded()
            reconcileUsbAttachments()
        }
        startRouteActivityHandler?.invoke()
        startRouteForegroundHandler?.invoke(resumed && visible)
        if (resumed && unlocked) viewModel.setConnectionNavigationActive(true)
        else if (!unlocked) viewModel.onConnectionNavigationPaused()
        else viewModel.setConnectionNavigationActive(false)
    }

    private fun isDeviceUnlocked(): Boolean =
        getSystemService(KeyguardManager::class.java)?.isKeyguardLocked != true

    override fun onPause() {
        automaticStartJob?.cancel()
        viewModel.onConnectionNavigationPaused()
        super.onPause()
    }

    override fun onStop() {
        if (!isChangingConfigurations) startRouteForegroundHandler?.invoke(false)
        viewModel.onConnectionNavigationPaused()
        if (!isChangingConfigurations) {
            viewModel.connectionManager.onAppBackgrounded()
        }
        if (wakingScreen) setWakeOnResume(false)
        if (lockedDashboard && !isChangingConfigurations) leaveLockedDashboard()
        super.onStop()
    }

    internal fun updateActiveComposeRoute(route: String?) {
        if (route != activeComposeRoute) uiMessageQueue.onActiveScopeChanged(route)
        activeComposeRoute = route
    }

    private fun toastLength(duration: UiMessageDuration): Int = when (duration) {
        UiMessageDuration.SHORT -> Toast.LENGTH_SHORT
        UiMessageDuration.LONG -> Toast.LENGTH_LONG
    }

    private fun toastPacingMillis(duration: UiMessageDuration): Long = when (duration) {
        UiMessageDuration.SHORT -> 2_000L
        UiMessageDuration.LONG -> 3_500L
    }.let { nominalMillis ->
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return nominalMillis
        val accessibility = getSystemService(ACCESSIBILITY_SERVICE) as? AccessibilityManager
            ?: return nominalMillis
        accessibility.getRecommendedTimeoutMillis(nominalMillis.toInt(), AccessibilityManager.FLAG_CONTENT_TEXT).toLong()
    }

    internal fun isDashboardRoute(route: String?): Boolean = when (route) {
        DASHBOARD_ROUTE, DASHBOARD_SETTINGS_ROUTE, OFFLINE_DASHBOARDS_ROUTE, DASHBOARD_TRIP_ROUTE, DASHBOARD_EDITOR_ROUTE -> true
        else -> false
    }

    internal fun applyAppearance(dark: Boolean) {
        val color = if (dark) android.graphics.Color.rgb(17, 24, 32) else android.graphics.Color.rgb(243, 246, 250)
        val darkNavigationBar = android.graphics.Color.rgb(17, 24, 32)
        val supportsLightNavigationIcons = android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O
        window.setBackgroundDrawable(ColorDrawable(color))
        window.statusBarColor = color
        window.navigationBarColor = if (dark || !supportsLightNavigationIcons) darkNavigationBar else color
        WindowInsetsControllerCompat(window, window.decorView).apply {
            isAppearanceLightStatusBars = !dark
            isAppearanceLightNavigationBars = !dark && supportsLightNavigationIcons
        }
    }

    private fun isInsideDiagnosticsGraph(destination: NavDestination?): Boolean {
        var current = destination
        while (current != null) {
            if (current.route == DIAGNOSTICS_GRAPH_ROUTE) return true
            current = current.parent
        }
        return false
    }

}
