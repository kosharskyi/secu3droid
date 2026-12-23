package org.secu3.android.domain.firmware

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FirmwareImageTest {
    private val firmware = FirmwareImage()

    @Test
    fun preparesBinHexAndA90WithoutChangingInputOrBootSection() {
        val source = managerImage()
        val original = source.copyOf()
        val hex = firmware.encodeHex(source)
        val expected = source.copyOf().also(firmware::updateCrc)
        assertFalse(expected.contentEquals(original))

        for ((name, bytes) in listOf("test.bin" to source, "test.hex" to hex, "test.A90" to hex, "firmware" to hex)) {
            val file = firmware.prepareForWrite(bytes, name) as FirmwareFileResult.Valid
            assertEquals(name, file.details.name)
            assertEquals(if (name.endsWith(".bin")) "BIN" else "HEX", file.details.format)
            assertEquals(131072, file.details.size)
            assertEquals("ECU test", file.details.tag)
            assertEquals("5.2", file.details.version)
            assertFalse(file.details.crcVerified)
            assertArrayEquals(expected, file.preparedBytes())
            assertNull(firmware.parse(bytes))
            file.preparedBytes().fill(0)
            assertArrayEquals(expected, file.preparedBytes())
        }
        assertArrayEquals(original, source)
        assertArrayEquals(firmware.encodeHex(original), hex)
        assertArrayEquals(original.copyOfRange(129024, 131072), expected.copyOfRange(129024, 131072))
        assertTrue((firmware.prepareForWrite(expected, "final.bin") as FirmwareFileResult.Valid).details.crcVerified)
    }

    @Test
    fun acceptsNonzeroMismatchedCrcAndTakesIndependentSnapshot() {
        val source = managerImage().also(firmware::updateCrc)
        val expected = source.copyOf()
        source[129022] = (source[129022].toInt() xor 1).toByte()
        val original = source.copyOf()
        val file = firmware.prepareForWrite(source, "changed.bin") as FirmwareFileResult.Valid
        assertFalse(file.details.crcVerified)
        assertArrayEquals(original, source)
        source[0] = 0
        assertArrayEquals(expected, file.preparedBytes())
    }

    @Test
    fun acceptsSupportedMarkerWithoutEditorLayoutAndOmitsUnknownMetadata() {
        val source = managerImage().apply { this[129020] = 0 }
        val file = firmware.prepareForWrite(source, "legacy.bin") as FirmwareFileResult.Valid
        assertEquals("", file.details.tag)
        assertNull(file.details.version)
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
