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

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import org.secu3.android.R
import org.secu3.android.connection.FirmwareFailure
import org.secu3.android.domain.firmware.BootLoader
import org.secu3.android.domain.firmware.FirmwareMemory
import org.secu3.android.domain.firmware.FirmwareTransferState
import org.secu3.android.ui.compose.LocalSecuPalette

@Composable
internal fun BoxWithConstraintsScope.FirmwareOperation(
    transfer: FirmwareTransferState.Active, state: FirmwareToolsState,
) {
    val phase = when (transfer) {
        FirmwareTransferState.ReadingInfo -> R.string.firmware_boot_info
        is FirmwareTransferState.Reading -> R.string.firmware_notification_read
        is FirmwareTransferState.ReadingEeprom -> R.string.firmware_reading_eeprom
        is FirmwareTransferState.WritingEeprom -> if (transfer.progress == null) R.string.firmware_eeprom_probing
            else R.string.firmware_writing_eeprom
        is FirmwareTransferState.Saving -> R.string.firmware_saving
        FirmwareTransferState.Opening -> R.string.firmware_opening
        FirmwareTransferState.Starting -> R.string.firmware_starting
        is FirmwareTransferState.ReadingCalibrations -> R.string.firmware_reading_calibrations
        FirmwareTransferState.PreparingCalibrations -> R.string.firmware_preparing_calibrations
        is FirmwareTransferState.Writing -> R.string.firmware_writing
        is FirmwareTransferState.Exiting -> R.string.firmware_exiting
    }
    val compact = maxHeight < 360.dp
    Column(
        Modifier.widthIn(max = 600.dp).fillMaxWidth().verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = if (compact) 8.dp else 20.dp),
        verticalArrangement = Arrangement.spacedBy(if (compact) 8.dp else 14.dp),
    ) {
        val title = if (transfer is FirmwareTransferState.Saving) stringResource(phase, transfer.memory.label) else stringResource(phase)
        Text(title, style = MaterialTheme.typography.headlineSmall)
        when (transfer) {
            is FirmwareTransferState.Reading -> TransferProgress(transfer.pages, BootLoader.PAGE_COUNT)
            is FirmwareTransferState.ReadingEeprom -> EepromProgress(transfer.progress, R.string.firmware_received_bytes)
            is FirmwareTransferState.WritingEeprom -> EepromProgress(transfer.progress, R.string.firmware_sent_bytes)
            is FirmwareTransferState.ReadingCalibrations -> TransferProgress(transfer.pages, transfer.total)
            is FirmwareTransferState.Writing -> TransferProgress(transfer.pages, BootLoader.APPLICATION_PAGES)
            is FirmwareTransferState.Exiting -> when (transfer.memory) {
                FirmwareMemory.Flash -> TransferProgress(BootLoader.APPLICATION_PAGES, BootLoader.APPLICATION_PAGES)
                FirmwareMemory.Eeprom -> TransferProgress(FirmwareMemory.Eeprom.size, FirmwareMemory.Eeprom.size, R.string.firmware_verified_bytes)
            }
            else -> LinearProgressIndicator(Modifier.fillMaxWidth())
        }
        if (transfer !is FirmwareTransferState.Saving) {
            Surface(
                shape = MaterialTheme.shapes.medium,
                color = LocalSecuPalette.current.warningContainer,
                contentColor = LocalSecuPalette.current.onWarningContainer,
            ) {
                Row(
                    Modifier.fillMaxWidth().padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Icon(painterResource(R.drawable.ic_warning), null, Modifier.size(24.dp))
                    Text(stringResource(R.string.firmware_read_warning), style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
        if (transfer is FirmwareTransferState.WriteInProgress) {
            Text(
                stringResource(when {
                    state.writeMemory == FirmwareMemory.Eeprom -> R.string.firmware_eeprom_mode
                    state.preserveCalibrations -> R.string.firmware_preserve_mode
                    else -> R.string.firmware_full_mode
                }),
                style = MaterialTheme.typography.titleMedium,
            )
            state.fileName?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
        }
    }
}

@Composable
private fun EepromProgress(progress: BootLoader.EepromProgress?, pending: Int) {
    when (progress) {
        null -> LinearProgressIndicator(Modifier.fillMaxWidth())
        is BootLoader.EepromProgress.Blocks ->
            TransferProgress(progress.verified, BootLoader.EEPROM_BLOCK_COUNT, R.string.firmware_block_progress)
        is BootLoader.EepromProgress.Classic -> TransferProgress(
            progress.bytes, FirmwareMemory.Eeprom.size, if (progress.confirmed) R.string.firmware_verified_bytes else pending,
        )
    }
}

@Composable
private fun TransferProgress(completed: Int, total: Int, text: Int = R.string.firmware_page_progress) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        LinearProgressIndicator(progress = { completed.toFloat() / total }, modifier = Modifier.fillMaxWidth())
        Text(
            stringResource(text, completed, total, completed * 100 / total),
            style = MaterialTheme.typography.titleMedium,
        )
    }
}

@Composable
internal fun FirmwareResult(state: FirmwareToolsState, onRetry: (FirmwareMemory) -> Unit, onHelp: () -> Unit) {
    val transfer = state.transfer
    val error = state.readError
    val result = when {
        state.readError != null -> stringResource(state.readError)
        transfer is FirmwareTransferState.SaveFailed -> stringResource(R.string.firmware_save_failed, transfer.memory.label)
        error != null -> stringResource(error)
        state.busy || state.loading -> return
        transfer == FirmwareTransferState.ReadIntoEditor -> stringResource(R.string.editor_read_success)
        transfer == FirmwareTransferState.InvalidEditorImage -> stringResource(R.string.editor_read_invalid)
        transfer is FirmwareTransferState.Saved -> stringResource(R.string.firmware_saved, transfer.memory.label)
        transfer is FirmwareTransferState.Written -> stringResource(R.string.firmware_written, transfer.memory.label)
        transfer is FirmwareTransferState.EepromWriteFailed -> stringResource(when (transfer) {
            FirmwareTransferState.EepromWriteFailed.Probe -> R.string.firmware_eeprom_probe_failed
            FirmwareTransferState.EepromWriteFailed.Blocks -> R.string.firmware_eeprom_partial
            FirmwareTransferState.EepromWriteFailed.Classic -> R.string.firmware_eeprom_unconfirmed
            FirmwareTransferState.EepromWriteFailed.Exit -> R.string.firmware_eeprom_exit_failed
        })
        transfer == FirmwareTransferState.ServiceFailed -> stringResource(R.string.firmware_service_failed)
        transfer == FirmwareTransferState.CalibrationFailed -> stringResource(R.string.firmware_calibration_failed)
        transfer is FirmwareTransferState.ReadFailed && transfer.stage == FirmwareFailure.Operation ->
            stringResource(R.string.firmware_read_failed, transfer.memory.label)
        transfer is FirmwareTransferState.ReadFailed -> FirmwareFailureText(transfer.stage)
        transfer is FirmwareTransferState.WriteFailed && transfer.stage == FirmwareFailure.Operation ->
            stringResource(R.string.firmware_write_partial, transfer.pages, BootLoader.APPLICATION_PAGES)
        transfer is FirmwareTransferState.WriteFailed && transfer.stage == FirmwareFailure.Exit ->
            stringResource(R.string.firmware_write_exit_failed)
        transfer is FirmwareTransferState.WriteFailed -> FirmwareFailureText(transfer.stage)
        transfer is FirmwareTransferState.InfoFailed -> FirmwareFailureText(transfer.stage)
        else -> return
    }
    val showHelp = error == null && when (transfer) {
        is FirmwareTransferState.InfoFailed -> transfer.stage == FirmwareFailure.Start ||
            transfer.stage == FirmwareFailure.Signature || transfer.stage == FirmwareFailure.Operation
        is FirmwareTransferState.ReadFailed -> transfer.stage == FirmwareFailure.Start
        is FirmwareTransferState.WriteFailed -> transfer.stage == FirmwareFailure.Start
        else -> false
    }
    val success = error == null && (transfer is FirmwareTransferState.Saved ||
        transfer == FirmwareTransferState.ReadIntoEditor || transfer is FirmwareTransferState.Written)
    Surface(
        modifier = Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite },
        shape = MaterialTheme.shapes.medium,
        color = if (success) LocalSecuPalette.current.successContainer else MaterialTheme.colorScheme.errorContainer,
        contentColor = if (success) LocalSecuPalette.current.onSuccessContainer else MaterialTheme.colorScheme.onErrorContainer,
    ) {
        Column(Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Icon(painterResource(if (success) R.drawable.ic_check_circle else R.drawable.ic_warning), null, Modifier.size(24.dp))
                Text(result, style = MaterialTheme.typography.bodyMedium)
            }
            if (showHelp) {
                TextButton(onClick = onHelp) { Text(stringResource(R.string.boot_help_action)) }
            }
            if (transfer is FirmwareTransferState.SaveFailed) {
                Text(
                    stringResource(R.string.firmware_retry_hint),
                    modifier = Modifier.padding(top = 8.dp), style = MaterialTheme.typography.bodySmall,
                )
                TextButton(onClick = { onRetry(transfer.memory) }, enabled = !state.busy && !state.loading) {
                    Text(stringResource(R.string.firmware_retry_save))
                }
            }
        }
    }
}

@Composable
private fun FirmwareFailureText(stage: FirmwareFailure): String = stringResource(when (stage) {
    FirmwareFailure.Open -> R.string.firmware_read_device_error
    FirmwareFailure.Start -> R.string.firmware_start_failed
    FirmwareFailure.Signature, FirmwareFailure.Operation -> R.string.firmware_signature_failed
    FirmwareFailure.Exit -> R.string.firmware_exit_failed
})
