package org.secu3.android.ui

import java.io.IOException
import android.content.Intent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.IntentFilter
import android.hardware.usb.UsbDevice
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
import org.secu3.android.ui.messages.UiMessageQueue
import org.secu3.android.ui.messages.UiMessageDuration
import org.secu3.android.utils.analytics.UsageAnalytics

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    @Inject lateinit var uiMessageQueue: UiMessageQueue
    @Inject lateinit var usageAnalytics: UsageAnalytics
    @Inject lateinit var autoLaunch: AutoLaunchController
    private val viewModel: MainActivityViewModel by viewModels()
    internal val userPrefs get() = viewModel.prefs
    private var rootNavController: NavHostController? = null
    internal val rootNavigationController: NavHostController? get() = rootNavController
    private var pendingAutomaticToken: String? = null
    private var automaticStartJob: Job? = null
    private var pendingUsbIntentDevice: UsbDevice? = null
    private var startUsbIntentHandler: ((UsbDevice?) -> Unit)? = null
    private var startRouteActivityHandler: ((Boolean) -> Unit)? = null
    private var startRouteForegroundHandler: ((Boolean) -> Unit)? = null
    private var activeComposeRoute: String? = null
    private lateinit var usbReceiver: BroadcastReceiver

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        uiMessageQueue.onActivityAttached()
        registerUsbLifecycle()
        lifecycle.addObserver(LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                processPendingNavigation()
                deliverPendingUsbIntent()
                resumeAutomaticConnection()
            }
        })
        lifecycleScope.launch {
            userPrefs.observeSettings {
                uiMessageQueue.publish(R.string.preferences_storage_error, UiMessageDuration.LONG)
            }.collect { settings ->
                if (!isDashboardActive()) {
                    if (settings.isKeepScreenAliveActive) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                    else window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                }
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
        pendingAutomaticToken = savedInstanceState?.getString(AutoLaunchController.EXTRA_CONNECTION_REQUEST)
            ?: intent.getStringExtra(AutoLaunchController.EXTRA_CONNECTION_REQUEST)
        if (savedInstanceState == null) handleUsbIntent(intent)
        setContent { RootNavigation(this) }
        lifecycleScope.launch {
            viewModel.pendingNavigation.collect { processPendingNavigation() }
        }
    }

    fun openHome() = navigateTo(HOME_ROUTE)
    fun openParameters() = navigateTo(PARAMETERS_ROUTE)
    fun openSettings() = navigateTo(SETTINGS_ROUTE)
    fun openErrors() = navigateTo(ERRORS_ROUTE)
    fun openDiagnostics() {
        if (!isInsideDiagnosticsGraph(rootNavController?.currentDestination)) navigateTo(DIAGNOSTICS_GRAPH_ROUTE)
    }
    fun openLogs() = navigateTo(LOGS_ROUTE)
    fun openFirmware() = navigateTo(FIRMWARE_ROUTE)
    fun openDashboard() = navigateTo(DASHBOARD_ROUTE)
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
        deliverPendingUsbIntent()
    }

    internal fun onRootDestinationChanged(destination: NavDestination?) {
        updateActiveComposeRoute(destination?.route)
        if (lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED) && isDeviceUnlocked()) {
            viewModel.connectionManager.onAppForegrounded()
        } else if (!isDeviceUnlocked()) {
            viewModel.connectionManager.onAppBackgrounded()
        }
        val foregroundAndUnlocked = lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED) && isDeviceUnlocked()
        startRouteActivityHandler?.invoke(rootNavController?.currentDestination?.route == START_ROUTE)
        startRouteForegroundHandler?.invoke(foregroundAndUnlocked)
        viewModel.setConnectionNavigationActive(foregroundAndUnlocked)
        if (foregroundAndUnlocked) {
            reconcileUsbAttachments()
        }
        processPendingNavigation()
        deliverPendingUsbIntent()
    }

    internal fun detachRootNavController(controller: NavHostController) {
        if (rootNavController === controller) rootNavController = null
    }

    private fun processPendingNavigation() {
        if (!lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED) || !isDeviceUnlocked()) return
        val controller = rootNavController ?: return
        val destination = controller.currentDestination ?: return
        val request = viewModel.pendingNavigation.value ?: return
        if (!request.userInitiated && isDashboardRoute(destination.route)) return
        viewModel.completeNavigation(request)
        if (request.automaticHomeOnlyFromStart && destination.route != START_ROUTE) return
        val route = request.route
        if (destination.route == route) return
        when (route) {
            START_ROUTE -> if (!controller.popBackStack(START_ROUTE, inclusive = false)) {
                controller.navigate(START_ROUTE) { popUpTo(controller.graph.id) { inclusive = true }; launchSingleTop = true }
            }
            HOME_ROUTE -> controller.navigate(HOME_ROUTE) {
                popUpTo(controller.graph.id) { inclusive = true }
                launchSingleTop = true
            }
            else -> if (route != DIAGNOSTICS_GRAPH_ROUTE || !isInsideDiagnosticsGraph(destination)) {
                controller.navigate(route) { launchSingleTop = true }
            }
        }
        startRouteActivityHandler?.invoke(controller.currentDestination?.route == START_ROUTE)
        startRouteForegroundHandler?.invoke(lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED) && isDeviceUnlocked())
    }

    internal fun setStartUsbIntentHandler(handler: ((UsbDevice?) -> Unit)?) {
        startUsbIntentHandler = handler
        deliverPendingUsbIntent()
    }

    internal fun setStartRouteActivityHandler(handler: ((Boolean) -> Unit)?) {
        startRouteActivityHandler = handler
        handler?.invoke(rootNavController?.currentDestination?.route == START_ROUTE)
    }

    internal fun setStartRouteForegroundHandler(handler: ((Boolean) -> Unit)?) {
        startRouteForegroundHandler = handler
        handler?.invoke(lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED) && isDeviceUnlocked())
    }

    private fun deliverPendingUsbIntent() {
        if (rootNavController?.currentDestination?.route != START_ROUTE ||
            !lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED) || !isDeviceUnlocked()
        ) return
        val device = pendingUsbIntentDevice ?: return
        val handler = startUsbIntentHandler ?: return
        pendingUsbIntentDevice = null
        handler(device)
    }

    @Suppress("OVERRIDE_DEPRECATION")
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleUsbIntent(intent)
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

    private fun handleUsbIntent(intent: Intent) {
        if (intent.action == ACTION_USB_DEVICE_ATTACHED) {
            val device = IntentCompat.getParcelableExtra(intent, android.hardware.usb.UsbManager.EXTRA_DEVICE, UsbDevice::class.java)
            if (device != null && (rootNavController == null || rootNavController?.currentDestination?.route == START_ROUTE)) {
                if (startUsbIntentHandler != null && lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED) && isDeviceUnlocked()) {
                    startUsbIntentHandler?.invoke(device)
                } else pendingUsbIntentDevice = device
            } else pendingUsbIntentDevice = null
        }
    }

    private fun registerUsbLifecycle() {
        usbReceiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                val device = IntentCompat.getParcelableExtra(intent, UsbManager.EXTRA_DEVICE, UsbDevice::class.java) ?: return
                if (intent.action == UsbManager.ACTION_USB_DEVICE_DETACHED) viewModel.connectionManager.onUsbDeviceDetached(device.deviceId)
            }
        }
        ContextCompat.registerReceiver(this, usbReceiver, IntentFilter(UsbManager.ACTION_USB_DEVICE_DETACHED), ContextCompat.RECEIVER_EXPORTED)
    }

    private fun reconcileUsbAttachments() = viewModel.connectionManager.reconcileUsbAttachments()

    override fun onDestroy() {
        runCatching { unregisterReceiver(usbReceiver) }
        super.onDestroy()
    }

    private companion object {
        const val ACTION_USB_DEVICE_ATTACHED = "android.hardware.usb.action.USB_DEVICE_ATTACHED"
    }
    override fun onResume() {
        super.onResume()
        lifecycleScope.launch { autoLaunch.onAppResumed() }
        if (isDashboardActive()) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        else applyKeepScreenOnPreference()
        if (!isDeviceUnlocked()) {
            automaticStartJob?.cancel()
            startRouteForegroundHandler?.invoke(false)
            viewModel.onConnectionNavigationPaused()
            viewModel.connectionManager.onAppBackgrounded()
            return
        }
        viewModel.connectionManager.onAppForegrounded()
        viewModel.setConnectionNavigationActive(true)
        startRouteActivityHandler?.invoke(rootNavController?.currentDestination?.route == START_ROUTE)
        startRouteForegroundHandler?.invoke(true)
        reconcileUsbAttachments()
        processPendingNavigation()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (!isDeviceUnlocked()) {
            automaticStartJob?.cancel()
            startRouteForegroundHandler?.invoke(false)
            viewModel.onConnectionNavigationPaused()
            viewModel.connectionManager.onAppBackgrounded()
        } else if (hasFocus && lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
            viewModel.connectionManager.onAppForegrounded()
            viewModel.setConnectionNavigationActive(true)
            startRouteActivityHandler?.invoke(rootNavController?.currentDestination?.route == START_ROUTE)
            startRouteForegroundHandler?.invoke(true)
            reconcileUsbAttachments()
            processPendingNavigation()
            deliverPendingUsbIntent()
            resumeAutomaticConnection()
        }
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
        DASHBOARD_ROUTE, DASHBOARD_SETTINGS_ROUTE, DASHBOARD_EDITOR_ROUTE -> true
        else -> false
    }

    private fun isDashboardActive() = isDashboardRoute(activeComposeRoute)

    internal fun applyKeepScreenOnPreference() {
        lifecycleScope.launch {
            try {
                val keepScreenOn = viewModel.prefs.settings.first().isKeepScreenAliveActive
                if (isDashboardActive() || keepScreenOn) {
                    window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                } else {
                    window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: java.io.IOException) {
                uiMessageQueue.publish(R.string.preferences_storage_error, UiMessageDuration.LONG)
            }
        }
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
