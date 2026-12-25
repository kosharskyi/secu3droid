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
package org.secu3.android.utils.prefs

import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import org.secu3.android.R
import java.util.UUID

class UserPrefsAppearanceTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    @Test
    fun legacyBooleanAppliesOnlyWhenExplicitAppearanceKeyIsMissing() = runBlocking {
        val fixture = IsolatedUserPrefs(context, UUID.randomUUID().toString())
        try {
            val appearanceKey = stringPreferencesKey(context.getString(R.string.pref_appearance_mode_key))
            val legacyKey = booleanPreferencesKey(context.getString(R.string.pref_night_mode_key))
            fixture.dataStore.edit { it[legacyKey] = false }
            assertEquals(AppearanceMode.Light, fixture.prefs.settings.first().appearanceMode)
            fixture.dataStore.edit {
                it[legacyKey] = true
                it[appearanceKey] = "future_theme"
            }
            val settings = fixture.prefs.settings.first()
            assertEquals(AppearanceMode.System, settings.appearanceMode)
            assertEquals("future_theme", fixture.dataStore.data.first()[appearanceKey])
            fixture.dataStore.edit { it.remove(appearanceKey) }
            assertEquals(AppearanceMode.Dark, fixture.prefs.settings.first().appearanceMode)
        } finally {
            fixture.close()
        }
    }

    @Test
    fun appearanceWritesAreObservedAsSettingsSnapshots() = runBlocking {
        val fixture = IsolatedUserPrefs(context, UUID.randomUUID().toString())
        try {
            assertEquals(AppearanceMode.System, fixture.prefs.settings.first().appearanceMode)
            fixture.prefs.setAppearanceMode(AppearanceMode.Dark)
            assertEquals(AppearanceMode.Dark, fixture.prefs.settings.first().appearanceMode)
        } finally {
            fixture.close()
        }
    }
}
