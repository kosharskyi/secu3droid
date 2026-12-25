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

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ConnectionChecksumTest {

    @Test
    fun isChecksumValid_rejectsShortFramesAndMissingHeaderWithoutThrowing() {
        for (length in 0..3) assertFalse(accepts(IntArray(length)))
        assertFalse(accepts(intArrayOf(0, 'x'.code, 0, 0)))
    }

    @Test
    fun checksumMatchesIndependentFirmwareGoldenBytes() {
        assertTrue(accepts(intArrayOf(0x40, 'v'.code, 1, 2, 3, 4, 0x22, 0x0E)))
        assertFalse(accepts(intArrayOf(0x40, 'v'.code, 1, 2, 3, 4, 0x0E, 0x22)))
    }

    @Test
    fun isChecksumValid_acceptsPacketWithMatchingChecksum() {
        val packet = packetWithChecksum(0x40, 'x'.code, 0x01, 0x02)

        assertTrue(accepts(packet))
    }

    @Test
    fun isChecksumValid_rejectsPacketWhenFirstChecksumByteDiffers() {
        val packet = packetWithChecksum(0x40, 'x'.code, 0x01, 0x02)
        packet[packet.lastIndex] = packet[packet.lastIndex] xor 0x01

        assertFalse(accepts(packet))
    }

    @Test
    fun isChecksumValid_rejectsPacketWhenSecondChecksumByteDiffers() {
        val packet = packetWithChecksum(0x40, 'x'.code, 0x01, 0x02)
        packet[packet.lastIndex - 1] = packet[packet.lastIndex - 1] xor 0x01

        assertFalse(accepts(packet))
    }

    private fun accepts(frame: IntArray): Boolean {
        val receiver = PacketReceiver()
        frame.forEach { receiver.receive(it) }
        return receiver.receive(0x0D) != null
    }

    private fun packetWithChecksum(vararg data: Int): IntArray {
        val checksum = PacketReceiver.calculateChecksum(data.sliceArray(2 until data.size))
        return data + checksum[1] + checksum[0]
    }

}
