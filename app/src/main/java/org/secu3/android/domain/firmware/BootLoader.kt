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
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.delay
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/** Byte exchange after the ECU has acknowledged entry into the boot loader. */
internal class BootLoader(
    private val send: (ByteArray) -> Unit,
    private val receive: (ByteArray, Int) -> Int,
    private val nanoTime: () -> Long = System::nanoTime,
    private val pause: suspend (Long) -> Unit = { delay(it) },
) {
    suspend fun signature(): String = exchange {
        command("!I")
        val signature = String(read(24), Charsets.US_ASCII)
        if (signature.any { it.code !in 32..126 } || signature.isBlank()) throw IOException("Unexpected boot loader signature")
        signature
    }

    suspend fun readPage(page: Int): ByteArray {
        require(page in 0 until PAGE_COUNT)
        return pageExchange {
            command("!R%03X".format(java.util.Locale.ROOT, page))
            val encoded = read(PAGE_SIZE * 2)
            val checksum = read(2)
            val data = decodeHex(encoded)
            verifyChecksum(data, checksum)
            data
        }
    }

    suspend fun writePage(page: Int, data: ByteArray) {
        require(page in 0 until APPLICATION_PAGES && data.size == PAGE_SIZE)
        pageExchange { attempt ->
            send("!P%03X".format(java.util.Locale.ROOT, page).toByteArray(Charsets.US_ASCII))
            delay(30L * (attempt + 1))
            send(encodeHex(data))
            expectMarker()
            verifyChecksum(data, read(2))
        }
    }

    sealed interface EepromProgress {
        data class Blocks(val verified: Int) : EepromProgress
        data class Classic(val bytes: Int, val confirmed: Boolean) : EepromProgress
    }

    suspend fun readEeprom(progress: (EepromProgress) -> Unit = {}): ByteArray {
        val data = ByteArray(FirmwareMemory.Eeprom.size)
        transferEeprom(data, writing = false, progress)
        return data
    }

    suspend fun writeEeprom(data: ByteArray, progress: (EepromProgress) -> Unit = {}) {
        require(data.size == FirmwareMemory.Eeprom.size)
        transferEeprom(data.copyOf(), writing = true, progress)
    }

    private suspend fun transferEeprom(
        data: ByteArray, writing: Boolean, progress: (EepromProgress) -> Unit,
    ) = guarded {
        // A read-only probe doubles as the first block of a dump. Never probe by writing.
        var probing = true
        try {
            if (readEepromBlock(0, if (writing) ByteArray(EEPROM_BLOCK_SIZE) else data)) {
                probing = false
                val first = if (writing) 0 else 1
                progress(EepromProgress.Blocks(first))
                for (index in first until EEPROM_BLOCK_COUNT) {
                    if (writing) writeEepromBlock(index, data) else readEepromBlock(index, data)
                    progress(EepromProgress.Blocks(index + 1))
                }
                return@guarded
            }
        } catch (failure: RetryableReply) {
            // Manager restarts from address zero after exhausting the block attempts.
            waitForQuiet(1000)
            if (probing && writing) {
                // Silence or repeated bad checksums alone cannot authorize a blind !W.
                readClassicEeprom(ByteArray(data.size)) {}
            }
        }
        if (writing) writeClassicEeprom(data, progress) else readClassicEeprom(data, progress)
    }

    private suspend fun readEepromBlock(index: Int, data: ByteArray): Boolean = eepromExchange {
        command("!Y%02X".format(java.util.Locale.ROOT, index), retrySilence = index == 0)
        val first = read(1)[0]
        if (index == 0 && first == '?'.code.toByte()) return@eepromExchange false
        val block = decodeHex(byteArrayOf(first) + read(EEPROM_BLOCK_SIZE * 2 - 1))
        verifyChecksum(block, read(2))
        block.copyInto(data, index * EEPROM_BLOCK_SIZE)
        true
    }

    private suspend fun writeEepromBlock(index: Int, data: ByteArray) {
        val offset = index * EEPROM_BLOCK_SIZE
        val block = data.copyOfRange(offset, offset + EEPROM_BLOCK_SIZE)
        eepromExchange {
            send("!Z%02X".format(java.util.Locale.ROOT, index).toByteArray(Charsets.US_ASCII))
            currentCoroutineContext().ensureActive()
            send(encodeHex(block))
            pause(4L * EEPROM_BLOCK_SIZE)
            expectMarker()
            verifyChecksum(block, read(2))
        }
    }

    private suspend fun readClassicEeprom(data: ByteArray, progress: (EepromProgress) -> Unit) {
        eepromExchange(timeoutMillis = 10_000) {
            progress(EepromProgress.Classic(0, false))
            currentCoroutineContext().ensureActive()
            command("!J", retrySilence = true)
            for (offset in data.indices step 128) {
                decodeHex(read(256)).copyInto(data, offset)
                progress(EepromProgress.Classic(offset + 128, false))
            }
            verifyChecksum(data, read(2))
        }
        progress(EepromProgress.Classic(data.size, true))
    }

    private suspend fun writeClassicEeprom(data: ByteArray, progress: (EepromProgress) -> Unit) {
        val encoded = encodeHex(data)
        // 8192 separately paced ASCII characters require at least 65.536 s per attempt.
        eepromExchange(timeoutMillis = 180_000) {
            progress(EepromProgress.Classic(0, false))
            currentCoroutineContext().ensureActive()
            send("!W".toByteArray(Charsets.US_ASCII))
            for (index in encoded.indices) {
                currentCoroutineContext().ensureActive()
                send(byteArrayOf(encoded[index]))
                pause(8)
                if ((index + 1) % 128 == 0) progress(EepromProgress.Classic((index + 1) / 2, false))
            }
            expectMarker()
            verifyChecksum(data, read(2))
        }
        progress(EepromProgress.Classic(data.size, true))
    }

    private suspend fun <T> eepromExchange(timeoutMillis: Long = 5000, block: suspend () -> T): T {
        repeat(3) { attempt ->
            try {
                currentCoroutineContext().ensureActive()
                val result = timed(timeoutMillis, block)
                // Reject trailing fragments, especially after an old loader's two-byte <?.
                waitForQuiet(20)
                return result
            } catch (failure: RetryableReply) {
                if (attempt == 2) throw failure
                waitForQuiet(1000)
            }
        }
        error("Unreachable")
    }

    suspend fun exit() {
        exchange {
            command("!T")
            if (read(1)[0] != '@'.code.toByte()) throw IOException("Invalid exit response")
        }
        failed = true
    }

    private suspend fun command(command: String, retrySilence: Boolean = false) {
        send(command.toByteArray(Charsets.US_ASCII))
        expectMarker(retrySilence)
    }

    private suspend fun expectMarker(retrySilence: Boolean = false) {
        if (read(1, retrySilence)[0] != '<'.code.toByte()) throw IOException("Invalid boot loader response")
    }

    private val buffer = ByteArray(1024)
    private var start = 0
    private var end = 0

    private suspend fun read(size: Int, retrySilence: Boolean = false): ByteArray {
        val result = ByteArray(size)
        var offset = 0
        val deadline = nanoTime() + 2_000_000_000L
        while (offset < size) {
            currentCoroutineContext().ensureActive()
            if (nanoTime() >= deadline) {
                if (retrySilence && offset == 0 && start == end) throw NoReply()
                throw IOException("Boot loader response timed out")
            }
            if (start == end) {
                val count = receive(buffer, 200)
                if (count < 0 || count > buffer.size) throw IOException("Invalid USB read")
                start = 0
                end = count
                continue
            }
            val count = minOf(end - start, size - offset)
            buffer.copyInto(result, offset, start, start + count)
            start += count
            offset += count
        }
        return result
    }

    // Replies have no transaction identifier. A failed exchange makes the session unusable.
    private var failed = false

    private suspend fun <T> exchange(block: suspend () -> T): T = guarded { timed(5000, block) }

    private suspend fun <T> timed(timeoutMillis: Long, block: suspend () -> T): T =
        withTimeoutOrNull(timeoutMillis) {
            val result = block()
            if (start != end) throw IOException("Unexpected trailing boot loader data")
            result
        } ?: throw IOException("Boot loader exchange timed out")

    private suspend fun <T> guarded(block: suspend () -> T): T {
        if (failed) throw IOException("Boot loader session is no longer synchronized")
        currentCoroutineContext().ensureActive()
        try {
            return block()
        } catch (failure: Throwable) {
            failed = true
            throw failure
        }
    }

    private sealed class RetryableReply(message: String) : IOException(message)
    private class ChecksumMismatch : RetryableReply("Invalid boot loader checksum")
    private class NoReply : RetryableReply("No boot loader response")

    private suspend fun waitForQuiet(millis: Long) {
        if (start != end) throw IOException("Unexpected trailing boot loader data")
        val deadline = nanoTime() + millis * 1_000_000L
        do {
            currentCoroutineContext().ensureActive()
            if (receive(buffer, 20) != 0) throw IOException("Unexpected data between boot loader commands")
            pause(1)
        } while (nanoTime() < deadline)
        currentCoroutineContext().ensureActive()
    }

    private suspend fun <T> pageExchange(block: suspend (Int) -> T): T {
        repeat(3) { attempt ->
            try {
                return exchange { block(attempt) }
            } catch (failure: ChecksumMismatch) {
                if (start != end || attempt == 2) {
                    failed = true
                    throw failure
                }
                waitForQuiet(100)
                failed = false
            }
        }
        throw IOException("Page exchange failed")
    }

    private fun decodeHex(bytes: ByteArray): ByteArray = ByteArray(bytes.size / 2) { index ->
        val high = Character.digit(bytes[index * 2].toInt().toChar(), 16)
        val low = Character.digit(bytes[index * 2 + 1].toInt().toChar(), 16)
        if (high < 0 || low < 0) throw IOException("Invalid hexadecimal data")
        ((high shl 4) or low).toByte()
    }

    private fun encodeHex(bytes: ByteArray): ByteArray = ByteArray(bytes.size * 2) { index ->
        val value = bytes[index / 2].toInt() and 255
        "0123456789ABCDEF"[if (index % 2 == 0) value ushr 4 else value and 15].code.toByte()
    }

    private fun verifyChecksum(data: ByteArray, checksum: ByteArray) {
        val expected = data.fold(0) { acc, byte -> acc xor (byte.toInt() and 255) }
        if ((decodeHex(checksum)[0].toInt() and 255) != expected) throw ChecksumMismatch()
    }

    companion object {
        const val PAGE_SIZE = 256
        const val PAGE_COUNT = 512
        const val APPLICATION_PAGES = 504
        const val EEPROM_BLOCK_SIZE = 32
        val EEPROM_BLOCK_COUNT = FirmwareMemory.Eeprom.size / EEPROM_BLOCK_SIZE
    }
}
