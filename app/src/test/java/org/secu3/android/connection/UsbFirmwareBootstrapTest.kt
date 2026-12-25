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
package org.secu3.android.connection

import kotlinx.coroutines.runBlocking
import org.secu3.android.domain.firmware.BootLoader
import java.io.IOException
import org.junit.Assert.*
import org.junit.Test

class UsbFirmwareBootstrapTest {
    private fun frame(descriptor: Char, data: IntArray): ByteArray {
        val crc = PacketReceiver.calculateChecksum(data)
        val encoded = mutableListOf(0x40, descriptor.code)
        for (byte in data + intArrayOf(crc[1], crc[0])) {
            when (byte) {
                0x40 -> { encoded += 0x0a; encoded += 0x82 }
                0x0d -> { encoded += 0x0a; encoded += 0x83 }
                0x0a -> { encoded += 0x0a; encoded += 0x84 }
                else -> encoded += byte
            }
        }
        return (encoded + 0x0d).map(Int::toByte).toByteArray()
    }

    @Test fun manualInfoPreservesSignatureFailureStage() = runBlocking {
        val reply = ("<" + "\u00ff".repeat(24)).toByteArray(Charsets.ISO_8859_1)
        val loader = BootLoader({}, { buffer, _ -> reply.copyInto(buffer); reply.size })
        val failure = runCatching {
            UsbFirmwareConnection.completeOperation(loader, BootLoaderStartMode.Manual) {
                UsbFirmwareConnection.readSignature(it)
            }
        }.exceptionOrNull() as FirmwareConnectionException
        assertEquals(FirmwareFailure.Signature, failure.stage)
    }

    @Test fun manualFlashReadStartsWithPageCommand() = runBlocking {
        val sent = mutableListOf<String>()
        val reply = ("<" + "00".repeat(256) + "00").toByteArray()
        val loader = BootLoader({ sent += String(it) }, { buffer, _ ->
            reply.copyInto(buffer)
            reply.size
        })
        val bytes = UsbFirmwareConnection.completeOperation(loader, BootLoaderStartMode.Manual) { it.readPage(0) }
        assertEquals(256, bytes.size)
        assertEquals(listOf("!R000"), sent)
    }

    @Test fun manualCompletionDoesNotExitLoader() = runBlocking {
        val sent = mutableListOf<String>()
        val loader = BootLoader({ sent += String(it) }, { _, _ -> error("Unexpected read") })
        assertEquals(42, UsbFirmwareConnection.completeOperation(loader, BootLoaderStartMode.Manual) { 42 })
        assertTrue(sent.isEmpty())
    }

    @Test fun softwareCompletionExitsOnlyAfterSuccess() = runBlocking {
        val sent = mutableListOf<String>()
        var offset = 0
        val reply = "<@".toByteArray()
        val loader = BootLoader({ sent += String(it) }, { buffer, _ ->
            val count = reply.size - offset
            reply.copyInto(buffer, 0, offset)
            offset += count
            count
        })
        assertEquals(42, UsbFirmwareConnection.completeOperation(loader, BootLoaderStartMode.Software) { 42 })
        assertEquals(listOf("!T"), sent)
        sent.clear()
        runCatching {
            UsbFirmwareConnection.completeOperation(loader, BootLoaderStartMode.Software) { throw IOException("read") }
        }
        assertTrue(sent.isEmpty())
    }

    @Test fun startupDrainPreservesManualNotificationAndDiscardsStaleBytes() = runBlocking {
        val replies = ArrayDeque<ByteArray>().apply {
            add(byteArrayOf(0x3c, 0x3f, 0x00))
            add(frame('u', intArrayOf(0x8c, 0xc8)))
        }
        val manual = UsbFirmwareConnection.drainStartup { buffer, _ ->
            val reply = replies.removeFirstOrNull() ?: return@drainStartup 0
            reply.copyInto(buffer)
            reply.size
        }
        assertTrue(manual)
        assertTrue(replies.isEmpty())
    }

    @Test fun startupDrainRejectsInvalidReadLength() = runBlocking {
        val error = runCatching { UsbFirmwareConnection.drainStartup { _, _ -> -1 } }.exceptionOrNull()
        assertTrue(error is IOException)
    }

    @Test fun detectsManualStartBeforeFirmwareInfo() = runBlocking {
        val sent = mutableListOf<ByteArray>()
        val reply = frame('u', intArrayOf(0x8c, 0xc8))
        val mode = UsbFirmwareConnection.bootstrap({ sent += it }, { buffer, _ ->
            reply.copyInto(buffer)
            reply.size
        })
        assertEquals(BootLoaderStartMode.Manual, mode)
        assertEquals(1, sent.size)
    }

    @Test fun detectsManualStartWhileWaitingForConfirmation() = runBlocking {
        val replies = ArrayDeque<ByteArray>().apply {
            add(frame('y', IntArray(52) + intArrayOf(0, 0, 0, 2, 0)))
            add(frame('u', intArrayOf(0x8c, 0xc8)))
        }
        assertEquals(BootLoaderStartMode.Manual, UsbFirmwareConnection.bootstrap({}, { buffer, _ ->
            val reply = replies.removeFirst()
            reply.copyInto(buffer)
            reply.size
        }))
    }

    @Test fun entersOnlyAfterMatchingPlatformAndAcknowledgement() = runBlocking {
        val replies = ArrayDeque<ByteArray>().apply {
            add(frame('y', IntArray(52) + intArrayOf(0, 0, 0, 2, 0)))
            add(frame('u', intArrayOf(0xbc, 0xcb)))
        }
        val sent = mutableListOf<ByteArray>()
        UsbFirmwareConnection.bootstrap({ sent += it }, { buffer, _ ->
            val reply = replies.removeFirst()
            reply.copyInto(buffer)
            reply.size
        })
        assertTrue(replies.isEmpty())
        assertArrayEquals(byteArrayOf(33, 104, 121, 0, 109, 123, 13), sent[0])
        assertArrayEquals(byteArrayOf(33, 105, 108, 217.toByte(), 109, 13), sent[1])
    }

    @Test fun rejectsUnsupportedPlatformBeforeSendingEntryCommand() = runBlocking {
        val sent = mutableListOf<ByteArray>()
        val reply = frame('y', IntArray(57))
        val error = runCatching {
            UsbFirmwareConnection.bootstrap({ sent += it }, { buffer, _ ->
                reply.copyInto(buffer)
                reply.size
            })
        }.exceptionOrNull()
        assertTrue(error is IOException)
        assertEquals(1, sent.size)
    }

    @Test fun ignoresWrongAcknowledgementUntilCorrectOne() = runBlocking {
        val replies = ArrayDeque<ByteArray>().apply {
            add(frame('y', IntArray(52) + intArrayOf(0, 0, 0, 2, 0)))
            add(frame('u', intArrayOf(0, 0xcb)))
            add(frame('u', intArrayOf(0xbc, 0xcb)))
        }
        UsbFirmwareConnection.bootstrap({}, { buffer, _ ->
            val reply = replies.removeFirst()
            reply.copyInto(buffer)
            reply.size
        })
        assertTrue(replies.isEmpty())
    }
}
