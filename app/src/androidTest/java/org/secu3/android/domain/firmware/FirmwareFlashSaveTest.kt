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
        val files = FirmwareFileStore(image)
        val bytes = ByteArray(131072) { (it * 17).toByte() }
        val dump = FirmwareDump(FirmwareMemory.Flash, bytes)
        val file = File.createTempFile("firmware-read-", ".bin", context.cacheDir)
        try {
            assertTrue(files.save(context.contentResolver, Uri.fromFile(file), dump, FirmwareExportFormat.Bin))
            assertArrayEquals(bytes, file.readBytes())
            assertTrue(files.save(context.contentResolver, Uri.fromFile(file), dump, FirmwareExportFormat.Hex))
            assertArrayEquals(image.encodeHex(bytes), file.readBytes())
            val transport = UsbSerialTransport(context.getSystemService(UsbManager::class.java)!!)
            val session = FirmwareTransferSession(UsbFirmwareConnection(transport), image, files, transport)
            session.saveDump(context.contentResolver, Uri.parse("content://missing.firmware.test/output"),
                FirmwareExportFormat.Hex, dump)
            assertEquals(FirmwareTransferState.SaveFailed(FirmwareMemory.Flash), session.state.value)
            session.retrySave(context.contentResolver, Uri.fromFile(file), FirmwareExportFormat.Bin)
            assertEquals(FirmwareTransferState.Saved(FirmwareMemory.Flash), session.state.value)
            assertArrayEquals(bytes, file.readBytes())
            assertFalse(files.save(context.contentResolver, Uri.fromFile(file), FirmwareDump(FirmwareMemory.Flash, bytes.copyOf(256)), FirmwareExportFormat.Bin))
            assertArrayEquals(bytes, file.readBytes())
        } finally { file.delete() }
    }
}
