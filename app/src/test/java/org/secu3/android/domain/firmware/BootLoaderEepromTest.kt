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

import java.io.IOException
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.secu3.android.connection.BootLoaderStartMode
import org.secu3.android.connection.UsbFirmwareConnection
import org.secu3.android.domain.firmware.BootLoader.EepromProgress

class BootLoaderEepromTest {
    private val image = ByteArray(4096) { (it * 7 + it / 32).toByte() }.apply {
        fill(0xff.toByte(), 32, 64)
        this[lastIndex] = 0x7e
    }

    private fun checksum(bytes: ByteArray) =
        "%02X".format(bytes.fold(0) { acc, byte -> acc xor (byte.toInt() and 255) })

    private fun reply(bytes: ByteArray) = "<" + bytes.toHexString(HexFormat.UpperCase) + checksum(bytes)
    private fun block(index: Int) = image.copyOfRange(index * 32, (index + 1) * 32)

    // The serial timeout and send delays advance the same monotonic clock.
    private class Wire(val fragment: Int = 1024, val respond: (String) -> String) {
        val sent = mutableListOf<String>()
        val sentAt = mutableListOf<Long>()
        val delays = mutableListOf<Long>()
        private var now = 0L
        private var response = byteArrayOf()
        private var cursor = 0
        var onQuietRead: () -> Unit = {}
        val loader = BootLoader(
            send = { bytes ->
                val message = String(bytes, Charsets.US_ASCII)
                sent += message
                sentAt += now
                check(cursor == response.size)
                response = respond(message).toByteArray()
                cursor = 0
            },
            receive = { buffer, timeout ->
                if (timeout == 20) onQuietRead()
                val count = minOf(response.size - cursor, fragment, buffer.size)
                if (count == 0) now += timeout
                response.copyInto(buffer, 0, cursor, cursor + count)
                cursor += count
                count
            },
            nanoTime = { now * 1_000_000 },
            pause = { delays += it; now += it },
        )

        suspend fun assertClosed() {
            val sends = sent.size
            assertTrue(runCatching { loader.exit() }.exceptionOrNull() is IOException)
            assertTrue(runCatching { loader.readEeprom() }.exceptionOrNull() is IOException)
            assertEquals(sends, sent.size)
        }
    }

    @Test fun readReusesProbeAndChecksAll128BlocksAcrossFragments() = runBlocking {
        val wire = Wire(fragment = 1) { reply(block(it.substring(2).toInt(16))) }
        val progress = mutableListOf<EepromProgress>()
        assertArrayEquals(image, wire.loader.readEeprom(progress::add))
        assertEquals((0..127).map { "!Y%02X".format(it) }, wire.sent)
        assertEquals((1..128).map { EepromProgress.Blocks(it) }, progress)
    }

    @Test fun writeProbesWithReadAndStartsAtZeroIncludingErasedBlocks() = runBlocking {
        val data = image.copyOf()
        var index = 0
        val wire = Wire(fragment = 1) { message ->
            when {
                message == "!Y00" -> reply(ByteArray(32))
                message.startsWith("!Z") -> {
                    assertEquals("!Z%02X".format(index), message)
                    ""
                }
                message == "!T" -> "<@"
                else -> {
                    val bytes = block(index++)
                    assertEquals(bytes.toHexString(HexFormat.UpperCase), message)
                    "<" + checksum(bytes)
                }
            }
        }
        val progress = mutableListOf<EepromProgress>()
        UsbFirmwareConnection.completeOperation(wire.loader, BootLoaderStartMode.Software) {
            it.writeEeprom(data) { event ->
                data.fill(0)
                progress += event
            }
        }
        assertEquals(128, index)
        assertEquals("!Y00", wire.sent.first())
        assertEquals("!T", wire.sent.last())
        assertEquals(258, wire.sent.size)
        assertEquals(128, wire.delays.count { it == 128L })
        assertEquals((0..128).map { EepromProgress.Blocks(it) }, progress)
    }

    @Test fun oldLoaderReadsEntireClassicImageAfterSplitUnsupportedReply() = runBlocking {
        val wire = Wire(fragment = 1) { if (it == "!Y00") "<?" else reply(image) }
        val progress = mutableListOf<EepromProgress>()
        assertArrayEquals(image, wire.loader.readEeprom(progress::add))
        assertEquals(listOf("!Y00", "!J"), wire.sent)
        assertEquals((0..4096 step 128).map { EepromProgress.Classic(it, false) } +
            EepromProgress.Classic(4096, true), progress)
    }

    @Test fun oldLoaderPacesEveryHexCharacterAndConfirmsOnlyAfterFinalXor() = runBlocking {
        var characters = 0
        val wire = Wire { message ->
            when (message) {
                "!Y00" -> "<?"
                "!W" -> ""
                else -> if (++characters == 8192) "<" + checksum(image) else ""
            }
        }
        val progress = mutableListOf<EepromProgress>()
        wire.loader.writeEeprom(image, progress::add)
        assertEquals(listOf("!Y00", "!W"), wire.sent.take(2))
        assertEquals(8192, characters)
        assertEquals(image.toHexString(HexFormat.UpperCase), wire.sent.drop(2).joinToString(""))
        assertEquals(8192, wire.delays.count { it == 8L })
        assertTrue(wire.sentAt.drop(2).zipWithNext().all { (a, b) -> b - a == 8L })
        assertEquals((0..4096 step 64).map { EepromProgress.Classic(it, false) } +
            EepromProgress.Classic(4096, true), progress)
    }

    @Test fun silentProbeRequiresValidatedClassicReadBeforeWrite() = runBlocking {
        val silent = Wire { "" }
        assertTrue(runCatching { silent.loader.writeEeprom(image) }.exceptionOrNull() is IOException)
        assertEquals(List(3) { "!Y00" } + List(3) { "!J" }, silent.sent)
        silent.assertClosed()
        var count = 0
        val wire = Wire { message ->
            when (message) {
                "!Y00", "!W" -> ""
                "!J" -> reply(ByteArray(4096))
                else -> if (++count == 8192) "<" + checksum(image) else ""
            }
        }
        wire.loader.writeEeprom(image)
        assertEquals(List(3) { "!Y00" } + listOf("!J", "!W"), wire.sent.take(5))
        assertEquals(image.toHexString(HexFormat.UpperCase), wire.sent.drop(5).joinToString(""))
    }

    @Test fun badBlockXorRetriesSameBlockThenRestartsClassicReadAtZero() = runBlocking {
        val wire = Wire { message ->
            when (message) {
                "!Y00" -> reply(ByteArray(32))
                "!Y01" -> "<" + "FF".repeat(32) + "01"
                "!J" -> reply(image)
                else -> error(message)
            }
        }
        val progress = mutableListOf<EepromProgress>()
        assertArrayEquals(image, wire.loader.readEeprom(progress::add))
        assertEquals(listOf("!Y00", "!Y01", "!Y01", "!Y01", "!J"), wire.sent)
        assertTrue(wire.sentAt.drop(1).zipWithNext().all { (a, b) -> b - a >= 1000 })
        assertEquals(EepromProgress.Blocks(1), progress.first())
        assertEquals(EepromProgress.Classic(0, false), progress[1])
    }

    @Test fun badWriteXorRetriesCurrentBlockThenSendsEntireOriginalClassicImage() = runBlocking {
        var count = 0
        val first = block(0).toHexString(HexFormat.UpperCase)
        val wire = Wire { message ->
            when {
                message == "!Y00" -> reply(block(0))
                message.startsWith("!") -> ""
                message == first -> "<" + checksum(block(0))
                message == "FF".repeat(32) -> "<01"
                else -> if (++count == 8192) "<" + checksum(image) else ""
            }
        }
        val progress = mutableListOf<EepromProgress>()
        wire.loader.writeEeprom(image, progress::add)
        assertEquals(listOf("!Y00", "!Z00", "!Z01", "!Z01", "!Z01", "!W"), wire.sent.filter { it.startsWith("!") })
        assertEquals(image.toHexString(HexFormat.UpperCase), wire.sent.drop(10).joinToString(""))
        assertEquals(listOf(EepromProgress.Blocks(0), EepromProgress.Blocks(1),
            EepromProgress.Classic(0, false)), progress.take(3))
        assertEquals(EepromProgress.Classic(4096, true), progress.last())
    }

    @Test fun classicReadRestartsOnBadXorButNeverRetriesPartialData() = runBlocking {
        val progress = mutableListOf<EepromProgress>()
        var attempts = 0
        val wire = Wire { message ->
            when {
                message == "!Y00" -> "<?"
                ++attempts == 1 -> "<" + "00".repeat(4096) + "01"
                else -> reply(image)
            }
        }
        assertArrayEquals(image, wire.loader.readEeprom(progress::add))
        assertEquals(listOf("!Y00", "!J", "!J"), wire.sent)
        assertEquals(2, progress.count { it == EepromProgress.Classic(0, false) })
        assertEquals(1, progress.count { it == EepromProgress.Classic(4096, true) })
        val partial = Wire { if (it == "!Y00") "<?" else reply(image).dropLast(1) }
        assertTrue(runCatching { partial.loader.readEeprom() }.exceptionOrNull() is IOException)
        assertEquals(listOf("!Y00", "!J"), partial.sent)
        partial.assertClosed()
    }

    @Test fun classicWriteRetriesOnlyCompleteWrongChecksumsAndNeverConfirmsFailure() = runBlocking {
        for ((ack, attempts) in listOf("<01" to 3, "" to 1, "<0" to 1, "<00!" to 1)) {
            var count = 0
            val wire = Wire { message ->
                when (message) {
                    "!Y00" -> "<?"
                    "!W" -> ""
                    else -> if (++count % 8192 == 0) ack else ""
                }
            }
            val progress = mutableListOf<EepromProgress>()
            assertTrue(runCatching {
                wire.loader.writeEeprom(ByteArray(4096), progress::add)
            }.exceptionOrNull() is IOException)
            assertEquals(attempts * 8192, count)
            assertEquals(attempts, wire.sent.count { it == "!W" })
            assertEquals(attempts, progress.count { it == EepromProgress.Classic(0, false) })
            assertFalse(progress.contains(EepromProgress.Classic(4096, true)))
            wire.assertClosed()
        }
    }

    @Test fun cancellationBeforeClassicWriteOrAfterBlockHeaderStopsImmediately() = runBlocking {
        val classic = Wire { "<?" }
        launch {
            classic.loader.writeEeprom(image) { if (it == EepromProgress.Classic(0, false)) cancel() }
        }.join()
        assertEquals(listOf("!Y00"), classic.sent)
        classic.assertClosed()
        lateinit var blocks: Wire
        launch {
            blocks = Wire { if (it == "!Y00") reply(block(0)) else { cancel(); "" } }
            blocks.loader.writeEeprom(image)
        }.join()
        assertEquals(listOf("!Y00", "!Z00"), blocks.sent)
        blocks.assertClosed()
    }

    @Test fun detachDuringRetryWaitCannotSelectClassicOrResend() = runBlocking {
        val wire = Wire { "<" + "00".repeat(32) + "01" }
        wire.onQuietRead = { throw IOException("detached") }
        assertTrue(runCatching { wire.loader.writeEeprom(image) }.exceptionOrNull() is IOException)
        assertEquals(listOf("!Y00"), wire.sent)
        wire.assertClosed()
    }

    @Test fun malformedOrPartialProbeAndTrailingFragmentsNeverStartWrite() = runBlocking {
        for (response in listOf("<", "?", "<?0", "<GG" + "00".repeat(32), reply(block(0)) + "!", "<" + "00".repeat(32) + "01!")) {
            val wire = Wire(fragment = 1) { response }
            assertTrue(runCatching { wire.loader.writeEeprom(image) }.exceptionOrNull() is IOException)
            assertEquals(listOf("!Y00"), wire.sent)
            wire.assertClosed()
        }
    }

    @Test fun lostMalformedOrExtraWriteAckStopsWithoutRetryExitOrFallback() = runBlocking {
        for (response in listOf("", "<", "<G1", "<00!", "<?", "!00", "<01<01")) {
            val wire = Wire(fragment = 1) { message ->
                when (message) {
                    "!Y00" -> reply(ByteArray(32))
                    "!Z00" -> ""
                    else -> response
                }
            }
            assertTrue(runCatching { wire.loader.writeEeprom(ByteArray(4096)) }.exceptionOrNull() is IOException)
            assertEquals(listOf("!Y00", "!Z00", "00".repeat(32)), wire.sent)
            wire.assertClosed()
        }
    }

    @Test fun invalidSizeAndUsbFailureDoNotTriggerFallback() = runBlocking {
        val wire = Wire { throw IOException("detached") }
        for (size in listOf(4095, 4097)) {
            assertTrue(runCatching { wire.loader.writeEeprom(ByteArray(size)) }.exceptionOrNull() is IllegalArgumentException)
        }
        assertTrue(wire.sent.isEmpty())
        assertTrue(runCatching { wire.loader.readEeprom() }.exceptionOrNull() is IOException)
        assertEquals(listOf("!Y00"), wire.sent)
        wire.assertClosed()
    }
}
