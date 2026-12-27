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
package org.secu3.android.ui.settings

import android.app.Instrumentation
import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import org.junit.Assert.assertEquals
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.secu3.android.R
import org.secu3.android.autolaunch.AutoLaunchController
import org.secu3.android.autolaunch.AutoLaunchService
import org.secu3.android.autolaunch.MonitoringState
import org.secu3.android.domain.dashboard.TripComputer
import org.secu3.android.models.InjectionTimingMode
import org.secu3.android.ui.ABOUT_ROUTE
import org.secu3.android.ui.MainActivity
import org.secu3.android.ui.MainActivityViewModel
import org.secu3.android.ui.SETTINGS_ROUTE
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withContext
import org.secu3.android.ui.messages.UiMessageQueue
import org.secu3.android.utils.prefs.IsolatedUserPrefs
import org.secu3.android.utils.prefs.UserPrefs
import java.io.IOException
import java.util.UUID

class SettingsPreferencePersistenceTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    @Test fun sectionResetSurvivesRotationAndOnlyConfirmationWrites() {
        val prefs = compose.activity.userPrefs
        val initial = runBlocking { prefs.settings.first() }
        try {
            runBlocking { prefs.setConnectionRetries(12) }
            compose.onNodeWithTag("start-settings").performClick()
            fun reset(section: Int) {
                val label = compose.activity.getString(R.string.settings_reset_action, compose.activity.getString(section))
                compose.onNodeWithContentDescription(label).performScrollTo().performClick()
            }
            for ((section, message) in listOf(
                R.string.settings_group_auto_launch to R.string.settings_reset_autolaunch,
                R.string.settings_group_instruments to R.string.settings_reset_instrument,
                R.string.settings_group_connection to R.string.settings_reset_connection,
            )) {
                reset(section)
                compose.onNodeWithText(compose.activity.getString(message)).assertExists()
                compose.onNodeWithText(compose.activity.getString(android.R.string.cancel)).performClick()
            }
            assertEquals(12, runBlocking { prefs.settings.first().connectionRetries })
            reset(R.string.settings_group_connection)
            compose.activityRule.scenario.recreate()
            val confirm = compose.onNodeWithText(compose.activity.getString(R.string.settings_reset_confirm))
            confirm.performClick()
            compose.waitUntil(5000) { runBlocking { prefs.settings.first().connectionRetries == 5 } }
            compose.waitForIdle()
            confirm.assertDoesNotExist()
            compose.onNodeWithText(compose.activity.getString(R.string.pref_connection_retries_summary, "5"))
                .performScrollTo().assertIsDisplayed()
        } finally {
            runBlocking {
                prefs.setConnectionRetries(initial.connectionRetries)
                prefs.setBackgroundWorkEnabled(initial.isBackgroundWorkEnabled)
            }
        }
    }

    @Test fun autoLaunchResetClearsInactiveChoicesAndKeepsSettingsOpen() {
        val prefs = compose.activity.userPrefs
        val original = runBlocking { prefs.settings.first() }
        assumeTrue(!original.isDashboardModeEnabled)
        try {
            compose.onNodeWithTag("start-settings").performClick()
            runBlocking {
                prefs.setPowerLaunchEnabled(false)
                prefs.setBootLaunchEnabled(true)
                prefs.setDashboardOverLockscreen(true)
                prefs.setShowTripSummary(false)
                prefs.setAutoConnectEnabled(true)
            }
            val label = compose.activity.getString(
                R.string.settings_reset_action, compose.activity.getString(R.string.settings_group_auto_launch),
            )
            compose.onNodeWithContentDescription(label).performScrollTo().performClick()
            compose.onNodeWithText(compose.activity.getString(R.string.settings_reset_confirm)).performClick()
            compose.waitUntil(5000) { runBlocking { !prefs.settings.first().isBootLaunchEnabled } }
            val saved = runBlocking { prefs.settings.first() }
            assertEquals(false, saved.dashboardOverLockscreen)
            assertEquals(false, saved.isAutoConnectEnabled)
            assertEquals(true, saved.showTripSummary)
            compose.onNodeWithContentDescription(label).performScrollTo().assertIsDisplayed()
        } finally {
            runBlocking {
                prefs.setPowerLaunchEnabled(original.isPowerLaunchEnabled)
                prefs.setBootLaunchEnabled(original.isBootLaunchEnabled)
                prefs.setDashboardOverLockscreen(original.dashboardOverLockscreen)
                prefs.setShowTripSummary(original.showTripSummary)
                prefs.setAutoConnectEnabled(original.isAutoConnectEnabled)
            }
        }
    }

    @Test fun missingServicePreservesConsentUntilRetryCanActuallyStartIt() {
        val controller = compose.activity.autoLaunch
        assumeTrue(controller.hasLaunchPermission())
        val prefs = compose.activity.userPrefs
        val context = compose.activity.applicationContext
        val service = ComponentName(context, AutoLaunchService::class.java)
        val manager = context.packageManager
        val original = runBlocking { prefs.settings.first().isPowerLaunchEnabled }
        val previous = manager.getComponentEnabledSetting(service)
        try {
            runBlocking { controller.setPowerLaunchEnabled(false) }
            manager.setComponentEnabledSetting(
                service, PackageManager.COMPONENT_ENABLED_STATE_DISABLED, PackageManager.DONT_KILL_APP,
            )
            runBlocking { controller.setPowerLaunchEnabled(true) }
            compose.waitUntil(15_000) { controller.monitoringState.value == MonitoringState.Failed }
            assertEquals(true, runBlocking { prefs.settings.first().isPowerLaunchEnabled })
            manager.setComponentEnabledSetting(service, previous, PackageManager.DONT_KILL_APP)
            runBlocking { controller.retryMonitoring() }
            compose.waitUntil(12_000) { controller.monitoringState.value == MonitoringState.Running }
        } finally {
            manager.setComponentEnabledSetting(service, previous, PackageManager.DONT_KILL_APP)
            runBlocking { controller.setPowerLaunchEnabled(original) }
        }
    }

    @Test fun monitoringConfirmsServiceReadinessAndRecoversAfterUnexpectedStop() {
        val controller = compose.activity.autoLaunch
        assumeTrue(controller.hasLaunchPermission())
        val prefs = compose.activity.userPrefs
        val original = runBlocking { prefs.settings.first().isPowerLaunchEnabled }
        val context = compose.activity.applicationContext
        fun awaitState(expected: MonitoringState) {
            compose.waitUntil(12_000) { controller.monitoringState.value == expected }
        }
        try {
            compose.onNodeWithTag("start-settings").performClick()
            runBlocking { controller.setPowerLaunchEnabled(true) }
            awaitState(MonitoringState.Running)
            val service = Intent(context, AutoLaunchService::class.java)
            context.stopService(service)
            awaitState(MonitoringState.Failed)
            assertEquals(true, runBlocking { prefs.settings.first().isPowerLaunchEnabled })
            val retry = compose.onNodeWithText(context.getString(R.string.retry))
            retry.performScrollTo().performClick()
            awaitState(MonitoringState.Running)
            retry.assertDoesNotExist()

            context.stopService(service)
            awaitState(MonitoringState.Failed)
            compose.activityRule.scenario.recreate()
            awaitState(MonitoringState.Running)
            runBlocking { controller.setPowerLaunchEnabled(false) }
            awaitState(MonitoringState.Stopped)
            retry.assertDoesNotExist()
        } finally {
            runBlocking { controller.setPowerLaunchEnabled(original) }
        }
    }

    @Test fun powerLaunchDoesNotRequestNotificationPermission() {
        assumeTrue(Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU)
        assumeTrue("Requires overlay access to enable charger monitoring", compose.activity.autoLaunch.hasLaunchPermission())
        val prefs = compose.activity.userPrefs
        val original = runBlocking { prefs.settings.first() }
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val monitor = instrumentation.addMonitor(
            android.content.IntentFilter("android.content.pm.action.REQUEST_PERMISSIONS"),
            Instrumentation.ActivityResult(0, null),
            true,
        )
        try {
            runBlocking { prefs.setPowerLaunchEnabled(false) }
            compose.onNodeWithTag("start-settings").performClick()
            val toggle = compose.onNodeWithTag("settings-toggle-${R.string.pref_power_launch_key}")
            toggle.performScrollTo().assertIsOff().performClick()
            compose.waitUntil(5_000) { runBlocking { prefs.settings.first().isPowerLaunchEnabled } }
            compose.waitForIdle()
            toggle.assertIsOn()
            assertEquals(0, monitor.hits)
            assertEquals(original.hasRequestedConnectionNotificationPermission,
                runBlocking { prefs.settings.first().hasRequestedConnectionNotificationPermission })
        } finally {
            instrumentation.removeMonitor(monitor)
            runBlocking { prefs.setPowerLaunchEnabled(original.isPowerLaunchEnabled) }
        }
    }

    @Test fun launchSwitchesPersistIndependentlyAcrossActivityRecreation() {
        val prefs = compose.activity.userPrefs
        val original = runBlocking { prefs.settings.first() }
        val boot = "settings-toggle-${R.string.pref_boot_launch_key}"
        val tag = "settings-toggle-${R.string.pref_power_launch_key}"
        try {
            runBlocking {
                prefs.setBootLaunchEnabled(true)
                prefs.setPowerLaunchEnabled(true)
            }
            compose.onNodeWithTag("start-settings").performClick()
            compose.onNodeWithTag(tag).performScrollTo().assertIsOn().performClick()
            compose.waitUntil(5_000) { runBlocking { !prefs.settings.first().isPowerLaunchEnabled } }

            compose.activityRule.scenario.recreate()
            compose.onNodeWithTag(tag).performScrollTo().assertIsOff()
            compose.onNodeWithTag(boot).performScrollTo().assertIsOn().performClick()
            compose.waitUntil(5_000) { runBlocking { !prefs.settings.first().isBootLaunchEnabled } }
            compose.activityRule.scenario.recreate()
            compose.onNodeWithTag(boot).performScrollTo().assertIsOff()
            compose.onNodeWithTag(tag).performScrollTo().assertIsOff()
        } finally {
            runBlocking {
                prefs.setBootLaunchEnabled(original.isBootLaunchEnabled)
                prefs.setPowerLaunchEnabled(original.isPowerLaunchEnabled)
            }
        }
    }

    @Test fun screenWakeChecksItsOwnLaunchSourceAndConsumesEachTokenOnce() {
        val launch = compose.activity.autoLaunch
        val prefs = compose.activity.userPrefs
        val original = runBlocking { prefs.settings.first() }
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val requests = mutableListOf<Intent>()
        val monitor = object : Instrumentation.ActivityMonitor() {
            override fun onStartActivity(intent: Intent): Instrumentation.ActivityResult? {
                if (intent.action != AutoLaunchController.ACTION_OPEN_APP) return null
                requests += intent
                return Instrumentation.ActivityResult(0, null)
            }
        }
        instrumentation.addMonitor(monitor)
        try {
            runBlocking {
                prefs.setBootLaunchEnabled(false)
                prefs.setPowerLaunchEnabled(false)
                launch.onBootCompleted()
                launch.onPowerConnected()
                assertEquals(0, requests.size)
                assertEquals(null, launch.consumeScreenWake(UUID.randomUUID().toString()))
                for (boot in listOf(true, false)) {
                    prefs.setBootLaunchEnabled(boot)
                    prefs.setPowerLaunchEnabled(!boot)
                    suspend fun trigger() {
                        if (boot) launch.onBootCompleted() else launch.onPowerConnected()
                    }
                    requests.clear()
                    trigger()
                    if (!launch.hasLaunchPermission()) {
                        assertEquals(0, requests.size)
                        continue
                    }
                    val first = requireNotNull(requests.single().getStringExtra(AutoLaunchController.EXTRA_SCREEN_WAKE))
                    assertEquals(null, launch.consumeScreenWake("wrong"))
                    assertEquals(boot, requireNotNull(launch.consumeScreenWake(first)).isBootLaunchEnabled)
                    assertEquals(null, launch.consumeScreenWake(first))
                    trigger()
                    val second = requireNotNull(requests.last().getStringExtra(AutoLaunchController.EXTRA_SCREEN_WAKE))
                    prefs.setBootLaunchEnabled(!boot)
                    prefs.setPowerLaunchEnabled(boot)
                    assertEquals(null, launch.consumeScreenWake(second))
                    prefs.setBootLaunchEnabled(boot)
                    prefs.setPowerLaunchEnabled(!boot)
                    assertEquals(null, launch.consumeScreenWake(second))
                }
            }
        } finally {
            instrumentation.removeMonitor(monitor)
            runBlocking {
                prefs.setBootLaunchEnabled(original.isBootLaunchEnabled)
                prefs.setPowerLaunchEnabled(original.isPowerLaunchEnabled)
            }
        }
    }

    @Test fun onlyVerifiedWakeReopensCancelledAdmissionOnResumedActivity() {
        val activity = compose.activity
        val launch = activity.autoLaunch
        org.junit.Assume.assumeTrue(launch.hasLaunchPermission())
        val prefs = activity.userPrefs
        val original = runBlocking { prefs.settings.first() }
        val manager = compose.runOnIdle { ViewModelProvider(activity)[MainActivityViewModel::class.java].connectionManager }
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        lateinit var wake: Intent
        val monitor = object : Instrumentation.ActivityMonitor() {
            override fun onStartActivity(intent: Intent): Instrumentation.ActivityResult? {
                if (intent.action != AutoLaunchController.ACTION_OPEN_APP) return null
                wake = intent
                return Instrumentation.ActivityResult(0, null)
            }
        }
        instrumentation.addMonitor(monitor)
        try {
            runBlocking {
                prefs.setPowerLaunchEnabled(true)
                launch.onPowerConnected()
            }
            var refreshes = 0
            compose.runOnIdle {
                manager.cancelConnection()
                activity.setConnectionRefreshHandler { refreshes++ }
                instrumentation.callActivityOnNewIntent(activity, Intent(AutoLaunchController.ACTION_OPEN_APP))
                assertEquals(true, manager.automaticConnectionCancelled)
                instrumentation.callActivityOnNewIntent(activity, Intent(wake).putExtra(AutoLaunchController.EXTRA_SCREEN_WAKE, "invalid"))
                assertEquals(true, manager.automaticConnectionCancelled)
                instrumentation.callActivityOnNewIntent(activity, wake)
            }
            compose.waitUntil(5_000) { !manager.automaticConnectionCancelled }
            compose.runOnIdle {
                assertEquals(1, refreshes)
                manager.cancelConnection()
                instrumentation.callActivityOnNewIntent(activity, wake)
            }
            compose.runOnIdle {
                assertEquals(true, manager.automaticConnectionCancelled)
                assertEquals(1, refreshes)
            }
        } finally {
            instrumentation.removeMonitor(monitor)
            manager.onAppLaunch()
            runBlocking {
                prefs.setPowerLaunchEnabled(original.isPowerLaunchEnabled)
            }
        }
    }

    @Test fun lockedPanelSurvivesRecreationWithPowerLaunchOff() {
        val prefs = compose.activity.userPrefs
        val original = runBlocking { prefs.settings.first() }
        val panel = compose.onNodeWithTag("settings-toggle-${R.string.pref_dashboard_over_lockscreen_key}")
        val dashboard = compose.onNodeWithTag("settings-toggle-${R.string.pref_dashboard_mode_key}")
        try {
            compose.waitUntil(5_000) { compose.activity.rootNavigationController != null }
            compose.runOnIdle { compose.activity.openSettings() }
            runBlocking {
                prefs.setPowerLaunchEnabled(false)
                prefs.setDashboardOverLockscreen(false)
                prefs.setDashboardModeEnabled(false)
            }
            panel.performScrollTo().assertIsNotEnabled()
            dashboard.performScrollTo().performClick()
            compose.waitUntil(5_000) { runBlocking { prefs.settings.first().isDashboardModeEnabled } }
            panel.performScrollTo().assertIsOff().performClick()
            compose.waitUntil(5_000) { runBlocking { prefs.settings.first().canShowLockedDashboard } }
            compose.activityRule.scenario.recreate()
            panel.performScrollTo().assertIsOn()
            dashboard.performScrollTo().performClick()
            compose.waitUntil(5_000) { runBlocking { !prefs.settings.first().canShowLockedDashboard } }
            panel.performScrollTo().assertIsOn().assertIsNotEnabled()
            dashboard.performScrollTo().performClick()
            compose.waitUntil(5_000) { runBlocking { prefs.settings.first().canShowLockedDashboard } }
            panel.performScrollTo().assertIsOn()
        } finally {
            runBlocking {
                prefs.setDashboardModeEnabled(original.isDashboardModeEnabled)
                prefs.setDashboardOverLockscreen(original.dashboardOverLockscreen)
                prefs.setPowerLaunchEnabled(original.isPowerLaunchEnabled)
            }
        }
    }

    @Test fun dashboardImpliesAutoConnectIndependentlyOfAutoLaunch() {
        val prefs = compose.activity.userPrefs
        val original = runBlocking { prefs.settings.first() }
        val autoConnect = compose.onNodeWithTag("settings-toggle-${R.string.pref_auto_connect_key}")
        val summary = compose.onNodeWithTag("settings-toggle-${R.string.pref_trip_summary_key}")
        val dashboard = compose.onNodeWithTag("settings-toggle-${R.string.pref_dashboard_mode_key}")
        try {
            runBlocking {
                prefs.setPowerLaunchEnabled(false)
                prefs.setAutoConnectEnabled(false)
            }
            compose.onNodeWithTag("start-settings").performClick()
            autoConnect.performScrollTo().assertIsOff()
            summary.performScrollTo().assertIsNotEnabled()
            compose.onNode(
                hasText(compose.activity.getString(R.string.pref_trip_summary_title)) and
                    hasText(compose.activity.getString(R.string.pref_requires_dashboard))
            ).performScrollTo().assertIsDisplayed()
            dashboard.performScrollTo().assertIsOff().performClick()
            compose.waitUntil(5_000) { runBlocking { prefs.settings.first().isDashboardModeEnabled } }
            compose.activityRule.scenario.recreate()
            summary.performScrollTo().assertIsOn().performClick()
            compose.waitUntil(5_000) { runBlocking { !prefs.settings.first().showTripSummary } }
            compose.activityRule.scenario.recreate()
            summary.performScrollTo().assertIsOff()
            autoConnect.performScrollTo().assertIsOn().assertIsNotEnabled()
            compose.onNodeWithText(compose.activity.getString(R.string.pref_auto_connect_forced))
                .performScrollTo().assertIsDisplayed()
            dashboard.performScrollTo().assertIsOn().performClick()
            compose.waitUntil(5_000) { runBlocking { !prefs.settings.first().isAutoConnectEnabled } }
            autoConnect.performScrollTo().assertIsOff().performClick()
            compose.waitUntil(5_000) { runBlocking { prefs.settings.first().isAutoConnectEnabled } }
            compose.activityRule.scenario.recreate()
            autoConnect.performScrollTo().assertIsOn()
            assertEquals(false, runBlocking { prefs.settings.first().isPowerLaunchEnabled })
        } finally {
            runBlocking {
                prefs.setShowTripSummary(original.showTripSummary)
                prefs.setDashboardModeEnabled(original.isDashboardModeEnabled)
                prefs.setPowerLaunchEnabled(original.isPowerLaunchEnabled)
                prefs.setAutoConnectEnabled(original.isAutoConnectEnabled)
            }
        }
    }

    @Test fun usageAnalyticsConsentPersistsAcrossActivityRecreation() {
        val original = runBlocking { compose.activity.userPrefs.settings.first().isUsageAnalyticsEnabled }
        val tag = "settings-toggle-${R.string.pref_usage_analytics_key}"
        try {
            compose.onNodeWithTag("start-settings").performClick()
            compose.waitForIdle()
            val toggle = compose.onNodeWithTag(tag).performScrollTo()
            if (original) toggle.assertIsOn() else toggle.assertIsOff()
            toggle.performClick()
            val changed = !original
            compose.waitUntil(5_000) {
                runBlocking { compose.activity.userPrefs.settings.first().isUsageAnalyticsEnabled == changed }
            }

            compose.activityRule.scenario.recreate()
            compose.waitForIdle()
            val restored = compose.onNodeWithTag(tag).performScrollTo()
            if (changed) restored.assertIsOn() else restored.assertIsOff()
        } finally {
            runBlocking { compose.activity.userPrefs.setUsageAnalyticsEnabled(original) }
            compose.waitForIdle()
        }
    }

    @Test fun connectionRetryDraftSurvivesActivityRecreationWithoutSaving() {
        val persisted = runBlocking {
            compose.activity.userPrefs.settings.first().connectionRetries
        }
        val draft = "31"
        compose.onNodeWithTag("start-settings").performClick()
        compose.waitForIdle()
        assertEquals(SETTINGS_ROUTE, compose.activity.rootNavigationController?.currentDestination?.route)
        compose.onNodeWithText(compose.activity.getString(R.string.pref_connection_retries_title))
            .performScrollTo().performClick()
        compose.onNodeWithTag("settings-connection-retries-input").performTextReplacement(draft)

        compose.activityRule.scenario.recreate()
        compose.waitForIdle()
        compose.onNodeWithTag("settings-connection-retries-input").assertTextEquals(draft)
        compose.onNodeWithText(compose.activity.getString(android.R.string.ok)).assertIsNotEnabled()
        assertEquals(
            "An unfinished retry edit must not update the preference",
            persisted,
            runBlocking { compose.activity.userPrefs.settings.first().connectionRetries },
        )

        compose.onNodeWithText(compose.activity.getString(android.R.string.cancel)).performClick()
        compose.onNodeWithText(compose.activity.getString(R.string.pref_connection_retries_title))
            .performScrollTo().performClick()
        compose.onNodeWithTag("settings-connection-retries-input").assertTextEquals(persisted.toString())
    }

    // Window insets can move the Compose root during recreation without moving the visible row.
    private fun scrollRange() = compose.onNode(hasScrollAction()).fetchSemanticsNode()
        .config[SemanticsProperties.VerticalScrollAxisRange]

    @Test fun aboutStaysOpenWhenNoAppCanOpenLinks() {
        checkAboutLinkFailure(ActivityNotFoundException())
    }

    @Test fun aboutStaysOpenWhenAndroidBlocksLinks() {
        checkAboutLinkFailure(SecurityException())
    }

    private fun checkAboutLinkFailure(failure: RuntimeException) {
        compose.onNodeWithTag("start-settings").performClick()
        compose.onNodeWithText(compose.activity.getString(R.string.pref_about_title)).performScrollTo().performClick()
        val sources = compose.onNodeWithText(compose.activity.getString(R.string.about_sources)).performScrollTo()
        val position = scrollRange().value()
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val monitor = object : Instrumentation.ActivityMonitor() {
            override fun onStartActivity(intent: Intent): Instrumentation.ActivityResult? {
                if (intent.action != Intent.ACTION_VIEW) return null
                assertEquals("https://github.com/kosharskyi/secu3droid", intent.dataString)
                throw failure
            }
        }
        instrumentation.addMonitor(monitor)
        try {
            val messages = compose.activity.uiMessageQueue.pending
            runBlocking {
                // Observe before the click because MainActivity acknowledges messages immediately.
                val reported = async(Dispatchers.Unconfined) {
                    messages.first { list ->
                        list.any { it.textRes == R.string.about_link_unavailable && it.scope == ABOUT_ROUTE }
                    }
                }
                sources.performClick()
                withTimeout(5_000) { reported.await() }
            }
        } finally {
            instrumentation.removeMonitor(monitor)
        }
        sources.assertIsDisplayed()
        assertEquals(position, scrollRange().value(), 0f)
        compose.onNodeWithContentDescription(compose.activity.getString(R.string.back)).performClick()
        compose.runOnIdle {
            assertEquals(SETTINGS_ROUTE, compose.activity.rootNavigationController?.currentDestination?.route)
        }
    }

    @Test fun licensesRestoreReadingPositionAndReturnToAbout() {
        compose.onNodeWithTag("start-settings").performClick()
        compose.onNodeWithText(compose.activity.getString(R.string.pref_about_title)).performScrollTo().performClick()
        val licenses = compose.onNodeWithText(compose.activity.getString(R.string.about_licenses))
        licenses.performScrollTo().performClick()
        fun await(tag: String) {
            compose.waitUntil(5_000) { compose.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty() }
        }
        await("license-list")
        val usb = compose.onNodeWithTag("license-usb-row")
        usb.performScrollTo().performClick()
        await("license-reader")
        compose.onNodeWithTag("license-reader").performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, 200f) }
        val position = scrollRange().value()
        org.junit.Assert.assertTrue(position > 0f)
        compose.activityRule.scenario.recreate()
        await("license-reader")
        assertEquals(position, scrollRange().value(), 1f)
        val back = compose.onNodeWithContentDescription(compose.activity.getString(R.string.back))
        back.performClick()
        await("license-list")
        usb.assertIsDisplayed()
        back.performClick()
        licenses.assertIsDisplayed()
    }

    @Test fun aboutScrollSurvivesRecreationAtStartMiddleAndEnd() {
        compose.onNodeWithTag("start-settings").performClick()
        compose.onNodeWithText(compose.activity.getString(R.string.pref_about_title)).performScrollTo().performClick()
        val viewport = compose.onNodeWithTag("about-viewport").assertIsDisplayed()
        val maximum = scrollRange().maxValue()
        for (target in listOf(0f, maximum / 2, maximum).distinct()) {
            val delta = target - scrollRange().value()
            viewport.performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, delta) }
            assertEquals(target, scrollRange().value(), 0.5f)
            val position = scrollRange().value()
            compose.activityRule.scenario.recreate()
            viewport.assertIsDisplayed()
            assertEquals(position, scrollRange().value(), 0f)
        }
    }

    @Test fun aboutRouteRestoresAfterRecreationAndReturnsToTheSameSettingsPosition() {
        compose.onNodeWithTag("start-settings").performClick()
        val aboutTitle = compose.onNodeWithText(compose.activity.getString(R.string.pref_about_title))
        aboutTitle.performScrollTo()
        val settingsPosition = scrollRange().value()
        aboutTitle.performClick()
        compose.onNodeWithTag("about-viewport").assertIsDisplayed()
        compose.runOnIdle {
            assertEquals(ABOUT_ROUTE, compose.activity.rootNavigationController?.currentDestination?.route)
        }
        val sources = compose.onNodeWithText(compose.activity.getString(R.string.about_sources))
        sources.performScrollTo()
        val aboutPosition = scrollRange().value()

        compose.activityRule.scenario.recreate()
        sources.assertIsDisplayed()
        assertEquals(aboutPosition, scrollRange().value(), 0f)
        compose.onNodeWithContentDescription(compose.activity.getString(R.string.back)).performClick()
        aboutTitle.assertIsDisplayed()
        assertEquals(settingsPosition, scrollRange().value(), 0f)

        aboutTitle.performClick()
        compose.onNodeWithTag("about-viewport").assertIsDisplayed()
        assertEquals(0f, scrollRange().value(), 0f)
        InstrumentationRegistry.getInstrumentation().sendKeyDownUpSync(android.view.KeyEvent.KEYCODE_BACK)
        compose.onNodeWithTag("about-viewport").assertDoesNotExist()
        aboutTitle.assertIsDisplayed()
        assertEquals(settingsPosition, scrollRange().value(), 0f)
        compose.runOnIdle {
            assertEquals(SETTINGS_ROUTE, compose.activity.rootNavigationController?.currentDestination?.route)
        }
    }

    @Test fun tripCalibrationKeepsDraftAndCalculatesFromRefuelling() {
        compose.onNodeWithTag("start-settings").performClick()
        val row = compose.onNodeWithTag("settings-fuel-calibration-row")
        row.performScrollTo().performClick()
        val input = compose.onNodeWithTag("calibration-factor")
        val original = input.fetchSemanticsNode().config[SemanticsProperties.EditableText].text
        val apply = compose.onNodeWithTag("calibration-apply")
        fun save() {
            apply.performClick()
            compose.waitUntil(5_000) { compose.onAllNodesWithTag("calibration-apply").fetchSemanticsNodes().isEmpty() }
        }
        input.performTextReplacement("1.51")
        apply.assertIsNotEnabled()
        input.performTextReplacement("1,000")
        save()
        try {
            row.performScrollTo().performClick()
            compose.onNodeWithTag("calibration-refill").performScrollTo().performClick()
            compose.onNodeWithTag("calibration-used").performScrollTo().performTextReplacement("36,04")
            compose.onNodeWithTag("calibration-filled").performScrollTo().performTextReplacement("40.00")
            compose.activityRule.scenario.recreate()
            compose.waitForIdle()
            val formatted = compose.activity.getString(R.string.fuel_calibration_result, 1.11f, 11f)
            compose.onNodeWithTag("calibration-result").performScrollTo().assertTextEquals(formatted)
            save()
            compose.activityRule.scenario.recreate()
            compose.waitForIdle()
            row.performScrollTo().assertTextContains(compose.activity.getString(R.string.fuel_calibration_summary, 1.11f, 11f))
        } finally {
            if (compose.onAllNodesWithTag("calibration-apply").fetchSemanticsNodes().isNotEmpty()) {
                compose.onNodeWithText(compose.activity.getString(android.R.string.cancel)).performClick()
            }
            row.performScrollTo().performClick()
            input.performTextReplacement(original)
            save()
        }
    }

    @Test fun fuelFlowCalibrationSavesThroughSettingsAndSurvivesActivityRecreation() {
        val initial = runBlocking { compose.activity.userPrefs.settings.first().fuelFlowPulsesPerLitre }
        val saved = if (initial == 8_000) 16_000 else 8_000
        try {
            compose.onNodeWithTag("start-settings").performClick()
            compose.waitForIdle()
            compose.onNodeWithTag("settings-fuel-flow-pulses-per-litre-row").performScrollTo().performClick()
            compose.onNodeWithTag("settings-fuel-flow-pulses-per-litre-input").performTextClearance()
            compose.onNodeWithTag("settings-fuel-flow-pulses-per-litre-input").performTextInput(saved.toString())
            compose.onNodeWithText(compose.activity.getString(android.R.string.ok)).performClick()
            compose.waitUntil(5_000) {
                runBlocking { compose.activity.userPrefs.settings.first().fuelFlowPulsesPerLitre == saved }
            }
            compose.activityRule.scenario.recreate()
            compose.waitForIdle()
            compose.onNodeWithTag("settings-fuel-flow-pulses-per-litre-row").assertIsDisplayed()
            compose.onNodeWithText(saved.toString(), substring = true).assertIsDisplayed()
        } finally {
            runBlocking { compose.activity.userPrefs.setFuelFlowPulsesPerLitre(initial) }
        }
    }

    @Test fun injectionTimingConventionPersistsFromInstrumentSettings() {
        val prefs = compose.activity.userPrefs
        val original = runBlocking { prefs.settings.first().injectionTimingMode }
        try {
            runBlocking { prefs.setInjectionTimingMode(InjectionTimingMode.Btdc360) }
            compose.onNodeWithTag("start-settings").performClick()
            val row = compose.onNodeWithTag("injection-timing-mode-row")
            row.performScrollTo().assertTextContains(compose.activity.getString(R.string.injection_timing_btdc_360))
            row.performClick()
            val option = "injection-timing-mode-atdc_360"
            compose.onNodeWithTag(option).performClick()
            compose.waitUntil(5_000) { compose.onAllNodesWithTag(option).fetchSemanticsNodes().isEmpty() }
            assertEquals(InjectionTimingMode.Atdc360, runBlocking { prefs.settings.first().injectionTimingMode })

            compose.activityRule.scenario.recreate()
            row.performScrollTo().assertTextContains(compose.activity.getString(R.string.injection_timing_atdc_360))
        } finally {
            runBlocking { prefs.setInjectionTimingMode(original) }
        }
    }

    @Test fun fuelFlowSaveFailureKeepsEditorOpenAndReportsStorageError() = runBlocking {
        val base = InstrumentationRegistry.getInstrumentation().targetContext
        val fixture = IsolatedUserPrefs(base, "fuel-flow-failure-${UUID.randomUUID()}")
        val failingStore = object : DataStore<Preferences> {
            override val data = fixture.dataStore.data
            override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences): Preferences =
                throw IOException("write failed")
        }
        val messages = UiMessageQueue()
        val store = ViewModelStore()
        lateinit var viewModel: SettingsViewModel
        try {
            withContext(Dispatchers.Main) {
                val prefs = UserPrefs(base, failingStore)
                val analytics = org.secu3.android.utils.analytics.UsageAnalytics(base, prefs)
                viewModel = SettingsViewModel(
                    prefs, messages, analytics, compose.activity.autoLaunch, TripComputer(failingStore),
                    ViewModelProvider(compose.activity)[MainActivityViewModel::class.java].connectionManager,
                )
                store.put("fuel-flow-failure", viewModel)
                viewModel.showDialog(SettingsDialog.FuelFlowPulsesPerLitre)
            }
            withTimeout(5_000) { viewModel.state.first { it != null } }
            withContext(Dispatchers.Main) { viewModel.saveFuelFlowPulsesPerLitre("8000") }
            withTimeout(5_000) { messages.pending.first { list -> list.any { it.textRes == R.string.preferences_storage_error } } }
            assertEquals(SettingsDialog.FuelFlowPulsesPerLitre, viewModel.dialog.value)
            assertEquals(16_000, fixture.prefs.settings.first().fuelFlowPulsesPerLitre)
        } finally {
            withContext(Dispatchers.Main) { store.clear() }
            fixture.close()
        }
    }
}
