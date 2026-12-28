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
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.secu3.android.connection.Connected
import org.secu3.android.connection.Disconnected
import org.secu3.android.models.InjectionTimingMode
import org.secu3.android.models.packets.input.SensorsPacket
import org.secu3.android.models.sensors.GaugeType

class DashboardLimitSessionTest {
    private val sounds = mutableListOf<DashboardBand>()
    private val once = LimitFeedback(sound = LimitSound.Once)
    private val defaults = AdvancedLimits(2f, warning = once, critical = once)
    private val limits = DashboardLimits(DashboardBand.entries.zip(listOf(30f, 50f, 100f, 110f)) { band, t ->
        DashboardLimit(band, t)
    }, advanced = defaults)
    private val layer = DashboardElement("a", DashboardKind.Value, DashboardBounds(0f, 0f, 1f, 1f),
        gauge = GaugeType.TEMPERATURE, limits = limits)
    private fun session(options: AdvancedLimits = defaults) = DashboardLimitSession(
        DashboardLayout(listOf(layer.copy(limits = limits.copy(advanced = options)))), InjectionTimingMode.Default)
    private fun packet(time: Long, value: Float, rpm: Int = 1000) =
        DashboardTelemetry(SensorsPacket(temperature = value, rpm = rpm), Connected, sampledAtMillis = time)
    private fun DashboardLimitSession.read(t: Long, v: Float, rpm: Int = 1000, active: Boolean = true) =
        applyTo(packet(t, v, rpm), active, sounds::add).alerts["a"]?.band

    @Test fun marginsApplyOnlyAfterEntryAndKeepExactBoundarySemantics() {
        val s = session()
        assertNull(s.read(0, 50f))
        assertEquals(DashboardBand.Low, s.read(100, 49f))
        assertEquals(DashboardBand.Low, s.read(200, 51.9f))
        assertNull(s.read(300, 52f))
        assertEquals(DashboardBand.High, s.read(400, 100f))
        assertEquals(DashboardBand.High, s.read(500, 98f))
        assertNull(s.read(600, 97.9f))
        assertEquals(DashboardBand.CriticalLow, s.read(700, 0f))
        assertEquals(DashboardBand.Low, s.read(800, 32f))
        assertEquals(DashboardBand.CriticalHigh, s.read(900, 110f))
        assertEquals(DashboardBand.CriticalHigh, s.read(1000, 108f))
        assertEquals(DashboardBand.High, s.read(1100, 107f))
        assertEquals(listOf(DashboardBand.Low, DashboardBand.High, DashboardBand.CriticalLow,
            DashboardBand.CriticalHigh), sounds)
    }

    @Test fun debounceAndHoldAreContinuousAndIndependentForEachThreshold() {
        val s = session(defaults.copy(delayMillis = 500, holdMillis = 1000))
        assertNull(s.read(0, 101f))
        assertNull(s.read(300, 99f))
        assertNull(s.read(500, 101f))
        assertNull(s.read(800, 111f))
        assertEquals(DashboardBand.High, s.read(1000, 112f))
        assertEquals(DashboardBand.CriticalHigh, s.read(1300, 111f))
        s.read(1400, 107f)
        s.read(2000, 109f)
        s.read(2100, 103f)
        assertEquals(DashboardBand.CriticalHigh, s.read(3099, 103f))
        assertEquals(DashboardBand.High, s.read(3100, 103f))
        assertNull(s.read(3200, 10f))
        assertEquals(DashboardBand.CriticalLow, s.read(3700, 10f))
    }

    @Test fun gateLossOverridesHoldAndStaleSamplesResetTimers() {
        val gate = LimitCondition(DashboardSource(GaugeType.RPM), LimitComparison.Greater, 800f)
        val s = session(defaults.copy(delayMillis = 500, holdMillis = 3000, condition = gate))
        assertNull(s.read(0, 103f, 800))
        assertNull(s.read(500, 103f))
        assertNull(s.read(2500, 103f))
        assertEquals(DashboardBand.High, s.read(3000, 103f))
        assertNull(s.read(3100, 103f, 800))
        assertNull(s.read(3200, 103f))
        assertTrue(s.applyTo(packet(3200, 103f).copy(fresh = false), true, sounds::add).alerts.isEmpty())
        assertNull(s.read(3800, 103f))
        assertEquals(DashboardBand.High, s.read(4300, 103f))
        assertNull(s.read(4400, Float.NaN))
        assertTrue(s.applyTo(packet(4500, 103f).copy(connection = Disconnected), true, sounds::add).alerts.isEmpty())
        assertFalse(LimitComparison.Less.accepts(10f, 10f))
        assertTrue(LimitComparison.AtLeast.accepts(10f, 10f))
        assertTrue(LimitComparison.AtMost.accepts(10f, 10f))
    }

    @Test fun pageSwitchDoesNotReplayEventsOrRestartRepeatInterval() {
        val s = session(defaults.copy(critical = LimitFeedback(sound = LimitSound.Repeat, repeatMillis = 2000)))
        s.read(0, 115f, active = false)
        s.read(0, 115f)
        s.read(1100, 115f)
        assertTrue(sounds.isEmpty())
        s.read(2000, 115f)
        s.read(2000, 115f)
        s.read(2100, 104f)
        assertEquals(listOf(DashboardBand.CriticalHigh), sounds)
    }

    @Test fun simultaneousAlertsChooseHighestAudibleLevelAndRespectHiddenGroups() {
        val parent = layer.copy(id = "parent", kind = DashboardKind.Group, limits = null, gauge = null,
            systemSignal = DashboardSignal.Connection, active = layer.active.copy(visible = false))
        val second = layer.copy(id = "b", gauge = GaugeType.RPM)
        val third = second.copy(id = "c", parentId = parent.id)
        val s = DashboardLimitSession(DashboardLayout(listOf(layer, second, parent, third)), InjectionTimingMode.Default)
        s.read(0, 103f)
        assertEquals(listOf(DashboardBand.CriticalHigh), sounds)
        val hidden = DashboardLimitSession(DashboardLayout(listOf(layer, parent, third)), InjectionTimingMode.Default)
        hidden.read(0, 103f)
        assertEquals(DashboardBand.High, sounds.last())
        assertEquals(2, sounds.size)
    }

    @Test fun manualResetOnTheSamePacketCancelsHoldOnlyForAffectedLayers() {
        val options = defaults.copy(holdMillis = 3000, condition = LimitCondition(
            DashboardSource(GaugeType.DISTANCE, true), LimitComparison.Greater, 10f))
        val gated = layer.copy(id = "gated", limits = limits.copy(advanced = options))
        val s = DashboardLimitSession(DashboardLayout(listOf(layer, gated)), InjectionTimingMode.Default)
        val sample = packet(0, 103f).copy(trip = TripState(startKm = 0f, odometer = 20f))
        assertEquals(2, s.applyTo(sample, true, sounds::add).alerts.size)
        val reset = sample.copy(trip = sample.trip.copy(startKm = 20f))
        assertEquals(setOf("a"), s.applyTo(reset, true, sounds::add).alerts.keys)
        assertEquals(listOf(DashboardBand.High), sounds)
    }

    @Test fun noOptionalSettingsMatchLegacyBandsForEveryNonemptyThresholdSubset() {
        for (mask in 1..15) {
            val subset = limits.copy(rules = limits.rules.filterIndexed { i, _ -> mask and (1 shl i) != 0 },
                advanced = AdvancedLimits())
            val s = DashboardLimitSession(DashboardLayout(listOf(layer.copy(limits = subset))), InjectionTimingMode.Default)
            for ((i, v) in listOf(0f, 30f, 49f, 50f, 99f, 100f, 110f, 109f, 50f, 0f).withIndex()) {
                assertEquals(subset.match(v)?.band, s.read(i * 100L, v))
            }
        }
        assertTrue(sounds.isEmpty())
    }

    @Test fun averageIsOptionalAndValidationRejectsAmbiguousOrUnsupportedSettings() {
        val averaged = layer.copy(averageMillis = 1000, limits = limits.copy(advanced = defaults.copy(useAverage = true)))
        val s = DashboardLimitSession(DashboardLayout(listOf(averaged)), InjectionTimingMode.Default)
        val sample = packet(0, 120f).copy(averages = mapOf(requireNotNull(averaged.window) to DashboardAverage(85f, emptyList())))
        assertTrue(s.applyTo(sample, true, sounds::add).alerts.isEmpty())
        assertTrue(limits.isValid())
        assertFalse(limits.copy(advanced = defaults.copy(hysteresis = 10f)).isValid())
        assertFalse(limits.copy(advanced = defaults.copy(delayMillis = 42)).isValid())
        assertFalse(limits.copy(advanced = defaults.copy(holdMillis = -1)).isValid())
        assertFalse(limits.copy(advanced = defaults.copy(warning = LimitFeedback(repeatMillis = 0))).isValid())
    }
}
