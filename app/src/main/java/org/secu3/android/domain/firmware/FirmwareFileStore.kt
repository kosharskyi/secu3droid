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

import android.content.ContentResolver
import android.net.Uri
import android.provider.OpenableColumns
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import javax.inject.Inject
import javax.inject.Singleton

internal enum class FirmwareMemory(val size: Int, val label: String) {
    Flash(131072, "FLASH"), Eeprom(4096, "EEPROM");

    fun supports(format: FirmwareExportFormat): Boolean = this == Flash || format == FirmwareExportFormat.Bin
}

internal enum class FirmwareExportFormat(val extension: String) { Bin("bin"), Hex("hex") }

internal class FirmwareDump(val memory: FirmwareMemory, val bytes: ByteArray)

internal sealed interface FirmwareFileResult {
    sealed class Valid(val memory: FirmwareMemory, val name: String, private val image: ByteArray) : FirmwareFileResult {
        init {
            require(image.size == memory.size)
        }

        fun preparedBytes(): ByteArray = image.copyOf()
    }
    class Flash(val details: FirmwareFileDetails, image: ByteArray) : Valid(FirmwareMemory.Flash, details.name, image)
    class Eeprom(name: String, image: ByteArray) : Valid(FirmwareMemory.Eeprom, name, image)
    data object Invalid : FirmwareFileResult
    data object Unreadable : FirmwareFileResult
}

@Singleton
internal class FirmwareFileStore @Inject constructor(private val firmware: FirmwareImage) {
    suspend fun readForWrite(
        resolver: ContentResolver, uri: Uri, memory: FirmwareMemory,
    ): FirmwareFileResult = withContext(Dispatchers.IO) {
        try {
            val name = displayName(resolver, uri)
            val bytes = readBytes(resolver, uri, memory) ?: return@withContext FirmwareFileResult.Invalid
            when (memory) {
                FirmwareMemory.Flash -> firmware.prepareForWrite(bytes, name)
                FirmwareMemory.Eeprom -> if (bytes.size == memory.size) FirmwareFileResult.Eeprom(name, bytes)
                    else FirmwareFileResult.Invalid
            }
        } catch (_: IOException) {
            FirmwareFileResult.Unreadable
        }
    }

    suspend fun readForEditor(resolver: ContentResolver, uri: Uri): FirmwareInspection? = withContext(Dispatchers.IO) {
        val name = displayName(resolver, uri)
        val bytes = readBytes(resolver, uri, FirmwareMemory.Flash) ?: return@withContext null
        firmware.inspectForEditor(bytes, name)
    }

    private fun readBytes(resolver: ContentResolver, uri: Uri, memory: FirmwareMemory): ByteArray? {
        val limit = if (memory == FirmwareMemory.Flash) FirmwareImage.MAX_HEX_FILE_SIZE else memory.size
        try {
            val input = resolver.openInputStream(uri) ?: throw IOException()
            return input.use { readBounded(it, limit) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: RuntimeException) {
            throw IOException(e)
        }
    }

    suspend fun displayName(resolver: ContentResolver, uri: Uri): String = withContext(Dispatchers.IO) {
        val name = try {
            resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
                val column = it.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (column >= 0 && it.moveToFirst()) it.getString(column) else null
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: RuntimeException) {
            null
        }
        name?.takeIf(String::isNotBlank)
            ?: if (uri.scheme == ContentResolver.SCHEME_FILE) uri.lastPathSegment ?: "firmware" else "firmware"
    }

    suspend fun save(
        resolver: ContentResolver, uri: Uri, dump: FirmwareDump, format: FirmwareExportFormat,
    ): Boolean = withContext(Dispatchers.IO) {
        if (dump.bytes.size != dump.memory.size) return@withContext false
        if (!dump.memory.supports(format)) return@withContext false
        try {
            val bytes = if (format == FirmwareExportFormat.Bin) dump.bytes else firmware.encodeHex(dump.bytes)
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

    fun readBounded(input: InputStream, limit: Int = FirmwareImage.MAX_HEX_FILE_SIZE): ByteArray? {
        val output = ByteArrayOutputStream()
        val buffer = ByteArray(8192)
        while (true) {
            val count = input.read(buffer)
            if (count < 0) break
            if (count == 0) {
                val next = input.read()
                if (next < 0) break
                if (output.size() == limit) return null
                output.write(next)
            } else {
                if (count > limit - output.size()) return null
                output.write(buffer, 0, count)
            }
        }
        return output.toByteArray()
    }
}
