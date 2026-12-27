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

import android.view.KeyEvent
import android.content.pm.ActivityInfo
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onChild
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.click
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModelProvider
import androidx.core.view.WindowInsetsControllerCompat
import kotlinx.coroutines.flow.MutableStateFlow
import androidx.navigation.NavHostController
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.secu3.android.R
import org.secu3.android.models.packets.input.FirmwareInfoPacket
import org.secu3.android.connection.Secu3ConnectionManager
import org.secu3.android.ui.MainActivityViewModel
import org.secu3.android.ui.parameters.ParameterEditRequest
import org.secu3.android.ui.parameters.ParamsViewModel
import org.secu3.android.domain.firmware.FirmwareEditorSession
import org.secu3.android.ui.firmwareeditor.FirmwareEditorViewModel
import org.junit.Assert.assertArrayEquals
import kotlinx.coroutines.runBlocking

class ParametersNavigationIntegrationTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    @Test fun parameterSettingsSaveDensityPairOfflineAndReturnToSelectedTab() {
        navigateNativeHostToHome()
        compose.onNodeWithTag("home-card-parameters").performClick()
        compose.waitForIdle()
        assertOnParametersRoute()

        val anglesTab = compose.onNodeWithText(compose.activity.getString(R.string.params_tab_angles_title))
        anglesTab.performClick()
        anglesTab.assertIsSelected()
        compose.onNodeWithTag("parameters-settings").assertIsEnabled().performClick()
        val primaryField = compose.onNodeWithTag("parameter-primary-fuel-density")
        val secondaryField = compose.onNodeWithTag("parameter-secondary-fuel-density")
        compose.waitUntil(5_000) {
            compose.onAllNodesWithTag("parameter-primary-fuel-density").fetchSemanticsNodes().isNotEmpty()
        }
        val primaryOriginal = primaryField.fetchSemanticsNode().config[SemanticsProperties.EditableText].text
        val secondaryOriginal = secondaryField.fetchSemanticsNode().config[SemanticsProperties.EditableText].text
        try {
            compose.onNodeWithText(compose.activity.getString(R.string.parameter_settings_title)).assertExists()
            primaryField.performTextReplacement("2.01")
            compose.onNodeWithTag("parameter-settings-save").assertIsNotEnabled()
            primaryField.performTextReplacement("0,72")
            secondaryField.performTextReplacement("0.54")
            compose.onNodeWithTag("parameter-settings-save").assertIsEnabled().performClick()
            compose.waitUntil(5_000) { compose.onAllNodesWithTag("parameters-settings").fetchSemanticsNodes().isNotEmpty() }
            assertOnParametersRoute()
            anglesTab.assertIsSelected()

            compose.activityRule.scenario.recreate()
            assertOnParametersRoute()
            anglesTab.assertIsSelected()
            compose.onNodeWithTag("parameters-settings").performClick()
            compose.onNodeWithTag("parameter-primary-fuel-density").assertTextContains("0.72")
            compose.onNodeWithTag("parameter-secondary-fuel-density").assertTextContains("0.54")
            primaryField.performTextReplacement("2.01")
            val restoreDefaults = compose.onNodeWithTag("parameter-settings-restore-defaults")
            restoreDefaults.performScrollTo().performClick()
            primaryField.assertTextContains("0.71")
            secondaryField.assertTextContains("0.536")
            compose.onNodeWithTag("parameter-settings-save").assertIsEnabled()
            compose.onNodeWithContentDescription(compose.activity.getString(R.string.back)).performClick()
            compose.onNodeWithTag("parameter-settings-unsaved-dialog").assertExists()
            compose.activityRule.scenario.recreate()
            compose.onNodeWithText(compose.activity.getString(android.R.string.cancel)).performClick()
            primaryField.assertTextContains("0.71")
            secondaryField.assertTextContains("0.536")
            compose.runOnIdle { compose.activity.onBackPressedDispatcher.onBackPressed() }
            compose.onNodeWithText(compose.activity.getString(R.string.dashboard_editor_discard)).performClick()
            assertOnParametersRoute()
            anglesTab.assertIsSelected()
            compose.onNodeWithTag("parameters-settings").performClick()
            primaryField.assertTextContains("0.72")
            secondaryField.assertTextContains("0.54")
            restoreDefaults.performScrollTo().performClick()
            compose.onNodeWithContentDescription(compose.activity.getString(R.string.back)).performClick()
            compose.onNodeWithTag("parameter-settings-confirm-save").performClick()
            compose.waitUntil(5_000) { compose.onAllNodesWithTag("parameters-settings").fetchSemanticsNodes().isNotEmpty() }
            compose.onNodeWithTag("parameters-settings").performClick()
            primaryField.assertTextContains("0.71")
            secondaryField.assertTextContains("0.536")
        } finally {
            var route: String? = null
            compose.activityRule.scenario.onActivity { route = it.rootNavigationController?.currentDestination?.route }
            if (route == PARAMETERS_ROUTE) {
                compose.onNodeWithTag("parameters-settings").performClick()
                route = PARAMETER_SETTINGS_ROUTE
            }
            if (route == PARAMETER_SETTINGS_ROUTE) {
                compose.onNodeWithTag("parameter-primary-fuel-density").performTextReplacement(primaryOriginal)
                compose.onNodeWithTag("parameter-secondary-fuel-density").performTextReplacement(secondaryOriginal)
                compose.onNodeWithTag("parameter-settings-save").performClick()
                compose.waitUntil(5_000) { compose.onAllNodesWithTag("parameters-settings").fetchSemanticsNodes().isNotEmpty() }
                assertOnParametersRoute()
            }
        }
    }

    @Test fun parameterTabsFollowFirmwareUpdatesAndResetWhenFirmwareClears() {
        navigateNativeHostToHome()
        compose.onNodeWithTag("home-card-parameters").performClick()
        compose.waitForIdle()
        val firmware = firmwareInfoFlow()
        val choke = compose.activity.getString(R.string.params_tab_choke_control_title)
        val injection = compose.activity.getString(R.string.params_tab_fuel_injection_title)
        val lambda = compose.activity.getString(R.string.params_tab_lambda_control_title)
        val gasDose = compose.activity.getString(R.string.params_tab_gas_dose_title)
        val throttle = compose.activity.getString(R.string.params_tab_el_throttle_title)
        val starter = compose.activity.getString(R.string.params_tab_start_title)
        val angles = compose.activity.getString(R.string.params_tab_angles_title)
        val security = compose.activity.getString(R.string.params_tab_security_title)
        val universalOutputs = compose.activity.getString(R.string.params_tab_universal_outputs_title)

        fun assertTab(title: String, count: Int) = compose.onAllNodesWithText(title).assertCountEquals(count)
        fun assertStableBaseOrder() {
            compose.onNodeWithTag("parameters-tabs-pill-0", useUnmergedTree = true).onChild().assertTextEquals(starter)
            compose.onNodeWithTag("parameters-tabs-pill-1", useUnmergedTree = true).onChild().assertTextEquals(angles)
            compose.onNodeWithTag("parameters-tabs-pill-11", useUnmergedTree = true).onChild().assertTextEquals(security)
            compose.onNodeWithTag("parameters-tabs-pill-12", useUnmergedTree = true).onChild().assertTextEquals(universalOutputs)
        }
        fun assertUnknownTabs() {
            assertTab(choke, 1)
            assertTab(injection, 0)
            assertTab(lambda, 0)
            assertTab(gasDose, 0)
            assertTab(throttle, 0)
            assertStableBaseOrder()
            compose.onNodeWithTag("parameters-tabs-pill-10", useUnmergedTree = true).onChild().assertTextEquals(choke)
        }

        try {
            assertUnknownTabs()
            compose.runOnIdle {
                firmware.value = FirmwareInfoPacket(options = (1 shl 28) or (1 shl 29) or (1 shl 30) or (1 shl 17) or (1 shl 22))
            }
            compose.waitUntil(5_000) {
                compose.onAllNodesWithText(injection).fetchSemanticsNodes().isNotEmpty() &&
                    compose.onAllNodesWithText(gasDose).fetchSemanticsNodes().isNotEmpty()
            }
            assertTab(choke, 1)
            assertTab(injection, 1)
            assertTab(lambda, 1)
            assertTab(gasDose, 1)
            assertTab(throttle, 0)
            assertStableBaseOrder()

            compose.runOnIdle { firmware.value = null }
            compose.waitUntil(5_000) {
                compose.onAllNodesWithText(injection).fetchSemanticsNodes().isEmpty() &&
                    compose.onAllNodesWithText(gasDose).fetchSemanticsNodes().isEmpty()
            }
            assertUnknownTabs()
        } finally {
            compose.runOnIdle { firmware.value = null }
        }
    }

    @Test fun homeBridgeCapsNativeHostAndBothBackPathsRestoreHome() {
        val nativeHost = navigateNativeHostToHome()
        compose.onNodeWithTag("home-card-parameters").performClick()
        compose.waitForIdle()

        compose.activityRule.scenario.onActivity { activity ->
            assertEquals(PARAMETERS_ROUTE, activity.rootNavigationController?.currentDestination?.route)
        }
        assertOnParametersRoute()

        clickParametersToolbarBack()
        assertNativeHomeRestored(nativeHost)

        compose.onNodeWithTag("home-card-parameters").performClick()
        compose.waitForIdle()
        assertOnParametersRoute()
        compose.activityRule.scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
        compose.waitForIdle()
        assertNativeHomeRestored(nativeHost)
    }

    @Test fun routePagerRestoreThenPopCreatesFreshViewModel() {
        navigateNativeHostToHome()
        compose.onNodeWithTag("home-card-parameters").performClick()
        compose.waitForIdle()
        val initialViewModel = currentParametersViewModel()
        val anglesTitle = compose.activity.getString(R.string.params_tab_angles_title)
        compose.onNodeWithText(anglesTitle).performClick()
        compose.waitForIdle()
        compose.onNodeWithText(anglesTitle).assertIsSelected()
        assertNull(initialViewModel.parameterEditSession)

        compose.activityRule.scenario.recreate()
        compose.waitForIdle()
        val retainedViewModel = currentParametersViewModel()
        assertSame(initialViewModel, retainedViewModel)
        compose.onNodeWithText(anglesTitle).assertIsSelected()
        assertNull(retainedViewModel.parameterEditSession)

        compose.runOnIdle {
            retainedViewModel.openParameterEditor(
                ParameterEditRequest.IntValue("Stale", 1, 0, 2, 1) {},
            )
        }
        compose.activityRule.scenario.onActivity { activity ->
            requireNotNull(activity.rootNavigationController).popBackStack()
        }
        compose.waitForIdle()
        assertNull(initialViewModel.parameterEditSession)
        compose.onNodeWithTag("home-card-parameters").performClick()
        compose.waitForIdle()
        val reopenedViewModel = currentParametersViewModel()
        assertNotSame(initialViewModel, reopenedViewModel)
        assertNull(reopenedViewModel.parameterEditSession)
    }

    @Test fun startAndHomeSettingsRoutesCapLegacyHostAndRestoreItOnBothBackPaths() {
        val nativeHost = nativeHost()
        compose.onNodeWithTag("start-settings").performClick()
        compose.waitForIdle()
        assertOnSettingsRoute(nativeHost)
        compose.onNodeWithContentDescription(compose.activity.getString(R.string.back)).performClick()
        compose.waitForIdle()
        assertNativeHostRestored(nativeHost, START_ROUTE)

        compose.onNodeWithTag("start-settings").performClick()
        compose.waitForIdle()
        assertOnSettingsRoute(nativeHost)
        InstrumentationRegistry.getInstrumentation().sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)
        compose.waitForIdle()
        assertNativeHostRestored(nativeHost, START_ROUTE)

        compose.activityRule.scenario.onActivity { nativeHost.navigate(HOME_ROUTE) }
        compose.waitForIdle()
        compose.onNodeWithTag("home-card-settings").performScrollTo().performClick()
        compose.waitForIdle()
        assertOnSettingsRoute(nativeHost)
        compose.onNodeWithContentDescription(compose.activity.getString(R.string.back)).performClick()
        compose.waitForIdle()
        assertNativeHostRestored(nativeHost, HOME_ROUTE)

        compose.onNodeWithTag("home-card-settings").performScrollTo().performClick()
        compose.waitForIdle()
        assertOnSettingsRoute(nativeHost)
        InstrumentationRegistry.getInstrumentation().sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)
        compose.waitForIdle()
        assertNativeHostRestored(nativeHost, HOME_ROUTE)
    }

    @Test fun settingsOverlayIsRestoredAcrossActivityRecreation() {
        val nativeHost = nativeHost()
        compose.onNodeWithTag("start-settings").performClick()
        compose.waitForIdle()
        assertOnSettingsRoute(nativeHost)
        compose.activityRule.scenario.recreate()
        compose.waitForIdle()
        val restoredHost = requireNotNull(compose.activity.rootNavigationController)
        assertOnSettingsRoute(restoredHost)
        compose.onNodeWithText(compose.activity.getString(R.string.title_activity_settings)).assertExists()
    }

    @Test fun startHomeFeatureAndReturnToStartUseOneRootBackStack() {
        var host = nativeHost()
        compose.activityRule.scenario.onActivity { it.openHome() }
        compose.waitForIdle()
        val homeViewModel = currentHomeViewModel()
        compose.onNodeWithTag("home-card-settings").performScrollTo().performClick()
        compose.waitForIdle()
        assertOnSettingsRoute(host)
        compose.onNodeWithContentDescription(compose.activity.getString(R.string.back)).performClick()
        compose.waitForIdle()
        assertNativeHostRestored(host, HOME_ROUTE)
        compose.activityRule.scenario.recreate()
        compose.waitForIdle()
        host = nativeHost()
        assertSame(homeViewModel, currentHomeViewModel())
        compose.activityRule.scenario.onActivity { assertEquals(true, it.openStart()) }
        compose.waitForIdle()
        assertNativeHostRestored(host, START_ROUTE)
        compose.activityRule.scenario.onActivity { activity ->
            try {
                activity.rootNavigationController?.getBackStackEntry(HOME_ROUTE)
                throw AssertionError("Returning to Start must remove Home and its child routes")
            } catch (_: IllegalArgumentException) { }
            activity.openHome()
        }
        compose.waitForIdle()
        assertNotSame(homeViewModel, currentHomeViewModel())
    }

    @Test fun acceptedHomeStopNavigatesToStartOnce() {
        compose.activityRule.scenario.onActivity { it.openHome() }
        compose.waitUntil(5_000) {
            compose.activity.rootNavigationController?.currentDestination?.route == HOME_ROUTE
        }
        compose.waitForIdle()
        val homeViewModel = currentHomeViewModel()

        compose.runOnIdle {
            homeViewModel.confirmExit()
            homeViewModel.confirmExit()
        }
        compose.waitUntil(5_000) {
            compose.activity.rootNavigationController?.currentDestination?.route == START_ROUTE
        }
        compose.activityRule.scenario.onActivity { activity ->
            assertEquals(START_ROUTE, activity.rootNavigationController?.currentDestination?.route)
            try {
                activity.rootNavigationController?.getBackStackEntry(HOME_ROUTE)
                throw AssertionError("Accepted Home exit must remove Home from the root back stack")
            } catch (_: IllegalArgumentException) { }
        }
    }

    @Test fun firmwareDialogKeepsHomeStartedConsumesSheetTouchesAndBackClosesOnlyDialog() {
        val host = openFirmwareFromHome()
        compose.onNodeWithText(compose.activity.getString(R.string.firmware_information_title))
            .performTouchInput { click(center) }
        compose.activityRule.scenario.onActivity { assertEquals(FIRMWARE_ROUTE, host.currentDestination?.route) }
        pressFirmwareBack()
        assertFirmwareClosed(host)
    }

    @Test fun firmwareOverlayClosesOnlyDialog() {
        val host = openFirmwareFromHome()
        val overlay = compose.onNodeWithTag("firmware-overlay")
        val top = overlay.fetchSemanticsNode().boundsInRoot.top
        val sheet = compose.onNodeWithTag("firmware-sheet", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        assertTrue("Expected an exposed area above the sheet", sheet.top > top)
        overlay.performTouchInput { click(Offset(center.x, (sheet.top - top) / 2f)) }
        assertFirmwareClosed(host)
    }

    @Test fun firmwareCloseButtonClosesOnlyDialog() {
        val host = openFirmwareFromHome()
        compose.onNodeWithContentDescription(compose.activity.getString(R.string.close)).performClick()
        assertFirmwareClosed(host)
    }

    private fun openFirmwareFromHome(): NavHostController {
        val host = navigateNativeHostToHome()
        compose.activityRule.scenario.onActivity { it.openFirmware() }
        compose.onNodeWithTag("firmware-overlay").assertIsDisplayed()
        compose.activityRule.scenario.onActivity {
            assertEquals(FIRMWARE_ROUTE, host.currentDestination?.route)
            assertEquals(Lifecycle.State.STARTED, host.getBackStackEntry(HOME_ROUTE).lifecycle.currentState)
        }
        return host
    }

    private fun pressFirmwareBack() {
        val root = compose.onNodeWithTag("firmware-overlay").fetchSemanticsNode().root as ViewRootForTest
        compose.runOnIdle {
            val window = root.view.rootView
            val now = android.os.SystemClock.uptimeMillis()
            window.dispatchKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_BACK, 0))
            window.dispatchKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_UP, KeyEvent.KEYCODE_BACK, 0))
        }
    }

    private fun assertFirmwareClosed(host: NavHostController) {
        assertNativeHomeRestored(host)
        compose.onNodeWithTag("firmware-overlay").assertDoesNotExist()
        compose.onNodeWithText(compose.activity.getString(R.string.disconnect_device_msg)).assertDoesNotExist()
    }

    @Test fun firmwareStarterUsesTheParentImageAcrossSettingsAndBack() {
        val host = nativeHost()
        compose.onNodeWithTag("start-firmware").performScrollTo().performClick()
        compose.waitForIdle()
        assertFullScreenComposeRoute(host, FIRMWARE_TOOLS_ROUTE, START_ROUTE)
        val editor = firmwareEditor()
        val input = ByteArray(131072).apply {
            "SECU-3 Firmware, Copyright (C) 2007 A. Shabelnikov, http://secu-3.org".toByteArray().copyInto(this, 20)
            byteArrayOf(0x40, 0x70, 3, 2).copyInto(this, 112509)
            byteArrayOf(0x50, 0x7a, 3).copyInto(this, 112519)
            byteArrayOf(0x76, 0x40, 0x34, 0x12).copyInto(this, 129020)
            this[112514] = 0x40 // SM_CONTROL
            this[112515] = 0x30 // FUEL_INJECT + GD_CONTROL
            this[112522 + 111] = 4
            this[112522 + 231] = 0x80.toByte()
            this[112522 + 143] = 100
            this[112522 + 270] = 100
            this[112522] = 0x58
            this[112523] = 2
            "First table".toByteArray().copyInto(this, 117635)
            fill(0x61, 129024, size - 4)
            "1284".toByteArray().copyInto(this, size - 4)
        }
        runBlocking { assertEquals(FirmwareEditorSession.Result.Success, editor.session.openDump(input)) }
        compose.onNodeWithText(compose.activity.getString(R.string.dashboard_editor_edit)).performScrollTo().performClick()
        compose.waitForIdle()
        assertFullScreenComposeRoute(host, FIRMWARE_EDITOR_ROUTE, FIRMWARE_TOOLS_ROUTE)
        val initial = requireNotNull(editor.document.value)
        val params = compose.activity.getString(R.string.editor_reserve)
        val back = compose.activity.getString(R.string.back)
        compose.onNodeWithText(compose.activity.getString(R.string.editor_io_remapping)).performScrollTo().performClick()
        compose.waitForIdle()
        assertFullScreenComposeRoute(host, FIRMWARE_IO_ROUTE, FIRMWARE_EDITOR_ROUTE)
        compose.onNodeWithTag("io-pin-0").assertTextContains("IGN_O1")
        compose.onNodeWithContentDescription(back).performClick()
        compose.waitForIdle()
        assertFullScreenComposeRoute(host, FIRMWARE_EDITOR_ROUTE, FIRMWARE_TOOLS_ROUTE)
        assertSame(initial, editor.document.value)
        val help = compose.activity.getString(R.string.editor_parameter_help_title)
        val row = compose.onNodeWithTag("starter_starter_off")
        fun assertStarterValue(expected: String) {
            val tag = "starter_starter_off-value"
            compose.waitUntil(5_000) {
                compose.onAllNodesWithTag(tag, useUnmergedTree = true).fetchSemanticsNodes().size == 1
            }
            compose.onNodeWithTag(tag, useUnmergedTree = true)
                .assertIsDisplayed().assertTextContains(expected, substring = true)
        }
        compose.onNodeWithText(params).performScrollTo().performClick()
        compose.waitForIdle()
        assertFullScreenComposeRoute(host, FIRMWARE_PARAMETERS_ROUTE, FIRMWARE_EDITOR_ROUTE)
        compose.onNodeWithText(params).assertExists()
        val starter = compose.onNodeWithText(compose.activity.getString(R.string.params_tab_start_title))
        val angles = compose.onNodeWithText(compose.activity.getString(R.string.params_tab_angles_title))
        starter.assertIsSelected()
        compose.onNodeWithText(compose.activity.getString(R.string.params_tab_security_title)).assertExists()
        compose.onNodeWithText(compose.activity.getString(R.string.params_tab_lambda_control_title)).assertExists()
        compose.onNodeWithContentDescription(compose.activity.getString(R.string.parameter_eeprom_save)).assertDoesNotExist()
        compose.onNodeWithTag("parameters-unavailable").assertDoesNotExist()
        compose.onNodeWithContentDescription(help).performClick()
        compose.onNodeWithText(compose.activity.getString(R.string.editor_parameters_help)).assertExists()
        compose.onNodeWithText(compose.activity.getString(android.R.string.ok)).performClick()
        assertStarterValue("600")
        row.performClick()
        compose.onNodeWithTag("numeric_increase").performClick()
        compose.onNodeWithTag("numeric_confirm").performClick()
        assertStarterValue("610")
        angles.performScrollTo().assertIsDisplayed().performClick().assertIsSelected()
        compose.onNodeWithTag("angles_max").performClick()
        compose.onNodeWithTag("numeric_increase").performClick()
        compose.onNodeWithTag("numeric_confirm").performClick()
        compose.onNodeWithTag("parameters-settings").performClick()
        compose.onNodeWithTag("parameter-primary-fuel-density").assertExists()
        compose.activityRule.scenario.recreate()
        compose.onNodeWithContentDescription(back).performClick()
        angles.assertIsSelected()
        compose.onNodeWithTag("angles_max-value", useUnmergedTree = true).assertTextContains("25", substring = true)
        compose.activityRule.scenario.recreate()
        angles.assertIsSelected()
        listOf(
            R.string.params_tab_idling_title to "idling_ifac1",
            R.string.params_tab_functions_title to "functions_gasoline",
            R.string.params_tab_temperature_title to "temperature_fan_on",
            R.string.params_tab_fuel_cutoff_title to "carbur_idle_low",
            R.string.params_tab_adc_errors_corr_title to "adc_map_factor",
            R.string.params_tab_ckps_title to "ckps_wheel",
            R.string.params_tab_knock_title to "knock_enable",
            R.string.params_tab_miscellaneous_title to "misc-period",
            R.string.params_tab_choke_control_title to "choke_steps",
            R.string.params_tab_security_title to "security-bt",
            R.string.params_tab_universal_outputs_title to "output-1-use",
            R.string.params_tab_fuel_injection_title to "inj-timing-0",
            R.string.params_tab_lambda_control_title to "lambda_strokes",
            R.string.params_tab_acceleration_title to "acceleration_tps_threshold",
            R.string.params_tab_ltft_title to "ltft_lower_clt",
            R.string.params_tab_gas_dose_title to "gas_dose_steps",
            R.string.params_tab_el_throttle_title to "dbw_etc_p",
        ).forEach { (titleRes, tag) ->
            compose.onNodeWithText(compose.activity.getString(titleRes))
                .performScrollTo().assertIsDisplayed().performClick().assertIsSelected()
            val field = compose.onNodeWithTag(tag).assertExists()
            when (titleRes) {
                R.string.params_tab_functions_title -> {
                    compose.onNodeWithTag("tps_learning_open").assertDoesNotExist()
                    compose.onNodeWithTag("apps1_learning_open").assertDoesNotExist()
                    field.performScrollTo().performClick()
                    compose.onNodeWithTag("functions_option_0").assertExists()
                    compose.onNodeWithTag("functions_option_4").performClick()
                    compose.onNodeWithTag("functions_gasoline-value", useUnmergedTree = true).assertTextContains("eeprom_set1")
                }
                R.string.params_tab_adc_errors_corr_title, R.string.params_tab_miscellaneous_title -> {
                    field.performScrollTo().performClick()
                    compose.onNodeWithTag("numeric_increase").performClick()
                    compose.onNodeWithTag("numeric_confirm").performClick()
                }
                R.string.params_tab_fuel_injection_title, R.string.params_tab_lambda_control_title,
                R.string.params_tab_acceleration_title, R.string.params_tab_ltft_title -> {
                    compose.onNodeWithTag("ltft-open-maps").assertDoesNotExist()
                    field.performScrollTo().performClick()
                    compose.onNodeWithTag("numeric_increase").performClick()
                    compose.onNodeWithTag("numeric_confirm").performClick()
                }
                R.string.params_tab_choke_control_title, R.string.params_tab_gas_dose_title -> {
                    val prefix = tag.removeSuffix("_steps")
                    compose.onNodeWithTag("${prefix}_manual_dec").assertDoesNotExist()
                    compose.onNodeWithTag("${prefix}_test").assertDoesNotExist()
                    field.performScrollTo().performClick()
                    compose.onNodeWithTag("numeric_increase").performClick()
                    compose.onNodeWithTag("numeric_confirm").performClick()
                }
                R.string.params_tab_security_title -> {
                    compose.onNodeWithTag("security-name").assertDoesNotExist()
                    compose.onNodeWithTag("security-password").assertDoesNotExist()
                    compose.onNodeWithTag("security-apply").assertDoesNotExist()
                    compose.onNodeWithTag("security-key1").performScrollTo().performTextReplacement("A1B")
                    compose.onNodeWithTag("security-key1-apply").assertDoesNotExist()
                    compose.onNodeWithTag("security-reserve").performScrollTo().performClick()
                    compose.onNodeWithTag("security-crc").performScrollTo().performClick()
                }
                R.string.params_tab_el_throttle_title -> {
                    compose.onNodeWithTag("dbw_home_position").assertDoesNotExist()
                    compose.onNodeWithTag("dbw_refresh").assertDoesNotExist()
                    field.performScrollTo().performClick()
                    compose.onNodeWithTag("numeric_increase").performClick()
                    compose.onNodeWithTag("numeric_confirm").performClick()
                }
                R.string.params_tab_universal_outputs_title -> field.performClick()
            }
        }
        starter.performScrollTo().assertIsDisplayed().performClick().assertIsSelected()
        assertStarterValue("610")
        assertSame(initial, firmwareEditor().document.value)

        compose.runOnIdle { compose.activity.onBackPressedDispatcher.onBackPressed() }
        compose.waitUntil(5_000) { editor.document.value?.modified == true }
        compose.waitForIdle()
        assertFullScreenComposeRoute(nativeHost(), FIRMWARE_EDITOR_ROUTE, FIRMWARE_TOOLS_ROUTE)
        input[112522] = 0x62
        input[112522 + 42] = 8 // 0.25 degrees
        input[112522 + 49] = 4 // eeprom_set1
        input[112522 + 73] = 16 // 0.001 * 16384
        input[112522 + 126] = 1 // 10 ms
        input[112522 + 164] = 4 // first output enabled
        input[112522 + 272] = 16 // one degree
        input[112522 + 256] = 1
        input[112522 + 267] = 1
        input[112522 + 452] = 1 // 0.25 °C
        input[112522 + 143] = 101
        input[112522 + 151] = 0x18 // reserve parameters and firmware CRC
        input[112522 + 152] = 0x1b
        input[112522 + 153] = 0x0a
        input[112522 + 270] = 101
        input[112522 + 479] = 1 // 0.00025 * 4096
        assertArrayEquals(input, editor.document.value!!.image.originalBytes())
        compose.onNodeWithText(params).performScrollTo().performClick()
        assertStarterValue("610")
        compose.onNodeWithContentDescription(back).performClick()
        val importParameters = compose.activity.getString(R.string.editor_import_parameters)
        compose.waitUntil(5_000) { compose.onAllNodesWithText(importParameters).fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithContentDescription(back).performClick()
        compose.waitForIdle()
        assertFullScreenComposeRoute(nativeHost(), FIRMWARE_TOOLS_ROUTE, START_ROUTE)
        compose.onNodeWithText(compose.activity.getString(R.string.dashboard_editor_unsaved_title)).assertExists()
        compose.onNodeWithContentDescription(back).performClick()
        compose.onNodeWithText(compose.activity.getString(R.string.dashboard_editor_discard)).assertExists()
    }

    private fun firmwareEditor(): FirmwareEditorViewModel {
        lateinit var viewModel: FirmwareEditorViewModel
        compose.activityRule.scenario.onActivity { activity ->
            val controller = requireNotNull(activity.rootNavigationController)
            val entry = controller.getBackStackEntry(FIRMWARE_TOOLS_ROUTE)
            viewModel = ViewModelProvider(
                entry.viewModelStore,
                activity.defaultViewModelProviderFactory,
                entry.defaultViewModelCreationExtras,
            )[FirmwareEditorViewModel::class.java]
        }
        return viewModel
    }

    @Test fun firmwareToolsReturnsToStart() {
        val host = nativeHost()
        compose.onNodeWithTag("start-firmware").performScrollTo().performClick()
        compose.waitForIdle()
        assertFullScreenComposeRoute(host, FIRMWARE_TOOLS_ROUTE, START_ROUTE)
        compose.onNodeWithText(compose.activity.getString(R.string.editor_open)).assertIsEnabled()
        compose.onNodeWithText(compose.activity.getString(R.string.dashboard_editor_edit)).assertDoesNotExist()
        InstrumentationRegistry.getInstrumentation().sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)
        compose.waitForIdle()
        assertNativeHostRestored(host, START_ROUTE)
    }

    @Test fun startAndHomeLogsRoutesRestoreTheirLegacyDestinations() {
        val host = nativeHost()
        compose.onNodeWithTag("start-logs").performClick()
        compose.waitForIdle()
        assertFullScreenComposeRoute(host, LOGS_ROUTE, START_ROUTE)
        InstrumentationRegistry.getInstrumentation().sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)
        compose.waitForIdle()
        assertNativeHostRestored(host, START_ROUTE)

        compose.activityRule.scenario.onActivity { host.navigate(HOME_ROUTE) }
        compose.waitForIdle()
        compose.onNodeWithTag("home-card-logs").performScrollTo().performClick()
        compose.waitForIdle()
        assertFullScreenComposeRoute(host, LOGS_ROUTE, HOME_ROUTE)
        compose.onNodeWithContentDescription(compose.activity.getString(R.string.log_settings_title)).performClick()
        compose.waitForIdle()
        assertFullScreenComposeRoute(host, LOG_SETTINGS_ROUTE, LOGS_ROUTE)
        InstrumentationRegistry.getInstrumentation().sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)
        compose.waitForIdle()
        assertFullScreenComposeRoute(host, LOGS_ROUTE, HOME_ROUTE)
        compose.onNodeWithContentDescription(compose.activity.getString(R.string.back)).performClick()
        compose.waitForIdle()
        assertNativeHostRestored(host, HOME_ROUTE)
    }

    @Test fun homeErrorsRoutePreservesSharedAppearanceAndNativeHost() {
        val host = navigateNativeHostToHome()
        var originalStatusBarColor = 0
        var originalNavigationBarColor = 0
        var originalLightStatusBars = false
        var originalLightNavigationBars = false
        compose.activityRule.scenario.onActivity { activity ->
            originalStatusBarColor = activity.window.statusBarColor
            originalNavigationBarColor = activity.window.navigationBarColor
            val insets = WindowInsetsControllerCompat(activity.window, activity.window.decorView)
            originalLightStatusBars = insets.isAppearanceLightStatusBars
            originalLightNavigationBars = insets.isAppearanceLightNavigationBars
        }

        compose.onNodeWithTag("home-card-errors").performScrollTo().performClick()
        compose.waitForIdle()
        assertFullScreenComposeRoute(host, ERRORS_ROUTE, HOME_ROUTE)
        compose.onAllNodesWithText(compose.activity.getString(R.string.ltft_maps_title)).assertCountEquals(0)
        compose.activityRule.scenario.onActivity { activity ->
            val insets = WindowInsetsControllerCompat(activity.window, activity.window.decorView)
            assertEquals(originalLightStatusBars, insets.isAppearanceLightStatusBars)
            assertEquals(originalLightNavigationBars, insets.isAppearanceLightNavigationBars)
        }
        InstrumentationRegistry.getInstrumentation().sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)
        compose.waitForIdle()
        assertNativeHostRestored(host, HOME_ROUTE)
        compose.activityRule.scenario.onActivity { activity ->
            val insets = WindowInsetsControllerCompat(activity.window, activity.window.decorView)
            assertEquals(originalStatusBarColor, activity.window.statusBarColor)
            assertEquals(originalNavigationBarColor, activity.window.navigationBarColor)
            assertEquals(originalLightStatusBars, insets.isAppearanceLightStatusBars)
            assertEquals(originalLightNavigationBars, insets.isAppearanceLightNavigationBars)
        }
    }

    @Test fun errorsClearIsHiddenOfflineAcrossRecreation() {
        navigateNativeHostToHome()
        compose.onNodeWithTag("home-card-errors").performScrollTo().performClick()

        fun assertOfflineErrors() {
            compose.onNodeWithText(compose.activity.getString(R.string.errors_title_ecu)).assertIsDisplayed()
            compose.onNodeWithTag("errors-clear-button").assertDoesNotExist()
            compose.onNodeWithText(compose.activity.getString(R.string.dialog_confirm_clear_errors_message)).assertDoesNotExist()
        }
        assertOfflineErrors()
        compose.activityRule.scenario.recreate()
        assertOfflineErrors()
    }

    @Test fun firmwareModalKeepsHomeStartedBackClosesOnlySheetAndViewModelIsPerEntry() {
        val host = openFirmwareFromHome()
        compose.onNodeWithText(compose.activity.getString(R.string.firmware_information_title)).assertExists()

        var firstViewModel: org.secu3.android.ui.firmware.FirmwareViewModel? = null
        compose.activityRule.scenario.onActivity { activity ->
            assertEquals(Lifecycle.State.STARTED, host.getBackStackEntry(HOME_ROUTE).lifecycle.currentState)
            assertEquals(FIRMWARE_ROUTE, activity.rootNavigationController?.currentDestination?.route)
            val entry = requireNotNull(activity.rootNavigationController).getBackStackEntry(FIRMWARE_ROUTE)
            firstViewModel = ViewModelProvider(entry.viewModelStore, activity.defaultViewModelProviderFactory, entry.defaultViewModelCreationExtras)[org.secu3.android.ui.firmware.FirmwareViewModel::class.java]
        }

        compose.activityRule.scenario.recreate()
        compose.waitForIdle()
        val restoredHost = nativeHost()
        var restoredViewModel: org.secu3.android.ui.firmware.FirmwareViewModel? = null
        compose.activityRule.scenario.onActivity { activity ->
            val entry = requireNotNull(activity.rootNavigationController).getBackStackEntry(FIRMWARE_ROUTE)
            restoredViewModel = ViewModelProvider(entry.viewModelStore, activity.defaultViewModelProviderFactory, entry.defaultViewModelCreationExtras)[org.secu3.android.ui.firmware.FirmwareViewModel::class.java]
            assertEquals(Lifecycle.State.STARTED, restoredHost.getBackStackEntry(HOME_ROUTE).lifecycle.currentState)
        }
        assertSame(firstViewModel, restoredViewModel)
        pressFirmwareBack()
        assertFirmwareClosed(restoredHost)
        compose.onNodeWithTag("home-ecu-status", useUnmergedTree = true).assertExists()
        compose.onAllNodesWithText(compose.activity.getString(R.string.disconnect_device)).assertCountEquals(0)

        compose.activityRule.scenario.onActivity { it.openFirmware() }
        compose.waitForIdle()
        var reopenedViewModel: org.secu3.android.ui.firmware.FirmwareViewModel? = null
        compose.activityRule.scenario.onActivity { activity ->
            val entry = requireNotNull(activity.rootNavigationController).getBackStackEntry(FIRMWARE_ROUTE)
            reopenedViewModel = ViewModelProvider(entry.viewModelStore, activity.defaultViewModelProviderFactory, entry.defaultViewModelCreationExtras)[org.secu3.android.ui.firmware.FirmwareViewModel::class.java]
        }
        assertNotSame(restoredViewModel, reopenedViewModel)
    }

    @Test fun firmwarePanelSideGutterDismissesOnlyDialogInLandscapeWindow() {
        var previousOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        compose.activityRule.scenario.onActivity { activity ->
            previousOrientation = activity.requestedOrientation
            activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
        }
        try {
            compose.waitUntil(5_000) {
                compose.activity.resources.configuration.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE
            }
            val host = openFirmwareFromHome()
            val windowWidth = compose.activity.resources.configuration.screenWidthDp
            assertTrue("Landscape tablet window is wider than the sheet cap", windowWidth > 640)

            val overlay = compose.onNodeWithTag("firmware-overlay")
            val area = overlay.fetchSemanticsNode().boundsInRoot
            val panel = compose.onNodeWithTag("firmware-sheet", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
            assertTrue("Firmware sheet leaves a side gutter on the tablet", panel.right < area.right)
            overlay.performTouchInput {
                click(Offset((panel.right + area.right) / 2f, panel.center.y) - area.topLeft)
            }
            assertFirmwareClosed(host)
            compose.onAllNodesWithText(compose.activity.getString(R.string.firmware_information_title)).assertCountEquals(0)
        } finally {
            compose.activityRule.scenario.onActivity { it.requestedOrientation = previousOrientation }
        }
    }

    private fun navigateNativeHostToHome(): NavHostController {
        val nativeHost = nativeHost()
        compose.activityRule.scenario.onActivity { nativeHost.navigate(HOME_ROUTE) }
        compose.waitForIdle()
        return nativeHost
    }

    private fun nativeHost(): NavHostController {
        compose.waitUntil(5_000) {
            var ready = false
            compose.activityRule.scenario.onActivity { ready = it.rootNavigationController?.currentDestination != null }
            ready
        }
        lateinit var nativeHost: NavHostController
        compose.activityRule.scenario.onActivity { activity ->
            nativeHost = requireNotNull(activity.rootNavigationController)
        }
        return nativeHost
    }

    private fun currentParametersViewModel(): ParamsViewModel {
        lateinit var viewModel: ParamsViewModel
        compose.activityRule.scenario.onActivity { activity ->
            val controller = requireNotNull(activity.rootNavigationController)
            val entry = controller.getBackStackEntry(PARAMETERS_ROUTE)
            viewModel = ViewModelProvider(
                entry.viewModelStore,
                activity.defaultViewModelProviderFactory,
                entry.defaultViewModelCreationExtras,
            )[ParamsViewModel::class.java]
        }
        return viewModel
    }

    @Suppress("UNCHECKED_CAST")
    private fun firmwareInfoFlow(): MutableStateFlow<FirmwareInfoPacket?> {
        lateinit var flow: MutableStateFlow<FirmwareInfoPacket?>
        compose.activityRule.scenario.onActivity { activity ->
            val manager = ViewModelProvider(activity)[MainActivityViewModel::class.java].connectionManager
            val field = Secu3ConnectionManager::class.java.getDeclaredField("_firmwareInfo")
            field.isAccessible = true
            flow = field.get(manager) as MutableStateFlow<FirmwareInfoPacket?>
        }
        return flow
    }

    private fun currentHomeViewModel(): org.secu3.android.ui.home.HomeViewModel {
        lateinit var viewModel: org.secu3.android.ui.home.HomeViewModel
        compose.activityRule.scenario.onActivity { activity ->
            val entry = requireNotNull(activity.rootNavigationController).getBackStackEntry(HOME_ROUTE)
            viewModel = ViewModelProvider(entry.viewModelStore, activity.defaultViewModelProviderFactory, entry.defaultViewModelCreationExtras)[org.secu3.android.ui.home.HomeViewModel::class.java]
        }
        return viewModel
    }

    private fun assertOnParametersRoute() {
        compose.onNodeWithText(compose.activity.getString(R.string.title_activity_param)).assertExists()
        compose.waitUntil(5_000) {
            var resumed = false
            compose.activityRule.scenario.onActivity { activity ->
                val entry = activity.rootNavigationController?.currentBackStackEntry
                resumed = entry?.destination?.route == PARAMETERS_ROUTE && entry.lifecycle.currentState == Lifecycle.State.RESUMED
            }
            resumed
        }
    }

    private fun assertOnSettingsRoute(nativeHost: NavHostController) {
        compose.activityRule.scenario.onActivity { activity ->
            val underlying = nativeHost.previousBackStackEntry
            assertEquals(Lifecycle.State.CREATED, underlying?.lifecycle?.currentState)
            assertEquals(SETTINGS_ROUTE, activity.rootNavigationController?.currentDestination?.route)
            assertEquals(Lifecycle.State.RESUMED, nativeHost.getBackStackEntry(SETTINGS_ROUTE).lifecycle.currentState)
        }
        compose.onNodeWithText(compose.activity.getString(R.string.title_activity_settings)).assertExists()
    }

    private fun assertFullScreenComposeRoute(nativeHost: NavHostController, route: String, destination: String) {
        compose.activityRule.scenario.onActivity { activity ->
            val underlying = nativeHost.getBackStackEntry(destination)
            assertEquals(Lifecycle.State.CREATED, underlying.lifecycle.currentState)
            assertEquals(Lifecycle.State.RESUMED, nativeHost.getBackStackEntry(route).lifecycle.currentState)
            assertEquals(route, activity.rootNavigationController?.currentDestination?.route)
        }
    }

    private fun assertNativeHostRestored(nativeHost: NavHostController, destination: String) {
        compose.activityRule.scenario.onActivity { activity ->
            assertEquals(destination, nativeHost.currentDestination?.route)
            assertEquals(Lifecycle.State.RESUMED, nativeHost.getBackStackEntry(destination).lifecycle.currentState)
            assertEquals(destination, activity.rootNavigationController?.currentDestination?.route)
        }
    }

    private fun clickParametersToolbarBack() {
        compose.onNodeWithContentDescription(compose.activity.getString(R.string.back)).performClick()
        compose.waitForIdle()
    }

    private fun assertNativeHomeRestored(nativeHost: NavHostController) {
        compose.waitUntil(5_000) {
            var restored = false
            compose.activityRule.scenario.onActivity { activity ->
                val entry = nativeHost.currentBackStackEntry
                restored = entry?.destination?.route == HOME_ROUTE &&
                    entry.lifecycle.currentState == Lifecycle.State.RESUMED &&
                    activity.rootNavigationController?.currentDestination?.route == HOME_ROUTE
            }
            restored
        }
        assertNativeHostRestored(nativeHost, HOME_ROUTE)
        compose.onNodeWithTag("home-card-parameters").assertExists()
    }
}
