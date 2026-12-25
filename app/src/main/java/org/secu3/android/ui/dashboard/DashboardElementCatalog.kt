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

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionOnScreen
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import org.secu3.android.R
import org.secu3.android.domain.dashboard.DashboardElement
import org.secu3.android.domain.dashboard.DashboardKind
import org.secu3.android.domain.dashboard.DashboardSignal
import org.secu3.android.domain.dashboard.DashboardSource
import org.secu3.android.models.sensors.GaugeType
import org.secu3.android.models.sensors.IndicatorType
import org.secu3.android.ui.compose.clearFocusOnBackgroundTap
import org.secu3.android.ui.sensors.models.SensorPresentationCatalog

@Composable
internal fun DashboardElementCatalog(
    catalog: SensorPresentationCatalog,
    onDismiss: () -> Unit,
    onAdd: (DashboardKind, DashboardSource?, IndicatorType?, DashboardSignal?, Int?) -> Unit,
    onAddReadout: (DashboardSource) -> Unit,
) {
    val window = LocalWindowInfo.current.containerSize
    val wide = with(LocalDensity.current) { window.width.toDp() >= 760.dp && window.height.toDp() >= 480.dp }
    var picked by rememberSaveable { mutableStateOf<DashboardKind?>(null) }
    val active = picked ?: DashboardKind.Dial.takeIf { wide }
    val gridScroll = rememberScrollState()
    val title = if (!wide && active != null) catalogLabel(active) else stringResource(R.string.dashboard_editor_add)
    val back: (() -> Unit)? = if (!wide && active != null) ({ picked = null }) else null
    CatalogWindow(title, wide, onDismiss, back) {
        val focus = LocalFocusManager.current
        Row(Modifier.fillMaxSize()) {
            if (wide || active == null) {
                ElementGrid(active, gridScroll, Modifier.weight(1f)) { kind ->
                    focus.clearFocus()
                    if (kind == DashboardKind.Text) onAdd(kind, null, null, null, null) else picked = kind
                }
            }
            if (wide) VerticalDivider()
            if (active != null) {
                Column(Modifier.weight(1.15f).testTag("dashboard-source-pane")) {
                    val gauges = active != DashboardKind.Indicator && active != DashboardKind.Icon
                    if (wide && !WindowInsets.isImeVisible) {
                        Text(
                            catalogLabel(active), modifier = Modifier.padding(start = 16.dp, top = 12.dp),
                            style = MaterialTheme.typography.titleMedium,
                        )
                    }
                    key(gauges) {
                        SourcePicker(catalog, gauges) { source, indicator, signal, errorBit ->
                            if (active == DashboardKind.Group) onAddReadout(requireNotNull(source))
                            else onAdd(active, source, indicator, signal, errorBit)
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun CatalogWindow(
    title: String,
    wide: Boolean,
    onDismiss: () -> Unit,
    onBack: (() -> Unit)? = null,
    content: @Composable () -> Unit,
) {
    val parentFocus = LocalFocusManager.current
    LaunchedEffect(parentFocus) { parentFocus.clearFocus() }
    Dialog(onDismissRequest = onBack ?: onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        BoxWithConstraints(
            Modifier.clearFocusOnBackgroundTap().windowInsetsPadding(WindowInsets.safeDrawing).padding(8.dp)
                .widthIn(max = if (wide) 960.dp else 640.dp).heightIn(max = 640.dp),
        ) {
            val showHeader = maxHeight >= 160.dp
            Surface(Modifier.fillMaxSize(), shape = MaterialTheme.shapes.extraLarge) {
                Column {
                    if (showHeader) {
                        Row(
                            Modifier.fillMaxWidth().padding(start = if (onBack == null) 20.dp else 4.dp, end = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            if (onBack != null) IconButton(onClick = onBack, modifier = Modifier.testTag("dashboard-catalog-back")) {
                                Icon(painterResource(R.drawable.ic_arrow_back), stringResource(R.string.back))
                            }
                            Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleLarge,
                                maxLines = 1, overflow = TextOverflow.Ellipsis)
                            IconButton(onClick = onDismiss, modifier = Modifier.testTag("dashboard-catalog-close")) {
                                Icon(painterResource(R.drawable.ic_close), stringResource(R.string.close))
                            }
                        }
                        HorizontalDivider()
                    }
                    content()
                }
            }
        }
    }
}

@Composable
private fun catalogLabel(kind: DashboardKind) =
    if (kind == DashboardKind.Group) stringResource(R.string.dashboard_editor_add_readout) else kindLabel(kind)

@Composable
private fun ElementGrid(active: DashboardKind?, scroll: ScrollState, modifier: Modifier, onPick: (DashboardKind) -> Unit) {
    val colors = MaterialTheme.colorScheme
    val groups = remember {
        listOf(
            R.string.dashboard_catalog_instruments to listOf(DashboardKind.Dial, DashboardKind.Bar, DashboardKind.Graph),
            R.string.dashboard_catalog_readings to listOf(DashboardKind.Value, DashboardKind.Caption, DashboardKind.Unit),
            R.string.dashboard_catalog_indication to listOf(DashboardKind.Indicator, DashboardKind.Icon),
            R.string.dashboard_catalog_decoration to listOf(DashboardKind.Text),
            R.string.dashboard_catalog_templates to listOf(DashboardKind.Group),
        )
    }
    BoxWithConstraints(modifier.testTag("dashboard-element-grid")) {
        val columns = if (maxWidth >= 348.dp) 3 else 2
        val compact = maxHeight < 360.dp
        Column(Modifier.verticalScroll(scroll).padding(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(if (compact) 4.dp else 8.dp)) {
            groups.forEach { (heading, kinds) ->
                Text(stringResource(heading), modifier = Modifier.padding(top = 4.dp),
                    style = MaterialTheme.typography.titleSmall, color = colors.onSurfaceVariant)
                kinds.chunked(columns).forEach { row ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        row.forEach { kind ->
                            val chosen = kind == active
                            val tag = if (kind == DashboardKind.Group) "readout" else kind.name
                            Surface(
                                onClick = { onPick(kind) },
                                modifier = Modifier.weight(1f).testTag("dashboard-add-$tag").semantics { selected = chosen },
                                shape = MaterialTheme.shapes.medium,
                                color = if (chosen) colors.primaryContainer else colors.surfaceContainerHigh,
                                border = if (chosen) BorderStroke(2.dp, colors.primary) else null,
                            ) {
                                Column(
                                    Modifier.padding(horizontal = 4.dp, vertical = if (compact) 5.dp else 9.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(if (compact) 2.dp else 6.dp),
                                ) {
                                    ElementSample(kind)
                                    Text(catalogLabel(kind), style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.Center)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ElementSample(kind: DashboardKind) {
    val colors = MaterialTheme.colorScheme
    val accent = colors.primary
    Box(Modifier.size(84.dp, 32.dp).clearAndSetSemantics {}, contentAlignment = Alignment.Center) {
        when (kind) {
            DashboardKind.Dial -> Canvas(Modifier.size(32.dp)) {
                val stroke = Stroke(3.dp.toPx(), cap = StrokeCap.Round)
                drawArc(colors.outlineVariant, 140f, 260f, false, style = stroke)
                drawArc(accent, 140f, 164f, false, style = stroke)
                drawLine(accent, center, Offset(size.width * .69f, size.height * .22f), 2.dp.toPx(), StrokeCap.Round)
                drawCircle(accent, 2.dp.toPx())
            }
            DashboardKind.Bar -> Canvas(Modifier.size(64.dp, 12.dp)) {
                drawRoundRect(colors.outlineVariant, cornerRadius = CornerRadius(3.dp.toPx()))
                drawRoundRect(accent, size = Size(size.width * .64f, size.height),
                    cornerRadius = CornerRadius(3.dp.toPx()))
            }
            DashboardKind.Graph -> Canvas(Modifier.size(60.dp, 26.dp)) {
                val heights = listOf(.9f, .48f, .67f, .28f, .4f, .08f)
                for (i in 1..heights.lastIndex) {
                    val step = size.width / heights.lastIndex
                    drawLine(accent, Offset(step * (i - 1), heights[i - 1] * size.height),
                        Offset(step * i, heights[i] * size.height), 2.5.dp.toPx(), StrokeCap.Round)
                }
            }
            DashboardKind.Indicator -> Canvas(Modifier.size(20.dp)) {
                drawCircle(accent.copy(alpha = .2f))
                drawCircle(accent, size.width * .32f)
            }
            DashboardKind.Icon -> Icon(painterResource(R.drawable.ic_check_engine),
                null, modifier = Modifier.size(36.dp), tint = accent)
            else -> Text(
                when (kind) {
                    DashboardKind.Value -> "84"
                    DashboardKind.Unit -> stringResource(R.string.units_degrees_celcius)
                    DashboardKind.Caption -> stringResource(R.string.sensors_frag_rpm_label)
                    DashboardKind.Group -> "84 " + stringResource(R.string.units_degrees_celcius)
                    else -> "Aa"
                },
                style = if (kind == DashboardKind.Caption) MaterialTheme.typography.labelLarge else MaterialTheme.typography.titleLarge,
                color = accent, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
internal fun DashboardSourceField(
    catalog: SensorPresentationCatalog,
    gauges: Boolean,
    element: DashboardElement,
    onChange: (DashboardElement) -> Unit,
) {
    var open by rememberSaveable { mutableStateOf(false) }
    var fieldOrigin by remember { mutableStateOf(Offset.Zero) }
    var openingTap by remember { mutableStateOf<Pair<Long, Offset>?>(null) }
    val title = stringResource(if (gauges) R.string.dashboard_editor_sensor else R.string.dashboard_catalog_condition)
    val binding = when {
        gauges -> element.source?.let { stringResource(catalog.gauge(it).title) }
        element.errorBit != null -> dashboardErrorLabel(element.errorBit)
        element.indicator != null -> stringResource(catalog.indicatorTitle(element.indicator))
        element.systemSignal != null -> dashboardSignalLabel(element.systemSignal)
        else -> null
    }
    Surface(
        onClick = { open = true }, shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier.testTag(if (gauges) "dashboard-source-gauge" else "dashboard-source-condition")
            .onGloballyPositioned { fieldOrigin = it.positionOnScreen() }
            .pointerInput(Unit) {
                awaitEachGesture {
                    awaitFirstDown(pass = PointerEventPass.Initial)
                    openingTap = waitForUpOrCancellation(PointerEventPass.Initial)?.let {
                        it.uptimeMillis to (fieldOrigin + it.position)
                    }
                }
            },
    ) {
        Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(binding ?: stringResource(R.string.dashboard_editor_none), style = MaterialTheme.typography.bodyLarge)
            }
            Icon(painterResource(R.drawable.ic_search), null)
        }
    }
    if (open) {
        CatalogWindow(title, wide = false, onDismiss = { open = false }) {
            SourcePicker(catalog, gauges, element, openingTap) { source, indicator, signal, errorBit ->
                open = false
                if (gauges) {
                    requireNotNull(source)
                    onChange(element.copy(gauge = source.gauge, trip = source.trip))
                } else onChange(element.withCondition(indicator, signal, errorBit))
            }
        }
    }
}

private data class SourceOption(
    val title: String,
    val category: Int? = null,
    val unit: String = "",
    val source: DashboardSource? = null,
    val indicator: IndicatorType? = null,
    val signal: DashboardSignal? = null,
    val errorBit: Int? = null,
) {
    val code = source?.let { if (it.trip) "TRIP_${it.gauge.name}" else it.gauge.name }
        ?: indicator?.name ?: signal?.name ?: errorBit?.let { "CE_$it" }.orEmpty()

    fun matches(query: String): Boolean {
        val alias = when (source?.gauge) {
            GaugeType.TEMPERATURE -> "CLT ECT"
            GaugeType.CHOKE_POSITION -> "IAC"
            GaugeType.EXHAUST_GAS_TEMP -> "EGT"
            GaugeType.VEHICLE_SPEED -> "VSS"
            else -> ""
        }
        val technical = if (source?.gauge == GaugeType.IAC_VALVE) "TPS" else code
        return title.contains(query, ignoreCase = true) || technical.contains(query.replace(' ', '_'), ignoreCase = true) ||
            alias.contains(query, ignoreCase = true)
    }
}

@Composable
private fun SourcePicker(
    catalog: SensorPresentationCatalog,
    gauges: Boolean,
    current: DashboardElement? = null,
    openingTap: Pair<Long, Offset>? = null,
    onPick: (DashboardSource?, IndicatorType?, DashboardSignal?, Int?) -> Unit,
) {
    val resources = LocalResources.current
    val signals = if (gauges) emptyList() else DashboardSignal.entries.map { it to dashboardSignalLabel(it) }
    val options = remember(resources, catalog, gauges, signals) {
        buildList {
            if (gauges) {
                for (source in GaugeType.entries.map { DashboardSource(it) } + catalog.tripGauges.keys) {
                    val group = when (source.gauge) {
                        GaugeType.RPM, GaugeType.CURRENT_ANGLE, GaugeType.SYNTHETIC_LOAD, GaugeType.KNOCK_RETARD,
                        GaugeType.KNOCK_SIGNAL, GaugeType.EST_TORQUE, GaugeType.REQ_TORQUE, GaugeType.OIL_PRESSURE -> R.string.dashboard_catalog_engine
                        GaugeType.MAP, GaugeType.MAP2, GaugeType.MAP_TURBO, GaugeType.DIFF_PRESSURE, GaugeType.MAP_DOT,
                        GaugeType.MAF, GaugeType.AIR_FLOW, GaugeType.CHOKE_POSITION, GaugeType.IAC_VALVE, GaugeType.TPS_DOT,
                        GaugeType.APPS1 -> R.string.dashboard_catalog_intake
                        GaugeType.TEMPERATURE, GaugeType.IAT, GaugeType.IAT2, GaugeType.GRTS, GaugeType.EXHAUST_GAS_TEMP,
                        GaugeType.FUEL_TEMP, GaugeType.OTS, GaugeType.FAN_DUTY -> R.string.dashboard_catalog_thermal
                        GaugeType.INJ_PW, GaugeType.INJ_DUTY, GaugeType.BEGIN_INJ_PHASE, GaugeType.END_INJ_PHASE,
                        GaugeType.GAS_DISPENSER, GaugeType.FUEL_LEVEL, GaugeType.GAS_PRESSURE_SENS,
                        GaugeType.FUEL_PRESSURE_SENS -> R.string.dashboard_catalog_fuel
                        GaugeType.WBO_AFR, GaugeType.WBO_AFR2, GaugeType.WBO_AFR_TABL, GaugeType.AFR_DIFF,
                        GaugeType.AFR_DIFF2, GaugeType.EGO_CORR, GaugeType.EGO_CORR2 -> R.string.dashboard_catalog_mixture
                        GaugeType.VEHICLE_SPEED, GaugeType.DISTANCE, GaugeType.CONSUMED_FUEL, GaugeType.FUEL_CONSUMPTION,
                        GaugeType.FUEL_CONSUMPTION_HOURLY, GaugeType.FUEL_CONSUMPTION_HZ -> R.string.dashboard_catalog_trip
                        GaugeType.VOLTAGE, GaugeType.ADD1, GaugeType.ADD2 -> R.string.dashboard_catalog_other
                    }
                    val presentation = catalog.gauge(source)
                    add(SourceOption(resources.getString(presentation.title).removeSuffix(":"), group,
                        resources.getString(presentation.units), source = source))
                }
            } else {
                add(SourceOption(resources.getString(R.string.dashboard_editor_none)))
                for ((signal, title) in signals) {
                    add(SourceOption(title, R.string.dashboard_catalog_warnings, signal = signal))
                }
                for (indicator in IndicatorType.entries) {
                    add(SourceOption(resources.getString(catalog.indicatorTitle(indicator)),
                        R.string.dashboard_catalog_indicators, indicator = indicator))
                }
                resources.getStringArray(R.array.errors_ecu_errors_names).forEachIndexed { bit, title ->
                    add(SourceOption(title, R.string.dashboard_catalog_errors, errorBit = bit))
                }
            }
        }
    }
    var query by rememberSaveable { mutableStateOf("") }
    val selectedOption = current?.let { element ->
        options.firstOrNull { option ->
            if (gauges) option.source == element.source
            else option.indicator == element.indicator && option.signal == element.systemSignal && option.errorBit == element.errorBit
        }
    }
    val filtered = remember(options, query) { options.filter { it.matches(query.trim()) }.groupBy { it.category } }
    var listOrigin by remember { mutableStateOf(Offset.Zero) }
    val slop = android.view.ViewConfiguration.get(LocalView.current.context).scaledDoubleTapSlop
    val focus = LocalFocusManager.current
    Column(Modifier.fillMaxSize()) {
        OutlinedTextField(
            value = query, onValueChange = { query = it },
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp).testTag("dashboard-source-search"),
            leadingIcon = { Icon(painterResource(R.drawable.ic_search), null) },
            placeholder = { Text(stringResource(R.string.dashboard_catalog_search), maxLines = 1, overflow = TextOverflow.Ellipsis) },
            trailingIcon = {
                if (query.isNotEmpty()) IconButton(onClick = { focus.clearFocus(); query = "" }, modifier = Modifier.testTag("dashboard-source-clear")) {
                    Icon(painterResource(R.drawable.ic_close), stringResource(R.string.dashboard_catalog_clear))
                }
            },
            singleLine = true, shape = MaterialTheme.shapes.large,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { focus.clearFocus() }),
        )
        if (filtered.isEmpty()) {
            Box(Modifier.fillMaxSize().padding(16.dp), contentAlignment = Alignment.Center) {
                Text(stringResource(R.string.dashboard_catalog_empty), textAlign = TextAlign.Center)
            }
        } else key(query) {
            val initialIndex = remember(selectedOption) {
                var index = 0
                if (selectedOption != null && query.isEmpty()) {
                    for ((category, entries) in filtered) {
                        if (category != null) index++
                        if (category == selectedOption.category) {
                            index += entries.indexOf(selectedOption)
                            break
                        }
                        index += entries.size
                    }
                }
                index
            }
            val guard = if (openingTap == null || query.isNotEmpty()) Modifier else Modifier
                .onGloballyPositioned { listOrigin = it.positionOnScreen() }
                .pointerInput(openingTap) {
                    awaitPointerEventScope {
                        val down = awaitFirstDown(pass = PointerEventPass.Initial)
                        val (time, position) = openingTap
                        if (down.uptimeMillis - time in 0 until viewConfiguration.doubleTapTimeoutMillis &&
                            (listOrigin + down.position - position).getDistance() <= slop
                        ) {
                            // Consume the release only, so a drag still scrolls the list.
                            waitForUpOrCancellation(PointerEventPass.Initial)?.consume()
                        }
                    }
                }
            LazyColumn(
                modifier = Modifier.fillMaxSize().testTag("dashboard-source-list").then(guard),
                state = rememberLazyListState(initialFirstVisibleItemIndex = initialIndex),
            ) {
                filtered.forEach { (category, entries) ->
                    if (category != null) item {
                        Text(stringResource(category), modifier = Modifier.padding(start = 16.dp, top = 10.dp, bottom = 4.dp),
                            style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                    }
                    items(entries, key = { it.code }) { option ->
                        val chosen = option == selectedOption
                        Surface(
                            onClick = { onPick(option.source, option.indicator, option.signal, option.errorBit) },
                            modifier = Modifier.fillMaxWidth().testTag("dashboard-source-${option.code.ifEmpty { "none" }}")
                                .semantics { selected = chosen },
                            color = if (chosen) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surface,
                        ) {
                            Row(
                                Modifier.heightIn(min = 48.dp).padding(horizontal = 16.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Text(option.title, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                                if (option.unit.isNotBlank()) Text(option.unit, style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                                if (chosen) Icon(painterResource(R.drawable.ic_done), null, tint = MaterialTheme.colorScheme.primary)
                            }
                        }
                    }
                }
            }
        }
    }
}
