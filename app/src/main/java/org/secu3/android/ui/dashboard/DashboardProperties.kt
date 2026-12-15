package org.secu3.android.ui.dashboard

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.SwapHoriz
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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import org.secu3.android.R
import org.secu3.android.domain.dashboard.DashboardAlignment
import org.secu3.android.domain.dashboard.DashboardBounds
import org.secu3.android.domain.dashboard.DashboardCondition
import org.secu3.android.domain.dashboard.DashboardElement
import org.secu3.android.domain.dashboard.DashboardIcon
import org.secu3.android.domain.dashboard.DashboardKind
import org.secu3.android.domain.dashboard.DashboardSignal
import org.secu3.android.models.DashboardGaugeStyle
import org.secu3.android.models.InjectionTimingMode
import org.secu3.android.models.sensors.GaugeType
import org.secu3.android.models.sensors.IndicatorType
import org.secu3.android.ui.sensors.GaugeDialRenderer
import org.secu3.android.ui.sensors.models.GaugeScale
import org.secu3.android.ui.sensors.models.SensorPresentationCatalog

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun BoxScope.DashboardProperties(
    element: DashboardElement,
    bounds: DashboardBounds?,
    packed: Boolean,
    tab: Int,
    onTab: (Int) -> Unit,
    catalog: SensorPresentationCatalog,
    renderer: GaugeDialRenderer,
    timingMode: InjectionTimingMode,
    importing: Boolean,
    onChange: (DashboardElement) -> Unit,
    onSliding: (Boolean) -> Unit,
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
            .windowInsetsPadding(WindowInsets.displayCutout).imePadding().padding(8.dp),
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
                        IconButton(onClick = { left = !left }, modifier = Modifier.testTag("dashboard-properties-side")) {
                            Icon(Icons.Filled.SwapHoriz, stringResource(R.string.dashboard_editor_switch_side))
                        }
                        ElementMenu(element, packed, onDuplicate, onDelete, onUngroup, onLayer)
                        IconButton(onClick = onClose, modifier = Modifier.testTag("dashboard-properties-close")) {
                            Icon(Icons.Filled.Close, stringResource(R.string.close))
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
                key(element.id, tab) {
                    Column(
                        Modifier.weight(1f).verticalScroll(rememberScrollState()).fillMaxWidth().padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        when (tab) {
                            0 -> DataProperties(element, catalog, importing, onChange, onImportIcon, onSliding)
                            1 -> AppearanceProperties(element, catalog, renderer, timingMode, onChange, onSliding)
                            2 -> PositionProperties(element, packed, onChange, onSliding)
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
    Box {
        IconButton(onClick = { open = true }, modifier = Modifier.testTag("dashboard-properties-actions")) {
            Icon(Icons.Filled.MoreVert, stringResource(R.string.dashboard_element_actions))
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.dashboard_editor_duplicate)) },
                onClick = { open = false; onDuplicate() },
            )
            DropdownMenuItem(
                text = { Text(stringResource(if (packed) R.string.dashboard_editor_earlier else R.string.dashboard_editor_lower)) },
                onClick = { open = false; onLayer(false) },
            )
            DropdownMenuItem(
                text = { Text(stringResource(if (packed) R.string.dashboard_editor_later else R.string.dashboard_editor_raise)) },
                onClick = { open = false; onLayer(true) },
            )
            if (element.kind == DashboardKind.Group) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.dashboard_editor_ungroup)) },
                    onClick = { open = false; onUngroup() },
                )
            }
            HorizontalDivider()
            DropdownMenuItem(
                text = { Text(stringResource(R.string.delete), color = MaterialTheme.colorScheme.error) },
                trailingIcon = { Icon(Icons.Filled.Delete, null, tint = MaterialTheme.colorScheme.error) },
                onClick = { open = false; onDelete() },
            )
        }
    }
}

@Composable
private fun DataProperties(
    element: DashboardElement,
    catalog: SensorPresentationCatalog,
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
                modifier = Modifier.fillMaxWidth().testTag("dashboard-property-text"),
            )
        else -> Unit
    }
    if (element.kind in setOf(DashboardKind.Dial, DashboardKind.Bar, DashboardKind.Graph,
            DashboardKind.Value, DashboardKind.Caption, DashboardKind.Unit)
    ) {
        Choice(stringResource(R.string.dashboard_editor_sensor), GaugeType.entries, element.gauge,
            { stringResource(catalog.gauge(it).title) }) { onChange(element.copy(gauge = it)) }
    }
    if (element.kind == DashboardKind.Icon) {
        Choice(stringResource(R.string.dashboard_editor_icon), DashboardIcon.entries,
            element.icon.takeIf { element.customIcon == null }, { dashboardIconLabel(it) },
            emptyLabel = stringResource(R.string.dashboard_custom_icon)) {
            onChange(element.copy(icon = it, customIcon = null))
        }
        OutlinedButton(onClick = onImportIcon, enabled = !importing, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.dashboard_editor_import_png))
        }
    }
    HorizontalDivider()
    Choice(stringResource(R.string.dashboard_editor_signal), IndicatorType.entries, element.indicator,
        { stringResource(catalog.indicatorTitle(it)) },
        onClear = { onChange(element.copy(indicator = null)) }) {
        onChange(element.copy(indicator = it, systemSignal = null))
    }
    Choice(stringResource(R.string.dashboard_editor_system_signal), DashboardSignal.entries, element.systemSignal,
        { dashboardSignalLabel(it) }, onClear = { onChange(element.copy(systemSignal = null)) }) {
        onChange(element.copy(systemSignal = it, indicator = null))
    }
    if (element.indicator != null || element.systemSignal != null) {
        DashboardCondition.entries.forEach { condition ->
            val appearance = element.appearance(condition)
            fun update(visible: Boolean = appearance.visible, color: Long? = appearance.color) {
                val next = appearance.copy(visible = visible, color = color)
                onChange(when (condition) {
                    DashboardCondition.Active -> element.copy(active = next)
                    DashboardCondition.Inactive -> element.copy(inactive = next)
                    DashboardCondition.Unavailable -> element.copy(unavailable = next)
                })
            }
            HorizontalDivider()
            Text(conditionLabel(condition), style = MaterialTheme.typography.titleSmall)
            BooleanField(stringResource(R.string.dashboard_editor_visible), appearance.visible) { update(visible = it) }
            ColorField(stringResource(R.string.dashboard_editor_state_color), appearance.color, condition.name, onSliding) {
                update(color = it)
            }
        }
    }
}

@Composable
private fun <T : Any> Choice(
    label: String,
    options: List<T>,
    selected: T?,
    optionLabel: @Composable (T) -> String,
    emptyLabel: String = stringResource(R.string.dashboard_editor_none),
    onClear: (() -> Unit)? = null,
    onSelected: (T) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        Surface(onClick = { expanded = true }, shape = MaterialTheme.shapes.medium,
            color = MaterialTheme.colorScheme.surfaceContainerHigh) {
            Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(selected?.let { optionLabel(it) } ?: emptyLabel,
                        style = MaterialTheme.typography.bodyLarge)
                }
                Icon(Icons.Filled.ArrowDropDown, null)
            }
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            if (onClear != null) DropdownMenuItem(
                text = { Text(stringResource(R.string.dashboard_editor_none)) },
                onClick = { onClear(); expanded = false },
            )
            options.forEach { option ->
                DropdownMenuItem(
                    text = { Text(optionLabel(option)) },
                    onClick = { onSelected(option); expanded = false },
                    trailingIcon = { if (selected == option) Icon(Icons.Filled.Check, null) },
                )
            }
        }
    }
}

@Composable
private fun BooleanField(label: String, checked: Boolean, modifier: Modifier = Modifier, onChange: (Boolean) -> Unit) {
    Row(
        modifier.fillMaxWidth().heightIn(min = 48.dp).toggleable(checked, role = Role.Checkbox, onValueChange = onChange),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Checkbox(checked, onCheckedChange = null)
        Text(label, style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun dashboardIconLabel(icon: DashboardIcon): String = stringResource(when (icon) {
    DashboardIcon.CheckEngine -> R.string.dashboard_warning_check_engine
    DashboardIcon.Fan -> R.string.dashboard_indicator_fan
    DashboardIcon.Fuel -> R.string.sensors_frag_fuel_level_label
    DashboardIcon.Oil -> R.string.dashboard_warning_oil_pressure
    DashboardIcon.Lock -> R.string.dashboard_warning_immobilizer
})

@Composable
private fun gaugeStyleLabel(style: DashboardGaugeStyle): String = stringResource(when (style) {
    DashboardGaugeStyle.Classic -> R.string.sensor_gauge_style_current
    DashboardGaugeStyle.PreciseArc -> R.string.sensor_gauge_style_precise_arc
    DashboardGaugeStyle.ThinNeedle -> R.string.sensor_gauge_style_thin_needle
    DashboardGaugeStyle.FilledArc -> R.string.dashboard_gauge_style_filled_arc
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
        DashboardKind.Icon -> BooleanField(stringResource(R.string.dashboard_editor_tint_icon), element.tintIcon) {
            onChange(element.copy(tintIcon = it))
        }
        else -> Unit
    }
    if (element.kind != DashboardKind.Icon || element.tintIcon) {
        ColorField(stringResource(R.string.dashboard_editor_foreground), element.foreground, "foreground", onSliding) {
            onChange(element.copy(foreground = it))
        }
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
    if (element.kind != DashboardKind.Icon && element.kind != DashboardKind.Group) {
        NumberField(R.string.dashboard_editor_font_size, "font", element.fontSize, 8f..96f, onSliding) {
            onChange(element.copy(fontSize = it))
        }
    }
    if (element.kind == DashboardKind.Graph || element.kind == DashboardKind.Bar ||
        element.kind == DashboardKind.Dial && element.showDialTitle != false
    ) {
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
private fun StylePicker(
    element: DashboardElement,
    catalog: SensorPresentationCatalog,
    renderer: GaugeDialRenderer,
    timingMode: InjectionTimingMode,
    onChange: (DashboardElement) -> Unit,
) {
    val gauge = element.gauge ?: return
    val presentation = catalog.gauge(gauge)
    val scale = remember(gauge, timingMode) { GaugeScale(gauge, presentation, timingMode) }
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
                onClick = { onChange(element.copy(gaugeStyle = style)) },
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
                                scale, renderer, null, sample, catalog.formatValue(gauge, sample), "",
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
    onChange: (DashboardElement) -> Unit,
    onSliding: (Boolean) -> Unit,
) {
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
