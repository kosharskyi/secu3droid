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
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import org.junit.Assert.*
import org.junit.Test
import org.secu3.android.connection.BootLoaderStartMode
import org.secu3.android.connection.FirmwareConnectionException
import org.secu3.android.connection.FirmwareFailure
import org.secu3.android.connection.UsbFirmwareConnection
import java.io.IOException

class FirmwareTransferSessionTest {
    private val firmware = FirmwareImage()

    @Test fun onlyTransfersAndTheirResultsRestoreToolsOnNewTasks() {
        for (state in listOf(FirmwareTransferState.Idle, FirmwareTransferState.ReadingInfo, FirmwareTransferState.InfoFailed(FirmwareFailure.Signature))) {
            assertFalse(state.restoreTools)
        }
        for (state in listOf(
            FirmwareTransferState.Opening, FirmwareTransferState.Starting, FirmwareTransferState.ReadingCalibrations(0, 69),
            FirmwareTransferState.PreparingCalibrations, FirmwareTransferState.Writing(1), FirmwareTransferState.Exiting(FirmwareMemory.Flash),
            FirmwareTransferState.Reading(1), FirmwareTransferState.ReadIntoEditor, FirmwareTransferState.InvalidEditorImage,
            FirmwareTransferState.ServiceFailed, FirmwareTransferState.ReadFailed(FirmwareMemory.Flash, FirmwareFailure.Start),
            FirmwareTransferState.WritingEeprom(), FirmwareTransferState.Written(FirmwareMemory.Eeprom),
            FirmwareTransferState.Exiting(FirmwareMemory.Eeprom), *FirmwareTransferState.EepromWriteFailed.entries.toTypedArray(),
            FirmwareTransferState.ReadingEeprom(), FirmwareTransferState.ReadFailed(FirmwareMemory.Eeprom, FirmwareFailure.Operation),
            FirmwareTransferState.SaveFailed(FirmwareMemory.Eeprom), FirmwareTransferState.Saved(FirmwareMemory.Eeprom),
            FirmwareTransferState.Written(FirmwareMemory.Flash), FirmwareTransferState.CalibrationFailed, FirmwareTransferState.WriteFailed(FirmwareFailure.Operation, 2),
        )) assertTrue(state.restoreTools)
    }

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
                    FirmwareTransferSession.writeMemory(it, file, firmware, false) { state -> progress += (state as FirmwareTransferState.Writing).pages }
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
                    FirmwareTransferSession.writeMemory(it, file, firmware, false) { state -> progress += (state as FirmwareTransferState.Writing).pages }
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
                FirmwareTransferSession.writeMemory(it, preparedFile(), firmware, false) { state -> progress += (state as FirmwareTransferState.Writing).pages }
            }
        }.exceptionOrNull() as FirmwareConnectionException
        assertEquals(FirmwareFailure.Operation, error.stage)
        assertEquals(listOf(0), progress)
        assertEquals(listOf("!P000"), commands)
    }

    private fun preparedFile(): FirmwareFileResult.Valid {
        val source = ByteArray(131072) { (it * 13 + it / 256).toByte() }.apply {
            fill(0xff.toByte(), 255 * 256, 256 * 256)
            this[129020] = 0x76
            this[129021] = 0x40
            "1284".toByteArray().copyInto(this, size - 4)
        }
        val template = editorImage()
        // The first two pages retain the zero XOR expected by the loader replies.
        template.copyInto(source, 512, 20, 100)
        template.copyInto(source, 112509, 112509, 112522)
        val prepared = firmware.prepareEditorSave(checkNotNull(firmware.inspectForEditor(source, "firmware.bin")))
        val file = FirmwareFileResult.Flash(prepared.details, prepared.originalBytes())
        source.fill(0)
        return file
    }

    private fun calibrationLoader(ecu: ByteArray, commands: MutableList<String>, failFirst: Boolean = false): BootLoader {
        var reply = ""
        return BootLoader({ message ->
            val text = String(message)
            if (text.startsWith("!")) commands += text
            reply = when {
                text.startsWith("!R") && failFirst -> "?"
                text.startsWith("!R") -> {
                    val offset = text.substring(2).toInt(16) * 256
                    val data = ecu.copyOfRange(offset, offset + 256)
                    val xor = data.fold(0) { sum, byte -> sum xor (byte.toInt() and 255) }
                    "<" + data.toHexString(HexFormat.UpperCase) + "%02X".format(xor)
                }
                text.startsWith("!P") -> ""
                text == "!T" -> "<@"
                else -> {
                    val offset = commands.last().substring(2).toInt(16) * 256
                    val data = text.hexToByteArray()
                    data.copyInto(ecu, offset)
                    "<%02X".format(data.fold(0) { sum, byte -> sum xor (byte.toInt() and 255) })
                }
            }
        }, { buffer, _ ->
            reply.toByteArray().copyInto(buffer)
            reply.length.also { reply = "" }
        })
    }

    private fun editorImage() = ByteArray(131072).apply {
        "SECU-3 Firmware, Copyright (C) 2007 A. Shabelnikov, http://secu-3.org".toByteArray().copyInto(this, 20)
        byteArrayOf(0x40, 0x70, 3, 2).copyInto(this, 112509)
        byteArrayOf(0x50, 0x7a, 3).copyInto(this, 112519)
        byteArrayOf(0x76, 0x40, 0x34, 0x12).copyInto(this, 129020)
        fill(0x61, 129024, size - 4)
        "1284".toByteArray().copyInto(this, size - 4)
    }

    @Test fun readsTheWholeEditorImageAndOnlyAcceptsACompleteValidResult() = runBlocking {
        val editor = FirmwareEditorSession(firmware, FirmwareFileStore(firmware))
        val request = checkNotNull(editor.usbRead(null))
        assertTrue(request.reserve())
        val ecu = editorImage()
        val commands = mutableListOf<String>()
        val dump = UsbFirmwareConnection.completeOperation(calibrationLoader(ecu, commands), BootLoaderStartMode.Software) {
            FirmwareTransferSession.readMemory(it, FirmwareMemory.Flash) {}
        }
        assertEquals((0..511).map { "!R%03X".format(it) } + "!T", commands)
        assertEquals(FirmwareEditorSession.Result.Success, request.acceptRead(dump.bytes))
        request.release()
        val loaded = checkNotNull(editor.state.value)
        assertArrayEquals(ecu, loaded.image.originalBytes())
        assertFalse(loaded.modified)
        assertFalse(loaded.image.details.crcVerified)
        assertNull(loaded.uri)
        assertTrue(loaded.image.details.name.matches(Regex("FW[0-9]{6}-[0-9]{8}[.]bin")))
        editor.editData(112522, byteArrayOf(1))
        val dirty = checkNotNull(editor.state.value)
        assertNull(editor.usbRead(dirty))
        assertNull(editor.usbRead(dirty, loaded))
        val replace = checkNotNull(editor.usbRead(dirty, dirty))
        assertTrue(replace.reserve())
        assertEquals(FirmwareEditorSession.Result.Busy, editor.close(dirty))
        assertEquals(FirmwareEditorSession.Result.Invalid, replace.acceptRead(ecu.copyOf(129024)))
        assertEquals(FirmwareEditorSession.Result.Invalid, replace.acceptRead(ByteArray(ecu.size)))
        replace.release()
        assertSame(dirty, editor.state.value)
        val stale = checkNotNull(editor.usbWrite(dirty))
        editor.editData(112522, byteArrayOf(0))
        assertFalse(editor.state.value!!.modified)
        assertFalse(replace.reserve())
        assertFalse(stale.reserve())
        assertNull(editor.usbWrite(dirty))
        val current = editor.state.value!!
        val read = checkNotNull(editor.usbRead(current, current))
        assertTrue(read.reserve())
        val warning = read.acceptRead(ecu.apply { this[112519] = 0x49 }) as FirmwareEditorSession.Result.Incompatible
        read.release()
        assertNull(warning.uri)
        assertFalse(warning.image.details.editable)
        assertSame(current, editor.state.value)
    }

    @Test fun editorWritesASeparateNormalizedCopyWithOrWithoutEcuCalibrations() = runBlocking {
        val editor = FirmwareEditorSession(firmware, FirmwareFileStore(firmware))
        editor.openDump(editorImage())
        editor.editData(112522, byteArrayOf(37))
        val dirty = checkNotNull(editor.state.value)
        val original = dirty.image.originalBytes()
        for (preserve in listOf(false, true)) {
            val ecu = editorImage().apply {
                this[112522] = 93
                fill(72, 129024)
            }
            val expected = original.copyOf().apply {
                fill(127, 112456, 112505)
                if (preserve) this[112522] = 93
                firmware.updateCrc(this)
                fill(72, 129024)
            }
            val request = checkNotNull(editor.usbWrite(dirty))
            assertTrue(request.reserve())
            assertEquals(FirmwareEditorSession.Result.Busy, editor.editData(112522, byteArrayOf(15)))
            assertEquals(FirmwareEditorSession.Result.Busy, editor.openDump(ecu, dirty))
            val commands = mutableListOf<String>()
            val prepared = request.prepareWrite()
            assertTrue(prepared.details.crcVerified)
            UsbFirmwareConnection.completeOperation(calibrationLoader(ecu, commands), BootLoaderStartMode.Manual) {
                FirmwareTransferSession.writeMemory(it, prepared, firmware, preserve) {}
            }
            request.release()
            assertEquals(if (preserve) 69 else 0, commands.count { it.startsWith("!R") })
            assertEquals(504, commands.count { it.startsWith("!P") })
            assertEquals("!P1F7", commands.last())
            assertArrayEquals(expected, ecu)
            assertSame(dirty, editor.state.value)
            assertTrue(dirty.modified)
            assertArrayEquals(original, dirty.image.originalBytes())
        }
        editor.editData(112522, byteArrayOf(0))
        assertFalse(editor.state.value!!.modified)
    }

    @Test fun writesIoInfoForFinalPlugsOnlyWhenCompatibleAssignmentsAreTransferred() = runBlocking {
        val editor = FirmwareEditorSession(firmware, FirmwareFileStore(firmware))
        val image = editorImage()
        checkNotNull(javaClass.getResourceAsStream("/firmware/secu-3i-inj-tpic-20260818.cddata")).use {
            it.readBytes().copyInto(image, 111632)
        }
        editor.openDump(image)
        val initial = checkNotNull(editor.state.value)
        assertEquals(FirmwareEditorSession.Result.Success, editor.selectIo(initial, 24, 72)) // ADD_I1 → LAMBDA
        assertEquals(FirmwareEditorSession.Result.Success, editor.setIoInverted(editor.state.value!!, 24, true))
        val dirty = checkNotNull(editor.state.value)
        val original = dirty.image.originalBytes()

        fun ByteArray.word(offset: Int, value: Int) {
            this[offset] = value.toByte()
            this[offset + 1] = (value ushr 8).toByte()
        }
        fun ByteArray.plug(id: Int, init: Int, data: Int) {
            word(112024 + id * 2, init)
            word(112240 + id * 2, data)
        }

        // Old code uses different callback addresses and LAMBDA on inverted ADD_I2.
        val old = editorImage().apply {
            word(112505, 0x4000)
            word(112507, 0x4001)
            word(111632 + 24 * 2, 0x4010)
            word(111632 + (49 + 25) * 2, 0x4020)
            plug(24, 0x4010, 0x4011)
            plug(72, 0x4020, 0x4021)
            plug(25, 0x4000, 0x4001) // input stub
            plug(0, 0x4000, 0x4000) // output stub
            plug(1, 0x7777, 0x7778) // unknown and absent plugs retain both file words
            plug(2, 0, 0x4001)
            this[112522] = 93
            this[129019] = 17
        }
        for ((preserve, compatible) in listOf(false to true, true to true, true to false)) {
            val ecu = old.copyOf()
            if (!compatible) ecu.word(112520, 888)
            val expected = original.copyOf().apply {
                this[112456 + 24] = (72 or 0x80).toByte()
                if (preserve) ecu.copyInto(this, 112522, 112522, 129022)
                if (preserve && compatible) {
                    this[112456] = 127 // output stub leaves slot 0 free
                    this[112456 + 24] = 24 // ADD_I1 returns to normal
                    this[112456 + 25] = (72 or 0x80).toByte() // LAMBDA moves to inverted ADD_I2
                    plug(24, 0x8589, 0x8591)
                    plug(72, 0x85c6, 0x85d9)
                    plug(25, 0x8207, 0x8204)
                    plug(0, 0x8207, 0x8207)
                }
                firmware.updateCrc(this)
            }
            val request = checkNotNull(editor.usbWrite(dirty))
            assertTrue(request.reserve())
            val prepared = request.prepareWrite()
            val commands = mutableListOf<String>()
            UsbFirmwareConnection.completeOperation(calibrationLoader(ecu, commands), BootLoaderStartMode.Software) {
                FirmwareTransferSession.writeMemory(it, prepared, firmware, preserve) {}
            }
            request.release()
            assertEquals(if (preserve) 69 else 0, commands.indexOf("!P000"))
            assertEquals(504, commands.count { it.startsWith("!P") })
            assertEquals("!T", commands.last())
            assertArrayEquals("preserve=$preserve, compatible=$compatible", expected, ecu)
            assertSame(dirty, editor.state.value)
            assertTrue(dirty.modified)
            assertArrayEquals(original, dirty.image.originalBytes())
        }
    }

    @Test fun preservesCalibrationsInOneManualSessionWithoutChangingSelection() = runBlocking {
        val file = preparedFile()
        val original = file.preparedBytes()
        val ecu = original.copyOf().apply {
            fill(0, 0, 112522)
            fill(42, 112522, 129020)
            fill(55, 129024)
        }
        val expected = original.copyOf()
        ecu.copyInto(expected, 112522, 112522)
        firmware.updateCrc(expected)
        val commands = mutableListOf<String>()
        val progress = mutableListOf<FirmwareTransferState.WriteInProgress>()
        UsbFirmwareConnection.completeOperation(calibrationLoader(ecu, commands), BootLoaderStartMode.Manual) {
            FirmwareTransferSession.writeMemory(it, file, firmware, true) { state -> progress += state }
        }
        assertEquals((435..503).map { "!R%03X".format(it) } + (0..503).map { "!P%03X".format(it) }, commands)
        assertEquals((0..69).map { FirmwareTransferState.ReadingCalibrations(it, 69) }, progress.filterIsInstance<FirmwareTransferState.ReadingCalibrations>())
        assertEquals((0..504).map { FirmwareTransferState.Writing(it) }, progress.filterIsInstance<FirmwareTransferState.Writing>())
        assertArrayEquals(expected, ecu)
        assertArrayEquals(original, file.preparedBytes())
    }

    @Test fun failedCalibrationReadOrMergeNeverErasesOrExits() = runBlocking {
        val file = preparedFile()
        for (failFirst in listOf(true, false)) {
            val commands = mutableListOf<String>()
            val loader = calibrationLoader(ByteArray(131072), commands, failFirst)
            var state: FirmwareTransferState = FirmwareTransferState.Starting
            val error = runCatching {
                UsbFirmwareConnection.completeOperation(loader, BootLoaderStartMode.Software) {
                    FirmwareTransferSession.writeMemory(it, file, firmware, true) { next -> state = next }
                }
            }.exceptionOrNull() as FirmwareConnectionException
            assertEquals(FirmwareFailure.Operation, error.stage)
            assertEquals(if (failFirst) 1 else 69, commands.size)
            assertTrue(commands.all { it.startsWith("!R") })
            assertEquals(FirmwareTransferState.CalibrationFailed, FirmwareTransferSession.interruptedWrite(state))
        }
    }

    @Test fun cancellationBetweenReadAndWriteLeavesTheLoaderRunning() = runBlocking {
        val file = preparedFile()
        val commands = mutableListOf<String>()
        val loader = calibrationLoader(file.preparedBytes(), commands)
        val job = launch {
            UsbFirmwareConnection.completeOperation(loader, BootLoaderStartMode.Software) {
                FirmwareTransferSession.writeMemory(it, file, firmware, true) { state ->
                    if (state == FirmwareTransferState.PreparingCalibrations && commands.size == 69) cancel()
                }
            }
        }
        job.join()
        assertTrue(job.isCancelled)
        assertEquals(69, commands.size)
        assertEquals("!R1F7", commands.last())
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
            FirmwareTransferSession.writeMemory(it, file, firmware, false) { state -> progress += (state as FirmwareTransferState.Writing).pages }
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
                    FirmwareTransferSession.writeMemory(it, file, firmware, false) { state ->
                        val pages = (state as FirmwareTransferState.Writing).pages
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
        assertEquals(FirmwareTransferState.WriteFailed(FirmwareFailure.Open), FirmwareTransferSession.interruptedWrite(FirmwareTransferState.Opening))
        assertEquals(FirmwareTransferState.WriteFailed(FirmwareFailure.Start), FirmwareTransferSession.interruptedWrite(FirmwareTransferState.Starting))
        for (pages in listOf(0, 1, 503)) {
            assertEquals(FirmwareTransferState.WriteFailed(FirmwareFailure.Operation, pages),
                FirmwareTransferSession.interruptedWrite(FirmwareTransferState.Writing(pages)))
        }
        assertEquals(FirmwareTransferState.Written(FirmwareMemory.Flash), FirmwareTransferSession.interruptedWrite(FirmwareTransferState.Writing(504)))
        assertEquals(FirmwareTransferState.WriteFailed(FirmwareFailure.Exit, 504), FirmwareTransferSession.interruptedWrite(FirmwareTransferState.Exiting(FirmwareMemory.Flash)))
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
        val image = FirmwareTransferSession.readPages(loader) { pages += it }
        assertEquals(131072, image.size)
        assertEquals((1..512).toList(), pages)
        assertEquals("!R000", commands.first())
        assertEquals("!R1FF", commands[511])
        assertEquals("!R1FF", commands.last())
        for (page in 0 until 512) for (i in 0 until 256) assertEquals((i xor page).toByte(), image[page * 256 + i])
    }

    @Test fun eepromReadUsesBothProtocolsAndReturnsOnlyVerifiedDumps() = runBlocking {
        val image = ByteArray(4096) { (it * 13 + it / 32).toByte() }
        fun reply(bytes: ByteArray): ByteArray {
            val xor = bytes.fold(0) { sum, value -> sum xor (value.toInt() and 255) }
            return ("<" + bytes.toHexString(HexFormat.UpperCase) + "%02X".format(xor)).toByteArray()
        }
        for (classic in listOf(true, false)) {
            val commands = mutableListOf<String>()
            val progress = mutableListOf<FirmwareTransferState.Active>()
            var now = 0L
            var response = byteArrayOf()
            val loader = BootLoader({ bytes ->
                val command = String(bytes)
                commands += command
                response = when {
                    command == "!T" -> "<@".toByteArray()
                    classic && command == "!Y00" -> "<?".toByteArray()
                    classic && command == "!J" -> reply(image)
                    command.startsWith("!Y") -> {
                        val start = command.substring(2).toInt(16) * 32
                        reply(image.copyOfRange(start, start + 32))
                    }
                    else -> error(command)
                }
            }, { buffer, timeout ->
                val count = minOf(buffer.size, response.size)
                if (count == 0) now += timeout
                response.copyInto(buffer, 0, 0, count)
                response = response.copyOfRange(count, response.size)
                count
            }, nanoTime = { now * 1_000_000 }, pause = { now += it })
            val mode = if (classic) BootLoaderStartMode.Manual else BootLoaderStartMode.Software
            val dump = UsbFirmwareConnection.completeOperation(loader, mode) {
                FirmwareTransferSession.readMemory(it, FirmwareMemory.Eeprom, progress::add)
            }
            assertEquals(FirmwareMemory.Eeprom, dump.memory)
            assertArrayEquals(image, dump.bytes)
            if (classic) {
                assertEquals(listOf("!Y00", "!J"), commands)
                assertEquals(FirmwareTransferState.ReadingEeprom(BootLoader.EepromProgress.Classic(4096, false)), progress[32])
                assertEquals(FirmwareTransferState.ReadingEeprom(BootLoader.EepromProgress.Classic(4096, true)), progress.last())
            } else {
                assertEquals((0..127).map { "!Y%02X".format(it) } + "!T", commands)
                assertEquals((1..128).map { FirmwareTransferState.ReadingEeprom(BootLoader.EepromProgress.Blocks(it)) }, progress)
            }
        }
    }

    @Test fun partialEepromOrMissingSoftwareExitProducesNoDump() = runBlocking {
        for (failOn in listOf("!Y01", "!T")) {
            val commands = mutableListOf<String>()
            var now = 0L
            var reply = ""
            val loader = BootLoader({
                commands += String(it)
                reply = if (commands.last() == failOn) "?" else "<" + "FF".repeat(32) + "00"
            }, { buffer, timeout ->
                if (reply.isEmpty()) now += timeout
                reply.toByteArray().copyInto(buffer)
                reply.length.also { reply = "" }
            }, nanoTime = { now * 1_000_000 }, pause = { now += it })
            val error = runCatching {
                UsbFirmwareConnection.completeOperation(loader, BootLoaderStartMode.Software) {
                    FirmwareTransferSession.readMemory(it, FirmwareMemory.Eeprom) {}
                }
            }.exceptionOrNull() as FirmwareConnectionException
            assertEquals(if (failOn == "!T") FirmwareFailure.Exit else FirmwareFailure.Operation, error.stage)
            assertEquals(failOn, commands.last())
        }
    }

    @Test fun directEepromWriteSendsSelectedBytesAndTracksBothProtocols() = runBlocking {
        val bytes = ByteArray(4096) { (it * 17 + it / 32).toByte() }.apply {
            fill(0xff.toByte(), 32, 64)
            this[lastIndex] = 0x3d
        }
        val file = FirmwareFileResult.Eeprom("raw.hex", bytes)
        fun xor(data: ByteArray) = "%02X".format(data.fold(0) { sum, value -> sum xor (value.toInt() and 255) })
        for (classic in listOf(true, false)) {
            val commands = mutableListOf<String>()
            val payload = StringBuilder()
            val progress = mutableListOf<FirmwareTransferState.WriteInProgress>()
            var now = 0L
            var response = ""
            val loader = BootLoader({ data ->
                val message = String(data)
                if (message.startsWith("!")) commands += message
                response = when {
                    message == "!Y00" -> if (classic) "<?" else "<" + "00".repeat(33)
                    message == "!T" -> "<@"
                    message.startsWith("!Z") || message == "!W" -> ""
                    else -> {
                        payload.append(message)
                        when {
                            !classic -> "<" + xor(message.hexToByteArray())
                            payload.length == 8192 -> "<" + xor(bytes)
                            else -> ""
                        }
                    }
                }
            }, { buffer, timeout ->
                if (response.isEmpty()) now += timeout
                response.toByteArray().copyInto(buffer)
                response.length.also { response = "" }
            }, nanoTime = { now * 1_000_000 }, pause = { now += it })
            val mode = if (classic) BootLoaderStartMode.Manual else BootLoaderStartMode.Software
            UsbFirmwareConnection.completeOperation(loader, mode) {
                FirmwareTransferSession.writeMemory(it, file, firmware, false, progress::add)
            }
            assertArrayEquals(bytes, payload.toString().hexToByteArray())
            assertArrayEquals(bytes, file.preparedBytes())
            assertEquals(FirmwareTransferState.WritingEeprom(), progress.first())
            if (classic) {
                assertEquals(listOf("!Y00", "!W"), commands)
                assertEquals(FirmwareTransferState.WritingEeprom(BootLoader.EepromProgress.Classic(4096, false)), progress[65])
                assertEquals(FirmwareTransferState.WritingEeprom(BootLoader.EepromProgress.Classic(4096, true)), progress.last())
            } else {
                assertEquals(listOf("!Y00") + (0..127).map { "!Z%02X".format(it) } + "!T", commands)
                assertEquals((0..128).map { FirmwareTransferState.WritingEeprom(BootLoader.EepromProgress.Blocks(it)) }, progress.drop(1))
            }
            assertEquals(FirmwareTransferState.Written(FirmwareMemory.Eeprom), FirmwareTransferSession.interruptedWrite(progress.last()))
        }
    }

    @Test fun eepromFaultsDistinguishProbeFromFirstBlockClassicAndExit() = runBlocking {
        val file = FirmwareFileResult.Eeprom("blank.bin", ByteArray(4096))
        for ((on, failure) in listOf(
            "!Y00" to FirmwareTransferState.EepromWriteFailed.Probe,
            "!Z00" to FirmwareTransferState.EepromWriteFailed.Blocks,
            "!W" to FirmwareTransferState.EepromWriteFailed.Classic,
            "!T" to FirmwareTransferState.EepromWriteFailed.Exit,
        )) {
            val commands = mutableListOf<String>()
            var stage: FirmwareTransferState.WriteInProgress = FirmwareTransferState.Starting
            var response = ""
            var now = 0L
            val loader = BootLoader({
                val command = String(it)
                if (command.startsWith("!")) commands += command
                if (command == on) throw IOException("detached")
                response = when {
                    command == "!Y00" -> if (on == "!W") "<?" else "<" + "00".repeat(33)
                    command.startsWith("!Z") -> ""
                    else -> "<00"
                }
            }, { buffer, timeout ->
                if (response.isEmpty()) now += timeout
                response.toByteArray().copyInto(buffer)
                response.length.also { response = "" }
            }, nanoTime = { now * 1_000_000 }, pause = { now += it })
            val error = runCatching {
                UsbFirmwareConnection.completeOperation(loader, BootLoaderStartMode.Software) {
                    FirmwareTransferSession.writeMemory(it, file, firmware, false) { event -> stage = event }
                    stage = FirmwareTransferState.Exiting(FirmwareMemory.Eeprom)
                }
            }.exceptionOrNull() as FirmwareConnectionException
            assertEquals(if (on == "!T") FirmwareFailure.Exit else FirmwareFailure.Operation, error.stage)
            assertEquals(failure, FirmwareTransferSession.interruptedWrite(stage))
            assertEquals(on, commands.last())
        }
        assertEquals(FirmwareTransferState.EepromWriteFailed.Classic, FirmwareTransferSession.interruptedWrite(
            FirmwareTransferState.WritingEeprom(BootLoader.EepromProgress.Classic(4096, false)),
        ))
        val idle = BootLoader({ error("write must be rejected") }, { _, _ -> error("read") })
        assertTrue(runCatching { FirmwareTransferSession.writeMemory(idle, file, firmware, true) {} }.exceptionOrNull() is IllegalArgumentException)
    }

    @Test fun failedReadNeverExitsBootloader() = runBlocking {
        val commands = mutableListOf<String>()
        val loader = BootLoader({ commands += String(it) }, { buffer, _ ->
            buffer[0] = '?'.code.toByte()
            1
        })
        assertTrue(runCatching { FirmwareTransferSession.readPages(loader) {} }.exceptionOrNull() is IOException)
        assertEquals(listOf("!R000"), commands)
    }
}
