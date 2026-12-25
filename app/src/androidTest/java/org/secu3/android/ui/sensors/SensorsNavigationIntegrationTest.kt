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
package org.secu3.android.ui.sensors

import android.view.KeyEvent
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModelProvider
import androidx.navigation.NavHostController
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Rule
import org.junit.Test
import org.secu3.android.R
import org.secu3.android.models.SensorGaugeStyle
import org.secu3.android.models.sensors.GaugeType
import org.secu3.android.ui.MainActivity
import org.secu3.android.ui.SENSOR_SETTINGS_ROUTE
import org.secu3.android.ui.SENSORS_ROUTE
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout

class SensorsNavigationIntegrationTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    @Test fun rawPageAndSensorsViewModelSurviveSettingsNavigationAndRecreation() {
        val prefs = compose.activity.userPrefs
        val originalOldView = runBlocking { prefs.settings.first().oldSensorViewEnabled }
        try {
            runBlocking { prefs.setOldSensorViewEnabled(false) }
            val host = navigateToHomeAndSensors()
            val sensorsViewModel = currentSensorsViewModel()
            assertOverlayRoute(host, SENSORS_ROUTE)

            compose.onNodeWithText(context.getString(R.string.menu_raw_sensors)).performClick()
            compose.waitForIdle()
            compose.onNodeWithText(context.getString(R.string.menu_raw_sensors)).assertIsSelected()
            openSensorsSettings()
            assertEquals(SENSOR_SETTINGS_ROUTE, compose.activity.rootNavigationController?.currentDestination?.route)

            compose.onNodeWithTag("sensors-old-view-checkbox").performClick()
            compose.waitForIdle()
            compose.onNodeWithTag("sensors-old-view-checkbox").assertIsOn()
            compose.waitUntil(5_000) { runBlocking { prefs.settings.first().oldSensorViewEnabled } }

            compose.activityRule.scenario.recreate()
            compose.waitForIdle()
            val restoredHost = nativeHost()
            assertOverlayRoute(restoredHost, SENSOR_SETTINGS_ROUTE)
            compose.onNodeWithTag("sensors-old-view-checkbox").assertIsOn()
            compose.onNodeWithContentDescription(context.getString(R.string.back)).performClick()
            compose.waitForIdle()
            assertEquals(SENSORS_ROUTE, compose.activity.rootNavigationController?.currentDestination?.route)
            assertSame(sensorsViewModel, currentSensorsViewModel())
            compose.onNodeWithText(context.getString(R.string.menu_raw_sensors)).assertIsSelected()
            compose.onNodeWithText(context.getString(R.string.sensors_tab_title)).performClick()
            compose.waitForIdle()
            compose.onNodeWithTag("old-sensors-list").assertExists()

            openSensorsSettings()
            runBlocking { prefs.setOldSensorViewEnabled(false) }
            compose.waitForIdle()
            compose.onNodeWithTag("sensors-old-view-checkbox").assertIsOff()
            InstrumentationRegistry.getInstrumentation().sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)
            compose.waitForIdle()
            assertEquals(SENSORS_ROUTE, compose.activity.rootNavigationController?.currentDestination?.route)
            assertSame(sensorsViewModel, currentSensorsViewModel())
            compose.onNodeWithTag("gauges-grid").assertExists()

            compose.onNodeWithContentDescription(context.getString(R.string.back)).performClick()
            compose.waitForIdle()
            assertLegacyHome(nativeHost())
            compose.onNodeWithTag("home-card-sensors").performScrollTo().performClick()
            compose.waitForIdle()
            val reopenedViewModel = currentSensorsViewModel()
            org.junit.Assert.assertNotSame(sensorsViewModel, reopenedViewModel)
            compose.onNodeWithTag("gauges-grid").assertExists()
            InstrumentationRegistry.getInstrumentation().sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)
            compose.waitForIdle()
            assertLegacyHome(nativeHost())
        } finally {
            runBlocking { prefs.setOldSensorViewEnabled(originalOldView) }
        }
    }

    @Test fun gaugeStylePersistsAndUpdatesAcrossSettingsAndSensorsRoutes() {
        val prefs = compose.activity.userPrefs
        val originalStyle = runBlocking { prefs.settings.first().sensorGaugeStyle }
        try {
            runBlocking { prefs.setSensorGaugeStyle(SensorGaugeStyle.PreciseArc) }
            navigateToHomeAndSensors()
            val sensorsViewModel = currentSensorsViewModel()
            awaitGaugeStyle(sensorsViewModel, SensorGaugeStyle.PreciseArc)

            openSensorsSettings()
            chooseGaugeStyle(SensorGaugeStyle.Current)
            awaitGaugeStyle(sensorsViewModel, SensorGaugeStyle.Current)
            compose.onNodeWithContentDescription(context.getString(R.string.back)).performClick()

            openSensorsSettings()
            assertStyleLabel(R.string.sensor_gauge_style_current)
            chooseGaugeStyle(SensorGaugeStyle.PreciseArc)
            awaitGaugeStyle(sensorsViewModel, SensorGaugeStyle.PreciseArc)
            assertEquals("precise_arc", runBlocking { prefs.settings.first().sensorGaugeStyle.preferenceValue })
            assertStyleLabel(R.string.sensor_gauge_style_precise_arc)

            compose.activityRule.scenario.recreate()
            assertStyleLabel(R.string.sensor_gauge_style_precise_arc)
            compose.onNodeWithContentDescription(context.getString(R.string.back)).performClick()
            compose.waitForIdle()
            assertSame(sensorsViewModel, currentSensorsViewModel())
            awaitGaugeStyle(sensorsViewModel, SensorGaugeStyle.PreciseArc)

            runBlocking { prefs.setSensorGaugeStyle(SensorGaugeStyle.ThinNeedle) }
            awaitGaugeStyle(sensorsViewModel, SensorGaugeStyle.ThinNeedle)
            openSensorsSettings()
            assertStyleLabel(R.string.sensor_gauge_style_thin_needle)
        } finally {
            runBlocking { prefs.setSensorGaugeStyle(originalStyle) }
        }
    }

    @Test fun everyGaugeStyleSurvivesImmediateReturnToSensors() {
        val prefs = compose.activity.userPrefs
        val original = runBlocking { prefs.settings.first() }
        try {
            navigateToHomeAndSensors()
            val sensors = currentSensorsViewModel()
            awaitGaugeStyle(sensors, original.sensorGaugeStyle)
            // Select the original style last so every click must change the stored value.
            val styles = SensorGaugeStyle.entries.filterNot { it == original.sensorGaugeStyle } + original.sensorGaugeStyle
            for (style in styles) {
                openSensorsSettings()
                chooseGaugeStyle(style)
                compose.onNodeWithContentDescription(context.getString(R.string.back)).performClick()
                awaitGaugeStyle(sensors, style)
                compose.activityRule.scenario.onActivity {
                    assertEquals(SENSORS_ROUTE, it.rootNavigationController?.currentDestination?.route)
                }
            }
            assertEquals(original.oldSensorViewEnabled, runBlocking { prefs.settings.first().oldSensorViewEnabled })
        } finally {
            runBlocking { prefs.setSensorGaugeStyle(original.sensorGaugeStyle) }
        }
    }

    private fun chooseGaugeStyle(style: SensorGaugeStyle) {
        compose.onNodeWithTag("sensor-gauge-style-row").performScrollTo().performClick()
        compose.onNodeWithTag("sensor-gauge-style-${style.preferenceValue}").performScrollTo().performClick()
    }

    private fun awaitGaugeStyle(sensors: SensorsViewModel, expected: SensorGaugeStyle) {
        val prefs = compose.activity.userPrefs
        runBlocking {
            withTimeout(5_000) {
                prefs.settings.first { it.sensorGaugeStyle == expected }
                sensors.state.first { it.gaugeStyle == expected }
            }
        }
    }

    private fun assertStyleLabel(label: Int) {
        val text = context.getString(label)
        val value = hasTestTag("sensor-gauge-style-value") and hasText(text)
        compose.waitUntil(5_000) {
            compose.onAllNodes(value, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithTag("sensor-gauge-style-value", useUnmergedTree = true).assertTextEquals(text)
    }

    @Test fun independentChartCardCanCoexistWithGaugeAndPersistsInTheGrid() {
        val prefs = compose.activity.userPrefs
        val originalOldView = runBlocking { prefs.settings.first().oldSensorViewEnabled }
        var sensorsViewModel: SensorsViewModel? = null
        var addedGauge = false
        var addedChart = false
        var chartType: GaugeType? = null
        try {
            runBlocking { prefs.setOldSensorViewEnabled(false) }
            navigateToHomeAndSensors()
            sensorsViewModel = currentSensorsViewModel()
            val initial = runBlocking { withTimeout(5_000) { sensorsViewModel!!.gauges.first() } }
            val existingGaugeTypes = initial.filterNot { it.state.isChart }.map { it.state.gaugeType }.toSet()
            val existingChartTypes = initial.filter { it.state.isChart }.map { it.state.gaugeType }.toSet()
            chartType = existingGaugeTypes.firstOrNull { it !in existingChartTypes } ?: GaugeType.entries.first { it !in existingGaugeTypes }
            if (chartType !in existingGaugeTypes) {
                sensorsViewModel!!.cardEditor.addGauge(chartType!!)
                addedGauge = true
                runBlocking { withTimeout(5_000) { sensorsViewModel!!.gauges.first { items -> items.any { it.state.gaugeType == chartType && !it.state.isChart } } } }
            }
            val chartAlreadyPresent = chartType in existingChartTypes
            if (!chartAlreadyPresent) {
                compose.onNodeWithTag("sensors-add").performClick()
                compose.onNodeWithTag("sensors-add-chart").performClick()
                compose.onNodeWithTag("sensor-chart-choice-${chartType!!.name}").performScrollTo().performClick()
                addedChart = true
            }
            val chartTag = "sensor-chart-card-${chartType!!.name}"
            val gaugeTag = "gauge-${chartType!!.name}"
            compose.waitUntil(5_000) { compose.onAllNodesWithTag(chartTag).fetchSemanticsNodes().isNotEmpty() }
            compose.onNodeWithTag(gaugeTag).assertExists()
            compose.onNodeWithTag(chartTag).performScrollTo().assertIsDisplayed()

            compose.activityRule.scenario.recreate()
            compose.waitForIdle()
            compose.onNodeWithTag(chartTag).performScrollTo().assertIsDisplayed()
            compose.onNodeWithTag(gaugeTag).assertExists()

            if (addedChart) {
                compose.onNodeWithTag(chartTag).performClick()
                compose.onNodeWithTag("sensor-chart-delete-${chartType!!.name}").performClick()
                compose.waitUntil(5_000) { compose.onAllNodesWithTag(chartTag).fetchSemanticsNodes().isEmpty() }
                compose.onNodeWithTag(gaugeTag).assertExists()
                addedChart = false
            }
        } finally {
            val viewModel = sensorsViewModel
            val type = chartType
            if (viewModel != null && type != null) {
                if (addedChart) viewModel.cardEditor.deleteChart(type)
                if (addedGauge) viewModel.cardEditor.deleteGauge(type)
                runBlocking {
                    withTimeout(5_000) {
                        viewModel.gauges.first { items ->
                            (!addedChart || items.none { it.state.gaugeType == type && it.state.isChart }) &&
                                (!addedGauge || items.none { it.state.gaugeType == type && !it.state.isChart })
                        }
                    }
                }
            }
            runBlocking { prefs.setOldSensorViewEnabled(originalOldView) }
        }
    }

    private fun navigateToHomeAndSensors(): NavHostController {
        awaitRootNavigation()
        lateinit var host: NavHostController
        compose.activityRule.scenario.onActivity { activity ->
            host = requireNotNull(activity.rootNavigationController)
            host.navigate(org.secu3.android.ui.HOME_ROUTE)
        }
        compose.waitForIdle()
        compose.onNodeWithTag("home-card-sensors").performScrollTo().performClick()
        compose.waitForIdle()
        return host
    }

    private fun openSensorsSettings() {
        compose.onNodeWithContentDescription(context.getString(R.string.title_activity_settings)).performClick()
        compose.waitForIdle()
    }

    private fun currentSensorsViewModel(): SensorsViewModel {
        lateinit var viewModel: SensorsViewModel
        compose.activityRule.scenario.onActivity { activity ->
            val entry = requireNotNull(activity.rootNavigationController).getBackStackEntry(SENSORS_ROUTE)
            viewModel = ViewModelProvider(
                entry.viewModelStore,
                activity.defaultViewModelProviderFactory,
                entry.defaultViewModelCreationExtras,
            )[SensorsViewModel::class.java]
        }
        return viewModel
    }

    private fun nativeHost(): NavHostController {
        awaitRootNavigation()
        lateinit var host: NavHostController
        compose.activityRule.scenario.onActivity { activity ->
            host = requireNotNull(activity.rootNavigationController)
        }
        return host
    }

    private fun awaitRootNavigation() {
        compose.waitUntil(5_000) {
            var ready = false
            compose.activityRule.scenario.onActivity { ready = it.rootNavigationController?.currentDestination != null }
            ready
        }
    }

    private fun assertLegacyHome(host: NavHostController) {
        compose.activityRule.scenario.onActivity { activity ->
            assertEquals(org.secu3.android.ui.HOME_ROUTE, host.currentDestination?.route)
            assertEquals(Lifecycle.State.RESUMED, host.getBackStackEntry(org.secu3.android.ui.HOME_ROUTE).lifecycle.currentState)
            assertEquals(org.secu3.android.ui.HOME_ROUTE, activity.rootNavigationController?.currentDestination?.route)
        }
        compose.onNodeWithTag("home-card-sensors").assertExists()
    }

    private fun assertOverlayRoute(host: NavHostController, route: String) {
        compose.activityRule.scenario.onActivity { activity ->
            assertEquals(route, activity.rootNavigationController?.currentDestination?.route)
            host.getBackStackEntry(org.secu3.android.ui.HOME_ROUTE)
        }
    }
}
