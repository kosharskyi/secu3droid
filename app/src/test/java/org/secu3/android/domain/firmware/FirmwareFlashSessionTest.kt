package org.secu3.android.domain.firmware

import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import org.junit.Assert.*
import org.junit.Test
import org.secu3.android.connection.BootLoaderStartMode
import org.secu3.android.connection.FirmwareConnectionException
import org.secu3.android.connection.FirmwareFailure
import org.secu3.android.connection.UsbFirmwareConnection
import java.io.IOException

class FirmwareFlashSessionTest {
    @Test fun threeChecksumMismatchesDoNotAdvanceOrExit() = runBlocking {
        val file = preparedFile()
        for (mode in BootLoaderStartMode.entries) {
            val commands = mutableListOf<String>()
            val progress = mutableListOf<Int>()
            var reply = ""
            val loader = BootLoader({ message ->
                if (message[0] == '!'.code.toByte()) commands += String(message)
                reply = if (commands.last() == "!P000") "<00" else "<01"
            }, { buffer, _ ->
                reply.toByteArray().copyInto(buffer)
                reply.length.also { reply = "" }
            })
            val error = runCatching {
                UsbFirmwareConnection.completeOperation(loader, mode) {
                    FirmwareFlashSession.writePages(it, file) { pages -> progress += pages }
                }
            }.exceptionOrNull() as FirmwareConnectionException
            assertEquals(FirmwareFailure.Operation, error.stage)
            assertEquals(listOf(0, 1), progress)
            assertEquals(listOf("!P000", "!P001", "!P001", "!P001"), commands)
        }
    }

    @Test fun malformedTrailingOrIncompleteWriteReplyStopsWithoutRetryOrExit() = runBlocking {
        val file = preparedFile()
        for (response in listOf("?00", "<GG", "<00<00", "<")) {
            val sent = mutableListOf<String>()
            val progress = mutableListOf<Int>()
            var reply = response
            val loader = BootLoader({ sent += String(it) }, { buffer, _ ->
                reply.toByteArray().copyInto(buffer)
                reply.length.also { reply = "" }
            })
            val error = runCatching {
                UsbFirmwareConnection.completeOperation(loader, BootLoaderStartMode.Software) {
                    FirmwareFlashSession.writePages(it, file) { pages -> progress += pages }
                }
            }.exceptionOrNull() as FirmwareConnectionException
            assertEquals(FirmwareFailure.Operation, error.stage)
            assertEquals(listOf(0), progress)
            assertEquals("!P000", sent.first())
            assertEquals(2, sent.size)
        }
    }

    @Test fun usbFailureOnFirstPageStopsWithoutRetryOrExit() = runBlocking {
        val commands = mutableListOf<String>()
        val progress = mutableListOf<Int>()
        val loader = BootLoader({ commands += String(it); throw IOException("detached") }, { _, _ -> error("read") })
        val error = runCatching {
            UsbFirmwareConnection.completeOperation(loader, BootLoaderStartMode.Software) {
                FirmwareFlashSession.writePages(it, preparedFile()) { pages -> progress += pages }
            }
        }.exceptionOrNull() as FirmwareConnectionException
        assertEquals(FirmwareFailure.Operation, error.stage)
        assertEquals(listOf(0), progress)
        assertEquals(listOf("!P000"), commands)
    }

    private fun preparedFile(): FirmwareFileResult.Valid {
        val source = ByteArray(131072) { (it * 13 + it / 256).toByte() }.apply {
            fill(0xff.toByte(), 255 * 256, 256 * 256)
            "1284".toByteArray().copyInto(this, size - 4)
        }
        val file = FirmwareImage().prepareForWrite(source, "firmware.bin") as FirmwareFileResult.Valid
        source.fill(0)
        return file
    }

    @Test fun writesEveryPreparedApplicationPageAndExitsOnlyAfterFinalAck() = runBlocking {
        val file = preparedFile()
        val bytes = file.preparedBytes()
        val progress = mutableListOf<Int>()
        var reply = ""
        var sent = 0
        val loader = BootLoader({ message ->
            val page = sent / 2
            assertEquals(page, progress.last())
            when {
                page == 504 -> {
                    assertEquals("!T", String(message))
                    reply = "<@"
                }
                sent % 2 == 0 -> assertEquals("!P%03X".format(page), String(message))
                else -> {
                    val expected = bytes.copyOfRange(page * 256, (page + 1) * 256)
                    assertEquals(expected.toHexString(HexFormat.UpperCase), String(message))
                    val checksum = expected.fold(0) { acc, byte -> acc xor (byte.toInt() and 255) }
                    reply = "<%02X".format(checksum)
                }
            }
            sent++
        }, { buffer, _ ->
            reply.toByteArray().copyInto(buffer)
            reply.length.also { reply = "" }
        })
        UsbFirmwareConnection.completeOperation(loader, BootLoaderStartMode.Software) {
            FirmwareFlashSession.writePages(it, file) { pages -> progress += pages }
        }
        assertEquals(1009, sent)
        assertEquals((0..504).toList(), progress)
    }

    @Test fun cancellationDuringFirstEraseOrAfterAckStopsBeforeNextCommand() = runBlocking {
        val file = preparedFile()
        for (cancelOnErase in listOf(true, false)) {
            val sent = mutableListOf<String>()
            val progress = mutableListOf<Int>()
            val job = launch {
                val loader = BootLoader({
                    sent += String(it)
                    if (cancelOnErase) cancel()
                }, { buffer, _ -> "<00".toByteArray().copyInto(buffer); 3 })
                UsbFirmwareConnection.completeOperation(loader, BootLoaderStartMode.Software) {
                    FirmwareFlashSession.writePages(it, file) { pages ->
                        progress += pages
                        if (pages == 1) cancel()
                    }
                }
            }
            job.join()
            assertTrue(job.isCancelled)
            assertEquals("!P000", sent.first())
            assertEquals(if (cancelOnErase) 1 else 2, sent.size)
            assertEquals(if (cancelOnErase) listOf(0) else listOf(0, 1), progress)
        }
    }

    @Test fun interruptionDistinguishesPreWriteErasePartialAndCompletedPages() {
        assertEquals(FlashState.WriteFailed(FirmwareFailure.Open), FirmwareFlashSession.interruptedWrite(FlashState.Opening))
        assertEquals(FlashState.WriteFailed(FirmwareFailure.Start), FirmwareFlashSession.interruptedWrite(FlashState.Starting))
        for (pages in listOf(0, 1, 503)) {
            assertEquals(FlashState.WriteFailed(FirmwareFailure.Operation, pages),
                FirmwareFlashSession.interruptedWrite(FlashState.Writing(pages)))
        }
        assertEquals(FlashState.Written, FirmwareFlashSession.interruptedWrite(FlashState.Writing(504)))
        assertEquals(FlashState.WriteFailed(FirmwareFailure.Exit, 504), FirmwareFlashSession.interruptedWrite(FlashState.Exiting))
    }

    @Test fun unsuccessfulExitIsReportedSeparatelyAndManualWriteNeverExits() = runBlocking {
        for (mode in BootLoaderStartMode.entries) {
            val sent = mutableListOf<String>()
            val loader = BootLoader({ sent += String(it) }, { buffer, _ ->
                val reply = if (sent.last() == "!T") "<?" else "<00"
                reply.toByteArray().copyInto(buffer)
                reply.length
            })
            val error = runCatching {
                UsbFirmwareConnection.completeOperation(loader, mode) { it.writePage(503, ByteArray(256)) }
            }.exceptionOrNull()
            assertEquals("!P1F7", sent.first())
            if (mode == BootLoaderStartMode.Manual) {
                assertNull(error)
                assertEquals(2, sent.size)
            } else {
                assertEquals(FirmwareFailure.Exit, (error as FirmwareConnectionException).stage)
                assertEquals(listOf("!T"), sent.drop(2))
            }
        }
    }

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
        val image = FirmwareFlashSession.readPages(loader) { if (it is FlashState.Reading) pages += it.pages }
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
