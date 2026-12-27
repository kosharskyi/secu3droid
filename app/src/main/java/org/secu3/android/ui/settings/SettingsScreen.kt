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

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import org.secu3.android.R
import org.secu3.android.models.InjectionTimingMode
import org.secu3.android.ui.compose.SettingsActionRow
import org.secu3.android.ui.compose.ChoiceDialog
import org.secu3.android.ui.compose.SettingsSection
import org.secu3.android.ui.compose.SettingsToggleRow
import org.secu3.android.ui.compose.SecuTopAppBar
import org.secu3.android.utils.prefs.AppearanceMode
import org.secu3.android.utils.prefs.UserPrefs

data class SettingsUiState(
    val connectionRetries: String,
    val backgroundWork: Boolean,
    val appearanceMode: AppearanceMode = AppearanceMode.System,
    val fuelFlowPulsesPerLitre: String = "16000",
    val injectionTimingMode: InjectionTimingMode = InjectionTimingMode.Default,
    val usageAnalyticsEnabled: Boolean = false,
    val bootLaunchEnabled: Boolean = false,
    val powerLaunchEnabled: Boolean = false,
    val wakeScreenOnPower: Boolean = false,
    val dashboardOverLockscreen: Boolean = false,
    val autoConnect: Boolean = false,
    val dashboardMode: Boolean = false,
    val showTripSummary: Boolean = true,
    val tripCorrection: Float? = null,
)

@Composable
internal fun SettingsContent(
    state: SettingsUiState,
    dialog: SettingsDialog?,
    onNavigateUp: () -> Unit,
    onToggle: (Int, Boolean) -> Unit,
    onEditRetries: () -> Unit,
    onValidateRetries: (String) -> Boolean,
    onSaveRetries: (String) -> Unit,
    onSelectDialog: (SettingsDialog?) -> Unit,
    onDismissDialog: () -> Unit,
    onShowAbout: () -> Unit,
    onSelectAppearance: (AppearanceMode) -> Unit = {},
    notificationAccessGranted: Boolean = false,
    onConnectionNotifications: () -> Unit = {},
    onEditFuelFlowPulsesPerLitre: () -> Unit = {},
    onValidateFuelFlowPulsesPerLitre: (String) -> Boolean = { false },
    onSaveFuelFlowPulsesPerLitre: (String) -> Unit = {},
    onSelectInjectionTimingMode: (InjectionTimingMode) -> Unit = {},
    autoLaunchPermissionGranted: Boolean = true,
    onAutoLaunchPermission: () -> Unit = {},
    onEditCalibration: () -> Unit = {},
    onResetConnection: () -> Unit = {},
    onResetInstruments: () -> Unit = {},
    onResetAutoLaunch: () -> Unit = {},
) {
    val appearanceLabel: (AppearanceMode) -> Int = { mode ->
        when (mode) {
            AppearanceMode.System -> R.string.appearance_system
            AppearanceMode.Light -> R.string.appearance_light
            AppearanceMode.Dark -> R.string.appearance_dark
        }
    }
    Scaffold(topBar = {
        SecuTopAppBar(
            title = stringResource(R.string.title_activity_settings),
            onNavigateUp = onNavigateUp,
            showStatus = false,
        )
    }) { contentPadding ->
        Column(
            Modifier.fillMaxSize().padding(contentPadding).verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            SettingsSection {
                SettingsActionRow(
                    title = stringResource(R.string.appearance_title),
                    summary = stringResource(appearanceLabel(state.appearanceMode)),
                    onClick = { onSelectDialog(SettingsDialog.Appearance) },
                )
            }
            SettingsSection(title = stringResource(R.string.settings_group_connection), onReset = onResetConnection) {
                SettingsActionRow(
                    title = stringResource(R.string.pref_connection_retries_title),
                    summary = stringResource(R.string.pref_connection_retries_summary, state.connectionRetries),
                    onClick = onEditRetries,
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                SettingsToggleRow(
                    title = stringResource(R.string.pref_background_work_title),
                    summary = stringResource(R.string.pref_background_work_summary),
                    checked = state.backgroundWork,
                    testTag = "settings-toggle-${R.string.pref_background_work_key}",
                ) { onToggle(R.string.pref_background_work_key, it) }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                SettingsActionRow(
                    title = stringResource(R.string.connection_notifications_title),
                    summary = stringResource(
                        if (notificationAccessGranted) R.string.connection_notifications_enabled
                        else R.string.connection_notifications_disabled,
                    ),
                    onClick = onConnectionNotifications,
                    testTag = "settings-connection-notifications",
                )
            }
            SettingsSection(title = stringResource(R.string.settings_group_privacy)) {
                SettingsToggleRow(
                    title = stringResource(R.string.pref_usage_analytics_title),
                    summary = stringResource(R.string.pref_usage_analytics_summary),
                    checked = state.usageAnalyticsEnabled,
                    testTag = "settings-toggle-${R.string.pref_usage_analytics_key}",
                ) { onToggle(R.string.pref_usage_analytics_key, it) }
            }
            SettingsSection(title = stringResource(R.string.settings_group_instruments), onReset = onResetInstruments) {
                SettingsActionRow(
                    title = stringResource(R.string.pref_fuel_flow_pulses_per_litre_title),
                    summary = stringResource(
                        R.string.pref_fuel_flow_pulses_per_litre_summary,
                        state.fuelFlowPulsesPerLitre,
                    ),
                    onClick = onEditFuelFlowPulsesPerLitre,
                    testTag = "settings-fuel-flow-pulses-per-litre",
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                SettingsActionRow(
                    title = stringResource(R.string.fuel_calibration_title),
                    summary = state.tripCorrection?.let { stringResource(R.string.fuel_calibration_summary, it, (it - 1) * 100) }
                        ?: stringResource(R.string.preferences_storage_error),
                    testTag = "settings-fuel-calibration",
                    onClick = onEditCalibration,
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                SettingsActionRow(
                    title = stringResource(R.string.injection_timing_mode),
                    summary = stringResource(state.injectionTimingMode.labelResource()),
                    onClick = { onSelectDialog(SettingsDialog.InjectionTimingMode) },
                    testTag = "injection-timing-mode",
                )
            }
            SettingsSection(title = stringResource(R.string.settings_group_auto_launch), onReset = onResetAutoLaunch) {
                SettingsToggleRow(
                    title = stringResource(R.string.pref_boot_launch_title),
                    checked = state.bootLaunchEnabled,
                    testTag = "settings-toggle-${R.string.pref_boot_launch_key}",
                ) { onToggle(R.string.pref_boot_launch_key, it) }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                SettingsToggleRow(
                    title = stringResource(R.string.pref_power_launch_title),
                    summary = stringResource(R.string.pref_power_launch_summary),
                    checked = state.powerLaunchEnabled,
                    testTag = "settings-toggle-${R.string.pref_power_launch_key}",
                ) { onToggle(R.string.pref_power_launch_key, it) }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                SettingsToggleRow(
                    modifier = Modifier.padding(start = 16.dp),
                    title = stringResource(R.string.pref_wake_screen_on_power_title),
                    summary = stringResource(
                        if (state.powerLaunchEnabled) R.string.pref_wake_screen_on_power_summary
                        else R.string.pref_requires_power,
                    ),
                    checked = state.wakeScreenOnPower,
                    enabled = state.powerLaunchEnabled,
                    testTag = "settings-toggle-${R.string.pref_wake_screen_on_power_key}",
                ) { onToggle(R.string.pref_wake_screen_on_power_key, it) }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                SettingsToggleRow(
                    title = stringResource(R.string.pref_auto_connect_title),
                    summary = stringResource(
                        if (!state.dashboardMode) R.string.pref_auto_connect_summary
                        else R.string.pref_auto_connect_forced,
                    ),
                    checked = state.autoConnect,
                    enabled = !state.dashboardMode,
                    testTag = "settings-toggle-${R.string.pref_auto_connect_key}",
                ) { onToggle(R.string.pref_auto_connect_key, it) }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                SettingsToggleRow(
                    title = stringResource(R.string.pref_dashboard_mode_title),
                    summary = stringResource(R.string.pref_dashboard_mode_summary),
                    checked = state.dashboardMode,
                    testTag = "settings-toggle-${R.string.pref_dashboard_mode_key}",
                ) { onToggle(R.string.pref_dashboard_mode_key, it) }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                val missing = when {
                    !state.powerLaunchEnabled && !state.wakeScreenOnPower && !state.dashboardMode ->
                        R.string.pref_requires_power_wake_dashboard
                    !state.powerLaunchEnabled && !state.wakeScreenOnPower -> R.string.pref_requires_power_wake
                    !state.powerLaunchEnabled && !state.dashboardMode -> R.string.pref_requires_power_dashboard
                    !state.wakeScreenOnPower && !state.dashboardMode -> R.string.pref_requires_wake_dashboard
                    !state.powerLaunchEnabled -> R.string.pref_requires_power
                    !state.wakeScreenOnPower -> R.string.pref_requires_wake
                    !state.dashboardMode -> R.string.pref_requires_dashboard
                    else -> null
                }
                val warning = stringResource(R.string.pref_dashboard_over_lockscreen_summary)
                SettingsToggleRow(
                    modifier = Modifier.padding(start = 16.dp),
                    title = stringResource(R.string.pref_dashboard_over_lockscreen_title),
                    summary = when {
                        missing == null -> warning
                        state.dashboardOverLockscreen -> stringResource(missing) + "\n" + warning
                        else -> stringResource(missing)
                    },
                    checked = state.dashboardOverLockscreen,
                    enabled = missing == null,
                    testTag = "settings-toggle-${R.string.pref_dashboard_over_lockscreen_key}",
                ) { onToggle(R.string.pref_dashboard_over_lockscreen_key, it) }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                SettingsToggleRow(
                    modifier = Modifier.padding(start = 16.dp),
                    title = stringResource(R.string.pref_trip_summary_title),
                    summary = stringResource(
                        if (state.dashboardMode) R.string.pref_trip_summary_summary
                        else R.string.pref_requires_dashboard,
                    ),
                    checked = state.showTripSummary,
                    enabled = state.dashboardMode,
                    testTag = "settings-toggle-${R.string.pref_trip_summary_key}",
                ) { onToggle(R.string.pref_trip_summary_key, it) }
                if ((state.bootLaunchEnabled || state.powerLaunchEnabled) && !autoLaunchPermissionGranted) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    SettingsActionRow(
                        title = stringResource(R.string.auto_launch_permission_title),
                        summary = stringResource(R.string.auto_launch_permission_missing),
                        onClick = onAutoLaunchPermission,
                    )
                }
            }
            SettingsSection {
                SettingsActionRow(
                    title = stringResource(R.string.pref_about_title),
                    onClick = onShowAbout,
                )
            }
        }
    }

    when (dialog) {
        SettingsDialog.Retries -> RetryDialog(
            initialValue = state.connectionRetries,
            onValidate = onValidateRetries,
            onConfirm = onSaveRetries,
            onDismiss = onDismissDialog,
            hint = stringResource(
                R.string.pref_connection_retries_hint,
                UserPrefs.MIN_CONNECTION_RETRIES,
                UserPrefs.MAX_CONNECTION_RETRIES,
            ),
            textFieldTestTag = "settings-connection-retries-input",
        )
        SettingsDialog.FuelFlowPulsesPerLitre -> RetryDialog(
            initialValue = state.fuelFlowPulsesPerLitre,
            onValidate = onValidateFuelFlowPulsesPerLitre,
            onConfirm = onSaveFuelFlowPulsesPerLitre,
            onDismiss = onDismissDialog,
            titleResource = R.string.pref_fuel_flow_pulses_per_litre_title,
            textFieldTestTag = "settings-fuel-flow-pulses-per-litre-input",
        )
        SettingsDialog.Appearance -> ChoiceDialog(
            title = { SettingsDialogTitle(stringResource(R.string.appearance_title)) },
            selected = state.appearanceMode,
            choices = AppearanceMode.entries,
            label = { mode -> stringResource(appearanceLabel(mode)) },
            onSelect = onSelectAppearance,
            onDismiss = onDismissDialog,
            confirmButton = { Button(onClick = onDismissDialog) { Text(stringResource(android.R.string.ok)) } },
            optionTestTag = { mode -> "settings-appearance-${mode.name.lowercase()}" },
            shape = RoundedCornerShape(24.dp),
            containerColor = MaterialTheme.colorScheme.surface,
        )
        SettingsDialog.InjectionTimingMode -> ChoiceDialog(
            title = { SettingsDialogTitle(stringResource(R.string.injection_timing_mode)) },
            selected = state.injectionTimingMode,
            choices = InjectionTimingMode.entries,
            label = { mode -> stringResource(mode.labelResource()) },
            onSelect = onSelectInjectionTimingMode,
            onDismiss = onDismissDialog,
            confirmButton = { Button(onClick = onDismissDialog) { Text(stringResource(android.R.string.ok)) } },
            optionTestTag = { mode -> "injection-timing-mode-${mode.preferenceValue}" },
            shape = RoundedCornerShape(24.dp),
            containerColor = MaterialTheme.colorScheme.surface,
        )
        null -> Unit
    }
}

@Composable
private fun RetryDialog(
    initialValue: String,
    onValidate: (String) -> Boolean,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit,
    titleResource: Int = R.string.pref_connection_retries_title,
    hint: String? = null,
    textFieldTestTag: String? = null,
) {
    var text by rememberSaveable(initialValue) { mutableStateOf(initialValue) }
    val valid = onValidate(text)
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(24.dp),
        containerColor = MaterialTheme.colorScheme.surface,
        title = { SettingsDialogTitle(stringResource(titleResource)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    modifier = textFieldTestTag?.let { Modifier.testTag(it) } ?: Modifier,
                    value = text,
                    onValueChange = { value -> text = value },
                    singleLine = true,
                    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
                        keyboardType = KeyboardType.Number,
                    ),
                    isError = !valid,
                    shape = RoundedCornerShape(12.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                        unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                    ),
                )
                if (hint != null) Text(hint, style = MaterialTheme.typography.bodySmall)
            }
        },
        confirmButton = {
            Button(onClick = { if (valid) onConfirm(text) }, enabled = valid) {
                Text(stringResource(android.R.string.ok))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(android.R.string.cancel)) } },
    )
}

@Composable
private fun SettingsDialogTitle(title: String) {
    Text(
        text = title,
        modifier = Modifier.fillMaxWidth(),
        style = MaterialTheme.typography.headlineSmall,
        color = MaterialTheme.colorScheme.onSurface,
        textAlign = TextAlign.Center,
    )
}

enum class SettingsDialog { Retries, FuelFlowPulsesPerLitre, Appearance, InjectionTimingMode }

private fun InjectionTimingMode.labelResource(): Int = when (this) {
    InjectionTimingMode.Btdc720 -> R.string.injection_timing_btdc_720
    InjectionTimingMode.Atdc720 -> R.string.injection_timing_atdc_720
    InjectionTimingMode.Btdc360 -> R.string.injection_timing_btdc_360
    InjectionTimingMode.Atdc360 -> R.string.injection_timing_atdc_360
}
