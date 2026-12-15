package org.secu3.android.ui.dashboard

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.absolutePadding
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.RadioButton
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Alignment
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import org.secu3.android.R
import org.secu3.android.domain.dashboard.DashboardBounds
import org.secu3.android.domain.dashboard.DashboardCondition
import org.secu3.android.domain.dashboard.DashboardElement
import org.secu3.android.domain.dashboard.DashboardKind
import org.secu3.android.domain.dashboard.DashboardLayout
import org.secu3.android.domain.dashboard.DashboardSignal
import org.secu3.android.models.InjectionTimingMode
import org.secu3.android.ui.sensors.GaugeDialRenderer
import org.secu3.android.ui.sensors.models.SensorPresentationCatalog

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun DashboardEditorScreen(
    state: DashboardEditorState,
    timingMode: InjectionTimingMode,
    presentationCatalog: SensorPresentationCatalog,
    gaugeDialRenderer: GaugeDialRenderer,
    onNavigateUp: () -> Unit,
    onSave: () -> Unit,
    onReload: () -> Unit,
    onRecover: () -> Unit,
    onSelect: (String?, Boolean) -> Unit,
    onAdd: (DashboardKind) -> Unit,
    onAddReadout: () -> Unit,
    onChange: (DashboardElement) -> Unit,
    onTransformStart: () -> Unit,
    onTransform: (String, DashboardBounds) -> Unit,
    onTransformEnd: () -> Unit,
    onGroup: () -> Unit,
    onUngroup: () -> Unit,
    onDuplicate: () -> Unit,
    onDelete: () -> Unit,
    onLayer: (Boolean) -> Unit,
    onUndo: () -> Unit,
    onRedo: () -> Unit,
    onToggleSnap: () -> Unit,
    onToggleGuides: () -> Unit,
    onPreview: (DashboardCondition) -> Unit,
    onNew: () -> Unit,
    onReset: () -> Unit,
    onImportIcon: () -> Unit,
) {
    var collapsed by rememberSaveable { mutableStateOf(false) }
    var previewing by rememberSaveable { mutableStateOf(false) }
    var showBounds by rememberSaveable { mutableStateOf(false) }
    var showAddDialog by rememberSaveable { mutableStateOf(false) }
    var showLayersDialog by rememberSaveable { mutableStateOf(false) }
    var showProperties by rememberSaveable { mutableStateOf(false) }
    var showLeaveDialog by rememberSaveable { mutableStateOf(false) }
    var showResetDialog by rememberSaveable { mutableStateOf(false) }
    val selected = state.layout?.elements?.singleOrNull { it.id in state.selection }
    val editing = showProperties && selected != null
    val focus = LocalFocusManager.current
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
            showAddDialog || showLayersDialog ||
                showLeaveDialog || showResetDialog -> Unit
            editing -> showProperties = false
            previewing -> previewing = false
            else -> leave()
        }
    }

    Box(Modifier.fillMaxSize().testTag("dashboard-editor-screen")) {
        val layout = state.layout
        when {
            layout != null -> {
                DashboardCanvas(
                    layout = layout,
                    presentationCatalog = presentationCatalog,
                    gaugeDialRenderer = gaugeDialRenderer,
                    modifier = Modifier.fillMaxSize(),
                    timingMode = timingMode,
                    preview = state.preview,
                    selection = state.selection,
                    snap = state.snap && !previewing,
                    guides = state.guides,
                    showBounds = showBounds,
                    onSelect = if (previewing || busy) null else { id ->
                        if (editing) focus.clearFocus()
                        if (id == null) showProperties = false
                        onSelect(id, false)
                    },
                    onEditElement = if (previewing || busy || editing) null else { id ->
                        onSelect(id, false)
                        showProperties = true
                    },
                    protectControls = true,
                    onTransformStart = onTransformStart,
                    onTransform = onTransform,
                    onTransformEnd = onTransformEnd,
                    selectionOverlay = if (showProperties && selected != null) { bounds ->
                        DashboardProperties(
                            element = selected,
                            bounds = bounds,
                            packed = layout.elements.any { it.id == selected.parentId && it.packVisibleChildren == true },
                            tab = propertyTab,
                            onTab = { propertyTab = it },
                            catalog = presentationCatalog,
                            renderer = gaugeDialRenderer,
                            timingMode = timingMode,
                            importing = state.importing,
                            onChange = onChange,
                            onSliding = { if (it) onTransformStart() else onTransformEnd() },
                            onClose = { showProperties = false },
                            onUngroup = { showProperties = false; onUngroup() },
                            onDuplicate = onDuplicate,
                            onDelete = { showProperties = false; onDelete() },
                            onLayer = onLayer,
                            onImportIcon = onImportIcon,
                        )
                    } else null,
                )
                when {
                    editing -> Unit
                    previewing -> PreviewControls(state.preview, onPreview, onEdit = { previewing = false })
                    collapsed -> DashboardControls(
                        onClick = { collapsed = false },
                        label = R.string.dashboard_editor_expand,
                        icon = Icons.Filled.ExpandMore,
                    )
                    else -> DashboardEditorToolbar(
                        state = state,
                        onExit = leave,
                        onUndo = onUndo,
                        onRedo = onRedo,
                        onAdd = { showAddDialog = true },
                        onLayers = { showLayersDialog = true },
                        onPreview = { previewing = true },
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
                            text = { Text(stringResource(R.string.dashboard_editor_empty)) },
                            onClick = { dismiss(); onNew() },
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.dashboard_editor_factory)) },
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
        AddElementDialog(
            onDismiss = { showAddDialog = false },
            onAdd = { kind -> showAddDialog = false; onAdd(kind) },
            onAddReadout = { showAddDialog = false; onAddReadout() },
        )
    }
    if (showLayersDialog && state.layout != null) {
        LayersDialog(
            layout = state.layout,
            selection = state.selection,
            preview = state.preview,
            catalog = presentationCatalog,
            onDismiss = { showLayersDialog = false },
            onSelect = { id, multiple -> onSelect(id, multiple) },
            onEdit = { id ->
                onSelect(id, false)
                showLayersDialog = false
                showProperties = true
            },
            onLayer = onLayer,
            onGroup = { onGroup(); showLayersDialog = false },
            onUngroup = { onUngroup(); showLayersDialog = false },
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
private fun AddElementDialog(
    onDismiss: () -> Unit,
    onAdd: (DashboardKind) -> Unit,
    onAddReadout: () -> Unit,
) {
    EditorDialog(stringResource(R.string.dashboard_editor_add), onDismiss) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            DashboardKind.entries.filter { it != DashboardKind.Group }.forEach { kind ->
                OutlinedButton(
                    onClick = { onAdd(kind) },
                    modifier = Modifier.fillMaxWidth().testTag("dashboard-add-${kind.name}"),
                ) { Text(kindLabel(kind)) }
            }
            OutlinedButton(
                onClick = onAddReadout,
                modifier = Modifier.fillMaxWidth().testTag("dashboard-add-readout"),
            ) { Text(stringResource(R.string.dashboard_editor_add_readout)) }
        }
    }
}

@Composable
private fun LayersDialog(
    layout: DashboardLayout,
    selection: Set<String>,
    preview: DashboardCondition,
    catalog: SensorPresentationCatalog,
    onDismiss: () -> Unit,
    onSelect: (String?, Boolean) -> Unit,
    onEdit: (String) -> Unit,
    onLayer: (Boolean) -> Unit,
    onGroup: () -> Unit,
    onUngroup: () -> Unit,
) {
    val selected = layout.elements.filter { it.id in selection }
    EditorDialog(stringResource(R.string.dashboard_editor_layers), onDismiss) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedButton(
                    onClick = onGroup,
                    enabled = selected.size > 1 && selected.all { it.parentId == null && it.kind != DashboardKind.Group },
                    modifier = Modifier.weight(1f),
                ) { Text(stringResource(R.string.dashboard_editor_group)) }
                OutlinedButton(
                    onClick = onUngroup,
                    enabled = selected.any { it.kind == DashboardKind.Group },
                    modifier = Modifier.weight(1f),
                ) { Text(stringResource(R.string.dashboard_editor_ungroup)) }
            }
            val children = layout.elements.groupBy { it.parentId }
            val selectedPackedChild = selected.singleOrNull()?.takeIf { child ->
                child.parentId?.let { parentId ->
                    layout.elements.any { it.id == parentId && it.packVisibleChildren == true }
                } == true
            }
            if (selectedPackedChild != null) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedButton(
                        onClick = { onLayer(false) },
                        modifier = Modifier.weight(1f).testTag("dashboard-layer-earlier"),
                    ) { Text(stringResource(R.string.dashboard_editor_earlier)) }
                    OutlinedButton(
                        onClick = { onLayer(true) },
                        modifier = Modifier.weight(1f).testTag("dashboard-layer-later"),
                    ) { Text(stringResource(R.string.dashboard_editor_later)) }
                }
            }
            Column(
                Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                children[null].orEmpty().asReversed().flatMap { root ->
                    val childLayers = children[root.id].orEmpty()
                    listOf(root) + if (root.packVisibleChildren == true) childLayers else childLayers.asReversed()
                }.forEach { element ->
                    val chosen = element.id in selection
                    Surface(
                        modifier = Modifier.fillMaxWidth().testTag("dashboard-layer-${element.id}")
                            .combinedClickable(
                                onClick = { onSelect(element.id, false) },
                                onLongClick = { onSelect(element.id, true) },
                            ),
                        color = if (chosen) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceVariant,
                        shape = MaterialTheme.shapes.small,
                    ) {
                        Row(
                            Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Checkbox(
                                checked = chosen,
                                onCheckedChange = { onSelect(element.id, true) },
                            )
                            Text(
                                elementLabel(element, catalog),
                                modifier = Modifier.weight(1f),
                                maxLines = 1,
                            )
                            if (!element.isVisible(preview)) {
                                Text(stringResource(R.string.dashboard_editor_hidden))
                            }
                            TextButton(onClick = { onEdit(element.id) }) {
                                androidx.compose.material3.Icon(
                                    Icons.Filled.Tune,
                                    contentDescription = stringResource(R.string.dashboard_editor_edit),
                                )
                            }
                        }
                    }
                }
            }
        }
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
                Icon(Icons.Filled.ArrowDropDown, stringResource(R.string.dashboard_editor_preview))
            }
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.dashboard_editor_return)) },
                leadingIcon = { Icon(Icons.Filled.Edit, null) },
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
private fun EditorDialog(
    title: String,
    onDismiss: () -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    val height = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.height.toDp() }
    val maxHeight = (height - 40.dp).coerceAtLeast(120.dp)
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            Modifier.widthIn(max = 640.dp).fillMaxWidth().heightIn(max = maxHeight)
                .padding(horizontal = 16.dp, vertical = 8.dp),
            shape = MaterialTheme.shapes.extraLarge,
            tonalElevation = 6.dp,
        ) {
            Column(Modifier.fillMaxWidth().padding(16.dp)) {
                Text(title, style = MaterialTheme.typography.titleLarge)
                HorizontalDivider(Modifier.padding(vertical = 8.dp))
                Column(
                    Modifier.fillMaxWidth().weight(1f, fill = false).verticalScroll(rememberScrollState()),
                ) {
                    content()
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = onDismiss) { Text(stringResource(R.string.close)) }
                }
            }
        }
    }
}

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
    DashboardSignal.Knock -> R.string.dashboard_warning_knock
})

@Composable
internal fun elementLabel(element: DashboardElement, catalog: SensorPresentationCatalog): String =
    element.text.ifBlank {
        val binding = when {
            element.gauge != null -> stringResource(catalog.gauge(element.gauge).title)
            element.indicator != null -> stringResource(catalog.indicatorTitle(element.indicator))
            element.systemSignal != null -> dashboardSignalLabel(element.systemSignal)
            else -> null
        }
        if (binding == null) kindLabel(element.kind) else "${kindLabel(element.kind)} · $binding"
    }

@Composable
private fun kindLabel(kind: DashboardKind): String = stringResource(when (kind) {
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
