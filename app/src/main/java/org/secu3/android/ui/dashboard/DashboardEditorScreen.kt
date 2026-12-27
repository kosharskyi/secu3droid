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

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.absolutePadding
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.unit.dp
import org.secu3.android.R
import org.secu3.android.domain.dashboard.DashboardArrangement
import org.secu3.android.domain.dashboard.DashboardBounds
import org.secu3.android.domain.dashboard.DashboardCondition
import org.secu3.android.domain.dashboard.DashboardElement
import org.secu3.android.domain.dashboard.DashboardKind
import org.secu3.android.domain.dashboard.DashboardLayout
import org.secu3.android.domain.dashboard.DashboardSignal
import org.secu3.android.domain.dashboard.DashboardSource
import org.secu3.android.models.InjectionTimingMode
import org.secu3.android.models.sensors.IndicatorType
import org.secu3.android.ui.sensors.GaugeDialRenderer
import org.secu3.android.ui.sensors.models.SensorPresentationCatalog

@Composable
internal fun DashboardEditorScreen(
    state: DashboardEditorState,
    previewing: Boolean,
    onPreviewingChange: (Boolean) -> Unit,
    timingMode: InjectionTimingMode,
    presentationCatalog: SensorPresentationCatalog,
    gaugeDialRenderer: GaugeDialRenderer,
    barRenderer: DashboardBarRenderer,
    onNavigateUp: () -> Unit,
    onSave: () -> Unit,
    onReload: () -> Unit,
    onRecover: () -> Unit,
    onSelect: (String?, Boolean) -> Unit,
    onAdd: (DashboardKind, DashboardSource?, IndicatorType?, DashboardSignal?, Int?) -> Unit,
    onAddReadout: (DashboardSource) -> Unit,
    onChange: (DashboardElement) -> Unit,
    onTransformStart: () -> Unit,
    onTransform: (String, DashboardBounds) -> Unit,
    onTransformEnd: () -> Unit,
    onGroup: () -> Unit,
    onArrange: (DashboardArrangement) -> Unit,
    onUngroup: () -> Unit,
    onDuplicate: () -> Unit,
    onDelete: () -> Unit,
    onLayer: (Boolean) -> Unit,
    onMoveLayer: (String, String) -> Unit,
    onUndo: () -> Unit,
    onRedo: () -> Unit,
    onToggleSnap: () -> Unit,
    onToggleGuides: () -> Unit,
    onPreview: (DashboardCondition) -> Unit,
    onFuelAverage: (Int) -> Unit,
    onNew: () -> Unit,
    onReset: () -> Unit,
    onImportIcon: () -> Unit,
) {
    var collapsed by rememberSaveable { mutableStateOf(false) }
    var showBounds by rememberSaveable { mutableStateOf(false) }
    var showAddDialog by rememberSaveable { mutableStateOf(false) }
    var showLayers by rememberSaveable { mutableStateOf(false) }
    var selecting by rememberSaveable { mutableStateOf(false) }
    val layerPanelState = rememberSaveableStateHolder()
    var showProperties by rememberSaveable { mutableStateOf(false) }
    var showArrange by rememberSaveable { mutableStateOf(false) }
    var pending by rememberSaveable { mutableStateOf<DashboardArrangement?>(null) }
    fun closeArrange() {
        pending = null
        showArrange = false
    }
    var showLeaveDialog by rememberSaveable { mutableStateOf(false) }
    var showFuelAverage by rememberSaveable { mutableStateOf(false) }
    var showResetDialog by rememberSaveable { mutableStateOf(false) }
    val selected = state.layout?.elements?.singleOrNull { it.id in state.selection }
    val editing = showProperties && selected != null
    val multi = showLayers && !editing && (selecting || state.selection.size > 1)
    val focus = LocalFocusManager.current
    fun clearSelection() {
        selecting = false
        onSelect(null, false)
    }
    fun closeLayers() {
        selecting = false
        showLayers = false
    }
    var propertyTab by rememberSaveable { mutableStateOf(0) }
    val busy = state.saving || state.importing
    val snackbar = remember { SnackbarHostState() }
    val errorMessage = when {
        state.saveFailed -> stringResource(R.string.dashboard_editor_save_error)
        state.importFailed -> stringResource(R.string.dashboard_editor_import_error)
        else -> null
    }
    LaunchedEffect(errorMessage) {
        if (errorMessage != null) snackbar.showSnackbar(errorMessage)
    }
    val leave = {
        when {
            busy -> Unit
            state.dirty -> showLeaveDialog = true
            else -> onNavigateUp()
        }
    }

    BackHandler(enabled = busy) {}
    BackHandler(enabled = !busy) {
        when {
            showAddDialog || showLeaveDialog || showResetDialog -> Unit
            showArrange -> closeArrange()
            editing -> showProperties = false
            multi -> clearSelection()
            showLayers -> closeLayers()
            previewing -> onPreviewingChange(false)
            else -> leave()
        }
    }

    DashboardEditorFrame(previewing) {
        val layout = state.layout
        when {
            layout != null -> {
                val arranging = showArrange && state.selection.isNotEmpty() && (editing || showLayers)
                val choices = remember(arranging, layout, state.selection) {
                    if (arranging) DashboardArrangement.entries.associateWith { layout.arrange(state.selection, it) }
                        .filterValues { it != layout }
                    else emptyMap()
                }
                val control = DashboardControlPosition()
                DashboardCanvas(
                    layout = choices[pending] ?: layout,
                    presentationCatalog = presentationCatalog,
                    gaugeDialRenderer = gaugeDialRenderer,
                    barRenderer = barRenderer,
                    modifier = Modifier.fillMaxSize(),
                    timingMode = timingMode,
                    preview = state.preview,
                    selection = state.selection,
                    snap = state.snap && !previewing,
                    guides = state.guides,
                    showBounds = showBounds,
                    onSelect = if (previewing || busy || arranging) null else { id ->
                        if (editing) focus.clearFocus()
                        if (id == null) {
                            showProperties = false
                            clearSelection()
                        } else onSelect(id, multi)
                    },
                    onEditElement = if (previewing || busy || editing || showLayers) null else { id ->
                        onSelect(id, false)
                        showProperties = true
                    },
                    protectedControl = control,
                    onTransformStart = onTransformStart,
                    onTransform = if (multi || arranging) null else onTransform,
                    onTransformEnd = onTransformEnd,
                    selectionOverlay = if (arranging) { bounds ->
                        DashboardArrangePanel(
                            bounds = bounds,
                            count = state.selection.size,
                            inGroup = selected?.parentId != null,
                            available = choices.keys,
                            pending = pending,
                            onPreview = { pending = it },
                            onApply = { pending?.let(onArrange); closeArrange() },
                            onClose = ::closeArrange,
                        )
                    } else if (showProperties && selected != null) { bounds ->
                        DashboardProperties(
                            element = selected,
                            bounds = bounds,
                            cardIcon = selected.parentId?.let { parent ->
                                val siblings = layout.elements.filter { it.parentId == parent }
                                if (siblings.count { it.numeric } == 1) siblings.firstOrNull { it.canHighlightIcon } else null
                            },
                            packed = layout.elements.any { it.id == selected.parentId && it.packVisibleChildren == true },
                            tab = propertyTab,
                            onTab = { propertyTab = it },
                            catalog = presentationCatalog,
                            renderer = gaugeDialRenderer,
                            barRenderer = barRenderer,
                            timingMode = timingMode,
                            importing = state.importing,
                            onChange = onChange,
                            onSliding = { if (it) onTransformStart() else onTransformEnd() },
                            onArrange = { focus.clearFocus(); showArrange = true },
                            onClose = { showProperties = false },
                            onUngroup = { showProperties = false; onUngroup() },
                            onDuplicate = onDuplicate,
                            onDelete = { showProperties = false; onDelete() },
                            onLayer = onLayer,
                            onImportIcon = onImportIcon,
                        )
                    } else if (showLayers) { bounds ->
                        layerPanelState.SaveableStateProvider("layers") {
                            DashboardLayersPanel(
                                layout = layout,
                                selection = state.selection,
                                bounds = bounds,
                                preview = state.preview,
                                catalog = presentationCatalog,
                                multi = multi,
                                onSelect = onSelect,
                                onStartMulti = { selecting = true },
                                onClear = ::clearSelection,
                                onClose = ::closeLayers,
                                onEdit = { id ->
                                    onSelect(id, false)
                                    showProperties = true
                                },
                                onMove = onMoveLayer,
                                onArrange = { showArrange = true },
                                onGroup = { selecting = false; onGroup() },
                                onUngroup = onUngroup,
                                onDuplicate = onDuplicate,
                                onDelete = { selecting = false; onDelete() },
                            )
                        }
                    } else null,
                )
                when {
                    editing || showLayers -> Unit
                    previewing -> PreviewControls(state.preview, onPreview, onEdit = { onPreviewingChange(false) })
                    collapsed -> DashboardControls(
                        position = control,
                        onClick = { collapsed = false },
                        label = R.string.dashboard_editor_expand,
                        icon = R.drawable.ic_expand_more,
                    )
                    else -> DashboardEditorToolbar(
                        state = state,
                        onExit = leave,
                        onUndo = onUndo,
                        onRedo = onRedo,
                        onAdd = { showAddDialog = true },
                        onLayers = { showLayers = true },
                        onPreview = { onPreviewingChange(true) },
                        onSave = onSave,
                        onCollapse = { collapsed = true },
                    ) { dismiss ->
                        CanvasOption(
                            stringResource(R.string.dashboard_editor_bounds), "bounds", showBounds,
                        ) { showBounds = !showBounds }
                        CanvasOption(
                            stringResource(if (state.snap) R.string.dashboard_editor_snap_on else R.string.dashboard_editor_snap_off),
                            "snap", state.snap, onToggleSnap,
                        )
                        CanvasOption(
                            stringResource(if (state.guides) R.string.dashboard_editor_guides_on else R.string.dashboard_editor_guides_off),
                            "guides", state.guides, onToggleGuides,
                        )
                        HorizontalDivider()
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.dashboard_fuel_average)) },
                            leadingIcon = { Icon(painterResource(R.drawable.ic_fuel_outline), null, Modifier.size(24.dp)) },
                            onClick = { dismiss(); showFuelAverage = true },
                            modifier = Modifier.testTag("dashboard-editor-fuel-average"),
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.dashboard_editor_empty)) },
                            leadingIcon = { Icon(painterResource(R.drawable.ic_empty), null, Modifier.size(24.dp)) },
                            onClick = { dismiss(); onNew() },
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.dashboard_editor_factory)) },
                            leadingIcon = { Icon(painterResource(R.drawable.ic_reset), null, Modifier.size(24.dp)) },
                            onClick = { dismiss(); showResetDialog = true },
                        )
                    }
                }
            }
            state.loadFailed -> ErrorRecovery(
                modifier = Modifier.align(Alignment.Center),
                onReload = onReload,
                onRecover = { showResetDialog = true },
                invalidLayout = state.invalidLayout,
            )
            else -> CircularProgressIndicator(Modifier.align(Alignment.Center))
        }
        SnackbarHost(
            hostState = snackbar,
            modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 12.dp),
        )
    }

    if (showAddDialog) {
        DashboardElementCatalog(
            catalog = presentationCatalog,
            onDismiss = { showAddDialog = false },
            onAdd = { kind, gauge, indicator, signal, errorBit ->
                showAddDialog = false
                onAdd(kind, gauge, indicator, signal, errorBit)
                if (kind == DashboardKind.Text) {
                    propertyTab = 0
                    showProperties = true
                }
            },
            onAddReadout = { showAddDialog = false; onAddReadout(it) },
        )
    }
    if (showFuelAverage && state.layout != null) {
        AlertDialog(
            onDismissRequest = { showFuelAverage = false },
            title = { Text(stringResource(R.string.dashboard_fuel_average)) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    DashboardLayout.FUEL_AVERAGE_SECONDS.forEach { seconds ->
                        val checked = state.layout.fuelAverageSeconds == seconds
                        DropdownMenuItem(
                            text = {
                                Text(if (seconds == 0) stringResource(R.string.sensors_status_accessibility_off)
                                    else "$seconds ${stringResource(R.string.units_sec)}")
                            },
                            leadingIcon = { RadioButton(selected = checked, onClick = null) },
                            onClick = { showFuelAverage = false; onFuelAverage(seconds) },
                            modifier = Modifier.testTag("dashboard-fuel-average-$seconds").semantics { this.selected = checked },
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showFuelAverage = false }) { Text(stringResource(android.R.string.cancel)) }
            },
        )
    }
    if (showLeaveDialog) {
        AlertDialog(
            modifier = Modifier.testTag("dashboard-editor-unsaved-dialog"),
            onDismissRequest = { showLeaveDialog = false },
            title = { Text(stringResource(R.string.dashboard_editor_unsaved_title)) },
            text = { Text(stringResource(R.string.dashboard_editor_unsaved_message)) },
            confirmButton = {
                TextButton(onClick = { showLeaveDialog = false; onSave() }, enabled = !busy) {
                    Text(stringResource(R.string.save))
                }
            },
            dismissButton = {
                Row {
                    TextButton(onClick = { showLeaveDialog = false; onNavigateUp() }, enabled = !busy) {
                        Text(stringResource(R.string.dashboard_editor_discard))
                    }
                    TextButton(onClick = { showLeaveDialog = false }) {
                        Text(stringResource(android.R.string.cancel))
                    }
                }
            },
        )
    }
    if (showResetDialog) {
        AlertDialog(
            onDismissRequest = { showResetDialog = false },
            title = { Text(stringResource(R.string.dashboard_editor_reset_title)) },
            text = { Text(stringResource(R.string.dashboard_editor_reset_message)) },
            confirmButton = {
                TextButton(onClick = {
                    showResetDialog = false
                    if (state.layout == null) onRecover() else onReset()
                }) { Text(stringResource(R.string.dashboard_editor_reset)) }
            },
            dismissButton = {
                TextButton(onClick = { showResetDialog = false }) {
                    Text(stringResource(android.R.string.cancel))
                }
            },
        )
    }
}

@Composable
private fun DashboardEditorFrame(previewing: Boolean, content: @Composable BoxScope.() -> Unit) {
    BoxWithConstraints(Modifier.fillMaxSize().testTag("dashboard-editor-screen"), contentAlignment = Alignment.Center) {
        val frame = if (previewing || constraints.maxHeight == 0 || constraints.maxWidth == 0) {
            Modifier.fillMaxSize()
        } else {
            Modifier.windowInsetsPadding(WindowInsets.systemBars.union(WindowInsets.displayCutout))
                .aspectRatio(constraints.maxWidth.toFloat() / constraints.maxHeight)
        }
        Box(frame, content = content)
    }
}

@Composable
private fun ErrorRecovery(
    modifier: Modifier,
    onReload: () -> Unit,
    onRecover: () -> Unit,
    invalidLayout: Boolean,
) {
    Column(modifier.padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(R.string.dashboard_editor_load_error))
        Button(onClick = onReload) { Text(stringResource(R.string.dashboard_editor_retry)) }
        if (invalidLayout) TextButton(onClick = onRecover) { Text(stringResource(R.string.dashboard_editor_factory)) }
    }
}

@Composable
private fun CanvasOption(label: String, tag: String, checked: Boolean, onClick: () -> Unit) {
    DropdownMenuItem(
        text = { Text(label) },
        leadingIcon = { Checkbox(checked, onCheckedChange = null) },
        onClick = onClick,
        modifier = Modifier.testTag("dashboard-editor-$tag").semantics { toggleableState = ToggleableState(checked) },
    )
}

@Composable
private fun BoxScope.PreviewControls(
    condition: DashboardCondition,
    onPreview: (DashboardCondition) -> Unit,
    onEdit: () -> Unit,
) {
    val position = dashboardControlPosition()
    var expanded by rememberSaveable { mutableStateOf(false) }
    Box(Modifier.align(AbsoluteAlignment.TopRight).absolutePadding(top = position.top, right = position.right)) {
        Surface(
            onClick = { expanded = true },
            shape = MaterialTheme.shapes.large,
            color = MaterialTheme.colorScheme.secondaryContainer,
            modifier = Modifier.testTag("dashboard-preview-controls"),
        ) {
            Row(
                Modifier.heightIn(min = 40.dp).padding(start = 12.dp, end = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(stringResource(R.string.dashboard_editor_demo), style = MaterialTheme.typography.labelMedium)
                Icon(painterResource(R.drawable.ic_dropdown), stringResource(R.string.dashboard_editor_preview))
            }
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.dashboard_editor_return)) },
                leadingIcon = { Icon(painterResource(R.drawable.ic_edit), null) },
                onClick = onEdit, modifier = Modifier.testTag("dashboard-preview-edit"),
            )
            HorizontalDivider()
            DashboardCondition.entries.forEach { option ->
                DropdownMenuItem(
                    text = { Text(conditionLabel(option)) },
                    leadingIcon = { RadioButton(selected = option == condition, onClick = null) },
                    onClick = { expanded = false; onPreview(option) },
                    modifier = Modifier.testTag("dashboard-preview-${option.name}").semantics { selected = option == condition },
                )
            }
        }
    }
}

@Composable
internal fun dashboardErrorLabel(bit: Int): String =
    stringArrayResource(R.array.errors_ecu_errors_names).getOrNull(bit)
        ?: stringResource(R.string.dashboard_editor_unavailable)

@Composable
internal fun dashboardSignalLabel(signal: DashboardSignal): String = stringResource(when (signal) {
    DashboardSignal.OilPressure -> R.string.dashboard_warning_oil_pressure
    DashboardSignal.Connection -> R.string.dashboard_editor_connection_state
    DashboardSignal.HotCoolant -> R.string.dashboard_warning_hot
    DashboardSignal.Overheat -> R.string.dashboard_warning_overheat
    DashboardSignal.LowVoltage -> R.string.dashboard_warning_low_voltage
    DashboardSignal.CriticalVoltage -> R.string.dashboard_warning_critical_voltage
    DashboardSignal.HotOil -> R.string.dashboard_warning_oil_hot
    DashboardSignal.CriticalOilTemperature -> R.string.dashboard_warning_oil_temp
    DashboardSignal.SpeedThreshold -> R.string.dashboard_speed_threshold
    DashboardSignal.FuelReserve -> R.string.dashboard_warning_fuel_reserve
    DashboardSignal.Knock -> R.string.dashboard_warning_knock
})

@Composable
internal fun elementLabel(element: DashboardElement, catalog: SensorPresentationCatalog): String =
    element.text.ifBlank {
        val source = element.source
        val binding = when {
            source != null -> stringResource(catalog.gauge(source).title)
            element.errorBit != null -> dashboardErrorLabel(element.errorBit)
            element.indicator != null -> stringResource(catalog.indicatorTitle(element.indicator))
            element.systemSignal != null -> dashboardSignalLabel(element.systemSignal)
            element.kind == DashboardKind.Icon && element.customIcon == null -> stringResource(dashboardIconResources(element.icon).second)
            else -> null
        }
        if (binding == null) kindLabel(element.kind) else "${kindLabel(element.kind)} · $binding"
    }

@Composable
internal fun kindLabel(kind: DashboardKind): String = stringResource(when (kind) {
    DashboardKind.Dial -> R.string.dashboard_editor_add_dial
    DashboardKind.Bar -> R.string.dashboard_editor_add_bar
    DashboardKind.Graph -> R.string.dashboard_editor_add_graph
    DashboardKind.Value -> R.string.dashboard_editor_add_value
    DashboardKind.Text -> R.string.dashboard_editor_add_text
    DashboardKind.Caption -> R.string.dashboard_editor_caption
    DashboardKind.Unit -> R.string.dashboard_editor_unit
    DashboardKind.Indicator -> R.string.dashboard_editor_add_indicator
    DashboardKind.Icon -> R.string.dashboard_editor_add_icon
    DashboardKind.Group -> R.string.dashboard_editor_group_name
})

@Composable
internal fun conditionLabel(condition: DashboardCondition): String = when (condition) {
    DashboardCondition.Active -> stringResource(R.string.dashboard_editor_active)
    DashboardCondition.Inactive -> stringResource(R.string.dashboard_editor_inactive)
    DashboardCondition.Unavailable -> stringResource(R.string.dashboard_editor_unavailable)
}
