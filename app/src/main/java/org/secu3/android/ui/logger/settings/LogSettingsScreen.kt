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
package org.secu3.android.ui.logger.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import org.secu3.android.R
import org.secu3.android.ui.compose.ChoiceDialog
import org.secu3.android.ui.compose.SettingsResetButton
import org.secu3.android.ui.compose.SecuTopAppBar
import org.secu3.android.ui.compose.SettingsActionRow
import org.secu3.android.ui.compose.SettingsSection
import org.secu3.android.ui.compose.SettingsToggleRow

@Composable
internal fun LogSettingsScreen(
    state: LogSettingsUiState?,
    showDelimiter: Boolean,
    onNavigateUp: () -> Unit,
    onToggle: (Int, Boolean) -> Unit,
    onOpenDelimiter: () -> Unit,
    onSelectDelimiter: (String) -> Unit,
    onDismissDelimiter: () -> Unit,
    onChooseFolder: () -> Unit,
    onResetFolder: () -> Unit,
    onReset: () -> Unit = {},
) {
    Scaffold(topBar = {
        SecuTopAppBar(
            title = stringResource(R.string.log_settings_title),
            titleMaxLines = Int.MAX_VALUE,
            onNavigateUp = onNavigateUp,
            showStatus = false,
            actions = {
                if (state != null) SettingsResetButton(stringResource(R.string.log_settings_title), onReset)
            },
        )
    }) { contentPadding ->
        if (state == null) {
            Box(Modifier.fillMaxSize().padding(contentPadding), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
            return@Scaffold
        }

        val delimiterValues = stringArrayResource(R.array.csv_delimiters_values)
        val delimiterLabels = stringArrayResource(R.array.csv_delimiters)
        val delimiterIndex = delimiterValues.indexOf(state.csvDelimiter).takeIf { it >= 0 } ?: 1
        Column(
            Modifier.fillMaxSize().padding(contentPadding).verticalScroll(rememberScrollState())
                .wrapContentWidth().widthIn(max = 720.dp)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            SettingsSection {
                SettingsToggleRow(
                    title = stringResource(R.string.pref_show_log_controls_title),
                    summary = stringResource(R.string.pref_show_log_controls_summary),
                    checked = state.showLogControls,
                    testTag = "settings-toggle-${R.string.pref_show_log_controls_key}",
                ) { onToggle(R.string.pref_show_log_controls_key, it) }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                SettingsToggleRow(
                    title = stringResource(R.string.pref_auto_logging_title),
                    summary = stringResource(R.string.pref_auto_logging_summary),
                    checked = state.autoLogging,
                    testTag = "settings-toggle-${R.string.pref_auto_logging_key}",
                ) { onToggle(R.string.pref_auto_logging_key, it) }
            }
            SettingsSection(title = stringResource(R.string.log_format_title)) {
                Column(Modifier.selectableGroup()) {
                    for (binary in listOf(false, true)) {
                        if (binary) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        val selected = state.writeBinaryLog == binary
                        Row(
                            Modifier.fillMaxWidth().heightIn(min = 56.dp)
                                .selectable(selected = selected, role = Role.RadioButton) {
                                    if (!selected) onToggle(R.string.pref_write_binary_log_key, binary)
                                }
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            RadioButton(selected = selected, onClick = null)
                            Text(stringResource(if (binary) R.string.log_format_s3l else R.string.log_format_csv))
                        }
                    }
                }
            }
            Text(
                stringResource(R.string.log_format_summary),
                modifier = Modifier.padding(horizontal = 14.dp),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            SettingsSection(title = stringResource(R.string.log_csv_settings_title)) {
                Box(Modifier.alpha(if (state.writeBinaryLog) 0.38f else 1f)) {
                    SettingsToggleRow(
                        title = stringResource(R.string.pref_log_csv_write_title),
                        checked = state.writeCsvHeader,
                        enabled = !state.writeBinaryLog,
                        testTag = "settings-toggle-${R.string.pref_log_csv_write_title_key}",
                    ) { onToggle(R.string.pref_log_csv_write_title_key, it) }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                SettingsActionRow(
                    title = stringResource(R.string.pref_log_csv_delimiter_title),
                    summary = delimiterLabels[delimiterIndex],
                    onClick = onOpenDelimiter,
                    enabled = !state.writeBinaryLog,
                )
            }
            SettingsSection {
                SettingsActionRow(
                    title = stringResource(R.string.pref_log_export_directory_title),
                    summary = state.exportFolder,
                    onClick = onChooseFolder,
                    testTag = "settings-export-folder",
                    enabled = !state.savingFolder,
                )
                if (state.folderUnavailable) {
                    Text(
                        stringResource(R.string.log_folder_unavailable),
                        modifier = Modifier.padding(start = 14.dp, end = 14.dp, bottom = 12.dp),
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                if (state.customFolder) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    SettingsActionRow(
                        title = stringResource(R.string.log_folder_reset),
                        summary = stringResource(R.string.pref_log_export_directory_default),
                        onClick = onResetFolder,
                        enabled = !state.savingFolder,
                        testTag = "settings-export-reset",
                    )
                }
            }
        }
        if (showDelimiter && state.writeBinaryLog) {
            LaunchedEffect(Unit) { onDismissDelimiter() }
        } else if (showDelimiter) {
            ChoiceDialog(
                title = {
                    Text(
                        text = stringResource(R.string.pref_log_csv_delimiter_title),
                        modifier = Modifier.fillMaxWidth(),
                        style = MaterialTheme.typography.headlineSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        textAlign = TextAlign.Center,
                    )
                },
                selected = state.csvDelimiter,
                choices = delimiterValues.toList(),
                label = { value -> delimiterLabels[delimiterValues.indexOf(value)] },
                onSelect = onSelectDelimiter,
                onDismiss = onDismissDelimiter,
                confirmButton = { Button(onClick = onDismissDelimiter) { Text(stringResource(android.R.string.ok)) } },
                shape = RoundedCornerShape(24.dp),
                containerColor = MaterialTheme.colorScheme.surface,
            )
        }
    }
}
