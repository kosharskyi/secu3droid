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

import org.secu3.android.models.InjectionTimingMode
import org.secu3.android.models.sensors.GaugeType

internal data class DashboardPeak(val value: Float, val releaseAt: Long? = null) {
    companion object {
        const val RETURN_MS = 350L
    }
}

internal data class DashboardPeaks(val minimum: DashboardPeak?, val maximum: DashboardPeak?)

// One instance per Dashboard back stack entry. Timed records are local to an observation.
internal class DashboardPeakSession {
    private var designId: String? = null
    private var tripStart: Long? = null
    private var records = emptyMap<String, Record>()
    private var previousTrip: TripState? = null

    fun configure(id: String, elements: List<DashboardElement>, timing: InjectionTimingMode) {
        val old = if (designId == id) records else emptyMap()
        designId = id
        records = elements.associate { element ->
            val hold = requireNotNull(element.peakHold)
            val source = requireNotNull(element.source)
            val phase = source.gauge == GaugeType.BEGIN_INJ_PHASE || source.gauge == GaugeType.END_INJ_PHASE
            val mode = timing.takeIf { phase }
            val window = element.window.takeIf { hold.useAverage }
            val previous = old[element.id]?.takeIf {
                hold.holdSeconds == null && it.hold.holdSeconds == null && it.hold.mode == hold.mode &&
                    it.source == source && it.window == window && it.timing == mode
            }
            element.id to (previous ?: Record(source, window, mode, hold))
        }
    }

    fun update(sample: DashboardTelemetry, start: Long?, active: Boolean = true): DashboardTelemetry {
        val trip = sample.trip
        val last = previousTrip
        val reset = sample.packet != null && !trip.storageError && last != null &&
            (last.startKm != trip.startKm || last.startLitres != trip.startLitres)
        val calibrated = sample.packet != null && !trip.storageError && last != null && last.correction != trip.correction
        if (!trip.storageError && sample.packet != null) previousTrip = trip
        val values = buildMap {
            for ((id, record) in records) {
                val wholeTrip = record.hold.holdSeconds == null
                if (!active && !wholeTrip) {
                    record.clear()
                    continue
                }
                val source = record.source
                if (wholeTrip && start != tripStart ||
                    source.trip && (reset || calibrated && source.gauge != GaugeType.DISTANCE)) record.clear()
                if (wholeTrip && (start == null || sample.sampledAtMillis < start)) continue
                val value = if (record.window == null) sample.value(source) else sample.averages[record.window]?.value
                if (value == null || !value.isFinite()) {
                    if (!wholeTrip) record.clear()
                    continue
                }
                put(id, record.update(record.timing?.transform(value) ?: value, sample.sampledAtMillis))
            }
        }
        tripStart = start
        return sample.copy(peaks = values)
    }

    private class Record(
        val source: DashboardSource,
        val window: DashboardWindow?,
        val timing: InjectionTimingMode?,
        val hold: DashboardPeakHold,
    ) {
        private var lastTime: Long? = null
        private var peaks = DashboardPeaks(null, null)

        fun clear() {
            lastTime = null
            peaks = DashboardPeaks(null, null)
        }

        fun update(value: Float, now: Long): DashboardPeaks {
            if (now == lastTime) return peaks
            lastTime = now
            val until = hold.holdSeconds?.let { now + it * 1000L }
            fun next(old: DashboardPeak?, maximum: Boolean): DashboardPeak {
                // Keep a single record through the return so a falling signal cannot revive an older peak.
                val expired = old?.releaseAt?.let { now >= it + DashboardPeak.RETURN_MS } == true
                return if (old == null || expired || (if (maximum) value >= old.value else value <= old.value)) {
                    DashboardPeak(value, until)
                } else old
            }
            peaks = DashboardPeaks(
                if (hold.mode == DashboardPeakMode.Maximum) null else next(peaks.minimum, false),
                if (hold.mode == DashboardPeakMode.Minimum) null else next(peaks.maximum, true),
            )
            return peaks
        }
    }
}
