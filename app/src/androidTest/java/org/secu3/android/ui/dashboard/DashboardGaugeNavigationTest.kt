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
package org.secu3.android.ui.dashboard

import android.graphics.Bitmap
import android.view.KeyEvent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.isDisplayed
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.click
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.onNodeWithText
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.test.platform.app.InstrumentationRegistry
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModelProvider
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getAllSemanticsNodes
import androidx.compose.ui.semantics.getOrNull
import kotlinx.coroutines.runBlocking
import org.secu3.android.connection.BtConnection
import org.secu3.android.connection.Connected
import org.secu3.android.connection.ConnectionTestDriver
import org.secu3.android.connection.Disconnected
import org.secu3.android.models.packets.input.SensorsPacket
import org.secu3.android.ui.MainActivityViewModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.secu3.android.R
import org.secu3.android.domain.dashboard.DashboardLayoutRepository.Companion.DEFAULT_DESIGN_ID
import org.secu3.android.ui.DASHBOARD_EDITOR_ROUTE
import org.secu3.android.ui.DASHBOARD_ROUTE
import org.secu3.android.ui.DASHBOARD_SETTINGS_ROUTE
import org.secu3.android.ui.DASHBOARD_TRIP_ROUTE
import org.secu3.android.ui.HOME_ROUTE
import org.secu3.android.ui.OFFLINE_DASHBOARDS_ROUTE
import org.secu3.android.ui.START_ROUTE
import org.secu3.android.ui.MainActivity
import org.secu3.android.ui.SETTINGS_ROUTE
import java.io.File

class DashboardGaugeNavigationTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Test
    fun startOpensGalleryAndEditorWithoutLiveDashboard() {
        waitForRoute(START_ROUTE)
        composeRule.onNodeWithTag("start-dashboards").performScrollTo().performClick()
        waitForRoute(OFFLINE_DASHBOARDS_ROUTE)
        composeRule.onNodeWithTag("dashboard-thumbnail-$DEFAULT_DESIGN_ID").performClick()
        composeRule.onNodeWithTag("dashboard-close-preview").assertIsDisplayed()
        composeRule.activityRule.scenario.recreate()
        composeRule.onNodeWithTag("dashboard-close-preview").assertIsDisplayed()
        composeRule.runOnIdle { composeRule.activity.onBackPressedDispatcher.onBackPressed() }
        composeRule.onNodeWithTag("dashboard-general").performClick()
        composeRule.onNodeWithTag("dashboard-trip").assertDoesNotExist()
        composeRule.onNodeWithTag("dashboard-theme-toggle-row").performScrollTo().performClick()
        composeRule.onNodeWithTag("dashboard-general-close").performClick()
        composeRule.onNodeWithTag("dashboard-open-editor-$DEFAULT_DESIGN_ID").performScrollTo().performClick()
        waitForRoute(DASHBOARD_EDITOR_ROUTE)
        composeRule.activityRule.scenario.recreate()
        waitForRoute(DASHBOARD_EDITOR_ROUTE)
        composeRule.onNodeWithTag("dashboard-editor-toolbar").assertIsDisplayed()
        action("preview").performClick()
        composeRule.onNodeWithTag("dashboard-preview-controls").performClick()
        composeRule.onNodeWithTag("dashboard-preview-edit").performClick()
        composeRule.runOnIdle { composeRule.activity.onBackPressedDispatcher.onBackPressed() }
        waitForRoute(OFFLINE_DASHBOARDS_ROUTE)
        composeRule.onNodeWithTag("dashboard-trip").assertDoesNotExist()
        composeRule.onNodeWithContentDescription(composeRule.activity.getString(R.string.back)).performClick()
        waitForRoute(START_ROUTE)
    }

    @Test
    fun visibleDashboardKeepsReceivingPacketsDuringPause() {
        composeRule.waitUntil(10_000L) { composeRule.activity.rootNavigationController?.currentDestination != null }
        openDashboard()
        composeRule.onNodeWithTag("dashboard-element-left").assertIsDisplayed()
        val manager = composeRule.runOnIdle {
            ViewModelProvider(composeRule.activity)[MainActivityViewModel::class.java].connectionManager
        }
        val bluetooth = manager.javaClass.getDeclaredField("btConnection").apply { isAccessible = true }
        val driver = ConnectionTestDriver(manager, bluetooth.get(manager) as BtConnection)
        val scenario = composeRule.activityRule.scenario
        // The Compose test rule only searches resumed roots. Keep the visible window during onPause.
        val root = composeRule.onNodeWithTag("dashboard-element-left").fetchSemanticsNode().root as ViewRootForTest
        fun hasReading(value: String) = composeRule.runOnUiThread {
            root.semanticsOwner.getAllSemanticsNodes(mergingEnabled = false).any { node ->
                node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == value } == true
            }
        }
        fun sendReading(rpm: Int) {
            composeRule.waitUntil(5_000L) {
                runBlocking { driver.packets.emit(SensorsPacket(rpm = rpm)) }
                hasReading(rpm.toString())
            }
        }
        try {
            driver.select("BLUETOOTH")
            sendReading(1234)
            val subscribers = driver.packets.subscriptionCount.value
            scenario.moveToState(Lifecycle.State.STARTED)
            assertTrue(hasReading("1234"))
            assertEquals(subscribers, driver.packets.subscriptionCount.value)
            captureDashboard("dashboard-paused")
            sendReading(2345)
            scenario.moveToState(Lifecycle.State.RESUMED)
            composeRule.onNodeWithText("2345").assertIsDisplayed()
            assertEquals(subscribers, driver.packets.subscriptionCount.value)

            composeRule.onNodeWithTag("dashboard-controls").performClick()
            waitForRoute(DASHBOARD_SETTINGS_ROUTE)
            composeRule.waitUntil(5_000L) { driver.packets.subscriptionCount.value < subscribers }
            scenario.onActivity { it.rootNavigationController!!.popBackStack() }
            waitForRoute(DASHBOARD_ROUTE)
            composeRule.waitUntil(5_000L) { driver.packets.subscriptionCount.value == subscribers }
            composeRule.onNodeWithText("2345").assertDoesNotExist()
            sendReading(3456)
            scenario.moveToState(Lifecycle.State.STARTED)
            driver.publish(Disconnected)
            composeRule.waitUntil(5_000L) { !hasReading("3456") && hasReading("—") }
            driver.publish(Connected)
            composeRule.waitUntil(5_000L) { driver.packets.subscriptionCount.value == subscribers }
            assertTrue(!hasReading("3456"))
            sendReading(4567)
            scenario.moveToState(Lifecycle.State.CREATED)
            composeRule.waitUntil(5_000L) { driver.packets.subscriptionCount.value < subscribers }
        } finally {
            scenario.moveToState(Lifecycle.State.RESUMED)
            manager.stopConnection()
        }
    }

    @Test
    fun tripSettingsDisableOfflineResetAndCaptureVolumeKey() {
        composeRule.waitUntil(10_000L) { composeRule.activity.rootNavigationController?.currentDestination != null }
        openDashboard()
        composeRule.onNodeWithTag("dashboard-controls").performClick()
        waitForRoute(DASHBOARD_SETTINGS_ROUTE)
        composeRule.onNodeWithTag("dashboard-general").performClick()
        composeRule.onNodeWithTag("dashboard-trip").performScrollTo().performClick()
        waitForRoute(DASHBOARD_TRIP_ROUTE)
        composeRule.onNodeWithText(composeRule.activity.getString(R.string.trip_reset)).assertIsNotEnabled()
        composeRule.onNodeWithText(composeRule.activity.getString(R.string.title_activity_settings)).performClick()
        fun assignKey(code: Int, label: String) {
            composeRule.onNodeWithText(composeRule.activity.getString(R.string.trip_assign)).performScrollTo().performClick()
            val prompt = composeRule.onNodeWithText(composeRule.activity.getString(R.string.trip_listen))
            sendWindowKey(prompt.assertIsDisplayed(), code)
            composeRule.onNodeWithText(label).performScrollTo().assertIsDisplayed()
        }
        assignKey(KeyEvent.KEYCODE_VOLUME_UP, "VOLUME_UP")
        composeRule.onNodeWithTag("trip-calibration").performScrollTo().performClick()
        composeRule.onNodeWithTag("calibration-refill").performScrollTo().performClick()
        composeRule.onNodeWithTag("calibration-apply").assertIsNotEnabled()
        composeRule.onNodeWithText(composeRule.activity.getString(android.R.string.cancel)).performClick()
        composeRule.onNodeWithText("VOLUME_UP").performScrollTo().assertIsDisplayed()
        assignKey(KeyEvent.KEYCODE_F8, "F8")
        composeRule.activityRule.scenario.recreate()
        waitForRoute(DASHBOARD_TRIP_ROUTE)
        composeRule.onNodeWithText("F8").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithContentDescription(composeRule.activity.getString(R.string.back)).performClick()
        waitForRoute(DASHBOARD_SETTINGS_ROUTE)
    }

    @Test
    fun tripKeyRequiresMatchingLongPressAndOnlyResetsOnce() {
        val handler = TripResetKey()
        val key = KeyEvent.KEYCODE_VOLUME_DOWN
        var resets = 0
        fun send(action: Int, time: Long, repeat: Int = 0, code: Int = key) =
            handler.handle(KeyEvent(100L, time, action, code, repeat), key) { resets++ }
        assertTrue(!send(KeyEvent.ACTION_DOWN, 100, code = KeyEvent.KEYCODE_VOLUME_UP))
        send(KeyEvent.ACTION_DOWN, 100)
        send(KeyEvent.ACTION_UP, 2099)
        send(KeyEvent.ACTION_UP, 2200)
        assertEquals(0, resets)
        send(KeyEvent.ACTION_DOWN, 100)
        send(KeyEvent.ACTION_DOWN, 1100, repeat = 1)
        send(KeyEvent.ACTION_UP, 2100)
        send(KeyEvent.ACTION_UP, 2200)
        assertEquals(1, resets)
    }

    @Test
    fun designNameWaitsForTapAndDoneKeepsDialogOpen() {
        composeRule.waitUntil(10_000L) { composeRule.activity.rootNavigationController?.currentDestination != null }
        openDashboard()
        composeRule.onNodeWithTag("dashboard-controls").performClick()
        waitForRoute(DASHBOARD_SETTINGS_ROUTE)
        val add = composeRule.onNodeWithTag("dashboard-add-design")
        if (!add.isDisplayed()) add.performScrollTo()
        add.performClick()
        val name = composeRule.onNodeWithTag("dashboard-design-name")
        name.assertIsNotFocused()
        captureDashboard("design-dialog")
        name.performTouchInput { click() }
        name.assertIsFocused()
        name.performTextReplacement("City")
        name.assertTextContains("City")
        captureDashboard("design-typing")
        composeRule.onNodeWithTag("dashboard-create-design").assertIsDisplayed()
        name.performImeAction()
        name.assertIsNotFocused().assertTextContains("City")
        composeRule.onNodeWithTag("dashboard-design-source").assertIsDisplayed()
    }

    @Test
    fun dashboardThemeOverrideSurvivesEditorRoundTrip() {
        composeRule.waitUntil(10_000L) {
            composeRule.activity.rootNavigationController?.currentDestination != null
        }
        openDashboard()
        val controls = composeRule.onNodeWithTag("dashboard-controls")
        val liveGearBounds = controls.fetchSemanticsNode().boundsInRoot
        val liveCanvasBounds = composeRule.onNodeWithTag("dashboard-canvas").fetchSemanticsNode().boundsInRoot
        val activity = composeRule.activity
        composeRule.runOnIdle {
            val density = activity.resources.displayMetrics.density
            val cutout = ViewCompat.getRootWindowInsets(activity.window.decorView)
                ?.getInsets(WindowInsetsCompat.Type.displayCutout())
            assertEquals(40f * density, liveGearBounds.width, 1f)
            assertEquals(40f * density, liveGearBounds.height, 1f)
            assertEquals(12f * density + (cutout?.top ?: 0), liveGearBounds.top - liveCanvasBounds.top, 2f)
            assertEquals(12f * density + (cutout?.right ?: 0), liveCanvasBounds.right - liveGearBounds.right, 2f)
        }
        controls.performClick()
        waitForRoute(DASHBOARD_SETTINGS_ROUTE)
        composeRule.onNodeWithTag("dashboard-gallery").assertIsDisplayed()
        composeRule.onNodeWithTag("dashboard-canvas").assertDoesNotExist()
        val switchToDark = composeRule.activity.getString(R.string.dashboard_theme_switch_to_dark)
        val switchToLight = composeRule.activity.getString(R.string.dashboard_theme_switch_to_light)
        composeRule.onNodeWithTag("dashboard-general").performClick()
        val initiallyLight = composeRule.onAllNodesWithContentDescription(switchToDark).fetchSemanticsNodes().isNotEmpty()
        val nextSwitch = if (initiallyLight) switchToLight else switchToDark
        composeRule.onNodeWithTag("dashboard-theme-toggle-row").performScrollTo().performClick()
        composeRule.onNodeWithContentDescription(nextSwitch).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("dashboard-general-close").performClick()

        composeRule.onNodeWithTag("dashboard-open-editor-$DEFAULT_DESIGN_ID").performScrollTo().performClick()
        waitForRoute(DASHBOARD_EDITOR_ROUTE)
        composeRule.onNodeWithTag("dashboard-editor-toolbar").assertIsDisplayed()
        val canvas = composeRule.onNodeWithTag("dashboard-canvas")
        captureDashboard("editor-bars")
        // Compose can be idle while Android is still animating the system bars.
        composeRule.waitUntil(5_000) {
            val bounds = canvas.fetchSemanticsNode().boundsInRoot
            val bars = ViewCompat.getRootWindowInsets(composeRule.activity.window.decorView) ?: return@waitUntil false
            val insets = bars.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            bars.isVisible(WindowInsetsCompat.Type.statusBars()) &&
                bounds.top >= insets.top && bounds.left >= insets.left &&
                bounds.bottom <= liveCanvasBounds.bottom - insets.bottom &&
                bounds.right <= liveCanvasBounds.right - insets.right
        }
        val editorBounds = canvas.fetchSemanticsNode().boundsInRoot
        assertEquals(liveCanvasBounds.width / liveCanvasBounds.height, editorBounds.width / editorBounds.height, .01f)
        composeRule.onNodeWithTag("dashboard-editor-collapse").performClick()
        val gear = controls.fetchSemanticsNode().boundsInRoot
        assertTrue(editorBounds.contains(gear.center))
        controls.performClick()
        action("preview").performClick()
        composeRule.waitUntil(5_000) {
            val bars = ViewCompat.getRootWindowInsets(composeRule.activity.window.decorView)
            bars?.isVisible(WindowInsetsCompat.Type.statusBars()) == false &&
                canvas.fetchSemanticsNode().boundsInRoot == liveCanvasBounds
        }
        composeRule.onNodeWithTag("dashboard-preview-controls").performClick()
        composeRule.onNodeWithTag("dashboard-preview-edit").performClick()
        composeRule.waitUntil(5_000) { canvas.fetchSemanticsNode().boundsInRoot == editorBounds }
        composeRule.activity.runOnUiThread { composeRule.activity.onBackPressedDispatcher.onBackPressed() }
        waitForRoute(DASHBOARD_SETTINGS_ROUTE)
        composeRule.onNodeWithTag("dashboard-general").performClick()
        composeRule.onNodeWithContentDescription(nextSwitch).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("dashboard-general-close").performClick()
        composeRule.onNodeWithContentDescription(activity.getString(R.string.back)).performClick()
        waitForRoute(DASHBOARD_ROUTE)
        controls.performClick()
        waitForRoute(DASHBOARD_SETTINGS_ROUTE)
        composeRule.onNodeWithTag("dashboard-general").performClick()
        composeRule.onNodeWithContentDescription(nextSwitch).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("dashboard-general-close").performClick()

        composeRule.activity.runOnUiThread {
            requireNotNull(composeRule.activity.rootNavigationController).popBackStack(HOME_ROUTE, inclusive = false)
            composeRule.activity.openDashboard()
        }
        waitForRoute(DASHBOARD_ROUTE)
        controls.performClick()
        waitForRoute(DASHBOARD_SETTINGS_ROUTE)
        composeRule.onNodeWithTag("dashboard-general").performClick()
        composeRule.onNodeWithContentDescription(if (initiallyLight) switchToDark else switchToLight).performScrollTo().assertIsDisplayed()
    }

    @Test
    fun editorOpensOfflineFromDashboardSettingsAndPromptsBeforeDiscarding() {
        composeRule.waitUntil(10_000L) { composeRule.activity.rootNavigationController?.currentDestination != null }
        composeRule.activity.runOnUiThread { composeRule.activity.openSettings() }
        waitForRoute(SETTINGS_ROUTE)
        composeRule.onNodeWithTag("settings-fuel-flow-pulses-per-litre-row").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("settings-dashboard-editor-row").assertDoesNotExist()
        openDashboard()
        composeRule.onNodeWithTag("dashboard-controls").performClick()
        waitForRoute(DASHBOARD_SETTINGS_ROUTE)
        composeRule.onNodeWithTag("dashboard-open-editor-$DEFAULT_DESIGN_ID").performScrollTo().performClick()
        waitForRoute(DASHBOARD_EDITOR_ROUTE)
        composeRule.onNodeWithTag("dashboard-editor-more").assertIsDisplayed().performClick()
        val snapOff = composeRule.activity.getString(R.string.dashboard_editor_snap_off)
        val guidesOn = composeRule.activity.getString(R.string.dashboard_editor_guides_on)
        val guidesOff = composeRule.activity.getString(R.string.dashboard_editor_guides_off)
        composeRule.onNodeWithText(snapOff).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText(guidesOn).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("dashboard-editor-guides").performClick()
        composeRule.onNodeWithText(guidesOff).assertIsDisplayed()
        composeRule.onNodeWithText(snapOff).performScrollTo().assertIsDisplayed()
        val bounds = composeRule.onNodeWithTag("dashboard-editor-bounds")
        bounds.performScrollTo().assertIsOff().performClick()
        sendWindowKey(bounds.assertIsOn(), KeyEvent.KEYCODE_BACK)
        bounds.assertDoesNotExist()
        composeRule.onNodeWithTag("dashboard-editor-more").assertIsDisplayed()
        addGraph()
        composeRule.onNodeWithTag("dashboard-edit-element").performClick()
        composeRule.onNodeWithTag("dashboard-properties-actions").performClick()
        composeRule.onNodeWithText(composeRule.activity.getString(R.string.delete)).performScrollTo().performClick()
        composeRule.onNodeWithTag("dashboard-edit-element").assertDoesNotExist()
        action("undo").performClick()
        composeRule.onNodeWithTag("dashboard-edit-element").assertIsDisplayed()
        action("redo").performClick()
        composeRule.onNodeWithTag("dashboard-edit-element").assertDoesNotExist()
        addGraph()
        composeRule.activity.runOnUiThread { composeRule.activity.onBackPressedDispatcher.onBackPressed() }
        composeRule.onNodeWithText(composeRule.activity.getString(R.string.dashboard_editor_unsaved_title)).assertIsDisplayed()
        composeRule.onNodeWithText(composeRule.activity.getString(R.string.dashboard_editor_discard)).performClick()
        waitForRoute(DASHBOARD_SETTINGS_ROUTE)
    }

    @Test
    fun previewIsReadOnlyAndHistoryRestoresDragAndSelection() {
        composeRule.waitUntil(10_000L) { composeRule.activity.rootNavigationController?.currentDestination != null }
        openDashboard()
        composeRule.onNodeWithTag("dashboard-controls").performClick()
        waitForRoute(DASHBOARD_SETTINGS_ROUTE)
        composeRule.onNodeWithTag("dashboard-open-editor-$DEFAULT_DESIGN_ID").performScrollTo().performClick()
        waitForRoute(DASHBOARD_EDITOR_ROUTE)
        composeRule.onNodeWithText(composeRule.activity.getString(R.string.dashboard_default_design)).assertIsDisplayed()
        val canvas = composeRule.onNodeWithTag("dashboard-canvas")
        val left = composeRule.onNodeWithTag("dashboard-element-left")
        val original = left.fetchSemanticsNode().boundsInRoot
        val frame = canvas.fetchSemanticsNode().boundsInRoot
        fun drag() = canvas.performTouchInput {
            swipe(Offset(width * .25f, height * .5f), Offset(width * .35f, height * .5f))
        }
        drag()
        val moved = left.fetchSemanticsNode().boundsInRoot
        assertTrue(moved.left > original.left)
        action("undo").performClick()
        assertEquals(original, left.fetchSemanticsNode().boundsInRoot)
        action("redo").performClick()
        assertEquals(moved, left.fetchSemanticsNode().boundsInRoot)
        action("preview").performClick()
        composeRule.onNodeWithTag("dashboard-editor-toolbar").assertDoesNotExist()
        composeRule.onNodeWithTag("dashboard-edit-element").assertDoesNotExist()
        val previewFrame = composeRule.onNodeWithTag("dashboard-editor-screen").fetchSemanticsNode().boundsInRoot
        assertEquals(previewFrame, canvas.fetchSemanticsNode().boundsInRoot)
        val previewLeft = left.fetchSemanticsNode().boundsInRoot
        drag()
        assertEquals(previewLeft, left.fetchSemanticsNode().boundsInRoot)
        composeRule.onNodeWithTag("dashboard-preview-controls").performClick()
        composeRule.onNodeWithTag("dashboard-preview-Unavailable").performScrollTo().performClick()
        composeRule.onNodeWithText(composeRule.activity.getString(R.string.dashboard_status_no_data)).assertExists()
        composeRule.activity.runOnUiThread { composeRule.activity.onBackPressedDispatcher.onBackPressed() }
        composeRule.waitUntil(5_000) { canvas.fetchSemanticsNode().boundsInRoot == frame }
        composeRule.onNodeWithTag("dashboard-edit-element").assertIsDisplayed()
        assertEquals(moved, left.fetchSemanticsNode().boundsInRoot)
        action("undo").performClick()
        assertEquals(original, left.fetchSemanticsNode().boundsInRoot)
        composeRule.onNodeWithText(composeRule.activity.getString(R.string.dashboard_editor_modified)).assertDoesNotExist()
        addGraph()
        composeRule.onNodeWithText(composeRule.activity.getString(R.string.dashboard_editor_modified)).assertIsDisplayed()
        action("undo").performClick()
        action("redo").performClick()
        composeRule.onNodeWithTag("dashboard-edit-element").assertIsDisplayed()
        action("redo").assertIsNotEnabled()
    }

    @Test
    fun fuelAveragingBelongsToTheDesignAndSupportsUndo() {
        openEditor()
        val menuItem = action("fuel-average").assertIsDisplayed()
        captureDashboard("fuel-average-menu")
        menuItem.performClick()
        composeRule.onNodeWithTag("dashboard-fuel-average-0").assertIsSelected()
        composeRule.onNodeWithTag("dashboard-fuel-average-60").performScrollTo().performClick()
        action("undo").performClick()
        action("fuel-average").performClick()
        composeRule.onNodeWithTag("dashboard-fuel-average-0").assertIsSelected().performScrollTo().performClick()
        action("redo").performClick()
        action("fuel-average").performClick()
        composeRule.onNodeWithTag("dashboard-fuel-average-60").performScrollTo().assertIsSelected().assertIsDisplayed()
        captureDashboard("fuel-average")
    }

    private fun captureDashboard(name: String) {
        if (InstrumentationRegistry.getArguments().getString("captureDesignScreenshots") == "true") {
            val instrumentation = InstrumentationRegistry.getInstrumentation()
            instrumentation.uiAutomation.waitForIdle(500, 5000)
            composeRule.waitForIdle()
            val image = instrumentation.uiAutomation.takeScreenshot()
            File(instrumentation.targetContext.cacheDir, "$name.png").outputStream().use {
                image.compress(Bitmap.CompressFormat.PNG, 100, it)
            }
        }
    }

    @Test
    fun dialPrecisionCanReturnToAutomatic() {
        openDialProperties()
        val label = composeRule.activity.getString(R.string.dashboard_editor_decimal_places)
        val auto = composeRule.activity.getString(R.string.dashboard_editor_auto)
        val field = composeRule.onNodeWithText(label)
        field.performScrollTo().assertTextContains(auto).performClick()
        composeRule.onNodeWithText("2").performClick()
        field.assertTextContains("2")
        composeRule.onNodeWithText("3360.00").assertExists()
        field.performClick()
        composeRule.onNodeWithText(auto).performClick()
        field.assertTextContains(auto)
        composeRule.onNodeWithText("3360.00").assertDoesNotExist()
    }

    @Test
    fun speedThresholdCanBeEditedAndUndone() {
        openDialProperties()
        composeRule.onNodeWithTag("dashboard-source-condition").performScrollTo().performClick()
        val search = composeRule.onNodeWithTag("dashboard-source-search")
        search.performTextReplacement(composeRule.activity.getString(R.string.dashboard_speed_threshold))
        search.performImeAction()
        composeRule.onNodeWithTag("dashboard-source-SpeedThreshold").performClick()
        val field = composeRule.onNodeWithTag("dashboard-field-speed-threshold")
        field.performScrollTo().assertIsDisplayed().assertTextContains("%.1f".format(5f))
        composeRule.onNodeWithTag("dashboard-plus-speed-threshold").performScrollTo().performClick()
        field.assertTextContains("%.1f".format(6f))
        composeRule.onNodeWithTag("dashboard-properties-close").performClick()
        action("undo").performClick()
        composeRule.onNodeWithTag("dashboard-edit-element").performClick()
        field.assertTextContains("%.1f".format(5f))
        composeRule.onNodeWithTag("dashboard-properties-close").performClick()
        action("redo").performClick()
        composeRule.onNodeWithTag("dashboard-edit-element").performClick()
        field.assertTextContains("%.1f".format(6f))
    }

    @Test
    fun fuelReserveLampHasAnEditableThreshold() {
        openEditor()
        action("add").performClick()
        composeRule.onNodeWithTag("dashboard-add-Icon").performScrollTo().performClick()
        val label = composeRule.activity.getString(R.string.dashboard_warning_fuel_reserve)
        composeRule.onNodeWithTag("dashboard-source-search").performTextReplacement(label)
        composeRule.onNodeWithTag("dashboard-source-FuelReserve").performClick()
        composeRule.onNodeWithContentDescription(label).assertIsDisplayed()
        composeRule.onNodeWithTag("dashboard-edit-element").performClick()
        val field = composeRule.onNodeWithTag("dashboard-field-fuel-reserve")
        field.performScrollTo().assertIsDisplayed().assertTextContains("%.1f".format(5f))
        field.performTextReplacement("6,5")
        field.performImeAction()
        field.assertTextContains("%.1f".format(6.5f))
    }

    @Test
    fun propertiesFollowSelectionAndKeepCanvasSize() {
        openDialProperties()
        val canvas = composeRule.onNodeWithTag("dashboard-canvas")
        val frame = canvas.fetchSemanticsNode().boundsInRoot
        val panel = composeRule.onNodeWithTag("dashboard-properties")
        assertTrue(panel.fetchSemanticsNode().boundsInRoot.center.x > frame.center.x)
        composeRule.onNodeWithTag("dashboard-properties-tab-1").performClick()
        composeRule.onNodeWithTag("dashboard-style-Classic").performScrollTo().performClick().assertIsSelected()
        composeRule.onNodeWithTag("dashboard-properties-side").performClick()
        assertTrue(panel.fetchSemanticsNode().boundsInRoot.center.x < frame.center.x)
        canvas.performTouchInput { click(Offset(width * .75f, height * .5f)) }
        composeRule.onNodeWithTag("dashboard-style-FilledArc").assertIsSelected()
        composeRule.onNodeWithTag("dashboard-properties-side").performClick()
        canvas.performTouchInput { click(Offset(width * .25f, height * .5f)) }
        composeRule.onNodeWithTag("dashboard-style-Classic").assertIsSelected()
        assertEquals(frame, canvas.fetchSemanticsNode().boundsInRoot)
        composeRule.activity.runOnUiThread { composeRule.activity.onBackPressedDispatcher.onBackPressed() }
        panel.assertDoesNotExist()
        composeRule.onNodeWithTag("dashboard-edit-element").assertIsDisplayed()
    }

    @Test
    fun factoryCardFontsCanBeReducedWithoutUngrouping() {
        openEditor()
        val canvas = composeRule.onNodeWithTag("dashboard-canvas")
        val font = composeRule.onNodeWithTag("dashboard-field-font")
        for (id in listOf("coolant", "voltage", "fuel")) {
            val value = composeRule.onNodeWithTag("dashboard-element-$id-value")
            val point = value.fetchSemanticsNode().boundsInRoot.center - canvas.fetchSemanticsNode().boundsInRoot.topLeft
            repeat(2) { canvas.performTouchInput { click(point) } }
            composeRule.onNodeWithTag("dashboard-edit-element").performClick()
            composeRule.onNodeWithTag("dashboard-properties-tab-1").performClick()
            font.performScrollTo().assertTextContains("%.1f".format(27f))
            composeRule.onNodeWithTag("dashboard-minus-font").performScrollTo().performClick()
            font.assertTextContains("%.1f".format(26f))
            composeRule.onNodeWithTag("dashboard-properties-close").performClick()
        }
        action("undo").performClick()
        action("redo").performClick()
        composeRule.onNodeWithTag("dashboard-edit-element").performClick()
        composeRule.onNodeWithTag("dashboard-properties-tab-1").performClick()
        font.performScrollTo().assertTextContains("%.1f".format(26f))
    }

    @Test
    fun sliderDragIsOneUndoAndInvalidWidthLeavesBoundsIntact() {
        openDialProperties()
        composeRule.onNodeWithTag("dashboard-properties-tab-2").performClick()
        val dial = composeRule.onNodeWithTag("dashboard-element-left")
        val original = dial.fetchSemanticsNode().boundsInRoot
        composeRule.onNodeWithTag("dashboard-slider-width").performScrollTo().performTouchInput {
            swipe(Offset(width * .45f, height * .5f), Offset(width * .65f, height * .5f))
        }
        val resized = dial.fetchSemanticsNode().boundsInRoot
        assertTrue(resized.width > original.width)
        composeRule.onNodeWithTag("dashboard-properties-close").performClick()
        action("undo").performClick()
        assertEquals(original, dial.fetchSemanticsNode().boundsInRoot)
        action("redo").performClick()
        assertEquals(resized, dial.fetchSemanticsNode().boundsInRoot)
        composeRule.onNodeWithTag("dashboard-edit-element").performClick()
        composeRule.onNodeWithTag("dashboard-field-width").performScrollTo().performTextReplacement("101")
        val error = composeRule.activity.getString(R.string.dashboard_editor_range, 1.5f, 100f)
        composeRule.onNodeWithText(error).assertExists()
        captureDashboard("width-typing")
        composeRule.onNodeWithTag("dashboard-field-width").assertIsDisplayed()
        assertEquals(resized, dial.fetchSemanticsNode().boundsInRoot)
        composeRule.onNodeWithTag("dashboard-field-width").performTextReplacement("40,5")
        composeRule.onNodeWithTag("dashboard-field-width").performImeAction()
        assertTrue(dial.fetchSemanticsNode().boundsInRoot.width < original.width)
        composeRule.onNodeWithTag("dashboard-plus-width").performScrollTo().performClick()
        composeRule.onNodeWithTag("dashboard-field-width").assertTextContains("%.1f".format(40.6f))
    }

    @Test
    fun digitalFontAndGhostSegmentsFollowUndo() {
        openDialProperties()
        fun field(id: Int) = composeRule.onNodeWithText(composeRule.activity.getString(id))
        fun appearance() = composeRule.onNodeWithTag("dashboard-properties-tab-1").performClick()
        appearance()
        field(R.string.dashboard_number_font).performScrollTo().performClick()
        composeRule.onNodeWithText("Digital 7").performClick()
        field(R.string.dashboard_number_padding).performScrollTo().performClick()
        field(R.string.dashboard_number_ghost).performClick()
        field(R.string.dashboard_number_opacity).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("dashboard-properties-close").performClick()
        action("undo").performClick()
        composeRule.onNodeWithTag("dashboard-edit-element").performClick()
        appearance()
        composeRule.onNodeWithText("Digital 7").assertExists()
        field(R.string.dashboard_number_opacity).assertDoesNotExist()
    }

    @Test
    fun advancedLimitEffectsAndSoundsUndoAsOneEdit() {
        openDialProperties()
        fun field(id: Int) = composeRule.onNodeWithText(composeRule.activity.getString(id))
        fun openLimits() {
            composeRule.onNodeWithTag("dashboard-properties-tab-0").performClick()
            composeRule.onNodeWithTag("dashboard-limits").performScrollTo().performClick()
        }
        fun history(command: String) {
            composeRule.onNodeWithTag("dashboard-properties-close").performClick()
            action(command).performClick()
            composeRule.onNodeWithTag("dashboard-edit-element").performClick()
            openLimits()
        }
        openLimits()
        val high = composeRule.onNodeWithTag("dashboard-limit-High")
        high.performScrollTo().performTextReplacement("4500")
        composeRule.onNodeWithTag("alert-advanced").performScrollTo().performClick()
        field(R.string.dashboard_alert_effect).performScrollTo().performClick()
        field(R.string.dashboard_alert_pulse).performClick()
        field(R.string.dashboard_alert_sound).performScrollTo().performClick()
        field(R.string.dashboard_alert_repeat).performClick()
        field(R.string.dashboard_alert_interval).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("dashboard-limits-apply").performClick()
        history("undo")
        composeRule.onNodeWithTag("alert-advanced").assertDoesNotExist()
        composeRule.onNodeWithTag("dashboard-catalog-close").performClick()
        history("redo")
        high.assertTextContains("4500")
        composeRule.onNodeWithTag("alert-advanced").performScrollTo().performClick()
        field(R.string.dashboard_alert_pulse).assertExists()
        field(R.string.dashboard_alert_repeat).assertExists()
    }

    @Test
    fun peakHoldModeDurationAndColorsFollowUndo() {
        openDialProperties()
        fun field(id: Int) = composeRule.onNodeWithText(composeRule.activity.getString(id))
        fun history(actionName: String) {
            composeRule.onNodeWithTag("dashboard-properties-close").performClick()
            action(actionName).performClick()
            composeRule.onNodeWithTag("dashboard-edit-element").performClick()
            composeRule.onNodeWithTag("dashboard-properties-tab-0").performClick()
        }
        composeRule.onNodeWithTag("dashboard-properties-tab-0").performClick()
        field(R.string.dashboard_peak_time).assertDoesNotExist()
        field(R.string.dashboard_peak_mode).performScrollTo().performClick()
        field(R.string.dashboard_peak_both).performClick()
        field(R.string.dashboard_peak_time).performScrollTo().performClick()
        field(R.string.dashboard_peak_trip).performClick()
        history("undo")
        field(R.string.dashboard_peak_both).assertExists()
        field(R.string.dashboard_peak_trip).assertDoesNotExist()
        history("redo")
        field(R.string.dashboard_peak_trip).assertExists()
        composeRule.onNodeWithTag("dashboard-properties-tab-1").performClick()
        composeRule.onNodeWithTag("dashboard-color-peak-max").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("dashboard-color-peak-min").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun barAndIconAppearanceChangesAreUndoable() {
        openEditor()
        fun appearance() {
            composeRule.onNodeWithTag("dashboard-edit-element").performClick()
            composeRule.onNodeWithTag("dashboard-properties-tab-1").performClick()
        }
        fun history(command: String) {
            composeRule.onNodeWithTag("dashboard-properties-close").performClick()
            action(command).performClick()
            appearance()
        }
        action("add").performClick()
        composeRule.onNodeWithTag("dashboard-add-Bar").performScrollTo().performClick()
        composeRule.onNodeWithTag("dashboard-source-RPM").performClick()
        appearance()
        val vertical = composeRule.onNodeWithText(composeRule.activity.getString(R.string.dashboard_editor_vertical))
        val reverse = composeRule.onNodeWithText(composeRule.activity.getString(R.string.dashboard_editor_reverse_fill))
        composeRule.onNodeWithText(composeRule.activity.getString(R.string.dashboard_editor_horizontal)).performClick()
        vertical.performClick()
        reverse.assertIsOff().performClick()
        history("undo")
        vertical.assertExists()
        reverse.assertIsOff()
        history("redo")
        reverse.assertIsOn()
        val led = composeRule.onNodeWithTag("dashboard-bar-Led")
        led.performScrollTo().performClick().assertIsSelected()
        composeRule.onNodeWithTag("dashboard-plus-segments").performScrollTo().performClick()
        val segments = composeRule.onNodeWithTag("dashboard-field-segments")
        segments.assertTextEquals("21")
        composeRule.onNodeWithTag("dashboard-bar-Marker").performScrollTo().performClick()
        segments.assertDoesNotExist()
        history("undo")
        led.assertIsSelected()
        segments.assertTextEquals("21")
        history("redo")
        composeRule.onNodeWithTag("dashboard-bar-Marker").assertIsSelected()
        composeRule.onNodeWithTag("dashboard-properties-close").performClick()
        action("add").performClick()
        composeRule.onNodeWithTag("dashboard-add-Icon").performScrollTo().performClick()
        composeRule.onNodeWithTag("dashboard-source-none").performClick()
        appearance()
        composeRule.onNodeWithText("0°").performClick()
        composeRule.onNodeWithText("90°").performClick()
        history("undo")
        composeRule.onNodeWithText("0°").assertExists()
        history("redo")
        composeRule.onNodeWithText("90°").assertExists()
    }

    @Test
    fun indicatorBackgroundSurvivesVisibilityChangesAndSupportsUndo() {
        openEditor()
        action("add").performClick()
        composeRule.onNodeWithTag("dashboard-add-Indicator").performScrollTo().performClick()
        val search = composeRule.onNodeWithTag("dashboard-source-search")
        search.performTextReplacement("UNIV_OUT2")
        search.performImeAction()
        composeRule.onNodeWithTag("dashboard-source-UNIV_OUT2").performClick()
        composeRule.onNodeWithTag("dashboard-edit-element").performClick()
        val background = composeRule.onNodeWithTag("dashboard-color-background-Active")
        val foreground = composeRule.onNodeWithTag("dashboard-color-Active")
        val visible = composeRule.onNodeWithTag("dashboard-visible-Active")
        val close = composeRule.onNodeWithTag("dashboard-properties-close")
        val red = composeRule.onNodeWithText("#FFEF5350")
        background.performScrollTo().performClick()
        composeRule.onNodeWithTag("dashboard-swatch-background-Active-#EF5350").performScrollTo().performClick()
        close.performClick()
        action("undo").performClick()
        composeRule.onNodeWithTag("dashboard-edit-element").performClick()
        background.assertExists()
        red.assertDoesNotExist()
        close.performClick()
        action("redo").performClick()
        composeRule.onNodeWithTag("dashboard-edit-element").performClick()
        red.assertExists()
        visible.performScrollTo().performClick()
        background.assertDoesNotExist()
        foreground.assertDoesNotExist()
        visible.performScrollTo().performClick()
        foreground.assertExists()
        background.performScrollTo().assertIsDisplayed()
        red.assertExists()
        captureDashboard("indicator-background")
        background.performClick()
        composeRule.onNodeWithTag("dashboard-auto-background-Active").performScrollTo().performClick()
        red.assertDoesNotExist()
    }

    @Test
    fun paletteValidatesHexAndRestoresAutomaticColor() {
        openDialProperties()
        composeRule.onNodeWithTag("dashboard-properties-tab-1").performClick()
        composeRule.onNodeWithTag("dashboard-color-foreground").performScrollTo().performClick()
        composeRule.onNodeWithTag("dashboard-swatch-foreground-#EF5350").performScrollTo().performClick()
        val hex = composeRule.onNodeWithTag("dashboard-hex-foreground")
        hex.performScrollTo().assertTextContains("FFEF5350").performTextReplacement("wrong")
        composeRule.onNodeWithText(composeRule.activity.getString(R.string.dashboard_editor_hex_error)).assertExists()
        hex.performTextReplacement("#80AA33FF")
        hex.performImeAction()
        composeRule.onNodeWithText("#80AA33FF").assertExists()
        composeRule.onNodeWithTag("dashboard-auto-foreground").performScrollTo().performClick()
        hex.assertTextContains("")
    }

    @Test
    fun cancelingCatalogKeepsSelectionAndReadoutIsOneUndoStep() {
        openDialProperties()
        composeRule.onNodeWithTag("dashboard-properties-close").performClick()
        action("add").performClick()
        composeRule.onNodeWithTag("dashboard-add-Dial").performScrollTo().performClick()
        val grid = composeRule.onNodeWithTag("dashboard-element-grid")
        if (composeRule.onAllNodesWithTag("dashboard-catalog-back").fetchSemanticsNodes().isNotEmpty()) {
            grid.assertDoesNotExist()
            composeRule.onNodeWithTag("dashboard-catalog-back").performClick()
        } else {
            grid.assertIsDisplayed()
            composeRule.onNodeWithTag("dashboard-source-pane").assertIsDisplayed()
        }
        composeRule.onNodeWithTag("dashboard-catalog-close").performClick()
        composeRule.onNodeWithTag("dashboard-edit-element").assertIsDisplayed()
        composeRule.onNodeWithText(composeRule.activity.getString(R.string.dashboard_editor_modified)).assertDoesNotExist()

        action("add").performClick()
        composeRule.onNodeWithTag("dashboard-add-readout").performScrollTo().performClick()
        val search = composeRule.onNodeWithTag("dashboard-source-search")
        search.performTextReplacement("zzz404")
        composeRule.onNodeWithText(composeRule.activity.getString(R.string.dashboard_catalog_empty)).assertExists()
        composeRule.onNodeWithTag("dashboard-source-clear").performClick()
        search.performTextReplacement("eCt")
        search.performImeAction()
        composeRule.onNodeWithTag("dashboard-source-TEMPERATURE").performClick()
        val modified = composeRule.onNodeWithText(composeRule.activity.getString(R.string.dashboard_editor_modified))
        modified.assertExists()
        action("undo").performClick()
        modified.assertDoesNotExist()
        action("redo").performClick()
        modified.assertExists()
        composeRule.onNodeWithTag("dashboard-edit-element").performClick()
        composeRule.onNodeWithTag("dashboard-source-gauge").assertDoesNotExist()
    }

    @Test
    fun dialCanSwitchBetweenTripReadingsAndEcuTotals() {
        openDialProperties()
        val field = composeRule.onNodeWithTag("dashboard-source-gauge")
        for ((code, label) in listOf(
            "TRIP_DISTANCE" to R.string.trip_distance,
            "DISTANCE" to R.string.dashboard_odometer,
            "TRIP_CONSUMED_FUEL" to R.string.trip_fuel,
            "CONSUMED_FUEL" to R.string.dashboard_total_fuel,
            "TRIP_FUEL_CONSUMPTION" to R.string.trip_average,
        )) {
            field.performScrollTo().performClick()
            val title = composeRule.activity.getString(label)
            val search = composeRule.onNodeWithTag("dashboard-source-search")
            search.performTextReplacement(title)
            search.performImeAction()
            composeRule.onNodeWithTag("dashboard-source-$code").performClick()
            field.assertTextContains(title)
        }
        composeRule.onNodeWithTag("dashboard-properties-close").performClick()
        action("add").performClick()
        composeRule.onNodeWithTag("dashboard-add-TripReset").assertDoesNotExist()
        composeRule.onNodeWithTag("dashboard-add-Graph").performScrollTo().performClick()
        val search = composeRule.onNodeWithTag("dashboard-source-search")
        search.performTextReplacement("trip")
        search.performImeAction()
        composeRule.onNodeWithTag("dashboard-source-TRIP_DISTANCE").performClick()
        composeRule.onNodeWithTag("dashboard-edit-element").performClick()
        field.assertTextContains(composeRule.activity.getString(R.string.trip_distance))
    }

    @Test
    fun dataTabSearchesLocalizedTitlesAndReplacesOrClearsConditions() {
        openDialProperties()
        val gauge = composeRule.onNodeWithTag("dashboard-source-gauge")
        gauge.performClick()
        val search = composeRule.onNodeWithTag("dashboard-source-search")
        val title = composeRule.activity.getString(R.string.sensors_frag_coolant_temperature_label)
        search.performTextReplacement(title.lowercase())
        search.performImeAction()
        composeRule.onNodeWithTag("dashboard-source-TEMPERATURE").performClick()
        gauge.assertTextContains(title)
        val condition = composeRule.onNodeWithTag("dashboard-source-condition")
        condition.performScrollTo().performClick()
        search.performTextReplacement("check engine")
        search.performImeAction()
        composeRule.onNodeWithTag("dashboard-source-CHECK_ENGINE").performClick()
        condition.performScrollTo().performClick()
        search.performTextReplacement("overheat")
        search.performImeAction()
        composeRule.onNodeWithTag("dashboard-source-Overheat").performClick()
        condition.assertTextContains(composeRule.activity.getString(R.string.dashboard_warning_overheat))
        condition.performScrollTo().performClick()
        composeRule.onNodeWithTag("dashboard-source-Overheat").assertIsDisplayed().assertIsSelected()
        composeRule.onNodeWithTag("dashboard-source-list").performScrollToNode(hasTestTag("dashboard-source-none"))
        composeRule.onNodeWithTag("dashboard-source-none").performClick()
        condition.assertTextContains(composeRule.activity.getString(R.string.dashboard_editor_none))
        gauge.assertTextContains(title)
    }

    @Test
    fun layersFollowCanvasSelectionAndKeepHiddenChildrenEditable() {
        openEditor()
        val canvas = composeRule.onNodeWithTag("dashboard-canvas")
        val frame = canvas.fetchSemanticsNode().boundsInRoot
        action("layers").performClick()
        val panel = composeRule.onNodeWithTag("dashboard-layers")
        assertTrue(panel.fetchSemanticsNode().boundsInRoot.center.x > frame.center.x)
        composeRule.onNodeWithTag("dashboard-layer-connection").assertDoesNotExist()
        canvas.performTouchInput { click(Offset(width * .1f, height * .11f)) }
        composeRule.onNodeWithTag("dashboard-layer-connection").assertIsDisplayed().assertIsSelected()
        composeRule.onNodeWithTag("dashboard-layer-hidden-check-engine", useUnmergedTree = true).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("dashboard-layer-check-engine").performClick()
        composeRule.onNodeWithTag("dashboard-layers-arrange").assertIsNotEnabled()
        composeRule.onNodeWithTag("dashboard-layer-edit-check-engine").assertIsDisplayed().performClick()
        composeRule.onNodeWithTag("dashboard-properties").assertIsDisplayed()
        composeRule.onNodeWithTag("dashboard-properties-close").performClick()
        composeRule.onNodeWithTag("dashboard-layer-check-engine").assertIsSelected()
        composeRule.onNodeWithTag("dashboard-layer-earlier").performClick()
        composeRule.onNodeWithTag("dashboard-layer-earlier").assertIsNotEnabled()
        composeRule.onNodeWithTag("dashboard-layer-later").performClick()
        composeRule.onNodeWithTag("dashboard-layer-expand-warnings").performScrollTo().performClick()
        composeRule.onNodeWithTag("dashboard-layer-connection").assertDoesNotExist()
        composeRule.onNodeWithTag("dashboard-layers-side").performClick()
        assertTrue(panel.fetchSemanticsNode().boundsInRoot.center.x < frame.center.x)
        assertEquals(frame, canvas.fetchSemanticsNode().boundsInRoot)
        composeRule.onNodeWithTag("dashboard-layers-close").performClick()
        composeRule.onNodeWithText(composeRule.activity.getString(R.string.dashboard_editor_modified)).assertDoesNotExist()
    }

    @Test
    fun layerDragMovesSeveralRowsInOneUndoWithoutMovingCanvasElements() {
        openEditor()
        val left = composeRule.onNodeWithTag("dashboard-element-left")
        val original = left.fetchSemanticsNode().boundsInRoot
        action("layers").performClick()
        val fuel = composeRule.onNodeWithTag("dashboard-layer-fuel")
        val coolant = composeRule.onNodeWithTag("dashboard-layer-coolant")
        assertTrue(fuel.fetchSemanticsNode().boundsInRoot.top < coolant.fetchSemanticsNode().boundsInRoot.top)
        composeRule.onNodeWithTag("dashboard-layer-drag-fuel").performTouchInput {
            swipe(center, center + Offset(0f, height * 2.4f))
        }
        fuel.assertIsSelected()
        assertTrue(fuel.fetchSemanticsNode().boundsInRoot.top > coolant.fetchSemanticsNode().boundsInRoot.top)
        assertEquals(original, left.fetchSemanticsNode().boundsInRoot)
        composeRule.onNodeWithTag("dashboard-layers-close").performClick()
        action("undo").performClick()
        val modified = composeRule.onNodeWithText(composeRule.activity.getString(R.string.dashboard_editor_modified))
        modified.assertDoesNotExist()
        action("redo").performClick()
        modified.assertExists()
        action("layers").performClick()
        fuel.assertIsSelected()
        assertTrue(fuel.fetchSemanticsNode().boundsInRoot.top > coolant.fetchSemanticsNode().boundsInRoot.top)
    }

    @Test
    fun longPressSupportsGroupingUngroupingAndBulkActions() {
        openEditor()
        action("layers").performClick()
        val left = composeRule.onNodeWithTag("dashboard-layer-left")
        val right = composeRule.onNodeWithTag("dashboard-layer-right")
        left.performScrollTo().performTouchInput { longClick() }
        left.assertIsSelected()
        val group = composeRule.onNodeWithTag("dashboard-layers-group")
        group.assertIsNotEnabled()
        right.performScrollTo().performClick()
        group.performClick()
        left.assertDoesNotExist()
        right.assertDoesNotExist()
        composeRule.onNodeWithTag("dashboard-layers-select").performClick()
        composeRule.onNodeWithTag("dashboard-layers-ungroup").performClick()
        left.assertIsSelected()
        right.assertIsSelected()
        composeRule.onNodeWithTag("dashboard-layers-duplicate").performClick()
        composeRule.onNodeWithTag("dashboard-layers-delete").performClick()
        left.performScrollTo().performClick()
        composeRule.onNodeWithTag("dashboard-layers-select").performClick()
        composeRule.onNodeWithTag("dashboard-layers-select").performClick()
        group.assertDoesNotExist()
        composeRule.onNodeWithTag("dashboard-layers-close").performClick()
        composeRule.onNodeWithTag("dashboard-edit-element").assertDoesNotExist()
        composeRule.onNodeWithTag("dashboard-element-left").assertIsDisplayed()
        composeRule.onNodeWithTag("dashboard-element-right").assertIsDisplayed()
    }

    @Test
    fun singleArrangementPreviewsFromPropertiesAndCanBeCancelled() {
        openDialProperties()
        val left = composeRule.onNodeWithTag("dashboard-element-left")
        val original = left.fetchSemanticsNode().boundsInRoot
        composeRule.onNodeWithTag("dashboard-properties-tab-2").performClick()
        composeRule.onNodeWithTag("dashboard-properties-arrange").performScrollTo().performClick()
        composeRule.onNodeWithTag("dashboard-arrange-apply").assertIsNotEnabled()
        composeRule.onNodeWithTag("dashboard-arrange-Right").performScrollTo().assertIsDisplayed().performClick()
        val canvas = composeRule.onNodeWithTag("dashboard-canvas")
        assertEquals(canvas.fetchSemanticsNode().boundsInRoot.right, left.fetchSemanticsNode().boundsInRoot.right, 1f)
        composeRule.onNodeWithTag("dashboard-arrange-CenterX").performScrollTo().performClick()
        assertEquals(canvas.fetchSemanticsNode().boundsInRoot.center.x, left.fetchSemanticsNode().boundsInRoot.center.x, 1f)
        canvas.performTouchInput { swipe(Offset(width * .4f, height * .5f), Offset(width * .2f, height * .5f)) }
        assertEquals(canvas.fetchSemanticsNode().boundsInRoot.center.x, left.fetchSemanticsNode().boundsInRoot.center.x, 1f)
        composeRule.onNodeWithTag("dashboard-arrange-close").performClick()
        assertEquals(original, left.fetchSemanticsNode().boundsInRoot)
        composeRule.onNodeWithTag("dashboard-properties-close").performClick()
        action("undo").assertIsNotEnabled()
    }

    @Test
    fun arrangementShowsBothGapToolsForThreeCardsAndKeepsSelectionOnSideChange() {
        openEditor()
        action("layers").performClick()
        composeRule.onNodeWithTag("dashboard-layers-select").performClick()
        for (id in listOf("coolant", "voltage", "fuel")) {
            composeRule.onNodeWithTag("dashboard-layer-$id").performScrollTo().performClick()
        }
        composeRule.onNodeWithTag("dashboard-layers-arrange").performClick()
        for (axis in listOf("X", "Y")) {
            composeRule.onNodeWithTag("dashboard-arrange-Space$axis").performScrollTo().assertIsDisplayed().assertIsNotEnabled()
        }
        val panel = composeRule.onNodeWithTag("dashboard-arrange")
        val before = panel.fetchSemanticsNode().boundsInRoot.center.x
        val right = composeRule.onNodeWithTag("dashboard-arrange-Right")
        right.performScrollTo().performClick()
        composeRule.onNodeWithTag("dashboard-arrange-side").performClick()
        assertTrue(panel.fetchSemanticsNode().boundsInRoot.center.x < before)
        right.assertIsSelected()
        composeRule.onNodeWithTag("dashboard-arrange-close").performClick()
        composeRule.onNodeWithTag("dashboard-layer-voltage").assertIsSelected()
    }

    @Test
    fun multiArrangementAppliesOnlyTheLastPreviewAsOneUndo() {
        openEditor()
        val left = composeRule.onNodeWithTag("dashboard-element-left")
        val right = composeRule.onNodeWithTag("dashboard-element-right")
        val original = left.fetchSemanticsNode().boundsInRoot to right.fetchSemanticsNode().boundsInRoot
        action("layers").performClick()
        composeRule.onNodeWithTag("dashboard-layer-left").performScrollTo().performTouchInput { longClick() }
        composeRule.onNodeWithTag("dashboard-layer-right").performScrollTo().performClick()
        composeRule.onNodeWithTag("dashboard-layers-arrange").performClick()
        composeRule.onNodeWithTag("dashboard-arrange-MatchWidth").assertIsNotEnabled()
        composeRule.onNodeWithTag("dashboard-arrange-Left").performScrollTo().performClick()
        assertEquals(original.first, right.fetchSemanticsNode().boundsInRoot)
        composeRule.onNodeWithTag("dashboard-arrange-CenterX").performClick()
        val aligned = left.fetchSemanticsNode().boundsInRoot
        assertEquals(aligned, right.fetchSemanticsNode().boundsInRoot)
        assertTrue(aligned.left > original.first.left)
        composeRule.onNodeWithTag("dashboard-arrange-apply").performClick()
        composeRule.onNodeWithTag("dashboard-layer-left").assertIsSelected()
        composeRule.onNodeWithTag("dashboard-layer-right").assertIsSelected()
        composeRule.onNodeWithTag("dashboard-layers-close").performClick()
        action("undo").performClick()
        assertEquals(original, left.fetchSemanticsNode().boundsInRoot to right.fetchSemanticsNode().boundsInRoot)
        action("undo").assertIsNotEnabled()
        action("redo").performClick()
        assertEquals(aligned, left.fetchSemanticsNode().boundsInRoot)
        assertEquals(aligned, right.fetchSemanticsNode().boundsInRoot)
    }

    private fun openEditor() {
        composeRule.waitUntil(10_000L) { composeRule.activity.rootNavigationController?.currentDestination != null }
        openDashboard()
        composeRule.onNodeWithTag("dashboard-controls").performClick()
        waitForRoute(DASHBOARD_SETTINGS_ROUTE)
        composeRule.onNodeWithTag("dashboard-open-editor-$DEFAULT_DESIGN_ID").performScrollTo().performClick()
        waitForRoute(DASHBOARD_EDITOR_ROUTE)
    }

    private fun openDialProperties() {
        openEditor()
        composeRule.onNodeWithTag("dashboard-canvas").performTouchInput { click(Offset(width * .25f, height * .5f)) }
        composeRule.onNodeWithTag("dashboard-edit-element").performClick()
        composeRule.onNodeWithTag("dashboard-properties").assertIsDisplayed()
    }

    // Android's first-use immersive hint can intercept device-wide key injection.
    private fun sendWindowKey(target: SemanticsNodeInteraction, code: Int) {
        val root = target.fetchSemanticsNode().root as ViewRootForTest
        composeRule.runOnIdle {
            val window = root.view.rootView
            val now = android.os.SystemClock.uptimeMillis()
            window.dispatchKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_DOWN, code, 0))
            window.dispatchKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_UP, code, 0))
        }
    }

    private fun action(name: String): SemanticsNodeInteraction {
        val tag = "dashboard-editor-$name"
        if (composeRule.onAllNodesWithTag(tag).fetchSemanticsNodes().isEmpty()) {
            composeRule.onNodeWithTag("dashboard-editor-more").performClick()
            return composeRule.onNodeWithTag(tag).performScrollTo()
        }
        return composeRule.onNodeWithTag(tag)
    }

    private fun openDashboard() {
        composeRule.activity.runOnUiThread {
            composeRule.activity.rootNavigationController?.navigate(HOME_ROUTE)
            composeRule.activity.openDashboard()
        }
        waitForRoute(DASHBOARD_ROUTE)
    }

    private fun addGraph() {
        action("add").performClick()
        composeRule.onNodeWithTag("dashboard-add-Graph").performScrollTo().performClick()
        composeRule.onNodeWithTag("dashboard-source-RPM").performClick()
        composeRule.onNodeWithTag("dashboard-edit-element").assertIsDisplayed()
    }

    private fun waitForRoute(route: String) {
        composeRule.waitUntil(10_000L) {
            composeRule.activity.rootNavigationController?.currentDestination?.route == route
        }
        assertTrue(composeRule.activity.rootNavigationController?.currentDestination?.route == route)
    }
}
