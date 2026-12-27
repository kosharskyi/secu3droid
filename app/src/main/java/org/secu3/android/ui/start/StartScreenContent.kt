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
package org.secu3.android.ui.start

import androidx.compose.foundation.clickable
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.IconButton
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import org.secu3.android.R
import org.secu3.android.ui.appupdate.AppUpdateIndicator
import org.secu3.android.ui.compose.ConfirmationDialog
import org.secu3.android.ui.compose.SecuComposeTheme

data class StartBluetoothDevice(val id: String, val name: String)

enum class BluetoothPermissionStep { RATIONALE, REQUESTING, SETTINGS, IN_SETTINGS }

data class StartScreenState(
    val connecting: Boolean = false,
    val usbDeviceDetected: Boolean = false,
    val usbSelected: Boolean = usbDeviceDetected,
    val usbAwaitingEcu: Boolean = false,
    val bluetoothDevices: List<StartBluetoothDevice>? = null,
    val bluetoothPermissionStep: BluetoothPermissionStep? = null,
    val bluetoothPermissionRequestId: Long = 0,
)

data class StartScreenActions(
    val onConnectOrCancel: (currentlyConnecting: Boolean) -> Unit = {},
    val onUsbSelected: (Boolean) -> Unit = {},
    val onLogs: () -> Unit = {},
    val onDashboards: () -> Unit = {},
    val onFirmware: () -> Unit = {},
    val onSettings: () -> Unit = {},
    val onAppUpdate: (() -> Unit)? = null,
    val onBluetoothDeviceSelected: (id: String) -> Unit = {},
    val onBluetoothSheetDismissed: () -> Unit = {},
    val onOpenBluetoothSettings: () -> Unit = {},
    val onPermissionConfirmed: () -> Unit = {},
    val onPermissionCancelled: () -> Unit = {},
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StartScreenContent(
    state: StartScreenState,
    actions: StartScreenActions,
    modifier: Modifier = Modifier,
) {
    SecuComposeTheme {
        Surface(modifier = modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Box(Modifier.fillMaxSize().systemBarsPadding()) {
                BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
                    val wide = maxWidth >= 600.dp || (maxWidth >= 480.dp && maxWidth > maxHeight)
                    Column(
                        modifier = Modifier.widthIn(max = if (wide) 960.dp else 480.dp)
                            .fillMaxWidth().verticalScroll(rememberScrollState()).heightIn(min = maxHeight),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Row(Modifier.align(Alignment.End), verticalAlignment = Alignment.CenterVertically) {
                            actions.onAppUpdate?.let { AppUpdateIndicator(it) }
                            IconButton(
                                onClick = actions.onSettings,
                                modifier = Modifier.size(64.dp).testTag("start-settings"),
                            ) {
                                Icon(
                                    painterResource(R.drawable.ic_settings),
                                    contentDescription = stringResource(R.string.title_activity_settings),
                                )
                            }
                        }
                        Spacer(Modifier.weight(1f))
                        if (wide) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                                    StartConnection(state, actions)
                                }
                                StartTools(actions, wide = true, modifier = Modifier.weight(1f))
                            }
                            Spacer(Modifier.weight(1f))
                        } else {
                            StartConnection(state, actions)
                            Spacer(Modifier.weight(1f))
                            StartTools(actions, wide = false)
                        }
                    }
                }
                state.bluetoothDevices?.let { devices ->
                    ModalBottomSheet(
                        onDismissRequest = actions.onBluetoothSheetDismissed,
                        sheetState = rememberModalBottomSheetState(
                            skipPartiallyExpanded = LocalConfiguration.current.screenHeightDp < 480,
                        ),
                        modifier = Modifier.testTag("bluetooth-device-sheet"),
                    ) {
                        Column(
                            Modifier.fillMaxWidth().fillMaxHeight().testTag("bluetooth-device-sheet-content"),
                        ) {
                            Text(
                                text = stringResource(R.string.bluetooth_paired_devices),
                                style = MaterialTheme.typography.titleLarge,
                                modifier = Modifier.padding(horizontal = 16.dp).padding(bottom = 16.dp),
                            )
                            HorizontalDivider()
                            LazyColumn(Modifier.fillMaxWidth().weight(1f).testTag("bluetooth-device-list")) {
                                items(devices, key = { it.id }) { device ->
                                    ListItem(
                                        leadingContent = {
                                            Icon(painterResource(R.drawable.ic_bluetooth), contentDescription = null)
                                        },
                                        headlineContent = { Text(device.name.ifBlank { stringResource(R.string.unknown_device) }) },
                                        supportingContent = { Text(device.id) },
                                        modifier = Modifier.clickable { actions.onBluetoothDeviceSelected(device.id) },
                                    )
                                    HorizontalDivider(Modifier.padding(horizontal = 16.dp))
                                }
                                item {
                                    Column(Modifier.fillMaxWidth().padding(20.dp)) {
                                        if (devices.isEmpty()) {
                                            Text(
                                                stringResource(R.string.bluetooth_no_paired_devices),
                                                style = MaterialTheme.typography.titleMedium,
                                                modifier = Modifier.padding(bottom = 8.dp),
                                            )
                                        }
                                        Text(
                                            stringResource(if (devices.isEmpty()) R.string.bluetooth_pair_first else R.string.bluetooth_pair_missing),
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                        Button(
                                            onClick = actions.onOpenBluetoothSettings,
                                            modifier = Modifier.padding(top = 16.dp).fillMaxWidth(),
                                        ) {
                                            Text(stringResource(R.string.bluetooth_open_settings), textAlign = TextAlign.Center)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
                val step = state.bluetoothPermissionStep
                if (step == BluetoothPermissionStep.RATIONALE || step == BluetoothPermissionStep.SETTINGS) {
                    val settings = step == BluetoothPermissionStep.SETTINGS
                    ConfirmationDialog(
                        title = R.string.permission_rationale_title,
                        message = if (settings) R.string.bluetooth_nearby_settings else R.string.permission_rationale_message,
                        confirmLabel = if (settings) R.string.open_settings else R.string.bluetooth_permission_continue,
                        onConfirm = actions.onPermissionConfirmed,
                        onCancel = actions.onPermissionCancelled,
                    )
                }
            }
        }
    }
}

@Composable
private fun StartConnection(state: StartScreenState, actions: StartScreenActions) {
    CircularButton(
        textNormal = stringResource(R.string.connect),
        textInProgress = stringResource(android.R.string.cancel),
        progressDescription = stringResource(R.string.status_connecting),
        isInProgress = state.connecting,
        onClick = { actions.onConnectOrCancel(state.connecting) },
        size = 200.dp,
        borderColor = MaterialTheme.colorScheme.outlineVariant,
        progressSegmentColor = MaterialTheme.colorScheme.primary,
        textColor = MaterialTheme.colorScheme.onSurface,
        borderWidth = 2.dp,
        progressSegmentWidth = 6.dp,
        modifier = Modifier.testTag("start-connect-button"),
    )
    // The idle ring and switch track are inset by 2 dp and 8 dp respectively.
    Box(
        modifier = Modifier.fillMaxWidth().heightIn(min = 64.dp).padding(top = 16.dp - 2.dp - 8.dp),
        contentAlignment = Alignment.TopCenter,
    ) {
        if (state.usbDeviceDetected) {
            val enabled = !state.connecting
            val colors = MaterialTheme.colorScheme
            Row(verticalAlignment = Alignment.CenterVertically) {
                TransportLabel("USB", state.usbSelected, enabled) { actions.onUsbSelected(true) }
                Switch(
                    checked = !state.usbSelected,
                    onCheckedChange = { actions.onUsbSelected(!it) },
                    enabled = enabled,
                    modifier = Modifier.semantics { stateDescription = if (state.usbSelected) "USB" else "BT" },
                    thumbContent = { Spacer(Modifier.size(SwitchDefaults.IconSize)) },
                    colors = SwitchDefaults.colors(
                        uncheckedTrackColor = colors.primary,
                        uncheckedThumbColor = colors.onPrimary,
                        uncheckedBorderColor = colors.primary,
                    ),
                )
                TransportLabel("BT", !state.usbSelected, enabled) { actions.onUsbSelected(false) }
            }
        }
    }
    if (state.usbAwaitingEcu) {
        Text(
            stringResource(R.string.usb_ignition_required),
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun TransportLabel(label: String, selected: Boolean, enabled: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier.selectable(selected = selected, enabled = enabled, onClick = onClick)
            .size(48.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun StartTools(actions: StartScreenActions, wide: Boolean, modifier: Modifier = Modifier) {
    Column(modifier.padding(horizontal = 20.dp, vertical = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(stringResource(R.string.start_tools), style = MaterialTheme.typography.titleMedium)
        if (wide) {
            ToolButton(R.drawable.ic_log_file, R.string.logs_title, actions.onLogs, Modifier.fillMaxWidth().testTag("start-logs"), wide)
            ToolButton(R.drawable.ic_ecu, R.string.start_firmware, actions.onFirmware, Modifier.fillMaxWidth().testTag("start-firmware"), wide)
        } else {
            Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                val tile = Modifier.weight(1f).fillMaxHeight()
                ToolButton(R.drawable.ic_log_file, R.string.logs_title, actions.onLogs, tile.testTag("start-logs"), wide)
                ToolButton(R.drawable.ic_ecu, R.string.start_firmware, actions.onFirmware, tile.testTag("start-firmware"), wide)
            }
        }
        ToolButton(
            R.drawable.ic_dashboard, R.string.start_dashboards, actions.onDashboards,
            Modifier.fillMaxWidth().testTag("start-dashboards"), wide,
        )
    }
}

@Composable
private fun ToolButton(icon: Int, label: Int, onClick: (() -> Unit)?, modifier: Modifier, wide: Boolean) {
    FilledTonalButton(
        onClick = onClick ?: {},
        enabled = onClick != null,
        modifier = modifier.heightIn(min = if (wide) 60.dp else 88.dp),
        shape = MaterialTheme.shapes.large,
        contentPadding = PaddingValues(12.dp),
    ) {
        if (wide) {
            Icon(painterResource(icon), contentDescription = null, modifier = Modifier.size(24.dp))
            Text(stringResource(label), Modifier.weight(1f).padding(start = 12.dp))
        } else {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(painterResource(icon), contentDescription = null, modifier = Modifier.size(28.dp))
                Text(stringResource(label), textAlign = TextAlign.Center)
            }
        }
    }
}
