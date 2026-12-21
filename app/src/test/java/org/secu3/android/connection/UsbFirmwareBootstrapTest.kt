package org.secu3.android.connection

import kotlinx.coroutines.runBlocking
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
