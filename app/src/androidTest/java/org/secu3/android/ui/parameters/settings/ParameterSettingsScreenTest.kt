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
package org.secu3.android.ui.parameters.settings

import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.secu3.android.R
import org.secu3.android.ui.compose.SecuComposeTheme
import org.secu3.android.utils.prefs.FuelDensities
import org.secu3.android.utils.prefs.IsolatedUserPrefs
import org.secu3.android.utils.prefs.ParameterSettingsPrefs

class ParameterSettingsScreenTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val fixture = IsolatedUserPrefs(context, "density-screen-${System.nanoTime()}")
    private val job = SupervisorJob()
    private val prefs = ParameterSettingsPrefs(fixture.dataStore, CoroutineScope(job + Dispatchers.IO))
    private val state = mutableStateOf(ParameterSettingsUiState(densities = FuelDensities(.71f, .536f)))
    private var exits = 0
    private val saves = mutableListOf<FuelDensities>()
    private val primary get() = compose.onNodeWithTag("parameter-primary-fuel-density")
    private val secondary get() = compose.onNodeWithTag("parameter-secondary-fuel-density")
    private val back get() = compose.onNodeWithContentDescription(context.getString(R.string.back))
    private val dialog get() = compose.onNodeWithTag("parameter-settings-unsaved-dialog")
    private val confirm get() = compose.onNodeWithTag("parameter-settings-confirm-save")

    @After fun tearDown() = runBlocking {
        job.cancelAndJoin()
        fixture.close()
    }

    private fun show() {
        compose.setContent {
            SecuComposeTheme {
                ParameterSettingsScreen(
                    state = state.value,
                    parseDensity = prefs::parseDensity,
                    onSave = { a, b ->
                        saves += FuelDensities(a, b)
                        state.value = state.value.copy(saving = true, saveFailed = false)
                    },
                    onNavigateUp = { exits++ },
                )
            }
        }
    }

    @Test fun equivalentNumbersAndRestoredDefaultsLeaveWithoutPrompt() {
        show()
        primary.performTextReplacement("0,710")
        secondary.performTextReplacement("0.5360")
        back.performClick()
        dialog.assertDoesNotExist()
        assertEquals(1, exits)
        primary.performTextReplacement("1.2")
        compose.onNodeWithTag("parameter-settings-restore-defaults").performScrollTo().performClick()
        back.performClick()
        dialog.assertDoesNotExist()
        assertEquals(2, exits)
    }

    @Test fun invalidDraftSurvivesDismissalAndCanBeDiscardedWithoutSaving() {
        show()
        secondary.performTextReplacement("")
        back.performClick()
        confirm.assertIsNotEnabled()
        instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)
        dialog.assertDoesNotExist()
        assertEquals(0, exits)
        secondary.performTextReplacement("2.01")
        back.performClick()
        confirm.assertIsNotEnabled()
        compose.onNodeWithText(context.getString(android.R.string.cancel)).performClick()
        secondary.assertTextContains("2.01")
        back.performClick()
        compose.onNodeWithText(context.getString(R.string.dashboard_editor_discard)).performClick()
        assertEquals(1, exits)
        assertEquals(0, saves.size)
    }

    @Test fun systemBackOffersSaveAndFailureKeepsDraftForRetry() {
        show()
        primary.performTextReplacement("0,8")
        compose.runOnIdle { compose.activity.onBackPressedDispatcher.onBackPressed() }
        confirm.assertIsEnabled().performClick()
        dialog.assertDoesNotExist()
        primary.assertIsNotEnabled()
        secondary.assertIsNotEnabled()
        compose.onNodeWithTag("parameter-settings-save").assertIsNotEnabled()
        compose.onNodeWithTag("parameter-settings-restore-defaults").assertIsNotEnabled()
        back.assertDoesNotExist()
        compose.runOnIdle { compose.activity.onBackPressedDispatcher.onBackPressed() }
        assertEquals(0, exits)
        val pair = FuelDensities(.8f, .536f)
        assertEquals(listOf(pair), saves)
        compose.runOnIdle { state.value = state.value.copy(saving = false, saveFailed = true) }
        compose.onNodeWithTag("parameter-settings-storage-error").performScrollTo().assertIsDisplayed()
        primary.assertIsEnabled().assertTextContains("0,8")
        back.performClick()
        confirm.performClick()
        assertEquals(listOf(pair, pair), saves)
        assertEquals(0, exits)
    }

    @Test fun loadingAndInitialReadFailureAllowExit() {
        state.value = ParameterSettingsUiState()
        show()
        back.performClick()
        compose.runOnIdle { state.value = ParameterSettingsUiState(loadFailed = true) }
        compose.onNodeWithTag("parameter-settings-storage-error").assertIsDisplayed()
        back.performClick()
        dialog.assertDoesNotExist()
        assertEquals(2, exits)
    }
}
