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
package org.secu3.android.domain.firmware

import android.content.ContentProvider
import android.content.ContentResolver
import android.content.ContentValues
import android.database.MatrixCursor
import android.net.Uri
import android.os.Build
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.secu3.android.domain.firmware.FirmwareEditorSession.Result
import org.secu3.android.domain.parameters.FirmwareParameterSource
import org.secu3.android.domain.parameters.FuelInjectionControl
import org.secu3.android.domain.parameters.ParameterPage
import org.secu3.android.domain.parameters.ParameterReadResult
import org.secu3.android.domain.parameters.ParameterSessionEvent
import org.secu3.android.models.packets.out.params.InjctrParPacket
import org.secu3.android.utils.prefs.FuelDensities

class FirmwareEditorSessionTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val resolver = context.contentResolver
    private val firmware = FirmwareImage()
    private val session = FirmwareEditorSession(firmware, FirmwareFileStore(firmware))
    private val missing = Uri.parse("content://missing.firmware.test/editor")

    // SECU-3i INJ_O5, with distinct normal and inverted INIT and DATA addresses.
    private fun ioSource() = source().apply {
        this[112509] = 0x45
        this[111632 + 20] = 11
        this[111730 + 20] = 12
        this[111828 + 20] = 13
        this[111926 + 20] = 14
        this[112024 + 20] = 11
        this[112240 + 20] = 13
        this[112456 + 10] = 10
        this[112505] = 1
        this[112507] = 2
        this[112522 + 151] = 2
    }

    @Test fun ioFileRepairAndSaveAsUseSeparateBaselinesAndReopenInvertedAssignments() = runBlocking {
        val input = File.createTempFile("io-original-", ".bin", context.cacheDir)
        val output = File.createTempFile("io-saved-", ".hex", context.cacheDir)
        try {
            val bytes = ioSource().apply {
                this[112024 + 98] = 11 // duplicate plug 49
                this[112240 + 98] = 13
            }
            input.writeBytes(bytes)
            val uri = Uri.fromFile(output)
            assertEquals(Result.Success, session.openFile(resolver, Uri.fromFile(input)))
            val repaired = checkNotNull(session.state.value)
            assertTrue(repaired.modified)
            assertEquals(1, repaired.ioRemapping!!.plugs[49].init)
            assertEquals(Result.UnsavedChanges, session.close())
            assertEquals(Result.Success, session.selectIo(repaired, 10, 49))
            val selected = checkNotNull(session.state.value)
            assertEquals(repaired.uri, selected.uri)
            assertEquals(Result.Success, session.setIoInverted(selected, 10, true))
            val edited = checkNotNull(session.state.value)
            assertEquals(Result.SaveFailed, session.save(resolver, missing, FirmwareExportFormat.Bin))
            assertSame(edited, session.state.value)
            assertEquals(Result.Success, session.save(resolver, uri, FirmwareExportFormat.Bin))
            val saved = checkNotNull(session.state.value)
            assertEquals(uri, saved.uri)
            assertFalse(saved.needsSave)
            assertTrue(saved.image.details.crcVerified)
            assertEquals(49 or 128, saved.image.originalBytes()[112466].toInt() and 255)
            assertEquals(Result.Busy, session.setIoInverted(edited, 10, false))
            assertEquals(Result.Success, session.setIoInverted(saved, 10, false))
            assertTrue(session.state.value!!.modified)
            assertEquals(Result.Success, session.setIoInverted(session.state.value!!, 10, true))
            assertFalse(session.state.value!!.modified)
            assertEquals(Result.Success, session.openFile(resolver, uri))
            val reopened = checkNotNull(session.state.value)
            assertFalse(reopened.modified)
            assertEquals(FirmwareIoRemapping.Slot(10, 49, true), reopened.ioRemapping!!.slots[10])
            assertArrayEquals(saved.image.originalBytes(), reopened.image.originalBytes())
            assertArrayEquals(bytes, input.readBytes())
        } finally {
            input.delete()
            output.delete()
        }
    }

    @Test fun remappedFlashDumpCanBeSavedAsBinAfterPreparingAUsbWrite() = runBlocking {
        val read = checkNotNull(session.usbRead(null))
        assertTrue(read.reserve())
        try {
            assertEquals(Result.Success, read.acceptRead(ioSource()))
        } finally {
            read.release()
        }
        val dump = checkNotNull(session.state.value)
        assertNull(dump.uri)
        assertEquals(Result.Success, session.selectIo(dump, 10, 49))
        assertEquals(Result.Success, session.setIoInverted(session.state.value!!, 10, true))
        val edited = checkNotNull(session.state.value)
        val write = checkNotNull(session.usbWrite(edited))
        assertTrue(write.reserve())
        val prepared = try {
            write.prepareWrite().preparedBytes()
        } finally {
            write.release()
        }
        assertSame(edited, session.state.value)
        assertTrue(edited.needsSave)
        val file = File.createTempFile("io-dump-", ".bin", context.cacheDir)
        try {
            val uri = Uri.fromFile(file)
            assertEquals(Result.Success, session.save(resolver, uri, FirmwareExportFormat.Bin))
            assertArrayEquals(prepared, file.readBytes())
            assertEquals(Result.Success, session.openFile(resolver, uri))
            val reopened = checkNotNull(session.state.value)
            assertFalse(reopened.needsSave)
            assertTrue(reopened.image.details.crcVerified)
            assertEquals(FirmwareIoRemapping.Slot(10, 49, true), reopened.ioRemapping!!.slots[10])
        } finally {
            file.delete()
        }
    }

    @Test fun confirmedImportRechecksIoWithoutLosingTheParameterReferenceOnIoOnlyRepair() = runBlocking {
        val dump = File.createTempFile("io-import-", ".bin", context.cacheDir)
        try {
            assertEquals(Result.Success, session.openDump(ioSource()))
            val field = FirmwareParameters.Field.CKPS_ENGINE_CYL
            val draft = checkNotNull(session.beginParameters())
            draft.fields.write(field, 6)
            assertEquals(Result.Success, draft.apply())
            assertEquals(Result.Success, session.selectIo(session.state.value!!, 10, 86))
            val selected = checkNotNull(session.state.value)
            val bytes = ByteArray(4096)
            selected.image.originalBytes().copyInto(bytes, 1, 112522, 112522 + 566)
            dump.writeBytes(bytes)
            val uri = Uri.fromFile(dump)
            val stale = session.importParameters(selected, resolver, uri) as Result.ParameterCrcMismatch
            assertSame(selected, session.state.value)
            assertEquals(Result.Success, session.setIoInverted(selected, 10, true))
            assertEquals(Result.Busy, session.confirmImport(stale))
            val current = checkNotNull(session.state.value)
            assertEquals(86, current.ioRemapping!!.slots[10].plugId)
            val prompt = session.importParameters(current, resolver, uri) as Result.ParameterCrcMismatch
            assertEquals(Result.Success, session.confirmImport(prompt))
            val repaired = checkNotNull(session.state.value)
            assertEquals(FirmwareIoRemapping.Slot(10, 10, false), repaired.ioRemapping!!.slots[10])
            val reopened = checkNotNull(session.beginParameters())
            assertEquals(6L, reopened.fields.read(field))
            assertEquals(0L, reopened.savedValue(field))
            assertTrue(reopened.cylindersChanged)
        } finally {
            dump.delete()
        }
    }

    @Test fun fileReplacementAndSaveCommitOnlyOnSuccess() = runBlocking {
        val input = File.createTempFile("editor-", ".A90", context.cacheDir)
        val output = File.createTempFile("saved-", ".BiN", context.cacheDir)
        val src = Uri.fromFile(input)
        val dest = Uri.fromFile(output)
        try {
            val bytes = source()
            input.writeBytes(firmware.encodeHex(bytes))
            assertEquals(Result.NoImage, session.save(resolver, dest, FirmwareExportFormat.Bin))
            assertEquals(Result.Success, session.openFile(resolver, src))
            val initial = checkNotNull(session.state.value)
            assertEquals(src, initial.uri)
            assertEquals(input.name, initial.image.details.name)
            assertEquals("HEX", initial.image.details.format)
            assertArrayEquals(bytes, initial.image.originalBytes())
            assertEquals(Result.Success, session.editData(112522, byteArrayOf(42)))
            val edited = checkNotNull(session.state.value)
            assertTrue(edited.modified)
            assertEquals(Result.UnsavedChanges, session.openFile(resolver, src))
            assertEquals(Result.Unreadable, session.openFile(resolver, missing, discard = edited))
            input.writeBytes(ByteArray(FirmwareImage.MAX_HEX_FILE_SIZE + 1))
            assertEquals(Result.Invalid, session.openFile(resolver, src, discard = edited))
            assertEquals(Result.SaveFailed, session.save(resolver, missing, FirmwareExportFormat.Hex))
            assertSame(edited, session.state.value)
            bytes[112522] = 42
            assertArrayEquals(bytes, edited.image.originalBytes())

            assertEquals(Result.Success, session.save(resolver, dest, FirmwareExportFormat.Hex))
            val saved = checkNotNull(session.state.value)
            val expected = bytes.copyOf().apply {
                fill(127, 112456, 112505)
                firmware.updateCrc(this)
            }
            assertEquals(dest, saved.uri)
            assertEquals(output.name, saved.image.details.name)
            assertEquals("BIN", saved.image.details.format)
            assertTrue(saved.image.details.crcVerified)
            assertFalse(saved.modified)
            assertArrayEquals(expected, output.readBytes())
            assertArrayEquals(expected, saved.image.originalBytes())
            assertArrayEquals(bytes, edited.image.originalBytes())
            assertEquals(Result.Success, session.editData(112522, byteArrayOf(0)))
            assertTrue(session.state.value!!.modified)
            assertEquals(Result.Success, session.editData(112522, byteArrayOf(42)))
            assertFalse(session.state.value!!.modified)
            assertEquals(Result.Success, session.editData(112522, byteArrayOf(1)))
            assertEquals(Result.Success, session.openFile(resolver, dest, discard = session.state.value))
            assertArrayEquals(expected, session.state.value!!.image.originalBytes())
        } finally {
            input.delete()
            output.delete()
        }
    }

    @Test fun parameterImportPreservesTheFileAndUsesImportedCoefficientsForLaterEdits() = runBlocking {
        val flash = File.createTempFile("firmware-", ".bin", context.cacheDir)
        val dump = File.createTempFile("parameters-", ".hex", context.cacheDir)
        val parameters = FirmwareParameterSource()
        val control = FuelInjectionControl(MutableStateFlow(FuelDensities(.710f, .536f)), parameters)
        try {
            val original = source().apply {
                this[112515] = 0x10
                this[112522 + 111] = 4
                byteArrayOf(0x12, 0x12, 0, 50, 0, 50, 0, 32).copyInto(this, 112522 + 232)
                this[112522 + 151] = 2
            }
            flash.writeBytes(original)
            val bytes = ByteArray(4096)
            fun writeDump(image: ByteArray) {
                image.copyInto(bytes, 1, 112522, 112522 + 566)
                val crc = firmware.crc16(bytes, 1, 566)
                bytes[567] = crc.toByte()
                bytes[568] = (crc shr 8).toByte()
                dump.writeBytes(bytes)
            }
            val uri = Uri.fromFile(dump)
            assertEquals(Result.Success, session.openFile(resolver, Uri.fromFile(flash)))
            val initial = checkNotNull(session.state.value)
            val draft = checkNotNull(session.beginParameters())
            writeDump(original)
            assertEquals(Result.Unchanged, session.importParameters(initial, resolver, uri))
            assertSame(initial, session.state.value)
            assertTrue(draft.isCurrent)
            val imported = original.copyOf().apply {
                this[112522 + 244] = 17
                this[112522 + 409] = 23
                this[112522 + 413] = 36
            }
            writeDump(imported)
            assertEquals(Result.Success, session.importParameters(initial, resolver, uri))
            val edited = checkNotNull(session.state.value)
            assertEquals(initial.uri, edited.uri)
            assertTrue(edited.modified)
            assertArrayEquals(imported, edited.image.originalBytes())
            assertEquals(Result.Invalid, draft.apply())
            assertTrue(parameters.open(session))
            parameters.start(this) {
                if (it is ParameterSessionEvent.PageLoaded) {
                    control.receive((it.result as ParameterReadResult.Packet).packet as InjctrParPacket)
                }
            }
            parameters.activatePage(ParameterPage.FUEL_INJECTION)
            assertTrue(control.editFlow(0, 210f))
            assertEquals(Result.Success, parameters.apply())
            val fields = session.beginParameters()!!.fields
            assertEquals(17L, fields.read(FirmwareParameters.Field.INJ_SD_IGL_CONST, 1))
            assertEquals(23L, fields.read(FirmwareParameters.Field.INJ_MAF_CONST, 1))
            assertEquals(36L, fields.read(FirmwareParameters.Field.MAFLOAD_CONST))
            writeDump(original)
            assertEquals(Result.Success, session.importParameters(session.state.value!!, resolver, uri))
            assertFalse(session.state.value!!.modified)
            assertArrayEquals(original, session.state.value!!.image.originalBytes())
            assertArrayEquals(bytes, dump.readBytes())
            assertArrayEquals(original, flash.readBytes())
        } finally {
            flash.delete()
            dump.delete()
        }
    }

    @Test fun savingAfterCkpsAloneDoesNotTreatOldConstantsAsCalculatedForTheNewCount() = runBlocking {
        val file = File.createTempFile("ckps-", ".hex", context.cacheDir)
        try {
            val bytes = source().apply {
                this[112515] = 0x10
                this[112522 + 111] = 4
                byteArrayOf(0x12, 0x12, 0, 50, 0, 50, 0, 24).copyInto(this, 112522 + 232)
            }
            assertEquals(Result.Success, session.openDump(bytes))
            val draft = checkNotNull(session.beginParameters())
            draft.fields.write(FirmwareParameters.Field.CKPS_ENGINE_CYL, 6)
            assertEquals(Result.Success, draft.apply())
            assertEquals(Result.Success, session.save(resolver, Uri.fromFile(file), FirmwareExportFormat.Hex))
            assertEquals(0L, session.beginParameters()!!.fields.read(FirmwareParameters.Field.MAFLOAD_CONST))
            val source = FirmwareParameterSource()
            val control = FuelInjectionControl(MutableStateFlow(FuelDensities(.710f, .536f)), source)
            assertTrue(source.open(session))
            source.start(this) {
                if (it is ParameterSessionEvent.PageLoaded) {
                    control.receive((it.result as ParameterReadResult.Packet).packet as InjctrParPacket)
                }
            }
            source.activatePage(ParameterPage.FUEL_INJECTION)
            assertTrue(control.editTiming(0, 12f))
            assertEquals(Result.Success, source.apply())
            val fields = session.beginParameters()!!.fields
            assertEquals(20632L, fields.read(FirmwareParameters.Field.INJ_MAF_CONST, 0))
            assertEquals(27329L, fields.read(FirmwareParameters.Field.INJ_MAF_CONST, 1))
            assertEquals(574606L, fields.read(FirmwareParameters.Field.MAFLOAD_CONST))
        } finally {
            file.delete()
        }
    }

    @Test fun parameterWarningIsBoundToTheOriginalRevisionAndTheTransferReservation() = runBlocking {
        val dump = File.createTempFile("eeprom-", ".bin", context.cacheDir)
        val uri = Uri.fromFile(dump)
        try {
            assertEquals(Result.Success, session.openDump(source()))
            val revision = checkNotNull(session.state.value)
            assertEquals(Result.Unreadable, session.importParameters(revision, resolver, missing))
            for (size in listOf(4095, 4097)) {
                dump.writeBytes(ByteArray(size))
                assertEquals(Result.Invalid, session.importParameters(revision, resolver, uri))
            }
            dump.writeBytes(ByteArray(4096))
            val prompt = session.importParameters(revision, resolver, uri) as Result.ParameterCrcMismatch
            assertSame(revision, session.state.value)
            val transfer = checkNotNull(session.usbWrite(revision))
            assertTrue(transfer.reserve())
            try {
                assertEquals(Result.Busy, session.confirmImport(prompt))
                assertEquals(Result.Busy, session.importParameters(revision, resolver, uri))
            } finally {
                transfer.release()
            }
            assertSame(revision, session.state.value)
            assertEquals(Result.Success, session.openDump(source(), revision))
            val newer = checkNotNull(session.state.value)
            assertEquals(Result.Busy, session.confirmImport(prompt))
            assertEquals(Result.Busy, session.importParameters(revision, resolver, uri))
            assertSame(newer, session.state.value)
            assertTrue(session.openDump(source().apply { this[112519] = 0x49 }, newer) is Result.Incompatible)
            assertSame(newer, session.state.value)
        } finally {
            dump.delete()
        }
    }

    @Test fun savedImagesReopenWithTheFinalDocumentFormat() = runBlocking {
        val bytes = source()
        assertEquals(Result.Success, session.openDump(bytes))
        for ((suffix, requested) in listOf(
            ".HeX" to FirmwareExportFormat.Bin, ".A90" to FirmwareExportFormat.Bin,
            ".raw" to FirmwareExportFormat.Hex, ".bin" to FirmwareExportFormat.Hex,
        )) {
            val output = File.createTempFile("copy-", suffix, context.cacheDir)
            val uri = Uri.fromFile(output)
            try {
                assertEquals(Result.Success, session.save(resolver, uri, requested))
                val saved = checkNotNull(session.state.value)
                assertTrue(saved.image.details.crcVerified)
                assertFalse(saved.needsSave)
                val normalized = saved.image.originalBytes()
                assertEquals(output.name, saved.image.details.name)
                assertEquals(if (suffix == ".bin") "BIN" else "HEX", saved.image.details.format)
                assertArrayEquals(if (suffix == ".bin") normalized else firmware.encodeHex(normalized), output.readBytes())
                assertEquals(Result.Success, session.openFile(resolver, uri))
                assertArrayEquals(normalized, session.state.value!!.image.originalBytes())
            } finally {
                output.delete()
            }
        }
    }

    @Test fun providerCancellationAndConcurrentActionsKeepThePendingRevision() = runBlocking {
        assumeTrue(Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q)
        val output = File.createTempFile("document-", ".bin", context.cacheDir)
        val provider = Document(output)
        val wrapped = ContentResolver.wrap(provider)
        val uri = Uri.parse("content://editor.test/document/123")
        try {
            assertEquals(Result.Success, session.openDump(source()))
            assertEquals(Result.Success, session.editData(112522, byteArrayOf(42)))
            val active = checkNotNull(session.state.value)
            assertEquals(Result.Unreadable, session.openFile(wrapped, uri, discard = active))
            val saving = launch(Dispatchers.Default) { session.save(wrapped, uri, FirmwareExportFormat.Bin) }
            try {
                assertTrue(provider.opened.await(5, TimeUnit.SECONDS))
                assertEquals(Result.Busy, session.close(discard = active))
                assertEquals(Result.Busy, session.editData(112522, byteArrayOf(1)))
                assertEquals(Result.Busy, session.openDump(source(), discard = active))
                assertEquals(Result.Busy, session.save(wrapped, uri, FirmwareExportFormat.Bin))
                saving.cancel()
            } finally {
                provider.resume.countDown()
            }
            saving.join()
            assertSame(active, session.state.value)
            assertEquals(Result.Success, session.save(wrapped, uri, FirmwareExportFormat.Bin))
            val saved = checkNotNull(session.state.value)
            assertEquals("renamed.HEX", saved.image.details.name)
            assertEquals("HEX", saved.image.details.format)
            assertArrayEquals(firmware.encodeHex(saved.image.originalBytes()), output.readBytes())
            assertEquals(Result.Success, session.openFile(wrapped, uri))
            assertArrayEquals(saved.image.originalBytes(), session.state.value!!.image.originalBytes())
        } finally {
            output.delete()
        }
    }

    private class Document(val file: File) : ContentProvider() {
        val opened = CountDownLatch(1)
        val resume = CountDownLatch(1)

        override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
            if (mode == "r" && opened.count != 0L) error("Provider unavailable")
            opened.countDown()
            check(resume.await(10, TimeUnit.SECONDS))
            return ParcelFileDescriptor.open(file, ParcelFileDescriptor.parseMode(mode))
        }

        override fun query(uri: Uri, projection: Array<out String>?, selection: String?,
            selectionArgs: Array<out String>?, sortOrder: String?) =
            MatrixCursor(arrayOf(OpenableColumns.DISPLAY_NAME)).apply { addRow(arrayOf("renamed.HEX")) }

        override fun onCreate() = true
        override fun getType(uri: Uri): String? = null
        override fun insert(uri: Uri, values: ContentValues?): Uri? = null
        override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?) = 0
        override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?) = 0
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
