package org.secu3.android.connection

import java.io.EOFException
import java.io.InputStream

/** One instance belongs to one transport read loop; receive boundaries need not match packets. */
internal class PacketReceiver {
    private val buffer = IntArray(2 + (MAX_PACKET_SIZE - 2) * 2)
    private var size = -1

    fun readNext(input: InputStream): IntArray {
        while (true) {
            val byte = input.read()
            if (byte == -1) throw EOFException("ECU input stream closed")
            receive(byte)?.let { return it }
        }
    }

    fun receive(byte: Int): IntArray? {
        if (byte !in 0..255) {
            size = -1
            return null
        }
        if (byte == 0x40) {
            buffer[0] = byte
            size = 1
            return null
        }
        if (size < 0) return null
        if (byte == 0x0D) {
            val encodedSize = size
            size = -1
            return decodeFrame(encodedSize)
        }
        if (size == buffer.size) {
            size = -1
            return null
        }
        buffer[size++] = byte
        return null
    }

    private fun decodeFrame(encodedSize: Int): IntArray? {
        // The header and descriptor are literal. Decoding in place never overtakes unread bytes.
        var read = 2
        var write = 2
        while (read < encodedSize) {
            if (write == MAX_PACKET_SIZE) return null
            val byte = buffer[read++]
            buffer[write++] = if (byte == 0x0A) {
                if (read == encodedSize) return null
                when (buffer[read++]) {
                    0x82 -> 0x40
                    0x83 -> 0x0D
                    0x84 -> 0x0A
                    else -> return null
                }
            } else byte
        }
        if (write < 4) return null
        val crc = calculateChecksum(buffer.copyOfRange(2, write - 2))
        if (buffer[write - 2] != crc[1] || buffer[write - 1] != crc[0]) return null
        return buffer.copyOf(write)
    }

    companion object {
        const val MAX_PACKET_SIZE = 250

        /** Header/descriptor are literal; all following bytes include the checksum, but no CR. */
        fun escapeTx(packet: IntArray): IntArray {
            val escaped = ArrayList<Int>(packet.size)
            packet.forEachIndexed { index, byte ->
                val replacement = if (index >= 2) when (byte) {
                    0x21 -> 0x81
                    0x0D -> 0x83
                    0x0A -> 0x84
                    else -> null
                } else null
                if (replacement != null) {
                    escaped += 0x0A
                    escaped += replacement
                } else escaped += byte
            }
            return escaped.toIntArray()
        }

        fun calculateChecksum(payload: IntArray): IntArray {
            var first = 0
            var second = 0
            for (byte in payload) {
                first = (first + byte) and 255
                second = (second + first) and 255
            }
            first = (first + payload.size) and 255
            second = (second + first) and 255
            return intArrayOf(first, second)
        }
    }
}
