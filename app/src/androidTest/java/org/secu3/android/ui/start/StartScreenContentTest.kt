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

import androidx.compose.ui.test.assertContentDescriptionEquals
import android.content.res.Configuration
import android.graphics.Bitmap
import androidx.core.graphics.ColorUtils
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.foundation.layout.size
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.Density
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextLayoutResult
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.secu3.android.R
import org.secu3.android.ui.compose.SecuComposeTheme
import java.io.File
import java.util.Locale
import kotlin.math.cos
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.PI

class StartScreenContentTest {
    @get:Rule val compose = createComposeRule()
    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    @Test fun connectButtonReportsConnectAndCancelState() {
        val states = mutableListOf<Boolean>()
        var connecting by mutableStateOf(false)
        compose.setContent {
            StartScreenContent(StartScreenState(connecting = connecting), StartScreenActions(onConnectOrCancel = states::add))
        }
        val connect = compose.onNodeWithText(context.getString(R.string.connect))
        connect.assertIsDisplayed().assert(SemanticsMatcher.keyNotDefined(SemanticsProperties.StateDescription)).performClick()
        compose.runOnIdle { connecting = true }
        compose.onNodeWithText(context.getString(android.R.string.cancel))
            .assertIsDisplayed()
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button))
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, context.getString(R.string.status_connecting)))
            .performClick()
        assertEquals(listOf(false, true), states)
        compose.runOnIdle { connecting = false }
        connect.assertIsDisplayed().assert(SemanticsMatcher.keyNotDefined(SemanticsProperties.StateDescription))
    }

    @Test fun usbIgnitionHintAppearsOnlyAfterEcuHandshakeTimeout() {
        val ukrainianConfiguration = Configuration(context.resources.configuration).apply {
            setLocale(Locale.forLanguageTag("uk"))
        }
        val ukrainianContext = context.createConfigurationContext(ukrainianConfiguration)
        var state by mutableStateOf(StartScreenState(usbDeviceDetected = true))
        compose.setContent {
            CompositionLocalProvider(
                LocalConfiguration provides ukrainianConfiguration,
                LocalContext provides ukrainianContext,
            ) {
                SecuComposeTheme {
                    StartScreenContent(state, StartScreenActions())
                }
            }
        }
        compose.onNodeWithText("USB").assertIsDisplayed()
        compose.runOnIdle { state = state.copy(usbAwaitingEcu = true) }
        compose.onNodeWithText(ukrainianContext.getString(R.string.usb_ignition_required)).assertIsDisplayed()
        compose.onNodeWithText("USB").assertIsDisplayed()
        compose.runOnIdle { state = StartScreenState() }
        compose.onNodeWithText(ukrainianContext.getString(R.string.usb_ignition_required)).assertDoesNotExist()
    }

    @Test fun connectingButtonShowsUkrainianLabelAndContrastingAnimatedRingInBothThemes() {
        val ukrainianConfiguration = Configuration(context.resources.configuration).apply {
            setLocale(Locale.forLanguageTag("uk"))
        }
        val ukrainianContext = context.createConfigurationContext(ukrainianConfiguration)
        var darkTheme by mutableStateOf(false)
        var isConnecting by mutableStateOf(false)
        compose.mainClock.autoAdvance = false
        compose.setContent {
            CompositionLocalProvider(
                LocalConfiguration provides ukrainianConfiguration,
                LocalContext provides ukrainianContext,
            ) {
                SecuComposeTheme(darkTheme = darkTheme) {
                    StartScreenContent(StartScreenState(connecting = isConnecting), StartScreenActions())
                }
            }
        }
        compose.mainClock.advanceTimeBy(60L)
        compose.waitForIdle()
        val connectingLabel = ukrainianContext.getString(android.R.string.cancel)
        val connectLabel = ukrainianContext.getString(R.string.connect)
        val initialBounds = compose.onNodeWithTag("start-connect-button").getUnclippedBoundsInRoot()
        compose.onNodeWithText(connectLabel).assertIsDisplayed()
        assertLabelFitsButton()
        assertButtonBoundsDoNotChangeWhenLabelChanges(initialBounds)

        compose.runOnIdle { isConnecting = true }
        compose.mainClock.advanceTimeBy(60L)
        compose.waitForIdle()
        compose.onNodeWithText(connectingLabel).assertIsDisplayed()
        assertLabelFitsButton()
        assertRingContrast()
        captureDesignScreenshot("regression-start-connecting-light.png")

        compose.runOnIdle { darkTheme = true; isConnecting = false }
        compose.mainClock.advanceTimeBy(60L)
        compose.waitForIdle()
        compose.onNodeWithText(connectLabel).assertIsDisplayed()
        assertLabelFitsButton()
        assertButtonBoundsDoNotChangeWhenLabelChanges(initialBounds)
        compose.runOnIdle { isConnecting = true }
        compose.mainClock.advanceTimeBy(60L)
        compose.waitForIdle()
        compose.onNodeWithText(connectingLabel).assertIsDisplayed()
        assertLabelFitsButton()
        assertRingContrast()
        captureDesignScreenshot("regression-start-connecting-dark.png")
    }

    private fun assertLabelFitsButton() {
        val button = compose.onNodeWithTag("start-connect-button").getUnclippedBoundsInRoot()
        val labelNode = compose.onNodeWithTag("start-connect-label", useUnmergedTree = true)
        val label = labelNode.getUnclippedBoundsInRoot()
        assertTrue(button.left <= label.left && label.right <= button.right)
        assertTrue(button.top <= label.top && label.bottom <= button.bottom)
        var layoutResult: TextLayoutResult? = null
        labelNode.performSemanticsAction(SemanticsActions.GetTextLayoutResult) { action ->
            val layoutResults = mutableListOf<TextLayoutResult>()
            action(layoutResults)
            layoutResult = layoutResults.firstOrNull()
        }
        val result = requireNotNull(layoutResult) { "Start button label has no text layout" }
        assertTrue("Start button label has no clipped text", !result.hasVisualOverflow)
        assertEquals("Connect state labels remain whole on one line", 1, result.lineCount)
    }

    private fun assertButtonBoundsDoNotChangeWhenLabelChanges(previousBounds: androidx.compose.ui.unit.DpRect) {
        assertEquals(
            "The diameter stays fixed across normal and connecting labels",
            previousBounds,
            compose.onNodeWithTag("start-connect-button").getUnclippedBoundsInRoot(),
        )
    }

    @Test fun stateLabelsFitAndStayFixedInsideTheCompactViewportAtLargeFontScales() {
        val ukrainianConfiguration = Configuration(context.resources.configuration).apply {
            setLocale(Locale.forLanguageTag("uk"))
        }
        val ukrainianContext = context.createConfigurationContext(ukrainianConfiguration)
        val density = mutableStateOf(Density(compose.density.density, fontScale = 1f))
        val connecting = mutableStateOf(false)
        compose.setContent {
            CompositionLocalProvider(
                LocalConfiguration provides ukrainianConfiguration,
                LocalContext provides ukrainianContext,
                LocalDensity provides density.value,
            ) {
                SecuComposeTheme {
                    StartScreenContent(
                        StartScreenState(connecting = connecting.value, usbDeviceDetected = true),
                        StartScreenActions(),
                        modifier = Modifier.size(width = 320.dp, height = 480.dp),
                    )
                }
            }
        }

        listOf(1f, 1.7f, 2f).forEach { scale ->
            compose.runOnIdle {
                density.value = Density(compose.density.density, fontScale = scale)
            }
            compose.waitForIdle()

            val button = compose.onNodeWithTag("start-connect-button").getUnclippedBoundsInRoot()
            assertTrue("Button fits its assigned compact slot at fontScale=$scale", button.right > button.left && button.bottom > button.top)
            val labels = listOf(
                ukrainianContext.getString(R.string.connect),
                ukrainianContext.getString(android.R.string.cancel),
            )
            var stableBounds: androidx.compose.ui.unit.DpRect? = null
            labels.forEachIndexed { index, label ->
                compose.runOnIdle { connecting.value = index == 1 }
                compose.waitForIdle()
                val labelNode = compose.onNodeWithTag("start-connect-label", useUnmergedTree = true)
                labelNode.assertIsDisplayed()
                var layout: TextLayoutResult? = null
                labelNode.performSemanticsAction(SemanticsActions.GetTextLayoutResult) { action ->
                    val results = mutableListOf<TextLayoutResult>()
                    action(results)
                    layout = results.firstOrNull()
                }
                val result = requireNotNull(layout)
                assertTrue("$label does not clip at fontScale=$scale", !result.hasVisualOverflow)
                assertEquals("$label remains on one line at fontScale=$scale", 1, result.lineCount)
                assertTrue("Font scaling remains enabled", result.layoutInput.density.fontScale >= scale)
                val currentBounds = compose.onNodeWithTag("start-connect-button").getUnclippedBoundsInRoot()
                if (stableBounds == null) stableBounds = currentBounds else assertEquals(stableBounds, currentBounds)
            }

            val logs = compose.onNodeWithTag("start-logs")
                .assertTextEquals(ukrainianContext.getString(R.string.logs_title))
                .getUnclippedBoundsInRoot()
            val settings = compose.onNodeWithTag("start-settings")
                .assertContentDescriptionEquals(ukrainianContext.getString(R.string.title_activity_settings))
                .getUnclippedBoundsInRoot()
            val usb = compose.onNodeWithText("USB").getUnclippedBoundsInRoot()
            assertTrue("Circle clears settings at fontScale=$scale", button.top >= settings.bottom)
            assertTrue("Tools follow USB selector at fontScale=$scale", logs.top >= usb.bottom)
            compose.onNodeWithTag("start-logs").performScrollTo().assertIsDisplayed()
            compose.onNodeWithTag("start-settings").performScrollTo()
            assertTrue("Circle clears USB selector at fontScale=$scale", button.bottom <= usb.top)
        }
    }

    private fun assertRingContrast() {
        val screenshot = compose.onRoot().captureToImage().toPixelMap()
        val bounds = compose.onNodeWithTag("start-connect-button").fetchSemanticsNode().boundsInRoot
        val density = compose.density.density
        val centerX = bounds.center.x.roundToInt()
        val centerY = bounds.center.y.roundToInt()
        val radius = bounds.width / 2f - 3f * density
        val progressAngle = 300f * PI.toFloat() / 180f
        val progressX = (centerX + radius * cos(progressAngle)).roundToInt().coerceIn(0, screenshot.width - 1)
        val progressY = (centerY + radius * sin(progressAngle)).roundToInt().coerceIn(0, screenshot.height - 1)
        val trackX = (centerX - radius).roundToInt().coerceIn(0, screenshot.width - 1)
        val progress = screenshot[progressX, progressY]
        val track = screenshot[trackX, centerY.coerceIn(0, screenshot.height - 1)]
        val background = screenshot[centerX.coerceIn(0, screenshot.width - 1), (centerY + radius * 0.5f).roundToInt().coerceIn(0, screenshot.height - 1)]

        assertTrue("Primary progress arc should remain distinct from the outline track", contrastRatio(progress, track) >= 1.5f)
        assertTrue("Primary progress arc should remain distinct from the screen background", contrastRatio(progress, background) >= 2f)
        assertTrue("Outline track should remain visible against the screen background", contrastRatio(track, background) >= 1.1f)
    }

    private fun contrastRatio(first: Color, second: Color): Float {
        return ColorUtils.calculateContrast(first.toArgb(), second.toArgb()).toFloat()
    }

    private fun captureDesignScreenshot(fileName: String) {
        if (InstrumentationRegistry.getArguments().getString("captureDesignScreenshots") != "true") return
        val bitmap = compose.onRoot().captureToImage().asAndroidBitmap()
        val outputDirectory = context.getExternalFilesDir(null) ?: context.cacheDir
        File(outputDirectory, fileName).outputStream().use { output ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, output)
        }
    }

    private fun captureBluetoothSheetScreenshotIfRequested(fileName: String) {
        if (InstrumentationRegistry.getArguments().getString("captureBluetoothSheetScreenshots") != "true") return
        compose.waitForIdle()
        android.os.SystemClock.sleep(200) // Allow the dialog window to reach the compositor before screencap.
        val screenshotCommand = InstrumentationRegistry.getInstrumentation().uiAutomation
            .executeShellCommand("screencap -p /sdcard/Pictures/$fileName")
        android.os.ParcelFileDescriptor.AutoCloseInputStream(screenshotCommand).use { output ->
            val buffer = ByteArray(1024)
            var bytesRead: Int
            do {
                bytesRead = output.read(buffer)
            } while (bytesRead >= 0)
        }
    }

    @Test fun updateIndicatorDoesNotMoveSettingsOrConnect() {
        var available by mutableStateOf(false)
        var opened = false
        compose.setContent {
            StartScreenContent(StartScreenState(), StartScreenActions(
                onAppUpdate = if (available) ({ opened = true }) else null,
            ))
        }
        val settings = compose.onNodeWithTag("start-settings")
        val connect = compose.onNodeWithTag("start-connect-button")
        val originalSettings = settings.getUnclippedBoundsInRoot()
        val originalConnect = connect.getUnclippedBoundsInRoot()
        compose.onNodeWithTag("update-indicator").assertDoesNotExist()
        compose.runOnIdle { available = true }
        compose.onNodeWithTag("update-indicator").assertIsDisplayed().performClick()
        assertTrue(opened)
        assertEquals(originalSettings, settings.getUnclippedBoundsInRoot())
        assertEquals(originalConnect, connect.getUnclippedBoundsInRoot())
    }

    @Test fun toolsAndSettingsInvokeTheirCallbacks() {
        val calls = mutableListOf<String>()
        compose.setContent {
            StartScreenContent(
                StartScreenState(),
                StartScreenActions(
                    onLogs = { calls += "logs" },
                    onDashboards = { calls += "dashboards" },
                    onSettings = { calls += "settings" },
                ),
            )
        }
        compose.onNodeWithText(context.getString(R.string.start_tools)).assertExists()
        compose.onNodeWithText(context.getString(R.string.start_firmware)).assertIsEnabled()
        compose.onNodeWithTag("start-logs").performScrollTo().performClick()
        compose.onNodeWithTag("start-dashboards").performScrollTo().performClick()
        compose.onNodeWithTag("start-settings").performScrollTo().performClick()
        assertEquals(listOf("logs", "dashboards", "settings"), calls)
    }

    @Test fun transportSelectorKeepsButtonStableAndLocksWhileConnecting() {
        var state by mutableStateOf(StartScreenState())
        compose.setContent {
            StartScreenContent(state, StartScreenActions(onUsbSelected = { state = state.copy(usbSelected = it) }))
        }
        val button = compose.onNodeWithTag("start-connect-button")
        val bounds = button.getUnclippedBoundsInRoot()
        val usb = compose.onNodeWithText("USB")
        val bt = compose.onNodeWithText("BT")
        usb.assertDoesNotExist()
        bt.assertDoesNotExist()
        compose.runOnIdle { state = StartScreenState(usbDeviceDetected = true) }
        usb.assertIsSelected()
        assertEquals(bounds, button.getUnclippedBoundsInRoot())
        val transport = compose.onNode(isToggleable())
        transport.assertIsOff().performClick()
        bt.assertIsSelected()
        transport.assertIsOn().performClick()
        usb.assertIsSelected()
        bt.performClick().assertIsSelected()
        usb.assertIsNotSelected()
        compose.runOnIdle { state = state.copy(connecting = true) }
        transport.assertIsNotEnabled().assertIsOn()
        usb.assertIsNotEnabled()
        bt.assertIsNotEnabled().assertIsSelected()
        compose.runOnIdle { state = state.copy(connecting = false) }
        usb.performClick().assertIsSelected()
        compose.runOnIdle { state = StartScreenState() }
        usb.assertDoesNotExist()
        bt.assertDoesNotExist()
    }

    @OptIn(ExperimentalTestApi::class)
    @Test fun toolsAdaptToPhoneAndTabletWindows() {
        var window by mutableStateOf(DpSize(360.dp, 800.dp))
        compose.setContent {
            DeviceConfigurationOverride(DeviceConfigurationOverride.ForcedSize(window)) {
                StartScreenContent(StartScreenState(usbDeviceDetected = true), StartScreenActions())
            }
        }
        for ((size, beside) in listOf(
            DpSize(360.dp, 800.dp) to false,
            DpSize(800.dp, 360.dp) to true,
            DpSize(800.dp, 1280.dp) to true,
            DpSize(1280.dp, 800.dp) to true,
        )) {
            compose.runOnIdle { window = size }
            val connect = compose.onNodeWithTag("start-connect-button").assertIsDisplayed().getUnclippedBoundsInRoot()
            compose.onNodeWithText("USB").assertIsDisplayed().assertIsSelected()
            compose.onNodeWithText("BT").assertIsDisplayed().assertIsEnabled()
            val logs = compose.onNodeWithTag("start-logs").assertIsDisplayed().getUnclippedBoundsInRoot()
            val firmware = compose.onNodeWithText(context.getString(R.string.start_firmware))
                .assertIsDisplayed().assertIsEnabled().getUnclippedBoundsInRoot()
            val dashboards = compose.onNodeWithTag("start-dashboards").assertIsEnabled().getUnclippedBoundsInRoot()
            assertTrue("Dashboards below firmware at $size", firmware.bottom <= dashboards.top)
            compose.onNodeWithTag("start-dashboards").performScrollTo().assertIsDisplayed()
            if (beside) {
                assertTrue("Tools beside connection at $size", connect.right <= logs.left && logs.bottom <= firmware.top)
            } else {
                assertTrue("Tools below connection at $size", connect.bottom <= logs.top && logs.right <= firmware.left)
            }
        }
    }

    @Test fun mainControlsRemainVisibleInCompactViewport() {
        compose.setContent {
            StartScreenContent(
                StartScreenState(usbDeviceDetected = true),
                StartScreenActions(),
                modifier = Modifier.size(width = 320.dp, height = 480.dp),
            )
        }
        compose.onNodeWithText(context.getString(R.string.connect)).assertIsDisplayed()
        compose.onNodeWithText("USB").assertIsDisplayed()
        compose.onNodeWithTag("start-logs").assertIsDisplayed()
        compose.onNodeWithTag("start-settings").assertIsDisplayed()
        compose.onNodeWithTag("start-dashboards").performScrollTo().assertIsDisplayed()
    }

    @Test fun pairingHelpRemainsAvailableAfterReturningWithAnUnnamedDevice() {
        val devices = mutableStateOf(emptyList<StartBluetoothDevice>())
        var opens = 0
        val selected = mutableListOf<String>()
        compose.setContent {
            StartScreenContent(
                StartScreenState(bluetoothDevices = devices.value),
                StartScreenActions(onOpenBluetoothSettings = { opens++ }, onBluetoothDeviceSelected = selected::add),
            )
        }
        compose.onNodeWithText(context.getString(R.string.bluetooth_no_paired_devices)).assertIsDisplayed()
        compose.onNodeWithText(context.getString(R.string.bluetooth_pair_first)).assertIsDisplayed()
        val settings = compose.onNodeWithText(context.getString(R.string.bluetooth_open_settings))
        captureBluetoothSheetScreenshotIfRequested("bluetooth-sheet-empty.png")
        settings.performClick()
        val address = "AA:BB:CC:DD:EE:01"
        compose.runOnIdle {
            assertEquals(1, opens)
            devices.value = listOf(StartBluetoothDevice(address, ""))
        }
        compose.onNodeWithText(context.getString(R.string.bluetooth_no_paired_devices)).assertDoesNotExist()
        compose.onNodeWithText(context.getString(R.string.bluetooth_pair_missing)).assertExists()
        captureBluetoothSheetScreenshotIfRequested("bluetooth-sheet-paired.png")
        settings.performClick()
        assertEquals(2, opens)
        assertTrue(selected.isEmpty())
        compose.onNodeWithText(context.getString(R.string.unknown_device)).performClick()
        assertEquals(listOf(address), selected)
    }

    @Test fun bluetoothSheetShowsRowsSelectsAddressAndDismisses() {
        val selected = mutableListOf<String>()
        var dismissed = 0
        compose.setContent {
            StartScreenContent(
                StartScreenState(
                    bluetoothDevices = listOf(
                        StartBluetoothDevice("AA:BB:CC:DD:EE:01", "ECU One"),
                        StartBluetoothDevice("AA:BB:CC:DD:EE:02", "ECU Two"),
                    ),
                ),
                StartScreenActions(onBluetoothDeviceSelected = selected::add, onBluetoothSheetDismissed = { dismissed++ }),
            )
        }
        compose.onNodeWithText(context.getString(R.string.bluetooth_paired_devices)).assertIsDisplayed()
        compose.onNodeWithText("ECU One").assertIsDisplayed()
        compose.onNodeWithText("AA:BB:CC:DD:EE:01").assertIsDisplayed().performClick()
        assertEquals(listOf("AA:BB:CC:DD:EE:01"), selected)
        assertEquals(0, dismissed)
    }

    @Test fun bluetoothSheetExpandsBeforeListScrollsAndKeepsRowsStableOnRefresh() {
        val selected = mutableListOf<String>()
        val devices = mutableStateOf(emptyList<StartBluetoothDevice>())
        compose.setContent {
            StartScreenContent(
                StartScreenState(bluetoothDevices = devices.value),
                StartScreenActions(onBluetoothDeviceSelected = selected::add),
            )
        }

        val heading = compose.onNodeWithText(context.getString(R.string.bluetooth_paired_devices))
        heading.assertIsDisplayed()
        compose.onNodeWithText("AA:BB:CC:DD:EE:01").assertDoesNotExist()
        val sheet = compose.onNodeWithTag("bluetooth-device-sheet")
        val sheetBounds = sheet.getUnclippedBoundsInRoot()
        val viewportHeightDp = context.resources.displayMetrics.heightPixels / compose.density.density
        val sheetHeightRatio = (sheetBounds.bottom.value - sheetBounds.top.value) / viewportHeightDp
        val headingBounds = heading.getUnclippedBoundsInRoot()
        val initialListBounds = compose.onNodeWithTag("bluetooth-device-list").getUnclippedBoundsInRoot()
        val contentTopRatio = headingBounds.top.value / viewportHeightDp
        val listBottomRatio = initialListBounds.bottom.value / viewportHeightDp
        assertTrue("The modal measures the full available window ($sheetHeightRatio)", sheetHeightRatio in 0.9f..1.05f)
        val compact = context.resources.configuration.screenHeightDp < 480
        if (compact) {
            assertTrue("Short windows open fully expanded ($contentTopRatio)", contentTopRatio < 0.3f)
        } else {
            assertTrue("Sheet content begins around mid-window ($contentTopRatio)", contentTopRatio in 0.43f..0.62f)
        }
        assertTrue("The list reaches the bottom safe-area edge ($listBottomRatio)", listBottomRatio >= 0.9f)

        // Add a few devices and confirm refresh doesn't move the sheet.
        (1..3).forEach { index ->
            compose.runOnIdle {
                devices.value = devices.value + StartBluetoothDevice(
                    "AA:BB:CC:DD:EE:${index.toString().padStart(2, '0')}",
                    "ECU $index",
                )
            }
        }
        compose.waitForIdle()
        val firstRow = compose.onNodeWithText("AA:BB:CC:DD:EE:01")
        firstRow.assertIsDisplayed()
        val firstRowBounds = firstRow.getUnclippedBoundsInRoot()
        assertEquals("Refresh keeps the initial sheet anchor fixed", headingBounds, heading.getUnclippedBoundsInRoot())
        captureBluetoothSheetScreenshotIfRequested("bluetooth-sheet-half-window.png")

        // Add more paired devices until the list overflows its fixed, full-height content viewport.
        (4..20).forEach { index ->
            compose.runOnIdle {
                devices.value = devices.value + StartBluetoothDevice(
                    "AA:BB:CC:DD:EE:${index.toString().padStart(2, '0')}",
                    "ECU $index",
                )
            }
        }

        compose.waitForIdle()
        assertEquals("The sheet heading stays in place while the list grows", headingBounds, heading.getUnclippedBoundsInRoot())
        assertEquals("The first device stays in place while the list grows", firstRowBounds, firstRow.getUnclippedBoundsInRoot())
        assertEquals("The sheet measurement stays fixed while the list grows", sheetBounds, sheet.getUnclippedBoundsInRoot())

        // Inject at the first row's original screen position, independent of its current semantics bounds.
        val rememberedCenter = Offset(
            x = (firstRowBounds.left + firstRowBounds.right).value * compose.density.density / 2f,
            y = (firstRowBounds.top + firstRowBounds.bottom).value * compose.density.density / 2f,
        )
        val currentRowBounds = firstRow.getUnclippedBoundsInRoot()
        firstRow.performTouchInput {
            click(
                Offset(
                    x = rememberedCenter.x - currentRowBounds.left.value * compose.density.density,
                    y = rememberedCenter.y - currentRowBounds.top.value * compose.density.density,
                ),
            )
        }
        assertEquals("The remembered row position still selects the same address", listOf("AA:BB:CC:DD:EE:01"), selected)

        compose.runOnIdle { selected.clear() }
        val list = compose.onNodeWithTag("bluetooth-device-list")
        if (!compact) {
            val firstRowOffsetBeforeExpansion = firstRow.getUnclippedBoundsInRoot().top.value - list.getUnclippedBoundsInRoot().top.value

            // A controlled, short upward swipe expands the partial sheet without leftover travel to scroll the list.
            val listBounds = list.getUnclippedBoundsInRoot()
            val visibleListHeightPx = (minOf(listBounds.bottom.value, viewportHeightDp) - maxOf(listBounds.top.value, 0f)) * compose.density.density
            list.performTouchInput {
                swipe(
                    start = Offset(width / 2f, visibleListHeightPx * 0.8f),
                    end = Offset(width / 2f, visibleListHeightPx * 0.3f),
                    durationMillis = 1800,
                )
            }
            compose.waitForIdle()
            val expandedHeadingBounds = heading.getUnclippedBoundsInRoot()
            val expandedHeadingTopRatio = expandedHeadingBounds.top.value / viewportHeightDp
            captureBluetoothSheetScreenshotIfRequested("bluetooth-sheet-expanded.png")
            val firstRowOffsetAfterExpansion = firstRow.getUnclippedBoundsInRoot().top.value - list.getUnclippedBoundsInRoot().top.value
            assertTrue("The first swipe expands the sheet to the top ($expandedHeadingTopRatio)", expandedHeadingTopRatio < 0.15f)
            assertTrue("The first device stays at the list start during expansion", abs(firstRowOffsetBeforeExpansion - firstRowOffsetAfterExpansion) < 4f)
            firstRow.assertIsDisplayed()
        }

        // Further upward swipes now scroll inside the expanded sheet.
        repeat(8) {
            list.performTouchInput { swipeUp() }
            compose.waitForIdle()
        }
        val lastAddress = "AA:BB:CC:DD:EE:20"
        compose.onNodeWithText(lastAddress).assertIsDisplayed().performClick()
        assertEquals(listOf(lastAddress), selected)
    }

    @Test fun bluetoothSheetDismissCallsCleanupCallback() {
        var dismissed = 0
        compose.setContent {
            StartScreenContent(StartScreenState(bluetoothDevices = emptyList()), StartScreenActions(onBluetoothSheetDismissed = { dismissed++ }))
        }
        compose.onNodeWithText(context.getString(R.string.bluetooth_paired_devices)).performTouchInput { swipeDown() }
        compose.waitForIdle()
        assertEquals(1, dismissed)
    }

    @Test fun permissionRationaleOffersConfirmAndCancelCallbacks() {
        val calls = mutableListOf<String>()
        val step = mutableStateOf(BluetoothPermissionStep.RATIONALE)
        compose.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale = 1.5f)) {
                StartScreenContent(StartScreenState(bluetoothPermissionStep = step.value), StartScreenActions(
                    onPermissionConfirmed = { calls += "confirm" }, onPermissionCancelled = { calls += "cancel" },
                ))
            }
        }
        compose.onNodeWithText(context.getString(R.string.permission_rationale_message)).assertIsDisplayed()
        compose.onNodeWithText(context.getString(android.R.string.cancel)).performClick()
        compose.onNodeWithText(context.getString(R.string.bluetooth_permission_continue)).performClick()
        compose.runOnIdle { step.value = BluetoothPermissionStep.SETTINGS }
        compose.onNodeWithText(context.getString(R.string.bluetooth_nearby_settings)).assertIsDisplayed()
        compose.onNodeWithText(context.getString(R.string.open_settings)).performClick()
        compose.runOnIdle { step.value = BluetoothPermissionStep.IN_SETTINGS }
        compose.onNodeWithText(context.getString(R.string.open_settings)).assertDoesNotExist()
        assertEquals(listOf("cancel", "confirm", "confirm"), calls)
    }
}
