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
package org.secu3.android.models.packets.input

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class FnNameDatPacketTest {
    private fun frame(count: Int, index: Int, name: IntArray) =
        intArrayOf('@'.code, FnNameDatPacket.DESCRIPTOR.code, count, index) + name

    @Test fun decodesCyrillicFunctionNamesUsingIbm866AndKeepsFixedWidthSpaces() {
        val name = intArrayOf(0x80, 0x81, 0x82, 0x83) + IntArray(12) { ' '.code }
        val packet = FnNameDatPacket().parse(frame(3, 2, name)) as FnNameDatPacket

        assertEquals(3, packet.tablesNumber)
        assertEquals(2, packet.fnName.index)
        assertEquals("АБВГ            ", packet.fnName.name)
    }

    @Test fun keepsAllSixteenAsciiBytesAndMapsEveryFfByteToSpace() {
        val ascii = "0123456789ABCDEF".map(Char::code).toIntArray()
        val asciiPacket = FnNameDatPacket().parse(frame(1, 0, ascii)) as FnNameDatPacket
        assertEquals("0123456789ABCDEF", asciiPacket.fnName.name)

        val padded = intArrayOf('A'.code, 0xFF, 'B'.code, 0xFF, 0) + IntArray(11)
        val paddedPacket = FnNameDatPacket().parse(frame(1, 0, padded)) as FnNameDatPacket
        assertEquals("A B ", paddedPacket.fnName.name)
    }

    @Test fun nulStopsDisplayedNameButTheEntireSixteenByteFieldIsRequired() {
        val nulName = intArrayOf('A'.code, 'B'.code, 0, 'C'.code, 'D'.code) + IntArray(11) { ' '.code }
        val packet = FnNameDatPacket().parse(frame(2, 1, nulName)) as FnNameDatPacket
        assertEquals("AB", packet.fnName.name)
        assertEquals(2, packet.tablesNumber)
        assertEquals(1, packet.fnName.index)

        assertThrows(IllegalArgumentException::class.java) {
            FnNameDatPacket().parse(frame(2, 1, nulName.copyOf(15)))
        }
    }
}
