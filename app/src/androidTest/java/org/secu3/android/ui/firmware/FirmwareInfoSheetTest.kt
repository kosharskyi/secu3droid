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
package org.secu3.android.ui.firmware

import android.content.res.Configuration
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.width
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertTrue
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.secu3.android.R
import org.secu3.android.models.packets.input.FirmwareInfoPacket

class FirmwareInfoSheetTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    @Test
    fun loadingStateShowsProgressAndHidesCapabilities() {
        composeTestRule.setContent {
            FirmwareInfoSheet(
                firmware = null,
                onDismiss = {},
            )
        }

        composeTestRule.onNodeWithText(context.getString(R.string.firmware_information_title)).assertIsDisplayed()
        composeTestRule.onNodeWithTag(FirmwareLoadingTag).assertIsDisplayed()
        composeTestRule.onAllNodesWithText("OBD_SUPPORT").assertCountEquals(0)
    }

    @Test
    fun firmwareShowsVersionAndCountsOnlyVisibleEnabledOptions() {
        composeTestRule.setContent {
            FirmwareInfoSheet(
                firmware = FirmwareInfoPacket(
                    tag = "secu3t-v6.4.2+build.2311",
                    options = enabledOptions(COPT_OBD_SUPPORT, COPT_ODDFIRE_ALGO, COPT_ATMEGA128, COPT_FUEL_INJECT),
                    version = intArrayOf(4, 6),
                ),
                onDismiss = {},
            )
        }

        composeTestRule.onNodeWithText(context.getString(R.string.firmware_version, "6.4")).assertIsDisplayed()
        composeTestRule.onNodeWithText("secu3t-v6.4.2+build.2311").assertIsDisplayed()
        composeTestRule.onNodeWithText(context.getString(R.string.firmware_enabled_capabilities) + " (3)").assertIsDisplayed()
        composeTestRule.onNodeWithText("GD_CONTROL").assertDoesNotExist()
        composeTestRule.onNodeWithText(context.getString(R.string.firmware_disabled_capabilities, 23))
            .performScrollTo().performClick()

        composeTestRule.onNodeWithTag("firmware-capability-OBD_SUPPORT-enabled").assertHasClickAction()
        composeTestRule.onNodeWithTag("firmware-capability-ODDFIRE_ALGO-enabled").assertHasClickAction()
        composeTestRule.onNodeWithTag("firmware-capability-FUEL_INJECT-enabled").assertHasClickAction()
        composeTestRule.onNodeWithTag("firmware-capability-GD_CONTROL-disabled").assertHasClickAction()
        composeTestRule.onNodeWithTag("firmware-capability-ATMEGA1284-disabled").assertHasClickAction()
    }

    @Test
    fun highestOptionBitIsDisplayedAsEnabled() {
        composeTestRule.setContent {
            FirmwareInfoSheet(
                firmware = FirmwareInfoPacket(options = 1 shl 31),
                onDismiss = {},
            )
        }

        composeTestRule.onNodeWithTag("firmware-capability-CKPS_NPLUS1-enabled").assertHasClickAction()
        composeTestRule.onNodeWithText(context.getString(R.string.firmware_disabled_capabilities, 25))
            .performScrollTo().performClick()
        composeTestRule.onNodeWithTag("firmware-capability-ODDFIRE_ALGO-disabled").assertHasClickAction()
        composeTestRule.onNodeWithTag("firmware-capability-CARB_AFR-disabled").assertHasClickAction()
    }

    @Test
    fun fullFirmwareTagRemainsVisibleAtNarrowWidthAndLargeFont() {
        val configuration = Configuration(context.resources.configuration).apply { fontScale = 1.7f }
        val tag = "SECU3-" + "A".repeat(42)
        val largeFontDensity = Density(composeTestRule.density.density, fontScale = 1.7f)
        composeTestRule.setContent {
            CompositionLocalProvider(
                LocalConfiguration provides configuration,
                LocalDensity provides largeFontDensity,
            ) {
                Box(Modifier.width(280.dp)) {
                    FirmwareInfoSheet(firmware = FirmwareInfoPacket(tag = tag), onDismiss = {})
                }
            }
        }

        val tagNode = composeTestRule.onNodeWithText(tag).assertIsDisplayed()
        var textLayout: TextLayoutResult? = null
        tagNode.performSemanticsAction(SemanticsActions.GetTextLayoutResult) { action ->
            val results = mutableListOf<TextLayoutResult>()
            action(results)
            textLayout = results.firstOrNull()
        }
        val layout = requireNotNull(textLayout)
        assertTrue(
            "At enlarged font in 280dp, tag wraps beyond two lines (lines=${layout.lineCount})",
            layout.lineCount > 2,
        )
        assertTrue("Firmware tag has no clipped text", !layout.hasVisualOverflow)
        assertEquals(48, tag.length)
    }

    @Test
    fun firmwarePanelIsCenteredAtBottomAndCappedOnWideWindow() {
        composeTestRule.setContent {
            Box(Modifier.fillMaxSize().testTag("firmware-test-window"), contentAlignment = androidx.compose.ui.Alignment.BottomCenter) {
                FirmwareInfoSheet(firmware = FirmwareInfoPacket(tag = "firmware"), onDismiss = {})
            }
        }

        val window = composeTestRule.onNodeWithTag("firmware-test-window").getUnclippedBoundsInRoot()
        val panel = composeTestRule.onNodeWithTag("firmware-sheet").getUnclippedBoundsInRoot()
        assertTrue("Firmware panel is no wider than 640dp", (panel.right - panel.left).value <= 640f)
        assertEquals("Firmware panel is centered", (window.left.value + window.right.value) / 2f, (panel.left.value + panel.right.value) / 2f, 1f)
        assertTrue("Firmware panel meets the bottom edge", window.bottom.value - panel.bottom.value <= 1f)
    }

    @Test
    fun ignoredBitsDoNotAffectCountsAndNewSourceResetsExplanation() {
        val packet = mutableStateOf(FirmwareInfoPacket(options = enabledOptions(3, 10, 11, 23, 25, 27)))
        val restoration = StateRestorationTester(composeTestRule)
        restoration.setContent { FirmwareInfoSheet(packet.value) {} }
        composeTestRule.onNodeWithText(context.getString(R.string.fw_none)).assertExists()
        val header = composeTestRule.onNodeWithText(context.getString(R.string.firmware_disabled_capabilities, 26))
        header.performScrollTo().performClick()
        composeTestRule.onNodeWithText("GD_CONTROL").performScrollTo().performClick()
        val explanation = composeTestRule.onNodeWithText(context.getString(R.string.fw_opt_gd_control))
        explanation.assertExists()
        restoration.emulateSavedInstanceStateRestore()
        explanation.assertExists()
        composeTestRule.onNodeWithText(context.getString(android.R.string.ok)).performClick()
        composeTestRule.onNodeWithText("GD_CONTROL").assertExists()
        header.performScrollTo().performClick()
        composeTestRule.onNodeWithText("GD_CONTROL").assertDoesNotExist()
        composeTestRule.runOnIdle { packet.value = FirmwareInfoPacket(options = -1) }
        composeTestRule.onNodeWithText(context.getString(R.string.firmware_enabled_capabilities) + " (26)").assertExists()
        composeTestRule.onNodeWithText("ICCAVR_COMPILER").assertDoesNotExist()
        composeTestRule.onNodeWithText("AVRGCC_COMPILER").assertDoesNotExist()
        composeTestRule.onNodeWithText("SECU3T").performScrollTo().performClick()
        val active = composeTestRule.onNodeWithText(context.getString(R.string.fw_opt_secu3t))
        active.assertExists()
        composeTestRule.runOnIdle { packet.value = FirmwareInfoPacket(tag = "other", options = -1) }
        active.assertDoesNotExist()
    }

    @Test
    fun closeButtonInvokesDismissCallback() {
        var dismissed = false

        composeTestRule.setContent {
            FirmwareInfoSheet(
                firmware = FirmwareInfoPacket(tag = "firmware"),
                onDismiss = { dismissed = true },
            )
        }

        composeTestRule.onNodeWithContentDescription(context.getString(R.string.close)).performClick()

        assertTrue(dismissed)
    }

    private fun enabledOptions(vararg bits: Int): Int {
        return bits.fold(0) { options, bit -> options or (1 shl bit) }
    }

    private companion object {
        const val COPT_OBD_SUPPORT = 0
        const val COPT_ODDFIRE_ALGO = 2
        const val COPT_ATMEGA128 = 3
        const val COPT_FUEL_INJECT = 28
    }
}
