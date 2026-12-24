package org.secu3.android.domain.firmware

import android.hardware.usb.UsbManager
import android.net.Uri
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.secu3.android.connection.UsbFirmwareConnection
import org.secu3.android.connection.UsbSerialTransport

class FirmwareFileStoreTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val resolver = context.contentResolver
    private val firmware = FirmwareImage()
    private val files = FirmwareFileStore(firmware)

    @Test fun eepromUsesExactRawLengthRegardlessOfNameAndPreservesOriginalBytes() = runBlocking {
        val file = File.createTempFile("eeprom-", ".hex", context.cacheDir)
        val uri = Uri.fromFile(file)
        try {
            for (size in listOf(4095, 4097)) {
                file.writeBytes(ByteArray(size))
                assertEquals(FirmwareFileResult.Invalid, files.readForWrite(resolver, uri, FirmwareMemory.Eeprom))
            }
            for (bytes in listOf(ByteArray(4096) { -1 }, ByteArray(4096) { it.toByte() })) {
                file.writeBytes(bytes)
                val selected = files.readForWrite(resolver, uri, FirmwareMemory.Eeprom) as FirmwareFileResult.Eeprom
                assertEquals(file.name, selected.name)
                assertEquals(FirmwareMemory.Eeprom, selected.memory)
                assertEquals(FirmwareFileResult.Invalid, files.readForWrite(resolver, uri, FirmwareMemory.Flash))
                file.writeBytes(byteArrayOf(1))
                selected.preparedBytes().fill(0)
                assertArrayEquals(bytes, selected.preparedBytes())
                val dump = FirmwareDump(FirmwareMemory.Eeprom, selected.preparedBytes())
                assertFalse(files.save(resolver, uri, dump, FirmwareExportFormat.Hex))
                assertFalse(files.save(resolver, uri, FirmwareDump(FirmwareMemory.Flash, bytes), FirmwareExportFormat.Bin))
                assertArrayEquals(byteArrayOf(1), file.readBytes())
                assertTrue(files.save(resolver, uri, dump, FirmwareExportFormat.Bin))
                assertArrayEquals(bytes, file.readBytes())
            }
        } finally {
            file.delete()
        }
    }

    @Test fun retryKeepsEepromTargetAndNeverEncodesAsHex() = runBlocking {
        val transport = UsbSerialTransport(context.getSystemService(UsbManager::class.java)!!)
        val session = FirmwareTransferSession(UsbFirmwareConnection(transport), firmware, files, transport)
        val bytes = ByteArray(4096) { (it * 7).toByte() }
        val file = File.createTempFile("eeprom-retry-", ".bin", context.cacheDir)
        try {
            session.saveDump(resolver, Uri.parse("content://missing.firmware.test/output"),
                FirmwareExportFormat.Bin, FirmwareDump(FirmwareMemory.Eeprom, bytes))
            assertEquals(FirmwareTransferState.SaveFailed(FirmwareMemory.Eeprom), session.state.value)
            session.retrySave(resolver, Uri.fromFile(file), FirmwareExportFormat.Hex)
            assertEquals(FirmwareTransferState.SaveFailed(FirmwareMemory.Eeprom), session.state.value)
            assertEquals(0L, file.length())
            session.retrySave(resolver, Uri.fromFile(file), FirmwareExportFormat.Bin)
            assertEquals(FirmwareTransferState.Saved(FirmwareMemory.Eeprom), session.state.value)
            assertArrayEquals(bytes, file.readBytes())
        } finally {
            file.delete()
        }
    }
}
