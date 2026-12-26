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
package org.secu3.android.ui.firmwaretools

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbManager
import android.net.Uri
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.content.IntentCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavBackStackEntry
import org.secu3.android.R
import org.secu3.android.domain.firmware.FirmwareExportFormat
import org.secu3.android.domain.firmware.FirmwareMemory
import org.secu3.android.domain.firmware.FirmwareTransferState
import org.secu3.android.ui.MainActivity
import org.secu3.android.ui.firmwareeditor.EditorStep
import org.secu3.android.ui.firmwareeditor.FirmwareDocumentDialogs
import org.secu3.android.ui.firmwareeditor.FirmwareEditorViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import org.secu3.android.ui.compose.LocalSecuPalette
import org.secu3.android.ui.compose.SecuTopAppBar
import org.secu3.android.ui.firmware.FirmwareFileInfoSheet
import org.secu3.android.ui.firmware.FirmwareOverlay

@Composable
internal fun FirmwareToolsRoute(entry: NavBackStackEntry, activity: MainActivity, onBack: () -> Unit, onEditor: () -> Unit) {
    val vm: FirmwareToolsViewModel = viewModel(
        viewModelStoreOwner = entry,
        factory = activity.defaultViewModelProviderFactory,
        extras = entry.defaultViewModelCreationExtras,
    )
    val editor: FirmwareEditorViewModel = viewModel(
        viewModelStoreOwner = entry,
        factory = activity.defaultViewModelProviderFactory,
        extras = entry.defaultViewModelCreationExtras,
    )
    FirmwareToolsRoute(vm, editor, onBack, onEditor)
}

@Composable
internal fun FirmwareToolsRoute(
    vm: FirmwareToolsViewModel, editor: FirmwareEditorViewModel, onBack: () -> Unit, onEditor: () -> Unit,
) {
    val baseState by vm.state.collectAsStateWithLifecycle()
    val transfer by vm.transfer.collectAsStateWithLifecycle()
    val signature by vm.signature.collectAsStateWithLifecycle()
    val revision by editor.document.collectAsStateWithLifecycle()
    val document = revision
    val step by editor.step.collectAsStateWithLifecycle()
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val state = baseState.copy(
        transfer = transfer, signature = signature,
        file = document?.image?.details, modified = document?.modified == true,
        fromEcu = document != null && document.uri == null,
        busy = baseState.busy || transfer is FirmwareTransferState.Active || step !== EditorStep.Ready,
    )
    val requestPermission = FirmwareUsbPermission(vm)
    FirmwareDocumentDialogs(editor, step, vm::clearEditorErrors)
    LaunchedEffect(transfer) {
        (transfer as? FirmwareTransferState.ConfirmCopy)?.let { editor.showReadWarning(it.prompt) }
    }
    LifecycleResumeEffect(step) {
        val read = step as? EditorStep.Read
        if (read != null && editor.claimRead(read)) vm.beginEditorTransfer(read.transfer)?.let(requestPermission)
        if (step === EditorStep.Leave && vm.canLeave()) onBack()
        onPauseOrDispose {}
    }
    val back = {
        if (lifecycle.currentState == Lifecycle.State.RESUMED && !vm.cancelPermission() && !vm.busy) {
            editor.request(EditorStep.Next.Leave)
        }
    }
    BackHandler(onBack = back)
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { vm.selectionResult(it) }
    val destination = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) {
        vm.destinationResult(it)?.let(requestPermission)
    }
    var readDialog by rememberSaveable { mutableStateOf<FlashReadDialog?>(null) }
    fun pickDestination(memory: FirmwareMemory, format: FirmwareExportFormat, retry: Boolean) {
        if (!vm.beginDestination(memory, format, retry)) return
        try { destination.launch("SECU-3-${memory.label}.${format.extension}") }
        catch (_: android.content.ActivityNotFoundException) { vm.destinationLaunchFailed() }
    }
    when (val dialog = readDialog) {
        FlashReadDialog.Destination -> FlashReadDestinationDialog(onDismiss = { readDialog = null }) { toFile ->
            readDialog = if (toFile) FlashReadDialog.Export else null
            if (!toFile) editor.request(EditorStep.Next.Read)
        }
        FlashReadDialog.Export, FlashReadDialog.Retry -> {
            var format by rememberSaveable { mutableStateOf(FirmwareExportFormat.Bin) }
            FirmwareFormatDialog(format, onFormat = { format = it }, onDismiss = { readDialog = null }) {
                readDialog = null
                pickDestination(FirmwareMemory.Flash, format, dialog == FlashReadDialog.Retry)
            }
        }
        null -> Unit
    }
    FirmwareToolsScreen(
        state, back, onSelect = {
            if (vm.beginSelection()) {
                try { picker.launch(arrayOf("*/*")) }
                catch (_: android.content.ActivityNotFoundException) { vm.selectionResult(null, launchFailed = true) }
            }
        }, onClear = vm::clearFile,
        onRead = {
            if (it == FirmwareMemory.Flash) readDialog = FlashReadDialog.Destination
            else pickDestination(it, FirmwareExportFormat.Bin, false)
        },
        onRetry = {
            if (it == FirmwareMemory.Flash) readDialog = FlashReadDialog.Retry
            else pickDestination(it, FirmwareExportFormat.Bin, true)
        }, onManual = vm::setManual,
        onInfo = { vm.beginInfo()?.let(requestPermission) },
        onPreserveCalibrations = vm::setPreserveCalibrations,
        onOpen = { editor.request(EditorStep.Next.Open) },
        onClose = { editor.request(EditorStep.Next.Close) },
        onSave = editor::saveAs,
        onWrite = { if (document != null) editor.writeRequest(document)?.let(vm::beginEditorTransfer) },
        onWriteEeprom = vm::beginWrite, working = step === EditorStep.Working,
        onEditor = {
            if (lifecycle.currentState == Lifecycle.State.RESUMED && vm.canOpenEditor() &&
                document != null && editor.canOpenParameters(document)
            ) onEditor()
        },
        onWriteAnswer = { token, confirmed -> vm.answerWrite(token, confirmed)?.let(requestPermission) },
    )
}

@Composable
internal fun FirmwareUsbPermission(vm: FirmwareToolsViewModel): (String) -> Unit {
    androidx.lifecycle.compose.LifecycleResumeEffect(vm) {
        vm.setVisible(true)
        onPauseOrDispose { vm.setVisible(false) }
    }
    val context = LocalContext.current
    val usbManager = context.getSystemService(Context.USB_SERVICE) as UsbManager
    fun requestPermission(token: String) {
        val device = vm.permissionDevice(token) ?: return
        val intent = Intent("org.secu3.android.FIRMWARE_USB_PERMISSION").setPackage(context.packageName)
            .setData(Uri.parse("secu3droid://firmware-permission/$token"))
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or
            (if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_MUTABLE else 0)
        try {
            usbManager.requestPermission(device, PendingIntent.getBroadcast(context, token.hashCode(), intent, flags))
        } catch (_: SecurityException) { vm.completePermission(token, device, false) }
    }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(context, lifecycle, vm) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                vm.refreshUsb()
            }
        }
        val filter = IntentFilter().apply {
            addAction(UsbManager.ACTION_USB_DEVICE_ATTACHED)
            addAction(UsbManager.ACTION_USB_DEVICE_DETACHED)
        }
        ContextCompat.registerReceiver(context, receiver, filter, ContextCompat.RECEIVER_EXPORTED)
        val permissionReceiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                if (intent == null) return
                intent.data?.lastPathSegment?.let {
                    vm.completePermission(it, IntentCompat.getParcelableExtra(intent, UsbManager.EXTRA_DEVICE, UsbDevice::class.java),
                        intent.getBooleanExtra(UsbManager.EXTRA_PERMISSION_GRANTED, false))
                }
            }
        }
        ContextCompat.registerReceiver(context, permissionReceiver, IntentFilter("org.secu3.android.FIRMWARE_USB_PERMISSION").apply {
            addDataScheme("secu3droid")
        }, ContextCompat.RECEIVER_NOT_EXPORTED)
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                vm.refreshUsb()
                vm.resumePermission()
            }
        }
        lifecycle.addObserver(observer)
        onDispose {
            lifecycle.removeObserver(observer)
            context.unregisterReceiver(receiver)
            context.unregisterReceiver(permissionReceiver)
        }
    }
    return ::requestPermission
}

private enum class FlashReadDialog { Destination, Export, Retry }

@Composable
internal fun FlashReadDestinationDialog(onDismiss: () -> Unit, onConfirm: (Boolean) -> Unit) {
    var toFile by rememberSaveable { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.editor_read)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()).selectableGroup()) {
                FirmwareChoice(stringResource(R.string.firmware_read_open), !toFile) { toFile = false }
                FirmwareChoice(stringResource(R.string.firmware_read, "FLASH"), toFile) { toFile = true }
            }
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(toFile) }) { Text(stringResource(R.string.firmware_continue)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(android.R.string.cancel)) } },
    )
}

@Composable
private fun FirmwareChoice(label: String, selected: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp).selectable(
            selected = selected, role = Role.RadioButton, onClick = onClick,
        ),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected = selected, onClick = null)
        Text(label, Modifier.padding(start = 12.dp))
    }
}

@Composable
internal fun FirmwareFormatDialog(
    format: FirmwareExportFormat, onFormat: (FirmwareExportFormat) -> Unit, onDismiss: () -> Unit, onConfirm: () -> Unit,
) {
    AlertDialog(onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.firmware_export_format)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()).selectableGroup()) {
                FirmwareExportFormat.entries.forEach { item ->
                    FirmwareChoice(item.extension.uppercase(), format == item) { onFormat(item) }
                }
            }
        },
        confirmButton = { TextButton(onClick = onConfirm) { Text(stringResource(R.string.firmware_destination)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(android.R.string.cancel)) } })
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun FirmwareToolsScreen(
    state: FirmwareToolsState, onBack: () -> Unit, onSelect: () -> Unit, onClear: () -> Unit,
    onRead: (FirmwareMemory) -> Unit = {}, onRetry: (FirmwareMemory) -> Unit = {}, onManual: (Boolean) -> Unit = {},
    onInfo: () -> Unit = {}, onWrite: () -> Unit = {},
    onPreserveCalibrations: (Boolean) -> Unit = {},
    onOpen: () -> Unit = {}, onClose: () -> Unit = {}, onSave: () -> Unit = {}, onWriteEeprom: () -> Unit = {},
    onWriteAnswer: (String, Boolean) -> Unit = { _, _ -> },
    onEditor: () -> Unit = {},
    working: Boolean = false,
) {
    var showHelp by rememberSaveable { mutableStateOf(false) }
    val openHelp = { showHelp = true }
    var showDetails by rememberSaveable(state.file?.name) { mutableStateOf(false) }
    val file = state.file
    val openDetails = { showDetails = true }
    Scaffold(topBar = {
        SecuTopAppBar(title = stringResource(R.string.start_firmware), onNavigateUp = onBack.takeUnless { state.transfer is FirmwareTransferState.Active })
    }) { padding ->
        BoxWithConstraints(
            Modifier.fillMaxSize().padding(padding).windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal)),
            contentAlignment = Alignment.TopCenter,
        ) {
            val active = state.transfer as? FirmwareTransferState.Active
            if (active != null) {
                FirmwareOperation(active, state)
                return@BoxWithConstraints
            }
            if (working) LinearProgressIndicator(Modifier.fillMaxWidth())
            val wide = maxWidth >= 600.dp * LocalDensity.current.fontScale.coerceAtLeast(1f)
            val scroll = rememberScrollState()
            LaunchedEffect(state.transfer, state.readError) {
                if (state.transfer != FirmwareTransferState.Idle || state.readError != null) scroll.scrollTo(0)
            }
            Column(
                Modifier.widthIn(max = if (wide) 960.dp else 560.dp).fillMaxWidth()
                    .verticalScroll(scroll).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                FirmwareResult(state, onRetry, openHelp)
                val flash: @Composable () -> Unit = {
                    FlashCard(state, onOpen, onClose, onSave, onEditor, onRead, onWrite, onPreserveCalibrations, openDetails)
                }
                val eeprom: @Composable () -> Unit = {
                    EepromCard(state, onRead, onSelect, onClear, onWriteEeprom)
                }
                if (wide) {
                    Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            UsbCard(state, onManual, onInfo, openHelp)
                            eeprom()
                        }
                        Column(Modifier.weight(1f)) { flash() }
                    }
                } else {
                    UsbCard(state, onManual, onInfo, openHelp)
                    flash()
                    eeprom()
                }
            }
        }
    }
    if (showHelp && state.transfer !is FirmwareTransferState.Active) {
        BootloaderHelpDialog { showHelp = false }
    }
    if (showDetails && file != null) {
        val dismiss = { showDetails = false }
        Dialog(onDismissRequest = dismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
            FirmwareOverlay(onDismiss = dismiss) {
                FirmwareFileInfoSheet(file, onDismiss = dismiss)
            }
        }
    }
    FirmwareWriteConfirmation(state, onWriteAnswer)
}

@Composable
internal fun FirmwareWriteConfirmation(state: FirmwareToolsState, onWriteAnswer: (String, Boolean) -> Unit) {
    val file = state.file.takeIf { state.writeMemory == FirmwareMemory.Flash }
    val token = state.writeConfirmation
    val name = state.fileName
    if (token != null && name != null) {
        AlertDialog(
            onDismissRequest = { onWriteAnswer(token, false) },
            title = { Text(stringResource(if (file == null) R.string.firmware_eeprom_question else R.string.firmware_write_question)) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (file != null && state.modified && state.preserveCalibrations) {
                        SkippedCalibrationChangesWarning()
                    }
                    Text(stringResource(R.string.firmware_name, name))
                    if (file == null) {
                        Text(stringResource(R.string.firmware_file_details, "BIN", FirmwareMemory.Eeprom.size))
                        Text(stringResource(R.string.firmware_eeprom_overwrite))
                    } else {
                        Text(stringResource(R.string.firmware_version, checkNotNull(file.version)))
                        if (state.modified && !state.preserveCalibrations) {
                            Text(stringResource(R.string.editor_write_changes))
                        }
                        Text(stringResource(if (state.preserveCalibrations) R.string.firmware_preserve_write else R.string.firmware_full_write))
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { onWriteAnswer(token, true) }) { Text(stringResource(R.string.firmware_confirm_write)) }
            },
            dismissButton = {
                TextButton(onClick = { onWriteAnswer(token, false) }) { Text(stringResource(android.R.string.cancel)) }
            },
        )
    }
}

@Composable
internal fun FirmwareCheckbox(text: String, checked: Boolean, enabled: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp).toggleable(
            value = checked, enabled = enabled, role = Role.Checkbox, onValueChange = onChange,
        ),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Checkbox(checked = checked, onCheckedChange = null, enabled = enabled)
        Text(text, Modifier.padding(start = 12.dp))
    }
}

@Composable
private fun BootloaderHelpDialog(onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.boot_help_title)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                BootloaderHelpSection(R.string.boot_auto_title, R.string.boot_auto_text)
                BootloaderHelpSection(R.string.boot_manual_title, R.string.boot_manual_text)
                BootloaderHelpSection(R.string.boot_link_title, R.string.boot_link_text)
                BootloaderHelpSection(R.string.boot_finish_title, R.string.boot_finish_text)
                BootloaderHelpSection(R.string.boot_backup_title, R.string.boot_backup_text)
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.boot_help_close)) }
        },
    )
}

@Composable
private fun BootloaderHelpSection(title: Int, body: Int) {
    Text(stringResource(title), style = MaterialTheme.typography.titleSmall)
    Text(stringResource(body), Modifier.padding(top = 4.dp, bottom = 12.dp), style = MaterialTheme.typography.bodyMedium)
}

@Composable
private fun UsbCard(
    state: FirmwareToolsState, onManual: (Boolean) -> Unit, onInfo: () -> Unit, onHelp: () -> Unit,
) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
            FirmwareUsbStatus(state, onManual, onHelp)
            if (state.usbDeviceCount == 1) {
                state.signature?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
                TextButton(onClick = onInfo, enabled = state.canOperate) {
                    Text(stringResource(R.string.firmware_boot_info))
                }
            }
        }
    }
}

@Composable
internal fun FirmwareUsbStatus(state: FirmwareToolsState, onManual: (Boolean) -> Unit, onHelp: () -> Unit) {
    Row(
        Modifier.padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(Modifier.size(10.dp).background(
            if (state.usbDeviceCount == 1) LocalSecuPalette.current.success
            else MaterialTheme.colorScheme.outline, CircleShape,
        ))
        Text(stringResource(when (state.usbDeviceCount) {
            null -> R.string.firmware_usb_unavailable
            0 -> R.string.firmware_usb_absent
            1 -> R.string.firmware_usb_detected
            else -> R.string.firmware_single_adapter
        }), style = MaterialTheme.typography.titleMedium)
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.weight(1f)) {
            FirmwareCheckbox(stringResource(R.string.firmware_manual), state.manual, !state.busy, onManual)
        }
        IconButton(onClick = onHelp, modifier = Modifier.size(48.dp)) {
            Icon(painterResource(R.drawable.ic_info), stringResource(R.string.boot_help_title), Modifier.size(22.dp))
        }
    }
}

@Composable
internal fun FirmwarePreserveCalibration(state: FirmwareToolsState, onPreserveCalibrations: (Boolean) -> Unit) {
    FirmwareCheckbox(
        stringResource(R.string.firmware_preserve_calibrations),
        state.preserveCalibrations, !state.busy, onPreserveCalibrations,
    )
    if (state.preserveCalibrations) {
        Text(stringResource(R.string.firmware_preserve_hint), style = MaterialTheme.typography.bodySmall)
        if (state.modified) SkippedCalibrationChangesWarning()
    }
}

@Composable
private fun SkippedCalibrationChangesWarning() {
    Surface(
        shape = MaterialTheme.shapes.small,
        color = LocalSecuPalette.current.warningContainer,
        contentColor = LocalSecuPalette.current.onWarningContainer,
    ) {
        Row(
            Modifier.fillMaxWidth().padding(10.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(painterResource(R.drawable.ic_warning), contentDescription = null, modifier = Modifier.size(20.dp))
            Text(stringResource(R.string.firmware_preserve_skipped_changes), style = MaterialTheme.typography.bodyMedium)
        }
    }
}

@Composable
private fun FlashCard(
    state: FirmwareToolsState, onOpen: () -> Unit, onClose: () -> Unit, onSave: () -> Unit,
    onEditor: () -> Unit, onRead: (FirmwareMemory) -> Unit, onWrite: () -> Unit,
    onPreserve: (Boolean) -> Unit, onDetails: () -> Unit,
) {
    val file = state.file
    val enabled = !state.busy && !state.loading
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("FLASH", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                if (file != null) FileMenu(enabled, onOpen, onClose, state.canOperate) { onRead(FirmwareMemory.Flash) }
            }
            if (file == null) {
                Text(stringResource(R.string.editor_empty))
                Text("BIN · HEX · A90", style = MaterialTheme.typography.bodySmall)
                Button(onClick = onOpen, enabled = enabled, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.editor_open))
                }
                OutlinedButton(onClick = { onRead(FirmwareMemory.Flash) }, enabled = state.canOperate, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.editor_read))
                }
            } else {
                Text(file.name, style = MaterialTheme.typography.titleMedium)
                if (file.editable) Text(stringResource(R.string.firmware_version, checkNotNull(file.version)))
                else Text(stringResource(R.string.firmware_copy_only))
                if (file.tag.isNotBlank()) Text(file.tag, style = MaterialTheme.typography.bodyMedium)
                if (state.fromEcu) Text(stringResource(R.string.editor_dump_title))
                if (state.modified) Text(stringResource(R.string.dashboard_editor_unsaved_title), color = MaterialTheme.colorScheme.primary)
                TextButton(onClick = onDetails, enabled = enabled) {
                    Icon(painterResource(R.drawable.ic_info), null, Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.sec_information))
                }
                if (file.editable) FilledTonalButton(onClick = onEditor, enabled = enabled, modifier = Modifier.fillMaxWidth()) {
                    Icon(painterResource(R.drawable.ic_edit), null, Modifier.size(20.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.dashboard_editor_edit))
                }
                OutlinedButton(onClick = onSave, enabled = enabled, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.editor_save_as))
                }
                if (!file.editable) return@Column
                HorizontalDivider()
                FirmwarePreserveCalibration(state, onPreserve)
                Button(onClick = onWrite, enabled = state.canOperate, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.firmware_write))
                }
            }
        }
    }
}

@Composable
private fun FileMenu(
    enabled: Boolean, replace: () -> Unit, clear: () -> Unit, canRead: Boolean = false, read: (() -> Unit)? = null,
) {
    var menu by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { menu = true }, enabled = enabled) {
            Icon(painterResource(R.drawable.ic_more), stringResource(R.string.firmware_file_actions))
        }
        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
            DropdownMenuItem(
                text = { Text(stringResource(if (read == null) R.string.firmware_replace_file else R.string.firmware_open_another)) },
                onClick = { menu = false; replace() },
            )
            if (read != null) DropdownMenuItem(
                text = { Text(stringResource(R.string.editor_read)) }, enabled = canRead, onClick = { menu = false; read() },
            )
            DropdownMenuItem(
                text = { Text(stringResource(if (read == null) R.string.firmware_clear_file else R.string.editor_close)) },
                onClick = { menu = false; clear() },
            )
        }
    }
}

@Composable
private fun EepromCard(
    state: FirmwareToolsState, onRead: (FirmwareMemory) -> Unit, onSelect: () -> Unit, onClear: () -> Unit, onWrite: () -> Unit,
) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("EEPROM", style = MaterialTheme.typography.titleMedium)
            OutlinedButton(onClick = { onRead(FirmwareMemory.Eeprom) }, enabled = state.canOperate, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.firmware_read, "EEPROM"))
            }
            HorizontalDivider()
            Text(stringResource(R.string.firmware_write_section), style = MaterialTheme.typography.titleSmall)
            Text(stringResource(R.string.firmware_file_details, "BIN", FirmwareMemory.Eeprom.size), style = MaterialTheme.typography.bodySmall)
            if (state.error != null) Text(stringResource(state.error), color = MaterialTheme.colorScheme.error)
            if (state.loading) {
                LinearProgressIndicator(Modifier.fillMaxWidth())
                TextButton(onClick = onClear) { Text(stringResource(R.string.firmware_clear_file)) }
            } else if (state.eepromName == null) {
                OutlinedButton(onClick = onSelect, enabled = !state.busy, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.firmware_select_file))
                }
            } else {
                OutlinedCard(onClick = onSelect, enabled = !state.busy) {
                    Row(Modifier.padding(start = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(state.eepromName, Modifier.weight(1f), maxLines = 2, overflow = TextOverflow.Ellipsis)
                        FileMenu(!state.busy, onSelect, onClear)
                    }
                }
                Button(onClick = onWrite, enabled = state.canOperate, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.firmware_write))
                }
            }
        }
    }
}
