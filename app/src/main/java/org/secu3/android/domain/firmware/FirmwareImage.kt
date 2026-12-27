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

import javax.inject.Inject
import javax.inject.Singleton

internal data class FirmwareFileDetails(
    val name: String,
    val format: String,
    val size: Int,
    val tag: String,
    val version: String?,
    val storedCrc: Int,
    val calculatedCrc: Int,
    val options: Int?,
    val structureVersion: String? = null,
    val ioVersion: String? = null,
) {
    val editable get() = options != null
    val crcVerified: Boolean get() = storedCrc == calculatedCrc
}

internal class FirmwareInspection(val details: FirmwareFileDetails, private val image: ByteArray) {
    fun originalBytes(): ByteArray = image.copyOf()
    fun sameContent(other: FirmwareInspection): Boolean = image.contentEquals(other.image)

    fun tableNames(firmware: FirmwareImage): List<String> {
        check(details.editable)
        return firmware.tableNames(image)
    }

    fun copyParameterFields(): ByteArray {
        check(details.editable)
        val start = FirmwareImage.DATA_START
        return image.copyOfRange(start, start + FirmwareParameters.FIELD_BYTES)
    }

    fun copyIoRemapping(): ByteArray {
        check(details.editable)
        val start = FirmwareImage.IO_START
        return image.copyOfRange(start, start + FirmwareImage.IOREM_SIZE)
    }

    fun asFile(name: String, format: FirmwareExportFormat) =
        FirmwareInspection(details.copy(name = name, format = format.extension.uppercase()), image)
}

@Singleton
internal class FirmwareImage @Inject constructor() {
    fun tableNames(bytes: ByteArray) = List(4) { index ->
        tableName(bytes, 117635 + index * 2833)
    }

    fun tableName(bytes: ByteArray, offset: Int): String =
        String(bytes, offset, 16, charset("IBM866")).substringBefore('\u0000')

    fun parse(bytes: ByteArray): ByteArray? {
        if (bytes.size == FLASH_SIZE && isValid(bytes)) return bytes.copyOf()
        val binary = decodeHex(bytes) ?: return null
        return binary.takeIf(::isValid)
    }

    private fun isValid(binary: ByteArray): Boolean {
        return hasPlatformMarker(binary) && hasKnownLayout(binary) && hasPlatformOption(binary) &&
            readU16(binary, CRC_OFFSET) == crc16(binary, 0, CRC_OFFSET)
    }

    private fun hasPlatformMarker(bytes: ByteArray): Boolean =
        bytes.copyOfRange(FLASH_SIZE - 4, FLASH_SIZE).contentEquals("1284".toByteArray(Charsets.US_ASCII))

    private fun hasKnownLayout(bytes: ByteArray): Boolean =
        readU16(bytes, FW_SIZE_OFFSET) == FW_DATA_SIZE && readU16(bytes, CODE_SIZE_OFFSET) == CODE_DATA_SIZE &&
            readU16(bytes, IOREM_SIZE_OFFSET) == IOREM_SIZE &&
            (bytes[IOREM_VERSION_OFFSET].toInt() ushr 4 and 15) == IOREM_MAJOR_VERSION

    private fun hasPlatformOption(bytes: ByteArray): Boolean = config(bytes) and (1L shl ATMEGA1284_BIT) != 0L

    /** A missing file name denotes a raw dump read from the ECU. */
    internal fun inspectForEditor(bytes: ByteArray, name: String? = null): FirmwareInspection? {
        val (image, format) = decodeImage(bytes, name) ?: return null
        if (!hasFirmwareSignature(image)) return null
        val known = hasKnownLayout(image)
        if (known && !hasPlatformOption(image)) return null
        val editable = known && (image[VERSION_OFFSET].toInt() and 0xff) >= FIRST_EDITOR_VERSION
        return FirmwareInspection(details(image, name.orEmpty(), format, editable), image)
    }

    internal fun editData(source: FirmwareInspection, offset: Int, data: ByteArray): FirmwareInspection? {
        if (!source.details.editable || offset !in DATA_START until STRUCTURE_VERSION_OFFSET ||
            data.isEmpty() || data.size > STRUCTURE_VERSION_OFFSET - offset
        ) return null
        val image = source.originalBytes()
        data.copyInto(image, offset)
        if (!hasFirmwareSignature(image)) return null
        return FirmwareInspection(details(image, source.details.name, source.details.format), image)
    }

    fun hasValidParameterCrc(eeprom: ByteArray): Boolean =
        eeprom.size == FirmwareMemory.Eeprom.size &&
            readU16(eeprom, EEPROM_PARAMS_START + PARAMS_BYTES) == crc16(eeprom, EEPROM_PARAMS_START, PARAMS_BYTES)

    internal fun importParameters(source: FirmwareInspection, eeprom: ByteArray): FirmwareInspection? {
        if (!source.details.editable || eeprom.size != FirmwareMemory.Eeprom.size) return null
        val parameters = eeprom.copyOfRange(EEPROM_PARAMS_START, EEPROM_PARAMS_START + PARAMS_BYTES)
        // The ECU clears BTF_SET_BBR in EEPROM after setting the Bluetooth baud rate.
        val flags = FirmwareParameters.Field.BT_FLAGS.offset(0)
        parameters[flags] = (parameters[flags].toInt() or 0x02).toByte()
        return editData(source, DATA_START, parameters)
    }

    internal fun prepareEditorSave(inspection: FirmwareInspection): FirmwareInspection {
        if (!inspection.details.editable) return inspection
        val image = inspection.originalBytes()
        rebuildIoInfo(image, IO_START)
        val crc = crc16(image, 0, CRC_OFFSET)
        writeCrc(image, crc)
        return FirmwareInspection(inspection.details.copy(storedCrc = crc, calculatedCrc = crc), image)
    }

    private fun rebuildIoInfo(image: ByteArray, io: Int) {
        // Manager's IORemUpdateInfo uses the first matching init plug, including inverted matches.
        for (slot in 0 until SLOTS) {
            val normal = readU16(image, io + slot * 2)
            val inverted = readU16(image, io + (slot + SLOTS) * 2)
            image[io + IO_INFO + slot] = 127
            if (normal == 0) continue
            for (plug in 0 until PLUGS) {
                image[io + IO_INFO + slot] = when (readU16(image, io + INIT_PLUGS + plug * 2)) {
                    0 -> continue
                    normal -> plug.toByte()
                    inverted -> (plug or 0x80).toByte()
                    else -> continue
                }
                break
            }
        }
    }

    // Manager's CheckFirmwareIntegrity searches the entire FLASH for either exact ASCII banner.
    private fun hasFirmwareSignature(image: ByteArray): Boolean {
        val text = String(image, Charsets.ISO_8859_1)
        return text.contains(" SECU-3 Firmware (C) 2007 A. Shabelnikov, http://secu-3.org ") ||
            text.contains("SECU-3 Firmware, Copyright (C) 2007 A. Shabelnikov, http://secu-3.org")
    }

    internal fun fileFormat(name: String): FirmwareExportFormat? = when (name.substringAfterLast('.', "").lowercase()) {
        "bin" -> FirmwareExportFormat.Bin
        "hex", "a90" -> FirmwareExportFormat.Hex
        else -> null
    }

    private fun decodeImage(bytes: ByteArray, name: String?): Pair<ByteArray, String>? {
        val isBinary = when (name?.let(::fileFormat)) {
            FirmwareExportFormat.Bin -> true
            FirmwareExportFormat.Hex -> false
            null -> name == null || (bytes.size == FLASH_SIZE && hasPlatformMarker(bytes))
        }
        if (isBinary && bytes.size != FLASH_SIZE) return null
        val image = if (isBinary) bytes.copyOf() else decodeHex(bytes) ?: return null
        if (!hasPlatformMarker(image)) return null
        return image to if (isBinary) "BIN" else "HEX"
    }

    private fun details(image: ByteArray, name: String, format: String, editable: Boolean = true): FirmwareFileDetails {
        if (!editable) return FirmwareFileDetails(
            name, format, image.size, tag = "", version = null,
            storedCrc = readU16(image, CRC_OFFSET), calculatedCrc = crc16(image, 0, CRC_OFFSET), options = null,
        )
        val tag = String(image, TAG_OFFSET, TAG_SIZE, charset("IBM866")).substringBefore('\u0000').trim()
        fun version(offset: Int): String {
            val packed = image[offset].toInt() and 255
            return "${packed ushr 4}.${packed and 15}"
        }
        return FirmwareFileDetails(
            name, format, image.size, tag, version(VERSION_OFFSET),
            storedCrc = readU16(image, CRC_OFFSET),
            calculatedCrc = crc16(image, 0, CRC_OFFSET),
            options = config(image).toInt(),
            structureVersion = version(STRUCTURE_VERSION_OFFSET),
            ioVersion = version(IOREM_VERSION_OFFSET),
        )
    }

    fun config(bytes: ByteArray): Long =
        (0 until 4).fold(0L) { value, index ->
            value or ((bytes[CONFIG_OFFSET + index].toLong() and 0xff) shl (index * 8))
        }

    internal fun calibrationReadStart(bytes: ByteArray): Int {
        val size = readU16(bytes, FW_SIZE_OFFSET)
        require(size >= 4) // The data includes at least its size and the application CRC.
        return CRC_OFFSET + 2 - size - CODE_OVERLAP
    }

    internal fun mergeCalibrations(bytes: ByteArray, ecu: ByteArray) {
        val dataSize = readU16(bytes, FW_SIZE_OFFSET)
        require(ecu.size >= dataSize + CODE_OVERLAP)
        val oldSize = readU16(ecu, ecu.size - 4)
        val target = calibrationReadStart(bytes) + CODE_OVERLAP
        val source = ecu.size - oldSize
        // Ignore any prefix introduced by rounding the read down to a whole page.
        require(oldSize >= 4 && oldSize + CODE_DATA_SIZE <= dataSize + CODE_OVERLAP)
        if (readU16(ecu, source - 2) == readU16(bytes, target - 2)) {
            val targetIo = target - CODE_DATA_SIZE
            transferIoAssignments(ecu, source - CODE_DATA_SIZE, bytes, targetIo)
            rebuildIoInfo(bytes, targetIo)
        }
        ecu.copyInto(bytes, target, ecu.size - dataSize)
        updateCrc(bytes)
    }

    // The same logical slot may point to different functions in the two builds.
    private fun transferIoAssignments(ecu: ByteArray, old: Int, bytes: ByteArray, new: Int) {
        fun assign(plug: Int, slot: Int) {
            bytes.copyInto(bytes, new + plug, new + slot, new + slot + 2)
        }
        val stub = readU16(ecu, old + OUTPUT_STUB)
        val inputStub = readU16(ecu, old + INPUT_STUB)
        for (plug in 0 until PLUGS) {
            val init = INIT_PLUGS + plug * 2
            val value = VALUE_PLUGS + plug * 2
            val pointer = readU16(ecu, old + init)
            if (pointer == 0) continue
            if (pointer == stub) {
                val stubOffset = if (readU16(ecu, old + value) == inputStub) INPUT_STUB else OUTPUT_STUB
                assign(init, OUTPUT_STUB)
                assign(value, stubOffset)
                continue
            }
            for (slot in 0 until SLOTS) {
                val normal = slot * 2
                val inverted = normal + SLOTS * 2
                val index = when (pointer) {
                    readU16(ecu, old + normal) -> normal
                    readU16(ecu, old + inverted) -> inverted
                    else -> continue
                }
                assign(init, index)
                assign(value, index + VALUE_SLOTS)
                break
            }
        }
    }

    fun updateCrc(bytes: ByteArray) {
        require(bytes.size == FLASH_SIZE)
        writeCrc(bytes, crc16(bytes, 0, CRC_OFFSET))
    }

    private fun writeCrc(bytes: ByteArray, crc: Int) {
        bytes[CRC_OFFSET] = crc.toByte()
        bytes[CRC_OFFSET + 1] = (crc ushr 8).toByte()
    }

    internal fun readU16(bytes: ByteArray, offset: Int) =
        (bytes[offset].toInt() and 255) or ((bytes[offset + 1].toInt() and 255) shl 8)

    private fun decodeHex(bytes: ByteArray): ByteArray? {
        if (bytes.size > MAX_HEX_FILE_SIZE || bytes.firstOrNull() != ':'.code.toByte()) return null
        val image = ByteArray(FLASH_SIZE) { 0xff.toByte() }
        var segmentBase = 0
        var end = 0
        var eof = false
        for (line in String(bytes, Charsets.US_ASCII).lineSequence()) {
            if (line.isEmpty()) continue
            if (eof || line.first() != ':' || line.length !in 11..521 || line.length % 2 == 0) return null
            val record = IntArray(line.length / 2)
            for (i in record.indices) {
                val high = line[2 * i + 1].digitToIntOrNull(16) ?: return null
                val low = line[2 * i + 2].digitToIntOrNull(16) ?: return null
                record[i] = (high shl 4) or low
            }
            val count = record[0]
            if (record.size != count + 5 || record.sum() and 0xff != 0) return null
            val address = (record[1] shl 8) or record[2]
            when (record[3]) {
                0x00 -> {
                    val start = segmentBase + address
                    if (start + count > image.size) return null
                    for (i in 0 until count) image[start + i] = record[4 + i].toByte()
                    if (count > 0) end = maxOf(end, start + count)
                }
                0x01 -> {
                    if (count != 0 || address != 0) return null
                    eof = true
                }
                0x02 -> {
                    if (count != 2 || address != 0 || record[5] and 0x0f != 0) return null
                    segmentBase = ((record[4] shl 8) or record[5]) shl 4
                }
                0x03 -> if (count != 4 || address != 0) return null
                else -> return null
            }
        }
        return image.takeIf { eof && end == it.size }
    }

    fun encodeHex(bytes: ByteArray): ByteArray = buildString {
        require(bytes.size == FLASH_SIZE)
        for (offset in bytes.indices step HEX_RECORD_BYTES) {
            // Manager uses an extended segment address of 0x1000 from byte 0x10000.
            if (offset == 0x10000) append(":020000021000EC\r\n")
            val addressHigh = offset ushr 8 and 0xff
            val addressLow = offset and 0xff
            append(':')
            appendHexByte(HEX_RECORD_BYTES)
            appendHexByte(addressHigh)
            appendHexByte(addressLow)
            append("00")
            var sum = HEX_RECORD_BYTES + addressHigh + addressLow
            for (i in offset until offset + HEX_RECORD_BYTES) {
                val byte = bytes[i].toInt() and 0xff
                appendHexByte(byte)
                sum += byte
            }
            appendHexByte(-sum)
            append("\r\n")
        }
        append(":00000001FF\r\n")
    }.toByteArray(Charsets.US_ASCII)

    private fun StringBuilder.appendHexByte(value: Int) {
        append(HEX_DIGITS[value ushr 4 and 0x0f])
        append(HEX_DIGITS[value and 0x0f])
    }

    fun crc16(bytes: ByteArray, start: Int, length: Int): Int {
        var crc = 0xffff
        for (index in start until start + length) {
            crc = crc xor (bytes[index].toInt() and 0xff)
            repeat(8) { crc = if (crc and 1 != 0) (crc ushr 1) xor 0xa001 else crc ushr 1 }
        }
        return crc and 0xffff
    }

    companion object {
        private const val EEPROM_PARAMS_START = 1
        private const val PARAMS_BYTES = 568 - 2 // Include the reserved tail. The checksum belongs to EEPROM.
        private const val VERSION_OFFSET = 112519
        private const val STRUCTURE_VERSION_OFFSET = 129019
        private const val FIRST_EDITOR_VERSION = 0x50
        private const val TAG_OFFSET = 128967
        private const val TAG_SIZE = 52
        private const val FW_DATA_SIZE = 16502
        private const val CODE_DATA_SIZE = 890
        const val IOREM_SIZE = 880
        private const val CODE_OVERLAP = 1024
        const val SLOTS = 49
        const val PLUGS = 108
        const val VALUE_SLOTS = SLOTS * 2 * 2 // normal and inverted INIT words
        const val INIT_PLUGS = VALUE_SLOTS * 2
        const val VALUE_PLUGS = INIT_PLUGS + PLUGS * 2
        private const val IO_INFO = VALUE_PLUGS + PLUGS * 2
        const val OUTPUT_STUB = IO_INFO + SLOTS
        const val INPUT_STUB = OUTPUT_STUB + 2
        const val IO_VERSION = INPUT_STUB + 2
        private const val IOREM_MAJOR_VERSION = 4
        private val FLASH_SIZE = FirmwareMemory.Flash.size
        private const val FW_SIZE_OFFSET = 129020
        private const val CODE_SIZE_OFFSET = 112520
        private const val IOREM_SIZE_OFFSET = 112510
        private const val CONFIG_OFFSET = 112512
        private const val ATMEGA1284_BIT = 1
        const val CRC_OFFSET = 129022
        const val DATA_START = CRC_OFFSET + 2 - FW_DATA_SIZE
        const val IO_START = DATA_START - CODE_DATA_SIZE
        private const val IOREM_VERSION_OFFSET = IO_START + IO_VERSION
        const val MAX_HEX_FILE_SIZE = 524288
        private const val HEX_RECORD_BYTES = 16
        private const val HEX_DIGITS = "0123456789ABCDEF"
    }
}
