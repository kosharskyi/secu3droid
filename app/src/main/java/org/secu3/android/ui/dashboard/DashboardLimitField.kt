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
import org.secu3.android.ui.sensors.models.SensorPresentationCatalog
import org.secu3.android.models.sensors.GaugeType
import org.secu3.android.domain.dashboard.AdvancedLimits
import org.secu3.android.domain.dashboard.DashboardSource
import org.secu3.android.domain.dashboard.LimitComparison
import org.secu3.android.domain.dashboard.LimitCondition
import org.secu3.android.domain.dashboard.LimitEffect
import org.secu3.android.domain.dashboard.LimitFeedback
import org.secu3.android.domain.dashboard.LimitSound
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.material3.HorizontalDivider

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
    catalog: SensorPresentationCatalog,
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
    val presentation = catalog.gauge(requireNotNull(element.source))
    val unit = stringResource(presentation.units)
    val defaults = initial?.advanced ?: AdvancedLimits()
    var expanded by rememberSaveable { mutableStateOf(false) }
    var margin by rememberSaveable { mutableStateOf(defaults.hysteresis.toString().removeSuffix(".0")) }
    var delay by rememberSaveable { mutableStateOf(defaults.delayMillis) }
    var hold by rememberSaveable { mutableStateOf(defaults.holdMillis) }
    var average by rememberSaveable { mutableStateOf(defaults.useAverage) }
    var conditional by rememberSaveable { mutableStateOf(defaults.condition != null) }
    var gauge by rememberSaveable { mutableStateOf(defaults.condition?.source?.gauge ?: GaugeType.RPM) }
    var trip by rememberSaveable { mutableStateOf(defaults.condition?.source?.trip ?: false) }
    var operator by rememberSaveable { mutableStateOf(defaults.condition?.operator ?: LimitComparison.Greater) }
    var threshold by rememberSaveable { mutableStateOf(defaults.condition?.threshold?.toString()?.removeSuffix(".0").orEmpty()) }
    val feedbackSaver = listSaver<LimitFeedback, Any>(
        save = { listOf(it.effect, it.sound, it.repeatMillis) },
        restore = { LimitFeedback(it[0] as LimitEffect, it[1] as LimitSound, it[2] as Int) },
    )
    var warning by rememberSaveable(stateSaver = feedbackSaver) { mutableStateOf(defaults.warning) }
    var critical by rememberSaveable(stateSaver = feedbackSaver) { mutableStateOf(defaults.critical) }
    val locale = androidx.compose.ui.platform.LocalConfiguration.current.locales[0]
    val numbers = remember(locale) { java.text.NumberFormat.getNumberInstance(locale) }
    val off = stringResource(R.string.sensors_status_accessibility_off)
    val seconds = stringResource(R.string.units_sec)
    fun duration(ms: Int) = if (ms == 0) off else "${numbers.format(ms / 1000.0)} $seconds"
    fun resetOptions() {
        margin = "0"
        delay = 0
        hold = 0
        average = false
        conditional = false
        gauge = GaugeType.RPM
        trip = false
        operator = LimitComparison.Greater
        threshold = ""
        warning = LimitFeedback()
        critical = LimitFeedback()
    }
    fun parse(input: String) = input.trim().replace(',', '.').toFloatOrNull()?.takeIf(Float::isFinite)
    val rules = bands.mapIndexedNotNull { i, band ->
        val input = fields[i].trim()
        if (input.isEmpty()) null else DashboardLimit(band, parse(input) ?: Float.NaN, colors[i])
    }
    val hasWarning = rules.any { !it.band.critical }
    val hasCritical = rules.any { it.band.critical }
    val condition = if (conditional) LimitCondition(DashboardSource(gauge, trip), operator, parse(threshold) ?: Float.NaN) else null
    val options = AdvancedLimits(parse(margin) ?: Float.NaN, delay, hold, average, condition,
        if (hasWarning) warning else LimitFeedback(), if (hasCritical) critical else LimitFeedback())
    val advanced = options.takeUnless { it == AdvancedLimits() }
    val limits = if (rules.isEmpty()) null else DashboardLimits(rules, value, icon, background, advanced)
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
                if (limits != null) {
                    HorizontalDivider()
                    TextButton(onClick = { focus.clearFocus(); expanded = !expanded },
                        modifier = Modifier.fillMaxWidth().testTag("alert-advanced")) {
                        Text(stringResource(R.string.dashboard_alert_advanced) + if (expanded) "  ▴" else "  ▾")
                    }
                    if (!expanded && advanced != null) {
                        val summary = listOfNotNull(
                            if (options.hysteresis != 0f) "±$margin $unit" else null,
                            if (delay != 0) stringResource(R.string.dashboard_alert_delay) + " " + duration(delay) else null,
                            if (hold != 0) stringResource(R.string.dashboard_alert_hold) + " " + duration(hold) else null,
                            if (average) stringResource(R.string.dashboard_alert_average) else null,
                            condition?.let { stringResource(catalog.gauge(it.source).title) + " " + operator.symbol + " " + threshold },
                            if (options.warning.effect != LimitEffect.Steady || options.critical.effect != LimitEffect.Steady)
                                stringResource(R.string.dashboard_alert_effect) else null,
                            if (options.warning.sound != LimitSound.Off || options.critical.sound != LimitSound.Off)
                                stringResource(R.string.dashboard_alert_sound) else null,
                        )
                        Text(summary.joinToString(" · "), style = MaterialTheme.typography.bodySmall)
                    }
                    if (expanded) {
                        OutlinedTextField(margin, { margin = it }, Modifier.fillMaxWidth().scrollFieldAboveKeyboard().testTag("alert-hysteresis"),
                            label = { Text(stringResource(R.string.dashboard_alert_hysteresis)) }, suffix = { Text(unit) },
                            singleLine = true, isError = !options.validHysteresis(rules))
                        Choice(stringResource(R.string.dashboard_alert_delay), AdvancedLimits.DELAYS, delay, { duration(it) }) { delay = it }
                        Choice(stringResource(R.string.dashboard_alert_hold), AdvancedLimits.HOLDS, hold, { duration(it) }) { hold = it }
                        if (element.window != null) BooleanField(stringResource(R.string.dashboard_alert_average), average) { average = it }
                        Choice(stringResource(R.string.dashboard_alert_condition), listOf(false, true), conditional, {
                            stringResource(if (it) R.string.dashboard_editor_sensor else R.string.dashboard_alert_always)
                        }) { conditional = it }
                        if (condition != null) {
                            DashboardSourceField(catalog, true, element.copy(gauge = gauge, trip = trip)) {
                                if (it.source != condition.source) threshold = ""
                                gauge = requireNotNull(it.gauge)
                                trip = it.trip
                            }
                            Choice(stringResource(R.string.dashboard_alert_operator), LimitComparison.entries, operator,
                                { it.symbol }) { operator = it }
                            OutlinedTextField(threshold, { threshold = it },
                                Modifier.fillMaxWidth().scrollFieldAboveKeyboard().testTag("alert-threshold"),
                                label = { Text(stringResource(R.string.dashboard_alert_threshold)) },
                                suffix = { Text(stringResource(catalog.gauge(condition.source).units)) },
                                singleLine = true, isError = !condition.isValid())
                        }
                        val player = rememberAlertPlayer()
                        if (hasWarning) FeedbackFields(false, warning, player, ::duration) { warning = it }
                        if (hasCritical) FeedbackFields(true, critical, player, ::duration) { critical = it }
                    }
                    HorizontalDivider()
                }
                if (limits != null && !options.validHysteresis(rules) && limits.copy(advanced = null).isValid()) {
                    Text(stringResource(R.string.dashboard_alert_invalid), color = MaterialTheme.colorScheme.error)
                } else if (limits != null && condition?.isValid() == false) {
                    Text(stringResource(R.string.dashboard_alert_condition_invalid), color = MaterialTheme.colorScheme.error)
                } else if (!valid) {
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
                    resetOptions()
                    fields = initialFields(DashboardLimits.defaults(requireNotNull(element.gauge)))
                    colors = bands.map { null }
                    value = true
                    icon = hasIcon
                    background = false
                }) { Text(stringResource(R.string.parameter_settings_restore_defaults)) }
                TextButton(onClick = { focus.clearFocus(); resetOptions(); fields = initialFields(null) }) { Text(stringResource(R.string.dashboard_limits_off)) }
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

@Composable
private fun FeedbackFields(
    critical: Boolean,
    feedback: LimitFeedback,
    player: DashboardAlertSoundPlayer,
    duration: (Int) -> String,
    change: (LimitFeedback) -> Unit,
) {
    HorizontalDivider()
    Text(stringResource(if (critical) R.string.dashboard_alert_critical else R.string.dashboard_alert_warning),
        style = MaterialTheme.typography.titleSmall)
    Choice(stringResource(R.string.dashboard_alert_effect), LimitEffect.entries, feedback.effect, {
        stringResource(when (it) {
            LimitEffect.Steady -> R.string.dashboard_alert_steady
            LimitEffect.Blink -> R.string.dashboard_alert_blink
            LimitEffect.Pulse -> R.string.dashboard_alert_pulse
        })
    }) { change(feedback.copy(effect = it)) }
    Choice(stringResource(R.string.dashboard_alert_sound), LimitSound.entries, feedback.sound, {
        stringResource(when (it) {
            LimitSound.Off -> R.string.sensors_status_accessibility_off
            LimitSound.Once -> R.string.dashboard_alert_once
            LimitSound.Repeat -> R.string.dashboard_alert_repeat
        })
    }) { change(feedback.copy(sound = it, repeatMillis = if (it == LimitSound.Repeat) feedback.repeatMillis else 5000)) }
    if (feedback.sound == LimitSound.Repeat) {
        Choice(stringResource(R.string.dashboard_alert_interval), LimitFeedback.INTERVALS,
            feedback.repeatMillis, { duration(it) }) { change(feedback.copy(repeatMillis = it)) }
    }
    if (feedback.sound != LimitSound.Off) {
        OutlinedButton(onClick = { player.play(if (critical) DashboardBand.CriticalHigh else DashboardBand.High) }) {
            Icon(painterResource(R.drawable.ic_play), null)
            Spacer(Modifier.width(8.dp))
            Text(stringResource(R.string.dashboard_alert_listen))
        }
    }
}
