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

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import org.secu3.android.R
import org.secu3.android.domain.dashboard.DashboardBand
import org.secu3.android.domain.dashboard.DashboardElement
import org.secu3.android.domain.dashboard.DashboardLimit
import org.secu3.android.domain.dashboard.DashboardLimits
import org.secu3.android.ui.compose.LocalSecuPalette
import org.secu3.android.ui.compose.clearFocusOnDone
import org.secu3.android.ui.compose.scrollFieldAboveKeyboard
import org.secu3.android.ui.sensors.models.GaugePresentation

@Composable
internal fun dashboardLimitColor(band: DashboardBand, color: Long?): Color =
    color?.let(::Color) ?: if (band.critical) MaterialTheme.colorScheme.error else LocalSecuPalette.current.warning

@Composable
internal fun limitLabel(band: DashboardBand) = stringResource(when (band) {
    DashboardBand.CriticalLow -> R.string.dashboard_limits_critical_low
    DashboardBand.Low -> R.string.dashboard_limits_low
    DashboardBand.High -> R.string.dashboard_limits_high
    DashboardBand.CriticalHigh -> R.string.dashboard_limits_critical_high
})

@Composable
internal fun DashboardLimitField(
    element: DashboardElement,
    presentation: GaugePresentation,
    cardIcon: DashboardElement?,
    onChange: (DashboardElement) -> Unit,
) {
    var open by rememberSaveable(element.id) { mutableStateOf(false) }
    OutlinedButton(onClick = { open = true }, modifier = Modifier.fillMaxWidth().testTag("dashboard-limits")) {
        Icon(painterResource(R.drawable.ic_tune), null)
        Spacer(Modifier.width(8.dp))
        Text(stringResource(R.string.dashboard_limits))
    }
    if (!open) return

    val hasIcon = cardIcon != null
    val initial = element.limits
    val bands = DashboardBand.entries
    fun initialFields(limits: DashboardLimits?) = bands.map { band ->
        limits?.rules?.find { it.band == band }?.threshold?.toString()?.removeSuffix(".0").orEmpty()
    }
    var fields by rememberSaveable { mutableStateOf(initialFields(initial)) }
    var colors by rememberSaveable {
        mutableStateOf(bands.map { band -> initial?.rules?.find { it.band == band }?.color })
    }
    var value by rememberSaveable {
        mutableStateOf(initial == null || initial.highlightValue || (!hasIcon && !initial.highlightBackground))
    }
    var icon by rememberSaveable { mutableStateOf(hasIcon && initial?.highlightIcon != false) }
    var background by rememberSaveable { mutableStateOf(initial?.highlightBackground ?: false) }
    var sample by rememberSaveable { mutableStateOf("") }
    val unit = stringResource(presentation.units)
    fun parse(input: String) = input.trim().replace(',', '.').toFloatOrNull()?.takeIf(Float::isFinite)
    val rules = bands.mapIndexedNotNull { i, band ->
        val input = fields[i].trim()
        if (input.isEmpty()) null else DashboardLimit(band, parse(input) ?: Float.NaN, colors[i])
    }
    val limits = if (rules.isEmpty()) null else DashboardLimits(rules, value, icon, background)
    val valid = limits == null || limits.isValid()
    CatalogWindow(stringResource(R.string.dashboard_limits), wide = false, onDismiss = { open = false }) {
        val focus = LocalFocusManager.current
        Column(Modifier.padding(horizontal = 16.dp)) {
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(presentation.title), style = MaterialTheme.typography.titleMedium)
                Text(stringResource(R.string.dashboard_limits_hint))
                bands.forEachIndexed { i, band ->
                    val low = band == DashboardBand.Low || band == DashboardBand.CriticalLow
                    OutlinedTextField(
                        fields[i], { fields = fields.toMutableList().apply { set(i, it) } },
                        Modifier.fillMaxWidth().scrollFieldAboveKeyboard().testTag("dashboard-limit-$band"),
                        label = { Text(limitLabel(band)) }, singleLine = true,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                        keyboardActions = clearFocusOnDone(),
                        prefix = { Text(if (low) "< " else "≥ ") }, suffix = { Text(unit) },
                        isError = fields[i].isNotBlank() && parse(fields[i]) == null,
                    )
                    if (fields[i].isNotBlank()) {
                        ColorField(
                            stringResource(R.string.dashboard_editor_state_color), colors[i], band.name, {},
                            dashboardLimitColor(band, null), showDefault = true,
                        ) { colors = colors.toMutableList().apply { set(i, it) } }
                    }
                }
                BooleanField(stringResource(R.string.dashboard_limits_value), value) { value = it }
                if (hasIcon) BooleanField(stringResource(R.string.dashboard_editor_icon), icon) { icon = it }
                BooleanField(stringResource(R.string.dashboard_limits_background), background) { background = it }
                if (!valid) {
                    Text(stringResource(if (!value && !icon && !background) R.string.dashboard_limits_target
                        else R.string.dashboard_limits_order), color = MaterialTheme.colorScheme.error)
                } else if (limits != null) {
                    OutlinedTextField(sample, { sample = it }, Modifier.fillMaxWidth().scrollFieldAboveKeyboard().testTag("dashboard-limit-sample"),
                        label = { Text(stringResource(R.string.dashboard_limits_sample)) },
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                        keyboardActions = clearFocusOnDone(),
                        suffix = { Text(unit) }, singleLine = true)
                    parse(sample)?.let { reading ->
                        val match = limits.match(reading)
                        val tint = match?.let { dashboardLimitColor(it.band, it.color) }
                        val surface = MaterialTheme.colorScheme.surfaceContainer
                        Surface(shape = MaterialTheme.shapes.medium, color = if (background && tint != null) {
                            tint.copy(alpha = tint.alpha * .24f).compositeOver(surface)
                        } else surface) {
                            Row(Modifier.fillMaxWidth().padding(12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                if (cardIcon != null) Box(Modifier.size(24.dp)) {
                                    DashboardIconImage(cardIcon, if (icon && tint != null) tint else MaterialTheme.colorScheme.onSurface,
                                        Alignment.Center)
                                }
                                Text("$sample $unit", color = if (value && tint != null) tint else MaterialTheme.colorScheme.onSurface)
                                Text(match?.let { limitLabel(it.band) } ?: stringResource(R.string.dashboard_limits_normal))
                            }
                        }
                    }
                }
                TextButton(onClick = {
                    focus.clearFocus()
                    fields = initialFields(DashboardLimits.defaults(requireNotNull(element.gauge)))
                    colors = bands.map { null }
                    value = true
                    icon = hasIcon
                    background = false
                }) { Text(stringResource(R.string.parameter_settings_restore_defaults)) }
                TextButton(onClick = { focus.clearFocus(); fields = initialFields(null) }) { Text(stringResource(R.string.dashboard_limits_off)) }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                TextButton(onClick = { open = false }) { Text(stringResource(android.R.string.cancel)) }
                TextButton(onClick = { onChange(element.copy(limits = limits)); open = false },
                    enabled = valid, modifier = Modifier.testTag("dashboard-limits-apply")) {
                    Text(stringResource(R.string.apply))
                }
            }
        }
    }
}
