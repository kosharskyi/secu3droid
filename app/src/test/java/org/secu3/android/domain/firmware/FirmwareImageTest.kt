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

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FirmwareImageTest {
    private val firmware = FirmwareImage()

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
