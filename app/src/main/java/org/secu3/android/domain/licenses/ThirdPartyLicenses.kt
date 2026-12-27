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

import android.content.Context
import androidx.annotation.Keep
import com.google.gson.Gson
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Singleton
internal class ThirdPartyLicenses @Inject constructor(@ApplicationContext context: Context) {
    private val assets = context.assets

    @Keep
    data class Component(
        val id: String,
        val name: String,
        val author: String?,
        val url: String?,
        val license: String,
        val documents: Map<String, String>,
        val version: String?,
        val modules: List<String>?,
    ) {
        val isFont get() = modules == null
        val displayVersion get() = version ?: modules?.map { it.substringAfterLast(':') }?.distinct()?.singleOrNull()
    }

    data class Document(val title: String, val paragraphs: List<String>?)

    private val entries by lazy {
        val json = read("catalog.json") ?: return@lazy emptyList()
        Gson().fromJson(json, Array<Component>::class.java).sortedBy { it.name.lowercase() }
    }

    suspend fun catalog() = withContext(Dispatchers.IO) { entries }

    suspend fun documents(component: Component) = withContext(Dispatchers.IO) {
        component.documents.map { (file, title) ->
            // Split long notices at paragraph boundaries so the reader lays out only visible text.
            val text = read(file)
            Document(title, text?.split("\n\n")?.filter { it.isNotBlank() })
        }
    }

    private fun read(file: String): String? = try {
        assets.open("licenses/$file").bufferedReader().use { it.readText() }
    } catch (_: IOException) {
        null
    }
}
