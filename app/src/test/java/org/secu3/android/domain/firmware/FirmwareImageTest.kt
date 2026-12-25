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

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.secu3.android.domain.firmware.FirmwareEditorSession.Result
import org.secu3.android.domain.firmware.FirmwareParameters.Field

class FirmwareImageTest {
    private val firmware = FirmwareImage()
    private val oldBanner = " SECU-3 Firmware (C) 2007 A. Shabelnikov, http://secu-3.org ".toByteArray()
    private val banner = "SECU-3 Firmware, Copyright (C) 2007 A. Shabelnikov, http://secu-3.org".toByteArray()

    private fun editorImage() = managerImage().apply {
        banner.copyInto(this, 71394)
        this[112519] = 0x50
        this[112509] = 0x45
    }

    @Test fun eepromImportChecksExactlyTheParameterBlockBeforeSettingTheBaudFlag() {
        val dump = ByteArray(4096) { (it * 47 + 13).toByte() }.apply {
            this[567] = 0x96.toByte()
            this[568] = 0x9a.toByte()
        }
        val original = editorImage().apply {
            fill(0x44, 112522, 113090)
            this[129022] = 0x22
            this[129023] = 0x33
        }
        val source = checkNotNull(firmware.inspectForEditor(original, "source.bin"))
        val expected = original.copyOf().apply {
            dump.copyInto(this, 112522, 1, 567)
            this[112522 + 151] = 0xf7.toByte()
        }
        assertTrue(firmware.hasValidParameterCrc(dump))
        val imported = checkNotNull(firmware.importParameters(source, dump))
        assertEquals(0xf5.toByte(), dump[152])
        assertArrayEquals(original, source.originalBytes())
        assertArrayEquals(expected, imported.originalBytes())
        assertEquals(source.details.copy(calculatedCrc = firmware.crc16(expected, 0, 129022)), imported.details)
        dump[0] = 0
        dump.fill(0, 569)
        assertTrue(firmware.hasValidParameterCrc(dump))
        assertArrayEquals(expected, firmware.importParameters(imported, dump)!!.originalBytes())
        for (index in listOf(1, 152, 504, 566, 567, 568)) {
            val damaged = dump.copyOf().apply { this[index] = (this[index] + 1).toByte() }
            assertFalse(firmware.hasValidParameterCrc(damaged))
        }
        for (size in listOf(0, 569, 4095, 4097, 131072)) {
            val invalid = dump.copyOf(size)
            assertFalse(firmware.hasValidParameterCrc(invalid))
            assertNull(firmware.importParameters(source, invalid))
        }
        val legacy = checkNotNull(firmware.inspectForEditor(original.apply { this[112519] = 0x49 }))
        assertNull(firmware.importParameters(legacy, dump))
    }

    @Test fun parameterFieldsCoverOnlyThePackedDataBeforeReservedBytesAndEepromCrc() {
        val bytes = editorImage().apply {
            for (i in 0 until 568) this[112522 + i] = (i * 37 + 11).toByte()
        }
        val source = checkNotNull(firmware.inspectForEditor(bytes))
        val params = FirmwareParameters(source)
        val covered = mutableListOf<Int>()
        for (field in Field.entries) {
            for (index in 0 until field.count) {
                val offset = field.offset(index)
                covered.addAll(offset until offset + field.type.bytes)
                params.write(field, params.read(field, index), index)
            }
        }
        assertEquals((0 until 503).toList(), covered.sorted())
        assertArrayEquals(bytes, checkNotNull(params.editedImage(firmware)).originalBytes())
    }

    @Test fun starterChangesStayLocalUntilAppliedAndSaveFinalizesOnlyTheApplicationCrc() {
        val bytes = editorImage().apply {
            fill(127, 112456, 112505) // I/O info already normalized
            putWord(this, 112522, 600)
            fill(0x55, 112522 + 503, 112522 + 568)
        }
        val source = checkNotNull(firmware.inspectForEditor(bytes, "source.bin"))
        val params = FirmwareParameters(source)
        assertEquals(600L, params.read(Field.STARTER_OFF))
        params.write(Field.STARTER_OFF, 610)
        val edited = checkNotNull(params.editedImage(firmware))
        val expected = bytes.copyOf().apply { putWord(this, 112522, 610) }
        assertEquals("source.bin", edited.details.name)
        assertEquals(0, edited.details.storedCrc)
        assertEquals(firmware.crc16(expected, 0, 129022), edited.details.calculatedCrc)
        assertArrayEquals(bytes, source.originalBytes())
        params.write(Field.STARTER_OFF, 600)
        assertTrue(source.sameContent(checkNotNull(params.editedImage(firmware))))
        assertArrayEquals(expected, edited.originalBytes())
        firmware.updateCrc(expected)
        assertArrayEquals(expected, firmware.prepareEditorSave(edited).originalBytes())
    }

    @Test fun parameterWordsUseAvrSignednessAndUnalignedLittleEndianStorage() {
        val bytes = editorImage()
        val params = FirmwareParameters(checkNotNull(firmware.inspectForEditor(bytes)))
        params.write(Field.LTFT_MIN, -128)
        params.write(Field.MAP_ADC_CORRECTION, Int.MIN_VALUE.toLong())
        params.write(Field.INJ_SD_IGL_CONST, 0xfedc_ba98L, 1)
        params.write(Field.INJPW_INC_SPEED, -2)
        val edited = checkNotNull(params.editedImage(firmware))
        val expected = bytes.copyOf().apply {
            this[112522 + 463] = 0x80.toByte()
            this[112522 + 78] = 0x80.toByte()
            putWord(this, 112522 + 244, 0xba98)
            putWord(this, 112522 + 246, 0xfedc)
            putWord(this, 112522 + 501, 0xfffe)
        }
        assertArrayEquals(expected, edited.originalBytes())
        val decoded = FirmwareParameters(edited)
        assertEquals(-128L, decoded.read(Field.LTFT_MIN))
        assertEquals(Int.MIN_VALUE.toLong(), decoded.read(Field.MAP_ADC_CORRECTION))
        assertEquals(0xfedc_ba98L, decoded.read(Field.INJ_SD_IGL_CONST, 1))
        assertEquals(-2L, decoded.read(Field.INJPW_INC_SPEED))
    }

    @Test fun byteMasksKeysAndUniversalOutputsLeaveAdjacentBitsAndRecordsIntact() {
        val bytes = editorImage().apply { fill(0xa7.toByte(), 112522, 112522 + 568) }
        val params = FirmwareParameters(checkNotNull(firmware.inspectForEditor(bytes)))
        params.writeBits(Field.BT_FLAGS, 0x08, 0x08)
        params.write(Field.IBTN_KEY_1, 0xff, 5)
        params.write(Field.IBTN_KEY_2, 0x12, 0)
        params.writeBits(Field.UNI_FLAGS, 0xf0, 0x20, 5)
        params.write(Field.UNI_OFF_THRD_2, 0xff81, 5)
        assertEquals(0xff81L, params.read(Field.UNI_OFF_THRD_2, 5))
        val expected = bytes.copyOf().apply {
            this[112522 + 151] = 0xaf.toByte()
            this[112522 + 157] = 0xff.toByte()
            this[112522 + 158] = 0x12
            this[112522 + 219] = 0x27
            putWord(this, 112522 + 228, 0xff81)
        }
        assertArrayEquals(expected, checkNotNull(params.editedImage(firmware)).originalBytes())
    }

    @Test fun invalidParameterValuesIndicesAndMasksAreRejectedBeforeMutation() {
        val source = checkNotNull(firmware.inspectForEditor(editorImage()))
        val params = FirmwareParameters(source)
        for (field in Field.entries) {
            assertThrows(IllegalArgumentException::class.java) { params.read(field, -1) }
            assertThrows(IllegalArgumentException::class.java) { params.write(field, 0, field.count) }
            assertThrows(IllegalArgumentException::class.java) { params.write(field, field.type.range.first - 1) }
            assertThrows(IllegalArgumentException::class.java) { params.write(field, field.type.range.last + 1) }
        }
        assertThrows(IllegalArgumentException::class.java) { params.writeBits(Field.UNI_FLAGS, 0xf0, 0x11) }
        assertThrows(IllegalArgumentException::class.java) { params.writeBits(Field.BT_FLAGS, 0x100, 0x100) }
        assertThrows(IllegalArgumentException::class.java) { params.writeBits(Field.STARTER_OFF, 0x01, 0x01) }
        assertTrue(source.sameContent(checkNotNull(params.editedImage(firmware))))
    }

    @Test fun editorSaveRebuildsManagerIoInfoBeforeCrcAndKeepsTheEntireBootSection() {
        val source = editorImage().apply {
            fill(0x55, 112456, 112505)
            putWord(this, 111632, 0x1234)
            putWord(this, 111730, 0x1234) // same pointer, normal wins
            putWord(this, 111634, 0x1234)
            putWord(this, 111732, 0x5678) // earlier inverted beats a later normal
            putWord(this, 111734, 0x5678) // zero normal, skip this slot
            putWord(this, 111638, 0x7654) // value plug only
            putWord(this, 112240, 0x7654)
            putWord(this, 111728, 0x9876)
            putWord(this, 111826, 0xabcd)
            putWord(this, 112026, 0x5678)
            putWord(this, 112028, 0x1234)
            putWord(this, 112238, 0xabcd)
            this[129024] = 42
        }
        val inspected = checkNotNull(firmware.inspectForEditor(source))
        val saved = firmware.prepareEditorSave(inspected)
        val expected = source.copyOf().apply {
            fill(127, 112456, 112505)
            this[112456] = 2
            this[112457] = 0x81.toByte()
            this[112504] = 0xeb.toByte()
            firmware.updateCrc(this)
        }
        assertArrayEquals(expected, saved.originalBytes())
        assertEquals(firmware.readU16(expected, 129022), saved.details.storedCrc)
        assertTrue(saved.details.crcVerified)
        assertArrayEquals(source, inspected.originalBytes())
        assertArrayEquals(expected, firmware.prepareEditorSave(saved).originalBytes())
    }

    @Test fun editorComparesAllBytesEvenOnCrcCollisionAndClearsChangesOnRevert() = runBlocking {
        val session = FirmwareEditorSession(firmware, FirmwareFileStore(firmware))
        val source = editorImage()
        val original = source.copyOf()
        assertEquals(Result.NoImage, session.editData(112522, byteArrayOf(1)))
        assertEquals(Result.Success, session.openDump(source))
        source.fill(0)
        val initial = checkNotNull(session.state.value)
        initial.image.originalBytes().fill(1)
        assertArrayEquals(original, initial.image.originalBytes())
        assertNull(initial.uri)
        assertFalse(initial.modified)
        val collision = byteArrayOf(1, 0xc1.toByte(), 0xc0.toByte())
        assertEquals(Result.Success, session.editData(112522, collision))
        collision.fill(0)
        val changed = checkNotNull(session.state.value)
        assertEquals(initial.image.details, changed.image.details)
        assertTrue(changed.modified)
        assertEquals(Result.Success, session.editData(112522, ByteArray(3)))
        assertFalse(checkNotNull(session.state.value).modified)
        assertArrayEquals(original, session.state.value!!.image.originalBytes())
        assertEquals(Result.Success, session.close())
        assertNull(session.state.value)
    }

    @Test fun editorRequiresCurrentDiscardDecisionAndKeepsTheImageOnRejection() = runBlocking {
        val session = FirmwareEditorSession(firmware, FirmwareFileStore(firmware))
        val source = editorImage()
        assertEquals(Result.Success, session.openDump(source))
        for (offset in listOf(Int.MIN_VALUE, 0, 112521, 129018, 129019, 129022, 129024, Int.MAX_VALUE)) {
            assertEquals(Result.Invalid, session.editData(offset, byteArrayOf(1, 2)))
        }
        assertEquals(Result.Success, session.editData(128967, byteArrayOf(65)))
        val old = checkNotNull(session.state.value)
        assertEquals("ACU test", old.image.details.tag)
        assertEquals(0, old.image.details.storedCrc)
        assertEquals(firmware.crc16(old.image.originalBytes(), 0, 129022), old.image.details.calculatedCrc)
        assertEquals(Result.UnsavedChanges, session.close())
        assertEquals(Result.UnsavedChanges, session.openDump(source))
        assertEquals(Result.Invalid, session.openDump(source.copyOf(129024), discard = old))
        assertSame(old, session.state.value)
        assertEquals(Result.Success, session.editData(128967, byteArrayOf(66)))
        assertEquals(Result.UnsavedChanges, session.close(discard = old))
        assertEquals(Result.UnsavedChanges, session.openDump(source, discard = old))
        assertEquals(Result.Success, session.openDump(source, discard = session.state.value))
        assertFalse(session.state.value!!.modified)
        assertArrayEquals(source, session.state.value!!.image.originalBytes())
        assertEquals(Result.Success, session.editData(129018, byteArrayOf(1)))
        assertEquals(Result.Success, session.close(discard = session.state.value))
        assertNull(session.state.value)
    }

    @Test fun editorOnlyCopiesUnknownLayoutsAndOldReleases() = runBlocking {
        val session = FirmwareEditorSession(firmware, FirmwareFileStore(firmware))
        for (source in listOf(editorImage().apply { this[112519] = 0x49 }, editorImage().apply { this[129020] = 0 })) {
            assertEquals(Result.Success, session.openDump(source))
            val initial = checkNotNull(session.state.value)
            assertEquals(Result.ReadOnly, session.editData(112522, byteArrayOf(1)))
            assertThrows(IllegalArgumentException::class.java) { FirmwareParameters(initial.image) }
            assertSame(initial, session.state.value)
            assertArrayEquals(source, firmware.prepareEditorSave(initial.image).originalBytes())
        }
    }

    @Test
    fun editorReadsOriginalFlashAndAllMetadataFromDumpBinHexAndA90() {
        val source = editorImage().apply {
            this[129019] = 0x12
            byteArrayOf(0xa3.toByte(), 0xf7.toByte(), 0x6d, 0xb0.toByte()).copyInto(this, 112512)
            "  Датчик\u0000hidden".toByteArray(charset("IBM866")).copyInto(this, 128967)
        }
        val original = source.copyOf()
        val hex = firmware.encodeHex(source)
        val calculated = firmware.crc16(original, 0, 129022)
        for ((name, bytes) in listOf(
            null to source, "build.BIN" to source, "dump" to source,
            "build.hEx" to hex, "build.A90" to hex, "document" to hex,
        )) {
            val inspection = checkNotNull(firmware.inspectForEditor(bytes, name))
            assertTrue(inspection.editable)
            val details = inspection.details
            assertEquals(name.orEmpty(), details.name)
            assertEquals(if (bytes === source) "BIN" else "HEX", details.format)
            assertEquals(131072, details.size)
            assertEquals("Датчик", details.tag)
            assertEquals("5.0", details.version)
            assertEquals("1.2", details.structureVersion)
            assertEquals("4.5", details.ioVersion)
            assertEquals(0xb06df7a3.toInt(), details.options)
            assertEquals(0, details.storedCrc)
            assertEquals(calculated, details.calculatedCrc)
            assertFalse(details.crcVerified)
            assertArrayEquals(original, inspection.originalBytes())
        }
        assertArrayEquals(original, source)
        assertArrayEquals(firmware.encodeHex(original), hex)
    }

    @Test
    fun editorPreservesMismatchedCrcAndOwnsTheWholeSnapshot() {
        val source = editorImage().also(firmware::updateCrc)
        val finalized = source.copyOf()
        val crc = firmware.readU16(finalized, 129022)
        source[129022] = (source[129022].toInt() xor 1).toByte()
        source[129024] = 0x23
        val original = source.copyOf()
        val inspected = checkNotNull(firmware.inspectForEditor(source))
        assertTrue(inspected.editable)
        assertFalse(inspected.details.crcVerified)
        assertEquals(crc xor 1, inspected.details.storedCrc)
        assertEquals(crc, inspected.details.calculatedCrc)
        assertNull(firmware.parse(source))
        assertArrayEquals(original, source)
        source.fill(0)
        inspected.originalBytes().fill(1)
        assertArrayEquals(original, inspected.originalBytes())
        assertTrue(checkNotNull(firmware.inspectForEditor(finalized)).details.crcVerified)
    }

    @Test
    fun editorSearchesForEitherExactManagerBannerWithoutChangingWriteOrLtftRules() {
        val source = managerImage()
        assertNull(firmware.inspectForEditor(source))
        val prepared = firmware.prepareForWrite(source, "raw.bin") as FirmwareFileResult.Flash
        assertArrayEquals(prepared.preparedBytes(), firmware.parse(prepared.preparedBytes()))

        for (signature in listOf(oldBanner, banner)) {
            val offset = source.size - signature.size - 4
            val image = source.copyOf().apply { signature.copyInto(this, offset) }
            assertTrue(checkNotNull(firmware.inspectForEditor(image)).editable)
            for (index in listOf(0, signature.size / 2, signature.lastIndex)) {
                val changed = image.copyOf().apply { this[offset + index] = 0 }
                assertNull(firmware.inspectForEditor(changed))
            }
        }
    }

    @Test
    fun editorDoesNotExposeOffsetsForUnknownLayoutsOrOlderReleases() {
        for ((offset, value) in listOf(
            129020 to 16583, 112520 to 809, 112510 to 799, 112509 to 0x36, 112509 to 0x50, 112519 to 0x49,
        )) {
            val image = editorImage().apply {
                if (offset == 112509 || offset == 112519) this[offset] = value.toByte() else putWord(this, offset, value)
            }
            val inspection = checkNotNull(firmware.inspectForEditor(image))
            assertFalse(inspection.editable)
            val details = inspection.details
            assertEquals("", details.tag)
            assertNull(details.version)
            assertNull(details.ioVersion)
            assertNull(details.structureVersion)
            assertNull(details.options)
            assertEquals(firmware.readU16(image, 129022), details.storedCrc)
            assertEquals(firmware.crc16(image, 0, 129022), details.calculatedCrc)
            assertArrayEquals(image, inspection.originalBytes())
        }
    }

    @Test
    fun editorUsesTheStructuralBoundaryBeforeReadingPlatformOptions() {
        val source = editorImage().apply { this[112512] = 0 }
        assertNull(firmware.inspectForEditor(source))
        putWord(source, 129020, 0xffff)
        val legacy = checkNotNull(firmware.inspectForEditor(source))
        assertFalse(legacy.editable)
        assertNull(legacy.details.options)
        "128 ".toByteArray().copyInto(source, source.size - 4)
        assertNull(firmware.inspectForEditor(source))
    }

    @Test
    fun editorAllowsLaterCompatibleBuildsAndDoesNotGuessTheLayoutFromTheTag() {
        val image = editorImage().apply {
            this[112519] = 0x61
            this[112509] = 0x49
            "version 4.9".toByteArray().copyInto(this, 128967)
        }
        val inspection = checkNotNull(firmware.inspectForEditor(image))
        assertTrue(inspection.editable)
        assertEquals("6.1", inspection.details.version)
        assertEquals("4.9", inspection.details.ioVersion)
        assertEquals("0.0", inspection.details.structureVersion)
    }

    @Test
    fun editorRejectsMalformedFilesWrongPlatformAndTextPassedAsRawDump() {
        val source = editorImage()
        val hex = firmware.encodeHex(source)
        assertNull(firmware.inspectForEditor(hex))
        assertNull(firmware.inspectForEditor(hex, "not-bin.BIN"))
        assertNull(firmware.inspectForEditor(source, "not-hex.HEX"))
        assertNull(firmware.inspectForEditor(source, "not-hex.a90"))
        assertNull(firmware.inspectForEditor(source.copyOf(131071)))
        assertNull(firmware.inspectForEditor(source.copyOf(131073), "long.bin"))
        assertNull(firmware.inspectForEditor(source.apply { this[lastIndex] = 0 }))
        assertNull(firmware.inspectForEditor(hex.copyOf().apply { this[9] = '0'.code.toByte() }, "checksum.hex"))
        assertNull(firmware.inspectForEditor(hex.copyOf(hex.size - 13), "no-eof.hex"))
        assertNull(firmware.inspectForEditor(hex + ":00000001FF\n".toByteArray(), "trailing.hex"))
        assertNull(firmware.inspectForEditor(hex.copyOf(FirmwareImage.MAX_HEX_FILE_SIZE + 1), "oversized.hex"))
        val outOfRange = ":020000022000DC\n:0100000001FE\n:00000001FF\n".toByteArray()
        assertNull(firmware.inspectForEditor(outOfRange, "overflow.hex"))
    }

    @Test(expected = IllegalArgumentException::class)
    fun eepromSnapshotRejectsFlashLength() {
        FirmwareFileResult.Eeprom("wrong.bin", ByteArray(131072))
    }

    private fun putWord(bytes: ByteArray, offset: Int, value: Int) {
        bytes[offset] = value.toByte()
        bytes[offset + 1] = (value ushr 8).toByte()
    }

    @Test fun transfersLogicalIoAssignmentsAndCopiesTheEntireCalibrationTail() {
        val target = managerImage()
        val old = managerImage()
        val io = 111632
        val init = io + 392
        val value = io + 608
        val outputStub = io + 873
        val inputStub = io + 875
        for (index in 0 until 196) {
            putWord(old, io + index * 2, 0x8000 + index)
            putWord(target, io + index * 2, 0x9000 + index)
        }
        putWord(old, outputStub, 0x1234)
        putWord(old, inputStub, 0x1235)
        putWord(target, outputStub, 0x5678)
        putWord(target, inputStub, 0x5679)
        putWord(old, init, 0x8000 + 48) // normal slot
        putWord(old, init + 2, 0x8000 + 49) // inverted slot 0
        putWord(old, init + 4, 0x1234)
        putWord(old, value + 4, 0x1235)
        putWord(old, init + 6, 0x1234)
        putWord(old, init + 8, 0x4444) // unmapped pointer
        putWord(old, init + 214, 0x8000 + 97) // last plug and last inverted slot
        target.fill(0x55, init, io + 873)
        old[112519] = 0x53
        old[112512] = 0x12
        old.fill(0x41, 112522, 129020)

        val expected = target.copyOf()
        for ((plug, pair) in mapOf(
            0 to (0x9030 to 0x9092), 1 to (0x9031 to 0x9093), 2 to (0x5678 to 0x5679),
            3 to (0x5678 to 0x5678), 107 to (0x9061 to 0x90c3),
        )) {
            putWord(expected, init + plug * 2, pair.first)
            putWord(expected, value + plug * 2, pair.second)
        }
        old.copyInto(expected, 112522, 112522, 129024)
        firmware.updateCrc(expected)
        assertEquals(111498, firmware.calibrationReadStart(target))
        firmware.mergeCalibrations(target, old.copyOfRange(435 * 256, 129024))
        assertArrayEquals(expected, target)
    }

    @Test fun differingCodeDataSizesKeepFileAssignmentsAndStillTransferCalibrations() {
        val target = managerImage()
        val old = managerImage()
        putWord(old, 112520, 888)
        putWord(old, 111632, 0x1111)
        putWord(old, 112024, 0x1111)
        putWord(target, 111632, 0x2222)
        old[112522] = 42
        val expected = target.copyOf().apply { this[112522] = 42 }
        firmware.updateCrc(expected)
        firmware.mergeCalibrations(target, old.copyOfRange(111498, 129024))
        assertArrayEquals(expected, target)
    }

    @Test fun invalidCalibrationBoundsLeaveTheFileUntouched() {
        val target = managerImage()
        val ecu = managerImage().copyOfRange(435 * 256, 129024)
        val original = target.copyOf()
        for (size in listOf(0, 16502 + 135, 65535)) {
            putWord(ecu, ecu.size - 4, size)
            assertTrue(runCatching { firmware.mergeCalibrations(target, ecu) }.exceptionOrNull() is IllegalArgumentException)
            assertArrayEquals(original, target)
        }
        putWord(target, 129020, 0)
        assertTrue(runCatching { firmware.calibrationReadStart(target) }.exceptionOrNull() is IllegalArgumentException)
    }

    @Test fun legacyImageUsesFileSizeForCopyAndEachImagesOwnCodeBoundaryForAssignments() {
        val target = managerImage()
        val old = managerImage()
        putWord(target, 129020, 16384)
        putWord(old, 129020, 16384 + 134)
        val targetData = 129024 - 16384
        val targetIo = targetData - 890
        val oldIo = targetData - 1024
        putWord(old, oldIo + 888, 890)
        putWord(target, targetIo + 888, 890)
        putWord(old, oldIo, 0x1234)
        putWord(old, oldIo + 392, 0x1234)
        putWord(target, targetIo, 0x2345)
        old[targetData - 1] = 0x66
        old[targetData] = 0x77
        val expected = target.copyOf()
        putWord(expected, targetIo + 392, 0x2345)
        old.copyInto(expected, targetData, targetData, 129024)
        firmware.updateCrc(expected)
        assertEquals(oldIo, firmware.calibrationReadStart(target))
        firmware.mergeCalibrations(target, old.copyOfRange(oldIo, 129024))
        assertArrayEquals(expected, target)
    }

    @Test
    fun preparesBinHexAndA90WithoutChangingInputOrBootSection() {
        val source = managerImage().apply { byteArrayOf(0xa3.toByte(), 0xf7.toByte(), 0x6d, 0x30).copyInto(this, 112512) }
        val original = source.copyOf()
        val hex = firmware.encodeHex(source)
        val expected = source.copyOf().also(firmware::updateCrc)
        assertFalse(expected.contentEquals(original))

        for ((name, bytes) in listOf("test.bin" to source, "test.hex" to hex, "test.A90" to hex, "firmware" to hex)) {
            val file = firmware.prepareForWrite(bytes, name) as FirmwareFileResult.Flash
            assertEquals(name, file.details.name)
            assertEquals(if (name.endsWith(".bin")) "BIN" else "HEX", file.details.format)
            assertEquals(131072, file.details.size)
            assertEquals("ECU test", file.details.tag)
            assertEquals("5.2", file.details.version)
            assertEquals(0, file.details.storedCrc)
            assertEquals(firmware.crc16(original, 0, 129022), file.details.calculatedCrc)
            assertEquals(0x306df7a3, file.details.options)
            assertFalse(file.details.crcVerified)
            assertArrayEquals(expected, file.preparedBytes())
            assertNull(firmware.parse(bytes))
            file.preparedBytes().fill(0)
            assertArrayEquals(expected, file.preparedBytes())
        }
        assertArrayEquals(original, source)
        assertArrayEquals(firmware.encodeHex(original), hex)
        assertArrayEquals(original.copyOfRange(129024, 131072), expected.copyOfRange(129024, 131072))
        assertTrue((firmware.prepareForWrite(expected, "final.bin") as FirmwareFileResult.Flash).details.crcVerified)
    }

    @Test
    fun acceptsNonzeroMismatchedCrcAndTakesIndependentSnapshot() {
        val source = managerImage().also(firmware::updateCrc)
        val expected = source.copyOf()
        source[129022] = (source[129022].toInt() xor 1).toByte()
        val original = source.copyOf()
        val file = firmware.prepareForWrite(source, "changed.bin") as FirmwareFileResult.Flash
        assertFalse(file.details.crcVerified)
        assertEquals(firmware.readU16(original, 129022), file.details.storedCrc)
        assertEquals(firmware.readU16(expected, 129022), file.details.calculatedCrc)
        assertArrayEquals(original, source)
        source[0] = 0
        assertArrayEquals(expected, file.preparedBytes())
    }

    @Test
    fun acceptsSupportedMarkerWithoutEditorLayoutAndOmitsUnknownMetadata() {
        val source = managerImage().apply { this[129020] = 0 }
        val file = firmware.prepareForWrite(source, "legacy.bin") as FirmwareFileResult.Flash
        assertEquals("", file.details.tag)
        assertNull(file.details.version)
        assertNull(file.details.options)
        assertNull(firmware.parse(file.preparedBytes()))
    }

    @Test
    fun rejectsUnsupportedPlatformAndMalformedFiles() {
        val source = managerImage()
        val legacy = source.copyOf().apply { "128 ".toByteArray().copyInto(this, size - 4) }
        val unknown = source.copyOf().apply { this[size - 1] = 0 }
        val wrongOption = source.copyOf().apply { this[112512] = 0 }
        val invalidHex = firmware.encodeHex(source).apply { this[9] = 'X'.code.toByte() }
        for (bytes in listOf(legacy, unknown, wrongOption, source.copyOf(131071), invalidHex)) {
            assertEquals(FirmwareFileResult.Invalid, firmware.prepareForWrite(bytes, "invalid"))
        }
        assertEquals(FirmwareFileResult.Invalid, firmware.prepareForWrite(source, "not-hex.HEX"))
        assertEquals(FirmwareFileResult.Invalid, firmware.prepareForWrite(source, "not-hex.a90"))
        assertEquals(FirmwareFileResult.Invalid, firmware.prepareForWrite(firmware.encodeHex(source), "not-bin.BIN"))
    }

    private fun managerImage(): ByteArray = ByteArray(131072).apply {
        this[0] = ':'.code.toByte()
        this[112509] = 0x40
        this[112510] = 0x70
        this[112511] = 0x03
        this[112512] = 2
        this[112519] = 0x52
        this[112520] = 0x7a
        this[112521] = 0x03
        "ECU test".toByteArray(Charsets.US_ASCII).copyInto(this, 128967)
        this[129020] = 0x76
        this[129021] = 0x40
        fill(0xff.toByte(), fromIndex = 129024)
        "1284".toByteArray(Charsets.US_ASCII).copyInto(this, size - 4)
    }
}
