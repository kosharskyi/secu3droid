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

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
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
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import org.secu3.android.R
import org.secu3.android.domain.dashboard.DashboardDesign
import org.secu3.android.ui.compose.ChoiceDialog
import org.secu3.android.ui.compose.SecuTopAppBar
import org.secu3.android.ui.compose.SettingsActionRow
import org.secu3.android.ui.compose.SettingsSection

@Composable
internal fun DashboardSettingsScreen(
    state: DashboardSettingsState,
    darkTheme: Boolean?,
    onDarkThemeChange: (Boolean) -> Unit,
    onShowDialog: (DashboardSettingsDialog?) -> Unit,
    isValidDesignName: (String) -> Boolean,
    onCreateDesign: (String) -> Unit,
    onSelectDesign: (String) -> Unit,
    onDeleteDesign: (String) -> Unit,
    onOpenEditor: (String) -> Unit,
    onNavigateUp: () -> Unit,
) {
    DashboardTheme(darkTheme = darkTheme) {
        val colors = MaterialTheme.colorScheme
        val dark = colors.background.luminance() < .5f
        Surface(Modifier.fillMaxSize(), color = colors.background) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                SecuTopAppBar(
                    title = stringResource(R.string.dashboard_settings_title),
                    onNavigateUp = onNavigateUp,
                )
                Column(
                    Modifier.weight(1f)
                        .windowInsetsPadding(
                            WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom),
                        )
                        .widthIn(max = 640.dp)
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    SettingsSection {
                        SettingsActionRow(
                            title = stringResource(
                                if (dark) R.string.dashboard_theme_switch_to_light
                                else R.string.dashboard_theme_switch_to_dark,
                            ),
                            onClick = { onDarkThemeChange(!dark) },
                            testTag = "dashboard-theme-toggle",
                            value = {
                                Icon(
                                    if (dark) Icons.Filled.LightMode else Icons.Filled.DarkMode,
                                    contentDescription = null,
                                    tint = colors.onSurfaceVariant,
                                )
                            },
                        )
                    }
                    val catalog = state.catalog
                    if (state.loadFailed) DashboardSettingsStorageError()
                    if (catalog == null && !state.loadFailed) {
                        CircularProgressIndicator(Modifier.align(Alignment.CenterHorizontally))
                    }
                    if (catalog != null) {
                        SettingsSection {
                            SettingsActionRow(
                                title = stringResource(R.string.dashboard_active_design),
                                summary = dashboardDesignName(catalog.activeDesign),
                                onClick = { onShowDialog(DashboardSettingsDialog.SelectDesign) },
                                testTag = "dashboard-active-design",
                            )
                        }
                        SettingsSection(title = stringResource(R.string.dashboard_designs_title)) {
                            for (design in catalog.designs) {
                                val name = dashboardDesignName(design)
                                ListItem(
                                    trailingContent = {
                                        Row {
                                            if (catalog.designs.size > 1) {
                                                IconButton(
                                                    onClick = { onShowDialog(DashboardSettingsDialog.DeleteDesign(design)) },
                                                    modifier = Modifier.testTag("dashboard-delete-design-${design.id}"),
                                                ) {
                                                    Icon(
                                                        Icons.Filled.Delete,
                                                        contentDescription = stringResource(R.string.dashboard_delete_design, name),
                                                    )
                                                }
                                            }
                                            IconButton(
                                                onClick = { onOpenEditor(design.id) },
                                                modifier = Modifier.testTag("dashboard-open-editor-${design.id}"),
                                            ) {
                                                Icon(
                                                    Icons.Filled.Edit,
                                                    contentDescription = stringResource(R.string.dashboard_edit_design, name),
                                                )
                                            }
                                        }
                                    },
                                    colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                                ) { Text(name) }
                            }
                            OutlinedButton(
                                onClick = { onShowDialog(DashboardSettingsDialog.AddDesign) },
                                modifier = Modifier.fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 8.dp)
                                    .testTag("dashboard-add-design"),
                            ) {
                                Icon(
                                    Icons.Filled.Add,
                                    contentDescription = null,
                                    modifier = Modifier.padding(end = 8.dp),
                                )
                                Text(stringResource(R.string.dashboard_add_design))
                            }
                        }
                    }
                }
            }
        }
        when (val dialog = state.dialog) {
            DashboardSettingsDialog.AddDesign -> AddDesignDialog(
                saving = state.saving,
                saveFailed = state.saveFailed,
                isValidDesignName = isValidDesignName,
                onCreate = onCreateDesign,
                onDismiss = { onShowDialog(null) },
            )
            DashboardSettingsDialog.SelectDesign -> state.catalog?.let { catalog ->
                ChoiceDialog(
                    title = {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(stringResource(R.string.dashboard_active_design))
                            if (state.saveFailed) DashboardSettingsStorageError()
                        }
                    },
                    selected = catalog.activeDesign,
                    choices = catalog.designs,
                    label = { dashboardDesignName(it) },
                    onSelect = { onSelectDesign(it.id) },
                    onDismiss = { onShowDialog(null) },
                    confirmButton = {
                        TextButton(onClick = { onShowDialog(null) }, enabled = !state.saving) {
                            Text(stringResource(R.string.close))
                        }
                    },
                    optionTestTag = { "dashboard-select-design-${it.id}" },
                )
            }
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
private fun AddDesignDialog(
    saving: Boolean,
    saveFailed: Boolean,
    isValidDesignName: (String) -> Boolean,
    onCreate: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var name by rememberSaveable { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.dashboard_add_design)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(stringResource(R.string.dashboard_design_name)) },
                    singleLine = true,
                    enabled = !saving,
                    modifier = Modifier.fillMaxWidth().testTag("dashboard-design-name"),
                )
                if (saveFailed) DashboardSettingsStorageError()
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !saving) { Text(stringResource(R.string.close)) }
        },
        confirmButton = {
            TextButton(
                onClick = { onCreate(name) },
                enabled = !saving && isValidDesignName(name),
                modifier = Modifier.testTag("dashboard-create-design"),
            ) { Text(stringResource(R.string.dashboard_create_design)) }
        },
    )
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
            Text(stringResource(R.string.dashboard_confirm_delete_design, dashboardDesignName(design)))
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
