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
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavBackStackEntry
import org.secu3.android.R
import org.secu3.android.domain.firmware.FirmwareEditorSession.State
import org.secu3.android.domain.firmware.FirmwareExportFormat
import org.secu3.android.domain.firmware.FirmwareFileDetails
import org.secu3.android.models.packets.input.FirmwareInfoPacket
import org.secu3.android.ui.MainActivity
import org.secu3.android.ui.compose.LocalSecuPalette
import org.secu3.android.ui.compose.SecuTopAppBar
import org.secu3.android.ui.firmware.FirmwareCapabilities
import org.secu3.android.ui.firmwaretools.FirmwareFormatDialog

@Composable
internal fun FirmwareEditorRoute(entry: NavBackStackEntry, activity: MainActivity, onBack: () -> Unit) {
    val vm: FirmwareEditorViewModel = viewModel(
        viewModelStoreOwner = entry,
        factory = activity.defaultViewModelProviderFactory,
        extras = entry.defaultViewModelCreationExtras,
    )
    FirmwareEditorRoute(vm, onBack)
}

@Composable
internal fun FirmwareEditorRoute(vm: FirmwareEditorViewModel, onBack: () -> Unit) {
    val document by vm.document.collectAsStateWithLifecycle()
    val step by vm.step.collectAsStateWithLifecycle()
    val source = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { vm.pickerResult(it) }
    val destination = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) {
        vm.pickerResult(it)
    }
    LifecycleResumeEffect(step) {
        val picker = step as? EditorStep.Picker
        if (picker != null && vm.beginPicker(picker)) {
            try {
                when (picker) {
                    is EditorStep.Open -> source.launch(arrayOf("*/*"))
                    is EditorStep.Save -> destination.launch(picker.name)
                }
            } catch (_: ActivityNotFoundException) {
                vm.pickerResult(null, launchFailed = true)
            } catch (_: SecurityException) {
                vm.pickerResult(null, launchFailed = true)
            }
        } else if (step === EditorStep.Leave) onBack()
        onPauseOrDispose {}
    }
    val leave = { vm.request(EditorStep.Next.Leave) }
    BackHandler(onBack = leave)
    FirmwareEditorScreen(
        document, step, onBack = leave, onOpen = { vm.request(EditorStep.Next.Open) },
        onSave = vm::saveAs, onChoose = vm::chooseFormat, onDiscard = vm::discard, onDismiss = vm::dismiss,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun FirmwareEditorScreen(
    document: State?, step: EditorStep, onBack: () -> Unit, onOpen: () -> Unit, onSave: () -> Unit,
    onChoose: (FirmwareExportFormat) -> Unit, onDiscard: (EditorStep.Confirm) -> Unit, onDismiss: (EditorStep) -> Unit,
) {
    val ready = step === EditorStep.Ready
    Scaffold(topBar = {
        SecuTopAppBar(title = stringResource(R.string.firmware_editor), onNavigateUp = onBack.takeIf { ready })
    }) { padding ->
        BoxWithConstraints(
            Modifier.fillMaxSize().padding(padding).windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal)),
            contentAlignment = Alignment.TopCenter,
        ) {
            if (step === EditorStep.Working) LinearProgressIndicator(Modifier.fillMaxWidth())
            if (document == null) {
                Column(
                    Modifier.align(Alignment.Center).widthIn(max = 400.dp).fillMaxWidth()
                        .verticalScroll(rememberScrollState()).padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    Icon(painterResource(R.drawable.ic_ecu), null, Modifier.size(72.dp), tint = MaterialTheme.colorScheme.primary)
                    Text("FLASH · BIN · HEX · A90", style = MaterialTheme.typography.titleMedium)
                    OpenButton(false, ready, onOpen)
                }
            } else {
                val wide = document.image.editable && maxWidth >= 720.dp * LocalDensity.current.fontScale.coerceAtLeast(1f)
                val file = document.image.details
                Column(
                    Modifier.widthIn(max = if (wide) 1080.dp else 560.dp).fillMaxWidth()
                        .verticalScroll(rememberScrollState()).padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    if (wide) {
                        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                            Column(Modifier.weight(0.45f)) { FileCard(document, ready, onOpen, onSave) }
                            Column(Modifier.weight(0.55f)) { BuildInfo(file) }
                        }
                    } else {
                        FileCard(document, ready, onOpen, onSave)
                        BuildInfo(file)
                    }
                }
            }
        }
    }
    val cancel = { onDismiss(step) }
    when (step) {
        is EditorStep.Error -> AlertDialog(
            onDismissRequest = cancel,
            text = { Text(stringResource(step.message)) },
            confirmButton = { TextButton(onClick = cancel) { Text(stringResource(android.R.string.ok)) } },
        )
        is EditorStep.Confirm -> AlertDialog(
            onDismissRequest = cancel,
            title = { Text(stringResource(R.string.dashboard_editor_unsaved_title)) },
            text = {
                Text(
                    stringResource(R.string.editor_unsaved, step.revision.image.details.name.ifBlank { "FLASH" }),
                    Modifier.verticalScroll(rememberScrollState()),
                )
            },
            confirmButton = {
                FlowRow(horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = { onDiscard(step) }) { Text(stringResource(R.string.dashboard_editor_discard)) }
                    TextButton(onClick = cancel) { Text(stringResource(android.R.string.cancel)) }
                    TextButton(onClick = onSave) { Text(stringResource(R.string.editor_save_as)) }
                }
            },
        )
        is EditorStep.Format -> {
            var format by rememberSaveable { mutableStateOf(FirmwareExportFormat.Bin) }
            FirmwareFormatDialog(format, onFormat = { format = it }, onDismiss = cancel) { onChoose(format) }
        }
        else -> Unit
    }
}

@Composable
private fun OpenButton(replace: Boolean, enabled: Boolean, onOpen: () -> Unit) {
    val content: @Composable RowScope.() -> Unit = {
        Icon(painterResource(R.drawable.ic_folder), null, Modifier.size(20.dp))
        Spacer(Modifier.width(8.dp))
        Text(stringResource(if (replace) R.string.firmware_replace_file else R.string.firmware_select_file))
    }
    if (replace) OutlinedButton(onClick = onOpen, enabled = enabled, modifier = Modifier.fillMaxWidth(), content = content)
    else Button(onClick = onOpen, enabled = enabled, modifier = Modifier.fillMaxWidth(), content = content)
}

@Composable
private fun FileCard(document: State, enabled: Boolean, onOpen: () -> Unit, onSave: () -> Unit) {
    val file = document.image.details
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            val name = file.name.ifBlank { "FLASH" }
            Text(if (document.modified) "*$name" else name, style = MaterialTheme.typography.titleMedium)
            Text(stringResource(R.string.firmware_file_details, file.format, file.size), style = MaterialTheme.typography.bodyMedium)
            if (document.modified) {
                Text(stringResource(R.string.dashboard_editor_unsaved_title), color = MaterialTheme.colorScheme.primary)
            }
            if (!document.image.editable) {
                Text(stringResource(R.string.editor_copy_only), color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            HorizontalDivider()
            Text(stringResource(R.string.firmware_crc_stored, file.storedCrc), fontFamily = FontFamily.Monospace)
            Text(stringResource(R.string.firmware_crc_calculated, file.calculatedCrc), fontFamily = FontFamily.Monospace)
            if (file.crcVerified) {
                Text(stringResource(R.string.firmware_crc_verified), color = LocalSecuPalette.current.success)
            } else {
                Text(stringResource(R.string.editor_crc_mismatch), color = MaterialTheme.colorScheme.error)
            }
            Spacer(Modifier.height(4.dp))
            Button(onClick = onSave, enabled = enabled, modifier = Modifier.fillMaxWidth()) {
                Icon(painterResource(R.drawable.ic_save), null, Modifier.size(20.dp))
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.editor_save_as))
            }
            OpenButton(true, enabled, onOpen)
        }
    }
}

@Composable
private fun BuildInfo(file: FirmwareFileDetails) {
    if (file.options == null || file.version == null) return
    OutlinedCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            Text(stringResource(R.string.firmware_version, file.version), style = MaterialTheme.typography.titleMedium)
            file.structureVersion?.let { Text(stringResource(R.string.editor_structure, it)) }
            file.ioVersion?.let { Text(stringResource(R.string.editor_io, it)) }
            Spacer(Modifier.height(12.dp))
            FirmwareCapabilities(FirmwareInfoPacket(tag = file.tag, options = file.options), editor = true)
        }
    }
}
