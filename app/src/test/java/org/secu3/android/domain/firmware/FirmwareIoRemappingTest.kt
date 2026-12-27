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

import java.nio.ByteBuffer
import java.nio.ByteOrder
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.secu3.android.domain.firmware.FirmwareIoRemapping.Pointers
import org.secu3.android.domain.firmware.FirmwareIoRemapping.Slot

class FirmwareIoRemappingTest {
    private val firmware = FirmwareImage()

    // Unmodified cd_data_t from the official HEX files, embedded in otherwise synthetic FLASH.
    private fun flash(secu3T: Boolean): ByteArray {
        val name = if (secu3T) "secu-3t-rev9-20260331" else "secu-3i-inj-tpic-20260818"
        val data = checkNotNull(javaClass.getResourceAsStream("/firmware/$name.cddata")).use { it.readBytes() }
        assertEquals(890, data.size)
        return ByteArray(131072).apply {
            "SECU-3 Firmware, Copyright (C) 2007 A. Shabelnikov, http://secu-3.org".toByteArray().copyInto(this)
            data.copyInto(this, 111632)
            this[129020] = 0x76
            this[129021] = 0x40
            "1284".toByteArray().copyInto(this, size - 4)
        }
    }

    @Test fun secu3TUsesOwnPlugsIncludingZeroAndIgnoresReservedIoInfo() {
        val bytes = flash(secu3T = true)
        val source = checkNotNull(firmware.inspectForEditor(bytes, "rev9.bin"))
        val io = FirmwareIoRemapping(source, firmware)
        assertTrue(io.isSecu3T)
        assertEquals(0x45, io.version)
        assertEquals(List(21) { Slot(it, it, false) }, io.slots)
        assertTrue(io.slots.all { it.isDefault })
        assertEquals(Pointers(0x55d9, 0x55f5), io.slotPointers(0))
        assertEquals(Pointers(0x55e0, 0x55fb), io.slotPointers(0, inverted = true))
        assertEquals(Pointers(0, 0), io.slotPointers(21))
        assertEquals(Pointers(0, 0), io.plugs[48])
        assertEquals(Pointers(0x55d8, 0x55d8), io.plugs[49])
        assertEquals(Pointers(io.outputStub, io.inputStub), io.plugs[92])
        assertTrue(io.unknownPlugIds.isEmpty())
        assertArrayEquals(bytes, source.originalBytes())
    }

    @Test fun secu3iKeepsUnsignedPointersAndHiddenGpa5ButShowsOnlyManagerSlots() {
        val bytes = flash(secu3T = false)
        val source = checkNotNull(firmware.inspectForEditor(firmware.encodeHex(bytes), "injection.hex"))
        val io = FirmwareIoRemapping(source, firmware)
        assertFalse(io.isSecu3T)
        assertEquals(0x45, io.version)
        assertEquals(41, io.slots.size)
        for (slot in io.slots) {
            val plug = when (slot.id) {
                11 -> 52 // BL -> SM_DIR
                12 -> 53 // DE -> SM_STP
                else -> slot.id
            }
            assertEquals(Slot(slot.id, plug, false), slot)
            assertEquals(io.slotPointers(slot.id), io.plugs[plug])
        }
        assertFalse(io.slots[11].isDefault)
        assertEquals(Pointers(0x8326, 0x8334), io.plugs[52])
        assertEquals(Pointers(0x8207, 0x8207), io.plugs[11])
        assertEquals(Pointers(0x8725, 0x8733), io.plugs[41])
        assertEquals(io.slotPointers(41), io.plugs[41])
        assertEquals(Pointers(0x8207, 0x8204), io.plugs[107])
        assertTrue(io.unknownPlugIds.isEmpty())
        assertArrayEquals(bytes, source.originalBytes())
    }

    @Test fun initDeterminesInversionEvenWithStaleDataAndIoInfo() {
        val bytes = flash(secu3T = false)
        val words = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        words.putShort(112024 + 52 * 2, 0x832d.toShort()) // inverted BL, leave DATA normal
        words.putShort(112024 + 53 * 2, 0x8207.toShort()) // DE free, io_info still reports SM_STP
        bytes[112509] = 0x44
        val source = checkNotNull(firmware.inspectForEditor(bytes))
        val io = FirmwareIoRemapping(source, firmware)
        assertEquals(0x44, io.version)
        assertEquals(Slot(11, 52, true), io.slots[11])
        assertEquals(Pointers(0x832d, 0x833a), io.slotPointers(11, inverted = true))
        assertEquals(Pointers(0x832d, 0x8334), io.plugs[52])
        assertEquals(Slot(12, null, false), io.slots[12])
        assertFalse(io.slots[12].isDefault)
        assertArrayEquals(bytes, source.originalBytes())
    }

    @Test fun unknownInitAndInactiveTailArePreservedWithoutInventingAssignments() {
        val bytes = flash(secu3T = true)
        val words = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        words.putShort(112024, 0xfab1.toShort())
        words.putShort(112024 + 93 * 2, 0x55d9) // outside the SECU-3T controller's plug range
        val source = checkNotNull(firmware.inspectForEditor(bytes))
        val io = FirmwareIoRemapping(source, firmware)
        assertEquals(listOf(0), io.unknownPlugIds)
        assertEquals(Pointers(0xfab1, 0x55f5), io.plugs[0])
        assertEquals(Slot(0, null, false), io.slots[0])
        assertEquals(0x55d9, io.plugs[93].init)
        assertArrayEquals(bytes, source.originalBytes())
    }

    @Test fun zeroAndStubSlotAddressesNeverTurnUnusedPlugsIntoAssignments() {
        val bytes = flash(secu3T = true)
        val words = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        words.putShort(111632, 0)
        words.putShort(111730, 0x55d8)
        words.putShort(112024, 0)
        val source = checkNotNull(firmware.inspectForEditor(bytes))
        val io = FirmwareIoRemapping(source, firmware)
        assertEquals(Slot(0, null, false), io.slots[0])
        assertTrue(io.unknownPlugIds.isEmpty())
        assertThrows(IllegalArgumentException::class.java) { io.slotPointers(49) }
        assertThrows(IllegalArgumentException::class.java) { io.slotPointers(-1, inverted = true) }
        assertArrayEquals(bytes, source.originalBytes())
    }

    @Test fun managerViewAndSavedInfoUseDifferentMatchesBeforeConflictRepair() {
        val bytes = flash(secu3T = true)
        val words = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        words.putShort(112024 + 49 * 2, 0x55e0)
        words.putShort(112240 + 49 * 2, 0x55fb)
        bytes[112456] = 127
        val source = checkNotNull(firmware.inspectForEditor(bytes))
        assertEquals(Slot(0, 49, true), FirmwareIoRemapping(source, firmware).slots[0])
        assertEquals(0, firmware.prepareEditorSave(source).originalBytes()[112456].toInt())
        assertArrayEquals(bytes, source.originalBytes())
    }

    @Test fun copyOnlyImagesCannotExposeIoAndInspectionOwnsItsBytes() {
        val bytes = flash(secu3T = true)
        val source = checkNotNull(firmware.inspectForEditor(bytes))
        source.copyIoRemapping().fill(0)
        assertArrayEquals(bytes, source.originalBytes())
        bytes[112510] = 0
        val incompatible = checkNotNull(firmware.inspectForEditor(bytes))
        assertFalse(incompatible.details.editable)
        assertThrows(IllegalStateException::class.java) { FirmwareIoRemapping(incompatible, firmware) }
    }
}
