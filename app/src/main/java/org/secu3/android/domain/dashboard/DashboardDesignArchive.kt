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
package org.secu3.android.domain.dashboard

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.google.gson.Strictness
import com.google.gson.stream.JsonReader
import com.google.gson.stream.JsonToken
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.DataInputStream
import java.io.File
import java.io.IOException
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
internal class DashboardDesignArchive @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val repository: DashboardLayoutRepository,
) {
    data class Design(val name: String, val layout: DashboardLayout, val icons: Map<String, ByteArray>)

    suspend fun export(uri: Uri, id: String, defaultName: String) = withContext(Dispatchers.IO) {
        val design = repository.exportSnapshot(id, defaultName)
        require(design.name.length <= MAX_NAME)
        val json = JsonObject().apply {
            addProperty("version", 1)
            addProperty("name", design.name)
            add("layout", repository.encodeLayout(design.layout))
        }.toString().toByteArray()
        require(json.size <= MAX_JSON && design.layout.elements.size <= MAX_ELEMENTS)
        val stream = context.contentResolver.openOutputStream(uri, "wt") ?: throw IOException("No output")
        ZipOutputStream(stream.buffered()).use { zip ->
            zip.putNextEntry(ZipEntry("design.json"))
            zip.write(json)
            for ((key, bytes) in design.icons) {
                zip.putNextEntry(ZipEntry("icons/$key.png"))
                zip.write(bytes)
            }
        }
    }

    suspend fun read(uri: Uri, external: Boolean = false): Design = withContext(Dispatchers.IO) {
        val resolver = context.contentResolver
        if (external) {
            require(uri.scheme == "content" && !uri.authority.isNullOrBlank())
            if (uri.lastPathSegment?.endsWith(".s3dd", ignoreCase = true) != true && resolver.getType(uri) != MIME) {
                val name = resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
                    if (it.moveToFirst()) it.getString(0) else null
                }
                require(name?.endsWith(".s3dd", ignoreCase = true) == true)
            }
        }
        // A provider can return a non-seekable pipe. ZipFile also checks for a central directory.
        val file = File.createTempFile("design-", ".s3dd", context.cacheDir)
        try {
            val input = resolver.openInputStream(uri) ?: throw IOException("No input")
            input.use {
                file.outputStream().use { output ->
                    val buffer = ByteArray(16384)
                    var size = 0L
                    while (true) {
                        val count = input.read(buffer)
                        if (count < 0) break
                        size += count
                        require(size <= DashboardLayoutRepository.MAX_ICONS + MAX_JSON + 1024 * 1024)
                        output.write(buffer, 0, count)
                    }
                }
            }
            ZipFile(file).use { zip ->
                require(zip.size() in 1..MAX_ELEMENTS + 1)
                val text = readEntry(zip, "design.json", MAX_JSON).decodeToString(throwOnInvalidSequence = true)
                val document = JsonReader(text.reader()).use { reader ->
                    reader.strictness = Strictness.STRICT
                    reader.nestingLimit = 16
                    JsonParser.parseReader(reader).asJsonObject.also { require(reader.peek() == JsonToken.END_DOCUMENT) }
                }
                require(document["version"].toString() == "1")
                val name = document["name"].asJsonPrimitive
                require(name.isString && name.asString.length <= MAX_NAME && repository.isValidDesignName(name.asString))
                val json = document["layout"].asJsonObject
                require(json["elements"].asJsonArray.size() <= MAX_ELEMENTS)
                val layout = repository.decode(json.toString())
                val keys = layout.elements.mapNotNull { it.customIcon }.toSet()
                require(zip.size() == keys.size + 1)
                var remaining = DashboardLayoutRepository.MAX_ICONS
                val icons = keys.associateWith { key ->
                    val bytes = readEntry(zip, "icons/$key.png", minOf(remaining, DashboardLayoutRepository.MAX_PNG))
                    remaining -= bytes.size
                    repository.validateIcon(bytes)
                    bytes
                }
                Design(name.asString, layout, icons)
            }
        } finally {
            file.delete()
        }
    }

    private fun readEntry(zip: ZipFile, path: String, limit: Int): ByteArray {
        val entry = zip.getEntry(path) ?: throw IOException("Missing entry")
        require(entry.name == path && entry.size in 1L..limit.toLong())
        val bytes = ByteArray(entry.size.toInt())
        zip.getInputStream(entry).use { input ->
            DataInputStream(input).readFully(bytes)
            require(input.read() == -1)
        }
        require(CRC32().apply { update(bytes) }.value == entry.crc)
        return bytes
    }

    companion object {
        const val MIME = "application/vnd.secu3droid.dashboard"
        const val MAX_NAME = 1024
        private const val MAX_JSON = 2 * 1024 * 1024
        private const val MAX_ELEMENTS = 1024
    }
}
