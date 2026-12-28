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

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import org.secu3.android.models.InjectionTimingMode
import org.secu3.android.connection.Connected
import org.secu3.android.domain.sensors.SensorChartSample
import org.secu3.android.domain.sensors.SensorChartSession
import org.secu3.android.models.sensors.GaugeType
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

internal class DashboardTelemetrySession(private val layouts: Map<String, DashboardLayout>) {
    constructor(layout: DashboardLayout) : this(mapOf(DashboardLayoutRepository.DEFAULT_DESIGN_ID to layout))

    private val elements = layouts.values.flatMap { it.elements }
    private val thresholds = layouts.mapValues { (_, layout) ->
        layout.elements.filter { it.systemSignal == DashboardSignal.FuelReserve }.map { it.reserveThreshold }.toSet()
    }.filterValues { it.isNotEmpty() }
    private val reserves = thresholds.keys.associateWith { id ->
        val seconds = layouts.getValue(id).fuelAverageSeconds
        if (seconds > 0) DashboardWindow(DashboardSource(GaugeType.FUEL_LEVEL), seconds * 1000) else null
    }
    private val windows = elements.mapNotNull { it.traceWindow }.toSet() + reserves.values.filterNotNull()
    private val graphs = elements.filter { it.kind == DashboardKind.Graph }
    private val historyMillis = buildMap<DashboardWindow, Long> {
        for (layer in elements) {
            val window = layer.traceWindow ?: continue
            val duration = layer.sparkline?.historySeconds?.times(1000L)
                ?: if (layer.kind == DashboardKind.Graph) SensorChartSession.WINDOW_MILLIS else continue
            put(window, maxOf(get(window) ?: 0L, duration))
        }
    }
    private val calibratedWindows = windows.filterTo(mutableSetOf()) {
        it.source.trip && (it.source.gauge == GaugeType.CONSUMED_FUEL || it.source.gauge == GaugeType.FUEL_CONSUMPTION)
    }
    private val rawGraphs = graphs.filter { it.window == null }.mapNotNull { it.source }.toSet()

    private val instruments = layouts.mapValues { (_, layout) -> layout.elements.filter { it.peakHold != null } }
        .filterValues { it.isNotEmpty() }

    fun observe(
        samples: Flow<DashboardTelemetry>,
        charts: SensorChartSession,
        automaticTrip: AutomaticTripSession = AutomaticTripSession(),
    ): Flow<DashboardTelemetry> {
        val id = layouts.keys.single()
        return observePages(samples, charts, kotlinx.coroutines.flow.flowOf(id), mutableMapOf(),
            InjectionTimingMode.Default, automaticTrip, false).map { it.getValue(id) }
    }

    fun observePages(
        samples: Flow<DashboardTelemetry>,
        charts: SensorChartSession,
        active: Flow<String>,
        peaks: MutableMap<String, DashboardPeakSession>,
        timingMode: InjectionTimingMode,
        automaticTrip: AutomaticTripSession,
        showSummary: Boolean,
        onSound: (DashboardBand) -> Unit = {},
    ): Flow<Map<String, DashboardTelemetry>> = flow {
        val needsTrip = elements.any { it.peakHold != null && it.peakHold.holdSeconds == null }
        coroutineScope {
            if (showSummary || needsTrip) launch { automaticTrip.monitor(samples, showSummary) }
            else automaticTrip.clear()
            peaks.keys.retainAll(instruments.keys)
            instruments.forEach { (id, layers) ->
                peaks.getOrPut(id) { DashboardPeakSession() }.configure(id, layers, timingMode)
            }
            val limits = layouts.mapValues { (_, layout) -> DashboardLimitSession(layout, timingMode) }
            val lamps = thresholds.mapValues { (id, levels) -> Reserve(levels, reserves[id]) }
            val processed = if (windows.isEmpty()) samples else process(samples)
            val readings = withCharts(processed, charts)
            fun pages(sample: DashboardTelemetry, current: String, start: Long?) = layouts.keys.associateWith { id ->
                val reading = lamps[id]?.applyTo(sample) ?: sample
                val page = peaks[id]?.update(reading, start, current == id) ?: reading
                limits.getValue(id).applyTo(page, current == id, onSound)
            }
            // A single cold flow must retain every sample, even with finite replay sources.
            val results = when {
                layouts.size == 1 && !needsTrip -> readings.map { pages(it, layouts.keys.first(), null) }
                needsTrip -> combine(readings, active, automaticTrip.startedAt, ::pages)
                else -> combine(readings, active) { sample, id -> pages(sample, id, null) }
            }
            emitAll(results)
        }
    }

    private fun withCharts(readings: Flow<DashboardTelemetry>, charts: SensorChartSession): Flow<DashboardTelemetry> {
        if (rawGraphs.isEmpty()) return readings
        return combine(readings, charts.observe()) { latest, snapshot ->
            latest.copy(history = latest.chartReadings(snapshot, rawGraphs))
        }
    }

    private fun process(samples: Flow<DashboardTelemetry>) = flow {
        val buffers = windows.associateWith { Buffer(it, historyMillis[it] ?: 0L) }
        var previous: TripState? = null
        samples.collect { sample ->
            val trip = sample.trip
            val reset = previous?.startKm != trip.startKm || previous?.startLitres != trip.startLitres
            previous = trip
            // Keep the window and trace in ECU units so a calibration edit can rescale old points.
            val rawTrip = if (calibratedWindows.isEmpty() || trip.correction == 1f) trip else trip.copy(correction = 1f)
            val averages = buffers.mapValues { (window, buffer) ->
                if (sample.connection != Connected || sample.packet == null || (reset && window.source.trip)) {
                    buffer.clear()
                }
                val source = window.source
                val calibrated = window in calibratedWindows
                val value = if (calibrated) rawTrip.value(source.gauge).takeIf { sample.connection == Connected }
                    else sample.value(source)
                buffer.update(sample.sampledAtMillis, value?.takeIf(Float::isFinite), if (calibrated) trip.correction else 1f)
            }
            emit(sample.copy(averages = averages))
        }
    }

    private class Reserve(private val thresholds: Set<Float>, private val reserve: DashboardWindow?) {
        private val lowSince = mutableMapOf<Float, Long>()
        private var reserveActive = emptyMap<Float, Boolean>()
        private var lastFuelSample: Long? = null

        fun applyTo(sample: DashboardTelemetry): DashboardTelemetry {
            val level = if (reserve == null) sample.value(GaugeType.FUEL_LEVEL) else sample.averages[reserve]?.value
            val now = sample.sampledAtMillis
            val last = lastFuelSample
            if (level == null) {
                lowSince.clear()
                reserveActive = emptyMap()
                lastFuelSample = null
            } else if (now != last) {
                if (last != null && now - last >= RESERVE_GAP_MS) lowSince.clear()
                lastFuelSample = now
                reserveActive = thresholds.associateWith { threshold ->
                    if (level > threshold) lowSince.remove(threshold)
                    if (reserveActive[threshold] == true) level <= threshold + RESERVE_HYSTERESIS_L
                    else level <= threshold && now - lowSince.getOrPut(threshold) { now } >= RESERVE_DELAY_MS
                }
            }
            return sample.copy(reserveActive = reserveActive)
        }
    }

    private companion object {
        const val RESERVE_DELAY_MS = 5_000L
        const val RESERVE_GAP_MS = 2_000L
        const val RESERVE_HYSTERESIS_L = 0.5f
    }

    private class Buffer(private val window: DashboardWindow, private val historyMillis: Long) {
        private val samples = ArrayDeque<SensorChartSample>()
        private val trace = if (historyMillis > 0) ArrayDeque<SensorChartSample>() else null
        private val phase = window.source.gauge == GaugeType.BEGIN_INJ_PHASE || window.source.gauge == GaugeType.END_INJ_PHASE
        private var sum = 0.0
        private var sine = 0.0

        fun clear() {
            trace?.clear()
            clearSamples()
        }

        private fun clearSamples() {
            samples.clear()
            sum = 0.0
            sine = 0.0
        }

        private fun accumulate(value: Float, sign: Int) {
            if (phase) {
                val angle = value * PI / 360.0
                sum += sign * cos(angle)
                sine += sign * sin(angle)
            } else sum += sign * value.toDouble()
        }

        fun update(now: Long, value: Float?, factor: Float): DashboardAverage {
            if (window.millis == 0) return record(now, value, factor)
            if (value == null) {
                clearSamples()
            } else if (samples.lastOrNull()?.elapsedMillis != now) {
                // A warning or preference change can repeat the current packet.
                while (samples.isNotEmpty() && samples.first().elapsedMillis <= now - window.millis) {
                    accumulate(samples.removeFirst().value, -1)
                }
                samples.addLast(SensorChartSample(now, value))
                accumulate(value, 1)
            }
            val mean = when {
                samples.isEmpty() -> null
                samples.size == 1 -> samples.first().value
                !phase -> (sum / samples.size).toFloat()
                // Opposite phases have no unique circular mean.
                sum * sum + sine * sine < 1e-20 -> samples.last().value
                else -> {
                    val degrees = ((atan2(sine, sum) * 360.0 / PI + 720.0) % 720.0).toFloat()
                    if (degrees == 0f && value == 720f) 720f else degrees
                }
            }
            return record(now, mean, factor)
        }

        private fun record(now: Long, mean: Float?, factor: Float): DashboardAverage {
            if (trace != null) {
                while (trace.isNotEmpty() && trace.first().elapsedMillis < now - historyMillis) {
                    trace.removeFirst()
                }
                if (mean != null || trace.isNotEmpty()) {
                    if (trace.lastOrNull()?.elapsedMillis == now) trace.removeLast()
                    // Bound memory even if a producer briefly exceeds the dashboard sampling rate.
                    if (trace.size > historyMillis / 50L) trace.removeFirst()
                    trace.addLast(SensorChartSample(now, mean ?: Float.NaN))
                }
            }
            val history = when {
                trace == null -> emptyList()
                factor == 1f -> trace.toList()
                else -> trace.map { it.copy(value = it.value * factor) }
            }
            return DashboardAverage(mean?.times(factor), history)
        }
    }
}
