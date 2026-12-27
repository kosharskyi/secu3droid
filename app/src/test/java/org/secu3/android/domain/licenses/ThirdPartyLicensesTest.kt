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
package org.secu3.android.domain.licenses

import com.google.gson.Gson
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ThirdPartyLicensesTest {
    private val directory = File("src/main/assets/licenses")
    private val catalog = Gson().fromJson(
        directory.resolve("catalog.json").readText(), Array<ThirdPartyLicenses.Component>::class.java,
    )

    @Test fun catalogContainsLocalDocumentsAndStableIds() {
        assertEquals(catalog.size, catalog.distinctBy { it.id }.size)
        for (item in catalog) {
            assertTrue(item.id.matches(Regex("[a-z0-9-]+")))
            assertTrue(item.name.isNotBlank() && item.license.isNotBlank())
            item.url?.let { assertTrue(it.startsWith("https://")) }
            assertTrue(item.documents.isNotEmpty())
            item.documents.forEach { (path, title) ->
                val file = directory.resolve(path).canonicalFile
                assertTrue(file.startsWith(directory.canonicalFile))
                assertTrue(title.isNotBlank() && file.readText().isNotBlank())
            }
        }
    }

    @Test fun preservesBothRobotoCondensedLicensesAndGroupVersions() {
        val roboto = catalog.single { it.id == "robotocondensed" }
        assertEquals(listOf("robotocondensed.OFL", "robotocondensed.Apache-2.0"), roboto.documents.keys.toList())
        assertTrue(roboto.isFont)
        assertEquals(roboto.version, roboto.displayVersion)
        val mixed = roboto.copy(version = null, modules = listOf("test:a:1", "test:b:2"))
        assertEquals(null, mixed.displayVersion)
        assertEquals("1", mixed.copy(modules = listOf("test:a:1", "test:b:1")).displayVersion)
    }
}
