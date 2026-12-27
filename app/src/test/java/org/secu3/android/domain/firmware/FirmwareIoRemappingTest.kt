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
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.secu3.android.domain.firmware.FirmwareEditorSession.Result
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

    private fun catalog(bytes: ByteArray): FirmwareIoCatalog {
        val source = checkNotNull(firmware.inspectForEditor(bytes))
        val catalog = decode(source).catalog
        assertArrayEquals(bytes, source.originalBytes())
        return catalog
    }

    @Test fun allIo45ChoicesMatchManagerOrderLabelsAndPlugIds() {
        for (secu3T in listOf(true, false)) {
            val bytes = flash(secu3T)
            bytes[112512] = 0x22 // ATmega1284 + TPIC8101
            bytes[112515] = 1 // HALL_SYNC
            val pins = catalog(bytes).pins
            val platform = if (secu3T) "secu-3t" else "secu-3i"
            val expected = checkNotNull(javaClass.getResourceAsStream("/firmware/$platform-io45.golden"))
                .bufferedReader().use { it.readLines() }
            assertEquals(expected.size, pins.size)
            for ((id, pin) in pins.withIndex()) {
                assertEquals(id, pin.slot.id)
                assertTrue(pin.enabled)
                assertEquals(id, pin.choices.last().plugId)
                assertEquals(pin.choices.size, pin.choices.distinctBy { it.plugId }.size)
                assertTrue(pin.choices.any { it.plugId == pin.slot.plugId })
                val choices = pin.choices.joinToString(" ") { "${it.plugId}=${it.label ?: "NONE"}" }
                assertEquals("$platform slot $id", expected[id], "${pin.name} $choices")
            }
        }
    }

    @Test fun ckpsRequiresEitherSyncOptionOnlyOnPsAndRefS() {
        for (secu3T in listOf(true, false)) {
            val bytes = flash(secu3T)
            for (flags in listOf(0, 1, 128, 129)) {
                bytes[112515] = flags.toByte()
                val pins = catalog(bytes).pins
                val ckps = pins.single { it.name == "CKPS" }
                assertTrue(ckps.enabled)
                assertEquals(1, ckps.choices.size)
                val targets = pins.filter { pin -> pin.choices.any { it.label == "CKPS" } }
                assertEquals(if (flags == 0) emptyList() else listOf("PS", "REF_S"), targets.map { it.name })
            }
        }
    }

    @Test fun tpicControlsAddI4WithoutRemovingChoicesOrChangingSpiAdc() {
        for (secu3T in listOf(true, false)) {
            val bytes = flash(secu3T)
            bytes[112512] = 2
            val pins = catalog(bytes).pins
            val disabled = pins.single { !it.enabled }
            assertEquals("ADD_I4", disabled.name)
            assertFalse(disabled.inversionEnabled)
            assertTrue(disabled.slot.isDefault)
            if (!secu3T) assertTrue(pins.slice(34..37).all { it.enabled && it.inversionEnabled })
            bytes[112512] = 0x22
            val enabled = catalog(bytes).pins[disabled.slot.id]
            assertTrue(enabled.enabled && enabled.inversionEnabled)
            assertEquals(disabled.choices, enabled.choices)
        }
    }

    @Test fun onlySpecificPinsRequireAConnectionForInversionAndMapNeverInverts() {
        for (secu3T in listOf(true, false)) {
            val bytes = flash(secu3T)
            bytes[112512] = 0x22
            val map = if (secu3T) 19 else 38
            val connected = catalog(bytes).pins
            assertEquals(map, connected.single { !it.inversionEnabled }.slot.id)
            bytes.fill(0, 112024, 112240)
            val free = catalog(bytes).pins
            val disabled = if (secu3T) {
                listOf(0, 1, 2, 3, 4, 5, 6, 8, 9, 10, 13, 18, 19)
            } else {
                listOf(0, 1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 16, 20, 21, 23, 38)
            }
            assertEquals(disabled, free.filterNot { it.inversionEnabled }.map { it.slot.id })
            assertEquals(connected.map { it.choices }, free.map { it.choices })
            bytes.copyInto(bytes, 112024, 111730, 111732)
            val inverted = catalog(bytes).pins.first()
            assertTrue(inverted.slot.inverted && inverted.inversionEnabled)
        }
    }

    @Test fun inversionUsesNonzeroInitMatchesEvenWhenTheViewIgnoresAStub() {
        val bytes = flash(secu3T = true)
        val words = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        words.putShort(111632, 0)
        words.putShort(111730, 0)
        assertFalse(catalog(bytes).pins.first().inversionEnabled)
        words.putShort(111730, words.getShort(112505))
        val pin = catalog(bytes).pins.first()
        assertEquals(Slot(0, null, false), pin.slot)
        assertTrue(pin.inversionEnabled)
    }

    @Test fun versionThresholdsAffectOnlyTheCorrespondingSecu3iChoices() {
        val bytes = flash(secu3T = false)
        val latest = catalog(bytes).pins
        for ((version, lastPlug) in listOf(0x41 to 99, 0x42 to 100, 0x43 to 101, 0x44 to 106, 0x45 to 107)) {
            bytes[112509] = version.toByte()
            val pins = catalog(bytes).pins
            for (pin in pins) {
                val choices = latest[pin.slot.id].choices
                assertEquals(choices.filter { it.plugId <= lastPlug }, pin.choices)
            }
        }
    }

    @Test fun directionsIncludeManagerInjO5ExceptionWithoutFilteringItOut() {
        val t = catalog(flash(secu3T = true))
        assertEquals(listOf(10, 11, 12, 16, 17, 18, 19, 20), t.pins.filter { it.isInput }.map { it.slot.id })
        val i = catalog(flash(secu3T = false))
        assertEquals((21..31) + (34..39), i.pins.filter { it.isInput }.map { it.slot.id })
        val inj = i.pins[10]
        assertFalse(inj.isInput)
        assertEquals(86, inj.choices.single { it.label == "VTACHOM" }.plugId)
        assertTrue(i.isInput(86)) // GRTEMP in the SECU-3i plug table
        assertEquals(85, i.pins[11].choices.single { it.label == "VTACHOM" }.plugId)
        assertFalse(i.isInput(85))
    }

    private fun inspect(bytes: ByteArray) = checkNotNull(firmware.inspectForEditor(bytes, "io.bin"))

    private fun decode(source: FirmwareInspection) = FirmwareIoRemapping(source, firmware)

    private fun putPlug(bytes: ByteArray, id: Int, pair: Pointers) {
        val words = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        words.putShort(112024 + id * 2, pair.init.toShort())
        words.putShort(112240 + id * 2, pair.value.toShort())
    }

    @Test fun factoryTablesNeedNoRepairAndUnavailableActionsAreRejected() {
        for (t in listOf(true, false)) {
            val bytes = flash(t)
            bytes[112512] = 2
            bytes[112515] = 0
            val source = inspect(bytes)
            val io = decode(source)
            assertTrue(source === io.repairConnections())
            assertTrue(source === io.select(0, 0))
            assertTrue(source === io.setInverted(0, false))
            assertEquals(null, io.select(-1, 0))
            assertEquals(null, io.select(io.slots.size, 0))
            assertEquals(null, io.select(0, 108))
            assertEquals(null, io.select(0, if (t) 53 else 69))
            assertEquals(null, io.select(if (t) 10 else 21, if (t) 18 else 23))
            assertEquals(null, io.select(if (t) 20 else 31, if (t) 53 else 69))
            assertEquals(null, io.setInverted(if (t) 19 else 38, true))
            assertEquals(null, io.setInverted(if (t) 20 else 31, true))
            assertEquals(null, io.setInverted(41, true))
            assertArrayEquals(bytes, source.originalBytes())
        }
    }

    @Test fun movingAndReleasingIgnitionLeavesItsHomeFreeUntilThePlugIsDetached() {
        for (t in listOf(true, false)) {
            val source = inspect(flash(t))
            val io = decode(source)
            val moved = decode(checkNotNull(io.select(1, 0)))
            assertEquals(Slot(0, null, false), moved.slots[0])
            assertEquals(Slot(1, 0, false), moved.slots[1])
            assertEquals(Pointers(io.outputStub, io.outputStub), moved.plugs[1])
            assertEquals(null, moved.setInverted(0, true))
            assertTrue(source.sameContent(checkNotNull(moved.select(1, 1))))
            assertTrue(source.sameContent(checkNotNull(moved.select(0, 0))))
        }
    }

    @Test fun movingAnExtraFunctionPreservesInversionOnBothPhysicalPins() {
        val io = decode(inspect(flash(true)))
        val assigned = decode(checkNotNull(io.select(0, 49)))
        val inverted = decode(checkNotNull(assigned.setInverted(0, true)))
        val moved = decode(checkNotNull(inverted.select(1, 49)))
        assertEquals(Slot(0, 0, true), moved.slots[0])
        assertEquals(Slot(1, 49, false), moved.slots[1])
        assertEquals(io.slotPointers(0, true), moved.plugs[0])
        assertEquals(io.slotPointers(1), moved.plugs[49])
        val replaced = decode(checkNotNull(moved.select(0, 50)))
        assertEquals(io.slotPointers(0, true), replaced.plugs[50])
        assertEquals(Slot(0, 50, true), replaced.slots[0])
    }

    @Test fun noneOnBlReplacesFactoryStepperAndPreservesHiddenAndUnknownPointers() {
        val bytes = flash(false)
        putPlug(bytes, 107, Pointers(0xfabc, 0xfedc))
        val source = inspect(bytes)
        val io = decode(source)
        val edit = checkNotNull(io.select(11, 11))
        val expected = bytes.copyOf()
        putPlug(expected, 11, io.slotPointers(11))
        putPlug(expected, 52, Pointers(io.outputStub, io.outputStub))
        assertArrayEquals(expected, edit.originalBytes())
        assertEquals(listOf(107), decode(edit).unknownPlugIds)
        assertTrue(edit.sameContent(decode(edit).repairConnections()))
        assertTrue(source.sameContent(checkNotNull(decode(edit).select(11, 52))))
        assertArrayEquals(bytes, source.originalBytes())
    }

    @Test fun inputEditsWriteOnlyPlugWordsUntilSaveThenRebuildIoInfoAndCrc() {
        for (t in listOf(true, false)) {
            val bytes = flash(t)
            val source = inspect(bytes)
            val io = decode(source)
            val slot = if (t) 11 else 24
            val plug = if (t) 62 else 72
            val assigned = checkNotNull(io.select(slot, plug))
            val edit = checkNotNull(decode(assigned).setInverted(slot, true))
            val expected = bytes.copyOf()
            putPlug(expected, slot, Pointers(io.outputStub, io.inputStub))
            putPlug(expected, plug, io.slotPointers(slot, true))
            assertArrayEquals(expected, edit.originalBytes())
            assertEquals(source.details.copy(calculatedCrc = firmware.crc16(expected, 0, 129022)), edit.details)
            assertTrue(assigned.sameContent(checkNotNull(decode(edit).setInverted(slot, false))))
            val saved = firmware.prepareEditorSave(edit)
            assertEquals(plug or 128, saved.originalBytes()[112456 + slot].toInt() and 255)
            val reopened = inspect(saved.originalBytes())
            assertTrue(reopened.details.crcVerified)
            assertEquals(Slot(slot, plug, true), decode(reopened).slots[slot])
            assertTrue(saved.sameContent(firmware.prepareEditorSave(reopened)))
            assertArrayEquals(bytes, source.originalBytes())
        }
    }

    @Test fun duplicateInitIsRemovedBeforeDirectionCheckAndOnlyFirstMatchSurvives() {
        val bytes = flash(true)
        val io = decode(inspect(bytes))
        putPlug(bytes, 49, io.slotPointers(0))
        putPlug(bytes, 50, io.slotPointers(0, true)) // other polarity is a different INIT
        putPlug(bytes, 51, io.slotPointers(11)) // duplicate of an input
        putPlug(bytes, 53, io.slotPointers(1)) // duplicate with input DATA stub on removal
        putPlug(bytes, 100, io.slotPointers(0)) // inactive on SECU-3T
        val repaired = decode(inspect(bytes)).repairConnections()
        val expected = bytes.copyOf()
        for (id in listOf(49, 51)) putPlug(expected, id, Pointers(io.outputStub, io.outputStub))
        putPlug(expected, 53, Pointers(io.outputStub, io.inputStub))
        assertArrayEquals(expected, repaired.originalBytes())
        val cleared = decode(checkNotNull(decode(repaired).select(0, 52)))
        for (id in listOf(0, 50)) assertEquals(Pointers(io.outputStub, io.outputStub), cleared.plugs[id])
        assertEquals(io.slotPointers(0, true), cleared.plugs[52])
    }

    @Test fun directionRepairChecksBothWordsAndRestoresFreeDefaultsWithoutInversion() {
        val bytes = flash(false)
        val io = decode(inspect(bytes))
        val unused = Pointers(io.outputStub, io.outputStub)
        putPlug(bytes, 0, unused)
        putPlug(bytes, 1, unused)
        putPlug(bytes, 69, io.slotPointers(0, true)) // input on output
        putPlug(bytes, 49, io.slotPointers(1).copy(value = io.slotPointers(24, true).value))
        putPlug(bytes, 50, io.slotPointers(1)) // discarded before 49 fails its DATA check
        val source = inspect(bytes)
        val repaired = decode(source).repairConnections()
        val expected = bytes.copyOf()
        putPlug(expected, 0, io.slotPointers(0))
        putPlug(expected, 1, io.slotPointers(1))
        putPlug(expected, 69, Pointers(io.outputStub, io.inputStub))
        for (id in listOf(49, 50)) putPlug(expected, id, unused)
        assertArrayEquals(expected, repaired.originalBytes())
        assertArrayEquals(bytes, source.originalBytes())
        assertTrue(repaired === decode(repaired).repairConnections())
    }

    @Test fun injO5VtachomDirectionIsRepairedOnlyOnAttachment() {
        val source = inspect(flash(false))
        val io = decode(source)
        val selected = decode(checkNotNull(io.select(10, 86)))
        assertEquals(io.slotPointers(10), selected.plugs[86])
        assertTrue(source.sameContent(selected.repairConnections()))
    }

    @Test fun automaticRepairAndUnrelatedEditsPreserveUnknownPairsUntilExplicitSelection() {
        for (t in listOf(true, false)) {
            val bytes = flash(t)
            val input = if (t) 11 else 24
            val factory = decode(inspect(bytes))
            val unknown = Pointers(0xfabc, 0xfedc)
            putPlug(bytes, input, unknown)
            putPlug(bytes, 49, unknown) // Duplicate unknown INIT is not a known connection.
            putPlug(bytes, 50, Pointers(0xfabb, factory.slotPointers(input).value)) // opposite DATA direction
            val source = inspect(bytes)
            val io = decode(source)
            assertEquals(listOf(input, 49, 50), io.unknownPlugIds)
            assertSame(source, io.repairConnections())
            val inverted = decode(checkNotNull(io.setInverted(0, true)))
            val edited = checkNotNull(inverted.select(1, 0))
            val reopened = inspect(firmware.prepareEditorSave(edited).originalBytes())
            assertTrue(reopened.details.crcVerified)
            val saved = decode(reopened)
            assertSame(reopened, saved.repairConnections())
            for (id in io.unknownPlugIds) assertEquals(io.plugs[id], saved.plugs[id])
            val restored = decode(checkNotNull(saved.select(input, input)))
            assertEquals(io.slotPointers(input), restored.plugs[input])
            assertEquals(listOf(49, 50), restored.unknownPlugIds)
            assertArrayEquals(bytes, source.originalBytes())
        }
    }

    @Test fun anAssignmentOutsideTheCurrentChoicesCannotBeInvertedByGuessingAPlug() {
        val bytes = flash(false).apply { this[112509] = 0x44 }
        val io = decode(inspect(bytes))
        putPlug(bytes, 24, Pointers(io.outputStub, io.inputStub))
        putPlug(bytes, 107, io.slotPointers(24)) // OTS_I requires 4.5
        val source = inspect(bytes)
        val older = decode(source)
        assertEquals(Slot(24, 107, false), older.slots[24])
        assertNull(older.setInverted(24, true))
        assertArrayEquals(bytes, older.repairConnections().originalBytes())
    }

    @Test fun routingCkpsThroughPsAndMovingPsToRefCanBeUndoneOnBothPlatforms() {
        for (t in listOf(true, false)) {
            val source = inspect(flash(t).apply { this[112515] = 0x80.toByte() })
            val ps = if (t) 10 else 21
            val ref = if (t) 17 else 22
            val ckps = if (t) 18 else 23
            val moved = decode(checkNotNull(decode(source).select(ps, ckps)))
            assertEquals(Slot(ckps, null, false), moved.slots[ckps])
            val both = decode(checkNotNull(moved.select(ref, ps)))
            assertEquals(both.slotPointers(ps), both.plugs[ckps])
            assertEquals(both.slotPointers(ref), both.plugs[ps])
            val released = decode(checkNotNull(both.select(ref, ref)))
            assertTrue(source.sameContent(checkNotNull(released.select(ps, ps))))
        }
    }

    @Test fun movingFanAndAssigningUniversalOutputOnlyChangesTheExpectedPlugs() {
        for (t in listOf(true, false)) {
            val bytes = flash(t).apply { fill(0x5a, 112522, 128967) }
            val io = decode(inspect(bytes))
            val fan = if (t) 6 else 5
            val relay = if (t) 7 else 20
            val universal = if (t) 64 else 61
            val moved = decode(checkNotNull(io.select(relay, fan)))
            assertEquals(Slot(fan, null, false), moved.slots[fan])
            val edited = checkNotNull(moved.select(fan, universal))
            val expected = bytes.copyOf()
            putPlug(expected, relay, Pointers(io.outputStub, io.outputStub))
            putPlug(expected, fan, io.slotPointers(relay))
            putPlug(expected, universal, io.slotPointers(fan))
            assertArrayEquals(expected, edited.originalBytes())
            val released = decode(checkNotNull(decode(edited).select(fan, fan)))
            assertTrue(inspect(bytes).sameContent(checkNotNull(released.select(relay, relay))))
        }
    }

    private val editor = FirmwareEditorSession(firmware, FirmwareFileStore(firmware))
    private val revision get() = checkNotNull(editor.state.value)

    @Test fun ioEditsRespectRevisionsUndoAndParameterDrafts() = runBlocking {
        val bytes = flash(true)
        assertEquals(Result.Success, editor.openDump(bytes))
        val initial = revision
        val draft = checkNotNull(editor.beginParameters())
        val pending = checkNotNull(editor.usbWrite(initial))
        assertEquals(Result.Unchanged, editor.selectIo(initial, 0, 0))
        assertEquals(Result.Unchanged, editor.setIoInverted(initial, 0, false))
        assertEquals(Result.Invalid, editor.selectIo(initial, 0, 53))
        assertEquals(Result.Invalid, editor.setIoInverted(initial, 19, true))
        assertSame(initial, revision)
        assertTrue(draft.isCurrent && pending.isCurrent)
        assertEquals(Result.Success, editor.selectIo(initial, 0, 49))
        val changed = revision
        assertTrue(changed.modified)
        assertFalse(pending.reserve())
        assertEquals(Result.Invalid, draft.apply())
        assertEquals(Result.Busy, editor.setIoInverted(initial, 0, true))
        assertEquals(Result.UnsavedChanges, editor.close(initial))
        assertSame(changed, revision)
        assertEquals(Slot(0, 49, false), changed.ioRemapping!!.catalog.pins[0].slot)
        assertEquals(Result.Success, editor.selectIo(changed, 0, 0))
        assertFalse(revision.modified)
        assertTrue(revision.needsSave)
        assertArrayEquals(bytes, revision.image.originalBytes())
        assertEquals(Result.Busy, editor.selectIo(initial, 0, 49))
        assertEquals(Result.Success, editor.close(revision))
        assertEquals(Result.Busy, editor.selectIo(changed, 0, 50))
    }

    @Test fun usbReadRepairsOnceAndWritePreparesTheExactLockedRevision() = runBlocking {
        val bytes = flash(false)
        val clean = bytes.copyOf()
        putPlug(bytes, 49, decode(inspect(bytes)).slotPointers(0))
        val read = checkNotNull(editor.usbRead(null))
        assertTrue(read.reserve())
        try {
            assertEquals(Result.Success, read.acceptRead(bytes))
            assertEquals(Result.Busy, editor.selectIo(revision, 10, 86))
        } finally {
            read.release()
        }
        assertTrue(revision.modified)
        assertEquals(null, revision.uri)
        assertArrayEquals(clean, revision.image.originalBytes())
        assertEquals(Result.Success, editor.selectIo(revision, 10, 86))
        assertEquals(Result.Success, editor.setIoInverted(revision, 10, true))
        val edited = revision
        val write = checkNotNull(editor.usbWrite(edited))
        assertTrue(write.reserve())
        try {
            assertEquals(Result.Busy, editor.setIoInverted(edited, 10, false))
            assertEquals(Result.Busy, editor.selectIo(edited, 10, 10))
            val prepared = write.prepareWrite()
            assertTrue(prepared.details.crcVerified)
            val output = prepared.preparedBytes()
            assertEquals(86 or 128, output[112466].toInt() and 255)
            assertEquals(Slot(10, 86, true), decode(inspect(output)).slots[10])
            assertEquals(10, edited.image.originalBytes()[112466].toInt())
        } finally {
            write.release()
        }
        assertSame(edited, revision)
        assertEquals(Result.Success, editor.selectIo(edited, 10, 10))
        assertEquals(Result.Success, editor.setIoInverted(revision, 10, false))
        assertArrayEquals(clean, revision.image.originalBytes())
        assertTrue(revision.modified) // The baseline is the dump before repair.
    }

    @Test fun parameterEditsKeepAssignmentsAndInvalidateOldIoActions() = runBlocking {
        assertEquals(Result.Success, editor.openDump(flash(false)))
        assertEquals(Result.Success, editor.selectIo(revision, 24, 72))
        val selected = revision
        val field = FirmwareParameters.Field.CKPS_ENGINE_CYL
        val draft = checkNotNull(editor.beginParameters())
        draft.fields.write(field, 6)
        assertEquals(Result.Success, draft.apply())
        assertEquals(Result.Busy, editor.selectIo(selected, 24, 24))
        assertEquals(Slot(24, 72, false), revision.ioRemapping!!.slots[24])
        assertEquals(Result.Success, editor.setIoInverted(revision, 24, true))
        val reopened = checkNotNull(editor.beginParameters())
        assertEquals(6L, reopened.fields.read(field))
        assertTrue(reopened.cylindersChanged)
        assertEquals(0L, reopened.savedValue(field))
        assertEquals(Slot(24, 72, true), revision.ioRemapping!!.slots[24])
    }

    @Test fun copyOnlyReplacementCannotExposeRepairOrEditIo() = runBlocking {
        val bytes = flash(true).apply { this[112519] = 0x49 }
        val warning = editor.openDump(bytes) as Result.Incompatible
        assertEquals(Result.Success, editor.confirmCopy(warning))
        val copy = revision
        assertEquals(null, copy.ioRemapping)
        assertEquals(Result.Invalid, editor.selectIo(copy, 0, 49))
        assertEquals(Result.Invalid, editor.setIoInverted(copy, 0, true))
        assertSame(copy, revision)
        assertFalse(copy.modified)
        assertArrayEquals(bytes, copy.image.originalBytes())
    }
}
