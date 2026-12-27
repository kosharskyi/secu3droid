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
package org.secu3.android.ui.firmwareeditor

import android.content.ActivityNotFoundException
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavBackStackEntry
import org.secu3.android.R
import org.secu3.android.domain.firmware.FirmwareExportFormat
import org.secu3.android.ui.MainActivity
import org.secu3.android.ui.compose.SecuTopAppBar
import org.secu3.android.ui.firmwaretools.FirmwareFormatDialog

@Composable
internal fun firmwareEditorViewModel(entry: NavBackStackEntry, activity: MainActivity): FirmwareEditorViewModel =
    viewModel(
        viewModelStoreOwner = entry,
        factory = activity.defaultViewModelProviderFactory,
        extras = entry.defaultViewModelCreationExtras,
    )

@Composable
internal fun FirmwareEditorRoute(
    vm: FirmwareEditorViewModel, onParameters: () -> Unit, onIoRemapping: () -> Unit, onBack: () -> Unit,
) {
    val revision by vm.document.collectAsStateWithLifecycle()
    val step by vm.step.collectAsStateWithLifecycle()
    val document = revision
    if (document == null || !document.image.details.editable) {
        LifecycleResumeEffect(Unit) { onBack(); onPauseOrDispose {} }
        return
    }
    val ready = step === EditorStep.Ready
    BackHandler(enabled = !ready) {}
    FirmwareDocumentDialogs(vm, step)
    Scaffold(topBar = {
        SecuTopAppBar(title = stringResource(R.string.firmware_editor), onNavigateUp = onBack.takeIf { ready })
    }) { padding ->
        BoxWithConstraints(
            Modifier.fillMaxSize().padding(padding).windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal)),
            contentAlignment = Alignment.TopCenter,
        ) {
            val wide = maxWidth >= 720.dp * LocalDensity.current.fontScale.coerceAtLeast(1f)
            val file = document.image.details
            val summary: @Composable () -> Unit = {
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(file.name, style = MaterialTheme.typography.titleMedium)
                        Text(stringResource(R.string.firmware_version, checkNotNull(file.version)))
                        if (file.tag.isNotBlank()) Text(file.tag, style = MaterialTheme.typography.bodyMedium)
                        if (document.modified) Text(stringResource(R.string.dashboard_editor_unsaved_title), color = MaterialTheme.colorScheme.primary)
                    }
                }
            }
            val actions: @Composable () -> Unit = {
                OutlinedCard(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = onParameters, enabled = ready, modifier = Modifier.fillMaxWidth(),
                        ) {
                            Icon(painterResource(R.drawable.ic_edit), null, Modifier.size(20.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(stringResource(R.string.editor_reserve))
                        }
                        OutlinedButton(
                            onClick = { vm.importParameters(document) }, enabled = ready, modifier = Modifier.fillMaxWidth(),
                        ) {
                            Icon(painterResource(R.drawable.ic_folder), null, Modifier.size(20.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(stringResource(R.string.editor_import_parameters))
                        }
                        OutlinedButton(
                            onClick = onIoRemapping, enabled = ready, modifier = Modifier.fillMaxWidth(),
                        ) {
                            Icon(painterResource(R.drawable.ic_swap_horiz), null, Modifier.size(20.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(stringResource(R.string.editor_io_remapping))
                        }
                    }
                }
            }
            Column(
                Modifier.widthIn(max = if (wide) 1080.dp else 560.dp).fillMaxWidth()
                    .verticalScroll(rememberScrollState()).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                if (step === EditorStep.Working) LinearProgressIndicator(Modifier.fillMaxWidth())
                if (wide) {
                    Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        Column(Modifier.weight(0.45f)) { summary() }
                        Column(Modifier.weight(0.55f)) { actions() }
                    }
                } else {
                    summary()
                    actions()
                }
            }
        }
    }
}

@Composable
internal fun FirmwareDocumentDialogs(vm: FirmwareEditorViewModel, step: EditorStep, onSuccess: () -> Unit = {}) {
    val result = { uri: android.net.Uri? -> vm.pickerResult(uri, onSuccess = onSuccess) }
    val source = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument(), result)
    val destination = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream"), result)
    LifecycleResumeEffect(step) {
        if (step is EditorStep.Picker && vm.beginPicker(step)) {
            try {
                when (step) {
                    is EditorStep.Open, is EditorStep.Import -> source.launch(arrayOf("*/*"))
                    is EditorStep.Save -> destination.launch(step.name)
                }
            } catch (_: ActivityNotFoundException) {
                vm.pickerResult(null, launchFailed = true)
            } catch (_: SecurityException) {
                vm.pickerResult(null, launchFailed = true)
            }
        }
        onPauseOrDispose {}
    }
    val cancel = { vm.dismiss(step) }
    when (step) {
        is EditorStep.CopyWarning -> AlertDialog(
            onDismissRequest = cancel,
            title = { Text(stringResource(R.string.firmware_incompatible)) },
            text = { Text(stringResource(R.string.firmware_copy_only), Modifier.verticalScroll(rememberScrollState())) },
            confirmButton = {
                TextButton(onClick = { vm.confirmCopy(step, onSuccess) }) { Text(stringResource(R.string.firmware_open_copy)) }
            },
            dismissButton = { TextButton(onClick = cancel) { Text(stringResource(android.R.string.cancel)) } },
        )
        is EditorStep.ImportWarning -> AlertDialog(
            onDismissRequest = cancel,
            title = { Text(stringResource(R.string.editor_import_parameters)) },
            text = { Text(stringResource(R.string.editor_import_crc), Modifier.verticalScroll(rememberScrollState())) },
            confirmButton = { TextButton(onClick = { vm.confirmImport(step) }) { Text(stringResource(R.string.editor_import)) } },
            dismissButton = { TextButton(onClick = cancel) { Text(stringResource(android.R.string.cancel)) } },
        )
        is EditorStep.Error -> AlertDialog(
            onDismissRequest = cancel,
            text = { Text(stringResource(step.message)) },
            confirmButton = { TextButton(onClick = cancel) { Text(stringResource(android.R.string.ok)) } },
        )
        is EditorStep.Confirm -> AlertDialog(
            onDismissRequest = cancel,
            title = { Text(stringResource(if (step.revision.modified) R.string.dashboard_editor_unsaved_title else R.string.editor_dump_title)) },
            text = {
                Text(
                    if (step.revision.modified) stringResource(R.string.editor_unsaved, step.revision.image.details.name)
                    else stringResource(R.string.editor_dump_warning),
                    Modifier.verticalScroll(rememberScrollState()),
                )
            },
            confirmButton = {
                FlowRow(horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = { vm.discard(step) }) { Text(stringResource(R.string.dashboard_editor_discard)) }
                    TextButton(onClick = cancel) { Text(stringResource(android.R.string.cancel)) }
                    TextButton(onClick = vm::saveAs) { Text(stringResource(R.string.editor_save_as)) }
                }
            },
        )
        is EditorStep.Format -> {
            var format by rememberSaveable { mutableStateOf(FirmwareExportFormat.Bin) }
            FirmwareFormatDialog(format, onFormat = { format = it }, onDismiss = cancel) { vm.chooseFormat(format) }
        }
        else -> Unit
    }
}
