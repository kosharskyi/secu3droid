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
import android.hardware.usb.UsbManager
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
import androidx.compose.ui.text.intl.LocaleList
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
import org.secu3.android.domain.firmware.FirmwareDump
import org.secu3.android.domain.firmware.FirmwareExportFormat
import org.secu3.android.domain.firmware.FirmwareMemory
import org.secu3.android.domain.firmware.FirmwareTransferState
import org.secu3.android.domain.firmware.FirmwareImage
import org.secu3.android.domain.firmware.FirmwareTransferSession
import org.secu3.android.connection.UsbFirmwareConnection
import org.secu3.android.connection.UsbSerialTransport
import org.secu3.android.ui.firmwaretools.FirmwareToolsViewModel
import org.secu3.android.ui.firmwaretools.FirmwareToolsRoute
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
    private val transport = UsbSerialTransport(context.getSystemService(UsbManager::class.java)!!)
    private val transfers = FirmwareTransferSession(UsbFirmwareConnection(transport), image, FirmwareFileStore(image), transport)
    private val vm = FirmwareEditorViewModel(context, session, messages, transfers)
    private val usb = FirmwareToolsViewModel(context, transport, transfers)
    private var exits = 0

    private fun launchTools(editing: Boolean = false): StateRestorationTester {
        val restoration = StateRestorationTester(compose)
        restoration.setContent {
            CompositionLocalProvider(LocalActivityResultRegistryOwner provides owner) {
                SecuComposeTheme {
                    if (editing) FirmwareEditorRoute(vm, {}, {}) { exits++ }
                    else FirmwareToolsRoute(usb, vm, { exits++ }, {})
                }
            }
        }
        return restoration
    }

    private fun click(label: Int) = compose.onNodeWithText(context.getString(label)).performScrollTo().performClick()
    private fun replaceFile() {
        compose.onNodeWithContentDescription(context.getString(R.string.firmware_file_actions)).performScrollTo().performClick()
        compose.onNodeWithText(context.getString(R.string.firmware_open_another)).performClick()
    }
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

    @Test fun incompatibleImageRequiresConfirmationAndSavesTheInspectedBytesOnly() {
        val input = File.createTempFile("old-", ".bin", context.cacheDir)
        val output = File.createTempFile("copy-", ".bin", context.cacheDir)
        try {
            val original = source().apply { this[112519] = 0x49 }
            input.writeBytes(original)
            val restoration = launchTools()
            click(R.string.editor_open)
            respond(Uri.fromFile(input))
            answer(android.R.string.cancel)
            assertNull(session.state.value)
            click(R.string.editor_open)
            respond(Uri.fromFile(input))
            restoration.emulateSavedInstanceStateRestore()
            input.writeBytes(source())
            answer(R.string.firmware_open_copy)
            compose.waitUntil(timeoutMillis = 5000) { session.state.value != null }
            compose.onNodeWithText(context.getString(R.string.firmware_copy_only)).performScrollTo().assertIsDisplayed()
            compose.onNodeWithText(context.getString(R.string.dashboard_editor_edit)).assertDoesNotExist()
            compose.onNodeWithText(context.getString(R.string.firmware_write)).assertDoesNotExist()
            click(R.string.sec_information)
            compose.onNodeWithText(context.getString(R.string.firmware_crc_recalculation_hint)).assertDoesNotExist()
            compose.onNodeWithContentDescription(context.getString(R.string.close)).performClick()
            click(R.string.editor_save_as)
            answer(R.string.firmware_destination)
            respond(Uri.fromFile(output))
            assertArrayEquals(original, output.readBytes())
            assertFalse(session.state.value!!.image.details.editable)
        } finally {
            input.delete()
            output.delete()
        }
    }

    @Test fun retryRawFlashExportKeepsTheDirtyDocumentAndFormatAcrossRotation() {
        val raw = ByteArray(131072) { it.toByte() }
        runBlocking {
            session.openDump(source())
            session.editData(112522, byteArrayOf(42))
            transfers.saveDump(context.contentResolver, Uri.parse("content://missing.firmware.test/output"),
                FirmwareExportFormat.Bin, FirmwareDump(FirmwareMemory.Flash, raw))
        }
        val dirty = checkNotNull(session.state.value)
        assertTrue(dirty.modified)
        val output = File.createTempFile("backup-", ".hex", context.cacheDir)
        try {
            val restoration = launchTools()
            click(R.string.firmware_retry_save)
            compose.onNodeWithText("HEX").performClick()
            answer(R.string.firmware_destination)
            restoration.emulateSavedInstanceStateRestore()
            compose.runOnIdle { assertEquals("SECU-3-FLASH.hex", picker.intent.getStringExtra(Intent.EXTRA_TITLE)) }
            respond(Uri.fromFile(output))
            compose.waitUntil(timeoutMillis = 5000) { transfers.state.value is FirmwareTransferState.Saved }
            assertSame(dirty, session.state.value)
            assertArrayEquals(image.encodeHex(raw), output.readBytes())
        } finally {
            output.delete()
        }
    }

    @Test fun openSaveAsAndRestorePendingDestinationWithoutRelaunch() {
        val input = File.createTempFile("FW-", ".A90", context.cacheDir)
        val output = File.createTempFile("export-", ".hex", context.cacheDir)
        try {
            input.writeBytes(image.encodeHex(source()))
            val restoration = launchTools()
            click(R.string.editor_open)
            compose.runOnIdle { assertEquals(Intent.ACTION_OPEN_DOCUMENT, picker.intent.action) }
            respond(Uri.fromFile(input))
            compose.onNodeWithText(input.name).performScrollTo().assertIsDisplayed()
            compose.onNodeWithText("CRC", substring = true, ignoreCase = true).assertDoesNotExist()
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
            compose.onNodeWithText("CRC", substring = true, ignoreCase = true).assertDoesNotExist()
            assertEquals(R.string.editor_saved, messages.pending.value.single().textRes)
            edit()
            compose.onNodeWithText(context.getString(R.string.dashboard_editor_unsaved_title)).performScrollTo().assertIsDisplayed()
            compose.onNodeWithText("CRC", substring = true, ignoreCase = true).assertDoesNotExist()
            runBlocking { session.editData(112522, byteArrayOf(0)) }
            compose.onNodeWithText(context.getString(R.string.dashboard_editor_unsaved_title)).assertDoesNotExist()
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
        val restoration = launchTools()
        compose.onNodeWithText("CRC", substring = true, ignoreCase = true).assertDoesNotExist()
        replaceFile()
        restoration.emulateSavedInstanceStateRestore()
        compose.runOnIdle { assertEquals(0, picker.launches) }
        answer(R.string.dashboard_editor_discard)
        respond(null)
        assertSame(revision, session.state.value)
        replaceFile()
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
        launchTools()
        val file = File.createTempFile("working-", ".bin", context.cacheDir)
        try {
            replaceFile()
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

    @Test fun readUsesTheExistingUnsavedChangesDialogAndOnlyContinuesAfterSaving() {
        org.junit.Assume.assumeTrue(context.getSystemService(UsbManager::class.java)!!.deviceList.isEmpty())
        runBlocking { session.openDump(source()) }
        edit()
        val dirty = checkNotNull(session.state.value)
        vm.request(EditorStep.Next.Read)
        val prompt = vm.step.value as EditorStep.Confirm
        assertSame(dirty, prompt.revision)
        vm.discard(prompt)
        val read = vm.step.value as EditorStep.Read
        assertTrue(vm.claimRead(read))
        assertFalse(vm.claimRead(read))
        assertTrue(read.transfer.isCurrent)
        assertSame(dirty, session.state.value)
        launchTools()
        compose.runOnIdle { vm.request(EditorStep.Next.Read) }
        answer(R.string.editor_save_as)
        answer(R.string.firmware_destination)
        respond(null)
        assertSame(dirty, session.state.value)
        assertSame(EditorStep.Ready, vm.step.value)
        assertEquals(1, picker.launches)
        compose.runOnIdle { vm.request(EditorStep.Next.Read) }
        answer(R.string.editor_save_as)
        answer(R.string.firmware_destination)
        val file = File.createTempFile("before-read-", ".bin", context.cacheDir)
        try {
            respond(Uri.fromFile(file))
            assertFalse(session.state.value!!.modified)
            assertFalse(read.transfer.isCurrent)
            assertEquals(2, picker.launches)
            compose.onNodeWithText(context.getString(R.string.firmware_read_device_error)).assertExists()
            replaceFile()
            respond(Uri.fromFile(file))
            compose.onNodeWithText(context.getString(R.string.firmware_read_device_error)).assertDoesNotExist()
        } finally {
            file.delete()
        }
    }

    @Test fun importKeepsTheSelectedBytesAcrossRotationAndAllowsCancelOrExplicitOverride() {
        val dump = File.createTempFile("reserve-", ".raw", context.cacheDir)
        try {
            runBlocking { session.openDump(source()) }
            val restoration = launchTools(editing = true)
            edit()
            val dirty = checkNotNull(session.state.value)
            click(R.string.editor_import_parameters)
            compose.runOnIdle { assertEquals(Intent.ACTION_OPEN_DOCUMENT, picker.intent.action) }
            respond(null)
            assertSame(dirty, session.state.value)
            click(R.string.editor_import_parameters)
            respond(Uri.fromFile(dump))
            compose.onNodeWithText(context.getString(R.string.firmware_invalid_eeprom)).assertExists()
            answer(android.R.string.ok)
            assertSame(dirty, session.state.value)

            dump.writeBytes(ByteArray(4096))
            click(R.string.editor_import_parameters)
            restoration.emulateSavedInstanceStateRestore()
            compose.runOnIdle { assertEquals(3, picker.launches) }
            respond(Uri.fromFile(dump))
            compose.onNodeWithText(context.getString(R.string.editor_import_crc)).assertExists()
            answer(android.R.string.cancel)
            assertSame(dirty, session.state.value)
            click(R.string.editor_import_parameters)
            respond(Uri.fromFile(dump))
            restoration.emulateSavedInstanceStateRestore()
            dump.delete()
            answer(R.string.editor_import)
            compose.waitUntil(timeoutMillis = 5_000) { vm.step.value === EditorStep.Ready }
            val updated = checkNotNull(session.state.value)
            assertTrue(updated.modified)
            assertArrayEquals(source().apply { this[112522 + 151] = 2 }, updated.image.originalBytes())
            assertEquals(4, picker.launches)
        } finally {
            dump.delete()
        }
    }

    @Test fun unmodifiedDumpRequiresConfirmationBeforeClosing() {
        runBlocking { session.openDump(source()) }
        val original = session.state.value
        launchTools()
        up()
        compose.onNodeWithText(context.getString(R.string.editor_dump_warning)).assertExists()
        answer(android.R.string.cancel)
        assertSame(original, session.state.value)
        compose.onNodeWithContentDescription(context.getString(R.string.firmware_file_actions)).performScrollTo().performClick()
        compose.onNodeWithText(context.getString(R.string.editor_close)).performClick()
        answer(R.string.dashboard_editor_discard)
        compose.waitUntil(5000) { session.state.value == null }
        compose.onNodeWithText(context.getString(R.string.editor_empty)).assertExists()
        assertEquals(0, exits)
    }

    @Test fun editorUsesTheCurrentDocumentAcrossWindowSizes() {
        runBlocking { session.openDump(source()) }
        edit()
        val revision = session.state.value
        var window by mutableStateOf(DpSize(360.dp, 800.dp))
        compose.setContent {
            DeviceConfigurationOverride(DeviceConfigurationOverride.ForcedSize(window)) {
                SecuComposeTheme { FirmwareEditorRoute(vm, {}, {}) { exits++ } }
            }
        }
        for (size in listOf(DpSize(360.dp, 800.dp), DpSize(800.dp, 360.dp), DpSize(800.dp, 1280.dp), DpSize(1280.dp, 800.dp))) {
            compose.runOnIdle { window = size }
            for (id in listOf(R.string.editor_reserve, R.string.editor_import_parameters, R.string.editor_io_remapping, R.string.dashboard_editor_unsaved_title)) {
                compose.onNodeWithText(context.getString(id)).performScrollTo().assertIsDisplayed()
            }
            for (id in listOf(R.string.editor_open, R.string.editor_save_as, R.string.editor_read, R.string.firmware_write)) {
                compose.onNodeWithText(context.getString(id)).assertDoesNotExist()
            }
            compose.onNodeWithTag("firmware-capability-ATMEGA1284-enabled", useUnmergedTree = true)
                .assertDoesNotExist()
            compose.onNodeWithText("FLASH test build").performScrollTo().assertIsDisplayed()
        }
        up()
        compose.runOnIdle { assertEquals(1, exits) }
        assertSame(revision, session.state.value)
    }

    private fun ioSource(secu3T: Boolean) = source().apply {
        this[112509] = 0x45
        if (secu3T) this[112514] = 2
        this[112505] = 1
        this[112507] = 2
        for (slot in 0..1) {
            val offset = slot * 2
            this[111632 + offset] = (10 + slot).toByte()
            this[111730 + offset] = (20 + slot).toByte()
            this[111828 + offset] = (30 + slot).toByte()
            this[111926 + offset] = (40 + slot).toByte()
            this[112024 + offset] = (10 + slot).toByte()
            this[112240 + offset] = (30 + slot).toByte()
        }
    }

    @Test fun ioChoiceSurvivesRecreationAndUpdatesBothPinsAndInversion() {
        runBlocking { session.openDump(ioSource(secu3T = true)) }
        val initial = session.state.value
        val restoration = StateRestorationTester(compose)
        restoration.setContent { SecuComposeTheme { FirmwareIoRoute(vm) { exits++ } } }
        val first = compose.onNodeWithTag("io-pin-0")
        val second = compose.onNodeWithTag("io-pin-1")
        val invert = compose.onNodeWithTag("io-invert-0")
        fun choose(text: String) {
            compose.onNode(hasText(text) and hasAnyAncestor(isDialog())).performScrollTo().performClick()
            compose.waitUntil(5000) { vm.step.value === EditorStep.Ready }
            compose.waitForIdle()
        }
        first.assertTextContains("IGN_OUT1").performClick()
        answer(android.R.string.cancel)
        assertSame(initial, session.state.value)
        first.performClick()
        restoration.emulateSavedInstanceStateRestore()
        choose("IGN_OUT2")
        first.assertTextContains("IGN_OUT2")
        second.assertTextContains(context.getString(R.string.editor_io_free))
        compose.onNodeWithTag("io-invert-1").assertIsNotEnabled()
        invert.assertIsOff().performClick()
        compose.waitUntil(5000) { session.state.value!!.ioRemapping!!.slots[0].inverted }
        invert.assertIsOn()
        restoration.emulateSavedInstanceStateRestore()
        invert.assertIsOn()
        first.assertTextContains("IGN_OUT2").performClick()
        choose(context.getString(R.string.editor_io_default))
        second.assertTextContains(context.getString(R.string.editor_io_default))
        invert.assertIsOn().performClick()
        compose.waitUntil(5000) { session.state.value?.modified == false }
        assertArrayEquals(initial!!.image.originalBytes(), session.state.value!!.image.originalBytes())
        up()
        compose.runOnIdle { assertEquals(1, exits) }
    }

    @Test fun ioGuideAndPinHintsSurviveRecreationWithoutEditing() {
        runBlocking { session.openDump(ioSource(secu3T = true)) }
        val original = session.state.value
        val restoration = StateRestorationTester(compose)
        restoration.setContent { SecuComposeTheme { FirmwareIoRoute(vm) {} } }
        val grid = compose.onNodeWithTag("io-pins")
        grid.performScrollToKey(5)
        compose.onNodeWithTag("io-pin-5").assertTextContains(context.getString(R.string.io_help_spark, 6))
        compose.onAllNodesWithText(context.getString(R.string.io_help_pwm_hint)).onFirst().assertIsDisplayed()
        compose.onNodeWithContentDescription(context.getString(R.string.io_help_guide)).performClick()
        compose.onNodeWithText("OTS_I").performScrollTo().assertIsDisplayed()
        restoration.emulateSavedInstanceStateRestore()
        compose.onNodeWithText("OTS_I").assertIsDisplayed()
        answer(R.string.close)
        compose.onNode(isDialog()).assertDoesNotExist()
        assertSame(original, session.state.value)
    }

    @Test fun ioGridKeepsBothGroupsAndRestrictedControlsAccessibleAcrossWindowSizes() {
        val bytes = ioSource(secu3T = false).apply {
            this[112024 + 214] = 99
            this[112240 + 214] = 98
        }
        runBlocking { session.openDump(bytes) }
        val original = session.state.value
        assertEquals(listOf(107), original!!.ioRemapping!!.unknownPlugIds)
        var size by mutableStateOf(DpSize(280.dp, 480.dp))
        compose.setContent {
            DeviceConfigurationOverride(DeviceConfigurationOverride.ForcedSize(size)) {
                DeviceConfigurationOverride(DeviceConfigurationOverride.Locales(LocaleList("uk-UA"))) {
                    SecuComposeTheme(darkTheme = true) { FirmwareIoRoute(vm) { exits++ } }
                }
            }
        }
        val grid = compose.onNodeWithTag("io-pins")
        compose.onNodeWithText("107", substring = true).assertIsDisplayed()
        compose.onNodeWithContentDescription("Довідник функцій I/O").performClick()
        compose.onNodeWithText("Виходи запалювання").assertIsDisplayed()
        compose.onNodeWithText("Закрити").performClick()
        for (window in listOf(
            DpSize(280.dp, 480.dp), DpSize(360.dp, 800.dp), DpSize(800.dp, 360.dp),
            DpSize(800.dp, 1280.dp), DpSize(1280.dp, 800.dp),
        )) {
            compose.runOnIdle { size = window }
            grid.performScrollToKey(0)
            compose.onNodeWithTag("io-pin-0").assertIsDisplayed().assertTextContains("IGN_O1").performClick()
            compose.onNode(hasText("SM_DIR") and hasAnyAncestor(isDialog())).performScrollTo().assertIsDisplayed()
            answer(android.R.string.cancel)
            grid.performScrollToKey(31)
            compose.onNodeWithTag("io-pin-31").assertIsDisplayed().assertIsNotEnabled()
            compose.onNodeWithTag("io-invert-31").assertIsNotEnabled()
            compose.onNodeWithText("TPIC8101", substring = true).assertIsDisplayed()
            grid.performScrollToKey(38)
            compose.onNodeWithTag("io-pin-38").assertIsDisplayed().assertIsEnabled()
            compose.onNodeWithTag("io-invert-38").assertIsNotEnabled()
            grid.performScrollToKey(39)
            compose.onNodeWithTag("io-pin-39").assertIsDisplayed().assertTextContains("GPA4_I")
            compose.onNodeWithTag("io-pin-41").assertDoesNotExist()
        }
        assertSame(original, session.state.value)
    }

    @Test fun largeFontKeepsTheSelectedPinAndInversionAccessibleAfterResize() {
        runBlocking { session.openDump(ioSource(secu3T = true)) }
        var size by mutableStateOf(DpSize(320.dp, 640.dp))
        val restoration = StateRestorationTester(compose)
        restoration.setContent {
            DeviceConfigurationOverride(DeviceConfigurationOverride.ForcedSize(size)) {
                DeviceConfigurationOverride(DeviceConfigurationOverride.FontScale(1.5f)) {
                    SecuComposeTheme { FirmwareIoRoute(vm) {} }
                }
            }
        }
        compose.onNodeWithTag("io-pins").performScrollToKey(1)
        val pin = compose.onNodeWithTag("io-pin-1")
        pin.assertIsDisplayed().assertTextContains("IGN_OUT2").performClick()
        compose.runOnIdle { size = DpSize(640.dp, 320.dp) }
        restoration.emulateSavedInstanceStateRestore()
        compose.onNode(hasText("INJ_OUT6") and hasAnyAncestor(isDialog())).performScrollTo().performClick()
        compose.waitUntil(5000) { session.state.value?.ioRemapping?.slots?.get(1)?.plugId == 79 }
        pin.assertIsDisplayed().assertTextContains("INJ_OUT6")
        compose.onNodeWithTag("io-invert-1").assertIsDisplayed().assertIsOff().performClick()
        compose.waitUntil(5000) { session.state.value!!.ioRemapping!!.slots[1].inverted }
        compose.runOnIdle { size = DpSize(320.dp, 640.dp) }
        pin.assertIsDisplayed().assertTextContains("INJ_OUT6")
        compose.onNodeWithTag("io-invert-1").assertIsOn()
    }

    @Test fun ioRouteReturnsWithoutAnEditableDocument() {
        compose.setContent { SecuComposeTheme { FirmwareIoRoute(vm) { exits++ } } }
        compose.waitUntil(5000) { exits == 1 }
        compose.onNodeWithTag("io-pins").assertDoesNotExist()
    }

    private fun source() = ByteArray(131072).apply {
        "SECU-3 Firmware, Copyright (C) 2007 A. Shabelnikov, http://secu-3.org".toByteArray().copyInto(this, 20)
        byteArrayOf(0x40, 0x70, 3, 2).copyInto(this, 112509)
        byteArrayOf(0x50, 0x7a, 3).copyInto(this, 112519)
        "FLASH test build".toByteArray().copyInto(this, 128967)
        byteArrayOf(0x76, 0x40, 0x34, 0x12).copyInto(this, 129020)
        fill(0x61, 129024, size - 4)
        "1284".toByteArray().copyInto(this, size - 4)
    }

}
