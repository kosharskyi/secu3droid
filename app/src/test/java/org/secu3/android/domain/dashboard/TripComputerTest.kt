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

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.*
import org.junit.Test
import org.secu3.android.connection.Connected
import org.secu3.android.models.packets.input.SensorsPacket
import java.io.IOException

class TripComputerTest {
    private val store = object : DataStore<Preferences> {
        override val data = MutableStateFlow(emptyPreferences())
        override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences): Preferences =
            transform(data.value).also { data.value = it }
    }
    private val computer = TripComputer(store)

    @Test
    fun silentConnectedAdapterCompletesAfterManualTripReadingsExpire() = runBlocking {
        val session = AutomaticTripSession()
        val samples = computer.observe(
            flowOf(SensorsPacket(rpm = 900, distance = 100f, cons_fuel = 5f)),
            flowOf(Connected), flowOf(null),
        )
        val start = System.nanoTime()
        val monitor = launch { session.monitor(samples) }
        try {
            val summary = withTimeout(10_000) { session.summary.filterNotNull().first() }
            assertTrue(System.nanoTime() - start >= 4_990_000_000L)
            assertEquals(0L, summary.durationMillis)
            assertEquals(0f, summary.trip.distance)
            assertEquals(0f, summary.trip.fuel)
            assertEquals(emptyPreferences(), store.data.value)
        } finally {
            monitor.cancelAndJoin()
        }
    }

    @Test
    fun coefficientAndAmountsRejectInvalidInput() {
        for (invalid in listOf("", " ", "0", "-1", "NaN", "Infinity", "1,1.2", "1e0", "1f")) {
            assertNull(computer.positiveAmount(invalid))
        }
        assertEquals(0.5f, computer.parseCorrection("0,500"))
        assertEquals(1.5f, computer.parseCorrection(" 1.5 "))
        assertEquals(1.111f, computer.parseCorrection("1,1109"))
        assertNull(computer.parseCorrection("0.4999"))
        assertNull(computer.parseCorrection("1,5001"))
        assertNull(computer.calculateCorrection(1f, 0.0, 40.0))
        assertNull(computer.calculateCorrection(1f, 40.0, -1.0))
        assertNull(computer.calculateCorrection(1f, 50.0, 10.0))
        assertNull(computer.calculateCorrection(1f, 10.0, 50.0))
    }

    @Test
    fun recalibrationUsesTheAlreadyCorrectedReading() {
        assertEquals(1.110f, computer.calculateCorrection(1f, 36.04, 40.0))
        assertEquals(1.124f, computer.calculateCorrection(1.110f, 39.5, 40.0))
        assertEquals(1.124f, computer.calculateCorrection(1.124f, 40.0, 40.0))
        assertEquals(1.110f, computer.calculateCorrection(1.124f, 40.5, 40.0))
    }

    @Test
    fun cannotOverwriteANewerCalibration() = runBlocking {
        assertEquals(1f, computer.correction.first())
        assertTrue(computer.saveCorrection(1f, 1.13f))
        assertFalse(computer.saveCorrection(1f, 1.1f))
        assertEquals(1.13f, TripComputer(store).correction.first())
        assertTrue(computer.saveCorrection(1.13f, 1f))
    }

    @Test
    fun failedReadDoesNotOfferDefaultAsCurrentFactor() = runBlocking {
        val failing = object : DataStore<Preferences> by store {
            override val data = flow<Preferences> { throw IOException() }
        }
        assertNull(TripComputer(failing).correction.first())
    }
}
