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

import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.Density
import androidx.test.platform.app.InstrumentationRegistry
import java.io.IOException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import org.secu3.android.ui.compose.SettingsResetDialog
import org.secu3.android.ui.compose.SettingsResetState
import org.secu3.android.ui.messages.UiMessageQueue
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.secu3.android.R
import org.secu3.android.autolaunch.MonitoringState
import org.secu3.android.utils.prefs.AppearanceMode
import org.secu3.android.ui.compose.ChoiceDialog
import org.secu3.android.ui.compose.SecuComposeTheme

class SettingsScreenTest {
    @get:Rule val compose = createComposeRule()
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val initial = SettingsUiState(connectionRetries = "3", backgroundWork = false)

    @Test fun pendingResetBlocksDismissalAndDuplicateWritesAndCanRetryAfterFailure() {
        val scope = MainScope()
        val messages = UiMessageQueue()
        val state = SettingsResetState(scope, messages)
        val finish = CompletableDeferred<Unit>()
        var attempts = 0
        try {
            state.request(R.string.settings_reset_sensor) {
                attempts++
                finish.await()
                if (attempts == 1) throw IOException("failed")
            }
            compose.setContent { SecuComposeTheme { SettingsResetDialog(state) } }
            val confirm = compose.onNodeWithText(context.getString(R.string.settings_reset_confirm))
            val cancel = compose.onNodeWithText(context.getString(android.R.string.cancel))
            confirm.performClick()
            confirm.assertIsNotEnabled()
            cancel.assertIsNotEnabled()
            compose.runOnIdle {
                state.confirm()
                state.dismiss()
                assertEquals(1, attempts)
                finish.complete(Unit)
            }
            compose.waitUntil(5000) { !state.saving }
            assertEquals(R.string.preferences_storage_error, messages.pending.value.single().textRes)
            cancel.assertIsEnabled()
            confirm.performClick()
            compose.waitUntil(5000) { state.message == null }
            confirm.assertDoesNotExist()
            assertEquals(2, attempts)
            assertEquals(R.string.settings_reset_done, messages.pending.value.last().textRes)
        } finally {
            scope.cancel()
        }
    }

    @Test fun appearanceChoiceReportsSelectionAndLeavesDismissalToPreferenceOwner() {
        val current = mutableStateOf(initial)
        val dialog = mutableStateOf<SettingsDialog?>(null)
        var selected: AppearanceMode? = null
        compose.setContent {
            SecuComposeTheme {
                SettingsContent(
                    state = current.value,
                    dialog = dialog.value,
                    onNavigateUp = {},
                    onToggle = { _, _ -> },
                    onEditRetries = {},
                    onValidateRetries = { true },
                    onSaveRetries = {},
                    onSelectDialog = { dialog.value = it },
                    onDismissDialog = { dialog.value = null },
                    onShowAbout = {},
                    onSelectAppearance = {
                        selected = it
                        current.value = current.value.copy(appearanceMode = it)
                    },
                )
            }
        }

        compose.onNodeWithText(context.getString(R.string.appearance_title)).performScrollTo().performClick()
        compose.onNodeWithTag("settings-appearance-dark").assertIsDisplayed().performClick()
        compose.runOnIdle {
            assertEquals(AppearanceMode.Dark, selected)
            assertEquals(AppearanceMode.Dark, current.value.appearanceMode)
            assertEquals(SettingsDialog.Appearance, dialog.value)
        }
        compose.onNodeWithTag("settings-appearance-dark").assertIsSelected()

        compose.onNodeWithText(context.getString(android.R.string.ok)).performClick()
        compose.onAllNodesWithTag("settings-appearance-dark").assertCountEquals(0)
    }

    @Test fun sharedChoiceListScrollsLongLabelsAtLargeFontAndKeepsConfirmationAvailable() {
        val lastChoiceLabel = "Choice 8: ${"long label ".repeat(10)}"
        compose.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale = 1.7f)) {
                SecuComposeTheme {
                    ChoiceDialog(
                        title = { Text("Choice title") },
                        selected = 1,
                        choices = (1..8).toList(),
                        label = { choice -> "Choice $choice: ${"long label ".repeat(10)}" },
                        onSelect = {},
                        onDismiss = {},
                        confirmButton = { Button(onClick = {}) { Text(context.getString(android.R.string.ok)) } },
                    )
                }
            }
        }

        compose.onNodeWithText("Choice 1: ${"long label ".repeat(10)}").assertIsDisplayed()
        compose.onNodeWithText(lastChoiceLabel).performScrollTo().assertIsDisplayed()
        compose.onNodeWithText(context.getString(android.R.string.ok)).assertIsDisplayed()
    }

    @Test fun powerMonitoringShowsRetryOnlyForAnEnabledPermittedFailure() {
        val state = mutableStateOf(initial.copy(powerLaunchEnabled = true, monitoring = MonitoringState.Failed))
        val granted = mutableStateOf(true)
        var retries = 0
        compose.setContent {
            SecuComposeTheme {
                SettingsContent(
                    state = state.value,
                    dialog = null,
                    onNavigateUp = {},
                    onToggle = { _, _ -> error("Retry must not toggle consent") },
                    onEditRetries = {},
                    onValidateRetries = { true },
                    onSaveRetries = {},
                    onSelectDialog = {},
                    onDismissDialog = {},
                    onShowAbout = {},
                    autoLaunchPermissionGranted = granted.value,
                    onRetryMonitoring = { retries++ },
                )
            }
        }
        val error = compose.onNodeWithText(context.getString(R.string.power_monitor_failed))
        val retry = compose.onNodeWithText(context.getString(R.string.retry))
        error.performScrollTo().assertIsDisplayed()
        retry.performScrollTo().assertIsDisplayed().performClick()
        compose.runOnIdle {
            assertEquals(1, retries)
            state.value = state.value.copy(monitoring = MonitoringState.Starting)
        }
        retry.assertDoesNotExist()
        error.assertDoesNotExist()
        compose.onNodeWithText(context.getString(R.string.power_monitor_starting)).performScrollTo().assertIsDisplayed()
        compose.onNodeWithTag("settings-toggle-${R.string.pref_power_launch_key}").assertIsOn().assertIsEnabled()
        compose.runOnIdle {
            state.value = state.value.copy(monitoring = MonitoringState.Failed)
            granted.value = false
        }
        compose.onNodeWithText(context.getString(R.string.auto_launch_permission_missing)).assertExists()
        retry.assertDoesNotExist()
        error.assertDoesNotExist()
        compose.runOnIdle {
            granted.value = true
            state.value = state.value.copy(powerLaunchEnabled = false)
        }
        retry.assertDoesNotExist()
        error.assertDoesNotExist()
    }

    @Test fun lockScreenPanelExplainsOnlyMissingChoicesAndKeepsPrivacyWarning() {
        val state = mutableStateOf(initial)
        compose.setContent {
            SecuComposeTheme {
                SettingsContent(
                    state = state.value,
                    dialog = null,
                    onNavigateUp = {},
                    onToggle = { _, _ -> error("Disabled option changed") },
                    onEditRetries = {},
                    onValidateRetries = { true },
                    onSaveRetries = {},
                    onSelectDialog = {},
                    onDismissDialog = {},
                    onShowAbout = {},
                )
            }
        }
        val title = context.getString(R.string.pref_dashboard_over_lockscreen_title)
        val warning = context.getString(R.string.pref_dashboard_over_lockscreen_summary)
        val panel = compose.onNodeWithTag("settings-toggle-${R.string.pref_dashboard_over_lockscreen_key}")
        for (bits in 0..7) {
            val dashboard = bits and 4 != 0
            compose.runOnIdle {
                state.value = initial.copy(
                    powerLaunchEnabled = bits and 1 != 0,
                    bootLaunchEnabled = bits and 2 != 0,
                    dashboardMode = dashboard,
                )
            }
            val reason = if (dashboard) null else R.string.pref_requires_dashboard
            val summary = reason?.let { context.getString(it) } ?: warning
            val row = compose.onNode(hasText(title) and hasText(summary))
            row.performScrollTo().assertIsDisplayed()
            if (reason == null) {
                panel.assertIsEnabled()
            } else {
                row.assertIsNotEnabled()
                panel.assertIsNotEnabled().assertIsOff()
                compose.runOnIdle { state.value = state.value.copy(dashboardOverLockscreen = true) }
                panel.assertIsOn().assertIsNotEnabled()
                compose.onNodeWithText("$summary\n$warning").assertExists()
            }
        }
    }

    @Test fun mainSettingsShowsPersistedSummariesAndInvokesCallbacks() {
        val state = mutableStateOf(initial)
        var about = false
        var back = false
        compose.setContent {
            SecuComposeTheme {
                SettingsContent(
                    state = state.value,
                    dialog = null,
                    onNavigateUp = { back = true },
                    onToggle = { key, value ->
                        state.value = when (key) {
                            R.string.pref_background_work_key -> state.value.copy(backgroundWork = value)
                            else -> state.value
                        }
                    },
                    onEditRetries = {},
                    onValidateRetries = { true },
                    onSaveRetries = {},
                    onSelectDialog = {},
                    onDismissDialog = {},
                    onShowAbout = { about = true },
                )
            }
        }

        compose.onNodeWithText(context.getString(R.string.pref_connection_retries_summary, "3"))
            .performScrollTo().assertIsDisplayed()
        val backgroundWork = compose.onNodeWithTag("settings-toggle-${R.string.pref_background_work_key}")
        backgroundWork.performScrollTo().assertIsOff()
        compose.onNodeWithText(context.getString(R.string.pref_background_work_title)).performClick()
        backgroundWork.assertIsOn()

        compose.onNodeWithTag("settings-export-folder-row").assertDoesNotExist()
        compose.onNodeWithTag("settings-toggle-${R.string.pref_show_log_controls_key}").assertDoesNotExist()
        compose.onNodeWithText(context.getString(R.string.pref_about_title)).performScrollTo().performClick()
        compose.onNodeWithContentDescription(context.getString(R.string.back)).performClick()
        compose.runOnIdle { assertTrue(about && back) }
    }

    @Test fun retryValidationConfirmAndCancelWork() {
        val current = mutableStateOf(initial)
        val dialog = mutableStateOf<SettingsDialog?>(null)
        var confirmed = ""
        compose.setContent {
            SecuComposeTheme {
                SettingsContent(
                    state = current.value,
                    dialog = dialog.value,
                    onNavigateUp = {},
                    onToggle = { _, _ -> },
                    onEditRetries = { dialog.value = SettingsDialog.Retries },
                    onValidateRetries = { it == "3" || it == "9" },
                    onSaveRetries = {
                        confirmed = it
                        current.value = current.value.copy(connectionRetries = it)
                        dialog.value = null
                    },
                    onSelectDialog = { dialog.value = it },
                    onDismissDialog = { dialog.value = null },
                    onShowAbout = {},
                )
            }
        }
        compose.onNodeWithText(context.getString(R.string.pref_connection_retries_title)).performScrollTo().performClick()
        compose.onNodeWithText("3").performTextReplacement("0")
        compose.onNodeWithText(context.getString(android.R.string.ok)).assertIsNotEnabled()
        compose.onNodeWithText(context.getString(android.R.string.cancel)).performClick()
        compose.runOnIdle { assertEquals("3", current.value.connectionRetries) }
        compose.onNodeWithText(context.getString(R.string.pref_connection_retries_summary, "3")).performScrollTo().assertIsDisplayed()
        compose.onNodeWithText(context.getString(R.string.pref_connection_retries_title)).performScrollTo().performClick()
        compose.onNodeWithText("3").performTextReplacement("9")
        compose.onNodeWithText(context.getString(android.R.string.ok)).performClick()
        compose.runOnIdle { assertEquals("9", confirmed) }
        compose.onNodeWithText(context.getString(R.string.pref_connection_retries_summary, "9")).performScrollTo().assertIsDisplayed()
    }

    @Test fun connectionRetryDraftSurvivesRestorationAndCancelResetsIt() {
        val dialog = mutableStateOf<SettingsDialog?>(null)
        var confirmed: String? = null
        val restoration = StateRestorationTester(compose)
        restoration.setContent {
            SecuComposeTheme {
                SettingsContent(
                    state = initial,
                    dialog = dialog.value,
                    onNavigateUp = {},
                    onToggle = { _, _ -> },
                    onEditRetries = { dialog.value = SettingsDialog.Retries },
                    onValidateRetries = { it.toIntOrNull() in 1..10 },
                    onSaveRetries = { confirmed = it; dialog.value = null },
                    onSelectDialog = { dialog.value = it },
                    onDismissDialog = { dialog.value = null },
                    onShowAbout = {},
                )
            }
        }

        compose.onNodeWithText(context.getString(R.string.pref_connection_retries_title))
            .performScrollTo().performClick()
        compose.onNodeWithTag("settings-connection-retries-input").performTextReplacement("0")
        restoration.emulateSavedInstanceStateRestore()
        compose.onNodeWithTag("settings-connection-retries-input").assertTextEquals("0")
        compose.onNodeWithText(context.getString(android.R.string.ok)).assertIsNotEnabled()
        compose.runOnIdle { assertEquals(null, confirmed) }

        compose.onNodeWithText(context.getString(android.R.string.cancel)).performClick()
        compose.onNodeWithText(context.getString(R.string.pref_connection_retries_title))
            .performScrollTo().performClick()
        compose.onNodeWithTag("settings-connection-retries-input").assertTextEquals("3")
        compose.onNodeWithTag("settings-connection-retries-input").performTextReplacement("9")
        restoration.emulateSavedInstanceStateRestore()
        compose.onNodeWithTag("settings-connection-retries-input").assertTextEquals("9")
        compose.onNodeWithText(context.getString(android.R.string.ok)).performClick()
        compose.runOnIdle { assertEquals("9", confirmed) }
    }

    @Test fun fuelFlowCalibrationShowsPersistedValueValidatesRangeAndReportsSelection() {
        val current = mutableStateOf(initial.copy(fuelFlowPulsesPerLitre = "16000"))
        val dialog = mutableStateOf<SettingsDialog?>(null)
        var saved = ""
        compose.setContent {
            SecuComposeTheme {
                SettingsContent(
                    state = current.value,
                    dialog = dialog.value,
                    onNavigateUp = {},
                    onToggle = { _, _ -> },
                    onEditRetries = {},
                    onValidateRetries = { true },
                    onSaveRetries = {},
                    onSelectDialog = { dialog.value = it },
                    onDismissDialog = { dialog.value = null },
                    onShowAbout = {},
                    onEditFuelFlowPulsesPerLitre = { dialog.value = SettingsDialog.FuelFlowPulsesPerLitre },
                    onValidateFuelFlowPulsesPerLitre = { it.toIntOrNull() in 1_000..32_000 },
                    onSaveFuelFlowPulsesPerLitre = {
                        saved = it
                        current.value = current.value.copy(fuelFlowPulsesPerLitre = it)
                        dialog.value = null
                    },
                )
            }
        }

        compose.waitForIdle()
        compose.onNodeWithTag("settings-fuel-flow-pulses-per-litre-row").performScrollTo().assertIsDisplayed().performClick()
        compose.onAllNodesWithText(context.getString(R.string.pref_fuel_flow_pulses_per_litre_title))
            .assertCountEquals(2)
        compose.onNodeWithText("16000").performTextReplacement("999")
        compose.onNodeWithText(context.getString(android.R.string.ok)).assertIsNotEnabled()
        compose.onNodeWithText("999").performTextReplacement("1000.5")
        compose.onNodeWithText(context.getString(android.R.string.ok)).assertIsNotEnabled()
        compose.onNodeWithText("1000.5").assertIsDisplayed()
        compose.onNodeWithText("1000.5").performTextReplacement("32000")
        compose.onNodeWithText(context.getString(android.R.string.ok)).performClick()
        compose.runOnIdle {
            assertEquals("32000", saved)
            assertEquals("32000", current.value.fuelFlowPulsesPerLitre)
            assertEquals(null, dialog.value)
        }
        compose.onNodeWithText(context.getString(R.string.pref_fuel_flow_pulses_per_litre_summary, "32000"))
            .performScrollTo().assertIsDisplayed()
    }

    @Test fun fuelFlowDraftSurvivesRestorationWithoutSavingAndCancelResetsIt() {
        val dialog = mutableStateOf<SettingsDialog?>(null)
        var saved: String? = null
        val restoration = StateRestorationTester(compose)
        restoration.setContent {
            SecuComposeTheme {
                SettingsContent(
                    state = initial,
                    dialog = dialog.value,
                    onNavigateUp = {},
                    onToggle = { _, _ -> },
                    onEditRetries = {},
                    onValidateRetries = { true },
                    onSaveRetries = {},
                    onSelectDialog = { dialog.value = it },
                    onDismissDialog = { dialog.value = null },
                    onShowAbout = {},
                    onEditFuelFlowPulsesPerLitre = {
                        dialog.value = SettingsDialog.FuelFlowPulsesPerLitre
                    },
                    onValidateFuelFlowPulsesPerLitre = { it.toIntOrNull() in 1_000..32_000 },
                    onSaveFuelFlowPulsesPerLitre = { saved = it; dialog.value = null },
                )
            }
        }

        compose.onNodeWithTag("settings-fuel-flow-pulses-per-litre-row")
            .performScrollTo().performClick()
        compose.onNodeWithTag("settings-fuel-flow-pulses-per-litre-input")
            .performTextReplacement("1000.5")
        restoration.emulateSavedInstanceStateRestore()
        compose.onNodeWithTag("settings-fuel-flow-pulses-per-litre-input").assertTextEquals("1000.5")
        compose.onNodeWithText(context.getString(android.R.string.ok)).assertIsNotEnabled()
        compose.runOnIdle { assertEquals(null, saved) }

        compose.onNodeWithText(context.getString(android.R.string.cancel)).performClick()
        compose.onNodeWithTag("settings-fuel-flow-pulses-per-litre-row")
            .performScrollTo().performClick()
        compose.onNodeWithTag("settings-fuel-flow-pulses-per-litre-input").assertTextEquals("16000")
        compose.onNodeWithTag("settings-fuel-flow-pulses-per-litre-input")
            .performTextReplacement("17000")
        restoration.emulateSavedInstanceStateRestore()
        compose.onNodeWithTag("settings-fuel-flow-pulses-per-litre-input").assertTextEquals("17000")
        compose.onNodeWithText(context.getString(android.R.string.ok)).performClick()
        compose.runOnIdle { assertEquals("17000", saved) }
    }
}
