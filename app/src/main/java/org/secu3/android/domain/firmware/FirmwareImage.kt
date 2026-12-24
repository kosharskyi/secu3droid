package org.secu3.android.domain.firmware

import android.content.ContentResolver
import android.net.Uri
import android.provider.OpenableColumns
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

internal enum class FirmwareExportFormat(val extension: String) { Bin("bin"), Hex("hex") }

internal data class FirmwareFileDetails(
    val name: String,
    val format: String,
    val size: Int,
    val tag: String,
    val version: String?,
    val storedCrc: Int,
    val calculatedCrc: Int,
    val options: Int?,
) {
    val crcVerified: Boolean get() = storedCrc == calculatedCrc
}

internal sealed interface FirmwareFileResult {
    class Valid(val details: FirmwareFileDetails, private val image: ByteArray) : FirmwareFileResult {
        fun preparedBytes(): ByteArray = image.copyOf()
    }
    data object Invalid : FirmwareFileResult
    data object Unreadable : FirmwareFileResult
}

@Singleton
internal class FirmwareImage @Inject constructor() {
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

    suspend fun readForWrite(resolver: ContentResolver, uri: Uri): FirmwareFileResult = withContext(Dispatchers.IO) {
        try {
            val displayName = try {
                resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
                    val column = it.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (column >= 0 && it.moveToFirst()) it.getString(column) else null
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: RuntimeException) {
                null
            }
            val name = displayName?.takeIf(String::isNotBlank)
                ?: if (uri.scheme == ContentResolver.SCHEME_FILE) uri.lastPathSegment ?: "firmware" else "firmware"
            val input = resolver.openInputStream(uri) ?: throw IOException()
            val bytes = input.use(::readBounded) ?: return@withContext FirmwareFileResult.Invalid
            prepareForWrite(bytes, name)
        } catch (e: CancellationException) {
            throw e
        } catch (_: IOException) {
            FirmwareFileResult.Unreadable
        } catch (_: SecurityException) {
            FirmwareFileResult.Unreadable
        } catch (_: IllegalArgumentException) {
            FirmwareFileResult.Unreadable
        }
    }

    suspend fun save(resolver: ContentResolver, uri: Uri, image: ByteArray, format: FirmwareExportFormat): Boolean =
        withContext(Dispatchers.IO) {
            if (image.size != FLASH_SIZE) return@withContext false
            try {
                val bytes = if (format == FirmwareExportFormat.Bin) image else encodeHex(image)
                val output = resolver.openOutputStream(uri, "wt") ?: return@withContext false
                output.use { it.write(bytes) }
                true
            } catch (e: CancellationException) {
                throw e
            } catch (_: IOException) {
                false
            } catch (_: RuntimeException) {
                false
            }
        }

    fun readBounded(input: java.io.InputStream): ByteArray? {
        val output = java.io.ByteArrayOutputStream()
        val buffer = ByteArray(8192)
        while (true) {
            val count = input.read(buffer)
            if (count < 0) break
            if (count == 0) {
                val next = input.read()
                if (next < 0) break
                if (output.size() == MAX_HEX_FILE_SIZE) return null
                output.write(next)
            } else {
                if (count > MAX_HEX_FILE_SIZE - output.size()) return null
                output.write(buffer, 0, count)
            }
        }
        return output.toByteArray()
    }

    internal fun prepareForWrite(bytes: ByteArray, name: String): FirmwareFileResult {
        val isBinary = when {
            name.endsWith(".bin", ignoreCase = true) -> true
            name.endsWith(".hex", ignoreCase = true) || name.endsWith(".a90", ignoreCase = true) -> false
            else -> bytes.size == FLASH_SIZE && hasPlatformMarker(bytes)
        }
        if (isBinary && bytes.size != FLASH_SIZE) return FirmwareFileResult.Invalid
        val image = if (isBinary) bytes.copyOf() else decodeHex(bytes) ?: return FirmwareFileResult.Invalid
        if (!hasPlatformMarker(image)) return FirmwareFileResult.Invalid
        val knownLayout = hasKnownLayout(image)
        if (knownLayout && !hasPlatformOption(image)) return FirmwareFileResult.Invalid

        val storedCrc = readU16(image, CRC_OFFSET)
        updateCrc(image)
        val tag = if (knownLayout) {
            String(image, TAG_OFFSET, TAG_SIZE, charset("IBM866")).substringBefore('\u0000').trim()
        } else ""
        val version = if (knownLayout) {
            val packed = image[VERSION_OFFSET].toInt() and 255
            "${packed ushr 4}.${packed and 15}"
        } else null
        val details = FirmwareFileDetails(
            name, if (isBinary) "BIN" else "HEX", image.size, tag, version,
            storedCrc = storedCrc,
            calculatedCrc = readU16(image, CRC_OFFSET),
            options = if (knownLayout) config(image).toInt() else null,
        )
        return FirmwareFileResult.Valid(details, image)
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
            transferIoAssignments(ecu, source - CODE_DATA_SIZE, bytes, target - CODE_DATA_SIZE)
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
                assign(value, index + SLOTS * 4)
                break
            }
        }
    }

    fun updateCrc(bytes: ByteArray) {
        require(bytes.size == FLASH_SIZE)
        val crc = crc16(bytes, 0, CRC_OFFSET)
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
        private const val VERSION_OFFSET = 112519
        private const val TAG_OFFSET = 128967
        private const val TAG_SIZE = 52
        private const val FW_DATA_SIZE = 16502
        private const val CODE_DATA_SIZE = 890
        private const val IOREM_SIZE = 880
        private const val CODE_OVERLAP = 1024
        private const val SLOTS = 49
        private const val PLUGS = 108
        private const val INIT_PLUGS = 4 * SLOTS * 2
        private const val VALUE_PLUGS = INIT_PLUGS + PLUGS * 2
        private const val OUTPUT_STUB = VALUE_PLUGS + PLUGS * 2 + SLOTS
        private const val INPUT_STUB = OUTPUT_STUB + 2
        private const val IOREM_MAJOR_VERSION = 4
        private const val FLASH_SIZE = 131072
        private const val FW_SIZE_OFFSET = 129020
        private const val CODE_SIZE_OFFSET = 112520
        private const val IOREM_SIZE_OFFSET = 112510
        private const val IOREM_VERSION_OFFSET = 112509
        private const val CONFIG_OFFSET = 112512
        private const val ATMEGA1284_BIT = 1
        private const val CRC_OFFSET = 129022
        const val MAX_HEX_FILE_SIZE = 524288
        private const val HEX_RECORD_BYTES = 16
        private const val HEX_DIGITS = "0123456789ABCDEF"
    }
}
