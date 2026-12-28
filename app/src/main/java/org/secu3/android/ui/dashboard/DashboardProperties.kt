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

import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.round
import kotlin.math.roundToInt
import org.secu3.android.R
import org.secu3.android.domain.dashboard.DashboardAlignment
import org.secu3.android.domain.dashboard.DashboardAppearance
import org.secu3.android.domain.dashboard.DashboardBounds
import org.secu3.android.domain.dashboard.DashboardCondition
import org.secu3.android.domain.dashboard.DashboardElement
import org.secu3.android.domain.dashboard.DashboardIcon
import org.secu3.android.domain.dashboard.DashboardNumberFont
import org.secu3.android.domain.dashboard.DashboardNumberPadding
import org.secu3.android.domain.dashboard.DashboardNumberStyle
import org.secu3.android.domain.dashboard.DashboardInstrumentColors
import org.secu3.android.domain.dashboard.DashboardBarStyle
import org.secu3.android.domain.dashboard.DashboardSparkline
import org.secu3.android.domain.dashboard.SparklinePlacement
import org.secu3.android.domain.dashboard.SparklineScale
import org.secu3.android.domain.dashboard.SparklineStyle
import org.secu3.android.domain.dashboard.DashboardPeakHold
import org.secu3.android.domain.dashboard.DashboardPeakMode
import org.secu3.android.domain.dashboard.DashboardKind
import org.secu3.android.domain.dashboard.DashboardScaleRange
import org.secu3.android.domain.dashboard.DashboardSignal
import org.secu3.android.models.DashboardGaugeStyle
import org.secu3.android.models.InjectionTimingMode
import org.secu3.android.ui.compose.clearFocusOnBackgroundTap
import org.secu3.android.ui.compose.clearFocusOnDone
import org.secu3.android.ui.compose.scrollFieldAboveKeyboard
import org.secu3.android.ui.sensors.GaugeDialRenderer
import org.secu3.android.ui.sensors.models.GaugeScale
import org.secu3.android.ui.sensors.models.SensorPresentationCatalog

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun BoxScope.DashboardProperties(
    element: DashboardElement,
    bounds: DashboardBounds?,
    cardIcon: DashboardElement?,
    packed: Boolean,
    tab: Int,
    onTab: (Int) -> Unit,
    catalog: SensorPresentationCatalog,
    renderer: GaugeDialRenderer,
    barRenderer: DashboardBarRenderer,
    timingMode: InjectionTimingMode,
    importing: Boolean,
    onChange: (DashboardElement) -> Unit,
    onSliding: (Boolean) -> Unit,
    onArrange: () -> Unit,
    onClose: () -> Unit,
    onUngroup: () -> Unit,
    onDuplicate: () -> Unit,
    onDelete: () -> Unit,
    onLayer: (Boolean) -> Unit,
    onImportIcon: () -> Unit,
) {
    var left by rememberSaveable(element.id) {
        mutableStateOf(bounds != null && bounds.x + bounds.width / 2 > .5f)
    }
    val focus = LocalFocusManager.current
    BoxWithConstraints(
        Modifier.align(if (left) AbsoluteAlignment.TopLeft else AbsoluteAlignment.TopRight)
            .clearFocusOnBackgroundTap().windowInsetsPadding(WindowInsets.displayCutout).imePadding().padding(8.dp),
    ) {
        val width = (maxWidth * .44f).coerceIn(248.dp, 376.dp).coerceAtMost(maxWidth)
        val compactInput = maxHeight < 220.dp && WindowInsets.ime.getBottom(LocalDensity.current) > 0
        Surface(
            modifier = Modifier.width(width).fillMaxHeight().testTag("dashboard-properties"),
            shape = MaterialTheme.shapes.large,
            color = MaterialTheme.colorScheme.surface,
            shadowElevation = 6.dp,
        ) {
            Column {
                if (!compactInput) {
                    Row(
                        Modifier.fillMaxWidth().padding(start = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            elementLabel(element, catalog), modifier = Modifier.weight(1f),
                            style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        )
                        IconButton(onClick = { focus.clearFocus(); left = !left }, modifier = Modifier.testTag("dashboard-properties-side")) {
                            Icon(painterResource(R.drawable.ic_swap_horiz), stringResource(R.string.dashboard_editor_switch_side))
                        }
                        ElementMenu(element, packed, onDuplicate, onDelete, onUngroup, onLayer)
                        IconButton(onClick = onClose, modifier = Modifier.testTag("dashboard-properties-close")) {
                            Icon(painterResource(R.drawable.ic_close), stringResource(R.string.close))
                        }
                    }
                    PrimaryTabRow(selectedTabIndex = tab, containerColor = MaterialTheme.colorScheme.surface) {
                        listOf(R.string.dashboard_editor_data, R.string.dashboard_editor_look, R.string.dashboard_editor_geometry)
                            .forEachIndexed { index, title ->
                                Tab(
                                    unselectedContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                    selected = tab == index, onClick = { focus.clearFocus(); onTab(index) },
                                    modifier = Modifier.heightIn(min = 48.dp).testTag("dashboard-properties-tab-$index"),
                                ) {
                                    Text(stringResource(title), style = MaterialTheme.typography.labelLarge, maxLines = 2)
                                }
                            }
                    }
                }
                Row(Modifier.weight(1f)) {
                    key(element.id, tab) {
                        Column(
                            Modifier.weight(1f).verticalScroll(rememberScrollState()).fillMaxWidth().padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            when (tab) {
                                0 -> DataProperties(element, catalog, timingMode, cardIcon, importing, onChange, onImportIcon, onSliding)
                                1 -> AppearanceProperties(element, catalog, renderer, barRenderer, timingMode, onChange, onSliding)
                                2 -> PositionProperties(element, packed, onArrange, onChange, onSliding)
                            }
                        }
                    }
                    if (compactInput) {
                        val keyboard = LocalSoftwareKeyboardController.current
                        IconButton(onClick = { keyboard?.hide() }, modifier = Modifier.testTag("dashboard-hide-keyboard")) {
                            Icon(painterResource(R.drawable.ic_expand_more), stringResource(R.string.dashboard_hide_keyboard))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ElementMenu(
    element: DashboardElement,
    packed: Boolean,
    onDuplicate: () -> Unit,
    onDelete: () -> Unit,
    onUngroup: () -> Unit,
    onLayer: (Boolean) -> Unit,
) {
    var open by remember(element.id) { mutableStateOf(false) }
    val focus = LocalFocusManager.current
    Box {
        IconButton(onClick = { focus.clearFocus(); open = true }, modifier = Modifier.testTag("dashboard-properties-actions")) {
            Icon(painterResource(R.drawable.ic_more), stringResource(R.string.dashboard_element_actions))
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.dashboard_editor_duplicate)) },
                leadingIcon = { Icon(painterResource(R.drawable.ic_copy), null, Modifier.size(24.dp)) },
                onClick = { open = false; onDuplicate() },
            )
            DropdownMenuItem(
                text = { Text(stringResource(if (packed) R.string.dashboard_editor_earlier else R.string.dashboard_editor_lower)) },
                leadingIcon = { Icon(painterResource(if (packed) R.drawable.ic_arrow_upward else R.drawable.ic_arrow_downward), null, Modifier.size(24.dp)) },
                onClick = { open = false; onLayer(false) },
            )
            DropdownMenuItem(
                text = { Text(stringResource(if (packed) R.string.dashboard_editor_later else R.string.dashboard_editor_raise)) },
                leadingIcon = { Icon(painterResource(if (packed) R.drawable.ic_arrow_downward else R.drawable.ic_arrow_upward), null, Modifier.size(24.dp)) },
                onClick = { open = false; onLayer(true) },
            )
            if (element.kind == DashboardKind.Group) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.dashboard_editor_ungroup)) },
                    leadingIcon = { Icon(painterResource(R.drawable.ic_ungroup), null, Modifier.size(24.dp)) },
                    onClick = { open = false; onUngroup() },
                )
            }
            HorizontalDivider()
            DropdownMenuItem(
                text = { Text(stringResource(R.string.delete), color = MaterialTheme.colorScheme.error) },
                leadingIcon = { Icon(painterResource(R.drawable.ic_delete), null, tint = MaterialTheme.colorScheme.error) },
                onClick = { open = false; onDelete() },
            )
        }
    }
}

@Composable
internal fun DashboardScaleField(
    element: DashboardElement,
    defaults: GaugeScale,
    unit: String,
    onChange: (DashboardElement) -> Unit,
) {
    var open by rememberSaveable(element.id) { mutableStateOf(false) }
    val title = stringResource(R.string.dashboard_scale_range)
    OutlinedButton(onClick = { open = true }, modifier = Modifier.fillMaxWidth().testTag("dashboard-scale")) {
        Text(title)
    }
    if (!open) return

    fun format(value: Float) = value.toString().removeSuffix(".0")
    fun parse(input: String) = input.trim().replace(',', '.').toFloatOrNull() ?: Float.NaN
    val saved = element.sparkline?.range ?: element.scaleRange
    var min by rememberSaveable { mutableStateOf(format(saved?.min ?: defaults.minValue)) }
    var max by rememberSaveable { mutableStateOf(format(saved?.max ?: defaults.maxValue)) }
    val range = DashboardScaleRange(parse(min), parse(max))
    val valid = range.isValid()
    CatalogWindow(title, wide = false, onDismiss = { open = false }) {
        val focus = LocalFocusManager.current
        Column(Modifier.padding(horizontal = 16.dp)) {
            Column(
                Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedTextField(
                    min, { min = it }, Modifier.fillMaxWidth().scrollFieldAboveKeyboard().testTag("dashboard-scale-min"),
                    label = { Text(stringResource(R.string.dashboard_scale_min)) },
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = clearFocusOnDone(),
                    suffix = { Text(unit) }, singleLine = true, isError = !valid,
                )
                OutlinedTextField(
                    max, { max = it }, Modifier.fillMaxWidth().scrollFieldAboveKeyboard().testTag("dashboard-scale-max"),
                    label = { Text(stringResource(R.string.dashboard_scale_max)) },
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = clearFocusOnDone(),
                    suffix = { Text(unit) }, singleLine = true, isError = !valid,
                )
                if (!valid) Text(stringResource(R.string.dashboard_scale_error), color = MaterialTheme.colorScheme.error)
                TextButton(onClick = {
                    focus.clearFocus()
                    min = format(defaults.minValue)
                    max = format(defaults.maxValue)
                }, modifier = Modifier.testTag("dashboard-scale-reset")) {
                    Text(stringResource(R.string.parameter_settings_restore_defaults))
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                TextButton(onClick = { open = false }) { Text(stringResource(android.R.string.cancel)) }
                TextButton(
                    onClick = {
                        val custom = range.takeUnless { it.min == defaults.minValue && it.max == defaults.maxValue }
                        val spark = element.sparkline
                        if (spark == null) onChange(element.copy(scaleRange = custom))
                        else onChange(element.copy(sparkline = spark.copy(range = range)))
                        open = false
                    },
                    enabled = valid, modifier = Modifier.testTag("dashboard-scale-apply"),
                ) { Text(stringResource(R.string.apply)) }
            }
        }
    }
}

@Composable
private fun DataProperties(
    element: DashboardElement,
    catalog: SensorPresentationCatalog,
    timingMode: InjectionTimingMode,
    cardIcon: DashboardElement?,
    importing: Boolean,
    onChange: (DashboardElement) -> Unit,
    onImportIcon: () -> Unit,
    onSliding: (Boolean) -> Unit,
) {
    when (element.kind) {
        DashboardKind.Text, DashboardKind.Caption, DashboardKind.Unit, DashboardKind.Indicator, DashboardKind.Icon ->
            OutlinedTextField(
                value = element.text, onValueChange = { onChange(element.copy(text = it)) },
                label = { Text(stringResource(R.string.dashboard_editor_text)) },
                modifier = Modifier.fillMaxWidth().scrollFieldAboveKeyboard().testTag("dashboard-property-text"),
            )
        else -> Unit
    }
    if (element.kind in setOf(DashboardKind.Dial, DashboardKind.Bar, DashboardKind.Graph,
            DashboardKind.Value, DashboardKind.Caption, DashboardKind.Unit)
    ) {
        DashboardSourceField(catalog, gauges = true, element, onChange)
        if (element.numeric) element.source?.let { source ->
            val off = stringResource(R.string.sensors_status_accessibility_off)
            val seconds = stringResource(R.string.units_sec)
            val locale = androidx.compose.ui.platform.LocalConfiguration.current.locales[0]
            val numbers = remember(locale) { java.text.NumberFormat.getNumberInstance(locale) }
            Choice(
                stringResource(R.string.dashboard_editor_average),
                DashboardElement.AVERAGE_MILLIS, element.averageMillis,
                { if (it == 0) off else "${numbers.format(it / 1000.0)} $seconds" }, emptyLabel = off,
            ) { onChange(element.copy(averageMillis = it)) }
            Choice(
                stringResource(R.string.dashboard_editor_rounding_step),
                listOf(null) + DashboardElement.ROUNDING_STEPS, element.roundingStep,
                { it?.let { step -> numbers.format(step) } ?: off }, emptyLabel = off,
            ) { onChange(element.copy(roundingStep = it)) }
            val auto = stringResource(R.string.dashboard_editor_auto)
            Choice(
                stringResource(R.string.dashboard_editor_decimal_places),
                listOf(null) + DashboardElement.DECIMAL_PLACES, element.decimalPlaces,
                { it?.toString() ?: auto }, emptyLabel = auto,
            ) { onChange(element.copy(decimalPlaces = it)) }
            if (element.kind == DashboardKind.Dial || element.kind == DashboardKind.Bar) {
                val peak = element.peakHold
                Text(stringResource(R.string.dashboard_peak), style = MaterialTheme.typography.titleSmall)
                Choice(
                    stringResource(R.string.dashboard_peak_mode), listOf(null) + DashboardPeakMode.entries, peak?.mode,
                    { mode ->
                        when (mode) {
                            null -> off
                            DashboardPeakMode.Maximum -> stringResource(R.string.dashboard_peak_max)
                            DashboardPeakMode.Minimum -> stringResource(R.string.dashboard_peak_min)
                            DashboardPeakMode.Both -> stringResource(R.string.dashboard_peak_both)
                        }
                    }, emptyLabel = off,
                ) { mode ->
                    onChange(element.copy(peakHold = mode?.let { peak?.copy(mode = it) ?: DashboardPeakHold(it) }))
                }
                if (peak != null) {
                    val trip = stringResource(R.string.dashboard_peak_trip)
                    Choice(
                        stringResource(R.string.dashboard_peak_time), DashboardPeakHold.DURATIONS, peak.holdSeconds,
                        { duration -> duration?.let { "${numbers.format(it)} $seconds" } ?: trip }, emptyLabel = trip,
                    ) { onChange(element.copy(peakHold = peak.copy(holdSeconds = it))) }
                    if (element.window != null) {
                        BooleanField(stringResource(R.string.dashboard_peak_average), peak.useAverage) {
                            onChange(element.copy(peakHold = peak.copy(useAverage = it)))
                        }
                    }
                }
            }
            val presentation = catalog.gauge(source)
            if (element.kind == DashboardKind.Value) {
                val spark = element.sparkline
                BooleanField(stringResource(R.string.dashboard_spark), spark != null, Modifier.testTag("dashboard-spark")) {
                    onChange(element.copy(sparkline = if (it) DashboardSparkline() else null))
                }
                if (spark != null) {
                    Choice(stringResource(R.string.dashboard_spark_period), DashboardSparkline.PERIODS,
                        spark.historySeconds, { "${numbers.format(it)} $seconds" }) {
                        onChange(element.copy(sparkline = spark.copy(historySeconds = it)))
                    }
                    val defaults = remember(source, timingMode) { GaugeScale(source.gauge, presentation, timingMode) }
                    Choice(stringResource(R.string.dashboard_spark_scale), SparklineScale.entries, spark.scale, {
                        stringResource(when (it) {
                            SparklineScale.Auto -> R.string.dashboard_editor_auto
                            SparklineScale.Sensor -> R.string.dashboard_spark_sensor
                            SparklineScale.Custom -> R.string.dashboard_spark_custom
                        })
                    }) { mode ->
                        val range = if (mode == SparklineScale.Custom) {
                            spark.range ?: DashboardScaleRange(defaults.minValue, defaults.maxValue)
                        } else null
                        onChange(element.copy(sparkline = spark.copy(scale = mode, range = range)))
                    }
                    if (spark.scale == SparklineScale.Custom) {
                        DashboardScaleField(element, defaults, stringResource(presentation.units), onChange)
                    }
                }
            }
            if (element.hasScale) {
                val defaults = remember(source, timingMode) { GaugeScale(source.gauge, presentation, timingMode) }
                DashboardScaleField(element, defaults, stringResource(presentation.units), onChange)
            }
            DashboardLimitField(element, presentation, cardIcon, onChange)
        }
    }
    if (element.kind == DashboardKind.Icon) {
        Choice(stringResource(R.string.dashboard_editor_icon), DashboardIcon.entries,
            element.icon.takeIf { element.customIcon == null }, { stringResource(dashboardIconResources(it).second) },
            optionIcon = { Icon(painterResource(dashboardIconResources(it).first), null, Modifier.size(24.dp)) },
            emptyLabel = stringResource(R.string.dashboard_custom_icon)) {
            onChange(element.copy(icon = it, customIcon = null))
        }
        OutlinedButton(onClick = onImportIcon, enabled = !importing, modifier = Modifier.fillMaxWidth()) {
            Icon(painterResource(R.drawable.ic_import_image), contentDescription = null)
            Spacer(Modifier.width(8.dp))
            Text(stringResource(R.string.dashboard_editor_import_png))
        }
    }
    HorizontalDivider()
    DashboardSourceField(catalog, gauges = false, element, onChange)
    if (element.systemSignal == DashboardSignal.SpeedThreshold) {
        val range = DashboardElement.SPEED_THRESHOLD_RANGE
        NumberField(R.string.dashboard_speed_threshold_kmh, "speed-threshold", element.speedThreshold.toFloat(),
            range.first.toFloat()..range.last.toFloat(), onSliding) {
            onChange(element.copy(speedThresholdKmh = it.roundToInt()))
        }
    }
    if (element.systemSignal == DashboardSignal.FuelReserve) {
        NumberField(R.string.dashboard_fuel_reserve_threshold, "fuel-reserve", element.reserveThreshold,
            DashboardElement.FUEL_RESERVE_RANGE, onSliding, .1f) {
            onChange(element.copy(fuelReserveLitres = round(it * 10f) / 10f))
        }
    }
    if (element.hasCondition) {
        val isIndicator = element.kind == DashboardKind.Indicator
        DashboardCondition.entries.forEach { condition ->
            val appearance = element.appearance(condition)
            fun update(next: DashboardAppearance) {
                onChange(when (condition) {
                    DashboardCondition.Active -> element.copy(active = next)
                    DashboardCondition.Inactive -> element.copy(inactive = next)
                    DashboardCondition.Unavailable -> element.copy(unavailable = next)
                })
            }
            HorizontalDivider()
            Text(conditionLabel(condition), style = MaterialTheme.typography.titleSmall)
            BooleanField(stringResource(R.string.dashboard_editor_visible), appearance.visible,
                Modifier.testTag("dashboard-visible-${condition.name}")) {
                update(appearance.copy(visible = it))
            }
            if (isIndicator && !appearance.visible) return@forEach
            val label = if (isIndicator) R.string.dashboard_editor_text_color else R.string.dashboard_editor_state_color
            ColorField(stringResource(label), appearance.color, condition.name, onSliding) {
                update(appearance.copy(color = it))
            }
            if (isIndicator) {
                ColorField(
                    stringResource(R.string.dashboard_editor_background), appearance.background,
                    "background-${condition.name}", onSliding, defaultColor = MaterialTheme.colorScheme.surfaceContainer,
                ) { update(appearance.copy(background = it)) }
            }
        }
    }
}

@Composable
internal fun <T> Choice(
    label: String,
    options: List<T>,
    selected: T?,
    optionLabel: @Composable (T) -> String,
    optionIcon: (@Composable (T) -> Unit)? = null,
    emptyLabel: String = stringResource(R.string.dashboard_editor_none),
    onSelected: (T) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    val focus = LocalFocusManager.current
    Box {
        Surface(onClick = { focus.clearFocus(); expanded = true }, shape = MaterialTheme.shapes.medium,
            color = MaterialTheme.colorScheme.surfaceContainerHigh) {
            Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                if (selected != null && optionIcon != null) {
                    optionIcon(selected)
                    Spacer(Modifier.width(8.dp))
                }
                Column(Modifier.weight(1f)) {
                    Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(selected?.let { optionLabel(it) } ?: emptyLabel,
                        style = MaterialTheme.typography.bodyLarge)
                }
                Icon(painterResource(R.drawable.ic_dropdown), null)
            }
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            options.forEach { option ->
                DropdownMenuItem(
                    text = { Text(optionLabel(option)) },
                    leadingIcon = optionIcon?.let { draw -> { draw(option) } },
                    onClick = { onSelected(option); expanded = false },
                    trailingIcon = { if (selected == option) Icon(painterResource(R.drawable.ic_done), null) },
                )
            }
        }
    }
}

@Composable
internal fun BooleanField(label: String, checked: Boolean, modifier: Modifier = Modifier, onChange: (Boolean) -> Unit) {
    val focus = LocalFocusManager.current
    Row(
        modifier.fillMaxWidth().heightIn(min = 48.dp).toggleable(checked, role = Role.Checkbox) {
            focus.clearFocus()
            onChange(it)
        },
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Checkbox(checked, onCheckedChange = null)
        Text(label, style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun gaugeStyleLabel(style: DashboardGaugeStyle): String = stringResource(when (style) {
    DashboardGaugeStyle.Classic -> R.string.sensor_gauge_style_current
    DashboardGaugeStyle.PreciseArc -> R.string.sensor_gauge_style_precise_arc
    DashboardGaugeStyle.ThinNeedle -> R.string.sensor_gauge_style_thin_needle
    DashboardGaugeStyle.FilledArc -> R.string.dashboard_gauge_style_filled_arc
    DashboardGaugeStyle.Sport -> R.string.gauge_style_sport
    DashboardGaugeStyle.TriangularNeedle -> R.string.dashboard_gauge_style_triangular_needle
})

@Composable
private fun alignmentLabel(alignment: DashboardAlignment): String = stringResource(when (alignment) {
    DashboardAlignment.Start -> R.string.dashboard_editor_align_start
    DashboardAlignment.Center -> R.string.dashboard_editor_align_center
    DashboardAlignment.End -> R.string.dashboard_editor_align_end
})

@Composable
private fun AppearanceProperties(
    element: DashboardElement,
    catalog: SensorPresentationCatalog,
    renderer: GaugeDialRenderer,
    barRenderer: DashboardBarRenderer,
    timingMode: InjectionTimingMode,
    onChange: (DashboardElement) -> Unit,
    onSliding: (Boolean) -> Unit,
) {
    when (element.kind) {
        DashboardKind.Dial -> {
            StylePicker(element, catalog, renderer, timingMode, onChange)
            BooleanField(stringResource(R.string.dashboard_editor_show_dial_title), element.showDialTitle != false) {
                onChange(element.copy(showDialTitle = it))
            }
        }
        DashboardKind.Caption -> BooleanField(stringResource(R.string.dashboard_editor_short_caption), element.shortCaption == true) {
            onChange(element.copy(shortCaption = it))
        }
        DashboardKind.Bar -> BarProperties(element, catalog, barRenderer, timingMode, onChange, onSliding)
        DashboardKind.Icon -> {
            Choice(
                stringResource(R.string.dashboard_editor_rotation), DashboardElement.ICON_ROTATIONS, element.iconRotation ?: 0,
                { "$it°" },
            ) { degrees ->
                if (degrees != (element.iconRotation ?: 0)) onChange(element.copy(iconRotation = degrees.takeUnless { it == 0 }))
            }
            BooleanField(stringResource(R.string.dashboard_editor_tint_icon), element.tintIcon) {
                onChange(element.copy(tintIcon = it))
            }
        }
        else -> Unit
    }
    if (element.kind == DashboardKind.Bar || element.kind == DashboardKind.Graph) {
        val colors = element.instrumentColors ?: DashboardInstrumentColors(value = element.foreground)
        ColorField(
            stringResource(R.string.dashboard_editor_scale_color), colors.scale ?: element.foreground, "scale", onSliding,
            defaultColor = MaterialTheme.colorScheme.primary,
        ) {
            onChange(element.copy(foreground = null, instrumentColors = colors.copy(scale = it)))
        }
        if (element.showReading) {
            ColorField(stringResource(R.string.dashboard_editor_value_color), colors.value, "value", onSliding) {
                onChange(element.copy(instrumentColors = colors.copy(value = it)))
            }
        }
    } else if (element.kind != DashboardKind.Icon || element.tintIcon) {
        ColorField(stringResource(R.string.dashboard_editor_foreground), element.foreground, "foreground", onSliding) {
            onChange(element.copy(foreground = it))
        }
    }
    element.sparkline?.let { spark ->
        HorizontalDivider()
        Text(stringResource(R.string.dashboard_spark), style = MaterialTheme.typography.titleSmall)
        fun update(value: DashboardSparkline) = onChange(element.copy(sparkline = value))
        Choice(stringResource(R.string.dashboard_spark_style), SparklineStyle.entries, spark.style, {
            stringResource(when (it) {
                SparklineStyle.Line -> R.string.dashboard_spark_line
                SparklineStyle.Gradient -> R.string.dashboard_spark_gradient
                SparklineStyle.Histogram -> R.string.dashboard_spark_histogram
            })
        }) { update(spark.copy(style = it)) }
        Choice(stringResource(R.string.dashboard_spark_placement), SparklinePlacement.entries, spark.placement, {
            stringResource(if (it == SparklinePlacement.Background) R.string.dashboard_spark_behind else R.string.dashboard_spark_bottom)
        }) { update(spark.copy(placement = it)) }
        if (spark.placement == SparklinePlacement.Bottom) {
            NumberField(R.string.dashboard_spark_height, "spark-height", spark.heightPercent.toFloat(), 15f..60f,
                onSliding, integer = true) { update(spark.copy(heightPercent = it.roundToInt())) }
        }
        ColorField(stringResource(R.string.dashboard_spark_color), spark.color, "spark", onSliding,
            defaultColor = element.foreground?.let(::Color) ?: MaterialTheme.colorScheme.onSurface, showDefault = true) {
            update(spark.copy(color = it))
        }
        if (spark.style != SparklineStyle.Histogram) {
            NumberField(R.string.dashboard_spark_width, "spark-width", spark.lineWidth, .5f..4f, onSliding, step = .5f) {
                update(spark.copy(lineWidth = it))
            }
        }
        NumberField(R.string.dashboard_spark_opacity, "spark-opacity", spark.opacity.toFloat(), 5f..100f,
            onSliding, integer = true) { update(spark.copy(opacity = it.roundToInt())) }
        if (spark.style != SparklineStyle.Histogram) {
            BooleanField(stringResource(R.string.dashboard_spark_point), spark.showLastPoint) {
                update(spark.copy(showLastPoint = it))
            }
        }
        BooleanField(stringResource(R.string.dashboard_spark_zero), spark.showZeroLine) {
            update(spark.copy(showZeroLine = it))
        }
        HorizontalDivider()
    }
    element.peakHold?.let { peak ->
        HorizontalDivider()
        Text(stringResource(R.string.dashboard_peak), style = MaterialTheme.typography.titleSmall)
        if (peak.mode != DashboardPeakMode.Minimum) {
            ColorField(stringResource(R.string.dashboard_peak_max_color), peak.maximumColor, "peak-max", onSliding,
                defaultColor = Color(DashboardPeakHold.MAX_COLOR), showDefault = true) {
                onChange(element.copy(peakHold = peak.copy(maximumColor = it)))
            }
        }
        if (peak.mode != DashboardPeakMode.Maximum) {
            ColorField(stringResource(R.string.dashboard_peak_min_color), peak.minimumColor, "peak-min", onSliding,
                defaultColor = Color(DashboardPeakHold.MIN_COLOR), showDefault = true) {
                onChange(element.copy(peakHold = peak.copy(minimumColor = it)))
            }
        }
        HorizontalDivider()
    }
    BooleanField(stringResource(R.string.dashboard_editor_theme_surface), element.themeSurface == true) {
        onChange(element.copy(themeSurface = it, background = if (it) null else element.background))
    }
    ColorField(
        stringResource(R.string.dashboard_editor_background), element.background, "background", onSliding,
        defaultColor = MaterialTheme.colorScheme.surfaceContainer,
    ) {
        onChange(element.copy(background = it, themeSurface = if (it != null) false else element.themeSurface))
    }
    HorizontalDivider()
    val analog = element.kind == DashboardKind.Dial && element.gaugeStyle.hasFooter
    if (element.kind != DashboardKind.Icon && element.kind != DashboardKind.Group && !analog && element.showReading) {
        if (element.numeric) {
            NumberProperties(element, onChange, onSliding)
        } else {
            NumberField(R.string.dashboard_editor_font_size, "font", element.fontSize, 8f..96f, onSliding) {
                onChange(element.copy(fontSize = it))
            }
        }
    }
    if (element.kind == DashboardKind.Dial && element.showDialTitle != false) {
        NumberField(R.string.dashboard_editor_label_font_size, "label", element.labelFontSize, 8f..96f, onSliding) {
            onChange(element.copy(labelFontSize = it))
        }
    }
    if (element.kind == DashboardKind.Dial) {
        NumberField(R.string.dashboard_editor_unit_font_size, "unit", element.unitFontSize, 8f..96f, onSliding) {
            onChange(element.copy(unitFontSize = it))
        }
    }
    NumberField(R.string.dashboard_editor_corner, "corner", element.corner, 0f..50f, onSliding) {
        onChange(element.copy(corner = it))
    }
    NumberField(R.string.dashboard_editor_padding, "padding", element.padding, 0f..32f, onSliding) {
        onChange(element.copy(padding = it))
    }
}

@Composable
private fun NumberProperties(
    element: DashboardElement,
    onChange: (DashboardElement) -> Unit,
    onSliding: (Boolean) -> Unit,
) {
    val style = element.numberStyle ?: DashboardNumberStyle()
    fun update(next: DashboardNumberStyle) {
        onChange(element.copy(numberStyle = next.takeUnless { it == DashboardNumberStyle() }))
    }
    Text(stringResource(R.string.dashboard_number_style), style = MaterialTheme.typography.titleSmall)
    Choice(
        stringResource(R.string.dashboard_number_font), listOf(null) + DashboardNumberFont.entries, style.font,
        { option ->
            when (option) {
                null -> stringResource(R.string.dashboard_number_standard)
                DashboardNumberFont.Digital7 -> "Digital 7"
                DashboardNumberFont.Digital14 -> "Digital 14"
                else -> option.name
            }
        },
        optionIcon = { option ->
            DashboardNumberText("-128.6", DashboardNumberStyle(font = option), 18.sp,
                MaterialTheme.colorScheme.onSurface, Modifier.width(88.dp))
        },
        emptyLabel = stringResource(R.string.dashboard_number_standard),
    ) { update(style.copy(font = it)) }
    NumberField(R.string.dashboard_editor_font_size, "font", element.fontSize, 8f..96f, onSliding) {
        onChange(element.copy(fontSize = it))
    }
    val tabular = stringResource(R.string.dashboard_number_tabular)
    if (style.font?.fixedWidth == true) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Checkbox(checked = true, enabled = false, onCheckedChange = null)
            Text(tabular, style = MaterialTheme.typography.bodyMedium)
        }
    } else {
        BooleanField(tabular, style.tabularDigits == true) {
            update(style.copy(tabularDigits = it.takeIf { it }))
        }
    }
    val auto = stringResource(R.string.dashboard_editor_auto)
    Choice(stringResource(R.string.dashboard_number_digits), listOf(null) + (1..8), style.minimumDigits,
        { it?.toString() ?: auto }, emptyLabel = auto) { update(style.copy(minimumDigits = it)) }
    val segmented = style.font?.segmented == true
    val padding = style.padding.takeUnless { it == DashboardNumberPadding.Segments && !segmented }
    if (style.minimumDigits != null || segmented) {
        val spaces = stringResource(R.string.dashboard_number_spaces)
        Choice(
            stringResource(R.string.dashboard_number_padding),
            listOf(null) + DashboardNumberPadding.entries.filter { segmented || it != DashboardNumberPadding.Segments },
            padding,
            {
                when (it) {
                    null -> spaces
                    DashboardNumberPadding.Zeros -> stringResource(R.string.dashboard_number_zeros)
                    DashboardNumberPadding.DimZeros -> stringResource(R.string.dashboard_number_dim)
                    DashboardNumberPadding.Segments -> stringResource(R.string.dashboard_number_ghost)
                }
            }, emptyLabel = spaces,
        ) { update(style.copy(padding = it)) }
    }
    if (padding == DashboardNumberPadding.Segments) {
        NumberField(R.string.dashboard_number_opacity, "ghost", (style.ghostOpacity ?: 10).toFloat(),
            0f..40f, onSliding, integer = true) {
            update(style.copy(ghostOpacity = it.toInt().takeUnless { it == 10 }))
        }
    }
    NumberField(R.string.dashboard_number_spacing, "spacing", (style.letterSpacing ?: 0).toFloat(),
        -10f..30f, onSliding, integer = true) {
        update(style.copy(letterSpacing = it.toInt().takeUnless { it == 0 }))
    }
    Text(stringResource(R.string.dashboard_editor_preview), style = MaterialTheme.typography.labelLarge)
    DashboardNumberText("85.6", style, 36.sp, MaterialTheme.colorScheme.onSurface, Modifier.fillMaxWidth())
    if (element.numberStyle != null) {
        TextButton(onClick = { onChange(element.copy(numberStyle = null)) }) {
            Text(stringResource(R.string.parameter_settings_restore_defaults))
        }
    }
}

@Composable
private fun BarProperties(
    element: DashboardElement,
    catalog: SensorPresentationCatalog,
    renderer: DashboardBarRenderer,
    timingMode: InjectionTimingMode,
    onChange: (DashboardElement) -> Unit,
    onSliding: (Boolean) -> Unit,
) {
    val style = element.effectiveBarStyle
    val colors = MaterialTheme.colorScheme
    val focus = LocalFocusManager.current
    Text(stringResource(R.string.dashboard_bar_style), style = MaterialTheme.typography.titleSmall)
    val scroll = rememberScrollState()
    val step = with(LocalDensity.current) { 116.dp.roundToPx() }
    LaunchedEffect(style, step, scroll.viewportSize) {
        val start = style.ordinal * step
        if (start < scroll.value || start + step > scroll.value + scroll.viewportSize) {
            scroll.scrollTo((start - (scroll.viewportSize - step) / 2).coerceAtLeast(0))
        }
    }
    Row(Modifier.horizontalScroll(scroll), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        for (option in DashboardBarStyle.entries) {
            val chosen = style == option
            val sample = remember(option) {
                element.copy(barStyle = option, barSegments = 10, barVertical = null, barReversed = null,
                    barShowTicks = false, barThickness = 55, barShowMarker = null)
            }
            val label = when (option) {
                DashboardBarStyle.Solid -> R.string.dashboard_bar_solid
                DashboardBarStyle.Segmented -> R.string.dashboard_bar_segmented
                DashboardBarStyle.Led -> R.string.dashboard_bar_led
                DashboardBarStyle.Marker -> R.string.dashboard_bar_marker
            }
            Surface(
                onClick = {
                    focus.clearFocus()
                    if (!chosen) onChange(element.copy(barStyle = option.takeUnless { it == DashboardBarStyle.Solid }))
                },
                modifier = Modifier.width(108.dp).testTag("dashboard-bar-$option").semantics { selected = chosen },
                shape = MaterialTheme.shapes.medium,
                color = if (chosen) colors.primaryContainer else colors.surfaceContainerHigh,
                border = if (chosen) BorderStroke(2.dp, colors.primary) else null,
            ) {
                Column(Modifier.padding(6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Canvas(Modifier.size(96.dp, 32.dp)) {
                        with(renderer) {
                            drawBar(sample, .6f, null, colors.primary, colors.onSurface.copy(alpha = .22f), colors.onSurface)
                        }
                    }
                    Text(stringResource(label), style = MaterialTheme.typography.labelMedium, textAlign = TextAlign.Center)
                }
            }
        }
    }
    Choice(
        stringResource(R.string.dashboard_editor_orientation), listOf(false, true), element.barVertical == true,
        { stringResource(if (it) R.string.dashboard_editor_vertical else R.string.dashboard_editor_horizontal) },
    ) { vertical ->
        if (vertical != (element.barVertical == true)) onChange(element.copy(barVertical = vertical.takeIf { it }))
    }
    BooleanField(stringResource(R.string.dashboard_editor_reverse_fill), element.barReversed == true) { reversed ->
        onChange(element.copy(barReversed = reversed.takeIf { it }))
    }
    val source = element.source
    if (source != null && style != DashboardBarStyle.Marker) {
        val scale = remember(source, timingMode, element.scaleRange) {
            GaugeScale(source.gauge, catalog.gauge(source), timingMode, element.scaleRange)
        }
        if (scale.minValue < 0f && scale.maxValue > 0f) {
            BooleanField(stringResource(R.string.dashboard_bar_from_zero), element.barFromZero == true) { enabled ->
                onChange(element.copy(barFromZero = enabled.takeIf { it }))
            }
        }
    }
    if (style == DashboardBarStyle.Segmented || style == DashboardBarStyle.Led) {
        NumberField(R.string.dashboard_bar_segments, "segments", (element.barSegments ?: 20).toFloat(), 3f..100f, onSliding, integer = true) {
            onChange(element.copy(barSegments = it.roundToInt().takeUnless { count -> count == 20 }))
        }
    }
    NumberField(R.string.dashboard_bar_thickness, "thickness", (element.barThickness ?: 32).toFloat(), 10f..100f, onSliding, integer = true) {
        onChange(element.copy(barThickness = it.roundToInt().takeUnless { percent -> percent == 32 }))
    }
    BooleanField(stringResource(R.string.dashboard_bar_ticks), element.barShowTicks != false) { show ->
        onChange(element.copy(barShowTicks = show.takeUnless { it }))
    }
    if (style == DashboardBarStyle.Solid || style == DashboardBarStyle.Segmented) {
        BooleanField(stringResource(R.string.dashboard_bar_show_marker), element.barShowMarker != false) { show ->
            onChange(element.copy(barShowMarker = show.takeUnless { it }))
        }
    }
    BooleanField(stringResource(R.string.dashboard_bar_value), element.barShowValue != false) { show ->
        onChange(element.copy(barShowValue = show.takeUnless { it }))
    }
    BooleanField(stringResource(R.string.dashboard_bar_zones), element.barColorZones == true) { enabled ->
        onChange(element.copy(barColorZones = enabled.takeIf { it }))
    }
}

@Composable
private fun StylePicker(
    element: DashboardElement,
    catalog: SensorPresentationCatalog,
    renderer: GaugeDialRenderer,
    timingMode: InjectionTimingMode,
    onChange: (DashboardElement) -> Unit,
) {
    val focus = LocalFocusManager.current
    val source = element.source ?: return
    val gauge = source.gauge
    val presentation = catalog.gauge(source)
    val scale = remember(gauge, presentation, timingMode, element.scaleRange) {
        GaugeScale(gauge, presentation, timingMode, element.scaleRange)
    }
    val sample = catalog.displayValue(gauge, presentation.minValue + (presentation.maxValue - presentation.minValue) * .42f, timingMode)
    val colors = MaterialTheme.colorScheme
    val styles = DashboardGaugeStyle.entries
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(stringResource(R.string.dashboard_editor_style), style = MaterialTheme.typography.titleSmall)
        Text("${element.gaugeStyle.ordinal + 1} / ${styles.size}", style = MaterialTheme.typography.labelLarge,
            color = colors.onSurfaceVariant)
    }
    val density = LocalDensity.current
    val tileWidth = 100.dp
    val initialOffset = with(density) { ((tileWidth + 8.dp) * (element.gaugeStyle.ordinal - 1).coerceAtLeast(0)).roundToPx() }
    Row(Modifier.horizontalScroll(rememberScrollState(initialOffset)), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        styles.forEach { style ->
            val chosen = style == element.gaugeStyle
            Surface(
                onClick = { focus.clearFocus(); onChange(element.copy(gaugeStyle = style)) },
                modifier = Modifier.width(tileWidth).testTag("dashboard-style-${style.name}").semantics { selected = chosen },
                shape = MaterialTheme.shapes.medium,
                color = if (chosen) colors.primaryContainer else colors.surfaceContainerHigh,
                border = if (chosen) BorderStroke(2.dp, colors.primary) else null,
            ) {
                Column(
                    Modifier.padding(6.dp), horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Box(Modifier.size(88.dp).clearAndSetSemantics { }) {
                        CompositionLocalProvider(LocalDensity provides Density(density.density * .4f)) {
                            DashboardDial(
                                element.copy(gaugeStyle = style, showDialTitle = false, fontSize = 26f, unitFontSize = 12f),
                                scale, renderer, null, sample, catalog.formatValue(gauge, element.rounded(sample), element.decimalPlaces), "",
                                stringResource(presentation.units), 1f, Alignment.CenterHorizontally,
                            )
                        }
                    }
                    Text(gaugeStyleLabel(style), style = MaterialTheme.typography.labelMedium,
                        minLines = 2, textAlign = TextAlign.Center)
                }
            }
        }
    }
}

@Composable
private fun PositionProperties(
    element: DashboardElement,
    packed: Boolean,
    onArrange: () -> Unit,
    onChange: (DashboardElement) -> Unit,
    onSliding: (Boolean) -> Unit,
) {
    if (!packed) {
        OutlinedButton(onClick = onArrange, modifier = Modifier.fillMaxWidth().testTag("dashboard-properties-arrange")) {
            Icon(painterResource(R.drawable.ic_arrange), null)
            Spacer(Modifier.width(8.dp))
            Text(stringResource(if (element.parentId == null) R.string.dashboard_arrange_canvas else R.string.dashboard_arrange_group))
        }
    }
    if (element.kind == DashboardKind.Group) {
        BooleanField(stringResource(R.string.dashboard_editor_pack_visible), element.packVisibleChildren == true,
            Modifier.testTag("dashboard-editor-pack-visible")) { onChange(element.copy(packVisibleChildren = it)) }
    } else {
        Choice(stringResource(R.string.dashboard_editor_alignment), DashboardAlignment.entries, element.alignment,
            { alignmentLabel(it) }) { onChange(element.copy(alignment = it)) }
    }
    Text(stringResource(R.string.dashboard_editor_position), style = MaterialTheme.typography.titleSmall)
    val bounds = element.bounds
    if (!packed) {
        NumberField(R.string.dashboard_editor_x, "x", bounds.x * 100, 0f..(1 - bounds.width).coerceAtLeast(0f) * 100, onSliding, .1f) {
            onChange(element.copy(bounds = bounds.copy(x = it / 100)))
        }
        NumberField(R.string.dashboard_editor_y, "y", bounds.y * 100, 0f..(1 - bounds.height).coerceAtLeast(0f) * 100, onSliding, .1f) {
            onChange(element.copy(bounds = bounds.copy(y = it / 100)))
        }
    }
    val sizeRange = DashboardBounds.MIN_SIZE * 100..100f
    NumberField(R.string.dashboard_editor_width, "width", bounds.width * 100, sizeRange, onSliding, .1f) {
        onChange(element.copy(bounds = bounds.copy(width = it / 100)))
    }
    NumberField(R.string.dashboard_editor_height, "height", bounds.height * 100, sizeRange, onSliding, .1f) {
        onChange(element.copy(bounds = bounds.copy(height = it / 100)))
    }
}
