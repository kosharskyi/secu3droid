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
import org.secu3.android.domain.firmware.FirmwareFileDetails
import org.secu3.android.domain.firmware.FirmwareExportFormat
import org.secu3.android.domain.firmware.FirmwareMemory
import org.secu3.android.domain.firmware.FirmwareTransferState
import org.secu3.android.ui.MainActivity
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
    val baseState by vm.state.collectAsStateWithLifecycle()
    val transfer by vm.transfer.collectAsStateWithLifecycle()
    val signature by vm.signature.collectAsStateWithLifecycle()
    val state = baseState.copy(transfer = transfer, signature = signature, busy = baseState.busy || transfer is FirmwareTransferState.Active)
    val requestPermission = FirmwareUsbPermission(vm)
    val back = { if (entry.lifecycle.currentState == Lifecycle.State.RESUMED && vm.canLeave()) onBack() }
    BackHandler(onBack = back)
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        vm.selectionResult(uri)
    }
    var format by rememberSaveable { mutableStateOf(FirmwareExportFormat.Bin) }
    var retry by rememberSaveable { mutableStateOf(false) }
    var choosing by rememberSaveable { mutableStateOf(false) }
    val destination = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        vm.destinationResult(uri)?.let(requestPermission)
    }
    fun pickDestination(memory: FirmwareMemory, export: FirmwareExportFormat, retrySave: Boolean) {
        if (!vm.beginDestination(memory, export, retrySave)) return
        try { destination.launch("SECU-3-${memory.label}.${export.extension}") }
        catch (_: android.content.ActivityNotFoundException) { vm.destinationLaunchFailed() }
    }
    fun chooseDestination(memory: FirmwareMemory, retrySave: Boolean) {
        if (memory == FirmwareMemory.Eeprom) pickDestination(memory, FirmwareExportFormat.Bin, retrySave)
        else {
            retry = retrySave
            choosing = true
        }
    }
    FirmwareToolsScreen(state, back, {
        if (vm.beginSelection()) {
            try { picker.launch(arrayOf("*/*")) }
            catch (_: android.content.ActivityNotFoundException) { vm.selectionResult(null, launchFailed = true) }
        }
    }, vm::clearFile, onWriteMemory = vm::setWriteMemory,
        onRead = { chooseDestination(it, false) },
        onRetry = { chooseDestination(it, true) }, onManual = vm::setManual,
        onInfo = { vm.beginInfo()?.let(requestPermission) },
        onPreserveCalibrations = vm::setPreserveCalibrations,
        onWrite = vm::beginWrite,
        onEditor = {
            if (entry.lifecycle.currentState == Lifecycle.State.RESUMED && vm.canOpenEditor()) onEditor()
        },
        onWriteAnswer = { token, confirmed -> vm.answerWrite(token, confirmed)?.let(requestPermission) })
    if (choosing) {
        FirmwareFormatDialog(format, onFormat = { format = it }, onDismiss = { choosing = false }) {
            choosing = false
            pickDestination(FirmwareMemory.Flash, format, retry)
        }
    }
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

@Composable
internal fun FirmwareFormatDialog(
    format: FirmwareExportFormat, onFormat: (FirmwareExportFormat) -> Unit, onDismiss: () -> Unit, onConfirm: () -> Unit,
) {
    AlertDialog(onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.firmware_export_format)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()).selectableGroup()) {
                FirmwareExportFormat.entries.forEach { item ->
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = 48.dp).selectable(
                            selected = format == item, role = Role.RadioButton, onClick = { onFormat(item) },
                        ),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(selected = format == item, onClick = null)
                        Text(item.extension.uppercase(), Modifier.padding(start = 12.dp))
                    }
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
    onWriteMemory: (FirmwareMemory) -> Unit = {},
    onWriteAnswer: (String, Boolean) -> Unit = { _, _ -> },
    onEditor: () -> Unit = {},
) {
    var showDetails by rememberSaveable(state.writeMemory) { mutableStateOf(false) }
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
            val wide = maxWidth >= 600.dp * LocalDensity.current.fontScale.coerceAtLeast(1f)
            val scroll = rememberScrollState()
            val writeError = state.error.takeIf { state.fileName != null }
            LaunchedEffect(state.transfer, state.readError, writeError) {
                if (state.transfer != FirmwareTransferState.Idle || writeError != null || state.readError != null) scroll.scrollTo(0)
            }
            Column(
                Modifier.widthIn(max = if (wide) 960.dp else 560.dp).fillMaxWidth()
                    .verticalScroll(scroll).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                FirmwareResult(state, onRetry)
                FilledTonalButton(
                    onClick = onEditor, enabled = state.canOpenEditor,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                ) {
                    Icon(painterResource(R.drawable.ic_edit), contentDescription = null, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.firmware_editor))
                }
                if (wide) {
                    Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            UsbCard(state, onManual, onInfo)
                            ReadCard(state, onRead)
                        }
                        Column(Modifier.weight(1f)) {
                            WriteCard(state, onWriteMemory, onSelect, onClear, onWrite, onPreserveCalibrations, openDetails)
                        }
                    }
                } else {
                    UsbCard(state, onManual, onInfo)
                    ReadCard(state, onRead)
                    WriteCard(state, onWriteMemory, onSelect, onClear, onWrite, onPreserveCalibrations, openDetails)
                }
            }
        }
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
    val file = state.file
    val token = state.writeConfirmation
    val name = state.fileName
    if (token != null && name != null) {
        AlertDialog(
            onDismissRequest = { onWriteAnswer(token, false) },
            title = { Text(stringResource(if (file == null) R.string.firmware_eeprom_question else R.string.firmware_write_question)) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(R.string.firmware_name, name))
                    if (file == null) {
                        Text(stringResource(R.string.firmware_file_details, "BIN", FirmwareMemory.Eeprom.size))
                        Text(stringResource(R.string.firmware_eeprom_overwrite))
                    } else {
                        file.version?.let { Text(stringResource(R.string.firmware_version, it)) }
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
private fun UsbCard(state: FirmwareToolsState, onManual: (Boolean) -> Unit, onInfo: () -> Unit) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
            FirmwareUsbStatus(state, onManual)
            state.signature?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
            TextButton(onClick = onInfo, enabled = state.canOperate) {
                Text(stringResource(R.string.firmware_boot_info))
            }
        }
    }
}

@Composable
internal fun FirmwareUsbStatus(state: FirmwareToolsState, onManual: (Boolean) -> Unit) {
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
    FirmwareCheckbox(stringResource(R.string.firmware_manual), state.manual, !state.busy, onManual)
}

@Composable
private fun ReadCard(state: FirmwareToolsState, onRead: (FirmwareMemory) -> Unit) {
    FirmwareMemory.entries.forEach { memory ->
        OutlinedButton(
            onClick = { onRead(memory) }, enabled = state.canOperate,
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
        ) {
            Icon(painterResource(R.drawable.ic_download), contentDescription = null, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(8.dp))
            Text(stringResource(R.string.firmware_read, memory.label))
        }
    }
}

@Composable
internal fun FirmwarePreserveCalibration(state: FirmwareToolsState, onPreserveCalibrations: (Boolean) -> Unit) {
    FirmwareCheckbox(
        stringResource(R.string.firmware_preserve_calibrations),
        state.preserveCalibrations, !state.busy, onPreserveCalibrations,
    )
    Text(stringResource(R.string.firmware_preserve_hint), style = MaterialTheme.typography.bodySmall)
}

@Composable
private fun WriteCard(
    state: FirmwareToolsState, onWriteMemory: (FirmwareMemory) -> Unit, onSelect: () -> Unit, onClear: () -> Unit, onWrite: () -> Unit,
    onPreserveCalibrations: (Boolean) -> Unit, onDetails: () -> Unit,
) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(stringResource(R.string.firmware_write_section), style = MaterialTheme.typography.titleMedium)
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                FirmwareMemory.entries.forEachIndexed { index, memory ->
                    SegmentedButton(
                        selected = state.writeMemory == memory, onClick = { onWriteMemory(memory) }, enabled = !state.busy,
                        shape = SegmentedButtonDefaults.itemShape(index, FirmwareMemory.entries.size),
                        label = { Text(memory.label) },
                    )
                }
            }
            val name = state.fileName
            if (state.error != null && (name == null || state.error == R.string.firmware_picker_failed)) {
                Text(stringResource(state.error), color = MaterialTheme.colorScheme.error)
            }
            if (state.loading) {
                LinearProgressIndicator(Modifier.fillMaxWidth())
                TextButton(onClick = onClear, enabled = !state.busy) { Text(stringResource(R.string.firmware_clear_file)) }
            } else if (name != null) {
                SelectedFile(name, state.file, !state.busy, onSelect, onClear, onDetails)
            } else {
                Text(
                    if (state.writeMemory == FirmwareMemory.Flash) "BIN · HEX · A90"
                    else stringResource(R.string.firmware_file_details, "BIN", FirmwareMemory.Eeprom.size),
                    style = MaterialTheme.typography.bodySmall,
                )
                OutlinedButton(onClick = onSelect, enabled = !state.busy, modifier = Modifier.fillMaxWidth()) {
                    Icon(painterResource(R.drawable.ic_folder), contentDescription = null, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.firmware_select_file))
                }
            }
            if (state.writeMemory == FirmwareMemory.Flash) {
                FirmwarePreserveCalibration(state, onPreserveCalibrations)
            }
            Button(
                onClick = onWrite, enabled = state.canOperate && name != null,
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
            ) {
                Text(stringResource(R.string.firmware_write))
            }
        }
    }
}

@Composable
private fun SelectedFile(
    name: String, file: FirmwareFileDetails?, enabled: Boolean, onSelect: () -> Unit, onClear: () -> Unit, onDetails: () -> Unit,
) {
    var menu by remember { mutableStateOf(false) }
    OutlinedCard(onClick = if (file == null) onSelect else onDetails, enabled = enabled, modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().padding(start = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                name, modifier = Modifier.weight(1f), style = MaterialTheme.typography.titleSmall,
                maxLines = 2, overflow = TextOverflow.Ellipsis,
            )
            Box {
                IconButton(onClick = { menu = true }, enabled = enabled) {
                    Icon(painterResource(R.drawable.ic_more), stringResource(R.string.firmware_file_actions))
                }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.firmware_replace_file)) },
                        onClick = { menu = false; onSelect() },
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.firmware_clear_file)) },
                        onClick = { menu = false; onClear() },
                    )
                }
            }
        }
        if (file == null) {
            Text(
                stringResource(R.string.firmware_file_details, "BIN", FirmwareMemory.Eeprom.size),
                Modifier.padding(start = 12.dp, bottom = 12.dp), style = MaterialTheme.typography.bodyMedium,
            )
            return@OutlinedCard
        }
        Column(Modifier.padding(horizontal = 12.dp)) {
            Text(
                stringResource(R.string.firmware_file_details, file.format, file.size) +
                    (file.version?.let { " · " + stringResource(R.string.firmware_version, it) } ?: ""),
                style = MaterialTheme.typography.bodyMedium,
            )
            Text(
                stringResource(if (file.crcVerified) R.string.firmware_crc_verified else R.string.firmware_crc_recalculated),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        TextButton(onClick = onDetails, enabled = enabled, modifier = Modifier.padding(start = 4.dp)) {
            Icon(painterResource(R.drawable.ic_info), contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text(stringResource(R.string.firmware_information_title))
        }
    }
}
