/*
 *    SecuDroid  - An open source, free manager for SECU-3 engine control unit
 *    Copyright (C) 2026 Vitalii O. Kosharskyi. Ukraine, Kyiv
 */
package org.secu3.android.ui.dashboard

import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.os.SystemClock
import android.view.WindowManager
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.secu3.android.R
import org.secu3.android.domain.dashboard.DashboardLayoutRepository.Companion.DEFAULT_DESIGN_ID
import org.secu3.android.ui.DASHBOARD_ROUTE
import org.secu3.android.ui.DASHBOARD_EDITOR_ROUTE
import org.secu3.android.ui.DASHBOARD_EDITOR_PATH
import org.secu3.android.ui.DASHBOARD_SETTINGS_ROUTE
import org.secu3.android.ui.DASHBOARD_TRIP_ROUTE
import org.secu3.android.ui.HOME_ROUTE
import org.secu3.android.ui.MainActivity
import org.secu3.android.utils.prefs.UserPrefs
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking

class DashboardOrientationTest {
    @Test
    fun startupDashboardStaysVisibleOfflineAndBackReturnsToStart() {
        lateinit var prefs: UserPrefs
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            awaitNavigationReady(scenario)
            scenario.onActivity { prefs = it.userPrefs }
        }
        val original = runBlocking { prefs.settings.first().isDashboardModeEnabled }
        try {
            runBlocking { prefs.setDashboardModeEnabled(true) }
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                awaitDashboardUiState(scenario)
                assertDashboardActive(scenario)
                scenario.recreate()
                awaitDashboardUiState(scenario)
                scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
                awaitNavigationReady(scenario)
                scenario.onActivity {
                    assertEquals(org.secu3.android.ui.START_ROUTE, it.rootNavigationController?.currentDestination?.route)
                }
                scenario.recreate()
                awaitNavigationReady(scenario)
                scenario.onActivity {
                    assertEquals(org.secu3.android.ui.START_ROUTE, it.rootNavigationController?.currentDestination?.route)
                }
            }
        } finally {
            runBlocking { prefs.setDashboardModeEnabled(original) }
        }
    }

    @Test
    fun settingsAndEditorShowBarsWithoutReleasingLandscapeOrKeepScreenOn() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            awaitNavigationReady(scenario)
            var keepScreenOnPreference = false
            scenario.onActivity { activity ->
                val prefs = activity.userPrefs
                keepScreenOnPreference = runBlocking { prefs.settings.first().isKeepScreenAliveActive }
                requireNotNull(activity.rootNavigationController).navigate(HOME_ROUTE)
                activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
            }
            awaitConfigurationOrientation(scenario, Configuration.ORIENTATION_PORTRAIT)
            scenario.onActivity { it.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED }
            val homeTimeoutAt = SystemClock.elapsedRealtime() + 10_000L
            var homeSystemBarsMask: Int? = null
            var observedHomeState = "not observed"
            do {
                InstrumentationRegistry.getInstrumentation().waitForIdleSync()
                scenario.onActivity { activity ->
                    val route = activity.rootNavigationController?.currentDestination?.route
                    val bars = systemBarsVisibilityMask(activity)
                    val keepFlag = activity.window.attributes.flags and WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON != 0
                    observedHomeState = "route=$route orientation=${activity.requestedOrientation} bars=$bars keepScreenOn=$keepFlag expectedKeep=$keepScreenOnPreference"
                    if (route == HOME_ROUTE && activity.requestedOrientation == ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED &&
                        (bars and WindowInsetsCompat.Type.statusBars()) != 0 && keepFlag == keepScreenOnPreference
                    ) {
                        homeSystemBarsMask = bars
                    }
                }
                if (homeSystemBarsMask == null) SystemClock.sleep(50L)
            } while (homeSystemBarsMask == null && SystemClock.elapsedRealtime() < homeTimeoutAt)
            assertTrue("Home must settle to normal bars before Dashboard entry ($observedHomeState)", homeSystemBarsMask != null)
            awaitHomeWindowState(scenario, keepScreenOnPreference, requireNotNull(homeSystemBarsMask))
            scenario.onActivity { it.openDashboard() }
            awaitDashboardUiState(scenario)
            assertDashboardActive(scenario)

            scenario.onActivity {
                requireNotNull(it.rootNavigationController).navigate(DASHBOARD_SETTINGS_ROUTE)
            }
            awaitDashboardUiState(scenario, DASHBOARD_SETTINGS_ROUTE)
            assertDashboardActive(scenario, DASHBOARD_SETTINGS_ROUTE)

            scenario.onActivity { requireNotNull(it.rootNavigationController).navigate(DASHBOARD_TRIP_ROUTE) }
            awaitDashboardUiState(scenario, DASHBOARD_TRIP_ROUTE)
            assertDashboardActive(scenario, DASHBOARD_TRIP_ROUTE)
            scenario.onActivity { requireNotNull(it.rootNavigationController).popBackStack() }
            awaitDashboardUiState(scenario, DASHBOARD_SETTINGS_ROUTE)
            scenario.onActivity {
                requireNotNull(it.rootNavigationController).navigate("$DASHBOARD_EDITOR_PATH/$DEFAULT_DESIGN_ID")
            }
            awaitDashboardUiState(scenario, DASHBOARD_EDITOR_ROUTE)
            assertDashboardActive(scenario, DASHBOARD_EDITOR_ROUTE)

            scenario.onActivity { requireNotNull(it.rootNavigationController).popBackStack() }
            awaitDashboardUiState(scenario, DASHBOARD_SETTINGS_ROUTE)
            assertDashboardActive(scenario, DASHBOARD_SETTINGS_ROUTE)

            scenario.onActivity { requireNotNull(it.rootNavigationController).popBackStack() }
            awaitDashboardUiState(scenario)
            assertDashboardActive(scenario)
            scenario.onActivity { requireNotNull(it.rootNavigationController).popBackStack() }
            awaitHomeWindowState(scenario, keepScreenOnPreference, requireNotNull(homeSystemBarsMask))
        }
    }

    @Test
    fun dashboardRestoresLandscapeLockImmersiveBarsAndKeepScreenPolicy() {
        var originalPreference: Boolean? = null
        var preferences: UserPrefs? = null
        try {
            listOf(false, true).forEach { keepScreenOn ->
                ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                    awaitNavigationReady(scenario)
                    lateinit var currentPreferences: UserPrefs
                    scenario.onActivity { currentPreferences = it.userPrefs }
                    preferences = currentPreferences
                    if (originalPreference == null) {
                        originalPreference = runBlocking { currentPreferences.settings.first().isKeepScreenAliveActive }
                    }
                    runBlocking { currentPreferences.setKeepScreenAliveActive(keepScreenOn) }
                    scenario.onActivity { activity ->
                        val host = requireNotNull(activity.rootNavigationController)
                        host.navigate(org.secu3.android.ui.HOME_ROUTE)
                    }
                    InstrumentationRegistry.getInstrumentation().waitForIdleSync()
                    scenario.onActivity { activity ->
                        activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
                    }
                    awaitConfigurationOrientation(scenario, Configuration.ORIENTATION_PORTRAIT)

                    var originalStatusColor = 0
                    var originalNavigationColor = 0
                    var originalLightStatus = false
                    var originalLightNavigation = false
                    var originalBarsBehavior = 0
                    var originalSystemBarsMask = 0
                    scenario.onActivity { activity ->
                        val controller = WindowInsetsControllerCompat(activity.window, activity.window.decorView)
                        originalStatusColor = activity.window.statusBarColor
                        originalNavigationColor = activity.window.navigationBarColor
                        originalLightStatus = controller.isAppearanceLightStatusBars
                        originalLightNavigation = controller.isAppearanceLightNavigationBars
                        originalBarsBehavior = controller.systemBarsBehavior
                        originalSystemBarsMask = systemBarsVisibilityMask(activity)
                        // Large-screen taskbars can be stashed when the Activity is in portrait.
                        assertTrue(originalSystemBarsMask and WindowInsetsCompat.Type.statusBars() != 0)
                        activity.openDashboard()
                    }

                    awaitConfigurationOrientation(scenario, Configuration.ORIENTATION_LANDSCAPE)
                    awaitDashboardUiState(scenario)
                    assertDashboardActive(scenario)
                    scenario.recreate()
                    awaitConfigurationOrientation(scenario, Configuration.ORIENTATION_LANDSCAPE)
                    awaitDashboardUiState(scenario)
                    assertDashboardActive(scenario)

                    scenario.onActivity { activity -> requireNotNull(activity.rootNavigationController).popBackStack() }
                    awaitHomeWindowState(scenario, keepScreenOn, originalSystemBarsMask)
                    scenario.onActivity { activity ->
                        assertEquals(ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED, activity.requestedOrientation)
                        assertEquals(org.secu3.android.ui.HOME_ROUTE, activity.rootNavigationController?.currentDestination?.route)
                        val controller = WindowInsetsControllerCompat(activity.window, activity.window.decorView)
                        assertEquals(originalStatusColor, activity.window.statusBarColor)
                        assertEquals(originalNavigationColor, activity.window.navigationBarColor)
                        assertEquals(originalLightStatus, controller.isAppearanceLightStatusBars)
                        assertEquals(originalLightNavigation, controller.isAppearanceLightNavigationBars)
                        assertEquals(originalBarsBehavior, controller.systemBarsBehavior)
                        assertEquals(originalSystemBarsMask, systemBarsVisibilityMask(activity))
                        val keepScreenOnFlag = activity.window.attributes.flags and WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON != 0
                        assertEquals(keepScreenOn, keepScreenOnFlag)
                    }
                }
            }
        } finally {
            originalPreference?.let { value -> runBlocking { preferences?.setKeepScreenAliveActive(value) } }
        }
    }

    private fun awaitNavigationReady(scenario: ActivityScenario<MainActivity>) {
        val timeoutAt = SystemClock.elapsedRealtime() + 10_000L
        do {
            InstrumentationRegistry.getInstrumentation().waitForIdleSync()
            var ready = false
            scenario.onActivity { ready = it.rootNavigationController?.currentDestination != null }
            if (ready) return
            SystemClock.sleep(50L)
        } while (SystemClock.elapsedRealtime() < timeoutAt)
        throw AssertionError("Navigation did not become ready after preferences loaded")
    }

    private fun assertDashboardActive(scenario: ActivityScenario<MainActivity>, route: String = DASHBOARD_ROUTE) {
        scenario.onActivity { activity ->
            assertEquals(ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE, activity.requestedOrientation)
            assertEquals(route, activity.rootNavigationController?.currentDestination?.route)
            val expectedBars = if (route == DASHBOARD_ROUTE) 0 else primarySystemBarsMask
            assertEquals(expectedBars, systemBarsVisibilityMask(activity) and primarySystemBarsMask)
            assertEquals(
                if (route == DASHBOARD_ROUTE) WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                else WindowInsetsControllerCompat.BEHAVIOR_DEFAULT,
                WindowInsetsControllerCompat(activity.window, activity.window.decorView).systemBarsBehavior,
            )
            assertTrue(activity.window.attributes.flags and WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON != 0)
        }
    }

    private fun systemBarsVisibilityMask(activity: MainActivity): Int {
        // Android can remove its desktop window handle when leaving letterbox mode.
        val types = listOf(
            WindowInsetsCompat.Type.statusBars(),
            WindowInsetsCompat.Type.navigationBars(),
            WindowInsetsCompat.Type.systemOverlays(),
        )
        val insets = ViewCompat.getRootWindowInsets(activity.window.decorView)
        return types.fold(0) { mask, type ->
            if (insets?.isVisible(type) != false) mask or type else mask
        }
    }

    private val primarySystemBarsMask: Int
        get() = WindowInsetsCompat.Type.statusBars() or WindowInsetsCompat.Type.navigationBars()

    private fun awaitDashboardUiState(scenario: ActivityScenario<MainActivity>, route: String = DASHBOARD_ROUTE) {
        val timeoutAt = SystemClock.elapsedRealtime() + 10_000L
        val expectedBars = if (route == DASHBOARD_ROUTE) 0 else primarySystemBarsMask
        var ready = false
        do {
            InstrumentationRegistry.getInstrumentation().waitForIdleSync()
            scenario.onActivity { activity ->
                ready = activity.rootNavigationController?.currentDestination?.route == route &&
                    (systemBarsVisibilityMask(activity) and primarySystemBarsMask) == expectedBars &&
                    activity.window.attributes.flags and WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON != 0
            }
            if (ready) return
            SystemClock.sleep(50L)
        } while (SystemClock.elapsedRealtime() < timeoutAt)
        assertTrue("Dashboard window effects did not become active", ready)
    }

    private fun awaitHomeWindowState(
        scenario: ActivityScenario<MainActivity>,
        keepScreenOn: Boolean,
        expectedSystemBarsMask: Int,
    ) {
        val timeoutAt = SystemClock.elapsedRealtime() + 10_000L
        var ready = false
        var observedState = "not observed"
        do {
            InstrumentationRegistry.getInstrumentation().waitForIdleSync()
            scenario.onActivity { activity ->
                val keepFlag = activity.window.attributes.flags and WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON != 0
                val route = activity.rootNavigationController?.currentDestination?.route
                val requestedOrientation = activity.requestedOrientation
                val visibleMask = systemBarsVisibilityMask(activity)
                observedState = "route=$route, systemBarsMask=$visibleMask " +
                    "(expected=$expectedSystemBarsMask), " +
                    "keepScreenOn=$keepFlag, requestedOrientation=$requestedOrientation"
                ready = route == org.secu3.android.ui.HOME_ROUTE &&
                    visibleMask == expectedSystemBarsMask && keepFlag == keepScreenOn &&
                    requestedOrientation == ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            }
            if (ready) return
            SystemClock.sleep(50L)
        } while (SystemClock.elapsedRealtime() < timeoutAt)
        assertTrue("Home window effects were not restored ($observedState)", ready)
    }

    private fun awaitConfigurationOrientation(
        scenario: ActivityScenario<MainActivity>,
        expectedOrientation: Int,
    ) {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val timeoutAt = SystemClock.elapsedRealtime() + 10_000L
        var actualOrientation = Configuration.ORIENTATION_UNDEFINED
        do {
            instrumentation.waitForIdleSync()
            scenario.onActivity { activity -> actualOrientation = activity.resources.configuration.orientation }
            if (actualOrientation == expectedOrientation) return
            SystemClock.sleep(50L)
        } while (SystemClock.elapsedRealtime() < timeoutAt)
        assertEquals("Activity configuration did not reach requested orientation in time", expectedOrientation, actualOrientation)
    }
}

class DashboardTransportSelectionTest {
    @Test
    fun dashboardDoesNotRequireBluetoothSelection() {
        val scenario = ActivityScenario.launch(MainActivity::class.java)
        var preferences: UserPrefs? = null
        var oldAddress: String? = null
        var oldName: String? = null
        try {
            awaitNavigationReady(scenario)
            scenario.onActivity { preferences = it.userPrefs }
            val userPrefs = requireNotNull(preferences)
            runBlocking {
                val settings = userPrefs.settings.first()
                oldAddress = settings.bluetoothDeviceAddress
                oldName = settings.bluetoothDeviceName
                userPrefs.setBluetoothDevice(null, null)
            }

            scenario.moveToState(Lifecycle.State.STARTED)
            scenario.onActivity { activity ->
                val host = requireNotNull(activity.rootNavigationController)
                host.navigate(HOME_ROUTE)
                host.navigate(DASHBOARD_ROUTE)
            }
            awaitDashboardRouteComposition(scenario)
            // The Activity's RESUMED-only queue consumer is paused, so an old warning stays observable.
            SystemClock.sleep(500)

            var hasBluetoothWarning = false
            scenario.onActivity { activity ->
                hasBluetoothWarning = activity.uiMessageQueue.pending.value.any { it.textRes == R.string.choose_bluetooth_adapter }
            }
            assertFalse(hasBluetoothWarning)
        } finally {
            val address = oldAddress
            val name = oldName
            if (address != null || name != null) {
                runBlocking { preferences?.setBluetoothDevice(address, name) }
            }
            scenario.close()
        }
    }

    private fun awaitDashboardRouteComposition(scenario: ActivityScenario<MainActivity>) {
        val timeoutAt = SystemClock.elapsedRealtime() + 10_000L
        var composed = false
        do {
            InstrumentationRegistry.getInstrumentation().waitForIdleSync()
            scenario.onActivity { activity ->
                composed = activity.rootNavigationController?.currentDestination?.route == DASHBOARD_ROUTE &&
                    activity.requestedOrientation == ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            }
            if (composed) return
            SystemClock.sleep(50L)
        } while (SystemClock.elapsedRealtime() < timeoutAt)
        assertTrue("Dashboard route did not compose while Activity was STARTED", composed)
    }

    private fun awaitNavigationReady(scenario: ActivityScenario<MainActivity>) {
        val timeoutAt = SystemClock.elapsedRealtime() + 10_000L
        var ready = false
        do {
            InstrumentationRegistry.getInstrumentation().waitForIdleSync()
            scenario.onActivity { ready = it.rootNavigationController?.currentDestination != null }
            if (ready) return
            SystemClock.sleep(50L)
        } while (SystemClock.elapsedRealtime() < timeoutAt)
        assertTrue("Navigation did not become ready", ready)
    }
}
