/*
 *    SecuDroid  - An open source, free manager for SECU-3 engine control unit
 *    Copyright (C) 2026 Vitalii O. Kosharskyi. Ukraine, Kyiv
 *
 *    SECU-3  - An open source, free engine control unit
 *    Copyright (C) 2007-2024 Alexey A. Shabelnikov. Ukraine, Kyiv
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

package org.secu3.android.ui.sensors

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import org.secu3.android.ui.sensors.models.SensorPresentationCatalog
import org.secu3.android.ui.compose.DropdownShape
import org.secu3.android.ui.compose.rememberAnimatedGaugeProgress

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.zIndex
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.layout.height
import org.secu3.android.R
import org.secu3.android.models.SensorGaugeStyle
import org.secu3.android.models.InjectionTimingMode
import org.secu3.android.db.models.GaugeState
import org.secu3.android.db.models.IndicatorState
import org.secu3.android.ui.sensors.models.GaugeItem
import org.secu3.android.ui.sensors.models.GaugeScale
import org.secu3.android.models.sensors.GaugeType
import org.secu3.android.ui.sensors.models.IndicatorItem
import org.secu3.android.models.sensors.IndicatorType
import org.secu3.android.ui.compose.LocalSecuPalette
import org.secu3.android.domain.sensors.SensorChartSample
import org.secu3.android.ui.sensors.chart.SensorChartCard

@Composable
internal fun SensorsScreen(
    gauges: List<GaugeItem>, indicators: List<IndicatorItem>,
    gaugeChoices: ChoiceRequest<GaugeType>?, indicatorChoices: ChoiceRequest<IndicatorType>?,
    onAddGaugeRequest: () -> Unit, onAddIndicatorRequest: () -> Unit,
    onAddGauge: (GaugeType) -> Unit, onAddIndicator: (IndicatorType) -> Unit,
    onGaugeChoicesConsumed: (Long) -> Unit, onIndicatorChoicesConsumed: (Long) -> Unit,
    onDeleteGauge: (GaugeType) -> Unit, onDeleteIndicator: (IndicatorType) -> Unit,
    onUpdateGauge: (GaugeState) -> Unit,
    onReorderGauges: (List<GaugeState>) -> Unit, onReorderIndicators: (List<IndicatorState>) -> Unit,
    onReorderingChanged: (Boolean) -> Unit = {},
    dataAvailable: Boolean = true,
    gaugeStyle: SensorGaugeStyle = SensorGaugeStyle.Default,
    presentationCatalog: SensorPresentationCatalog,
    renderer: GaugeDialRenderer,
    injectionTimingMode: InjectionTimingMode = InjectionTimingMode.Default,
    chartChoices: ChoiceRequest<GaugeType>? = null,
    chartSamples: Map<GaugeType, List<SensorChartSample>> = emptyMap(),
    onAddChartRequest: () -> Unit = {},
    onAddChart: (GaugeType) -> Unit = {},
    onChartChoicesConsumed: (Long) -> Unit = {},
    onRenameGauge: (Int, String) -> Unit = { _, _ -> },
    onRenameIndicator: (Int, String) -> Unit = { _, _ -> },
    onDeleteChart: (GaugeType) -> Unit = {},
    chartAvailable: Boolean = true,
    chartEndMillis: Long? = null,
) {
    val latestReorderingChanged by rememberUpdatedState(onReorderingChanged)
    val gaugeReorder = remember { SensorGridReorderState(gauges, GaugeItem::stableKey) { latestReorderingChanged(it) } }
    val indicatorReorder = remember { SensorGridReorderState(indicators, { item -> "i:${item.state.indicatorType.name}" }) { latestReorderingChanged(it) } }
    val dragging = gaugeReorder.isDragging || indicatorReorder.isDragging
    val latestGauges by rememberUpdatedState(gauges)
    val latestIndicators by rememberUpdatedState(indicators)
    val latestDragging by rememberUpdatedState(dragging)
    var menuFor by remember { mutableStateOf<String?>(null) }
    var renameKey by rememberSaveable { mutableStateOf<String?>(null) }
    val fabExpanded = menuFor == ADD_MENU
    BackHandler(enabled = fabExpanded) { menuFor = null }
    var gaugeDialog by remember { mutableStateOf<List<GaugeType>?>(null) }
    var chartDialog by remember { mutableStateOf<List<GaugeType>?>(null) }
    var indicatorDialog by remember { mutableStateOf<List<IndicatorType>?>(null) }
    DisposableEffect(Unit) {
        onDispose { if (latestDragging) latestReorderingChanged(false) }
    }
    LaunchedEffect(gauges, gaugeReorder.pendingOrder, dragging) {
        if (!dragging) gaugeReorder.reconcile(gauges)
    }
    LaunchedEffect(indicators, indicatorReorder.pendingOrder, dragging) {
        if (!dragging) indicatorReorder.reconcile(indicators)
    }
    LaunchedEffect(gaugeReorder.pendingDrop) {
        gaugeReorder.completeDrop({ latestGauges }) { items ->
            onReorderGauges(items.mapIndexed { index, value -> value.state.copy(idx = index) })
        }
    }
    LaunchedEffect(indicatorReorder.pendingDrop) {
        indicatorReorder.completeDrop({ latestIndicators }) { items ->
            onReorderIndicators(items.mapIndexed { index, value -> value.state.copy(idx = index) })
        }
    }
    LaunchedEffect(gaugeChoices?.requestId) {
        gaugeChoices?.let { request -> gaugeDialog = request.choices; onGaugeChoicesConsumed(request.requestId) }
    }
    LaunchedEffect(indicatorChoices?.requestId) {
        indicatorChoices?.let { request -> indicatorDialog = request.choices; onIndicatorChoicesConsumed(request.requestId) }
    }
    LaunchedEffect(chartChoices?.requestId) {
        chartChoices?.let { request -> chartDialog = request.choices; onChartChoicesConsumed(request.requestId) }
    }

    renameKey?.let { key ->
        val gauge = gauges.firstOrNull { it.stableKey == key }?.state
        val indicator = indicators.firstOrNull { "i:${it.state.indicatorType.name}" == key }?.state
        val title = when {
            gauge != null -> presentationCatalog.gauge(gauge.gaugeType).title
            indicator != null -> presentationCatalog.indicatorTitle(indicator.indicatorType)
            else -> return@let
        }
        RenameCardDialog(
            defaultName = stringResource(title),
            customName = gauge?.customName ?: indicator?.customName,
            onDismiss = { renameKey = null },
            onSave = { name ->
                if (gauge != null) onRenameGauge(gauge.id, name)
                if (indicator != null) onRenameIndicator(indicator.id, name)
                renameKey = null
            },
        )
    }

    BoxWithConstraints(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        val availableWidth = maxWidth
        val fontScale = androidx.compose.ui.platform.LocalDensity.current.fontScale
        val minimumGaugeColumnWidth = 150.dp * fontScale.coerceAtLeast(1f)
        val renderColumns = (availableWidth / minimumGaugeColumnWidth).toInt().coerceAtLeast(1)
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState(), enabled = !dragging).padding(bottom = 88.dp)) {
            Column(Modifier.fillMaxWidth().zIndex(if (gaugeReorder.activeKey != null) 2f else 0f).testTag("gauges-grid")) {
                gaugeReorder.items.chunked(renderColumns).forEach { rowItems ->
                    val cellWidth = availableWidth / rowItems.size
                    val dialContentWidth = (minOf(minimumGaugeColumnWidth, cellWidth) - CARD_CELL_GUTTER * 2f - CARD_CONTENT_INSET * 2f)
                        .coerceAtLeast(0.dp)
                    Row(
                        Modifier.fillMaxWidth().height(IntrinsicSize.Max)
                            .zIndex(if (rowItems.any { gaugeReorder.activeKey == it.stableKey }) 1f else 0f),
                        horizontalArrangement = Arrangement.Start,
                    ) {
                        rowItems.forEach { item ->
                            val dragKey = item.stableKey
                            val isDragged = gaugeReorder.activeKey == dragKey
                            val previewOffset = if (!isDragged && gaugeReorder.activeKey != null) gaugeReorder.previewOffset(dragKey) else Offset.Zero
                            val previewAnimation = remember(dragKey) { gaugeReorder.animation(dragKey) }
                            val animatedPreviewOffset = previewAnimation.value
                            LaunchedEffect(dragKey, previewOffset) {
                                gaugeReorder.animatePreview(dragKey, previewOffset)
                            }
                            key(dragKey) { Box(Modifier.weight(1f).fillMaxHeight().zIndex(if (isDragged) 2f else 0f), contentAlignment = Alignment.TopCenter) {
                                val cardModifier = Modifier.fillMaxHeight().padding(CARD_CELL_GUTTER)
                                        .onGloballyPositioned { coordinates ->
                                            val bounds = coordinates.boundsInRoot()
                                            if (gaugeReorder.positions[dragKey] != bounds) gaugeReorder.positions[dragKey] = bounds
                                        }.graphicsLayer {
                                            if (isDragged) {
                                                scaleX = 1.04f; scaleY = 1.04f; shadowElevation = 12.dp.toPx()
                                                translationX = gaugeReorder.activeOffset.x; translationY = gaugeReorder.activeOffset.y
                                            } else {
                                                translationX = animatedPreviewOffset.x; translationY = animatedPreviewOffset.y
                                            }
                                        }.zIndex(if (isDragged) 1f else 0f).then(gaugeReorder.itemModifier(dragKey))
                                if (item.state.isChart) {
                                    SensorChartCard(
                                        item = if (dataAvailable) item else item.copy(value = ""),
                                        samples = chartSamples[item.state.gaugeType].orEmpty(),
                                        available = chartAvailable,
                                        endMillis = chartEndMillis,
                                        timingMode = injectionTimingMode,
                                        presentationCatalog = presentationCatalog,
                                        modifier = cardModifier,
                                        onMenu = { menuFor = dragKey },
                                    )
                                } else GaugeCard(
                                    if (dataAvailable) item else item.copy(value = "—"),
                                    gaugeStyle, injectionTimingMode, presentationCatalog, renderer, dialContentWidth,
                                    cardModifier,
                                    onMenu = { menuFor = dragKey },
                                )
                                if (!fabExpanded) DropdownMenu(
                                    expanded = menuFor == dragKey,
                                    onDismissRequest = { if (menuFor == dragKey) menuFor = null },
                                    shape = DropdownShape,
                                    containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                ) {
                                    RenameMenuItem { menuFor = null; renameKey = dragKey }
                                    if (item.state.isChart) {
                                        DropdownMenuItem(
                                            text = { Text(stringResource(R.string.sensor_chart_remove)) },
                                            leadingIcon = { Icon(painterResource(R.drawable.ic_delete), null) },
                                            modifier = Modifier.testTag("sensor-chart-delete-${item.state.gaugeType.name}"),
                                            onClick = { menuFor = null; onDeleteChart(item.state.gaugeType) },
                                        )
                                    } else {
                                        DropdownMenuItem(
                                            text = { Text(stringResource(R.string.switch_view)) },
                                            leadingIcon = {
                                                val targetView = if (item.state.isNumericView) {
                                                    R.drawable.ic_gauge
                                                } else {
                                                    R.drawable.ic_numbers
                                                }
                                                Icon(painterResource(targetView), contentDescription = null)
                                            },
                                            onClick = {
                                                menuFor = null
                                                val updated = item.state.copy(isNumericView = !item.state.isNumericView)
                                                gaugeReorder.items = gaugeReorder.items.map { current -> if (current.stableKey == item.stableKey) current.copy(state = updated) else current }
                                                onUpdateGauge(updated)
                                            },
                                        )
                                        DropdownMenuItem(
                                            text = { Text(stringResource(R.string.delete)) },
                                            leadingIcon = { Icon(painterResource(R.drawable.ic_delete), null) },
                                            onClick = { menuFor = null; onDeleteGauge(item.state.gaugeType) },
                                        )
                                    }
                                }
                            } }
                        }
                    }
                }
            }
            Column(Modifier.fillMaxWidth().zIndex(if (indicatorReorder.activeKey != null) 2f else 0f).testTag("indicators-grid")) {
                indicatorReorder.items.chunked(renderColumns).forEach { rowItems ->
                    Row(
                        Modifier.fillMaxWidth().height(IntrinsicSize.Max)
                            .zIndex(if (rowItems.any { indicatorReorder.activeKey == "i:${it.state.indicatorType.name}" }) 1f else 0f),
                        horizontalArrangement = Arrangement.Start,
                    ) {
                        rowItems.forEach { item ->
                            val dragKey = "i:${item.state.indicatorType.name}"
                            val isDragged = indicatorReorder.activeKey == dragKey
                            val previewOffset = if (!isDragged && indicatorReorder.activeKey != null) indicatorReorder.previewOffset(dragKey) else Offset.Zero
                            val previewAnimation = remember(dragKey) { indicatorReorder.animation(dragKey) }
                            val animatedPreviewOffset = previewAnimation.value
                            LaunchedEffect(dragKey, previewOffset) {
                                indicatorReorder.animatePreview(dragKey, previewOffset)
                            }
                            key(dragKey) { Box(Modifier.weight(1f).fillMaxHeight().zIndex(if (isDragged) 2f else 0f), contentAlignment = Alignment.TopCenter) {
                                IndicatorCard(
                                    item,
                                    presentationCatalog,
                                    Modifier.fillMaxHeight().padding(CARD_CELL_GUTTER)
                                        .onGloballyPositioned { coordinates ->
                                            val bounds = coordinates.boundsInRoot()
                                            if (indicatorReorder.positions[dragKey] != bounds) indicatorReorder.positions[dragKey] = bounds
                                        }.graphicsLayer {
                                            if (isDragged) {
                                                scaleX = 1.04f; scaleY = 1.04f; shadowElevation = 12.dp.toPx()
                                                translationX = indicatorReorder.activeOffset.x; translationY = indicatorReorder.activeOffset.y
                                            } else {
                                                translationX = animatedPreviewOffset.x; translationY = animatedPreviewOffset.y
                                            }
                                        }.zIndex(if (isDragged) 1f else 0f).then(indicatorReorder.itemModifier(dragKey)),
                                    onMenu = { menuFor = dragKey },
                                    dataAvailable = dataAvailable,
                                )
                                if (!fabExpanded) DropdownMenu(
                                    expanded = menuFor == dragKey,
                                    onDismissRequest = { if (menuFor == dragKey) menuFor = null },
                                    shape = DropdownShape,
                                    containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                ) {
                                    RenameMenuItem { menuFor = null; renameKey = dragKey }
                                    DropdownMenuItem(
                                        text = { Text(stringResource(R.string.delete)) },
                                        leadingIcon = { Icon(painterResource(R.drawable.ic_delete), null) },
                                        onClick = { menuFor = null; onDeleteIndicator(item.state.indicatorType) },
                                    )
                                }
                            } }
                        }
                    }
                }
            }
        }
        val addActions: @Composable () -> Unit = {
            SensorAddButton("sensors-add-indicator", fabExpanded, order = 2, onClick = {
                menuFor = null
                onAddIndicatorRequest()
            }) {
                Icon(painterResource(R.drawable.ic_indicator), stringResource(R.string.sensors_add_indicator))
            }
            SensorAddButton("sensors-add-chart", fabExpanded, order = 1, onClick = {
                menuFor = null
                onAddChartRequest()
            }) {
                Icon(painterResource(R.drawable.ic_chart), stringResource(R.string.sensor_chart_add))
            }
            SensorAddButton("sensors-add-gauge", fabExpanded, order = 0, onClick = {
                menuFor = null
                onAddGaugeRequest()
            }) {
                Icon(painterResource(R.drawable.ic_gauge), stringResource(R.string.sensors_add_gauge))
            }
            FloatingActionButton(
                onClick = { menuFor = if (fabExpanded) null else ADD_MENU },
                modifier = Modifier.testTag("sensors-add"),
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
            ) {
                val iconRotation by animateFloatAsState(
                    targetValue = if (fabExpanded) 45f else 0f,
                    animationSpec = tween(
                        durationMillis = 400,
                        easing = CubicBezierEasing(0.34f, 1.6f, 0.64f, 1f),
                    ),
                    label = "Sensor add icon rotation",
                )
                Icon(
                    painterResource(R.drawable.ic_add),
                    stringResource(if (fabExpanded) R.string.close else R.string.sensors_add),
                    modifier = Modifier.graphicsLayer { rotationZ = iconRotation },
                )
            }
        }
        val menuModifier = Modifier.align(Alignment.BottomEnd).padding(16.dp)
        if (maxHeight < 232.dp && maxWidth >= 232.dp) {
            Row(menuModifier, verticalAlignment = Alignment.CenterVertically) { addActions() }
        } else {
            Column(menuModifier, horizontalAlignment = Alignment.End) { addActions() }
        }
    }

    gaugeDialog?.let { choices ->
        SensorAddDialog(
            title = stringResource(R.string.select_gauge_to_add),
            emptyMessage = stringResource(R.string.all_gauges_added),
            choices = choices,
            label = { stringResource(presentationCatalog.gauge(it).title) },
            onAdd = onAddGauge,
            onDismiss = { gaugeDialog = null },
        )
    }
    chartDialog?.let { choices ->
        SensorAddDialog(
            title = stringResource(R.string.sensor_chart_add),
            emptyMessage = stringResource(R.string.all_charts_added),
            choices = choices,
            label = { stringResource(presentationCatalog.gauge(it).title) },
            onAdd = onAddChart,
            onDismiss = { chartDialog = null },
            optionTestTag = { "sensor-chart-choice-${it.name}" },
        )
    }
    indicatorDialog?.let { choices ->
        SensorAddDialog(
            title = stringResource(R.string.select_indicator_to_add),
            emptyMessage = stringResource(R.string.all_indicators_added),
            choices = choices,
            label = { stringResource(presentationCatalog.indicatorTitle(it)) },
            onAdd = onAddIndicator,
            onDismiss = { indicatorDialog = null },
        )
    }
}

@Composable
private fun SensorAddButton(
    testTag: String,
    expanded: Boolean,
    order: Int,
    onClick: () -> Unit,
    icon: @Composable () -> Unit,
) {
    val enterSpec = tween<Float>(durationMillis = 250, delayMillis = order * 50)
    val exitSpec = tween<Float>(durationMillis = 150, delayMillis = (2 - order) * 50)
    AnimatedVisibility(
        visible = expanded,
        enter = fadeIn(enterSpec) + scaleIn(enterSpec, initialScale = 0.6f),
        exit = fadeOut(exitSpec) + scaleOut(exitSpec, targetScale = 0.6f),
    ) {
        Box(
            modifier = Modifier.size(48.dp).testTag(testTag)
                .clickable(enabled = expanded, role = Role.Button, onClick = onClick),
            contentAlignment = Alignment.Center,
        ) {
            Surface(
                modifier = Modifier.size(40.dp),
                shape = FloatingActionButtonDefaults.smallShape,
                color = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
                shadowElevation = 6.dp,
            ) {
                Box(contentAlignment = Alignment.Center) { icon() }
            }
        }
    }
}

@Composable
private fun <T> SensorAddDialog(
    title: String,
    emptyMessage: String,
    choices: List<T>,
    label: @Composable (T) -> String,
    onAdd: (T) -> Unit,
    onDismiss: () -> Unit,
    optionTestTag: (T) -> String? = { null },
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
                if (choices.isEmpty()) Text(emptyMessage)
                choices.forEach { choice ->
                    TextButton(
                        onClick = { onDismiss(); onAdd(choice) },
                        modifier = optionTestTag(choice)?.let { Modifier.testTag(it) } ?: Modifier,
                    ) {
                        Text(label(choice), style = MaterialTheme.typography.bodyLarge)
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(if (choices.isEmpty()) R.string.close else android.R.string.cancel))
            }
        },
    )
}

@Composable
private fun RenameMenuItem(onClick: () -> Unit) {
    DropdownMenuItem(
        text = { Text(stringResource(R.string.sensor_rename)) },
        leadingIcon = { Icon(painterResource(R.drawable.ic_edit), null) },
        onClick = onClick,
    )
}

@Composable
private fun RenameCardDialog(
    defaultName: String,
    customName: String?,
    onDismiss: () -> Unit,
    onSave: (String) -> Unit,
) {
    var draft by rememberSaveable { mutableStateOf(customName.orEmpty()) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.sensor_rename)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                OutlinedTextField(
                    value = draft,
                    onValueChange = { draft = it },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    label = { Text(defaultName) },
                )
                TextButton(onClick = { draft = "" }, enabled = draft.isNotEmpty()) {
                    Text(stringResource(R.string.sensor_restore_name))
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(draft) }) { Text(stringResource(R.string.save)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(android.R.string.cancel)) }
        },
    )
}

@Composable
private fun GaugeCard(item: GaugeItem, gaugeStyle: SensorGaugeStyle, injectionTimingMode: InjectionTimingMode, presentationCatalog: SensorPresentationCatalog, renderer: GaugeDialRenderer, dialContentWidth: Dp, modifier: Modifier, onMenu: () -> Unit) {
    val type = item.state.gaugeType
    val value = item.value.toFloatOrNull()?.takeIf(Float::isFinite)
    val presentation = presentationCatalog.gauge(type)
    val scale = remember(type, presentation, injectionTimingMode) {
        GaugeScale(type, presentation, injectionTimingMode)
    }
    val progress = rememberGaugeProgress(scale, value, enabled = !item.state.isNumericView)
    val formattedValue = item.value.takeIf { value != null } ?: "—"
    val title = item.state.customName ?: stringResource(presentation.title)
    val dialDescription = "$title: $formattedValue ${stringResource(presentation.units)}"
    val colors = MaterialTheme.colorScheme
    Card(
        modifier = modifier.fillMaxWidth().testTag("gauge-${type.name}"),
        colors = CardDefaults.cardColors(containerColor = colors.surface),
        shape = RoundedCornerShape(20.dp),
        border = BorderStroke(1.dp, colors.outlineVariant),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        onClick = onMenu,
    ) {
        Column(Modifier.fillMaxWidth().padding(CARD_CONTENT_INSET), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                title,
                modifier = Modifier.fillMaxWidth(),
                fontSize = 18.sp,
                color = colors.onSurface,
                textAlign = TextAlign.Center,
                style = MaterialTheme.typography.titleMedium,
            )
            Spacer(Modifier.height(12.dp))
            if (item.state.isNumericView) {
                Column(
                    Modifier.fillMaxWidth().testTag("gauge-body-${type.name}").padding(vertical = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                        Text(
                            formattedValue,
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp).testTag("gauge-value-${type.name}"),
                            color = colors.onSurface,
                            textAlign = TextAlign.Center,
                            fontSize = 48.sp,
                            fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold,
                            maxLines = 1,
                            autoSize = TextAutoSize.StepBased(minFontSize = 12.sp, maxFontSize = 48.sp, stepSize = 1.sp),
                            style = MaterialTheme.typography.titleLarge.copy(fontFeatureSettings = "tnum"),
                        )
                        Text(
                            stringResource(presentation.units),
                            modifier = Modifier.fillMaxWidth(),
                            color = colors.onSurfaceVariant,
                            fontSize = 14.sp,
                            textAlign = TextAlign.Center,
                            maxLines = 2,
                        )
                }
            } else {
                Spacer(Modifier.weight(1f))
                val style = gaugeStyle.dial
                val density = androidx.compose.ui.platform.LocalDensity.current
                val configuration = androidx.compose.ui.platform.LocalConfiguration.current
                val dialMeasure = if (style.hasOuterLabels) remember(scale, dialContentWidth, density, configuration) {
                    renderer.measureNewGaugeDial(scale, dialContentWidth, density)
                } else null
                val bodyHeight = dialMeasure?.height ?: dialContentWidth
                Box(
                    Modifier.width(dialContentWidth).height(bodyHeight).testTag("gauge-body-${type.name}"),
                    contentAlignment = Alignment.TopCenter,
                ) {
                    NewGaugeDial(
                        scale, renderer, progress, formattedValue, stringResource(presentation.units), style, dialMeasure,
                        modifier = Modifier.requiredWidth(dialContentWidth + if (style.hasOuterLabels) 28.dp else 0.dp)
                            .height(bodyHeight).testTag("dial-${type.name}").semantics { contentDescription = dialDescription },
                    )
                }
            }
            if (!item.state.isNumericView && gaugeStyle.dial.hasFooter) {
                Spacer(Modifier.height(4.dp))
                Column(
                    if (gaugeStyle == SensorGaugeStyle.ThinNeedle) Modifier.clearAndSetSemantics {} else Modifier,
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        formattedValue,
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
                        color = colors.onSurface,
                        style = MaterialTheme.typography.titleLarge.copy(fontFeatureSettings = "tnum", fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold),
                        fontSize = 24.sp,
                        maxLines = 1,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                        autoSize = TextAutoSize.StepBased(minFontSize = 12.sp, maxFontSize = 24.sp, stepSize = 1.sp),
                    )
                    Text(
                        stringResource(presentation.units),
                        modifier = Modifier.fillMaxWidth(),
                        color = colors.onSurfaceVariant,
                        style = MaterialTheme.typography.bodyMedium,
                        fontSize = 14.sp,
                        textAlign = TextAlign.Center,
                        maxLines = 2,
                    )
                }
            }
        }
    }
}

@Composable
private fun rememberGaugeProgress(scale: GaugeScale, value: Float?, enabled: Boolean): () -> Float? {
    val target = if (enabled) value?.takeIf(Float::isFinite)?.let(scale::normalized) else null
    return key(scale.type, target != null) {
        if (target == null) {
            remember {
                val progressReader: () -> Float? = { null }
                progressReader
            }
        } else {
            val animatedProgress = rememberAnimatedGaugeProgress(target)
            val progressReader: () -> Float? = { animatedProgress() }
            progressReader
        }
    }
}

@Composable
private fun IndicatorCard(item: IndicatorItem, presentationCatalog: SensorPresentationCatalog, modifier: Modifier, onMenu: () -> Unit, dataAvailable: Boolean) {
    val accessibilityState = stringResource(when {
        !dataAvailable -> R.string.sensors_status_accessibility_unavailable
        item.isActive -> R.string.sensors_status_accessibility_on
        else -> R.string.sensors_status_accessibility_off
    })
    val palette = LocalSecuPalette.current
    val colors = MaterialTheme.colorScheme
    val active = dataAvailable && item.isActive
    val cardColor = when {
        !dataAvailable -> colors.surfaceVariant
        active -> palette.successContainer
        else -> colors.surface
    }
    val labelColor = when {
        !dataAvailable -> colors.onSurfaceVariant
        active -> palette.onSuccessContainer
        else -> colors.onSurface
    }
    Card(modifier = modifier.fillMaxWidth().testTag("indicator-${item.state.indicatorType.name}").semantics {
        stateDescription = accessibilityState
    }, colors = CardDefaults.cardColors(containerColor = cardColor), shape = RoundedCornerShape(20.dp), border = BorderStroke(1.dp, colors.outlineVariant),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp), onClick = onMenu) {
        Column(Modifier.fillMaxWidth().fillMaxHeight().heightIn(min = 72.dp).padding(CARD_CONTENT_INSET), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            Text(
                item.state.customName ?: stringResource(presentationCatalog.indicatorTitle(item.state.indicatorType)),
                fontSize = 16.sp, color = labelColor, style = MaterialTheme.typography.titleSmall,
                textAlign = TextAlign.Center,
            )
        }
    }
}

private val CARD_CELL_GUTTER = 8.dp
private val CARD_CONTENT_INSET = 16.dp
private const val ADD_MENU = "add"
