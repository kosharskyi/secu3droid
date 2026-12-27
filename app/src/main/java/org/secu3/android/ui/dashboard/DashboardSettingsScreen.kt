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

import android.graphics.BitmapFactory
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.secu3.android.R
import org.secu3.android.domain.dashboard.DashboardCondition
import org.secu3.android.domain.dashboard.DashboardDesign
import org.secu3.android.domain.dashboard.DashboardDesignArchive
import org.secu3.android.domain.dashboard.DashboardDesignPreview
import org.secu3.android.domain.dashboard.DashboardDesignSource
import org.secu3.android.domain.dashboard.DashboardLayout
import org.secu3.android.domain.dashboard.DashboardTemplate
import org.secu3.android.models.InjectionTimingMode
import org.secu3.android.ui.compose.SecuTopAppBar
import org.secu3.android.ui.compose.clearFocusOnBackgroundTap
import org.secu3.android.ui.compose.clearFocusOnDone
import org.secu3.android.ui.sensors.GaugeDialRenderer
import org.secu3.android.ui.sensors.models.SensorPresentationCatalog
import org.secu3.android.utils.prefs.UserPrefs

@Composable
internal fun DashboardSettingsScreen(
    state: DashboardSettingsState,
    darkTheme: Boolean?,
    timingMode: InjectionTimingMode,
    presentationCatalog: SensorPresentationCatalog,
    gaugeDialRenderer: GaugeDialRenderer,
    onDarkThemeChange: (Boolean) -> Unit,
    onShowDialog: (DashboardSettingsDialog?) -> Unit,
    isValidDesignName: (String) -> Boolean,
    onErrorHoldChange: (Int) -> Unit,
    onSaveName: (String) -> Unit,
    onSelectDesign: (String) -> Unit,
    onDeleteDesign: (String) -> Unit,
    onOpenEditor: (String) -> Unit,
    onNavigateUp: () -> Unit,
    onImport: () -> Unit,
    onExport: (String, String) -> Unit,
    onOpenTrip: (() -> Unit)? = null,
) {
    DashboardTheme(darkTheme = darkTheme) {
        val colors = MaterialTheme.colorScheme
        val dark = colors.background.luminance() < .5f
        val gallery = state.gallery
        val windowWidth = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.width.toDp() }
        val columns = when {
            windowWidth >= 900.dp -> 3
            windowWidth >= 500.dp -> 2
            else -> 1
        }.coerceAtMost((gallery?.size ?: 0) + 1)
        val addTile = gallery != null && gallery.size < columns
        val add = { onShowDialog(DashboardSettingsDialog.AddDesign()) }
        Surface(Modifier.fillMaxSize(), color = colors.background) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                SecuTopAppBar(
                    title = stringResource(
                        if (windowWidth < 560.dp) R.string.dashboard_designs_title else R.string.dashboard_settings_title,
                    ),
                    onNavigateUp = onNavigateUp,
                    actions = {
                        if (onOpenTrip != null) {
                            IconButton(onClick = onOpenTrip, modifier = Modifier.testTag("dashboard-trip")) {
                                Icon(painterResource(R.drawable.ic_trip), stringResource(R.string.trip_title))
                            }
                        }
                        if (gallery != null && !addTile) {
                            val label = stringResource(R.string.dashboard_add_design)
                            if (windowWidth < 760.dp) {
                                IconButton(onClick = add, enabled = !state.saving, modifier = Modifier.testTag("dashboard-add-design")) {
                                    Icon(painterResource(R.drawable.ic_toolbar_add), label)
                                }
                            } else {
                                FilledTonalButton(onClick = add, enabled = !state.saving, modifier = Modifier.testTag("dashboard-add-design")) {
                                    Icon(painterResource(R.drawable.ic_add), null, Modifier.size(20.dp))
                                    Text(label, Modifier.padding(start = 6.dp))
                                }
                            }
                        }
                        IconButton(
                            onClick = { onDarkThemeChange(!dark) },
                            modifier = Modifier.testTag("dashboard-theme-toggle-row"),
                        ) {
                            Icon(
                                painterResource(if (dark) R.drawable.ic_light_mode else R.drawable.ic_dark_mode),
                                stringResource(if (dark) R.string.dashboard_theme_switch_to_light else R.string.dashboard_theme_switch_to_dark),
                            )
                        }
                    },
                )
                if (state.loadFailed || (state.saveFailed && state.dialog == null)) DashboardSettingsStorageError()
                if (gallery == null) {
                    if (!state.loadFailed) CircularProgressIndicator(Modifier.padding(24.dp))
                } else BoxWithConstraints(
                    Modifier.weight(1f).windowInsetsPadding(
                        WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom),
                    ).widthIn(max = 1240.dp).fillMaxWidth(),
                ) {
                    val spacing = if (maxHeight < 320.dp) 10.dp else 16.dp
                    val cellWidth = (maxWidth - spacing * (columns + 1)) / columns
                    val previewHeight = minOf(
                        cellWidth / DashboardLayout.ASPECT_RATIO,
                        (maxHeight - spacing * 2 - 64.dp).coerceAtLeast(100.dp),
                    )
                    val hasReplacement = gallery.any { !it.active && it.layout != null }
                    val grid = rememberLazyGridState()
                    var previousCount by remember { mutableStateOf(gallery.size) }
                    LaunchedEffect(gallery.size) {
                        val added = gallery.size > previousCount
                        previousCount = gallery.size
                        if (added) grid.animateScrollToItem(gallery.size + 1)
                    }
                    LazyVerticalGrid(
                        state = grid,
                        columns = GridCells.Fixed(columns),
                        contentPadding = PaddingValues(spacing),
                        verticalArrangement = Arrangement.spacedBy(spacing),
                        horizontalArrangement = Arrangement.spacedBy(spacing),
                        modifier = Modifier.fillMaxSize().testTag("dashboard-gallery"),
                    ) {
                        item(key = "error-hold", span = { GridItemSpan(maxLineSpan) }) {
                            Surface(
                                onClick = { onShowDialog(DashboardSettingsDialog.ErrorHold) },
                                enabled = !state.saving && state.errorHoldMillis != null,
                                shape = MaterialTheme.shapes.medium, color = colors.surfaceContainer,
                                modifier = Modifier.testTag("dashboard-error-hold"),
                            ) {
                                Row(
                                    Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(horizontal = 16.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                ) {
                                    Text(stringResource(R.string.dashboard_error_hold), Modifier.weight(1f))
                                    state.errorHoldMillis?.let { Text(errorHoldLabel(it), color = colors.primary) }
                                }
                            }
                        }
                        item(key = "import", span = { GridItemSpan(maxLineSpan) }) {
                            FilledTonalButton(
                                onClick = onImport, enabled = !state.saving,
                                modifier = Modifier.testTag("dashboard-import"),
                            ) { Text(stringResource(R.string.dashboard_import)) }
                        }
                        items(gallery, key = { it.design.id }) { item ->
                            DesignCard(
                                item, previewHeight, canDelete = !item.active || hasReplacement, enabled = !state.saving,
                                onExport = onExport,
                                onSelect = { onSelectDesign(item.design.id) },
                                onEdit = { onOpenEditor(item.design.id) },
                                onShowDialog = onShowDialog,
                            ) {
                                DesignThumbnail(item.layout, presentationCatalog, gaugeDialRenderer, timingMode)
                            }
                        }
                        if (addTile) item(key = "add") {
                            Surface(
                                onClick = add,
                                enabled = !state.saving, shape = MaterialTheme.shapes.large,
                                color = colors.surface, border = BorderStroke(1.dp, colors.outlineVariant),
                                modifier = Modifier.testTag("dashboard-add-design"),
                            ) {
                                Box(
                                    Modifier.fillMaxWidth().height(previewHeight + 64.dp),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                        Icon(
                                            painterResource(R.drawable.ic_add), null, tint = colors.onPrimaryContainer,
                                            modifier = Modifier.background(colors.primaryContainer, MaterialTheme.shapes.extraLarge)
                                                .padding(12.dp).size(26.dp),
                                        )
                                        Text(
                                            stringResource(R.string.dashboard_add_design),
                                            Modifier.padding(top = 10.dp), style = MaterialTheme.typography.titleMedium,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        when (val dialog = state.dialog) {
            DashboardSettingsDialog.ErrorHold -> ErrorHoldDialog(state, onErrorHoldChange) { onShowDialog(null) }
            is DashboardSettingsDialog.AddDesign, is DashboardSettingsDialog.RenameDesign -> DesignNameDialog(
                state, isValidDesignName, onSaveName, onShowDialog,
            ) { layout -> DesignThumbnail(layout, presentationCatalog, gaugeDialRenderer, timingMode) }
            is DashboardSettingsDialog.DeleteDesign -> DeleteDesignDialog(
                design = dialog.design,
                saving = state.saving,
                saveFailed = state.saveFailed,
                onConfirm = { onDeleteDesign(dialog.design.id) },
                onDismiss = { onShowDialog(null) },
            )
            null -> Unit
        }
    }
}

@Composable
private fun errorHoldLabel(millis: Int) = "${millis / 1000} ${stringResource(R.string.units_sec)}"

@Composable
private fun ErrorHoldDialog(state: DashboardSettingsState, onSelect: (Int) -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(stringResource(R.string.dashboard_error_hold), style = MaterialTheme.typography.titleLarge)
                Text(stringResource(R.string.dashboard_error_hold_hint), Modifier.padding(vertical = 12.dp))
                if (state.saveFailed || state.errorHoldMillis == null) DashboardSettingsStorageError()
                Column(Modifier.selectableGroup()) {
                    for (millis in UserPrefs.DASHBOARD_ERROR_HOLDS) {
                        val selected = millis == state.errorHoldMillis
                        val enabled = !state.saving && state.errorHoldMillis != null
                        Row(
                            Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("dashboard-error-hold-$millis")
                                .selectable(selected, enabled = enabled, role = Role.RadioButton) { onSelect(millis) },
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            RadioButton(selected, onClick = null, enabled = enabled)
                            Text(errorHoldLabel(millis))
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss, enabled = !state.saving) { Text(stringResource(android.R.string.cancel)) }
        },
    )
}

@Composable
private fun DesignThumbnail(
    layout: DashboardLayout?,
    presentationCatalog: SensorPresentationCatalog,
    gaugeDialRenderer: GaugeDialRenderer,
    timingMode: InjectionTimingMode,
) {
    val colors = MaterialTheme.colorScheme
    if (layout == null || layout.elements.isEmpty()) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(
                painterResource(if (layout == null) R.drawable.ic_warning else R.drawable.ic_grid),
                contentDescription = null,
                tint = if (layout == null) colors.error else colors.onSurfaceVariant,
            )
            Text(
                stringResource(if (layout == null) R.string.dashboard_editor_load_error else R.string.dashboard_design_empty),
                modifier = Modifier.padding(8.dp), textAlign = TextAlign.Center, style = MaterialTheme.typography.bodyMedium,
            )
        }
    } else {
        DashboardCanvas(
            layout, presentationCatalog, gaugeDialRenderer,
            Modifier.fillMaxSize().clearAndSetSemantics { },
            preview = DashboardCondition.Inactive, timingMode = timingMode,
        )
    }
}

@Composable
private fun DesignCard(
    item: DashboardDesignPreview,
    previewHeight: Dp,
    canDelete: Boolean,
    enabled: Boolean,
    onSelect: () -> Unit,
    onExport: (String, String) -> Unit,
    onEdit: () -> Unit,
    onShowDialog: (DashboardSettingsDialog) -> Unit,
    preview: @Composable () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val design = item.design
    val name = dashboardDesignName(design)
    val available = item.layout != null
    var menu by remember { mutableStateOf(false) }
    Surface(
        shape = MaterialTheme.shapes.large,
        color = colors.surface,
        border = if (item.active) BorderStroke(2.dp, colors.primary) else BorderStroke(1.dp, colors.outlineVariant),
    ) {
        Column(
            Modifier.testTag("dashboard-select-design-${design.id}")
                .selectable(item.active, enabled = enabled && available, role = Role.RadioButton) {
                    if (!item.active) onSelect()
                },
        ) {
            Box(
                Modifier.fillMaxWidth().height(previewHeight)
                    .background(colors.surfaceContainerLowest).testTag("dashboard-thumbnail-${design.id}"),
                contentAlignment = Alignment.Center,
            ) {
                Box(Modifier.widthIn(max = previewHeight * 2.35f).fillMaxSize(), contentAlignment = Alignment.Center) {
                    preview()
                }
            }
            Row(
                Modifier.fillMaxWidth().heightIn(min = 64.dp).padding(start = 14.dp, end = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f).padding(vertical = 6.dp)) {
                    Text(name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (item.active || available) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            if (item.active) Icon(painterResource(R.drawable.ic_check_circle), null, Modifier.size(16.dp), tint = colors.primary)
                            Text(
                                stringResource(if (item.active) R.string.dashboard_active_design else R.string.dashboard_activate_design),
                                style = MaterialTheme.typography.labelMedium, color = colors.primary,
                            )
                        }
                    }
                }
                FilledTonalIconButton(onClick = onEdit, enabled = enabled,
                    modifier = Modifier.testTag("dashboard-open-editor-${design.id}")) {
                    Icon(painterResource(R.drawable.ic_edit), stringResource(R.string.dashboard_edit_design, name))
                }
                Box {
                    IconButton(onClick = { menu = true }, enabled = enabled,
                        modifier = Modifier.testTag("dashboard-design-menu-${design.id}")) {
                        Icon(painterResource(R.drawable.ic_more), stringResource(R.string.dashboard_design_actions, name))
                    }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.dashboard_editor_duplicate)) },
                            leadingIcon = { Icon(painterResource(R.drawable.ic_copy), null) },
                            enabled = available,
                            onClick = {
                                menu = false
                                onShowDialog(DashboardSettingsDialog.AddDesign(DashboardDesignSource.Copy(design.id)))
                            },
                            modifier = Modifier.testTag("dashboard-duplicate-design-${design.id}"),
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.dashboard_rename_design)) },
                            leadingIcon = { Icon(painterResource(R.drawable.ic_edit), null) },
                            onClick = { menu = false; onShowDialog(DashboardSettingsDialog.RenameDesign(design)) },
                            modifier = Modifier.testTag("dashboard-rename-design-${design.id}"),
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.dashboard_export)) },
                            leadingIcon = { Icon(painterResource(R.drawable.ic_export), null) },
                            enabled = available,
                            onClick = { menu = false; onExport(design.id, name) },
                            modifier = Modifier.testTag("dashboard-export-${design.id}"),
                        )
                        if (canDelete) DropdownMenuItem(
                            text = { Text(stringResource(R.string.delete), color = colors.error) },
                            leadingIcon = { Icon(painterResource(R.drawable.ic_delete), null, tint = colors.error) },
                            onClick = { menu = false; onShowDialog(DashboardSettingsDialog.DeleteDesign(design)) },
                            modifier = Modifier.testTag("dashboard-delete-design-${design.id}"),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DesignNameDialog(
    state: DashboardSettingsState,
    isValidDesignName: (String) -> Boolean,
    onSave: (String) -> Unit,
    onShowDialog: (DashboardSettingsDialog?) -> Unit,
    imported: DashboardDesignArchive.Design? = null,
    thumbnail: @Composable (DashboardLayout) -> Unit,
) {
    val rename = (state.dialog as? DashboardSettingsDialog.RenameDesign)?.design
    val source = (state.dialog as? DashboardSettingsDialog.AddDesign)?.source
    val gallery = remember(state.gallery) { state.gallery.orEmpty().filter { it.layout != null } }
    val original = gallery.find { it.design.id == (source as? DashboardDesignSource.Copy)?.id }
    val initialName = when {
        imported != null -> imported.name
        rename != null -> dashboardDesignName(rename)
        original != null -> stringResource(R.string.dashboard_copy_name, dashboardDesignName(original.design))
        else -> ""
    }
    var name by rememberSaveable { mutableStateOf(initialName) }
    val grid = rememberLazyGridState(if (original == null) 0 else DashboardTemplate.entries.size + 1 + gallery.indexOf(original))
    Dialog(
        onDismissRequest = { onShowDialog(null) },
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        val focus = LocalFocusManager.current
        BoxWithConstraints(
            Modifier.clearFocusOnBackgroundTap().windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(horizontal = 10.dp, vertical = 4.dp).widthIn(max = if (source == null) 420.dp else 1000.dp),
        ) {
            val typing = maxHeight < 150.dp && WindowInsets.ime.getBottom(LocalDensity.current) > 0
            val compact = source != null && maxHeight < 400.dp
            val iconActions = typing && maxWidth < 480.dp
            val inline = typing || source != null && maxWidth >= 380.dp
            val canSave = !state.saving && isValidDesignName(name) && (rename == null || name.trim() != initialName)
            val saveLabel = when {
                imported != null -> R.string.dashboard_import
                rename == null -> R.string.dashboard_create_design
                else -> R.string.save
            }
            val actions: @Composable () -> Unit = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (iconActions) {
                        IconButton(onClick = { onShowDialog(null) }, enabled = !state.saving) {
                            Icon(painterResource(R.drawable.ic_close), stringResource(android.R.string.cancel))
                        }
                        IconButton(
                            onClick = { onSave(name) }, enabled = canSave,
                            modifier = Modifier.testTag("dashboard-create-design"),
                        ) {
                            Icon(painterResource(R.drawable.ic_done), stringResource(saveLabel))
                        }
                    } else {
                        TextButton(onClick = { onShowDialog(null) }, enabled = !state.saving) {
                            Text(stringResource(android.R.string.cancel))
                        }
                        Button(
                            onClick = { onSave(name) },
                            enabled = canSave,
                            modifier = Modifier.testTag("dashboard-create-design"),
                        ) { Text(stringResource(saveLabel)) }
                    }
                }
            }
            Surface(shape = MaterialTheme.shapes.extraLarge, color = MaterialTheme.colorScheme.surfaceContainerHigh) {
                Column(
                    Modifier.then(if (source == null) Modifier.verticalScroll(rememberScrollState()) else Modifier)
                        .padding(horizontal = if (compact) 12.dp else 20.dp, vertical = if (typing) 2.dp else if (compact) 8.dp else 16.dp),
                    verticalArrangement = Arrangement.spacedBy(if (compact) 6.dp else 10.dp),
                ) {
                    if (!typing && !compact) {
                        Text(
                            stringResource(when {
                                imported != null -> R.string.dashboard_import
                                rename == null -> R.string.dashboard_add_design
                                else -> R.string.dashboard_rename_design
                            }),
                            style = MaterialTheme.typography.titleLarge,
                        )
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = name,
                            onValueChange = { if (imported == null || it.length <= DashboardDesignArchive.MAX_NAME) name = it },
                            label = { Text(stringResource(R.string.dashboard_design_name)) },
                            singleLine = true, enabled = !state.saving,
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                            keyboardActions = clearFocusOnDone(),
                            modifier = Modifier.weight(1f).testTag("dashboard-design-name"),
                        )
                        if (inline) actions()
                    }
                    if (!typing) {
                        if (imported != null) {
                            Box(Modifier.fillMaxWidth().aspectRatio(DashboardLayout.ASPECT_RATIO), contentAlignment = Alignment.Center) {
                                thumbnail(imported.layout)
                            }
                        }
                        if (state.saveFailed) DashboardSettingsStorageError()
                        if (source != null) {
                            DesignSourcePicker(
                                source, gallery, grid, state.saving, compact, Modifier.weight(1f),
                                onSelect = { focus.clearFocus(); onShowDialog(DashboardSettingsDialog.AddDesign(it)) },
                                thumbnail = thumbnail,
                            )
                        }
                        if (!inline) Box(Modifier.align(Alignment.End)) { actions() }
                    }
                }
            }
        }
    }
}

@Composable
private fun DesignSourcePicker(
    source: DashboardDesignSource,
    gallery: List<DashboardDesignPreview>,
    grid: LazyGridState,
    saving: Boolean,
    compact: Boolean,
    modifier: Modifier,
    onSelect: (DashboardDesignSource) -> Unit,
    thumbnail: @Composable (DashboardLayout) -> Unit,
) {
    val gap = if (compact) 8.dp else 14.dp
    LazyVerticalGrid(
        columns = GridCells.Adaptive(if (compact) 330.dp else 248.dp),
        state = grid, modifier = modifier.fillMaxWidth().testTag("dashboard-design-source"),
        verticalArrangement = Arrangement.spacedBy(gap), horizontalArrangement = Arrangement.spacedBy(gap),
        contentPadding = PaddingValues(vertical = 4.dp),
    ) {
        items(DashboardTemplate.entries, key = { it.name }) { template ->
            val (title, description) = when (template) {
                DashboardTemplate.Classic -> R.string.template_classic to R.string.template_classic_description
                DashboardTemplate.Digital -> R.string.template_digital to R.string.template_digital_description
                DashboardTemplate.Sport -> R.string.template_sport to R.string.template_sport_description
                DashboardTemplate.Travel -> R.string.template_travel to R.string.template_travel_description
                DashboardTemplate.Monitoring -> R.string.template_monitoring to R.string.template_monitoring_description
                DashboardTemplate.Empty -> R.string.dashboard_design_empty to R.string.template_empty_description
            }
            val layout = remember(template) { template.layout() }
            SourceCard(
                stringResource(title), stringResource(description), template.name, source == template, !saving,
                compact, onClick = { onSelect(template) },
            ) {
                if (template == DashboardTemplate.Empty) Icon(painterResource(R.drawable.ic_empty), null)
                else thumbnail(layout)
            }
        }
        if (gallery.isNotEmpty()) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Text(stringResource(R.string.template_copy), style = MaterialTheme.typography.titleMedium)
            }
            items(gallery, key = { it.design.id }) { item ->
                val copy = DashboardDesignSource.Copy(item.design.id)
                SourceCard(
                    dashboardDesignName(item.design), null, item.design.id, source == copy, !saving,
                    compact, onClick = { onSelect(copy) },
                ) { thumbnail(requireNotNull(item.layout)) }
            }
        }
    }
}

@Composable
private fun SourceCard(
    title: String, description: String?, tag: String, selected: Boolean, enabled: Boolean,
    compact: Boolean, onClick: () -> Unit, preview: @Composable () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        shape = MaterialTheme.shapes.large,
        color = if (selected) colors.secondaryContainer else colors.surface,
        border = if (selected) BorderStroke(2.dp, colors.primary) else BorderStroke(1.dp, colors.outlineVariant),
    ) {
        val selectable = Modifier.testTag("dashboard-design-source-$tag")
            .selectable(selected, enabled = enabled, role = Role.RadioButton, onClick = onClick)
        val image: @Composable (Modifier) -> Unit = { modifier ->
            Box(
                modifier.aspectRatio(if (compact) 2.15f else DashboardLayout.ASPECT_RATIO)
                    .background(colors.surfaceContainerLowest).clearAndSetSemantics { },
                contentAlignment = Alignment.Center,
            ) { preview() }
        }
        val details: @Composable () -> Unit = {
            Column(Modifier.padding(horizontal = 12.dp, vertical = if (compact) 5.dp else 10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium,
                        maxLines = if (compact) 2 else 1, overflow = TextOverflow.Ellipsis)
                    if (selected) Icon(painterResource(R.drawable.ic_check_circle), null, Modifier.size(20.dp), tint = colors.primary)
                }
                if (description != null) Text(description, style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant)
            }
        }
        if (compact) {
            Row(selectable, verticalAlignment = Alignment.CenterVertically) {
                image(Modifier.fillMaxWidth(.45f))
                details()
            }
        } else {
            Column(selectable) {
                image(Modifier.fillMaxWidth())
                details()
            }
        }
    }
}

@Composable
private fun DeleteDesignDialog(
    design: DashboardDesign,
    saving: Boolean,
    saveFailed: Boolean,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(stringResource(R.string.dashboard_confirm_delete_design, dashboardDesignName(design)),
                maxLines = 3, overflow = TextOverflow.Ellipsis)
        },
        text = if (saveFailed) ({ DashboardSettingsStorageError() }) else null,
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !saving) { Text(stringResource(android.R.string.cancel)) }
        },
        confirmButton = {
            TextButton(
                onClick = onConfirm,
                enabled = !saving,
                modifier = Modifier.testTag("dashboard-confirm-delete-design"),
                colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
            ) { Text(stringResource(R.string.delete)) }
        },
    )
}

@Composable
private fun DashboardSettingsStorageError() {
    Text(
        stringResource(R.string.preferences_storage_error),
        color = MaterialTheme.colorScheme.error,
        style = MaterialTheme.typography.bodyMedium,
    )
}

@Composable
private fun dashboardDesignName(design: DashboardDesign): String =
    design.name ?: stringResource(R.string.dashboard_default_design)

@Composable
internal fun DashboardTransferDialog(model: DashboardTransferViewModel, timingMode: InjectionTimingMode) {
    val preview by model.preview.collectAsStateWithLifecycle()
    val busy by model.busy.collectAsStateWithLifecycle()
    val design = preview
    if (design != null) {
        DashboardTheme(darkTheme = null) {
            DesignNameDialog(
                state = DashboardSettingsState(saving = busy),
                isValidDesignName = model::validName,
                onSave = model::confirm,
                onShowDialog = { model.dismiss() },
                imported = design,
            ) { layout ->
                // Bound total preview memory and share one bitmap across every layer using the same icon.
                val icons by produceState<Map<String, ImageBitmap>>(emptyMap(), design) {
                    value = withContext(Dispatchers.Default) {
                        val pixelBudget = 4_194_304 / design.icons.size.coerceAtLeast(1)
                        design.icons.mapValues { (_, bytes) ->
                            val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
                            options.inJustDecodeBounds = false
                            options.inSampleSize = 1
                            while (options.outWidth * options.outHeight / options.inSampleSize / options.inSampleSize > pixelBudget) {
                                options.inSampleSize *= 2
                            }
                            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options).asImageBitmap()
                        }
                    }
                }
                CompositionLocalProvider(LocalDashboardPreviewIcons provides icons) {
                    DesignThumbnail(layout, model.catalog, model.renderer, timingMode)
                }
            }
        }
    } else if (busy) {
        Dialog(onDismissRequest = {}) {
            Surface(shape = MaterialTheme.shapes.large) { CircularProgressIndicator(Modifier.padding(24.dp)) }
        }
    }
}
