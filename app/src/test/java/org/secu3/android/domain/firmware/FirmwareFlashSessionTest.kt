package org.secu3.android.domain.firmware

import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import java.io.IOException

class FirmwareFlashSessionTest {
    @Test fun readsAllPagesIncludingBootSectionWithoutExiting() = runBlocking {
        var response = ByteArray(0)
        var offset = 0
        val commands = mutableListOf<String>()
        val loader = BootLoader({ command ->
            val text = String(command, Charsets.US_ASCII)
            commands += text
            response = if (text == "!T") "<@".toByteArray() else {
                val page = text.substring(2).toInt(16)
                val data = ByteArray(256) { (it xor page).toByte() }
                val checksum = data.fold(0) { acc, byte -> acc xor (byte.toInt() and 255) }
                ("<" + data.joinToString("") { "%02X".format(it.toInt() and 255) } + "%02X".format(checksum)).toByteArray()
            }
            offset = 0
        }, { buffer, _ ->
            val count = minOf(buffer.size, response.size - offset)
            response.copyInto(buffer, 0, offset, offset + count)
            offset += count
            count
        })
        val pages = mutableListOf<Int>()
        val image = FirmwareFlashSession.readPages(loader) { if (it is FlashReadState.Reading) pages += it.pages }
        assertEquals(131072, image.size)
        assertEquals((1..512).toList(), pages)
        assertEquals("!R000", commands.first())
        assertEquals("!R1FF", commands[511])
        assertEquals("!R1FF", commands.last())
        for (page in 0 until 512) for (i in 0 until 256) assertEquals((i xor page).toByte(), image[page * 256 + i])
    }

    @Test fun failedReadNeverExitsBootloader() = runBlocking {
        val commands = mutableListOf<String>()
        val loader = BootLoader({ commands += String(it) }, { buffer, _ ->
            buffer[0] = '?'.code.toByte()
            1
        })
        assertTrue(runCatching { FirmwareFlashSession.readPages(loader) {} }.exceptionOrNull() is IOException)
        assertEquals(listOf("!R000"), commands)
    }
}
