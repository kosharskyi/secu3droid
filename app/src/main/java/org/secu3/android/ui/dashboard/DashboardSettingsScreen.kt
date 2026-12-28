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
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PlainTooltip
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TooltipAnchorPosition
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.rememberTooltipState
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
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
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
import org.secu3.android.ui.compose.SecuComposeTheme
import org.secu3.android.ui.compose.SecuTopAppBar
import org.secu3.android.ui.compose.clearFocusOnBackgroundTap
import org.secu3.android.ui.compose.clearFocusOnDone
import org.secu3.android.ui.sensors.GaugeDialRenderer
import org.secu3.android.ui.sensors.models.SensorPresentationCatalog
import org.secu3.android.utils.prefs.UserPrefs

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun GalleryTooltip(label: String, content: @Composable (String) -> Unit) {
    TooltipBox(
        positionProvider = TooltipDefaults.rememberTooltipPositionProvider(TooltipAnchorPosition.Below),
        tooltip = { PlainTooltip { Text(label) } },
        state = rememberTooltipState(),
    ) { content(label) }
}

@Composable
internal fun DashboardSettingsScreen(
    state: DashboardSettingsState,
    darkTheme: Boolean?,
    timingMode: InjectionTimingMode,
    presentationCatalog: SensorPresentationCatalog,
    gaugeDialRenderer: GaugeDialRenderer,
    barRenderer: DashboardBarRenderer,
    onDarkThemeChange: (Boolean) -> Unit,
    onShowDialog: (DashboardSettingsDialog?) -> Unit,
    isValidDesignName: (String) -> Boolean,
    onErrorHoldChange: (Int) -> Unit,
    onSavePages: (org.secu3.android.domain.dashboard.DashboardPages) -> Unit,
    onSaveName: (String) -> Unit,
    onSelectDesign: (String) -> Unit,
    onDeleteDesign: (String) -> Unit,
    onOpenEditor: (String) -> Unit,
    onNavigateUp: () -> Unit,
    onImport: () -> Unit,
    onExport: (String, String) -> Unit,
    preview: DashboardLayout?,
    onPreview: (String?) -> Unit,
    onOpenTrip: (() -> Unit)? = null,
) {
    val grid = rememberLazyGridState()
    if (preview != null) {
        BackHandler { onPreview(null) }
        SecuComposeTheme(darkTheme) {
            Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                Box(contentAlignment = Alignment.Center) {
                    DesignThumbnail(preview, presentationCatalog, gaugeDialRenderer, barRenderer, timingMode)
                    FilledTonalIconButton(
                        onClick = { onPreview(null) },
                        modifier = Modifier.align(Alignment.TopEnd).windowInsetsPadding(WindowInsets.safeDrawing)
                            .padding(12.dp).testTag("dashboard-close-preview"),
                    ) {
                        Icon(painterResource(R.drawable.ic_close), stringResource(R.string.close))
                    }
                }
            }
        }
        return
    }
    SecuComposeTheme(darkTheme) {
        val colors = MaterialTheme.colorScheme
        val dark = colors.background.luminance() < .5f
        val gallery = state.gallery
        val density = LocalDensity.current
        val width = with(density) { LocalWindowInfo.current.containerSize.width.toDp() } / density.fontScale.coerceAtLeast(1f)
        val add = { onShowDialog(DashboardSettingsDialog.AddDesign()) }
        val enabled = gallery != null && !state.saving
        Surface(Modifier.fillMaxSize(), color = colors.background) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                SecuTopAppBar(
                    title = stringResource(R.string.start_dashboards),
                    titleMaxLines = if (width < 400.dp) 2 else 1,
                    onNavigateUp = onNavigateUp,
                    actions = {
                        val importModifier = Modifier.testTag("dashboard-import")
                        if (width >= 720.dp) {
                            TextButton(onClick = onImport, enabled = enabled, modifier = importModifier) {
                                Icon(painterResource(R.drawable.ic_download), null, Modifier.size(20.dp))
                                Text(stringResource(R.string.editor_import), Modifier.padding(start = 6.dp))
                            }
                        } else {
                            GalleryTooltip(stringResource(R.string.dashboard_import)) { label ->
                                IconButton(onClick = onImport, enabled = enabled, modifier = importModifier) {
                                    Icon(painterResource(R.drawable.ic_download), label)
                                }
                            }
                        }
                        val createModifier = Modifier.testTag("dashboard-add-design")
                        if (width >= 520.dp) {
                            Button(onClick = add, enabled = enabled, modifier = createModifier) {
                                Icon(painterResource(R.drawable.ic_add), null, Modifier.size(20.dp))
                                Text(stringResource(R.string.dashboard_create_design), Modifier.padding(start = 6.dp))
                            }
                        } else {
                            GalleryTooltip(stringResource(R.string.dashboard_add_design)) { label ->
                                FilledIconButton(onClick = add, enabled = enabled, modifier = createModifier) {
                                    Icon(painterResource(R.drawable.ic_toolbar_add), label)
                                }
                            }
                        }
                        GalleryTooltip(stringResource(R.string.dashboard_settings_title)) { label ->
                            IconButton(
                                onClick = { onShowDialog(DashboardSettingsDialog.General) },
                                enabled = !state.saving, modifier = Modifier.testTag("dashboard-general"),
                            ) {
                                Icon(painterResource(R.drawable.ic_tune), label)
                            }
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
                    val single = gallery.size == 1
                    val columns = when {
                        maxWidth >= 900.dp -> 3
                        maxWidth >= 560.dp -> 2
                        else -> 1
                    }.coerceAtMost(gallery.size.coerceAtLeast(1))
                    val cellWidth = (maxWidth - spacing * (columns + 1)) / columns
                    val sideBySide = single && cellWidth >= 500.dp
                    val stacked = single || cellWidth < 300.dp * density.fontScale.coerceAtLeast(1f)
                    val footer = when {
                        sideBySide -> 0.dp
                        stacked -> 68.dp + 40.dp * density.fontScale
                        else -> 64.dp
                    }
                    val previewHeight = minOf(
                        cellWidth * (if (sideBySide) .61f else 1f) / DashboardLayout.ASPECT_RATIO,
                        (maxHeight - spacing * 2 - footer).coerceAtLeast(88.dp),
                    )
                    val hasReplacement = gallery.any { !it.active && it.layout != null }
                    var previousCount by remember { mutableStateOf(gallery.size) }
                    LaunchedEffect(gallery.size) {
                        val added = gallery.size > previousCount
                        previousCount = gallery.size
                        if (added) grid.animateScrollToItem(gallery.lastIndex)
                    }
                    LazyVerticalGrid(
                        state = grid,
                        columns = GridCells.Fixed(columns),
                        contentPadding = PaddingValues(spacing),
                        verticalArrangement = Arrangement.spacedBy(spacing),
                        horizontalArrangement = Arrangement.spacedBy(spacing),
                        modifier = Modifier.fillMaxSize().testTag("dashboard-gallery"),
                    ) {
                        items(gallery, key = { it.design.id }) { item ->
                            DesignCard(
                                item, previewHeight, single, sideBySide, stacked,
                                canDelete = !item.active || hasReplacement, enabled = !state.saving,
                                onExport = onExport,
                                onPreview = { onPreview(item.design.id) },
                                onSelect = { onSelectDesign(item.design.id) },
                                onEdit = { onOpenEditor(item.design.id) },
                                onShowDialog = onShowDialog,
                            ) {
                                DesignThumbnail(item.layout, presentationCatalog, gaugeDialRenderer, barRenderer, timingMode, previewHeight)
                            }
                        }
                    }
                }
            }
        }
        when (val dialog = state.dialog) {
            is DashboardSettingsDialog.Pages -> DashboardPagesDialog(
                state, dialog.draft, { onShowDialog(DashboardSettingsDialog.Pages(it)) },
                { onShowDialog(DashboardSettingsDialog.General) }, { onSavePages(dialog.draft) },
            )
            DashboardSettingsDialog.General -> GeneralSettingsDialog(
                state, dark, onDarkThemeChange, onShowDialog, onOpenTrip,
            )
            DashboardSettingsDialog.ErrorHold -> ErrorHoldDialog(state, onErrorHoldChange) {
                onShowDialog(DashboardSettingsDialog.General)
            }
            is DashboardSettingsDialog.AddDesign, is DashboardSettingsDialog.RenameDesign -> DesignNameDialog(
                state, isValidDesignName, onSaveName, onShowDialog,
            ) { layout -> DesignThumbnail(layout, presentationCatalog, gaugeDialRenderer, barRenderer, timingMode) }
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
private fun GeneralSettingsDialog(
    state: DashboardSettingsState,
    dark: Boolean,
    onDarkThemeChange: (Boolean) -> Unit,
    onShowDialog: (DashboardSettingsDialog?) -> Unit,
    onOpenTrip: (() -> Unit)?,
) {
    val dismiss = { onShowDialog(null) }
    AlertDialog(
        onDismissRequest = dismiss,
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.dashboard_settings_title), style = MaterialTheme.typography.titleLarge)
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("dashboard-error-hold")
                        .clickable(enabled = state.errorHoldMillis != null) { onShowDialog(DashboardSettingsDialog.ErrorHold) },
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(R.string.dashboard_error_hold))
                        Text(stringResource(R.string.dashboard_all_designs), style = MaterialTheme.typography.bodySmall)
                    }
                    state.errorHoldMillis?.let { Text(errorHoldLabel(it), color = MaterialTheme.colorScheme.primary) }
                }
                val themeAction = stringResource(
                    if (dark) R.string.dashboard_theme_switch_to_light else R.string.dashboard_theme_switch_to_dark,
                )
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("dashboard-theme-toggle-row")
                        .semantics { contentDescription = themeAction }
                        .toggleable(dark, role = Role.Switch, onValueChange = onDarkThemeChange),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(R.string.dashboard_dark_theme))
                        Text(stringResource(R.string.dashboard_session_hint), style = MaterialTheme.typography.bodySmall)
                    }
                    Switch(checked = dark, onCheckedChange = null)
                }
                Text(
                    stringResource(R.string.dashboard_pages),
                    Modifier.fillMaxWidth().testTag("dashboard-pages").clickable(enabled = state.gallery != null) {
                        val readable = state.gallery.orEmpty().filter { it.layout != null }.map { it.design.id }
                        onShowDialog(DashboardSettingsDialog.Pages(state.pages.copy(
                            designIds = state.pages.designIds.filter { it in readable },
                        )))
                    }.padding(vertical = 14.dp),
                )
                if (onOpenTrip != null) {
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("dashboard-trip")
                            .clickable { dismiss(); onOpenTrip() },
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(painterResource(R.drawable.ic_trip), null)
                        Text(stringResource(R.string.trip_title))
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = dismiss, modifier = Modifier.testTag("dashboard-general-close")) {
                Text(stringResource(R.string.close))
            }
        },
    )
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
    barRenderer: DashboardBarRenderer,
    timingMode: InjectionTimingMode,
    galleryHeight: Dp? = null,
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
        DashboardTheme(null) {
            val density = LocalDensity.current
            // Miniatures scale labels with the instrument geometry. Full-screen preview uses the device scale.
            val previewDensity = if (galleryHeight == null) density else Density(density.density, fontScale = 1f)
            CompositionLocalProvider(LocalDensity provides previewDensity) {
                val maxWidth = galleryHeight?.times(DashboardLayout.ASPECT_RATIO) ?: Dp.Infinity
                Box(
                    Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surfaceContainerLowest),
                    contentAlignment = Alignment.Center,
                ) {
                    DashboardCanvas(
                        layout, presentationCatalog, gaugeDialRenderer, barRenderer,
                        Modifier.widthIn(max = maxWidth).fillMaxSize().clearAndSetSemantics { },
                        preview = DashboardCondition.Inactive, timingMode = timingMode,
                    )
                }
            }
        }
    }
}

@Composable
private fun DesignCard(
    item: DashboardDesignPreview,
    previewHeight: Dp,
    single: Boolean,
    sideBySide: Boolean,
    stacked: Boolean,
    onPreview: () -> Unit,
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
    val thumbnail: @Composable (Modifier) -> Unit = { modifier ->
        val label = stringResource(R.string.dashboard_view_design, name)
        Box(
            modifier.height(previewHeight).testTag("dashboard-thumbnail-${design.id}")
                .semantics { contentDescription = label; selected = item.active }
                .clickable(enabled = enabled && available, role = Role.Button, onClick = onPreview),
            contentAlignment = Alignment.Center,
        ) {
            preview()
        }
    }
    val title: @Composable (Modifier) -> Unit = { modifier ->
        Column(modifier.padding(vertical = 4.dp)) {
            Text(
                name, style = if (single) MaterialTheme.typography.titleLarge else MaterialTheme.typography.titleMedium,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            if (item.active) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Icon(painterResource(R.drawable.ic_check_circle), null, Modifier.size(16.dp), tint = colors.primary)
                    Text(stringResource(R.string.dashboard_active_design), style = MaterialTheme.typography.labelMedium,
                        color = colors.primary)
                }
            }
        }
    }
    val actions: @Composable () -> Unit = {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (!item.active) {
                FilledTonalButton(
                    onClick = onSelect, enabled = enabled && available,
                    contentPadding = PaddingValues(horizontal = 12.dp),
                    modifier = Modifier.weight(1f, fill = false).testTag("dashboard-select-design-${design.id}"),
                ) { Text(stringResource(R.string.dashboard_activate_design)) }
            }
            val edit = Modifier.testTag("dashboard-open-editor-${design.id}")
            if (single) {
                FilledTonalButton(onClick = onEdit, enabled = enabled, modifier = edit.weight(1f, fill = false)) {
                    Icon(painterResource(R.drawable.ic_edit), null, Modifier.size(20.dp))
                    Text(stringResource(R.string.dashboard_editor_edit), Modifier.padding(start = 6.dp))
                }
            } else {
                IconButton(onClick = onEdit, enabled = enabled, modifier = edit) {
                    Icon(painterResource(R.drawable.ic_edit), stringResource(R.string.dashboard_edit_design, name))
                }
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
    val details: @Composable (Modifier) -> Unit = { modifier ->
        if (stacked) {
            Column(
                modifier.padding(horizontal = if (sideBySide) 20.dp else 12.dp, vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(if (sideBySide) 16.dp else 0.dp),
            ) {
                title(Modifier.fillMaxWidth())
                actions()
            }
        } else {
            Row(modifier.heightIn(min = 64.dp).padding(start = 12.dp, end = 4.dp),
                verticalAlignment = Alignment.CenterVertically) {
                title(Modifier.weight(1f))
                Box(Modifier.widthIn(max = 224.dp)) { actions() }
            }
        }
    }
    Surface(
        shape = MaterialTheme.shapes.large, color = colors.surface,
        border = if (!single && item.active) BorderStroke(2.dp, colors.primary) else BorderStroke(1.dp, colors.outlineVariant),
    ) {
        if (sideBySide) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                thumbnail(Modifier.weight(.61f))
                details(Modifier.weight(.39f))
            }
        } else {
            Column {
                thumbnail(Modifier.fillMaxWidth())
                details(Modifier.fillMaxWidth())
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
internal fun dashboardDesignName(design: DashboardDesign): String =
    design.name ?: stringResource(R.string.dashboard_default_design)

@Composable
internal fun DashboardTransferDialog(model: DashboardTransferViewModel, timingMode: InjectionTimingMode) {
    val preview by model.preview.collectAsStateWithLifecycle()
    val busy by model.busy.collectAsStateWithLifecycle()
    val design = preview
    if (design != null) {
        SecuComposeTheme {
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
                    DesignThumbnail(layout, model.catalog, model.renderer, model.barRenderer, timingMode)
                }
            }
        }
    } else if (busy) {
        Dialog(onDismissRequest = {}) {
            Surface(shape = MaterialTheme.shapes.large) { CircularProgressIndicator(Modifier.padding(24.dp)) }
        }
    }
}
