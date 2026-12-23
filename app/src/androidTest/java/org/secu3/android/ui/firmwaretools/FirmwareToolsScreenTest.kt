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
import org.secu3.android.domain.firmware.FlashReadState
import org.secu3.android.domain.firmware.FirmwareFileDetails
import org.secu3.android.ui.compose.SecuComposeTheme

class FirmwareToolsScreenTest {
    @get:Rule val compose = createComposeRule()

    @Test fun captureReadingScreen() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        if (InstrumentationRegistry.getArguments().getString("captureFirmwareScreenshots") != "true") return
        compose.setContent {
            SecuComposeTheme {
                androidx.compose.foundation.layout.Box(Modifier.fillMaxSize().testTag("reading-screen")) {
                    FirmwareToolsScreen(
                        FirmwareToolsState(usbDeviceCount = 1, busy = true,
                            flash = FlashReadState.Reading(328)),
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
            state = state.copy(flash = FlashReadState.InfoFailed(org.secu3.android.connection.FirmwareFailure.Signature))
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
            compose.runOnIdle { state = state.copy(busy = true, flash = FlashReadState.Reading(328)) }
            compose.onNodeWithText("328 / 512").performScrollTo().assertIsDisplayed()
            read.assertIsNotEnabled()
            compose.onNodeWithText(context.getString(R.string.firmware_select_file)).assertIsNotEnabled()
            compose.runOnIdle { state = FirmwareToolsState(flash = FlashReadState.SaveFailed) }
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
