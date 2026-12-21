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
            if (read(1)[0] != '<'.code.toByte()) throw IOException("Invalid boot loader response")
            verifyChecksum(data, read(2))
        }
    }

    suspend fun exit() {
        exchange {
            command("!T")
            if (read(1)[0] != '@'.code.toByte()) throw IOException("Invalid exit response")
        }
        failed = true
    }

    private suspend fun command(command: String) {
        send(command.toByteArray(Charsets.US_ASCII))
        if (read(1)[0] != '<'.code.toByte()) throw IOException("Invalid boot loader response")
    }

    private val buffer = ByteArray(1024)
    private var start = 0
    private var end = 0

    private suspend fun read(size: Int): ByteArray {
        val result = ByteArray(size)
        var offset = 0
        val deadline = System.nanoTime() + 2_000_000_000L
        while (offset < size) {
            currentCoroutineContext().ensureActive()
            if (System.nanoTime() >= deadline) throw IOException("Boot loader response timed out")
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

    private suspend fun <T> exchange(block: suspend () -> T): T {
        if (failed) throw IOException("Boot loader session is no longer synchronized")
        currentCoroutineContext().ensureActive()
        try {
            return withTimeoutOrNull(5000) {
                val result = block()
                if (start != end) throw IOException("Unexpected trailing boot loader data")
                result
            } ?: throw IOException("Boot loader exchange timed out")
        } catch (failure: Throwable) {
            failed = true
            throw failure
        }
    }

    private class ChecksumMismatch : IOException("Invalid page checksum")

    private suspend fun <T> pageExchange(block: suspend (Int) -> T): T {
        repeat(3) { attempt ->
            try {
                return exchange { block(attempt) }
            } catch (failure: ChecksumMismatch) {
                if (start != end || attempt == 2) {
                    failed = true
                    throw failure
                }
                val deadline = System.nanoTime() + 100_000_000L
                while (System.nanoTime() < deadline) {
                    currentCoroutineContext().ensureActive()
                    if (receive(buffer, 20) != 0) {
                        failed = true
                        throw IOException("Unexpected data before page retry")
                    }
                    delay(1)
                }
                currentCoroutineContext().ensureActive()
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
    }
}
