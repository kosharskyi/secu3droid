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

import org.secu3.android.models.packets.input.FirmwareInfoPacket

/** Read-only view of one inspected FLASH revision. Addresses are opaque AVR function pointers. */
internal class FirmwareIoRemapping(source: FirmwareInspection, firmware: FirmwareImage) {
    data class Pointers(val init: Int, val value: Int)

    data class Slot(val id: Int, val plugId: Int?, val inverted: Boolean) {
        // Manager's NONE selects the slot's own plug. A free slot has no plug at all.
        val isDefault get() = plugId == id
    }

    private val options = FirmwareInfoPacket(options = checkNotNull(source.details.options))
    val isSecu3T = options.isSecu3T
    val hasExtraIo = options.isTPIC8101
    val hasSpiAdc = !isSecu3T && options.isATMEGA1284
    val canRemapCkps = options.isHallSyncEnabled || options.isCkpsNplus1Enabled

    private val slotCount = if (isSecu3T) 21 else 41 // GPA5_I (41) is hidden on SECU-3i.
    private val plugCount = if (isSecu3T) 93 else FirmwareImage.PLUGS
    val version: Int
    val outputStub: Int
    val inputStub: Int
    private val addresses: List<Pointers>
    val plugs: List<Pointers>

    init {
        val io = source.copyIoRemapping()
        version = io[FirmwareImage.IO_VERSION].toInt() and 0xff
        outputStub = firmware.readU16(io, FirmwareImage.OUTPUT_STUB)
        inputStub = firmware.readU16(io, FirmwareImage.INPUT_STUB)
        addresses = List(FirmwareImage.SLOTS * 2) { index ->
            Pointers(
                firmware.readU16(io, index * 2),
                firmware.readU16(io, FirmwareImage.VALUE_SLOTS + index * 2),
            )
        }
        plugs = List(FirmwareImage.PLUGS) { id ->
            Pointers(
                firmware.readU16(io, FirmwareImage.INIT_PLUGS + id * 2),
                firmware.readU16(io, FirmwareImage.VALUE_PLUGS + id * 2),
            )
        }
    }

    fun slotPointers(id: Int, inverted: Boolean = false): Pointers {
        require(id in 0 until FirmwareImage.SLOTS)
        return addresses[if (inverted) id + FirmwareImage.SLOTS else id]
    }

    // _EnableInversionItems skips zero INIT but, unlike _UpdateView, includes stub matches.
    fun hasNonzeroInitMatch(id: Int): Boolean {
        val normal = slotPointers(id).init
        val inverted = slotPointers(id, inverted = true).init
        return (0 until plugCount).any { index ->
            val init = plugs[index].init
            init != 0 && (init == normal || init == inverted)
        }
    }

    // An unknown INIT cannot be attributed to a physical slot. Keep its plug and both raw words.
    val unknownPlugIds = (0 until plugCount).filter { id ->
        val init = plugs[id].init
        init != 0 && init != outputStub && addresses.none { it.init == init }
    }

    // _UpdateView uses INIT, even if DATA or io_info is stale. Its last matching plug wins.
    val slots = List(slotCount) { id ->
        val normal = slotPointers(id).init
        val inverted = slotPointers(id, inverted = true).init
        val plug = (plugCount - 1 downTo 0).firstOrNull { index ->
            val init = plugs[index].init
            init != 0 && init != outputStub && (init == normal || init == inverted)
        }
        Slot(id, plug, plug != null && plugs[plug].init != normal)
    }
}
