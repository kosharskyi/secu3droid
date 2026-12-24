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
import org.secu3.android.domain.firmware.FirmwareFileDetails
import org.secu3.android.domain.firmware.FirmwareTransferState
import org.secu3.android.ui.compose.LocalSecuPalette

@Composable
internal fun BoxWithConstraintsScope.FirmwareOperation(
    transfer: FirmwareTransferState.Active, file: FirmwareFileDetails?, preserveCalibrations: Boolean,
) {
    val phase = when (transfer) {
        FirmwareTransferState.ReadingInfo -> R.string.firmware_boot_info
        is FirmwareTransferState.Reading -> R.string.firmware_notification_read
        FirmwareTransferState.Saving -> R.string.firmware_saving
        FirmwareTransferState.Opening -> R.string.firmware_opening
        FirmwareTransferState.Starting -> R.string.firmware_starting
        is FirmwareTransferState.ReadingCalibrations -> R.string.firmware_reading_calibrations
        FirmwareTransferState.PreparingCalibrations -> R.string.firmware_preparing_calibrations
        is FirmwareTransferState.Writing -> R.string.firmware_writing
        FirmwareTransferState.Exiting -> R.string.firmware_exiting
    }
    val compact = maxHeight < 360.dp
    Column(
        Modifier.widthIn(max = 600.dp).fillMaxWidth().verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = if (compact) 8.dp else 20.dp),
        verticalArrangement = Arrangement.spacedBy(if (compact) 8.dp else 14.dp),
    ) {
        Text(stringResource(phase), style = MaterialTheme.typography.headlineSmall)
        when (transfer) {
            is FirmwareTransferState.Reading -> PageProgress(transfer.pages, BootLoader.PAGE_COUNT)
            is FirmwareTransferState.ReadingCalibrations -> PageProgress(transfer.pages, transfer.total)
            is FirmwareTransferState.Writing -> PageProgress(transfer.pages, BootLoader.APPLICATION_PAGES)
            FirmwareTransferState.Exiting -> PageProgress(BootLoader.APPLICATION_PAGES, BootLoader.APPLICATION_PAGES)
            else -> LinearProgressIndicator(Modifier.fillMaxWidth())
        }
        if (transfer != FirmwareTransferState.Saving) {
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
                stringResource(if (preserveCalibrations) R.string.firmware_preserve_mode else R.string.firmware_full_mode),
                style = MaterialTheme.typography.titleMedium,
            )
            file?.let { Text(it.name, style = MaterialTheme.typography.bodyMedium) }
        }
    }
}

@Composable
private fun PageProgress(pages: Int, total: Int) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        LinearProgressIndicator(progress = { pages.toFloat() / total }, modifier = Modifier.fillMaxWidth())
        Text(
            stringResource(R.string.firmware_page_progress, pages, total, pages * 100 / total),
            style = MaterialTheme.typography.titleMedium,
        )
    }
}

@Composable
internal fun FirmwareResult(state: FirmwareToolsState, onRetry: () -> Unit) {
    val transfer = state.transfer
    val error = state.readError ?: state.error.takeIf { state.file != null }
    val result = when {
        transfer == FirmwareTransferState.SaveFailed -> stringResource(R.string.firmware_save_failed)
        error != null -> stringResource(error)
        state.busy || state.loading -> return
        transfer == FirmwareTransferState.Saved -> stringResource(R.string.firmware_saved)
        transfer == FirmwareTransferState.Written -> stringResource(R.string.firmware_written)
        transfer == FirmwareTransferState.ServiceFailed -> stringResource(R.string.firmware_service_failed)
        transfer == FirmwareTransferState.CalibrationFailed -> stringResource(R.string.firmware_calibration_failed)
        transfer == FirmwareTransferState.ReadFailed -> stringResource(R.string.firmware_read_failed)
        transfer is FirmwareTransferState.WriteFailed && transfer.stage == FirmwareFailure.Operation ->
            stringResource(R.string.firmware_write_partial, transfer.pages, BootLoader.APPLICATION_PAGES)
        transfer is FirmwareTransferState.WriteFailed && transfer.stage == FirmwareFailure.Exit ->
            stringResource(R.string.firmware_write_exit_failed)
        transfer is FirmwareTransferState.WriteFailed -> FirmwareFailureText(transfer.stage)
        transfer is FirmwareTransferState.ConnectionFailed -> FirmwareFailureText(transfer.stage)
        transfer is FirmwareTransferState.InfoFailed && transfer.stage == FirmwareFailure.Operation -> stringResource(R.string.firmware_signature_failed)
        transfer is FirmwareTransferState.InfoFailed -> FirmwareFailureText(transfer.stage)
        else -> return
    }
    val success = error == null && (transfer == FirmwareTransferState.Saved || transfer == FirmwareTransferState.Written)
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
            if (transfer == FirmwareTransferState.SaveFailed) {
                Text(
                    stringResource(R.string.firmware_retry_hint),
                    modifier = Modifier.padding(top = 8.dp), style = MaterialTheme.typography.bodySmall,
                )
                TextButton(onClick = onRetry, enabled = !state.busy && !state.loading) {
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
    FirmwareFailure.Signature -> R.string.firmware_signature_failed
    FirmwareFailure.Operation -> R.string.firmware_read_failed
    FirmwareFailure.Exit -> R.string.firmware_exit_failed
})
