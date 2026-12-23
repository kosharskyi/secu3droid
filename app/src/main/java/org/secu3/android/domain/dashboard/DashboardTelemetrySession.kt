package org.secu3.android.domain.dashboard

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flow
import org.secu3.android.connection.Connected
import org.secu3.android.domain.sensors.SensorChartSample
import org.secu3.android.domain.sensors.SensorChartSession
import org.secu3.android.models.sensors.GaugeType
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

internal class DashboardTelemetrySession(layout: DashboardLayout) {
    private val reserve = if (layout.fuelAverageSeconds > 0 &&
        layout.elements.any { it.systemSignal == DashboardSignal.FuelReserve }
    ) DashboardWindow(DashboardSource(GaugeType.FUEL_LEVEL), layout.fuelAverageSeconds * 1000) else null
    private val windows = layout.elements.mapNotNull { it.window }.toSet() + listOfNotNull(reserve)
    private val graphs = layout.elements.filter { it.kind == DashboardKind.Graph }
    private val averagedGraphs = graphs.mapNotNull { it.window }.toSet()
    private val rawGraphs = graphs.filter { it.window == null }.mapNotNull { it.source }.toSet()

    fun observe(samples: Flow<DashboardTelemetry>, charts: SensorChartSession): Flow<DashboardTelemetry> {
        val readings = if (windows.isEmpty()) samples else average(samples)
        if (rawGraphs.isEmpty()) return readings
        return combine(readings, charts.observe()) { latest, snapshot ->
            latest.copy(history = latest.chartReadings(snapshot, rawGraphs))
        }
    }

    private fun average(samples: Flow<DashboardTelemetry>) = flow {
        val buffers = windows.associateWith { Buffer(it, it in averagedGraphs) }
        var previous: TripState? = null
        samples.collect { sample ->
            val trip = sample.trip
            val reset = previous?.startKm != trip.startKm || previous?.startLitres != trip.startLitres
            previous = trip
            val averages = buffers.mapValues { (window, buffer) ->
                if (sample.connection != Connected || sample.packet == null || (reset && window.source.trip)) {
                    buffer.clear()
                }
                buffer.update(sample.sampledAtMillis, sample.value(window.source)?.takeIf(Float::isFinite))
            }
            emit(sample.copy(averages = averages, reserveWindow = reserve))
        }
    }

    private class Buffer(private val window: DashboardWindow, graph: Boolean) {
        private val samples = ArrayDeque<SensorChartSample>()
        private val trace = if (graph) ArrayDeque<SensorChartSample>() else null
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

        fun update(now: Long, value: Float?): DashboardAverage {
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
            if (trace != null) {
                while (trace.isNotEmpty() && trace.first().elapsedMillis < now - SensorChartSession.WINDOW_MILLIS) {
                    trace.removeFirst()
                }
                if (mean != null || trace.isNotEmpty()) {
                    if (trace.lastOrNull()?.elapsedMillis == now) trace.removeLast()
                    trace.addLast(SensorChartSample(now, mean ?: Float.NaN))
                }
            }
            return DashboardAverage(mean, trace?.toList().orEmpty())
        }
    }
}
