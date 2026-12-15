/*
 *    SecuDroid  - An open source, free manager for SECU-3 engine control unit
 *    Copyright (C) 2026 Vitalii O. Kosharskyi. Ukraine, Kyiv
 *
 *    This program is free software: you can redistribute it and/or modify
 *    it under the terms of the GNU General Public License as published by
 *    the Free Software Foundation, either version 3 of the License, or
 *    (at your option) any later version.
 */
package org.secu3.android.ui.dashboard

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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.testTag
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
import org.secu3.android.R
import org.secu3.android.domain.dashboard.DashboardCondition
import org.secu3.android.domain.dashboard.DashboardDesign
import org.secu3.android.domain.dashboard.DashboardDesignPreview
import org.secu3.android.domain.dashboard.DashboardDesignSource
import org.secu3.android.domain.dashboard.DashboardLayout
import org.secu3.android.models.InjectionTimingMode
import org.secu3.android.ui.compose.SecuTopAppBar
import org.secu3.android.ui.sensors.GaugeDialRenderer
import org.secu3.android.ui.sensors.models.SensorPresentationCatalog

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
    onSaveName: (String) -> Unit,
    onSelectDesign: (String) -> Unit,
    onDeleteDesign: (String) -> Unit,
    onOpenEditor: (String) -> Unit,
    onNavigateUp: () -> Unit,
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
                        if (gallery != null && !addTile) {
                            val label = stringResource(R.string.dashboard_add_design)
                            if (windowWidth < 760.dp) {
                                IconButton(onClick = add, enabled = !state.saving, modifier = Modifier.testTag("dashboard-add-design")) {
                                    Icon(Icons.Filled.Add, label)
                                }
                            } else {
                                FilledTonalButton(onClick = add, enabled = !state.saving, modifier = Modifier.testTag("dashboard-add-design")) {
                                    Icon(Icons.Filled.Add, null, Modifier.size(20.dp))
                                    Text(label, Modifier.padding(start = 6.dp))
                                }
                            }
                        }
                        IconButton(
                            onClick = { onDarkThemeChange(!dark) },
                            modifier = Modifier.testTag("dashboard-theme-toggle-row"),
                        ) {
                            Icon(
                                if (dark) Icons.Filled.LightMode else Icons.Filled.DarkMode,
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
                                item, previewHeight, canDelete = !item.active || hasReplacement, enabled = !state.saving,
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
                                            Icons.Filled.Add, null, tint = colors.onPrimaryContainer,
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
            is DashboardSettingsDialog.AddDesign, is DashboardSettingsDialog.RenameDesign -> DesignNameDialog(
                state, isValidDesignName, onSaveName, onShowDialog,
            )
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
                if (layout == null) Icons.Filled.WarningAmber else Icons.Filled.GridView,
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
                            if (item.active) Icon(Icons.Filled.CheckCircle, null, Modifier.size(16.dp), tint = colors.primary)
                            Text(
                                stringResource(if (item.active) R.string.dashboard_active_design else R.string.dashboard_activate_design),
                                style = MaterialTheme.typography.labelMedium, color = colors.primary,
                            )
                        }
                    }
                }
                FilledTonalIconButton(onClick = onEdit, enabled = enabled,
                    modifier = Modifier.testTag("dashboard-open-editor-${design.id}")) {
                    Icon(Icons.Filled.Edit, stringResource(R.string.dashboard_edit_design, name))
                }
                Box {
                    IconButton(onClick = { menu = true }, enabled = enabled,
                        modifier = Modifier.testTag("dashboard-design-menu-${design.id}")) {
                        Icon(Icons.Filled.MoreVert, stringResource(R.string.dashboard_design_actions, name))
                    }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.dashboard_editor_duplicate)) },
                            leadingIcon = { Icon(Icons.Filled.ContentCopy, null) },
                            enabled = available,
                            onClick = {
                                menu = false
                                onShowDialog(DashboardSettingsDialog.AddDesign(DashboardDesignSource.Copy(design.id)))
                            },
                            modifier = Modifier.testTag("dashboard-duplicate-design-${design.id}"),
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.dashboard_rename_design)) },
                            leadingIcon = { Icon(Icons.Filled.Edit, null) },
                            onClick = { menu = false; onShowDialog(DashboardSettingsDialog.RenameDesign(design)) },
                            modifier = Modifier.testTag("dashboard-rename-design-${design.id}"),
                        )
                        if (canDelete) DropdownMenuItem(
                            text = { Text(stringResource(R.string.delete), color = colors.error) },
                            leadingIcon = { Icon(Icons.Filled.Delete, null, tint = colors.error) },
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
) {
    val rename = (state.dialog as? DashboardSettingsDialog.RenameDesign)?.design
    val source = (state.dialog as? DashboardSettingsDialog.AddDesign)?.source
    val gallery = state.gallery.orEmpty()
    val original = gallery.find { it.design.id == (source as? DashboardDesignSource.Copy)?.id }
    val initialName = when {
        rename != null -> dashboardDesignName(rename)
        original != null -> stringResource(R.string.dashboard_copy_name, dashboardDesignName(original.design))
        else -> ""
    }
    var name by rememberSaveable { mutableStateOf(initialName) }
    Dialog(
        onDismissRequest = { onShowDialog(null) },
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        BoxWithConstraints(
            Modifier.imePadding().padding(horizontal = 16.dp, vertical = 4.dp).widthIn(max = 420.dp),
        ) {
            val typing = maxHeight < 150.dp && WindowInsets.ime.getBottom(LocalDensity.current) > 0
            Surface(shape = MaterialTheme.shapes.extraLarge, color = MaterialTheme.colorScheme.surfaceContainerHigh) {
                Column(
                    Modifier.verticalScroll(rememberScrollState())
                        .padding(horizontal = 20.dp, vertical = if (typing) 4.dp else 16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    if (!typing) {
                        Text(
                            stringResource(if (rename == null) R.string.dashboard_add_design else R.string.dashboard_rename_design),
                            style = MaterialTheme.typography.titleLarge,
                        )
                    }
                    OutlinedTextField(
                        value = name, onValueChange = { name = it },
                        label = { Text(stringResource(R.string.dashboard_design_name)) },
                        singleLine = true, enabled = !state.saving,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                        modifier = Modifier.fillMaxWidth().testTag("dashboard-design-name"),
                    )
                    if (!typing) {
                        if (source != null) {
                            DesignSourcePicker(source, initialName, gallery, state.saving) {
                                onShowDialog(DashboardSettingsDialog.AddDesign(it))
                            }
                        }
                        if (state.saveFailed) DashboardSettingsStorageError()
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                            TextButton(onClick = { onShowDialog(null) }, enabled = !state.saving) {
                                Text(stringResource(android.R.string.cancel))
                            }
                            TextButton(
                                onClick = { onSave(name) },
                                enabled = !state.saving && isValidDesignName(name) && (rename == null || name.trim() != initialName),
                                modifier = Modifier.testTag("dashboard-create-design"),
                            ) { Text(stringResource(if (rename == null) R.string.dashboard_create_design else R.string.save)) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DesignSourcePicker(
    source: DashboardDesignSource,
    copyName: String,
    gallery: List<DashboardDesignPreview>,
    saving: Boolean,
    onSelect: (DashboardDesignSource) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    Text(stringResource(R.string.dashboard_design_source), style = MaterialTheme.typography.labelLarge)
    Box {
        OutlinedButton(
            onClick = { expanded = true }, enabled = !saving,
            modifier = Modifier.fillMaxWidth().testTag("dashboard-design-source"),
        ) {
            Text(
                when (source) {
                    DashboardDesignSource.Factory -> stringResource(R.string.dashboard_editor_factory)
                    DashboardDesignSource.Empty -> stringResource(R.string.dashboard_design_empty)
                    is DashboardDesignSource.Copy -> copyName
                },
                Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            Icon(Icons.Filled.ArrowDropDown, null)
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            @Composable
            fun option(value: DashboardDesignSource, title: String, tag: String) {
                DropdownMenuItem(
                    text = { Text(title, maxLines = 2, overflow = TextOverflow.Ellipsis) },
                    onClick = { expanded = false; onSelect(value) },
                    modifier = Modifier.testTag("dashboard-design-source-$tag"),
                )
            }
            option(DashboardDesignSource.Factory, stringResource(R.string.dashboard_editor_factory), "factory")
            option(DashboardDesignSource.Empty, stringResource(R.string.dashboard_design_empty), "empty")
            for (item in gallery) {
                if (item.layout == null) continue
                option(
                    DashboardDesignSource.Copy(item.design.id),
                    stringResource(R.string.dashboard_copy_name, dashboardDesignName(item.design)), item.design.id,
                )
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
