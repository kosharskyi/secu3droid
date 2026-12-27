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

import androidx.compose.runtime.*
import androidx.compose.ui.test.*
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.Modifier
import androidx.compose.foundation.layout.fillMaxSize
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.secu3.android.R
import org.secu3.android.connection.FirmwareFailure
import org.secu3.android.domain.firmware.BootLoader
import org.secu3.android.domain.firmware.FirmwareMemory
import org.secu3.android.domain.firmware.FirmwareTransferState
import org.secu3.android.domain.firmware.FirmwareFileDetails
import org.secu3.android.ui.compose.SecuComposeTheme

class FirmwareToolsScreenTest {
    @get:Rule val compose = createComposeRule()

    @OptIn(ExperimentalTestApi::class)
    @Test fun flashReadDestinationChangesOnlyOnConfirmationAcrossWindowSizes() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        var window by mutableStateOf(DpSize(360.dp, 800.dp))
        var result: Boolean? = null
        compose.setContent {
            DeviceConfigurationOverride(DeviceConfigurationOverride.ForcedSize(window)) {
                SecuComposeTheme { FlashReadDestinationDialog({}, { result = it }) }
            }
        }
        val open = compose.onNodeWithText(context.getString(R.string.firmware_read_open))
        val backup = compose.onNodeWithText(context.getString(R.string.firmware_read, "FLASH"))
        val confirm = compose.onNodeWithText(context.getString(R.string.firmware_continue))
        open.assertIsSelected()
        for (size in listOf(DpSize(360.dp, 800.dp), DpSize(800.dp, 360.dp),
            DpSize(800.dp, 1280.dp), DpSize(1280.dp, 800.dp))) {
            compose.runOnIdle { window = size }
            backup.performScrollTo().assertIsDisplayed().performClick()
            backup.assertIsSelected()
            assertEquals(null, result)
            open.performScrollTo().assertIsDisplayed().performClick()
        }
        confirm.performClick()
        assertEquals(false, result)
        backup.performScrollTo().performClick()
        confirm.performClick()
        assertEquals(true, result)
    }

    @OptIn(ExperimentalTestApi::class)
    @Test fun selectedFileDetailsSurviveResizeAndStaySeparateFromMenu() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val file = FirmwareFileDetails(
            "SECU-3_" + "long-file_".repeat(12) + ".hex", "HEX", 131072, "SECU-3 " + "X".repeat(45), "5.0",
            storedCrc = 0, calculatedCrc = 0xEA01, options = 0x306DF7A3,
        )
        var state by mutableStateOf(FirmwareToolsState(file = file))
        var window by mutableStateOf(DpSize(360.dp, 800.dp))
        var replacements = 0
        compose.setContent {
            DeviceConfigurationOverride(DeviceConfigurationOverride.ForcedSize(window)) {
                SecuComposeTheme { FirmwareToolsScreen(state, {}, {}, {}, onOpen = { replacements++ }) }
            }
        }
        compose.onNodeWithContentDescription(context.getString(R.string.firmware_file_actions)).performScrollTo().performClick()
        compose.onNodeWithTag("firmware-sheet", useUnmergedTree = true).assertDoesNotExist()
        compose.onNodeWithText(context.getString(R.string.firmware_open_another)).performClick()
        compose.runOnIdle { assertEquals(1, replacements) }
        compose.onNodeWithText(context.getString(R.string.firmware_open_another)).assertDoesNotExist()
        compose.onNodeWithText(context.getString(R.string.sec_information)).performScrollTo().performClick()
        compose.onNodeWithTag("firmware-sheet", useUnmergedTree = true).assertIsDisplayed()
        val crcHint = compose.onNodeWithText(context.getString(R.string.firmware_crc_recalculation_hint), useUnmergedTree = true)
        for (size in listOf(DpSize(360.dp, 800.dp), DpSize(800.dp, 1280.dp), DpSize(1280.dp, 800.dp), DpSize(800.dp, 360.dp))) {
            compose.runOnIdle { window = size }
            crcHint.performScrollTo().assertIsDisplayed()
        }
        for (text in listOf(
            file.name, file.tag, context.getString(R.string.firmware_version, "5.0"),
            context.getString(R.string.firmware_image_size, 128),
            context.getString(R.string.firmware_crc_stored, 0),
            context.getString(R.string.firmware_crc_calculated, 0xEA01),
        )) {
            compose.onNode(hasText(text) and hasAnyAncestor(isDialog()), useUnmergedTree = true).performScrollTo().assertIsDisplayed()
        }
        compose.onAllNodesWithText("CRC", substring = true, ignoreCase = true, useUnmergedTree = true).assertCountEquals(2)
        compose.runOnIdle { state = state.copy(file = file.copy(storedCrc = file.calculatedCrc)) }
        crcHint.assertDoesNotExist()
        compose.onNodeWithText(context.getString(R.string.firmware_crc_stored, file.calculatedCrc), useUnmergedTree = true).assertExists()
        compose.onNodeWithText(context.getString(R.string.firmware_file_details, "HEX", 131072)).assertDoesNotExist()
        compose.onNodeWithTag("firmware-capability-OBD_SUPPORT-enabled", useUnmergedTree = true).assertHasClickAction()
        compose.onNodeWithTag("firmware-capability-ATMEGA1284-enabled", useUnmergedTree = true).assertHasClickAction()
        compose.onNodeWithTag("firmware-capability-CKPS_NPLUS1-disabled", useUnmergedTree = true).assertDoesNotExist()
        compose.onNodeWithContentDescription(context.getString(R.string.close)).performScrollTo().performClick()
        compose.onNodeWithTag("firmware-sheet", useUnmergedTree = true).assertDoesNotExist()
    }

    @Test fun confirmationUsesTheRequestedMemoryWhenBothCardsHaveContent() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val flash = FirmwareFileDetails("changes.bin", "BIN", 131072, "SECU-3", "5.0", 1, 2, 2)
        var state by mutableStateOf(FirmwareToolsState(
            file = flash, modified = true, preserveCalibrations = true,
            eepromName = "backup.bin", writeMemory = FirmwareMemory.Eeprom,
            writeConfirmation = "eeprom", busy = true,
        ))
        compose.setContent { SecuComposeTheme { FirmwareToolsScreen(state, {}, {}, {}) } }
        val flashName = context.getString(R.string.firmware_name, flash.name)
        val eepromName = context.getString(R.string.firmware_name, "backup.bin")
        compose.onNodeWithText(eepromName).assertExists()
        compose.onNodeWithText(flashName).assertDoesNotExist()
        compose.onNodeWithText(context.getString(R.string.editor_write_changes)).assertDoesNotExist()
        compose.onNode(hasText(context.getString(R.string.firmware_preserve_skipped_changes)) and hasAnyAncestor(isDialog()))
            .assertDoesNotExist()
        compose.runOnIdle {
            state = state.copy(writeMemory = FirmwareMemory.Flash, writeConfirmation = "flash", preserveCalibrations = false)
        }
        compose.onNodeWithText(flashName).assertExists()
        compose.onNodeWithText(eepromName).assertDoesNotExist()
        compose.onNodeWithText(context.getString(R.string.editor_write_changes)).assertExists()
    }

    @Test fun flashCalibrationChoiceWithAndWithoutEdits() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        var state by mutableStateOf(FirmwareToolsState(
            usbDeviceCount = 1, modified = true,
            file = FirmwareFileDetails("secu3_1284.hex", "HEX", 131072, "SECU-3", "5.2", 1, 2, 2),
        ))
        compose.setContent {
            SecuComposeTheme {
                FirmwareToolsScreen(state, {}, {}, {},
                    onPreserveCalibrations = { state = state.copy(preserveCalibrations = it) },
                    onWrite = { state = state.copy(writeConfirmation = "flash", busy = true) },
                    onWriteAnswer = { _, _ -> state = state.copy(writeConfirmation = null, busy = false) },
                )
            }
        }
        fun capture(name: String) {
            if (InstrumentationRegistry.getArguments().getString("captureFirmwareScreenshots") != "true") return
            compose.waitForIdle()
            instrumentation.uiAutomation.waitForIdle(350, 5000)
            val bitmap = instrumentation.uiAutomation.takeScreenshot()
            File(context.getExternalFilesDir(null), "calibration-$name.png").outputStream().use {
                bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it)
            }
            bitmap.recycle()
        }
        val preserve = compose.onNodeWithText(context.getString(R.string.firmware_preserve_calibrations))
        val hint = compose.onNodeWithText(context.getString(R.string.firmware_preserve_hint))
        val warning = context.getString(R.string.firmware_preserve_skipped_changes)
        val changes = compose.onNodeWithText(context.getString(R.string.editor_write_changes))
        val write = compose.onNodeWithText(context.getString(R.string.firmware_write))
        val cancel = compose.onNodeWithText(context.getString(android.R.string.cancel))
        preserve.assertIsOff()
        hint.assertDoesNotExist()
        compose.onNodeWithText(warning).assertDoesNotExist()
        write.performScrollTo().performClick()
        changes.assertExists()
        compose.onNodeWithText(context.getString(R.string.firmware_full_write)).performScrollTo().assertIsDisplayed()
        compose.onNodeWithText(context.getString(R.string.firmware_preserve_write)).assertDoesNotExist()
        compose.onNodeWithText(warning).assertDoesNotExist()
        capture("full")
        cancel.performClick()
        preserve.performScrollTo().performClick()
        hint.performScrollTo().assertIsDisplayed()
        compose.onNodeWithText(warning).performScrollTo().assertIsDisplayed()
        write.performScrollTo().assertIsDisplayed().assertIsEnabled()
        capture("card")
        write.performClick()
        changes.assertDoesNotExist()
        compose.onNode(hasText(warning) and hasAnyAncestor(isDialog())).assertIsDisplayed()
        compose.onNodeWithText(context.getString(R.string.firmware_preserve_write)).assertExists()
        capture("confirm")
        compose.onNodeWithText(context.getString(R.string.firmware_preserve_write)).performScrollTo().assertIsDisplayed()
        cancel.performClick()
        preserve.performScrollTo().performClick()
        hint.assertDoesNotExist()
        compose.onNodeWithText(warning).assertDoesNotExist()
        preserve.performClick()
        compose.onNodeWithText(warning).assertExists()
        compose.runOnIdle { state = state.copy(modified = false) }
        preserve.assertIsOn()
        hint.performScrollTo().assertIsDisplayed()
        compose.onNodeWithText(warning).assertDoesNotExist()
        write.performScrollTo().assertIsDisplayed()
        capture("saved")
        write.performClick()
        changes.assertDoesNotExist()
        compose.onNodeWithText(context.getString(R.string.firmware_preserve_write)).performScrollTo().assertIsDisplayed()
        compose.onNodeWithText(warning).assertDoesNotExist()
        cancel.performClick()
        preserve.performScrollTo().performClick()
        hint.assertDoesNotExist()
        compose.onNodeWithText(warning).assertDoesNotExist()
    }

    @Test fun fileErrorDoesNotHideUnsavedDumpOrLaterTransferResults() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        var state by mutableStateOf(FirmwareToolsState(transfer = FirmwareTransferState.SaveFailed(FirmwareMemory.Eeprom), error = R.string.firmware_invalid_file))
        var retries = 0
        var clears = 0
        compose.setContent {
            SecuComposeTheme { FirmwareToolsScreen(state, {}, {}, { clears++ }, onRetry = { retries++ }) }
        }
        compose.onNodeWithText(context.getString(R.string.firmware_save_failed, "EEPROM")).assertIsDisplayed()
        compose.onNodeWithText(context.getString(R.string.firmware_retry_hint)).assertIsDisplayed()
        compose.onNodeWithText(context.getString(R.string.firmware_retry_save)).performClick()
        compose.runOnIdle { assertEquals(1, retries) }
        compose.onNodeWithText(context.getString(R.string.firmware_invalid_file)).performScrollTo().assertIsDisplayed()
        compose.runOnIdle { state = state.copy(transfer = FirmwareTransferState.Saved(FirmwareMemory.Eeprom)) }
        compose.onNodeWithText(context.getString(R.string.firmware_saved, "EEPROM")).assertIsDisplayed()
        compose.onNodeWithText(context.getString(R.string.firmware_invalid_file)).performScrollTo().assertIsDisplayed()
        compose.onNodeWithText(context.getString(R.string.firmware_retry_hint)).assertDoesNotExist()
        compose.runOnIdle { state = state.copy(transfer = FirmwareTransferState.ServiceFailed) }
        compose.onNodeWithText(context.getString(R.string.firmware_service_failed)).assertIsDisplayed()
        compose.runOnIdle { state = state.copy(transfer = FirmwareTransferState.InfoFailed(FirmwareFailure.Operation)) }
        compose.onNodeWithText(context.getString(R.string.firmware_signature_failed)).assertIsDisplayed()
        compose.runOnIdle { state = FirmwareToolsState(transfer = FirmwareTransferState.SaveFailed(FirmwareMemory.Eeprom), loading = true) }
        compose.onNodeWithText(context.getString(R.string.firmware_clear_file)).performScrollTo().performClick()
        compose.runOnIdle { assertEquals(1, clears) }
        compose.onNodeWithText(context.getString(R.string.firmware_retry_save)).performScrollTo().assertIsNotEnabled()
    }

    @OptIn(ExperimentalTestApi::class)
    @Test fun eepromReadAndRetryAcrossWindowSizes() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val ready = FirmwareToolsState(usbDeviceCount = 1, file = FirmwareFileDetails(
            "selected.hex", "HEX", 131072, "SECU-3", "5.2", storedCrc = 0, calculatedCrc = 0xEA01, options = 0x306DF7A3,
        ))
        var window by mutableStateOf(DpSize(360.dp, 800.dp))
        var state by mutableStateOf(ready)
        val reads = mutableListOf<FirmwareMemory>()
        val retries = mutableListOf<FirmwareMemory>()
        compose.setContent {
            DeviceConfigurationOverride(DeviceConfigurationOverride.ForcedSize(window)) {
                SecuComposeTheme {
                    androidx.compose.foundation.layout.Box(Modifier.fillMaxSize().testTag("read-screen")) {
                        FirmwareToolsScreen(state, {}, {}, {}, onRead = { reads += it }, onRetry = { retries += it })
                    }
                }
            }
        }
        fun capture(name: String) {
            if (InstrumentationRegistry.getArguments().getString("captureFirmwareScreenshots") != "true") return
            val bitmap = compose.onNodeWithTag("read-screen").captureToImage().asAndroidBitmap()
            File(context.getExternalFilesDir(null) ?: context.cacheDir, "firmware-$name.png").outputStream().use {
                bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it)
            }
        }
        fun show(transfer: FirmwareTransferState) {
            compose.runOnIdle { state = ready.copy(transfer = transfer, busy = transfer is FirmwareTransferState.Active) }
        }
        val flash = compose.onNodeWithText(context.getString(R.string.editor_read))
        val eeprom = compose.onNodeWithText(context.getString(R.string.firmware_read, "EEPROM"))
        val retry = compose.onNodeWithText(context.getString(R.string.firmware_retry_save))
        for ((size, name) in listOf(
            DpSize(360.dp, 800.dp) to "phone", DpSize(800.dp, 360.dp) to "phone-landscape",
            DpSize(800.dp, 1280.dp) to "tablet", DpSize(1280.dp, 800.dp) to "tablet-landscape",
        )) {
            compose.runOnIdle { window = size; state = ready.copy(usbDeviceCount = 0) }
            eeprom.assertIsNotEnabled()
            compose.runOnIdle { state = ready }
            compose.onNodeWithContentDescription(context.getString(R.string.firmware_file_actions)).performScrollTo().performClick()
            flash.performClick()
            eeprom.performScrollTo().assertIsDisplayed().performClick()
            capture("read-$name")
            show(FirmwareTransferState.ReadingEeprom(BootLoader.EepromProgress.Blocks(64)))
            compose.onNodeWithText(context.getString(R.string.firmware_reading_eeprom)).assertIsDisplayed()
            compose.onNodeWithText(context.getString(R.string.firmware_block_progress, 64, 128, 50)).assertIsDisplayed()
            compose.onNodeWithText("selected.hex").assertDoesNotExist()
            eeprom.assertDoesNotExist()
            capture("eeprom-$name")
            show(FirmwareTransferState.ReadingEeprom(BootLoader.EepromProgress.Classic(4096, false)))
            compose.onNodeWithText(context.getString(R.string.firmware_received_bytes, 4096, 4096, 100)).assertIsDisplayed()
            show(FirmwareTransferState.ReadingEeprom(BootLoader.EepromProgress.Classic(4096, true)))
            compose.onNodeWithText(context.getString(R.string.firmware_verified_bytes, 4096, 4096, 100)).assertIsDisplayed()
            show(FirmwareTransferState.ReadFailed(FirmwareMemory.Eeprom, FirmwareFailure.Operation))
            compose.onNodeWithText(context.getString(R.string.firmware_read_failed, "EEPROM")).assertIsDisplayed()
            retry.assertDoesNotExist()
            show(FirmwareTransferState.Saving(FirmwareMemory.Eeprom))
            compose.onNodeWithText(context.getString(R.string.firmware_saving, "EEPROM")).assertIsDisplayed()
            show(FirmwareTransferState.SaveFailed(FirmwareMemory.Eeprom))
            compose.onNodeWithText(context.getString(R.string.firmware_save_failed, "EEPROM")).assertIsDisplayed()
            flash.assertDoesNotExist()
            eeprom.assertIsNotEnabled()
            compose.runOnIdle { state = state.copy(readError = R.string.firmware_picker_failed, usbDeviceCount = 0) }
            compose.onNodeWithText(context.getString(R.string.firmware_picker_failed)).assertIsDisplayed()
            compose.onNodeWithText(context.getString(R.string.firmware_retry_hint)).performScrollTo().assertIsDisplayed()
            retry.performScrollTo().performClick()
            show(FirmwareTransferState.Saved(FirmwareMemory.Eeprom))
            compose.onNodeWithText(context.getString(R.string.firmware_saved, "EEPROM")).assertIsDisplayed()
            retry.assertDoesNotExist()
            compose.onNodeWithText("selected.hex", useUnmergedTree = true).performScrollTo().assertIsDisplayed()
        }
        compose.runOnIdle {
            assertEquals(List(4) { FirmwareMemory.entries }.flatten(), reads)
            assertEquals(List(4) { FirmwareMemory.Eeprom }, retries)
        }
    }

    @OptIn(ExperimentalTestApi::class)
    @Test fun eepromWriteAndConfirmationAcrossWindowSizes() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val ready = FirmwareToolsState(
            usbDeviceCount = 1, writeMemory = FirmwareMemory.Eeprom, eepromName = "raw.hex", preserveCalibrations = true,
        )
        var window by mutableStateOf(DpSize(360.dp, 800.dp))
        var state by mutableStateOf(FirmwareToolsState())
        var writes = 0
        var picks = 0
        compose.setContent {
            DeviceConfigurationOverride(DeviceConfigurationOverride.ForcedSize(window)) {
                SecuComposeTheme {
                    androidx.compose.foundation.layout.Box(Modifier.fillMaxSize().testTag("eeprom-write")) {
                        FirmwareToolsScreen(state, {}, { picks++ }, {}, onWriteEeprom = {
                            state = state.copy(writeConfirmation = "eeprom", busy = true)
                        }, onWriteAnswer = { token, confirmed ->
                            assertEquals("eeprom", token)
                            if (confirmed) writes++
                            state = state.copy(writeConfirmation = null, busy = confirmed,
                                transfer = if (confirmed) FirmwareTransferState.Opening else FirmwareTransferState.Idle)
                        })
                    }
                }
            }
        }
        fun capture(name: String) {
            if (InstrumentationRegistry.getArguments().getString("captureFirmwareScreenshots") != "true") return
            val bitmap = compose.onNodeWithTag("eeprom-write").captureToImage().asAndroidBitmap()
            File(context.getExternalFilesDir(null) ?: context.cacheDir, "firmware-eeprom-write-$name.png").outputStream().use {
                bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it)
            }
        }
        fun show(transfer: FirmwareTransferState) {
            compose.runOnIdle { state = ready.copy(transfer = transfer, busy = transfer is FirmwareTransferState.Active) }
        }
        val write = compose.onNodeWithText(context.getString(R.string.firmware_write))
        val select = compose.onNodeWithText(context.getString(R.string.firmware_select_file))
        val preserve = compose.onNodeWithText(context.getString(R.string.firmware_preserve_calibrations))
        val size = context.getString(R.string.firmware_file_details, "BIN", 4096)
        for ((dimensions, name) in listOf(
            DpSize(360.dp, 800.dp) to "phone", DpSize(800.dp, 360.dp) to "phone-landscape",
            DpSize(800.dp, 1280.dp) to "tablet", DpSize(1280.dp, 800.dp) to "tablet-landscape",
        )) {
            compose.runOnIdle { window = dimensions; state = FirmwareToolsState() }
            compose.onNodeWithText("FLASH").assertExists()
            compose.onNodeWithText("EEPROM").assertExists()
            preserve.assertDoesNotExist()
            write.assertDoesNotExist()
            select.performScrollTo().performClick()
            compose.runOnIdle { state = ready.copy(usbDeviceCount = 0) }
            write.assertIsNotEnabled()
            compose.onNodeWithText(context.getString(R.string.firmware_information_title)).assertDoesNotExist()
            compose.onNodeWithText(size, useUnmergedTree = true).performScrollTo().assertIsDisplayed()
            compose.runOnIdle { state = ready }
            write.performScrollTo().performClick()
            compose.onNodeWithText(context.getString(R.string.firmware_eeprom_question)).assertIsDisplayed()
            for (text in listOf(context.getString(R.string.firmware_name, "raw.hex"), size,
                context.getString(R.string.firmware_eeprom_overwrite))) {
                compose.onNode(hasText(text) and hasAnyAncestor(isDialog()), useUnmergedTree = true).performScrollTo().assertIsDisplayed()
            }
            compose.onNodeWithText(context.getString(R.string.firmware_preserve_write)).assertDoesNotExist()
            compose.onNodeWithText(context.getString(android.R.string.cancel)).performClick()
            write.performScrollTo().assertIsEnabled()
            capture("ready-$name")
            write.performClick()
            compose.onNodeWithText(context.getString(R.string.firmware_confirm_write)).performClick()
            compose.onNodeWithText(context.getString(R.string.firmware_eeprom_mode)).assertIsDisplayed()
            for (phase in listOf(FirmwareTransferState.Starting, FirmwareTransferState.WritingEeprom())) {
                show(phase)
                compose.onNodeWithText(context.getString(R.string.firmware_eeprom_mode)).assertIsDisplayed()
                compose.onNodeWithText(context.getString(R.string.firmware_preserve_mode)).assertDoesNotExist()
                compose.onNodeWithText(context.getString(R.string.firmware_full_mode)).assertDoesNotExist()
            }
            compose.onNodeWithText(context.getString(R.string.firmware_eeprom_probing)).assertIsDisplayed()
            show(FirmwareTransferState.WritingEeprom(BootLoader.EepromProgress.Blocks(32)))
            compose.onNodeWithText(context.getString(R.string.firmware_block_progress, 32, 128, 25)).assertIsDisplayed()
            compose.onNodeWithText(context.getString(R.string.firmware_read_warning)).assertIsDisplayed()
            write.assertDoesNotExist()
            capture("blocks-$name")
            show(FirmwareTransferState.WritingEeprom(BootLoader.EepromProgress.Classic(4096, false)))
            compose.onNodeWithText(context.getString(R.string.firmware_sent_bytes, 4096, 4096, 100)).assertIsDisplayed()
            compose.onNodeWithText(context.getString(R.string.firmware_written, "EEPROM")).assertDoesNotExist()
            capture("classic-$name")
            show(FirmwareTransferState.Exiting(FirmwareMemory.Eeprom))
            compose.onNodeWithText(context.getString(R.string.firmware_verified_bytes, 4096, 4096, 100)).assertIsDisplayed()
            for ((failure, message) in listOf(
                FirmwareTransferState.EepromWriteFailed.Probe to R.string.firmware_eeprom_probe_failed,
                FirmwareTransferState.EepromWriteFailed.Blocks to R.string.firmware_eeprom_partial,
                FirmwareTransferState.EepromWriteFailed.Classic to R.string.firmware_eeprom_unconfirmed,
                FirmwareTransferState.EepromWriteFailed.Exit to R.string.firmware_eeprom_exit_failed,
            )) {
                show(failure)
                compose.onNodeWithText(context.getString(message)).assertIsDisplayed()
            }
            show(FirmwareTransferState.Written(FirmwareMemory.Eeprom))
            compose.onNodeWithText(context.getString(R.string.firmware_written, "EEPROM")).assertIsDisplayed()
        }
        compose.runOnIdle { assertEquals(4, writes); assertEquals(4, picks) }
    }

    @OptIn(ExperimentalTestApi::class)
    @Test fun writeProgressAndErrorsStayVisibleAcrossWindowSizes() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val ready = FirmwareToolsState(usbDeviceCount = 1, file = FirmwareFileDetails(
            "secu3_1284.hex", "HEX", 131072, "SECU-3", "5.2", storedCrc = 0, calculatedCrc = 0xEA01, options = 0x306DF7A3))
        var window by mutableStateOf(DpSize(360.dp, 800.dp))
        var state by mutableStateOf(ready)
        var writes = 0
        compose.setContent {
            DeviceConfigurationOverride(DeviceConfigurationOverride.ForcedSize(window)) {
                SecuComposeTheme {
                    androidx.compose.foundation.layout.Box(Modifier.fillMaxSize().testTag("write-screen")) {
                        FirmwareToolsScreen(state, {}, {}, {}, onPreserveCalibrations = {
                            state = state.copy(preserveCalibrations = it)
                        }, onWrite = {
                            state = state.copy(writeConfirmation = "pending", busy = true)
                        }, onWriteAnswer = { token, confirmed ->
                            assertEquals("pending", token)
                            if (confirmed) writes++
                            val stage = if (state.preserveCalibrations) FirmwareTransferState.ReadingCalibrations(22, 69) else FirmwareTransferState.Writing(308)
                            state = state.copy(transfer = if (confirmed) stage else FirmwareTransferState.Idle, busy = confirmed, writeConfirmation = null)
                        })
                    }
                }
            }
        }
        val write = compose.onNodeWithText(context.getString(R.string.firmware_write))
        val preserve = compose.onNodeWithText(context.getString(R.string.firmware_preserve_calibrations))
        fun capture(name: String) {
            if (InstrumentationRegistry.getArguments().getString("captureFirmwareScreenshots") != "true") return
            val bitmap = compose.onNodeWithTag("write-screen").captureToImage().asAndroidBitmap()
            File(context.getExternalFilesDir(null) ?: context.cacheDir, "firmware-$name.png").outputStream().use {
                bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it)
            }
        }
        for ((size, name) in listOf(
            DpSize(360.dp, 800.dp) to "phone", DpSize(800.dp, 360.dp) to "phone-landscape",
            DpSize(800.dp, 1280.dp) to "tablet", DpSize(1280.dp, 800.dp) to "tablet-landscape",
        )) {
            compose.runOnIdle { window = size; state = ready.copy(usbDeviceCount = 2) }
            write.assertIsNotEnabled()
            compose.runOnIdle { state = ready.copy(transfer = FirmwareTransferState.SaveFailed(FirmwareMemory.Eeprom)) }
            write.assertIsNotEnabled()
            compose.runOnIdle { state = ready.copy(loading = true) }
            write.assertIsNotEnabled()
            compose.runOnIdle { state = ready }
            preserve.assertIsOff()
            capture("ready-$name")
            write.performScrollTo().assertIsEnabled().performClick()
            compose.onNodeWithText(context.getString(R.string.firmware_write_question)).assertIsDisplayed()
            for (text in listOf(context.getString(R.string.firmware_name, "secu3_1284.hex"),
                context.getString(R.string.firmware_version, "5.2"), context.getString(R.string.firmware_full_write))) {
                compose.onNode(hasText(text) and hasAnyAncestor(isDialog()), useUnmergedTree = true).performScrollTo().assertIsDisplayed()
            }
            compose.onNodeWithText(context.getString(android.R.string.cancel)).performClick()
            write.assertIsEnabled()
            write.performClick()
            compose.onNodeWithText(context.getString(R.string.firmware_confirm_write)).assertIsDisplayed().performClick()
            write.assertDoesNotExist()
            compose.onNodeWithContentDescription(context.getString(R.string.back)).assertDoesNotExist()
            compose.onNodeWithText(context.getString(R.string.firmware_page_progress, 308, 504, 61)).assertIsDisplayed()
            compose.onNodeWithText(context.getString(R.string.firmware_read_warning)).assertIsDisplayed()
            for (id in listOf(R.string.firmware_replace_file, R.string.firmware_clear_file,
                R.string.firmware_boot_info, R.string.firmware_manual)) {
                compose.onNodeWithText(context.getString(id)).assertDoesNotExist()
            }
            for (memory in FirmwareMemory.entries) {
                compose.onNodeWithText(context.getString(R.string.firmware_read, memory.label)).assertDoesNotExist()
            }
            preserve.assertDoesNotExist()
            compose.onNodeWithText("secu3_1284.hex").assertIsDisplayed()
            capture("write-$name")
            compose.runOnIdle { state = ready.copy(transfer = FirmwareTransferState.WriteFailed(FirmwareFailure.Operation, 308)) }
            compose.onNodeWithText(context.getString(R.string.firmware_write_partial, 308, 504)).assertIsDisplayed()
            capture("failed-$name")
            compose.runOnIdle { state = ready.copy(transfer = FirmwareTransferState.WriteFailed(FirmwareFailure.Exit, 504)) }
            compose.onNodeWithText(context.getString(R.string.firmware_write_exit_failed)).assertIsDisplayed()
            compose.runOnIdle { state = ready.copy(transfer = FirmwareTransferState.Written(FirmwareMemory.Flash)) }
            compose.onNodeWithText(context.getString(R.string.firmware_written, "FLASH")).assertIsDisplayed()
            compose.runOnIdle { state = ready.copy(readError = R.string.firmware_read_device_error) }
            compose.onNodeWithText(context.getString(R.string.firmware_read_device_error)).assertIsDisplayed()
            compose.onNodeWithText(context.getString(R.string.firmware_written, "FLASH")).assertDoesNotExist()
            compose.runOnIdle { state = ready }
            compose.onNodeWithText(context.getString(R.string.firmware_preserve_hint)).assertDoesNotExist()
            preserve.performScrollTo().performClick().assertIsOn()
            compose.onNodeWithText(context.getString(R.string.firmware_preserve_hint)).performScrollTo().assertIsDisplayed()
            write.performScrollTo().performClick()
            compose.onNodeWithText(context.getString(R.string.firmware_full_write)).assertDoesNotExist()
            compose.onNodeWithText(context.getString(R.string.firmware_preserve_write)).performScrollTo().assertIsDisplayed()
            compose.onNodeWithText(context.getString(R.string.firmware_confirm_write)).performClick()
            preserve.assertDoesNotExist()
            write.assertDoesNotExist()
            compose.onNodeWithText(context.getString(R.string.firmware_preserve_mode)).assertIsDisplayed()
            compose.onNodeWithText(context.getString(R.string.firmware_page_progress, 22, 69, 31)).assertIsDisplayed()
            compose.onNodeWithText(context.getString(R.string.firmware_reading_calibrations)).assertIsDisplayed()
            compose.onNodeWithText(context.getString(R.string.firmware_read_warning)).assertIsDisplayed()
            capture("preserve-$name")
            compose.runOnIdle { state = state.copy(transfer = FirmwareTransferState.PreparingCalibrations) }
            compose.onNodeWithText(context.getString(R.string.firmware_preparing_calibrations)).assertIsDisplayed()
            compose.runOnIdle { state = state.copy(transfer = FirmwareTransferState.CalibrationFailed, busy = false) }
            compose.onNodeWithText(context.getString(R.string.firmware_calibration_failed)).assertIsDisplayed()
            write.assertIsEnabled()
        }
        compose.runOnIdle { assertEquals(8, writes) }
    }

    @Test fun captureReadingScreen() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        if (InstrumentationRegistry.getArguments().getString("captureFirmwareScreenshots") != "true") return
        compose.setContent {
            SecuComposeTheme {
                androidx.compose.foundation.layout.Box(Modifier.fillMaxSize().testTag("reading-screen")) {
                    FirmwareToolsScreen(
                        FirmwareToolsState(usbDeviceCount = 1, busy = true,
                            transfer = FirmwareTransferState.Reading(328)),
                        {}, {}, {},
                    )
                }
            }
        }
        val bitmap = compose.onNodeWithTag("reading-screen").captureToImage().asAndroidBitmap()
        val directory = instrumentation.targetContext.getExternalFilesDir(null) ?: instrumentation.targetContext.cacheDir
        File(directory, "firmware-reading.png").outputStream().use {
            bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it)
        }
    }

    @OptIn(ExperimentalTestApi::class)
    @Test fun captureFilledFirmwareScreens() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        if (InstrumentationRegistry.getArguments().getString("captureFirmwareScreenshots") != "true") return
        val context = instrumentation.targetContext
        var window by mutableStateOf(DpSize(360.dp, 800.dp))
        compose.setContent {
            DeviceConfigurationOverride(DeviceConfigurationOverride.ForcedSize(window)) {
                SecuComposeTheme {
                    androidx.compose.foundation.layout.Box(Modifier.fillMaxSize().testTag("firmware-screen")) {
                        FirmwareToolsScreen(
                            FirmwareToolsState(usbDeviceCount = 1, file = FirmwareFileDetails(
                                "secu3_1284.hex", "HEX", 131072, "SECU-3", "5.2", storedCrc = 0, calculatedCrc = 0xEA01, options = 0x306DF7A3)),
                            {}, {}, {},
                        )
                    }
                }
            }
        }
        for ((size, name) in listOf(DpSize(360.dp, 800.dp) to "phone", DpSize(800.dp, 800.dp) to "wide")) {
            compose.runOnIdle { window = size }
            compose.waitForIdle()
            val bitmap = compose.onNodeWithTag("firmware-screen").captureToImage().asAndroidBitmap()
            val directory = context.getExternalFilesDir(null) ?: context.cacheDir
            File(directory, "firmware-tools-$name.png").outputStream().use {
                bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it)
            }
        }
    }

    @Test fun bootloaderHelpDoesNotChangeModeOrRequestUsb() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val restoration = androidx.compose.ui.test.junit4.StateRestorationTester(compose)
        restoration.setContent {
            SecuComposeTheme {
                FirmwareToolsScreen(FirmwareToolsState(), {}, {}, {},
                    onManual = { error("Unexpected manual mode change") },
                    onInfo = { error("Unexpected USB request") })
            }
        }
        val title = context.getString(R.string.boot_help_title)
        compose.onNodeWithContentDescription(title).performScrollTo().performClick()
        compose.onNodeWithText(title).assertIsDisplayed()
        restoration.emulateSavedInstanceStateRestore()
        compose.onNodeWithText(title).assertIsDisplayed()
        compose.onNodeWithText(context.getString(R.string.boot_backup_text)).performScrollTo().assertIsDisplayed()
        compose.onNodeWithText(context.getString(R.string.boot_help_close)).performClick()
        compose.onNodeWithText(title).assertDoesNotExist()
        compose.onNodeWithText(context.getString(R.string.firmware_manual)).assertIsOff()
    }

    @Test fun helpMatchesOnlyTheVisibleBootloaderFailure() {
        val c = InstrumentationRegistry.getInstrumentation().targetContext
        var state by mutableStateOf(FirmwareToolsState())
        compose.setContent { SecuComposeTheme { FirmwareToolsScreen(state, {}, {}, {}) } }
        val help = compose.onNodeWithText(c.getString(R.string.boot_help_action))
        fun show(result: FirmwareTransferState) {
            compose.runOnIdle { state = state.copy(transfer = result) }
        }
        for (stage in FirmwareFailure.entries) {
            show(FirmwareTransferState.InfoFailed(stage))
            if (stage == FirmwareFailure.Open || stage == FirmwareFailure.Exit) help.assertDoesNotExist()
            else help.assertExists()
            for (failure in listOf(FirmwareTransferState.ReadFailed(FirmwareMemory.Flash, stage),
                FirmwareTransferState.WriteFailed(stage))) {
                show(failure)
                if (stage == FirmwareFailure.Start) help.assertExists() else help.assertDoesNotExist()
            }
        }
        show(FirmwareTransferState.EepromWriteFailed.Blocks)
        help.assertDoesNotExist()
        show(FirmwareTransferState.InfoFailed(FirmwareFailure.Start))
        help.performScrollTo().performClick()
        compose.onNodeWithText(c.getString(R.string.boot_help_title)).assertIsDisplayed()
        compose.onNodeWithText(c.getString(R.string.boot_help_close)).performClick()
        compose.onNodeWithText(c.getString(R.string.firmware_start_failed)).assertIsDisplayed()
        compose.runOnIdle { state = state.copy(readError = R.string.firmware_read_device_error) }
        help.assertDoesNotExist()
    }

    @Test fun captureHelpPreview() {
        if (InstrumentationRegistry.getArguments().getString("captureFirmwareScreenshots") != "true") return
        val i = InstrumentationRegistry.getInstrumentation()
        val c = i.targetContext
        var state by mutableStateOf(FirmwareToolsState(usbDeviceCount = 1))
        compose.setContent { SecuComposeTheme { FirmwareToolsScreen(state, {}, {}, {}) } }
        fun shot(name: String) {
            compose.waitForIdle()
            i.uiAutomation.waitForIdle(400, 5000)
            File(c.getExternalFilesDir(null), "$name.png").outputStream().use {
                i.uiAutomation.takeScreenshot().compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it)
            }
        }
        shot("usb")
        compose.runOnIdle { state = state.copy(transfer = FirmwareTransferState.InfoFailed(FirmwareFailure.Start)) }
        shot("failure")
        compose.onNodeWithText(c.getString(R.string.boot_help_action)).performClick()
        shot("help")
    }

    @Test fun manualModeAndInfoFailureAreVisible() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        var state by mutableStateOf(FirmwareToolsState(usbDeviceCount = 1))
        var manual = false
        var info = 0
        compose.setContent {
            SecuComposeTheme {
                FirmwareToolsScreen(state, {}, {}, {}, onManual = { manual = it }, onInfo = { info++ })
            }
        }
        compose.onNodeWithText(context.getString(R.string.firmware_manual)).performScrollTo().performClick()
        compose.onNodeWithText(context.getString(R.string.firmware_boot_info)).performScrollTo().performClick()
        compose.runOnIdle {
            assertEquals(true, manual)
            assertEquals(1, info)
            state = state.copy(transfer = FirmwareTransferState.InfoFailed(org.secu3.android.connection.FirmwareFailure.Signature))
        }
        compose.onNodeWithText(context.getString(R.string.firmware_signature_failed)).performScrollTo().assertIsDisplayed()
    }

    @OptIn(ExperimentalTestApi::class)
    @Test fun actionsAndMetadataRemainAccessibleAcrossWindowSizes() {
        var window by mutableStateOf(DpSize(360.dp, 800.dp))
        var state by mutableStateOf(FirmwareToolsState())
        var picks = 0
        var backs = 0
        val context = androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().targetContext
        compose.setContent {
            DeviceConfigurationOverride(DeviceConfigurationOverride.ForcedSize(window)) {
                SecuComposeTheme {
                    FirmwareToolsScreen(state, { backs++ }, { picks++ }, { state = FirmwareToolsState() })
                }
            }
        }
        for (size in listOf(DpSize(360.dp, 800.dp), DpSize(800.dp, 360.dp),
            DpSize(800.dp, 1280.dp), DpSize(1280.dp, 800.dp))) {
            compose.runOnIdle { window = size; state = FirmwareToolsState() }
            val editor = compose.onNodeWithText(context.getString(R.string.dashboard_editor_edit))
            editor.assertDoesNotExist()
            compose.onNodeWithText(context.getString(R.string.firmware_boot_info)).assertDoesNotExist()
            val read = compose.onNodeWithText(context.getString(R.string.editor_read))
            compose.onNodeWithText(context.getString(R.string.firmware_usb_absent)).performScrollTo().assertIsDisplayed()
            read.assertIsNotEnabled()
            compose.runOnIdle { state = FirmwareToolsState(usbDeviceCount = 2) }
            compose.onNodeWithText(context.getString(R.string.firmware_single_adapter)).performScrollTo().assertIsDisplayed()
            read.assertIsNotEnabled()
            compose.runOnIdle { state = FirmwareToolsState(usbDeviceCount = null) }
            compose.onNodeWithText(context.getString(R.string.firmware_usb_unavailable)).performScrollTo().assertIsDisplayed()
            read.assertIsNotEnabled()
            compose.runOnIdle { state = FirmwareToolsState(usbDeviceCount = 1) }
            compose.onNodeWithText(context.getString(R.string.firmware_usb_detected)).performScrollTo().assertIsDisplayed()
            read.performScrollTo().assertIsEnabled()
            compose.runOnIdle { state = state.copy(busy = true, transfer = FirmwareTransferState.Reading(328)) }
            compose.onNodeWithText(context.getString(R.string.firmware_page_progress, 328, 512, 64)).assertIsDisplayed()
            read.assertDoesNotExist()
            compose.onNodeWithText(context.getString(R.string.firmware_select_file)).assertDoesNotExist()
            compose.runOnIdle { state = FirmwareToolsState(transfer = FirmwareTransferState.SaveFailed(FirmwareMemory.Eeprom)) }
            compose.onNodeWithText(context.getString(R.string.firmware_retry_save)).performScrollTo().assertIsEnabled()
            compose.onNodeWithText(context.getString(R.string.firmware_select_file)).performScrollTo().performClick()
            compose.runOnIdle {
                state = FirmwareToolsState(
                    file = FirmwareFileDetails("test.bin", "BIN", 131072, "SECU", "5.0", storedCrc = 0, calculatedCrc = 0xEA01, options = 0x306DF7A3)
                )
            }
            compose.onNodeWithText("CRC", substring = true, ignoreCase = true).assertDoesNotExist()
            compose.onNodeWithText(context.getString(R.string.firmware_version, "5.0")).assertExists()
            editor.performScrollTo().assertIsEnabled()
            compose.onNodeWithText(context.getString(R.string.firmware_write)).performScrollTo().assertIsNotEnabled()
            compose.onNodeWithContentDescription(context.getString(R.string.firmware_file_actions)).performScrollTo().performClick()
            compose.onNodeWithText(context.getString(R.string.editor_close)).performClick()
        }
        compose.onNodeWithContentDescription(context.getString(R.string.back)).performClick()
        compose.runOnIdle { assertEquals(4, picks); assertEquals(1, backs) }
    }
}
