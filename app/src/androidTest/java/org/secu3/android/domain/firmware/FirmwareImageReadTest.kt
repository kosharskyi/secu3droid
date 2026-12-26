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

import android.net.Uri
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import java.io.File

class FirmwareImageReadTest {
    @Test fun openedFlashSurvivesSourceChangesAndFailedReplacement() = runBlocking {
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
        "SECU-3 Firmware, Copyright (C) 2007 A. Shabelnikov, http://secu-3.org".toByteArray().copyInto(bytes, 20)
        image.updateCrc(bytes)
        val file = File.createTempFile("firmware-read-", ".bin", context.cacheDir)
        try {
            val session = FirmwareEditorSession(image, FirmwareFileStore(image))
            val uri = Uri.fromFile(file)
            file.writeBytes(bytes)
            assertEquals(FirmwareEditorSession.Result.Success, session.openFile(context.contentResolver, uri))
            val valid = session.state.value!!.image
            assertEquals(file.name, valid.details.name)
            assertEquals("Test ECU", valid.details.tag)
            assertEquals("5.2", valid.details.version)
            assertEquals("BIN", valid.details.format)
            assertTrue(valid.details.crcVerified)
            bytes[0] = 1
            file.writeBytes(bytes)
            assertEquals(0, valid.originalBytes()[0].toInt())
            assertEquals(FirmwareEditorSession.Result.Success, session.openFile(context.contentResolver, uri))
            val replacement = session.state.value!!
            assertFalse(replacement.image.details.crcVerified)
            assertArrayEquals(bytes, replacement.image.originalBytes())
            file.writeBytes(byteArrayOf(1))
            assertEquals(FirmwareEditorSession.Result.Invalid, session.openFile(context.contentResolver, uri))
            assertSame(replacement, session.state.value)
            file.delete()
            assertEquals(FirmwareEditorSession.Result.Unreadable, session.openFile(context.contentResolver, uri))
            assertSame(replacement, session.state.value)
        } finally { file.delete() }
    }
}
