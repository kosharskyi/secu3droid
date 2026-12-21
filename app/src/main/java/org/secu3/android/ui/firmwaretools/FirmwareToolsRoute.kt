package org.secu3.android.ui.firmwaretools

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavBackStackEntry
import org.secu3.android.ui.MainActivity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.usb.UsbManager
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.platform.LocalContext
import org.secu3.android.ui.compose.SecuTopAppBar
import org.secu3.android.R

@Composable
internal fun FirmwareToolsRoute(entry: NavBackStackEntry, activity: MainActivity, onBack: () -> Unit) {
    val vm: FirmwareToolsViewModel = viewModel(
        viewModelStoreOwner = entry,
        factory = activity.defaultViewModelProviderFactory,
        extras = entry.defaultViewModelCreationExtras,
    )
    val state by vm.state.collectAsStateWithLifecycle()
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) vm.selectFile(uri)
    }
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(context, lifecycle, vm) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) { vm.refreshUsb() }
        }
        val filter = IntentFilter().apply {
            addAction(UsbManager.ACTION_USB_DEVICE_ATTACHED)
            addAction(UsbManager.ACTION_USB_DEVICE_DETACHED)
        }
        ContextCompat.registerReceiver(context, receiver, filter, ContextCompat.RECEIVER_EXPORTED)
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) vm.refreshUsb()
        }
        lifecycle.addObserver(observer)
        onDispose {
            lifecycle.removeObserver(observer)
            context.unregisterReceiver(receiver)
        }
    }
    FirmwareToolsScreen(state, onBack, { picker.launch(arrayOf("*/*")) }, vm::clearFile)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun FirmwareToolsScreen(state: FirmwareToolsState, onBack: () -> Unit, onSelect: () -> Unit, onClear: () -> Unit) {
    Scaffold(topBar = {
        SecuTopAppBar(title = stringResource(R.string.start_firmware), onNavigateUp = onBack)
    }) { padding ->
        BoxWithConstraints(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.TopCenter) {
            val wide = maxWidth >= 600.dp
            val content = Modifier.widthIn(max = 960.dp).fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp)
            if (wide) {
                Row(content, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        UsbCard(state)
                        ReadCard()
                    }
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        FileCard(state, onSelect, onClear)
                    }
                }
            } else {
                Column(content, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    UsbCard(state)
                    ReadCard()
                    FileCard(state, onSelect, onClear)
                }
            }
        }
    }
}

@Composable
private fun UsbCard(state: FirmwareToolsState) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.firmware_usb_title), style = MaterialTheme.typography.titleMedium)
            Text(when {
                state.usbUnavailable -> stringResource(R.string.firmware_usb_unavailable)
                state.usb.isEmpty() -> stringResource(R.string.firmware_usb_absent)
                else -> state.usb.joinToString("\n")
            })
        }
    }
}

@Composable
private fun FileCard(state: FirmwareToolsState, onSelect: () -> Unit, onClear: () -> Unit) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.firmware_write_section), style = MaterialTheme.typography.titleMedium)
            Text("BIN · HEX · A90", style = MaterialTheme.typography.bodySmall)
            if (state.loading) CircularProgressIndicator()
            state.file?.let {
                Text(stringResource(R.string.firmware_name, it.name))
                Text(stringResource(R.string.firmware_file_details, it.format, it.size))
                Text(stringResource(R.string.firmware_valid_platform))
                if (it.tag.isNotBlank()) Text(stringResource(R.string.firmware_tag, it.tag))
                Text(stringResource(R.string.firmware_version, it.version))
            }
            state.error?.let { Text(stringResource(it), color = MaterialTheme.colorScheme.error) }
            Button(onClick = onSelect) {
                Text(stringResource(if (state.file == null) R.string.firmware_select_file else R.string.firmware_replace_file))
            }
            if (state.file != null || state.error != null || state.loading) {
                TextButton(onClick = onClear) { Text(stringResource(R.string.firmware_clear_file)) }
            }
            OutlinedButton(onClick = {}, enabled = false, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.firmware_write))
            }
        }
    }
}

@Composable
private fun ReadCard() {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            Text(stringResource(R.string.firmware_read_section), style = MaterialTheme.typography.titleMedium)
            OutlinedButton(onClick = {}, enabled = false, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.firmware_read))
            }
        }
    }
}
