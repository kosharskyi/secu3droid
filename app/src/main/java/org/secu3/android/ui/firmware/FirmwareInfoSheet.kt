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
package org.secu3.android.ui.firmware

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TextButton
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import org.secu3.android.R
import org.secu3.android.domain.firmware.FirmwareFileDetails
import org.secu3.android.models.packets.input.FirmwareInfoPacket
import org.secu3.android.ui.compose.LocalSecuPalette
import org.secu3.android.ui.compose.SecuComposeTheme

@Composable
internal fun FirmwareInfoSheet(
    firmware: FirmwareInfoPacket?,
    onDismiss: () -> Unit,
) {
    FirmwareSheet(onDismiss) {
        if (firmware == null) {
            FirmwareLoadingState()
        } else {
            val (minor, major) = firmware.version
            Text(stringResource(R.string.firmware_version, "$major.$minor"), style = MaterialTheme.typography.titleMedium)
            key(major, minor, firmware.tag, firmware.options) { FirmwareCapabilities(firmware) }
        }
    }
}

@Composable
internal fun FirmwareFileInfoSheet(file: FirmwareFileDetails, onDismiss: () -> Unit) {
    FirmwareSheet(onDismiss) {
        Text(file.name, style = MaterialTheme.typography.titleMedium)
        Text(stringResource(R.string.firmware_image_size, file.size / 1024))
        Spacer(Modifier.height(12.dp))
        Text(stringResource(R.string.firmware_crc_stored, file.storedCrc), fontFamily = FontFamily.Monospace)
        Text(stringResource(R.string.firmware_crc_calculated, file.calculatedCrc), fontFamily = FontFamily.Monospace)
        if (file.options == null) {
            Text(stringResource(R.string.firmware_copy_only))
            return@FirmwareSheet
        }
        if (!file.crcVerified) {
            Text(
                stringResource(R.string.firmware_crc_recalculation_hint),
                modifier = Modifier.padding(top = 4.dp),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(Modifier.height(16.dp))
        Text(stringResource(R.string.firmware_version, checkNotNull(file.version)), style = MaterialTheme.typography.titleMedium)
        key(file) { FirmwareCapabilities(FirmwareInfoPacket(tag = file.tag, options = file.options)) }
    }
}

@Composable
private fun FirmwareSheet(onDismiss: () -> Unit, content: @Composable () -> Unit) {
    SecuComposeTheme {
        val maxSheetHeight = with(LocalDensity.current) {
            LocalWindowInfo.current.containerSize.height.toDp() * 0.9f
        }
        val scrollState = rememberScrollState()

        Surface(
            color = MaterialTheme.colorScheme.surface,
            shape = RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp),
            modifier = Modifier
                .widthIn(max = 640.dp)
                .fillMaxWidth()
                .heightIn(max = maxSheetHeight)
                .testTag("firmware-sheet"),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 16.dp)
                    .verticalScroll(scrollState),
            ) {
                FirmwareHeader(onDismiss = onDismiss)
                Spacer(modifier = Modifier.height(4.dp))

                content()
            }
        }
    }
}

@Composable
private fun FirmwareCapabilities(firmware: FirmwareInfoPacket) {
    Text(
        text = firmware.tag.ifBlank { stringResource(R.string.firmware_unknown_value) },
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        style = MaterialTheme.typography.bodyMedium,
        fontFamily = FontFamily.Monospace,
    )

    Spacer(modifier = Modifier.height(22.dp))

    val capabilities = remember(firmware.options) {
        with(firmware) {
            listOf(
                FirmwareCapability("OBD_SUPPORT", isObdSupported, R.string.fw_opt_obd_support),
                FirmwareCapability("ATMEGA1284", isATMEGA1284, R.string.fw_opt_atmega1284),
                FirmwareCapability("ODDFIRE_ALGO", isOddFireEnabled, R.string.fw_opt_oddfire_algo),
                FirmwareCapability("SPLIT_ANGLE", isSplitAngle, R.string.fw_opt_split_angle),
                FirmwareCapability("TPIC8101", isTPIC8101, R.string.fw_opt_tpic8101),
                FirmwareCapability("CAM_SYNC", isCamSyncSupported, R.string.fw_opt_cam_sync),
                FirmwareCapability("DWELL_CONTROL", isDwellControlSupported, R.string.fw_opt_dwell_control),
                FirmwareCapability("COOLINGFAN_PWM", isCoolingFanPwmEnabled, R.string.fw_opt_coolingfan_pwm),
                FirmwareCapability("REALTIME_TABLES", isRealTimeTablesEnabled, R.string.fw_opt_realtime_tables),
                FirmwareCapability("DEBUG_VARIABLES", isDebugVariablesEnabled, R.string.fw_opt_debug_variables),
                FirmwareCapability("PHASE_SENSOR", isPhaseSensorEnabled, R.string.fw_opt_phase_sensor),
                FirmwareCapability("PHASED_IGNITION", isPhasedIgnitionEnabled, R.string.fw_opt_phased_ignition),
                FirmwareCapability("FUEL_PUMP", isFuelPumpEnabled, R.string.fw_opt_fuel_pump),
                FirmwareCapability("THERMISTOR_CS", isThermistorCsEnabled, R.string.fw_opt_thermistor_cs),
                FirmwareCapability("SECU3T", isSecu3T, R.string.fw_opt_secu3t),
                FirmwareCapability("DIAGNOSTICS", isDiagnosticsEnabled, R.string.fw_opt_diagnostics),
                FirmwareCapability("HALL_OUTPUT", isHallOutputEnabled, R.string.fw_opt_hall_output),
                FirmwareCapability("REV9_BOARD", isRev9Board, R.string.fw_opt_rev9_board),
                FirmwareCapability("STROBOSCOPE", isStroboscopeEnabled, R.string.fw_opt_stroboscope),
                FirmwareCapability("SM_CONTROL", isSmControlEnabled, R.string.fw_opt_sm_control),
                FirmwareCapability("HALL_SYNC", isHallSyncEnabled, R.string.fw_opt_hall_sync),
                FirmwareCapability("CKPS_2CHIGN", isCkps2ChignEnabled, R.string.fw_opt_ckps_2chign),
                FirmwareCapability("FUEL_INJECT", isFuelInjectEnabled, R.string.fw_opt_fuel_inject),
                FirmwareCapability("GD_CONTROL", isGdControlEnabled, R.string.fw_opt_gd_control),
                FirmwareCapability("CARB_AFR", isCarbAfrEnabled, R.string.fw_opt_carb_afr),
                FirmwareCapability("CKPS_NPLUS1", isCkpsNplus1Enabled, R.string.fw_opt_ckps_nplus1),
            )
        }
    }
    var expanded by rememberSaveable { mutableStateOf(false) }
    var selectedLabel by rememberSaveable { mutableStateOf<String?>(null) }
    val (enabled, disabled) = capabilities.partition { it.enabled }
    val explain = { option: FirmwareCapability -> selectedLabel = option.label }
    Text(
        "${stringResource(R.string.firmware_enabled_capabilities)} (${enabled.size})",
        color = LocalSecuPalette.current.success,
        style = MaterialTheme.typography.labelLarge,
    )
    Spacer(Modifier.height(6.dp))
    if (enabled.isEmpty()) Text(stringResource(R.string.fw_none))
    else CapabilitySection(enabled, explain)

    if (disabled.isNotEmpty()) {
        val state = stringResource(if (expanded) R.string.fw_expanded else R.string.fw_collapsed)
        Spacer(Modifier.height(8.dp))
        Row(
            Modifier.fillMaxWidth().heightIn(min = 48.dp)
                .clickable(role = Role.Button) { expanded = !expanded }
                .semantics { stateDescription = state },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                stringResource(R.string.firmware_disabled_capabilities, disabled.size),
                Modifier.weight(1f),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.labelLarge,
            )
            Icon(painterResource(if (expanded) R.drawable.ic_expand_less else R.drawable.ic_expand_more), null)
        }
        AnimatedVisibility(visible = expanded) { CapabilitySection(disabled, explain) }
    }

    capabilities.find { it.label == selectedLabel }?.let { option ->
        CapabilityExplanation(option) { selectedLabel = null }
    }
}

@Composable
private fun CapabilityExplanation(option: FirmwareCapability, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(option.label) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    stringResource(if (option.enabled) R.string.fw_enabled else R.string.fw_disabled),
                    color = if (option.enabled) LocalSecuPalette.current.success else MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(stringResource(option.description))
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(android.R.string.ok)) } },
    )
}

@Composable
private fun FirmwareHeader(onDismiss: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = stringResource(R.string.firmware_information_title),
            color = MaterialTheme.colorScheme.onSurface,
            style = MaterialTheme.typography.titleLarge,
            modifier = Modifier.weight(1f),
        )
        IconButton(
            onClick = onDismiss,
            modifier = Modifier.size(48.dp),
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_close),
                contentDescription = stringResource(R.string.close),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CapabilitySection(capabilities: List<FirmwareCapability>, onExplain: (FirmwareCapability) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        capabilities.forEach { option ->
            CapabilityChip(option.label, option.enabled) { onExplain(option) }
        }
    }
}

@Composable
private fun CapabilityChip(label: String, enabled: Boolean, onClick: () -> Unit) {
    val state = stringResource(if (enabled) R.string.fw_enabled else R.string.fw_disabled)
    val action = stringResource(R.string.fw_explain)
    val shape = RoundedCornerShape(14.dp)
    Box(
        Modifier.testTag("firmware-capability-$label-${if (enabled) "enabled" else "disabled"}")
            .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
            .clickable(role = Role.Button, onClickLabel = action, onClick = onClick)
            .semantics { stateDescription = state },
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            color = if (enabled) LocalSecuPalette.current.onSuccessContainer else MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.labelMedium,
            fontFamily = FontFamily.Monospace,
            modifier = Modifier.clip(shape)
                .background(if (enabled) LocalSecuPalette.current.successContainer else MaterialTheme.colorScheme.surfaceVariant)
                .border(1.dp, MaterialTheme.colorScheme.outlineVariant, shape)
                .padding(horizontal = 12.dp, vertical = 7.dp),
        )
    }
}

@Composable
private fun FirmwareLoadingState() {
    Box(
        modifier = Modifier
            .testTag(FirmwareLoadingTag)
            .fillMaxWidth()
            .height(180.dp),
        contentAlignment = Alignment.Center,
    ) {
        CircularProgressIndicator(color = LocalSecuPalette.current.success)
    }
}

private data class FirmwareCapability(
    val label: String,
    val enabled: Boolean,
    val description: Int,
)

internal const val FirmwareLoadingTag = "firmware-loading"
