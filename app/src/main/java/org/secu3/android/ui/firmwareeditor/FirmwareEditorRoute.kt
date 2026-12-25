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
import org.secu3.android.domain.firmware.FirmwareMemory
import org.secu3.android.domain.firmware.FirmwareTransferState
import org.secu3.android.models.packets.input.FirmwareInfoPacket
import org.secu3.android.ui.MainActivity
import org.secu3.android.ui.compose.LocalSecuPalette
import org.secu3.android.ui.compose.SecuTopAppBar
import org.secu3.android.ui.firmware.FirmwareCapabilities
import org.secu3.android.ui.firmwaretools.*

@Composable
internal fun FirmwareEditorRoute(entry: NavBackStackEntry, activity: MainActivity, onParameters: () -> Unit, onBack: () -> Unit) {
    val vm: FirmwareEditorViewModel = viewModel(
        viewModelStoreOwner = entry,
        factory = activity.defaultViewModelProviderFactory,
        extras = entry.defaultViewModelCreationExtras,
    )
    val usb: FirmwareToolsViewModel = viewModel(
        viewModelStoreOwner = entry,
        factory = activity.defaultViewModelProviderFactory,
        extras = entry.defaultViewModelCreationExtras,
    )
    FirmwareEditorRoute(vm, usb, onParameters, onBack)
}

@Composable
internal fun FirmwareEditorRoute(vm: FirmwareEditorViewModel, usb: FirmwareToolsViewModel, onParameters: () -> Unit = {}, onBack: () -> Unit) {
    val document by vm.document.collectAsStateWithLifecycle()
    val step by vm.step.collectAsStateWithLifecycle()
    val base by usb.state.collectAsStateWithLifecycle()
    val transfer by usb.transfer.collectAsStateWithLifecycle()
    val requestPermission = FirmwareUsbPermission(usb)
    val state = base.copy(
        file = document?.image?.details, eepromName = null, writeMemory = FirmwareMemory.Flash,
        busy = base.busy || transfer is FirmwareTransferState.Active || step !== EditorStep.Ready,
        transfer = if (vm.hasTransfer || transfer is FirmwareTransferState.SaveFailed) transfer else FirmwareTransferState.Idle,
    )
    val result = { uri: android.net.Uri? -> vm.pickerResult(uri, onSuccess = usb::clearEditorErrors) }
    val source = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument(), result)
    val destination = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream"), result)
    LifecycleResumeEffect(step) {
        val picker = step as? EditorStep.Picker
        if (picker != null && vm.beginPicker(picker)) {
            try {
                when (picker) {
                    is EditorStep.Open, is EditorStep.Import -> source.launch(arrayOf("*/*"))
                    is EditorStep.Save -> destination.launch(picker.name)
                }
            } catch (_: ActivityNotFoundException) {
                vm.pickerResult(null, launchFailed = true)
            } catch (_: SecurityException) {
                vm.pickerResult(null, launchFailed = true)
            }
        } else if (step === EditorStep.Leave) onBack()
        val read = step as? EditorStep.Read
        if (read != null && vm.claimRead(read)) usb.beginEditorTransfer(read.transfer)?.let(requestPermission)
        onPauseOrDispose {}
    }
    val leave = { if (!usb.cancelEditorPermission() && !usb.busy) vm.request(EditorStep.Next.Leave) }
    BackHandler(onBack = leave)
    FirmwareEditorScreen(
        document, step, state, onBack = leave,
        onParameters = { revision -> if (!usb.busy && vm.canOpenParameters(revision)) onParameters() },
        onImport = { revision -> if (!usb.busy) vm.importParameters(revision) },
        onConfirmImport = { vm.confirmImport(it, usb::clearEditorErrors) },
        onOpen = { if (!usb.busy) vm.request(EditorStep.Next.Open) },
        onSave = { if (!usb.busy) vm.saveAs() },
        onChoose = vm::chooseFormat, onDiscard = vm::discard, onDismiss = vm::dismiss,
        onRead = { if (!usb.busy) vm.request(EditorStep.Next.Read) },
        onWrite = { revision -> vm.writeRequest(revision)?.let(usb::beginEditorTransfer) },
        onWriteAnswer = { token, confirmed -> usb.answerWrite(token, confirmed)?.let(requestPermission) },
        onManual = usb::setManual, onPreserve = usb::setEditorPreserveCalibrations,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun FirmwareEditorScreen(
    document: State?, step: EditorStep, usb: FirmwareToolsState,
    onBack: () -> Unit, onOpen: () -> Unit, onSave: () -> Unit,
    onChoose: (FirmwareExportFormat) -> Unit, onDiscard: (EditorStep.Confirm) -> Unit, onDismiss: (EditorStep) -> Unit,
    onRead: () -> Unit, onWrite: (State) -> Unit, onWriteAnswer: (String, Boolean) -> Unit,
    onManual: (Boolean) -> Unit, onPreserve: (Boolean) -> Unit, onParameters: (State) -> Unit = {},
    onImport: (State) -> Unit, onConfirmImport: (EditorStep.ImportWarning) -> Unit,
) {
    val ready = step === EditorStep.Ready && !usb.busy
    Scaffold(topBar = {
        SecuTopAppBar(title = stringResource(R.string.firmware_editor), onNavigateUp = onBack.takeIf { ready })
    }) { padding ->
        BoxWithConstraints(
            Modifier.fillMaxSize().padding(padding).windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal)),
            contentAlignment = Alignment.TopCenter,
        ) {
            val active = usb.transfer as? FirmwareTransferState.Active
            if (active != null) {
                FirmwareOperation(active, usb)
                return@BoxWithConstraints
            }
            if (step === EditorStep.Working) LinearProgressIndicator(Modifier.fillMaxWidth())
            val wide = document?.image?.editable == true && maxWidth >= 720.dp * LocalDensity.current.fontScale.coerceAtLeast(1f)
            val scroll = rememberScrollState()
            LaunchedEffect(usb.transfer, usb.error, usb.readError) {
                if (usb.transfer != FirmwareTransferState.Idle || usb.error != null || usb.readError != null) scroll.scrollTo(0)
            }
            val actions: @Composable () -> Unit = {
                if (document == null) {
                    Column(
                        Modifier.fillMaxWidth().padding(vertical = 12.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        Icon(painterResource(R.drawable.ic_ecu), null, Modifier.size(72.dp), tint = MaterialTheme.colorScheme.primary)
                        Text("FLASH · BIN · HEX · A90", style = MaterialTheme.typography.titleMedium)
                        OpenButton(false, ready, onOpen)
                    }
                } else FileCard(document, ready, onOpen, onSave)
                if (document?.image?.editable == true) {
                    OutlinedCard(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(stringResource(R.string.editor_editing), style = MaterialTheme.typography.titleMedium)
                            OutlinedButton(
                                onClick = { onParameters(document) }, enabled = ready, modifier = Modifier.fillMaxWidth(),
                            ) {
                                Icon(painterResource(R.drawable.ic_edit), null, Modifier.size(20.dp))
                                Spacer(Modifier.width(8.dp))
                                Text(stringResource(R.string.title_activity_param))
                            }
                            OutlinedButton(
                                onClick = { onImport(document) }, enabled = ready, modifier = Modifier.fillMaxWidth(),
                            ) {
                                Icon(painterResource(R.drawable.ic_folder), null, Modifier.size(20.dp))
                                Spacer(Modifier.width(8.dp))
                                Text(stringResource(R.string.editor_import_parameters))
                            }
                        }
                    }
                }
                EditorUsbCard(usb, document, onManual, onPreserve, onRead, onWrite)
            }
            Column(
                Modifier.widthIn(max = if (wide) 1080.dp else 560.dp).fillMaxWidth()
                    .verticalScroll(scroll).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                if (usb.transfer !is FirmwareTransferState.SaveFailed) FirmwareResult(usb) {}
                if (wide) {
                    Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        Column(Modifier.weight(0.45f), verticalArrangement = Arrangement.spacedBy(16.dp)) { actions() }
                        Column(Modifier.weight(0.55f)) { BuildInfo(document.image.details) }
                    }
                } else {
                    actions()
                    if (document != null) BuildInfo(document.image.details)
                }
            }
        }
    }
    FirmwareWriteConfirmation(usb, onWriteAnswer)
    val cancel = { onDismiss(step) }
    when (step) {
        is EditorStep.ImportWarning -> AlertDialog(
            onDismissRequest = cancel,
            title = { Text(stringResource(R.string.editor_import_parameters)) },
            text = { Text(stringResource(R.string.editor_import_crc), Modifier.verticalScroll(rememberScrollState())) },
            confirmButton = { TextButton(onClick = { onConfirmImport(step) }) { Text(stringResource(R.string.editor_import)) } },
            dismissButton = { TextButton(onClick = cancel) { Text(stringResource(android.R.string.cancel)) } },
        )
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
private fun EditorUsbCard(
    usb: FirmwareToolsState, document: State?, onManual: (Boolean) -> Unit, onPreserve: (Boolean) -> Unit,
    onRead: () -> Unit, onWrite: (State) -> Unit,
) {
    OutlinedCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            if (usb.transfer is FirmwareTransferState.SaveFailed) {
                Text(stringResource(R.string.editor_retry_pending), color = MaterialTheme.colorScheme.error)
                return@Column
            }
            FirmwareUsbStatus(usb, onManual)
            OutlinedButton(onClick = onRead, enabled = usb.canOperate, modifier = Modifier.fillMaxWidth()) {
                Icon(painterResource(R.drawable.ic_download), null, Modifier.size(20.dp))
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.editor_read))
            }
            if (document?.image?.editable == true) {
                FirmwarePreserveCalibration(usb, onPreserve)
                Button(onClick = { onWrite(document) }, enabled = usb.canOperate, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.firmware_write))
                }
            }
        }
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
