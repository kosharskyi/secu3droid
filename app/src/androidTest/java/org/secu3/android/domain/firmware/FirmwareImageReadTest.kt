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

import android.hardware.usb.UsbManager
import android.net.Uri
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.secu3.android.connection.UsbFirmwareConnection
import org.secu3.android.connection.UsbSerialTransport
import org.junit.Assert.*
import org.junit.Test
import java.io.File

class FirmwareImageReadTest {
    @Test fun preparesSelectedFileAndClearsFailedReplacement() = runBlocking {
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
            val transport = UsbSerialTransport(context.getSystemService(UsbManager::class.java)!!)
            val session = FirmwareTransferSession(UsbFirmwareConnection(transport), image, FirmwareFileStore(image), transport)
            val uri = Uri.fromFile(file)
            file.writeBytes(bytes)
            val valid = session.selectFile(context.contentResolver, uri, FirmwareMemory.Flash) as FirmwareFileResult.Flash
            assertEquals(file.name, valid.details.name)
            assertEquals("Test ECU", valid.details.tag)
            assertEquals("5.2", valid.details.version)
            assertEquals("BIN", valid.details.format)
            assertTrue(valid.details.crcVerified)
            bytes[0] = 1
            file.writeBytes(bytes)
            assertEquals(0, session.selectedFile!!.preparedBytes()[0].toInt())
            val replacement = session.selectFile(context.contentResolver, uri, FirmwareMemory.Flash) as FirmwareFileResult.Flash
            assertFalse(replacement.details.crcVerified)
            assertArrayEquals(bytes.copyOf().also(image::updateCrc), replacement.preparedBytes())
            assertArrayEquals(bytes, file.readBytes())
            file.writeBytes(byteArrayOf(1))
            assertEquals(FirmwareFileResult.Invalid, session.selectFile(context.contentResolver, uri, FirmwareMemory.Flash))
            assertNull(session.selectedFile)

            file.writeBytes(bytes)
            session.selectFile(context.contentResolver, uri, FirmwareMemory.Flash)
            assertNotNull(session.selectedFile)
            session.clearSelectedFile()
            assertNull(session.selectedFile)
            file.delete()
            assertEquals(FirmwareFileResult.Unreadable, session.selectFile(context.contentResolver, uri, FirmwareMemory.Flash))
            assertEquals(FirmwareFileResult.Unreadable, session.selectFile(context.contentResolver, Uri.parse("content://missing.firmware.test/private"), FirmwareMemory.Flash))
            assertNull(session.selectedFile)
        } finally { file.delete() }
    }
}
