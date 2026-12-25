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

import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test
import java.util.UUID

class ParameterSettingsPrefsTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    @Test
    fun defaultsAndSavedDensityPairAreCoherentAndValidated(): Unit = runBlocking {
        val fixture = IsolatedUserPrefs(context, UUID.randomUUID().toString())
        val storeJob = SupervisorJob()
        val prefs = ParameterSettingsPrefs(fixture.dataStore, CoroutineScope(storeJob + Dispatchers.IO))
        try {
            assertEquals(
                FuelDensities(.710f, .536f),
                withTimeout(5_000) { prefs.settings.first { it != null } },
            )
            assertEquals(.72f, prefs.parseDensity("0,72"))
            assertEquals(.72f, prefs.parseDensity("0.72"))
            assertNull(prefs.parseDensity("0.19"))
            assertNull(prefs.parseDensity("2.01"))

            prefs.save(.72f, .54f)
            assertEquals(FuelDensities(.72f, .54f), prefs.settings.value)
            assertThrows(IllegalArgumentException::class.java) { runBlocking { prefs.save(.1f, .54f) } }
        } finally {
            storeJob.cancelAndJoin()
            fixture.close()
        }
    }
}
