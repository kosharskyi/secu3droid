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
import org.secu3.android.domain.firmware.FlashState
import org.secu3.android.ui.compose.LocalSecuPalette

@Composable
internal fun BoxWithConstraintsScope.FirmwareOperation(
    flash: FlashState.Active, file: FirmwareFileDetails?, preserveCalibrations: Boolean,
) {
    val phase = when (flash) {
        FlashState.ReadingInfo -> R.string.firmware_boot_info
        is FlashState.Reading -> R.string.firmware_notification_read
        FlashState.Saving -> R.string.firmware_saving
        FlashState.Opening -> R.string.firmware_opening
        FlashState.Starting -> R.string.firmware_starting
        is FlashState.ReadingCalibrations -> R.string.firmware_reading_calibrations
        FlashState.PreparingCalibrations -> R.string.firmware_preparing_calibrations
        is FlashState.Writing -> R.string.firmware_writing
        FlashState.Exiting -> R.string.firmware_exiting
    }
    val compact = maxHeight < 360.dp
    Column(
        Modifier.widthIn(max = 600.dp).fillMaxWidth().verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = if (compact) 8.dp else 20.dp),
        verticalArrangement = Arrangement.spacedBy(if (compact) 8.dp else 14.dp),
    ) {
        Text(stringResource(phase), style = MaterialTheme.typography.headlineSmall)
        when (flash) {
            is FlashState.Reading -> PageProgress(flash.pages, BootLoader.PAGE_COUNT)
            is FlashState.ReadingCalibrations -> PageProgress(flash.pages, flash.total)
            is FlashState.Writing -> PageProgress(flash.pages, BootLoader.APPLICATION_PAGES)
            FlashState.Exiting -> PageProgress(BootLoader.APPLICATION_PAGES, BootLoader.APPLICATION_PAGES)
            else -> LinearProgressIndicator(Modifier.fillMaxWidth())
        }
        if (flash != FlashState.Saving) {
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
        if (flash is FlashState.WriteInProgress) {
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
    val flash = state.flash
    val error = state.readError ?: state.error.takeIf { state.file != null }
    val result = when {
        flash == FlashState.SaveFailed -> stringResource(R.string.firmware_save_failed)
        error != null -> stringResource(error)
        state.busy || state.loading -> return
        flash == FlashState.Saved -> stringResource(R.string.firmware_saved)
        flash == FlashState.Written -> stringResource(R.string.firmware_written)
        flash == FlashState.ServiceFailed -> stringResource(R.string.firmware_service_failed)
        flash == FlashState.CalibrationFailed -> stringResource(R.string.firmware_calibration_failed)
        flash == FlashState.ReadFailed -> stringResource(R.string.firmware_read_failed)
        flash is FlashState.WriteFailed && flash.stage == FirmwareFailure.Operation ->
            stringResource(R.string.firmware_write_partial, flash.pages, BootLoader.APPLICATION_PAGES)
        flash is FlashState.WriteFailed && flash.stage == FirmwareFailure.Exit ->
            stringResource(R.string.firmware_write_exit_failed)
        flash is FlashState.WriteFailed -> FirmwareFailureText(flash.stage)
        flash is FlashState.ConnectionFailed -> FirmwareFailureText(flash.stage)
        flash is FlashState.InfoFailed && flash.stage == FirmwareFailure.Operation -> stringResource(R.string.firmware_signature_failed)
        flash is FlashState.InfoFailed -> FirmwareFailureText(flash.stage)
        else -> return
    }
    val success = error == null && (flash == FlashState.Saved || flash == FlashState.Written)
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
            if (flash == FlashState.SaveFailed) {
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
