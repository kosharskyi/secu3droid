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
package org.secu3.android.ui.compose

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import java.io.IOException
import kotlinx.coroutines.launch
import org.secu3.android.R
import org.secu3.android.domain.dashboard.TripComputer

@Composable
internal fun FuelCalibrationDialog(
    computer: TripComputer,
    current: Float?,
    tripLitres: Float? = null,
    manageKeyboard: Boolean = false,
    onDismiss: () -> Unit,
) {
    val initial = rememberSaveable { mutableStateOf(current) }.value ?: return
    var manual by rememberSaveable { mutableStateOf("%.3f".format(initial)) }
    var refuelling by rememberSaveable { mutableStateOf(false) }
    var snapshot by rememberSaveable { mutableStateOf<Float?>(null) }
    var editedLitres by rememberSaveable { mutableStateOf<String?>(null) }
    var filled by rememberSaveable { mutableStateOf("") }
    var error by rememberSaveable { mutableStateOf<Int?>(null) }
    var saving by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val displayed = computer.displayedAmount(editedLitres, snapshot)
    val amount = computer.positiveAmount(filled)
    val factor = when {
        !refuelling -> computer.parseCorrection(manual)
        displayed == null || amount == null -> null
        else -> computer.calculateCorrection(initial, displayed, amount)
    }
    val message = when {
        current == null -> R.string.preferences_storage_error
        current != initial -> R.string.fuel_calibration_changed
        else -> error
    }
    AlertDialog(
        onDismissRequest = { if (!saving) onDismiss() },
        text = {
            val focus = LocalFocusManager.current
            val form = if (manageKeyboard) Modifier.clearFocusOnBackgroundTap() else Modifier
            Column(form.fillMaxWidth().verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(stringResource(if (refuelling) R.string.fuel_calibration_refill else R.string.fuel_calibration_title),
                    style = MaterialTheme.typography.titleLarge)
                Text(stringResource(R.string.fuel_calibration_current, initial))
                if (refuelling) {
                    Text(stringResource(R.string.fuel_calibration_hint))
                    val litres = editedLitres ?: snapshot?.let { "%.3f".format(it) }.orEmpty()
                    CalibrationField(manageKeyboard, R.string.fuel_calibration_used, litres, "calibration-used",
                        litres.isNotEmpty() && displayed == null, !saving) { editedLitres = it }
                    CalibrationField(manageKeyboard, R.string.fuel_calibration_filled, filled, "calibration-filled",
                        filled.isNotEmpty() && amount == null, !saving) { filled = it }
                    if (displayed != null && amount != null && factor == null) {
                        Text(stringResource(R.string.fuel_calibration_range), color = MaterialTheme.colorScheme.error)
                    }
                } else {
                    CalibrationField(manageKeyboard, R.string.fuel_calibration_factor, manual, "calibration-factor",
                        manual.isNotEmpty() && factor == null, !saving, R.string.fuel_calibration_range) { manual = it }
                }
                if (factor != null) {
                    Text(stringResource(R.string.fuel_calibration_result, factor, (factor - 1) * 100),
                        style = MaterialTheme.typography.titleMedium, modifier = Modifier.testTag("calibration-result"))
                }
                if (!refuelling) {
                    OutlinedButton(onClick = {
                        if (manageKeyboard) focus.clearFocus()
                        snapshot = tripLitres
                        refuelling = true
                        error = null
                    }, enabled = !saving && current == initial, modifier = Modifier.testTag("calibration-refill")) {
                        Text(stringResource(R.string.fuel_calibration_refill))
                    }
                    TextButton(onClick = {
                        if (manageKeyboard) focus.clearFocus()
                        manual = "%.3f".format(1f)
                    }, enabled = !saving,
                        modifier = Modifier.testTag("calibration-restore")) {
                        Text(stringResource(R.string.fuel_calibration_restore, 1f))
                    }
                }
                if (message != null) Text(stringResource(message), color = MaterialTheme.colorScheme.error)
            }
        },
        confirmButton = {
            Button(
                enabled = factor != null && current == initial && !saving && error != R.string.fuel_calibration_changed,
                modifier = Modifier.testTag("calibration-apply"),
                onClick = {
                    if (factor == null || saving) return@Button
                    saving = true
                    scope.launch {
                        try {
                            if (computer.saveCorrection(initial, factor)) onDismiss()
                            else error = R.string.fuel_calibration_changed
                        } catch (_: IOException) {
                            error = R.string.preferences_storage_error
                        } finally {
                            saving = false
                        }
                    }
                },
            ) { Text(stringResource(R.string.apply)) }
        },
        dismissButton = {
            TextButton(enabled = !saving, onClick = onDismiss) { Text(stringResource(android.R.string.cancel)) }
        },
    )
}

@Composable
private fun CalibrationField(
    manageKeyboard: Boolean,
    label: Int,
    value: String,
    tag: String,
    invalid: Boolean,
    enabled: Boolean,
    hint: Int = R.string.fuel_calibration_positive,
    onChange: (String) -> Unit,
) {
    OutlinedTextField(
        value = value, onValueChange = onChange, enabled = enabled, singleLine = true,
        label = { Text(stringResource(label)) },
        keyboardOptions = if (manageKeyboard) {
            KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Done)
        } else KeyboardOptions(keyboardType = KeyboardType.Decimal),
        keyboardActions = if (manageKeyboard) clearFocusOnDone() else KeyboardActions.Default,
        isError = invalid,
        supportingText = if (invalid || hint == R.string.fuel_calibration_range) {
            { Text(stringResource(hint)) }
        } else null,
        modifier = Modifier.fillMaxWidth().testTag(tag)
            .then(if (manageKeyboard) Modifier.scrollFieldAboveKeyboard() else Modifier),
    )
}
