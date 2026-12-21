package org.secu3.android.domain.firmware

import android.net.Uri
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import java.io.File

class FirmwareImageReadTest {
    @Test fun readsValidRejectsCorruptAndReportsUnavailableFile() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val image = FirmwareImage()
        val bytes = ByteArray(131072)
        fun u16(offset: Int, value: Int) {
            bytes[offset] = value.toByte()
            bytes[offset + 1] = (value ushr 8).toByte()
        }
        u16(129020, 16502)
        u16(112520, 890)
        u16(112510, 880)
        bytes[112509] = 0x40
        bytes[112512] = 2
        bytes[112519] = 0x52
        "Test ECU".toByteArray().copyInto(bytes, 128967)
        "1284".toByteArray().copyInto(bytes, bytes.size - 4)
        image.updateCrc(bytes)
        val file = File.createTempFile("firmware-read-", ".bin", context.cacheDir)
        try {
            file.writeBytes(bytes)
            val valid = image.read(context.contentResolver, Uri.fromFile(file)) as FirmwareFileResult.Valid
            assertEquals(file.name, valid.details.name)
            assertEquals("Test ECU", valid.details.tag)
            assertEquals("5.2", valid.details.version)
            assertEquals("BIN", valid.details.format)
            bytes[0] = 1
            file.writeBytes(bytes)
            assertEquals(FirmwareFileResult.Invalid, image.read(context.contentResolver, Uri.fromFile(file)))
            file.delete()
            assertEquals(FirmwareFileResult.Unreadable, image.read(context.contentResolver, Uri.fromFile(file)))
            assertEquals(FirmwareFileResult.Unreadable, image.read(context.contentResolver, Uri.parse("content://missing.firmware.test/private")))
        } finally { file.delete() }
    }
}
