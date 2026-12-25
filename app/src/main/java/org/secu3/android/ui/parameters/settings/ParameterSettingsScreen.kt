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

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.Alignment
import org.secu3.android.R
import org.secu3.android.ui.compose.SecuTopAppBar
import org.secu3.android.utils.prefs.FuelDensities
import org.secu3.android.utils.prefs.ParameterSettingsPrefs

@Composable
internal fun ParameterSettingsScreen(
    state: ParameterSettingsUiState,
    parseDensity: (String) -> Float?,
    onSave: (Float, Float) -> Unit,
    onNavigateUp: () -> Unit,
) {
    Column(
        Modifier.fillMaxSize().windowInsetsPadding(
            WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom),
        ),
    ) {
        if (state.densities != null) {
            DensitySettingsForm(
                densities = state.densities,
                busy = state.saving || state.saved,
                storageError = state.loadFailed || state.saveFailed,
                parseDensity = parseDensity,
                onSave = onSave,
                onNavigateUp = onNavigateUp,
            )
        } else {
            SecuTopAppBar(
                title = stringResource(R.string.parameter_settings_title),
                onNavigateUp = onNavigateUp,
                showStatus = false,
            )
            if (state.loadFailed) {
                Text(
                    stringResource(R.string.preferences_storage_error),
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.weight(1f).fillMaxWidth().padding(24.dp).testTag("parameter-settings-storage-error"),
                )
            } else {
                Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ColumnScope.DensitySettingsForm(
    densities: FuelDensities,
    busy: Boolean,
    storageError: Boolean,
    parseDensity: (String) -> Float?,
    onSave: (Float, Float) -> Unit,
    onNavigateUp: () -> Unit,
) {
    var primaryText by rememberSaveable { mutableStateOf(densities.primary.toString()) }
    var secondaryText by rememberSaveable { mutableStateOf(densities.secondary.toString()) }
    val primary = remember(primaryText) { parseDensity(primaryText) }
    val secondary = remember(secondaryText) { parseDensity(secondaryText) }
    val valid = primary != null && secondary != null
    val dirty = primary != densities.primary || secondary != densities.secondary
    var confirmExit by rememberSaveable { mutableStateOf(false) }

    val requestExit = {
        if (!busy) {
            if (dirty) confirmExit = true else onNavigateUp()
        }
    }
    val save = {
        if (!busy && primary != null && secondary != null) {
            confirmExit = false
            onSave(primary, secondary)
        }
    }

    BackHandler(enabled = busy || dirty, onBack = requestExit)
    SecuTopAppBar(
        title = stringResource(R.string.parameter_settings_title),
        onNavigateUp = if (busy) null else requestExit,
        showStatus = false,
    )
    Column(
        Modifier.weight(1f).fillMaxWidth().imePadding().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        DensityField(
            enabled = !busy,
            value = primaryText,
            label = stringResource(R.string.parameter_primary_fuel_density),
            tag = "parameter-primary-fuel-density",
            onValueChange = { primaryText = it },
        )
        DensityField(
            enabled = !busy,
            value = secondaryText,
            label = stringResource(R.string.parameter_secondary_fuel_density),
            tag = "parameter-secondary-fuel-density",
            onValueChange = { secondaryText = it },
        )
        if (storageError) Text(
            stringResource(R.string.preferences_storage_error),
            color = MaterialTheme.colorScheme.error,
            modifier = Modifier.testTag("parameter-settings-storage-error"),
        )
        if (!valid) Text(
            stringResource(R.string.parameter_fuel_density_range),
            color = MaterialTheme.colorScheme.error,
            modifier = Modifier.testTag("parameter-density-validation"),
        )
        Button(
            onClick = save,
            enabled = valid && !busy,
            modifier = Modifier.fillMaxWidth().testTag("parameter-settings-save"),
        ) {
            if (!busy) Text(stringResource(R.string.save)) else CircularProgressIndicator()
        }
        TextButton(
            onClick = {
                primaryText = ParameterSettingsPrefs.DEFAULT_PRIMARY_DENSITY.toString()
                secondaryText = ParameterSettingsPrefs.DEFAULT_SECONDARY_DENSITY.toString()
            },
            enabled = !busy,
            modifier = Modifier.fillMaxWidth().testTag("parameter-settings-restore-defaults"),
        ) {
            Text(stringResource(R.string.parameter_settings_restore_defaults))
        }
    }

    if (confirmExit && !busy) {
        AlertDialog(
            modifier = Modifier.testTag("parameter-settings-unsaved-dialog"),
            onDismissRequest = { confirmExit = false },
            title = { Text(stringResource(R.string.dashboard_editor_unsaved_title)) },
            text = {
                Text(
                    stringResource(R.string.parameter_settings_unsaved_message),
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                )
            },
            confirmButton = {
                FlowRow(horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = { confirmExit = false; onNavigateUp() }) {
                        Text(stringResource(R.string.dashboard_editor_discard))
                    }
                    TextButton(onClick = { confirmExit = false }) {
                        Text(stringResource(android.R.string.cancel))
                    }
                    TextButton(onClick = save, enabled = valid, modifier = Modifier.testTag("parameter-settings-confirm-save")) {
                        Text(stringResource(R.string.save))
                    }
                }
            },
        )
    }
}

@Composable
private fun DensityField(value: String, label: String, tag: String, enabled: Boolean, onValueChange: (String) -> Unit) {
    OutlinedTextField(
        enabled = enabled,
        value = value,
        onValueChange = onValueChange,
        label = { Text(label) },
        suffix = { Text(stringResource(R.string.fuel_density_unit)) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        modifier = Modifier.fillMaxWidth().testTag(tag),
    )
}
