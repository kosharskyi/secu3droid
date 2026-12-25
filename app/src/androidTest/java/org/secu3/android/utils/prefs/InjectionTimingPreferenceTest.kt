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
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import org.secu3.android.models.InjectionTimingMode
import java.util.UUID

class InjectionTimingPreferenceTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    @Test
    fun unknownTimingValueRemainsStoredAndSetterPersistsCanonicalValue() = runBlocking {
        val fixture = IsolatedUserPrefs(context, UUID.randomUUID().toString())
        try {
            val key = stringPreferencesKey(UserPrefs.INJECTION_TIMING_MODE_KEY)
            fixture.dataStore.edit { it[key] = "future_timing" }
            assertEquals(InjectionTimingMode.Default, fixture.prefs.settings.first().injectionTimingMode)
            assertEquals("future_timing", fixture.dataStore.data.first()[key])
            fixture.prefs.setInjectionTimingMode(InjectionTimingMode.Atdc360)
            assertEquals("atdc_360", fixture.dataStore.data.first()[key])
        } finally {
            fixture.close()
        }
    }
}
