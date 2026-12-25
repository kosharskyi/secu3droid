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
package org.secu3.android.ui.parameters

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createComposeRule
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.secu3.android.models.packets.input.FirmwareInfoPacket
import org.secu3.android.domain.parameters.ParameterCapabilities
import org.secu3.android.domain.parameters.StarterValues
import org.secu3.android.domain.parameters.TemperatureValues
import org.secu3.android.ui.compose.SecuComposeTheme
import org.secu3.android.ui.parameters.pages.compose.*

class ParameterAvailabilityTest {
    @get:Rule val compose = createComposeRule()

    @Test fun actualFirmwareOptionsDisableAndEnableTemperatureControls() {
        val options = mutableStateOf(0)
        var edits = 0
        compose.setContent {
            SecuComposeTheme {
                TemperatureScreen(TemperatureValues(95f, 90f, 100, 1.6f, 2.5f, 1200, 60f, false, false, false),
                    { edits++ }, { _, _ -> }, capabilities = ParameterCapabilities(FirmwareInfoPacket(options = options.value)))
            }
        }
        compose.onNodeWithTag("temperature_flag_pwm_control-switch").assertIsNotEnabled()
        compose.onNodeWithTag("temperature_ac_on").performScrollTo().assertIsNotEnabled()
        compose.runOnIdle { options.value = (1 shl 28) or (1 shl 8) }
        compose.onNodeWithTag("temperature_ac_on").assertIsEnabled().performClick()
        compose.onNodeWithTag("temperature_flag_pwm_control-switch").performScrollTo().assertIsEnabled()
        assertEquals(1, edits)
    }

    @Test fun rereadingStarterKeepsTheSamePageScrollPosition() {
        val data = StarterValues(0, 0, 0f, 0f, 0, 0, 0f, 0f, 0f, 0f, 0, false, false)
        val state = mutableStateOf<StarterValues?>(data)
        compose.setContent { SecuComposeTheme { StarterScreen(state.value, {}, { _, _ -> }) } }
        val last = "starter_flag_row_limit_cranking_pw"
        compose.onNodeWithTag(last).performScrollTo().assertIsDisplayed()
        val before = compose.onNodeWithTag(last).fetchSemanticsNode().boundsInRoot.top
        compose.runOnIdle { state.value = null }
        compose.onNodeWithTag("starter_loading").assertIsDisplayed()
        compose.runOnIdle { state.value = data }
        compose.onNodeWithTag(last).assertIsDisplayed()
        assertEquals(before, compose.onNodeWithTag(last).fetchSemanticsNode().boundsInRoot.top, 1f)
    }
}
