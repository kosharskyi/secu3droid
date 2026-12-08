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

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.onNodeWithText
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.secu3.android.R
import org.secu3.android.domain.dashboard.DashboardLayoutRepository.Companion.DEFAULT_DESIGN_ID
import org.secu3.android.ui.DASHBOARD_EDITOR_ROUTE
import org.secu3.android.ui.DASHBOARD_ROUTE
import org.secu3.android.ui.DASHBOARD_SETTINGS_ROUTE
import org.secu3.android.ui.HOME_ROUTE
import org.secu3.android.ui.MainActivity
import org.secu3.android.ui.SETTINGS_ROUTE

class DashboardGaugeNavigationTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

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
        composeRule.onNodeWithText(activity.getString(R.string.dashboard_settings_title)).assertIsDisplayed()
        composeRule.onNodeWithTag("dashboard-canvas").assertDoesNotExist()
        val switchToDark = composeRule.activity.getString(R.string.dashboard_theme_switch_to_dark)
        val switchToLight = composeRule.activity.getString(R.string.dashboard_theme_switch_to_light)
        val initiallyLight = composeRule.onAllNodesWithText(switchToDark).fetchSemanticsNodes().isNotEmpty()
        val nextSwitch = if (initiallyLight) switchToLight else switchToDark
        composeRule.onNodeWithTag("dashboard-theme-toggle-row").performScrollTo().performClick()
        composeRule.onNodeWithText(nextSwitch).assertIsDisplayed()

        composeRule.onNodeWithTag("dashboard-open-editor-$DEFAULT_DESIGN_ID").performScrollTo().performClick()
        waitForRoute(DASHBOARD_EDITOR_ROUTE)
        assertEquals(liveGearBounds, controls.fetchSemanticsNode().boundsInRoot)
        assertEquals(liveCanvasBounds, composeRule.onNodeWithTag("dashboard-canvas").fetchSemanticsNode().boundsInRoot)
        assertEquals(
            composeRule.onNodeWithTag("dashboard-editor-screen").fetchSemanticsNode().boundsInRoot,
            composeRule.onNodeWithTag("dashboard-canvas").fetchSemanticsNode().boundsInRoot,
        )
        composeRule.activity.runOnUiThread { composeRule.activity.onBackPressedDispatcher.onBackPressed() }
        waitForRoute(DASHBOARD_SETTINGS_ROUTE)
        composeRule.onNodeWithText(nextSwitch).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithContentDescription(activity.getString(R.string.back)).performClick()
        waitForRoute(DASHBOARD_ROUTE)
        controls.performClick()
        waitForRoute(DASHBOARD_SETTINGS_ROUTE)
        composeRule.onNodeWithText(nextSwitch).performScrollTo().assertIsDisplayed()

        composeRule.activity.runOnUiThread {
            requireNotNull(composeRule.activity.rootNavigationController).popBackStack(HOME_ROUTE, inclusive = false)
            composeRule.activity.openDashboard()
        }
        waitForRoute(DASHBOARD_ROUTE)
        controls.performClick()
        waitForRoute(DASHBOARD_SETTINGS_ROUTE)
        composeRule.onNodeWithText(if (initiallyLight) switchToDark else switchToLight).performScrollTo().assertIsDisplayed()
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
        composeRule.onNodeWithTag("dashboard-controls").performClick()
        composeRule.onNodeWithTag("dashboard-editor-more").assertIsDisplayed().performClick()
        val snapOff = composeRule.activity.getString(R.string.dashboard_editor_snap_off)
        val guidesOn = composeRule.activity.getString(R.string.dashboard_editor_guides_on)
        val guidesOff = composeRule.activity.getString(R.string.dashboard_editor_guides_off)
        composeRule.onNodeWithText(snapOff).assertIsDisplayed()
        composeRule.onNodeWithText(guidesOn).assertIsDisplayed()
        composeRule.onNodeWithTag("dashboard-editor-guides").performClick()
        composeRule.onNodeWithText(guidesOff).assertIsDisplayed()
        composeRule.onNodeWithText(snapOff).assertIsDisplayed()
        composeRule.onNodeWithText(composeRule.activity.getString(R.string.close)).performClick()
        addGraph()
        composeRule.onNodeWithTag("dashboard-edit-element").performClick()
        composeRule.onNodeWithText(composeRule.activity.getString(R.string.delete)).performScrollTo().performClick()
        composeRule.onNodeWithTag("dashboard-edit-element").assertDoesNotExist()
        addGraph()
        composeRule.activity.runOnUiThread { composeRule.activity.onBackPressedDispatcher.onBackPressed() }
        composeRule.onNodeWithText(composeRule.activity.getString(R.string.dashboard_editor_unsaved_title)).assertIsDisplayed()
        composeRule.onNodeWithText(composeRule.activity.getString(R.string.dashboard_editor_discard)).performClick()
        waitForRoute(DASHBOARD_SETTINGS_ROUTE)
    }

    private fun openDashboard() {
        composeRule.activity.runOnUiThread {
            composeRule.activity.rootNavigationController?.navigate(HOME_ROUTE)
            composeRule.activity.openDashboard()
        }
        waitForRoute(DASHBOARD_ROUTE)
    }

    private fun addGraph() {
        composeRule.onNodeWithTag("dashboard-controls").performClick()
        composeRule.onNodeWithTag("dashboard-editor-add").performClick()
        composeRule.onNodeWithTag("dashboard-add-Graph").performScrollTo().performClick()
        composeRule.onNodeWithTag("dashboard-edit-element").assertIsDisplayed()
    }

    private fun waitForRoute(route: String) {
        composeRule.waitUntil(10_000L) {
            composeRule.activity.rootNavigationController?.currentDestination?.route == route
        }
        assertTrue(composeRule.activity.rootNavigationController?.currentDestination?.route == route)
    }
}
