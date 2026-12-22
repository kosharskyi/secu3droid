package org.secu3.android.domain.dashboard

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flow
import org.secu3.android.domain.sensors.SensorChartSample
import org.secu3.android.domain.sensors.SensorChartSession
import org.secu3.android.models.sensors.GaugeType

internal class DashboardTelemetrySession(layout: DashboardLayout) {
    private val windowMillis = layout.fuelAverageSeconds * 1000L
    private val fuel = DashboardSource(GaugeType.FUEL_LEVEL)
    private val graphs = layout.elements.filter { it.kind == DashboardKind.Graph }.mapNotNull { it.source }.toSet()
    private val rawGraphs = if (windowMillis == 0L) graphs else graphs - fuel

    fun observe(samples: Flow<DashboardTelemetry>, charts: SensorChartSession): Flow<DashboardTelemetry> {
        val readings = if (windowMillis == 0L) samples else averageFuel(samples)
        if (rawGraphs.isEmpty()) return readings
        return combine(readings, charts.observe()) { latest, snapshot ->
            latest.copy(history = latest.history + latest.chartReadings(snapshot, rawGraphs))
        }
    }

    private fun averageFuel(samples: Flow<DashboardTelemetry>) = flow {
        val levels = ArrayDeque<SensorChartSample>()
        val trace = ArrayDeque<SensorChartSample>()
        var sum = 0.0
        samples.collect { sample ->
            val level = sample.value(GaugeType.FUEL_LEVEL)
            if (level == null) {
                levels.clear()
                trace.clear()
                sum = 0.0
                emit(sample)
                return@collect
            }

            // Warning, preference and timeout updates can all repeat the same sensor sample.
            val now = sample.sampledAtMillis
            if (levels.lastOrNull()?.elapsedMillis != now) {
                while (levels.isNotEmpty() && levels.first().elapsedMillis <= now - windowMillis) {
                    sum -= levels.removeFirst().value
                }
                levels.addLast(SensorChartSample(now, level))
                sum += level
                if (fuel in graphs) {
                    while (trace.isNotEmpty() && trace.first().elapsedMillis < now - SensorChartSession.WINDOW_MILLIS) {
                        trace.removeFirst()
                    }
                    trace.addLast(SensorChartSample(now, (sum / levels.size).toFloat()))
                }
            }
            emit(sample.copy(
                averagedFuelLevel = (sum / levels.size).toFloat(),
                history = if (trace.isEmpty()) emptyMap() else mapOf(fuel to trace.toList()),
            ))
        }
    }
}
