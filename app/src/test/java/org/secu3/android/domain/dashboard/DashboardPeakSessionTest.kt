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

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.secu3.android.connection.Connected
import org.secu3.android.connection.Disconnected
import org.secu3.android.models.InjectionTimingMode
import org.secu3.android.models.packets.input.SensorsPacket
import org.secu3.android.models.sensors.GaugeType

class DashboardPeakSessionTest {
    private val session = DashboardPeakSession()
    private val hold = DashboardPeakHold(DashboardPeakMode.Both)
    private val bar = DashboardElement("a", DashboardKind.Bar, DashboardBounds(0f, 0f, 1f, 1f),
        gauge = GaugeType.EGO_CORR, peakHold = hold)
    private val trip = bar.copy(peakHold = hold.copy(holdSeconds = null))

    private fun configure(vararg layers: DashboardElement, design: String = "first") {
        session.configure(design, layers.toList(), InjectionTimingMode.Default)
    }

    private fun sample(ms: Long, value: Float) =
        DashboardTelemetry(SensorsPacket(lambdaCorr = value), Connected, sampledAtMillis = ms)

    private fun read(ms: Long, value: Float, start: Long? = null) =
        session.update(sample(ms, value), start).peaks.getValue("a")

    @Test fun equalReadingsRearmOnlyTheirOwnDeadlineAndDuplicatesAreIgnored() {
        configure(bar)
        assertEquals(DashboardPeak(-10f, 3000), read(0, -10f).maximum)
        assertEquals(DashboardPeak(0f, 3100), read(100, 0f).maximum)
        assertEquals(DashboardPeak(0f, 3100), read(100, 90f).maximum)
        val both = read(400, 0f)
        assertEquals(DashboardPeak(-10f, 3000), both.minimum)
        assertEquals(DashboardPeak(0f, 3400), both.maximum)
        assertEquals(both, read(2900, -2f))
        assertEquals(both, read(3000, -3f))
        assertEquals(DashboardPeak(-11f, 6100), read(3100, -11f).minimum)
        assertEquals(DashboardPeak(0f, 3400), read(3400, -1f).maximum)
        assertEquals(DashboardPeak(-2f, 6750), read(3750, -2f).maximum)
    }

    @Test fun releaseFollowsTheCurrentValueAndOnlyANewRecordInterruptsIt() {
        configure(bar.copy(peakHold = hold.copy(holdSeconds = 1)))
        val peak = read(0, 100f).maximum
        assertEquals(peak, read(1000, 80f).maximum)
        assertEquals(peak, read(1100, 30f).maximum)
        assertEquals(peak, read(1200, 81f).maximum)
        assertEquals(DashboardPeak(20f, 2350), read(1350, 20f).maximum)
        assertEquals(DashboardPeak(20f, 2350), read(2400, 5f).maximum)
        assertEquals(DashboardPeak(25f, 3500), read(2500, 25f).maximum)
    }

    @Test fun timedRecordsResetOnDataLossOrObservationRestart() {
        for (duration in listOf(1, 3, 5, 10)) {
            val layer = bar.copy(peakHold = DashboardPeakHold(DashboardPeakMode.Maximum, duration))
            configure(layer)
            assertNull(read(0, 50f).minimum)
            assertEquals(duration * 1000L, read(100, 12f).maximum?.releaseAt)
            assertTrue(session.update(DashboardTelemetry(connection = Disconnected), null).peaks.isEmpty())
            assertEquals(5f, read(300, 5f).maximum?.value)
            configure(layer)
            assertEquals(1f, read(400, 1f).maximum?.value)
            assertTrue(session.update(sample(500, Float.NaN), null).peaks.isEmpty())
            assertEquals(0f, read(600, 0f).maximum?.value)
        }
    }

    @Test fun wholeTripSurvivesShortLossAndRestylingButNotAnotherDesignOrTrip() {
        configure(trip)
        assertTrue(session.update(sample(1, 100f), null).peaks.isEmpty())
        read(10, 20f, 10)
        assertTrue(session.update(DashboardTelemetry(connection = Disconnected), 10).peaks.isEmpty())
        configure(trip.copy(barVertical = true, scaleRange = DashboardScaleRange(-5f, 5f)))
        val restored = read(12000, -2f, 10)
        assertEquals(DashboardPeak(20f), restored.maximum)
        assertEquals(DashboardPeak(-2f), restored.minimum)
        assertEquals(DashboardPeak(3f), read(20000, 3f, 20000).maximum)
        configure(trip, design = "copy")
        assertEquals(DashboardPeak(1f), read(20200, 1f, 20000).maximum)
    }

    @Test fun phaseUsesDisplayCoordinatesAndChangingTimingConventionClearsOnlyPhase() {
        val phase = trip.copy(id = "phase", gauge = GaugeType.BEGIN_INJ_PHASE)
        fun update(now: Long, angle: Float) = session.update(
            DashboardTelemetry(SensorsPacket(injTimBegin = angle, lambdaCorr = now.toFloat()),
                Connected, sampledAtMillis = now), 0).peaks
        configure(phase, trip)
        update(1, 180f)
        assertEquals(500f, update(2, 500f)["phase"]?.maximum?.value)
        session.configure("first", listOf(phase, trip), InjectionTimingMode.Btdc360)
        val next = update(3, 500f)
        assertEquals(-220f, next["phase"]?.maximum?.value)
        assertEquals(1f, next["a"]?.minimum?.value)
    }

    @Test fun tripBaselinesAndCalibrationAffectOnlyRelatedPeaks() {
        val litres = trip.copy(id = "fuel", gauge = GaugeType.CONSUMED_FUEL, trip = true)
        val distance = litres.copy(id = "km", gauge = GaugeType.DISTANCE)
        configure(trip, litres, distance)
        fun update(time: Long, state: TripState) =
            session.update(sample(time, time.toFloat()).copy(trip = state), 0).peaks
        val initial = TripState(0f, 0f, odometer = 20f, fuelCounter = 2f)
        update(1, initial)
        val adjusted = update(1, initial.copy(correction = .5f))
        assertEquals(1f, adjusted["fuel"]?.maximum?.value)
        assertEquals(20f, adjusted["km"]?.maximum?.value)
        val reset = update(2, initial.copy(startKm = 20f, startLitres = 2f))
        assertEquals(0f, reset["km"]?.maximum?.value)
        assertEquals(0f, reset["fuel"]?.maximum?.value)
        assertEquals(1f, reset["a"]?.minimum?.value)
    }
}
