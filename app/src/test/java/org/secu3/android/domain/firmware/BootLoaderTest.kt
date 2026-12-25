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

import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class BootLoaderTest {
    @Test fun readsFragmentedPageAndRejectsOutOfRangeWrites() = runBlocking {
        val response = ("<" + "00".repeat(256) + "00").toByteArray()
        var position = 0
        var sent = ""
        val loader = BootLoader({ sent += String(it) }, { buffer, _ ->
            val count = minOf(7, response.size - position)
            response.copyInto(buffer, 0, position, position + count)
            position += count
            count
        })
        assertArrayEquals(ByteArray(256), loader.readPage(511))
        assertEquals("!R1FF", sent)
        assertTrue(runCatching { loader.writePage(504, ByteArray(256)) }.exceptionOrNull() is IllegalArgumentException)
    }

    @Test fun writesPageWithChecksumAcknowledgement() = runBlocking {
        val sent = mutableListOf<String>()
        val response = "<00".toByteArray()
        val loader = BootLoader({ sent += String(it) }, { buffer, _ ->
            response.copyInto(buffer)
            response.size
        })
        loader.writePage(503, ByteArray(256))
        assertEquals("!P1F7", sent.first())
        assertEquals("00".repeat(256), sent[1])
    }

    @Test fun rejectsTrailingAckAndPreventsFurtherCommands() = runBlocking {
        var sends = 0
        val loader = BootLoader({ sends++ }, { buffer, _ ->
            "<@<@".toByteArray().copyInto(buffer)
            4
        })
        assertTrue(runCatching { loader.exit() }.isFailure)
        assertTrue(runCatching { loader.exit() }.isFailure)
        assertEquals(1, sends)
    }

    @Test fun verifiesNonzeroChecksumAndStopsAfterFailure() = runBlocking {
        val data = ByteArray(256).apply { this[0] = 0x12; this[1] = 0x34 }
        var sends = 0
        val reply = "<" + data.joinToString("") { "%02X".format(it.toInt() and 255) } + "26"
        val loader = BootLoader({ sends++ }, { buffer, _ ->
            reply.toByteArray().copyInto(buffer)
            reply.length
        })
        assertArrayEquals(data, loader.readPage(0))
        assertEquals(1, sends)
    }

    @Test fun malformedPagePreventsExit() = runBlocking {
        var sends = 0
        val reply = "<" + "GG".repeat(256) + "00"
        val loader = BootLoader({ sends++ }, { buffer, _ ->
            reply.toByteArray().copyInto(buffer)
            reply.length
        })
        assertTrue(runCatching { loader.readPage(0) }.isFailure)
        assertTrue(runCatching { loader.exit() }.isFailure)
        assertEquals(1, sends)
    }

    @Test fun cancellationPreventsCommands() = runBlocking {
        val job = kotlinx.coroutines.Job().apply { cancel() }
        var sends = 0
        val loader = BootLoader({ sends++ }, { _, _ -> 0 })
        runCatching { kotlinx.coroutines.withContext(job) { loader.exit() } }
        assertEquals(0, sends)
    }

    @Test fun retriesOnlyCompleteChecksumMismatch() = runBlocking {
        var sends = 0
        var consumed = 0
        val loader = BootLoader({ sends++ }, { buffer, _ ->
            if (sends == consumed) 0 else {
                consumed = sends
                val reply = ("<" + "00".repeat(256) + if (sends == 1) "01" else "00").toByteArray()
                reply.copyInto(buffer)
                reply.size
            }
        })
        assertArrayEquals(ByteArray(256), loader.readPage(1))
        assertEquals(2, sends)
    }

    @Test fun successfulExitEndsSession() = runBlocking {
        var sends = 0
        val loader = BootLoader({ sends++ }, { buffer, _ ->
            "<@".toByteArray().copyInto(buffer)
            2
        })
        loader.exit()
        assertTrue(runCatching { loader.readPage(0) }.isFailure)
        assertEquals(1, sends)
    }

    @Test fun validatesSignature() = runBlocking {
        fun loader(signature: String) = BootLoader({}, { buffer, _ ->
            val reply = ("<" + signature).toByteArray()
            reply.copyInto(buffer)
            reply.size
        })
        assertEquals("SECU-3 BLDR v2.2.[08.26]", loader("SECU-3 BLDR v2.2.[08.26]").signature())
        assertEquals("X".repeat(24), loader("X".repeat(24)).signature())
        assertTrue(runCatching { loader("\u0000".repeat(24)).signature() }.exceptionOrNull() is java.io.IOException)
    }

    @Test fun failedWriteChecksumStopsAfterThreeAttempts() = runBlocking {
        var commands = 0
        var replyReady = false
        val loader = BootLoader({ bytes ->
            if (bytes.first() == '!'.code.toByte()) commands++ else replyReady = true
        }, { buffer, _ ->
            if (!replyReady) 0 else {
                replyReady = false
                "<01".toByteArray().copyInto(buffer)
                3
            }
        })
        assertTrue(runCatching { loader.writePage(0, ByteArray(256)) }.isFailure)
        assertEquals(3, commands)
        assertTrue(runCatching { loader.exit() }.isFailure)
    }

    @Test fun partialReplyTimesOut() = runBlocking {
        var first = true
        val loader = BootLoader({}, { buffer, _ ->
            if (first) {
                first = false
                buffer[0] = '<'.code.toByte()
                1
            } else 0
        })
        assertTrue(runCatching { loader.readPage(0) }.exceptionOrNull() is java.io.IOException)
        assertTrue(runCatching { loader.exit() }.isFailure)
    }

    @Test fun failureDuringRetryPausePreventsExit() = runBlocking {
        for (lateData in listOf(false, true)) {
            var received = false
            var sends = 0
            val loader = BootLoader({ sends++ }, { buffer, timeout ->
                if (!received) {
                    received = true
                    ("<" + "00".repeat(256) + "01").toByteArray().copyInto(buffer)
                    515
                } else if (timeout == 20) {
                    if (lateData) { buffer[0] = 60; 1 } else throw java.io.IOException("USB failure")
                } else 0
            })
            assertTrue(runCatching { loader.readPage(0) }.exceptionOrNull() is java.io.IOException)
            assertTrue(runCatching { loader.exit() }.isFailure)
            assertEquals(1, sends)
        }
    }
}
