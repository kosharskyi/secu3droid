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
package org.secu3.android.domain.ltft

import org.secu3.android.domain.firmware.FirmwareFileStore
import org.secu3.android.domain.firmware.FirmwareImage
import org.secu3.android.domain.firmware.FirmwareMemory
import android.content.ContentResolver
import android.net.Uri
import android.provider.DocumentsContract
import java.nio.charset.Charset
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
internal class LtftVeEditor @Inject constructor(
    private val firmware: FirmwareImage,
    private val files: FirmwareFileStore,
) {
    class Image internal constructor(
        val isFlash: Boolean,
        val setNames: List<String>,
        internal val bytes: ByteArray,
    )

    enum class Source { Ltft1, Ltft2, Average }

    enum class Format(val extension: String) { Bin("bin"), Hex("hex") }

    sealed interface ReadResult {
        data class Opened(val image: Image) : ReadResult
        data object Invalid : ReadResult
        data object Failed : ReadResult
    }

    fun parse(bytes: ByteArray): Image? {
        val flash = firmware.parse(bytes)
        if (flash != null) {
            if ((firmware.config(flash) and (1L shl FUEL_INJECTION_BIT)) == 0L) return null
            return Image(true, (0 until SET_COUNT).map { decodeName(flash, FLASH_SET_NAME_BASES[it]) }, flash)
        }
        if (bytes.size != FirmwareMemory.Eeprom.size || !hasMagic(bytes)) return null
        if (readU16(bytes, EEPROM_PARAMS_CRC_OFFSET) != firmware.crc16(bytes, EEPROM_PARAMS_START, EEPROM_PARAMS_CRC_OFFSET - EEPROM_PARAMS_START) ||
            readU16(bytes, EEPROM_TABLES_CRC_OFFSET) != firmware.crc16(bytes, EEPROM_TABLES_START, EEPROM_TABLES_CRC_OFFSET - EEPROM_TABLES_START)
        ) return null
        return Image(false, listOf(decodeName(bytes, EEPROM_TABLES_START)), bytes.copyOf())
    }

    fun apply(
        image: Image,
        setIndex: Int,
        source: Source,
        tables: List<List<Float>>,
        format: Format = Format.Bin,
    ): ByteArray {
        require(image.isFlash || format == Format.Bin) { "EEPROM images use BIN format" }
        require(setIndex in image.setNames.indices) { "Set index is out of range" }
        require(tables.size == 2 && tables.all { it.size == VE_CELL_COUNT }) { "Expected two LTFT tables with 256 cells each" }
        require(tables.all { row -> row.all { it.isFinite() } }) { "LTFT values must be finite" }

        val bytes = image.bytes.copyOf()
        val veStart = if (image.isFlash) FLASH_VE_BASES[setIndex] else EEPROM_VE_START
        for (i in 0 until VE_CELL_COUNT) {
            val trim = when (source) {
                Source.Ltft1 -> tables[0][i]
                Source.Ltft2 -> tables[1][i]
                Source.Average -> (tables[0][i] + tables[1][i]) / 2.0f
            }
            val current = readPacked12(bytes, veStart, i) / VE_SCALE
            val adjusted = (current + current * trim / 100.0f).coerceIn(VE_MIN, VE_MAX)
            writePacked12(bytes, veStart, i, (adjusted * VE_SCALE + 0.5f).toInt())
        }
        if (image.isFlash) firmware.updateCrc(bytes)
        else putU16(bytes, EEPROM_TABLES_CRC_OFFSET, firmware.crc16(bytes, EEPROM_TABLES_START, EEPROM_TABLES_CRC_OFFSET - EEPROM_TABLES_START))
        return if (format == Format.Hex) firmware.encodeHex(bytes) else bytes
    }

    suspend fun read(resolver: ContentResolver, uri: Uri): ReadResult {
        return withContext(Dispatchers.IO) {
            try {
                val input = resolver.openInputStream(uri) ?: return@withContext ReadResult.Failed
                val bytes = input.use(files::readBounded) ?: return@withContext ReadResult.Invalid
                parse(bytes)?.let(ReadResult::Opened) ?: ReadResult.Invalid
            } catch (e: CancellationException) {
                throw e
            } catch (_: IOException) {
                ReadResult.Failed
            } catch (_: SecurityException) {
                ReadResult.Failed
            } catch (_: IllegalArgumentException) {
                ReadResult.Failed
            }
        }
    }

    suspend fun write(
        resolver: ContentResolver,
        uri: Uri,
        image: Image,
        setIndex: Int,
        source: Source,
        tables: List<List<Float>>,
        format: Format = Format.Bin,
    ): Boolean {
        return withContext(Dispatchers.IO) {
            val modifiedBytes = try {
                apply(image, setIndex, source, tables, format)
            } catch (_: IllegalArgumentException) {
                return@withContext false
            }
            val saved = try {
                resolver.openOutputStream(uri, "wt")?.use { it.write(modifiedBytes) } != null
            } catch (e: CancellationException) {
                deleteFailedDocument(resolver, uri)
                throw e
            } catch (_: IOException) {
                false
            } catch (_: SecurityException) {
                false
            } catch (_: IllegalArgumentException) {
                false
            }
            if (!saved) deleteFailedDocument(resolver, uri)
            saved
        }
    }

    private fun deleteFailedDocument(resolver: ContentResolver, uri: Uri) {
        if (uri.scheme != ContentResolver.SCHEME_CONTENT) return
        try {
            DocumentsContract.getDocumentId(uri)
            DocumentsContract.deleteDocument(resolver, uri)
        } catch (_: Exception) {
            // Best effort only; preserve the original write failure.
        }
    }

    private fun hasMagic(bytes: ByteArray) = bytes.copyOfRange(bytes.size - MAGIC.size, bytes.size).contentEquals(MAGIC)

    private fun decodeName(bytes: ByteArray, start: Int): String {
        val nameBytes = bytes.copyOfRange(start, start + NAME_SIZE)
        val length = nameBytes.indexOf(0).let { if (it < 0) nameBytes.size else it }
        return String(nameBytes, 0, length, WINDOWS_OEM).trim()
    }

    private fun readPacked12(bytes: ByteArray, start: Int, index: Int): Int {
        val offset = start + index + (index shr 1)
        val first = bytes[offset].toInt() and 0xff
        val second = bytes[offset + 1].toInt() and 0xff
        return if (index and 1 == 0) first or ((second and 0x0f) shl 8) else (first ushr 4) or (second shl 4)
    }

    private fun writePacked12(bytes: ByteArray, start: Int, index: Int, value: Int) {
        val offset = start + index + (index shr 1)
        if (index and 1 == 0) {
            bytes[offset] = value.toByte()
            bytes[offset + 1] = ((bytes[offset + 1].toInt() and 0xf0) or ((value ushr 8) and 0x0f)).toByte()
        } else {
            bytes[offset] = ((bytes[offset].toInt() and 0x0f) or ((value and 0x0f) shl 4)).toByte()
            bytes[offset + 1] = (value ushr 4).toByte()
        }
    }

    private fun readU16(bytes: ByteArray, offset: Int) = (bytes[offset].toInt() and 0xff) or ((bytes[offset + 1].toInt() and 0xff) shl 8)
    private fun putU16(bytes: ByteArray, offset: Int, value: Int) {
        bytes[offset] = value.toByte()
        bytes[offset + 1] = (value ushr 8).toByte()
    }

    companion object {
        private const val SET_COUNT = 4
        private const val VE_CELL_COUNT = 256
        private const val VE_SCALE = 2048.0f
        private const val VE_MIN = 0.01f
        private const val VE_MAX = 1.99f
        private const val NAME_SIZE = 16
        private const val EEPROM_PARAMS_START = 1
        private const val EEPROM_PARAMS_CRC_OFFSET = 567
        private const val EEPROM_TABLES_START = 587
        private const val EEPROM_VE_START = 907
        private const val EEPROM_TABLES_CRC_OFFSET = 3418
        private const val FUEL_INJECTION_BIT = 28
        private val FLASH_SET_NAME_BASES = intArrayOf(117635, 120468, 123301, 126134)
        private val FLASH_VE_BASES = intArrayOf(117955, 120788, 123621, 126454)
        private val MAGIC = byteArrayOf('1'.code.toByte(), '2'.code.toByte(), '8'.code.toByte(), '4'.code.toByte())
        private val WINDOWS_OEM: Charset = Charset.forName("IBM866")
    }
}
