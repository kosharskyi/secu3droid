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
package org.secu3.android.ui.firmwareeditor

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.result.ActivityResultRegistryOwner
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.secu3.android.R
import org.secu3.android.domain.firmware.FirmwareEditorSession
import org.secu3.android.domain.firmware.FirmwareFileStore
import org.secu3.android.domain.firmware.FirmwareImage
import org.secu3.android.ui.compose.SecuComposeTheme
import org.secu3.android.ui.ltft.LtftTestPickerRegistry
import org.secu3.android.ui.messages.UiMessageQueue

@OptIn(ExperimentalTestApi::class)
class FirmwareEditorRouteTest {
    @get:Rule val compose = createComposeRule()
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val picker = LtftTestPickerRegistry(context)
    private val owner = object : ActivityResultRegistryOwner {
        override val activityResultRegistry = picker
    }
    private val image = FirmwareImage()
    private val session = FirmwareEditorSession(image, FirmwareFileStore(image))
    private val messages = UiMessageQueue()
    private val vm = FirmwareEditorViewModel(context, session, messages)
    private var exits = 0

    private fun launchEditor(): StateRestorationTester {
        val restoration = StateRestorationTester(compose)
        restoration.setContent {
            CompositionLocalProvider(LocalActivityResultRegistryOwner provides owner) {
                SecuComposeTheme { FirmwareEditorRoute(vm) { exits++ } }
            }
        }
        return restoration
    }

    private fun click(label: Int) = compose.onNodeWithText(context.getString(label)).performScrollTo().performClick()
    private fun up() = compose.onNodeWithContentDescription(context.getString(R.string.back)).performClick()
    private fun answer(label: Int) =
        compose.onNode(hasText(context.getString(label)) and hasAnyAncestor(isDialog())).performClick()

    private fun respond(uri: Uri?) {
        compose.runOnIdle { picker.respond(uri) }
        compose.waitUntil(timeoutMillis = 5_000) { vm.step.value !== EditorStep.Working }
        compose.waitForIdle()
    }

    private fun edit() {
        runBlocking { assertEquals(FirmwareEditorSession.Result.Success, session.editData(112522, byteArrayOf(42))) }
        compose.waitForIdle()
    }

    @Test fun openSaveAsAndRestorePendingDestinationWithoutRelaunch() {
        val input = File.createTempFile("FW-", ".A90", context.cacheDir)
        val output = File.createTempFile("export-", ".hex", context.cacheDir)
        try {
            input.writeBytes(image.encodeHex(source()))
            val restoration = launchEditor()
            click(R.string.firmware_select_file)
            compose.runOnIdle { assertEquals(Intent.ACTION_OPEN_DOCUMENT, picker.intent.action) }
            respond(Uri.fromFile(input))
            compose.onNodeWithText(input.name).performScrollTo().assertIsDisplayed()
            compose.onNodeWithText(context.getString(R.string.editor_crc_mismatch)).performScrollTo().assertIsDisplayed()
            click(R.string.editor_save_as)
            compose.onNodeWithText("BIN").assertIsSelected()
            compose.onNodeWithText("HEX").performClick()
            restoration.emulateSavedInstanceStateRestore()
            compose.onNodeWithText("HEX").assertIsSelected()
            answer(R.string.firmware_destination)
            compose.runOnIdle {
                assertEquals(Intent.ACTION_CREATE_DOCUMENT, picker.intent.action)
                assertEquals(input.nameWithoutExtension + ".hex", picker.intent.getStringExtra(Intent.EXTRA_TITLE))
            }
            restoration.emulateSavedInstanceStateRestore()
            compose.runOnIdle { assertEquals(2, picker.launches) }
            respond(Uri.fromFile(output))
            compose.onNodeWithText(output.name).performScrollTo().assertIsDisplayed()
            compose.onNodeWithText(context.getString(R.string.firmware_crc_verified)).performScrollTo().assertIsDisplayed()
            assertEquals(R.string.editor_saved, messages.pending.value.single().textRes)
            assertArrayEquals(session.state.value!!.image.originalBytes(), image.parse(output.readBytes()))
            assertArrayEquals(image.encodeHex(source()), input.readBytes())
        } finally {
            input.delete()
            output.delete()
        }
    }

    @Test fun unsavedRevisionSurvivesDiscardThenInvalidOpenAndCanceledOrFailedSaveOnExit() {
        val source = source()
        runBlocking { session.openDump(source) }
        edit()
        val revision = session.state.value
        val restoration = launchEditor()
        click(R.string.firmware_replace_file)
        restoration.emulateSavedInstanceStateRestore()
        compose.runOnIdle { assertEquals(0, picker.launches) }
        answer(R.string.dashboard_editor_discard)
        respond(null)
        assertSame(revision, session.state.value)
        click(R.string.firmware_replace_file)
        answer(R.string.dashboard_editor_discard)
        val invalid = File.createTempFile("invalid-", ".bin", context.cacheDir)
        try {
            respond(Uri.fromFile(invalid))
            compose.onNodeWithText(context.getString(R.string.firmware_invalid_file)).assertExists()
            answer(android.R.string.ok)
        } finally {
            invalid.delete()
        }
        assertSame(revision, session.state.value)
        up()
        answer(android.R.string.cancel)
        up()
        answer(R.string.editor_save_as)
        answer(R.string.firmware_destination)
        respond(null)
        up()
        answer(R.string.editor_save_as)
        answer(R.string.firmware_destination)
        respond(Uri.parse("content://missing.firmware.editor/failed"))
        compose.onNodeWithText(context.getString(R.string.editor_save_failed)).assertExists()
        answer(android.R.string.ok)
        assertSame(revision, session.state.value)
        assertEquals(0, exits)
        up()
        answer(R.string.dashboard_editor_discard)
        compose.runOnIdle { assertEquals(1, exits) }
        assertNull(session.state.value)
    }

    @Test fun successfulSaveContinuesOpenOrExitOnce() {
        runBlocking { session.openDump(source()) }
        edit()
        launchEditor()
        val file = File.createTempFile("working-", ".bin", context.cacheDir)
        try {
            click(R.string.firmware_replace_file)
            answer(R.string.editor_save_as)
            answer(R.string.firmware_destination)
            respond(Uri.fromFile(file))
            compose.waitUntil(timeoutMillis = 5_000) { picker.launches == 2 }
            compose.runOnIdle { assertEquals(Intent.ACTION_OPEN_DOCUMENT, picker.intent.action) }
            respond(null)
            assertFalse(session.state.value!!.modified)
            assertEquals(42, file.readBytes()[112522].toInt())
            runBlocking { session.editData(112522, byteArrayOf(23)) }
            up()
            answer(R.string.editor_save_as)
            answer(R.string.firmware_destination)
            respond(Uri.fromFile(file))
            compose.waitUntil(timeoutMillis = 5_000) { exits == 1 }
            assertEquals(23, file.readBytes()[112522].toInt())
            assertNull(session.state.value)
        } finally {
            file.delete()
        }
    }

    @Test fun detailsAndCopyOnlyModeStayAccessibleAcrossWindowSizes() {
        val bytes = source()
        "Test 5.0".toByteArray().copyInto(bytes, 128967)
        runBlocking { session.openDump(bytes) }
        var window by mutableStateOf(DpSize(360.dp, 800.dp))
        compose.setContent {
            DeviceConfigurationOverride(DeviceConfigurationOverride.ForcedSize(window)) {
                SecuComposeTheme { FirmwareEditorRoute(vm) { exits++ } }
            }
        }
        for (size in listOf(DpSize(360.dp, 800.dp), DpSize(800.dp, 360.dp), DpSize(800.dp, 1280.dp), DpSize(1280.dp, 800.dp))) {
            compose.runOnIdle { window = size }
            for (text in listOf(
                context.getString(R.string.editor_save_as), context.getString(R.string.firmware_replace_file),
                context.getString(R.string.firmware_version, "5.0"), context.getString(R.string.editor_structure, "0.0"),
                context.getString(R.string.editor_io, "4.0"), "Test 5.0",
            )) compose.onNodeWithText(text).performScrollTo().assertIsDisplayed()
            compose.onNodeWithTag("firmware-capability-ATMEGA1284-enabled", useUnmergedTree = true)
                .performScrollTo().assertIsSelected()
            compose.onNodeWithTag("firmware-capability-ODDFIRE_ALGO-disabled", useUnmergedTree = true)
                .performScrollTo().assertIsNotSelected()
            compose.onNodeWithText(context.getString(R.string.firmware_enabled_capabilities) + " (1)")
                .performScrollTo().assertIsDisplayed()
            compose.onNodeWithText(context.getString(R.string.firmware_crc_recalculated)).assertDoesNotExist()
        }
        bytes[112512] = 0x0E // The legacy bit 3 must not be counted.
        runBlocking { assertEquals(FirmwareEditorSession.Result.Success, session.openDump(bytes)) }
        compose.onNodeWithTag("firmware-capability-ODDFIRE_ALGO-enabled", useUnmergedTree = true)
            .performScrollTo().assertIsSelected()
        compose.onNodeWithText(context.getString(R.string.firmware_enabled_capabilities) + " (2)")
            .performScrollTo().assertIsDisplayed()
        bytes[112519] = 0x49
        runBlocking { assertEquals(FirmwareEditorSession.Result.Success, session.openDump(bytes)) }
        compose.onNodeWithText(context.getString(R.string.editor_copy_only)).performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Test 5.0").assertDoesNotExist()
        compose.onNodeWithText(context.getString(R.string.editor_save_as)).performScrollTo().assertIsEnabled()
    }

    private fun source() = ByteArray(131072).apply {
        "SECU-3 Firmware, Copyright (C) 2007 A. Shabelnikov, http://secu-3.org".toByteArray().copyInto(this, 20)
        byteArrayOf(0x40, 0x70, 3, 2).copyInto(this, 112509)
        byteArrayOf(0x50, 0x7a, 3).copyInto(this, 112519)
        byteArrayOf(0x76, 0x40, 0x34, 0x12).copyInto(this, 129020)
        fill(0x61, 129024, size - 4)
        "1284".toByteArray().copyInto(this, size - 4)
    }

}
