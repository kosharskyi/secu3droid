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

import org.secu3.android.connection.Connected
import org.secu3.android.models.InjectionTimingMode
import org.secu3.android.models.sensors.GaugeType

/** One instance per observed page, including pages currently outside the viewport. */
internal class DashboardLimitSession(layout: DashboardLayout, private val timing: InjectionTimingMode) {
    private val instruments = layout.elements.mapNotNull { layer ->
        val options = layer.limits?.advanced ?: return@mapNotNull null
        val parent = layer.parentId?.let { id -> layout.elements.find { it.id == id } }
        Instrument(layer, parent, options)
    }
    private var previous: TripState? = null
    private var lastTime: Long? = null
    private var alerts = emptyMap<String, DashboardLimit>()

    fun applyTo(sample: DashboardTelemetry, active: Boolean, onSound: (DashboardBand) -> Unit): DashboardTelemetry {
        if (instruments.isEmpty()) return sample
        val now = sample.sampledAtMillis
        val last = lastTime
        val trip = sample.trip
        val old = previous
        val reset = old != null && (old.startKm != trip.startKm || old.startLitres != trip.startLitres)
        val calibrated = old != null && old.correction != trip.correction
        if (sample.packet == null || !sample.fresh || sample.connection != Connected) {
            instruments.forEach { it.clear() }
            lastTime = null
            alerts = emptyMap()
            return sample
        }
        if (!trip.storageError) previous = trip
        // Page switches and chart emissions may deliver the same packet again.
        if (now == last && !reset && !calibrated) return sample.copy(alerts = alerts)
        val gap = last != null && (now < last || now - last >= 2000)
        lastTime = now
        var sound: DashboardBand? = null
        alerts = buildMap {
            for (item in instruments) {
                if (gap || item.affected(reset, calibrated)) item.clear()
                val match = item.update(sample) ?: continue
                put(item.layer.id, match)
                if (item.due && active && (sound == null || match.band.critical)) sound = match.band
            }
        }
        sound?.let(onSound)
        return sample.copy(alerts = alerts)
    }

    private fun reading(sample: DashboardTelemetry, source: DashboardSource, average: DashboardWindow? = null): Float? {
        val raw = if (average == null) sample.value(source) else sample.averages[average]?.value
        if (raw == null || !raw.isFinite()) return null
        return when (source.gauge) {
            GaugeType.BEGIN_INJ_PHASE, GaugeType.END_INJ_PHASE -> timing.transform(raw)
            else -> raw
        }
    }

    private inner class Instrument(
        val layer: DashboardElement,
        val parent: DashboardElement?,
        val options: AdvancedLimits,
    ) {
        private val source = requireNotNull(layer.source)
        private val average = layer.window.takeIf { options.useAverage }
        private val thresholds = requireNotNull(layer.limits).rules.map(::Threshold)
        private var previousBand: DashboardBand? = null
        private var repeatAt = 0L
        var due = false
            private set

        fun affected(reset: Boolean, calibrated: Boolean): Boolean {
            fun changed(input: DashboardSource) = input.trip &&
                (reset || calibrated && input.gauge != GaugeType.DISTANCE)
            return changed(source) || options.condition?.source?.let(::changed) == true
        }

        fun clear() {
            thresholds.forEach { it.clear() }
            previousBand = null
            due = false
        }

        fun update(sample: DashboardTelemetry): DashboardLimit? {
            val now = sample.sampledAtMillis
            val value = reading(sample, source, average)
            val enabled = options.condition?.let {
                val other = reading(sample, it.source)
                other != null && it.operator.accepts(other, it.threshold)
            } ?: true
            if (!enabled || value == null) {
                clear()
                return null
            }
            val direction = thresholds.firstOrNull { it.rule.exceeded(value) }?.rule?.band?.low
            var selected: DashboardLimit? = null
            for (threshold in thresholds) {
                val rule = threshold.rule
                if (direction != null && rule.band.low != direction) threshold.clear()
                else if (threshold.update(value, now, options) && (selected == null || rule.band.critical)) selected = rule
            }
            val old = previousBand
            previousBand = selected?.band
            val band = selected?.band ?: return null
            val feedback = options.feedback(band)
            val changed = old != band
            val activation = changed && (old == null || old.low != band.low || band.critical)
            val repeat = feedback.sound == LimitSound.Repeat && !changed && now >= repeatAt
            if (changed || repeat) repeatAt = now + feedback.repeatMillis
            due = feedback.sound != LimitSound.Off && (activation || repeat) &&
                layer.isVisible(sample.condition(layer)) && (parent == null || parent.isVisible(sample.condition(parent)))
            return selected
        }
    }

    private class Threshold(val rule: DashboardLimit) {
        private var active = false
        private var since: Long? = null

        fun clear() {
            active = false
            since = null
        }

        fun update(value: Float, now: Long, options: AdvancedLimits): Boolean {
            val exceeded = rule.exceeded(value, if (active) options.hysteresis else 0f)
            if (active == exceeded) since = null
            else {
                val start = since ?: now.also { since = it }
                val wait = if (active) options.holdMillis else options.delayMillis
                if (now - start >= wait) {
                    active = exceeded
                    since = null
                }
            }
            return active
        }
    }
}
