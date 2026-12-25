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

import android.content.ContentResolver
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
internal class LtftMapExport @Inject constructor() {
    fun tsv(corrections: List<Float>, rows: IntRange, columns: IntRange, locale: Locale): String =
        buildString { appendRows(corrections, rows, columns, '\t', locale) }

    fun csv(corrections: List<Float>, rpmAxis: List<Int>, decimalSeparator: Char): String = buildString {
        val axis = 0 until LtftMapsSession.AXIS_SIZE
        val locale = if (decimalSeparator == ',') Locale.GERMANY else Locale.ROOT
        appendRows(corrections, axis, axis, ';', locale)
        append(rpmAxis.joinToString(";"))
    }

    suspend fun writeCsv(resolver: ContentResolver, uri: Uri, csv: String): Boolean = withContext(Dispatchers.IO) {
        try {
            val stream = resolver.openOutputStream(uri, "wt") ?: return@withContext false
            stream.bufferedWriter(Charsets.UTF_8).use { it.write(csv) }
            true
        } catch (_: IOException) {
            false
        } catch (_: SecurityException) {
            false
        }
    }

    private fun StringBuilder.appendRows(
        corrections: List<Float>,
        rows: IntRange,
        columns: IntRange,
        separator: Char,
        locale: Locale,
    ) {
        for (row in rows.last downTo rows.first) {
            for (column in columns) {
                if (column != columns.first) append(separator)
                append(String.format(locale, "%.1f", corrections[row * LtftMapsSession.AXIS_SIZE + column]))
            }
            append("\r\n")
        }
    }
}
