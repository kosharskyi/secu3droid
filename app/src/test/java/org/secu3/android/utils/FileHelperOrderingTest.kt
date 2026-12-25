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
package org.secu3.android.utils

import org.junit.Assert.assertEquals
import org.junit.Test
import org.threeten.bp.format.DateTimeFormatter
import java.io.File
import java.nio.file.Files

class FileHelperOrderingTest {
    @Test
    fun validLogsSortFirstByDateAndFallbackFilesByModificationThenName() {
        val root = Files.createTempDirectory("file-helper-order").toFile()
        try {
            val olderValid = File(root, "2026-10-20 10:00:00.csv").apply { writeText("older"); setLastModified(9_000) }
            val newerValid = File(root, "2026-10-22 10:00:00.s3l").apply { writeText("newer"); setLastModified(1_000) }
            val fallbackOlder = File(root, "notes.csv").apply { writeText("notes"); setLastModified(2_000) }
            val fallbackTieZ = File(root, "z-legacy.s3l").apply { writeText("z"); setLastModified(3_000) }
            val fallbackTieA = File(root, "a-legacy.csv").apply { writeText("a"); setLastModified(3_000) }
            val directory = File(root, "2026-10-23 10:00:00").apply { mkdir() }

            val result = orderLogFiles(
                listOf(fallbackOlder, olderValid, directory, fallbackTieZ, newerValid, fallbackTieA),
                DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss"),
            )

            assertEquals(
                listOf(newerValid, olderValid, fallbackTieA, fallbackTieZ, fallbackOlder),
                result,
            )
        } finally {
            root.deleteRecursively()
        }
    }

    @Test
    fun logMimeTypeIsSharedAndCaseInsensitive() {
        assertEquals("text/csv", logFileMimeType(File("trip.CsV")))
        assertEquals("application/octet-stream", logFileMimeType(File("trip.S3L")))
        assertEquals("application/octet-stream", logFileMimeType(File("unknown.bin")))
    }

    @Test
    fun timestampSuffixesUsedForSameSecondSessionsKeepDateOrdering() {
        val root = Files.createTempDirectory("file-helper-suffixed-order").toFile()
        try {
            val base = File(root, "2026-10-22 10:00:00.csv").apply { writeText("base"); setLastModified(1_000) }
            val firstSession = File(root, "2026-10-22 10:00:00_1.csv").apply { writeText("first"); setLastModified(2_000) }
            val older = File(root, "2026-10-20 10:00:00.csv").apply { writeText("older"); setLastModified(9_000) }
            assertEquals(
                listOf(base, firstSession, older),
                orderLogFiles(listOf(base, older, firstSession), DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")),
            )
        } finally {
            root.deleteRecursively()
        }
    }
}
