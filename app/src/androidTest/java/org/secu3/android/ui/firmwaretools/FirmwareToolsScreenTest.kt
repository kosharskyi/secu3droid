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
import org.secu3.android.domain.firmware.FlashState
import org.secu3.android.domain.firmware.FirmwareFileDetails
import org.secu3.android.ui.compose.SecuComposeTheme

class FirmwareToolsScreenTest {
    @get:Rule val compose = createComposeRule()

    @OptIn(ExperimentalTestApi::class)
    @Test fun writeProgressAndErrorsStayVisibleAcrossWindowSizes() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val ready = FirmwareToolsState(usbDeviceCount = 1, file = FirmwareFileDetails(
            "secu3_1284.hex", "HEX", 131072, "SECU-3", "5.2", crcVerified = false))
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
                            val stage = if (state.preserveCalibrations) FlashState.ReadingCalibrations(22, 69) else FlashState.Writing(308)
                            state = state.copy(flash = if (confirmed) stage else FlashState.Idle, busy = confirmed, writeConfirmation = null)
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
            compose.runOnIdle { state = ready.copy(flash = FlashState.SaveFailed) }
            write.assertIsNotEnabled()
            compose.runOnIdle { state = ready.copy(loading = true) }
            write.assertIsNotEnabled()
            compose.runOnIdle { state = ready }
            preserve.assertIsOff()
            write.performScrollTo().assertIsEnabled().performClick()
            compose.onNodeWithText(context.getString(R.string.firmware_write_question)).assertIsDisplayed()
            for (text in listOf(context.getString(R.string.firmware_name, "secu3_1284.hex"),
                context.getString(R.string.firmware_version, "5.2"), context.getString(R.string.firmware_full_write))) {
                compose.onNode(hasText(text) and hasAnyAncestor(isDialog())).performScrollTo().assertIsDisplayed()
            }
            compose.onNodeWithText(context.getString(android.R.string.cancel)).performClick()
            write.assertIsEnabled()
            write.performClick()
            compose.onNodeWithText(context.getString(R.string.firmware_confirm_write)).assertIsDisplayed().performClick()
            write.assertIsNotEnabled()
            compose.onNodeWithContentDescription(context.getString(R.string.back)).assertDoesNotExist()
            compose.onNodeWithText("308 / 504").assertIsDisplayed()
            compose.onNodeWithText(context.getString(R.string.firmware_read_warning)).assertIsDisplayed()
            for (id in listOf(R.string.firmware_replace_file, R.string.firmware_clear_file,
                R.string.firmware_boot_info, R.string.firmware_read, R.string.firmware_manual)) {
                compose.onNodeWithText(context.getString(id)).assertIsNotEnabled()
            }
            preserve.assertIsNotEnabled()
            capture("write-$name")
            compose.runOnIdle { state = ready.copy(flash = FlashState.WriteFailed(FirmwareFailure.Operation, 308)) }
            compose.onNodeWithText(context.getString(R.string.firmware_write_partial, 308, 504)).assertIsDisplayed()
            compose.runOnIdle { state = ready.copy(flash = FlashState.WriteFailed(FirmwareFailure.Exit, 504)) }
            compose.onNodeWithText(context.getString(R.string.firmware_write_exit_failed)).assertIsDisplayed()
            compose.runOnIdle { state = ready.copy(flash = FlashState.Written) }
            compose.onNodeWithText(context.getString(R.string.firmware_written)).assertIsDisplayed()
            compose.runOnIdle { state = ready.copy(error = R.string.firmware_read_device_error) }
            compose.onNodeWithText(context.getString(R.string.firmware_read_device_error)).assertIsDisplayed()
            compose.onNodeWithText(context.getString(R.string.firmware_written)).assertDoesNotExist()
            compose.runOnIdle { state = ready }
            preserve.performScrollTo().performClick().assertIsOn()
            compose.onNodeWithText(context.getString(R.string.firmware_preserve_hint)).performScrollTo().assertIsDisplayed()
            write.performScrollTo().performClick()
            compose.onNodeWithText(context.getString(R.string.firmware_full_write)).assertDoesNotExist()
            compose.onNodeWithText(context.getString(R.string.firmware_preserve_write)).performScrollTo().assertIsDisplayed()
            compose.onNodeWithText(context.getString(R.string.firmware_confirm_write)).performClick()
            preserve.assertIsNotEnabled().assertIsOn()
            write.assertIsNotEnabled()
            compose.onNodeWithText("22 / 69").assertIsDisplayed()
            compose.onNodeWithText(context.getString(R.string.firmware_reading_calibrations)).assertIsDisplayed()
            compose.onNodeWithText(context.getString(R.string.firmware_read_warning)).assertIsDisplayed()
            capture("preserve-$name")
            compose.runOnIdle { state = state.copy(flash = FlashState.PreparingCalibrations) }
            compose.onNodeWithText(context.getString(R.string.firmware_preparing_calibrations)).assertIsDisplayed()
            compose.runOnIdle { state = state.copy(flash = FlashState.CalibrationFailed, busy = false) }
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
                            flash = FlashState.Reading(328)),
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
                                "secu3_1284.hex", "HEX", 131072, "SECU-3", "5.2", crcVerified = false)),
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
            state = state.copy(flash = FlashState.InfoFailed(org.secu3.android.connection.FirmwareFailure.Signature))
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
            val read = compose.onNodeWithText(context.getString(R.string.firmware_read))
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
            compose.runOnIdle { state = state.copy(busy = true, flash = FlashState.Reading(328)) }
            compose.onNodeWithText("328 / 512").performScrollTo().assertIsDisplayed()
            read.assertIsNotEnabled()
            compose.onNodeWithText(context.getString(R.string.firmware_select_file)).assertIsNotEnabled()
            compose.runOnIdle { state = FirmwareToolsState(flash = FlashState.SaveFailed) }
            compose.onNodeWithText(context.getString(R.string.firmware_retry_save)).performScrollTo().assertIsEnabled()
            compose.onNodeWithText(context.getString(R.string.firmware_select_file)).performScrollTo().performClick()
            compose.runOnIdle {
                state = FirmwareToolsState(
                    file = FirmwareFileDetails("test.bin", "BIN", 131072, "SECU", "5.0", crcVerified = false)
                )
            }
            compose.onNodeWithText(context.getString(R.string.firmware_crc_recalculated)).performScrollTo().assertIsDisplayed()
            compose.onNodeWithText(context.getString(R.string.firmware_crc_verified)).assertDoesNotExist()
            compose.runOnIdle {
                state = state.copy(file = state.file?.copy(crcVerified = true))
            }
            compose.onNodeWithText(context.getString(R.string.firmware_crc_verified)).performScrollTo().assertIsDisplayed()
            compose.onNodeWithText(context.getString(R.string.firmware_write)).performScrollTo().assertIsNotEnabled()
            compose.onNodeWithText(context.getString(R.string.firmware_clear_file)).performScrollTo().performClick()
        }
        compose.onNodeWithContentDescription(context.getString(R.string.back)).performClick()
        compose.runOnIdle { assertEquals(4, picks); assertEquals(1, backs) }
    }
}
