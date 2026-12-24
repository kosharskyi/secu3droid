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
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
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
import org.secu3.android.connection.FirmwareFailure
import org.secu3.android.R
import org.secu3.android.domain.firmware.BootLoader
import org.secu3.android.domain.firmware.FirmwareExportFormat
import org.secu3.android.domain.firmware.FlashState
import org.secu3.android.ui.MainActivity
import org.secu3.android.ui.compose.LocalSecuPalette
import org.secu3.android.ui.compose.SecuTopAppBar

@Composable
internal fun FirmwareToolsRoute(entry: NavBackStackEntry, activity: MainActivity, onBack: () -> Unit) {
    val vm: FirmwareToolsViewModel = viewModel(
        viewModelStoreOwner = entry,
        factory = activity.defaultViewModelProviderFactory,
        extras = entry.defaultViewModelCreationExtras,
    )
    val baseState by vm.state.collectAsStateWithLifecycle()
    val flash by vm.flash.collectAsStateWithLifecycle()
    val signature by vm.signature.collectAsStateWithLifecycle()
    val state = baseState.copy(flash = flash, signature = signature, busy = baseState.busy || flash is FlashState.Active)
    androidx.lifecycle.compose.LifecycleResumeEffect(vm) {
        vm.setVisible(true)
        onPauseOrDispose { vm.setVisible(false) }
    }
    val back = { if (vm.canLeave()) onBack() }
    BackHandler(onBack = back)
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) vm.selectFile(uri)
    }
    var format by rememberSaveable { mutableStateOf(FirmwareExportFormat.Bin) }
    var retry by rememberSaveable { mutableStateOf(false) }
    var choosing by rememberSaveable { mutableStateOf(false) }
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
    val destination = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        vm.destinationResult(uri, format, retry)?.let(::requestPermission)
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
    FirmwareToolsScreen(state, back, { picker.launch(arrayOf("*/*")) }, vm::clearFile,
        onRead = { retry = false; choosing = true },
        onRetry = { retry = true; choosing = true }, onManual = vm::setManual,
        onInfo = { vm.beginInfo()?.let(::requestPermission) },
        onPreserveCalibrations = vm::setPreserveCalibrations,
        onWrite = vm::beginWrite,
        onWriteAnswer = { token, confirmed -> vm.answerWrite(token, confirmed)?.let(::requestPermission) })
    if (choosing) {
        AlertDialog(onDismissRequest = { choosing = false },
            title = { Text(stringResource(R.string.firmware_export_format)) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()).selectableGroup()) {
                    FirmwareExportFormat.entries.forEach { item ->
                        Row(
                            Modifier.fillMaxWidth().heightIn(min = 48.dp).selectable(
                                selected = format == item, role = Role.RadioButton, onClick = { format = item },
                            ),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(selected = format == item, onClick = null)
                            Text(item.extension.uppercase(), Modifier.padding(start = 12.dp))
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = {
                choosing = false
                if (vm.beginDestination(format, retry)) {
                    try { destination.launch("SECU-3-FLASH.${format.extension}") }
                    catch (_: android.content.ActivityNotFoundException) { vm.destinationLaunchFailed() }
                }
            }) { Text(stringResource(R.string.firmware_destination)) } },
            dismissButton = { TextButton(onClick = { choosing = false }) { Text(stringResource(android.R.string.cancel)) } })
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun FirmwareToolsScreen(
    state: FirmwareToolsState, onBack: () -> Unit, onSelect: () -> Unit, onClear: () -> Unit,
    onRead: () -> Unit = {}, onRetry: () -> Unit = {}, onManual: (Boolean) -> Unit = {},
    onInfo: () -> Unit = {}, onWrite: () -> Unit = {},
    onPreserveCalibrations: (Boolean) -> Unit = {},
    onWriteAnswer: (String, Boolean) -> Unit = { _, _ -> },
) {
    Scaffold(topBar = {
        SecuTopAppBar(title = stringResource(R.string.start_firmware), onNavigateUp = onBack.takeUnless { state.flash is FlashState.Active })
    }) { padding ->
        BoxWithConstraints(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.TopCenter) {
            val wide = maxWidth >= 600.dp
            val content = Modifier.widthIn(max = 960.dp).fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp)
            if (wide) {
                Row(content, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        UsbCard(state, onManual, onInfo)
                        ReadCard(state, onRead, onRetry)
                    }
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        FileCard(state, onSelect, onClear, onWrite, onPreserveCalibrations)
                    }
                }
            } else {
                Column(content, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    UsbCard(state, onManual, onInfo)
                    ReadCard(state, onRead, onRetry)
                    FileCard(state, onSelect, onClear, onWrite, onPreserveCalibrations)
                }
            }
        }
    }
    val token = state.writeConfirmation
    val file = state.file
    if (token != null && file != null) {
        AlertDialog(
            onDismissRequest = { onWriteAnswer(token, false) },
            title = { Text(stringResource(R.string.firmware_write_question)) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(R.string.firmware_name, file.name))
                    file.version?.let { Text(stringResource(R.string.firmware_version, it)) }
                    Text(stringResource(if (state.preserveCalibrations) R.string.firmware_preserve_write else R.string.firmware_full_write))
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
private fun FirmwareCheckbox(text: String, checked: Boolean, enabled: Boolean, onChange: (Boolean) -> Unit) {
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
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.firmware_usb_title), style = MaterialTheme.typography.titleMedium)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (state.usbDeviceCount == 1) {
                    Box(Modifier.size(10.dp).background(LocalSecuPalette.current.success, CircleShape))
                }
                Text(stringResource(when (state.usbDeviceCount) {
                    null -> R.string.firmware_usb_unavailable
                    0 -> R.string.firmware_usb_absent
                    1 -> R.string.firmware_usb_detected
                    else -> R.string.firmware_single_adapter
                }))
            }
            FirmwareCheckbox(stringResource(R.string.firmware_manual), state.manual, !state.busy, onManual)
            Text(stringResource(R.string.firmware_manual_hint), style = MaterialTheme.typography.bodySmall)
            state.signature?.let { Text(it) }
            if (state.flash == FlashState.ServiceFailed) {
                Text(stringResource(R.string.firmware_service_failed), color = MaterialTheme.colorScheme.error)
            }
            if (state.flash == FlashState.ReadingInfo) LinearProgressIndicator(Modifier.fillMaxWidth())
            (state.flash as? FlashState.InfoFailed)?.let {
                FirmwareFailureText(it.stage)
            }
            OutlinedButton(onClick = onInfo, enabled = state.canOperate) {
                Text(stringResource(R.string.firmware_boot_info))
            }
        }
    }
}

@Composable
private fun FileCard(
    state: FirmwareToolsState, onSelect: () -> Unit, onClear: () -> Unit, onWrite: () -> Unit,
    onPreserveCalibrations: (Boolean) -> Unit,
) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.firmware_write_section), style = MaterialTheme.typography.titleMedium)
            Text("BIN · HEX · A90", style = MaterialTheme.typography.bodySmall)
            if (state.loading) CircularProgressIndicator()
            state.file?.let {
                Text(stringResource(R.string.firmware_name, it.name))
                Text(stringResource(R.string.firmware_file_details, it.format, it.size))
                Text(stringResource(if (it.crcVerified) R.string.firmware_crc_verified else R.string.firmware_crc_recalculated))
                if (it.tag.isNotBlank()) Text(stringResource(R.string.firmware_tag, it.tag))
                it.version?.let { version -> Text(stringResource(R.string.firmware_version, version)) }
            }
            if (state.file == null) state.error?.let { Text(stringResource(it), color = MaterialTheme.colorScheme.error) }
            Button(onClick = onSelect, enabled = !state.busy) {
                Text(stringResource(if (state.file == null) R.string.firmware_select_file else R.string.firmware_replace_file))
            }
            if (state.file != null || state.error != null || state.loading) {
                TextButton(onClick = onClear, enabled = !state.busy) { Text(stringResource(R.string.firmware_clear_file)) }
            }
            FirmwareCheckbox(
                stringResource(R.string.firmware_preserve_calibrations),
                state.preserveCalibrations, !state.busy, onPreserveCalibrations,
            )
            Text(stringResource(R.string.firmware_preserve_hint), style = MaterialTheme.typography.bodySmall)
            if (state.file != null) WriteStatus(state.flash, state.error)
            OutlinedButton(onClick = onWrite, enabled = state.canOperate && state.file != null, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.firmware_write))
            }
        }
    }
}

@Composable
private fun PageProgress(pages: Int, total: Int) {
    LinearProgressIndicator(progress = { pages.toFloat() / total }, modifier = Modifier.fillMaxWidth())
    Text("$pages / $total")
}

@Composable
private fun WriteStatus(flash: FlashState, error: Int?) {
    if (error == null && flash !is FlashState.WriteInProgress && flash !is FlashState.WriteResult) return
    val requester = remember { BringIntoViewRequester() }
    LaunchedEffect(flash::class, error) { requester.bringIntoView() }
    Column(Modifier.fillMaxWidth().bringIntoViewRequester(requester), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        when {
            error != null -> Text(stringResource(error), color = MaterialTheme.colorScheme.error)
            flash is FlashState.WriteInProgress -> {
                when (flash) {
                    is FlashState.ReadingCalibrations -> PageProgress(flash.pages, flash.total)
                    is FlashState.Writing -> PageProgress(flash.pages, BootLoader.APPLICATION_PAGES)
                    FlashState.Exiting -> PageProgress(BootLoader.APPLICATION_PAGES, BootLoader.APPLICATION_PAGES)
                    else -> LinearProgressIndicator(Modifier.fillMaxWidth())
                }
                Text(stringResource(when (flash) {
                    FlashState.Opening -> R.string.firmware_opening
                    FlashState.Starting -> R.string.firmware_starting
                    is FlashState.ReadingCalibrations -> R.string.firmware_reading_calibrations
                    FlashState.PreparingCalibrations -> R.string.firmware_preparing_calibrations
                    is FlashState.Writing -> R.string.firmware_writing
                    FlashState.Exiting -> R.string.firmware_exiting
                }))
                Text(stringResource(R.string.firmware_read_warning))
            }
            flash == FlashState.Written -> Text(stringResource(R.string.firmware_written), color = LocalSecuPalette.current.success)
            flash == FlashState.CalibrationFailed -> Text(stringResource(R.string.firmware_calibration_failed), color = MaterialTheme.colorScheme.error)
            flash is FlashState.WriteFailed -> when (flash.stage) {
                FirmwareFailure.Operation -> Text(
                    stringResource(R.string.firmware_write_partial, flash.pages, BootLoader.APPLICATION_PAGES),
                    color = MaterialTheme.colorScheme.error,
                )
                FirmwareFailure.Exit -> Text(stringResource(R.string.firmware_write_exit_failed), color = MaterialTheme.colorScheme.error)
                else -> FirmwareFailureText(flash.stage)
            }
        }
    }
}

@Composable
private fun ReadCard(state: FirmwareToolsState, onRead: () -> Unit, onRetry: () -> Unit) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.firmware_read_section), style = MaterialTheme.typography.titleMedium)
            (state.flash as? FlashState.Reading)?.let {
                PageProgress(it.pages, BootLoader.PAGE_COUNT)
                Text(stringResource(R.string.firmware_read_warning))
            }
            if (state.flash == FlashState.Saving) {
                LinearProgressIndicator(Modifier.fillMaxWidth())
                Text(stringResource(R.string.firmware_saving))
            }
            if (state.flash == FlashState.Saved && state.readError == null && !state.busy) Text(stringResource(R.string.firmware_saved))
            (state.flash as? FlashState.ConnectionFailed)?.let {
                FirmwareFailureText(it.stage)
            }
            if (state.flash == FlashState.ReadFailed) Text(stringResource(R.string.firmware_read_failed), color = MaterialTheme.colorScheme.error)
            if (state.flash == FlashState.SaveFailed) {
                Text(stringResource(R.string.firmware_save_failed), color = MaterialTheme.colorScheme.error)
                TextButton(onClick = onRetry, enabled = !state.busy && !state.loading) { Text(stringResource(R.string.firmware_retry_save)) }
            }
            state.readError?.let { Text(stringResource(it), color = MaterialTheme.colorScheme.error) }
            OutlinedButton(onClick = onRead, enabled = state.canOperate, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.firmware_read))
            }
        }
    }
}

@Composable
private fun FirmwareFailureText(stage: FirmwareFailure) {
    Text(stringResource(when (stage) {
        FirmwareFailure.Open -> R.string.firmware_read_device_error
        FirmwareFailure.Start -> R.string.firmware_start_failed
        FirmwareFailure.Signature -> R.string.firmware_signature_failed
        FirmwareFailure.Operation -> R.string.firmware_read_failed
        FirmwareFailure.Exit -> R.string.firmware_exit_failed
    }), color = MaterialTheme.colorScheme.error)
}
