package org.secu3.android.domain.firmware

import android.hardware.usb.UsbManager
import android.net.Uri
import org.secu3.android.connection.UsbSerialTransport
import org.secu3.android.connection.UsbFirmwareConnection
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import java.io.File

class FirmwareFlashSaveTest {
    @Test fun savesOriginalBytesAndReportsUnavailableDestination() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val image = FirmwareImage()
        val bytes = ByteArray(131072) { (it * 17).toByte() }
        val file = File.createTempFile("firmware-read-", ".bin", context.cacheDir)
        try {
            assertTrue(image.save(context.contentResolver, Uri.fromFile(file), bytes, FirmwareExportFormat.Bin))
            assertArrayEquals(bytes, file.readBytes())
            assertTrue(image.save(context.contentResolver, Uri.fromFile(file), bytes, FirmwareExportFormat.Hex))
            assertArrayEquals(image.encodeHex(bytes), file.readBytes())
            assertTrue(image.save(context.contentResolver, Uri.fromFile(file), bytes, FirmwareExportFormat.A90))
            assertArrayEquals(image.encodeHex(bytes), file.readBytes())
            val transport = UsbSerialTransport(context.getSystemService(UsbManager::class.java)!!)
            val session = FirmwareFlashSession(UsbFirmwareConnection(transport), image, transport)
            session.saveDump(context.contentResolver, Uri.parse("content://missing.firmware.test/output"),
                FirmwareExportFormat.Hex, bytes)
            assertEquals(FlashReadState.SaveFailed, session.state.value)
            session.retrySave(context.contentResolver, Uri.fromFile(file), FirmwareExportFormat.Bin)
            assertEquals(FlashReadState.Saved, session.state.value)
            assertArrayEquals(bytes, file.readBytes())
            assertFalse(image.save(context.contentResolver, Uri.fromFile(file), bytes.copyOf(256), FirmwareExportFormat.Bin))
            assertArrayEquals(bytes, file.readBytes())
        } finally { file.delete() }
    }
}
