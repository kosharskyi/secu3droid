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
package org.secu3.android.domain.parameters

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.secu3.android.domain.firmware.FirmwareEditorSession
import org.secu3.android.domain.firmware.FirmwareEditorSession.Result
import org.secu3.android.domain.firmware.FirmwareFileStore
import org.secu3.android.domain.firmware.FirmwareImage
import org.secu3.android.models.packets.out.params.StarterParamPacket

class FirmwareParameterSourceTest {
    private val firmware = FirmwareImage()
    private val editor = FirmwareEditorSession(firmware, FirmwareFileStore(firmware))
    private val source = FirmwareParameterSource()
    private val control = StarterControl(source)

    private suspend fun load(scope: CoroutineScope, bytes: ByteArray = image()) {
        assertEquals(Result.Success, editor.openDump(bytes))
        assertTrue(source.open(editor))
        source.start(scope) { event ->
            if (event is ParameterSessionEvent.PageLoaded) {
                val result = event.result as ParameterReadResult.Packet
                control.receive(result.packet as StarterParamPacket)
            }
        }
        source.activatePage(ParameterPage.STARTER)
    }

    @Test fun offlineInjectionOptionsAndEveryStarterFieldUseManagerUnitsAndMasks() = runBlocking {
        val bytes = image().apply { this[112522 + 429] = 0xA4.toByte() }
        load(this, bytes)
        assertNull(source.ecu)
        assertTrue(source.currentCapabilities.fuelInjection)
        assertEquals(listOf(ParameterPage.STARTER), ParameterPage.entries.filter(source.currentCapabilities::supports))
        assertEquals(600, control.values.value!!.starterOff)
        assertTrue(control.editStarterOff(610))
        assertTrue(control.editSmapAbandon(700))
        assertTrue(control.editCrankToRunCold(1.25f))
        assertTrue(control.editCrankToRunHot(4.56f))
        assertTrue(control.editAfterstartPetrol(17))
        assertTrue(control.editAfterstartGas(18))
        assertTrue(control.editPrimeCold(.2f))
        assertTrue(control.editPrimeHot(6f))
        assertTrue(control.editPrimeDelay(2.5f))
        assertTrue(control.editFloodClearThreshold(75.5f))
        assertTrue(control.editStblCountdown(12))
        assertTrue(control.setAllowFloodClearStart(true))
        assertTrue(control.setLimitCrankingPw(true))
        val initial = checkNotNull(editor.state.value)
        assertFalse(initial.modified)
        assertArrayEquals(bytes, initial.image.originalBytes())

        source.pause()
        assertFalse(control.editStarterOff(620))
        source.closePageSession(preserveWrites = true)
        assertTrue(source.open(editor))
        source.activatePage(ParameterPage.STARTER)
        val values = checkNotNull(control.values.value)
        assertEquals(610, values.starterOff)
        assertEquals(16, values.afterstartPetrol)
        assertEquals(20, values.afterstartGas)
        assertEquals(.2016f, values.primeCold, .00001f)
        assertEquals(6f, values.primeHot, .00001f)
        assertEquals(4.56f, values.crankToRunHot, .00001f)
        assertEquals(75.5f, values.floodClearThreshold, .00001f)
        assertTrue(values.limitCrankingPw)
        assertTrue(values.allowFloodClearStart)
        assertEquals(Result.Success, source.apply())
        val expected = bytes.copyOf().apply {
            putWord(this, 0, 610)
            putWord(this, 2, 700)
            putWord(this, 248, 63)
            putWord(this, 250, 1875)
            this[112522 + 252] = 25
            putWord(this, 253, 125)
            this[112522 + 255] = 4
            putWord(this, 354, 4832)
            this[112522 + 396] = 5
            this[112522 + 428] = 12
            this[112522 + 429] = 0xa7.toByte()
            putWord(this, 436, 456)
        }
        val changed = checkNotNull(editor.state.value)
        assertTrue(changed.modified)
        assertArrayEquals(expected, changed.image.originalBytes())
        assertEquals(firmware.crc16(expected, 0, 129022), changed.image.details.calculatedCrc)
        assertFalse(control.editStarterOff(630))
        assertEquals(Result.UnsavedChanges, editor.close())
    }

    @Test fun disabledFieldsAndUnknownBytesSurviveEditingAndReversion() = runBlocking {
        val bytes = image().apply {
            this[112515] = 0
            fill(0xff.toByte(), 112526, 112522 + 568)
        }
        load(this, bytes)
        assertFalse(control.editPrimeCold(2f))
        assertFalse(control.editCrankToRunHot(4f))
        assertFalse(control.editAfterstartGas(24))
        assertFalse(control.setAllowFloodClearStart(false))
        assertFalse(control.setLimitCrankingPw(false))
        assertFalse(control.editStarterOff(6001))
        assertTrue(control.editStarterOff(610))
        assertEquals(Result.Success, source.apply())
        assertArrayEquals(bytes.copyOf().apply { putWord(this, 0, 610) }, editor.state.value!!.image.originalBytes())

        val revert = FirmwareParameterSource()
        assertTrue(revert.open(editor))
        revert.start(this) { event ->
            val params = ((event as ParameterSessionEvent.PageLoaded).result as ParameterReadResult.Packet).packet
            assertTrue(revert.write((params as StarterParamPacket).apply { starterOff = 600 }))
        }
        revert.activatePage(ParameterPage.STARTER)
        assertEquals(Result.Success, revert.apply())
        assertArrayEquals(bytes, editor.state.value!!.image.originalBytes())
        assertFalse(editor.state.value!!.modified)
    }

    @Test fun missingAndCopyOnlyDocumentsCannotCreateAParameterDraft() = runBlocking {
        assertFalse(source.open(editor))
        assertEquals(Result.NoImage, source.apply())
        for (bytes in listOf(image().apply { this[112519] = 0x49 }, image().apply { this[129020] = 0 })) {
            assertEquals(Result.Success, editor.openDump(bytes))
            assertFalse(source.open(editor))
        }
    }

    @Test fun transferReservationAllowsRetryButReplacedRevisionRejectsEvenPreviouslyAdmittedDraft() = runBlocking {
        load(this)
        val original = checkNotNull(editor.state.value)
        assertTrue(control.editStarterOff(610))
        val transfer = checkNotNull(editor.usbWrite(original))
        assertTrue(transfer.reserve())
        try {
            assertFalse(FirmwareParameterSource().open(editor))
            assertEquals(Result.Busy, source.apply())
            assertSame(original, editor.state.value)
        } finally {
            transfer.release()
        }
        assertEquals(Result.Success, source.apply())
        assertEquals(0x62.toByte(), editor.state.value!!.image.originalBytes()[112522])

        val stale = FirmwareParameterSource()
        val staleControl = StarterControl(stale)
        assertTrue(stale.open(editor))
        stale.start(this) { event ->
            staleControl.receive(((event as ParameterSessionEvent.PageLoaded).result as ParameterReadResult.Packet).packet as StarterParamPacket)
        }
        stale.activatePage(ParameterPage.STARTER)
        assertTrue(staleControl.editStarterOff(620))
        assertEquals(Result.Success, editor.editData(112524, byteArrayOf(77)))
        val replacement = checkNotNull(editor.state.value)
        assertFalse(staleControl.editStarterOff(630))
        assertEquals(Result.Invalid, stale.apply())
        assertSame(replacement, editor.state.value)
    }

    @Test fun staleAndOperationalPacketsCannotReplaceTheCurrentPage() = runBlocking {
        assertEquals(Result.Success, editor.openDump(image()))
        val initial = editor.state.value
        assertTrue(source.open(editor))
        var packet: StarterParamPacket? = null
        source.start(this) { event ->
            packet = ((event as ParameterSessionEvent.PageLoaded).result as ParameterReadResult.Packet).packet as StarterParamPacket
        }
        source.activatePage(ParameterPage.STARTER)
        val first = checkNotNull(packet)
        source.refreshPage(ParameterPage.STARTER)
        first.starterOff = 610
        assertFalse(source.write(first))
        val active = checkNotNull(packet)
        active.starterOff = 620
        assertFalse(source.write(active, ParameterWrite.Operational))
        assertEquals(Result.Success, source.apply())
        assertSame(initial, editor.state.value)
    }

    private fun putWord(bytes: ByteArray, offset: Int, value: Int) {
        bytes[112522 + offset] = value.toByte()
        bytes[112523 + offset] = (value ushr 8).toByte()
    }

    private fun image(): ByteArray = ByteArray(131072).apply {
        "SECU-3 Firmware, Copyright (C) 2007 A. Shabelnikov, http://secu-3.org".toByteArray().copyInto(this, 20)
        this[112509] = 0x45
        this[112510] = 0x70
        this[112511] = 0x03
        this[112512] = 2
        this[112515] = 0x10 // FUEL_INJECT
        this[112522] = 0x58
        this[112523] = 2
        this[112519] = 0x50
        this[112520] = 0x7a
        this[112521] = 0x03
        "ECU test".toByteArray(Charsets.US_ASCII).copyInto(this, 128967)
        this[129020] = 0x76
        this[129021] = 0x40
        fill(0xff.toByte(), fromIndex = 129024)
        "1284".toByteArray(Charsets.US_ASCII).copyInto(this, size - 4)
    }
}
