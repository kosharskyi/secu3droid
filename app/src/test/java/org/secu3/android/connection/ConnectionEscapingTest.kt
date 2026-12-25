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
package org.secu3.android.connection

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ConnectionEscapingTest {

    @Test
    fun escTxPacket_escapesReservedPayloadBytes() {
        val packet = intArrayOf(0x21, 'x'.code, 0x21, 0x0D, 0x0A, 0x55)

        val escaped = PacketReceiver.escapeTx(packet)

        assertArrayEquals(
            intArrayOf(0x21, 'x'.code, 0x0A, 0x81, 0x0A, 0x83, 0x0A, 0x84, 0x55),
            escaped
        )
    }

    @Test
    fun escTxPacket_keepsHeaderAndDescriptorUnescaped() {
        val packet = intArrayOf(0x21, 0x0D, 0x55)

        val escaped = PacketReceiver.escapeTx(packet)

        assertArrayEquals(packet, escaped)
    }

    @Test
    fun escTxPacket_escapesTheFinalChecksumByteBeforeTerminatorIsAppended() {
        // One payload byte: Fletcher checksum includes the payload length.
        val cases = listOf(
            intArrayOf(0x21, 'x'.code, 12, 25, 13) to intArrayOf(0x21, 'x'.code, 12, 25, 10, 0x83),
            intArrayOf(0x21, 'x'.code, 9, 19, 10) to intArrayOf(0x21, 'x'.code, 9, 19, 10, 0x84),
            intArrayOf(0x21, 'x'.code, 32, 65, 33) to intArrayOf(0x21, 'x'.code, 32, 65, 10, 0x81),
        )
        for ((packet, expected) in cases) assertArrayEquals(expected, PacketReceiver.escapeTx(packet))
    }

    @Test
    fun escRxPacket_rejectsIncompleteAndWrongDirectionEscapes() {
        for (tail in listOf(intArrayOf(10), intArrayOf(10, 0x81), intArrayOf(10, 0x99), intArrayOf(10, 10))) {
            val receiver = PacketReceiver()
            (intArrayOf(0x40, 'x'.code, 0, 0) + tail).forEach { receiver.receive(it) }
            assertNull(receiver.receive(0x0D))
        }
    }

    @Test
    fun escRxPacket_unescapesIncomingReservedBytes() {
        val packet = intArrayOf(0x40, 'x'.code, 0x0A, 0x82, 0x0A, 0x83, 0x0A, 0x84, 0x3E, 0x5A)

        val receiver = PacketReceiver()
        packet.forEach { receiver.receive(it) }

        assertArrayEquals(intArrayOf(0x40, 'x'.code, 0x40, 0x0D, 0x0A, 0x3E, 0x5A), receiver.receive(0x0D))
    }

}
