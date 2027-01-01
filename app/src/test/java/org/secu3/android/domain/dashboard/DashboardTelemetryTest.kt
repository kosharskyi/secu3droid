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

import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.last
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.secu3.android.connection.BluetoothLiveness
import org.secu3.android.connection.Connected
import org.secu3.android.connection.Disconnected
import org.secu3.android.domain.sensors.DashboardWarnings
import org.secu3.android.domain.sensors.SensorChartPacketSample
import org.secu3.android.domain.sensors.SensorChartSession
import org.secu3.android.domain.sensors.SensorChartSnapshot
import org.secu3.android.models.packets.input.FirmwareInfoPacket
import org.secu3.android.models.packets.input.SensorsPacket
import org.secu3.android.models.sensors.GaugeType
import org.secu3.android.models.sensors.IndicatorType

class DashboardTelemetryTest {
    @Test
    fun universalOutputsFollowTheirOwnPacketBitAndLoseStateOnDisconnect() {
        val outputs = listOf(
            IndicatorType.UNIV_OUT1, IndicatorType.UNIV_OUT2, IndicatorType.UNIV_OUT3,
            IndicatorType.UNIV_OUT4, IndicatorType.UNIV_OUT5, IndicatorType.UNIV_OUT6,
        )
        for ((index, type) in outputs.withIndex()) {
            val element = DashboardElement("out", DashboardKind.Indicator, DashboardBounds(0f, 0f, 1f, 1f), indicator = type)
            for (mask in 0..63) {
                val live = DashboardTelemetry(SensorsPacket(uniOutput = mask), Connected)
                val expected = if (mask and (1 shl index) != 0) DashboardCondition.Active else DashboardCondition.Inactive
                assertEquals(expected, live.condition(element))
                assertEquals(DashboardCondition.Unavailable, live.copy(connection = Disconnected).condition(element))
            }
        }
    }

    private val unusedCharts = SensorChartSession(emptyFlow(), { error("Unexpected chart subscription") }, System::nanoTime)

    @Test fun pageNeighborsRespectOrderEdgesAndUnlistedDesigns() {
        val pages = DashboardPages(true, listOf("b", "a", "c"))
        assertNull(pages.neighbor("b", false))
        assertNull(pages.neighbor("c", true))
        assertEquals("a", pages.neighbor("b", true))
        assertEquals("c", pages.copy(cyclic = true).neighbor("b", false))
        assertEquals("b", pages.copy(cyclic = true).neighbor("c", true))
        assertEquals("b", pages.neighbor("external", true))
        assertEquals("c", pages.neighbor("external", false))
        assertNull(pages.copy(enabled = false).neighbor("b", true))
        assertNull(pages.copy(designIds = listOf("a")).neighbor("a", true))
    }

    @Test fun pagesShareSamplesButKeepIndependentTripPeaksTimersAndReserveLamps() = runBlocking {
        val layer = DashboardElement("same", DashboardKind.Bar, DashboardBounds(0f, 0f, 1f, 1f),
            gauge = GaugeType.RPM, averageMillis = 1000, peakHold = DashboardPeakHold(DashboardPeakMode.Maximum, null))
        val timer = layer.copy(id = "timer", peakHold = DashboardPeakHold(DashboardPeakMode.Maximum))
        val layouts = mapOf(
            "a" to DashboardLayout(listOf(layer, timer, reserveLamp), fuelAverageSeconds = 0),
            "b" to DashboardLayout(listOf(layer.copy(gauge = GaugeType.TEMPERATURE), timer, reserveLamp), fuelAverageSeconds = 60),
        )
        val samples = MutableStateFlow(DashboardTelemetry())
        val current = MutableStateFlow("a")
        val state = MutableStateFlow(emptyMap<String, DashboardTelemetry>())
        val peaks = mutableMapOf<String, DashboardPeakSession>()
        val job = launch {
            DashboardTelemetrySession(layouts).observePages(samples, unusedCharts, current, peaks,
                org.secu3.android.models.InjectionTimingMode.Default, AutomaticTripSession(), false).collect { state.value = it }
        }
        withTimeout(3000) {
            fun packet(ms: Long, rpm: Int, temp: Float, litres: Float) =
                DashboardTelemetry(SensorsPacket(rpm = rpm, temperature = temp, ftls = litres), Connected, sampledAtMillis = ms)
            samples.value = packet(100, 3000, 33f, 60f)
            state.first { it["a"]?.peaks?.get("same")?.maximum?.value == 3000f }
            samples.value = packet(200, 1000, 95f, 4f)
            state.first { it["b"]?.peaks?.get("same")?.maximum?.value == 95f }
            current.value = "b"
            val switched = state.first { it["b"]?.peaks?.get("timer") != null }
            assertEquals(2000f, switched.getValue("a").value(layer))
            assertEquals(1000f, switched.getValue("b").peaks["timer"]?.maximum?.value)
            assertNull(switched.getValue("a").peaks["timer"])
            for (time in 1200L..5200L step 1000) {
                samples.value = packet(time, 4200, 80f, 4f)
                state.first { it["a"]?.sampledAtMillis == time }
            }
            current.value = "a"
            val back = state.first { it["a"]?.peaks?.get("timer") != null }
            assertEquals(4200f, back.getValue("a").peaks["same"]?.maximum?.value)
            assertEquals(95f, back.getValue("b").peaks["same"]?.maximum?.value)
            assertEquals(DashboardCondition.Active, back.getValue("a").condition(reserveLamp))
            assertEquals(DashboardCondition.Inactive, back.getValue("b").condition(reserveLamp))
        }
        job.cancelAndJoin()
    }

    @Test fun confirmedAlertsUseTheAveragedWindowAndExpireWithoutNewPackets() = runBlocking {
        val limits = DashboardLimits.coolant.copy(advanced = AdvancedLimits(useAverage = true, delayMillis = 500))
        val layer = DashboardElement("temp", DashboardKind.Dial, DashboardBounds(0f, 0f, 1f, 1f),
            gauge = GaugeType.TEMPERATURE, averageMillis = 1000, limits = limits)
        fun sample(time: Long, value: Float) =
            DashboardTelemetry(SensorsPacket(temperature = value), Connected, sampledAtMillis = time)
        val last = sample(500, 98f)
        val readings = DashboardTelemetrySession(DashboardLayout(listOf(layer)))
            .observe(flowOf(sample(0, 104f), last, last.copy(fresh = false)), unusedCharts).toList()
        assertTrue(readings.first().alerts.isEmpty())
        assertEquals(DashboardBand.High, readings[1].alerts["temp"]?.band)
        assertTrue(readings.last().alerts.isEmpty())
    }

    @Test fun tripPeaksSurviveSettingsAndWatchdogRecoveryThenExpireWithSummaryDisabled() = runBlocking {
        val item = DashboardElement("rpm", DashboardKind.Bar, DashboardBounds(0f, 0f, 1f, 1f),
            gauge = GaugeType.RPM, peakHold = DashboardPeakHold(DashboardPeakMode.Maximum, null))
        val link = MutableStateFlow<BluetoothLiveness?>(BluetoothLiveness(1, lastFrameAt = 99))
        val automatic = AutomaticTripSession(timeoutMillis = 300, bluetooth = link)
        val session = DashboardTelemetrySession(DashboardLayout(listOf(item)))
        val samples = MutableStateFlow(DashboardTelemetry())
        val state = MutableStateFlow(DashboardTelemetry())
        val stream = session.observe(samples, unusedCharts, automaticTrip = automatic)
        fun watch() = launch { stream.collect { state.value = it } }
        fun sample(time: Long, rpm: Int) =
            DashboardTelemetry(SensorsPacket(rpm = rpm), Connected, sampledAtMillis = time)
        suspend fun awaitPeak(time: Long, expected: Float?) = withTimeout(2000) {
            state.first { it.sampledAtMillis == time && it.peaks["rpm"]?.maximum?.value == expected }
        }
        val first = watch()
        samples.value = sample(100, 4200)
        awaitPeak(100, 4200f)
        first.cancelAndJoin()
        samples.value = DashboardTelemetry(connection = Disconnected, sampledAtMillis = 200)
        val resumed = watch()
        awaitPeak(200, null)
        withTimeout(2_000) { link.subscriptionCount.first { it > 0 } }
        link.value = BluetoothLiveness(7_000, connectedSince = 1, lastFrameAt = 7_010)
        samples.value = sample(7_100, 1000)
        awaitPeak(7_100, 4200f)
        link.value = null
        awaitPeak(7_100, null)
        assertNull(automatic.summary.value)
        samples.value = sample(7_400, 1300)
        awaitPeak(7_400, 1300f)
        resumed.cancelAndJoin()
    }

    @Test fun sharedSparklineWindowsKeepIndependentPeriodsAndFullGraphsKeepTenSeconds() = runBlocking {
        val graph = graph(GaugeType.RPM, 1000)
        val layers = DashboardSparkline.PERIODS.map { period ->
            graph.copy(id = "raw$period", kind = DashboardKind.Value, averageMillis = 0, roundingStep = 100f,
                sparkline = DashboardSparkline(historySeconds = period))
        }
        val average = layers.last().copy(id = "mean", averageMillis = 1000)
        val samples = flow {
            for (i in 0..610) {
                val sample = DashboardTelemetry(SensorsPacket(rpm = i), Connected, sampledAtMillis = 100L * i)
                emit(sample)
                emit(sample)
            }
        }
        val state = DashboardTelemetrySession(DashboardLayout(layers + average + graph)).observe(samples, unusedCharts).last()
        assertEquals(2, state.averages.size)
        layers.forEach { item ->
            val points = state.trace(item)
            assertEquals(requireNotNull(item.sparkline).historySeconds * 10 + 1, points.size)
            assertEquals(610f, points.last().value)
        }
        assertEquals(101, state.trace(graph).size)
        assertEquals(601, state.trace(average).size)
        assertEquals(605.5f, state.trace(average).last().value)
        assertEquals(state.value(average), state.trace(average).last().value)
    }

    @Test fun sparklinePreservesZeroGapsAndTripCalibrationAndClearsOnDisconnect() = runBlocking {
        val item = graph(GaugeType.VOLTAGE, 0).copy(kind = DashboardKind.Value, sparkline = DashboardSparkline())
        val fuel = item.copy(id = "fuel", gauge = GaugeType.CONSUMED_FUEL, trip = true)
        val layout = DashboardLayout(listOf(item, fuel))
        val trip = TripState(startKm = 0f, startLitres = 2f, fuelCounter = 4f)
        fun sample(time: Long, value: Float, state: TripState = trip) =
            DashboardTelemetry(SensorsPacket(voltage = value), Connected, sampledAtMillis = time, trip = state)
        val results = DashboardTelemetrySession(layout).observe(flowOf(
            sample(0, 0f), sample(100, Float.NaN), sample(200, 14f, trip.copy(correction = 1.5f)),
            sample(200, 14f, trip.copy(startLitres = 4f)), DashboardTelemetry(connection = Disconnected),
            sample(500, 12f),
        ), unusedCharts).toList()
        assertEquals(listOf(0f, Float.NaN, 14f), results[3].trace(item).map { it.value })
        assertEquals(listOf(3f, 3f, 3f), results[2].trace(fuel).map { it.value })
        assertEquals(0f, results[3].trace(fuel).single().value)
        assertTrue(results[4].trace(item).isEmpty())
        assertEquals(12f, results.last().trace(item).single().value)
    }

    @Test fun sparklineAutoScaleIgnoresGapsPadsExtremaAndKeepsConstantSignalsCentered() {
        val spark = DashboardSparkline()
        val sensor = DashboardScaleRange(0f, 100f)
        assertNull(spark.autoRange(floatArrayOf(Float.NaN), sensor))
        assertEquals(DashboardScaleRange(19f, 31f), spark.autoRange(floatArrayOf(20f, Float.NaN, 30f), sensor))
        assertEquals(DashboardScaleRange(-.5f, .5f), spark.autoRange(floatArrayOf(0f, 0f), sensor))
        assertEquals(DashboardScaleRange(-1f, 11f), spark.copy(showZeroLine = true).autoRange(floatArrayOf(10f), sensor))
    }

    @Test fun customSparklineRangeFollowsOnlyTheOriginalSource() {
        val spark = DashboardSparkline(scale = SparklineScale.Custom, range = DashboardScaleRange(0f, 10f))
        val layer = graph(GaugeType.DISTANCE, 0).copy(kind = DashboardKind.Value, sparkline = spark)
        val layout = DashboardLayout(listOf(layer))
        assertEquals(spark, layout.change(layer.copy(fontSize = 25f)).elements.single().sparkline)
        assertEquals(spark.copy(range = null, scale = SparklineScale.Sensor),
            layout.change(layer.copy(trip = true)).elements.single().sparkline)
    }

    @Test fun peaksChooseTheUnroundedRawOrAveragedSourceOnTheSameDashboard() = runBlocking {
        val hold = DashboardPeakHold(DashboardPeakMode.Maximum)
        val raw = DashboardElement("raw", DashboardKind.Bar, DashboardBounds(0f, 0f, .5f, .5f),
            gauge = GaugeType.RPM, averageMillis = 1000, roundingStep = 100f, peakHold = hold)
        val mean = raw.copy(id = "mean", kind = DashboardKind.Dial, peakHold = hold.copy(useAverage = true))
        val samples = flow {
            for ((index, rpm) in listOf(1200, 5002, 1000).withIndex()) {
                emit(DashboardTelemetry(SensorsPacket(rpm = rpm), Connected, sampledAtMillis = index * 100L))
            }
        }
        val state = DashboardTelemetrySession(DashboardLayout(listOf(raw, mean))).observe(samples, unusedCharts).last()
        assertEquals(5002f, state.peaks["raw"]?.maximum?.value)
        assertEquals(3101f, state.peaks["mean"]?.maximum?.value)
    }

    private fun fuelSample(time: Long, litres: Float) =
        DashboardTelemetry(SensorsPacket(ftls = litres, rpm = 1234), Connected, sampledAtMillis = time)

    @Test
    fun speedThresholdSwitchesFuelGroupsAtTheExactSpeed() {
        val hidden = DashboardAppearance(visible = false)
        fun group(gauge: GaugeType) = DashboardLayout().addReadout(DashboardSource(gauge)).first.elements.first()
            .copy(systemSignal = DashboardSignal.SpeedThreshold, unavailable = hidden)
        val hourly = group(GaugeType.FUEL_CONSUMPTION_HOURLY).copy(active = hidden)
        val perDistance = group(GaugeType.FUEL_CONSUMPTION).copy(inactive = hidden)
        for (speed in listOf(0f, 4.9f, 5f, 5.1f)) {
            val live = DashboardTelemetry(SensorsPacket(speed = speed), Connected)
            assertEquals(speed < 5f, hourly.isVisible(live.condition(hourly)))
            assertEquals(speed >= 5f, perDistance.isVisible(live.condition(perDistance)))
            assertEquals(DashboardCondition.Inactive, live.condition(perDistance.copy(speedThresholdKmh = 6)))
        }
        for (missing in listOf(DashboardTelemetry(connection = Connected),
            DashboardTelemetry(SensorsPacket(speed = 10f), Disconnected),
            DashboardTelemetry(SensorsPacket(speed = Float.NaN), Connected))) {
            assertEquals(DashboardCondition.Unavailable, missing.condition(hourly))
            assertTrue(listOf(hourly, perDistance).none { it.isVisible(missing.condition(it)) })
        }
    }

    private fun graph(gauge: GaugeType, millis: Int) = DashboardElement(
        "$gauge-$millis", DashboardKind.Graph, DashboardBounds(0f, 0f, 1f, 1f), gauge = gauge, averageMillis = millis,
    )

    @Test
    fun independentWindowsShareOnlyIdenticalSourcesAndKeepRawReadings() = runBlocking {
        val fast = graph(GaugeType.RPM, 300)
        val slow = graph(GaugeType.RPM, 1000)
        val number = slow.copy(id = "number", kind = DashboardKind.Value, roundingStep = 50f)
        val layout = DashboardLayout(listOf(fast, slow, number))
        fun sample(time: Long, rpm: Int) = DashboardTelemetry(SensorsPacket(rpm = rpm), Connected, sampledAtMillis = time)
        val samples = flowOf(sample(0, 600), sample(100, 900), sample(300, 970), sample(300, 970))
        val last = DashboardTelemetrySession(layout).observe(samples, unusedCharts).toList().last()
        assertEquals(2, last.averages.size)
        assertEquals(970f, last.value(GaugeType.RPM))
        assertEquals(935f, last.value(fast))
        assertEquals(2470f / 3, last.value(number))
        assertEquals(800f, number.rounded(requireNotNull(last.value(number))))
        assertEquals(listOf(600f, 750f, 935f), last.trace(fast).map { it.value })
        assertEquals(last.value(number), last.trace(slow).last().value)
    }

    @Test
    fun recalibrationRescalesOnlyTripFuelIncludingBufferedPointsWithoutNewPackets() = runBlocking {
        val perKm = graph(GaugeType.FUEL_CONSUMPTION, 1000)
        val hourly = graph(GaugeType.FUEL_CONSUMPTION_HOURLY, 1000)
        val total = graph(GaugeType.CONSUMED_FUEL, 1000)
        val used = total.copy(trip = true, id = "used")
        val average = perKm.copy(trip = true, id = "average")
        val fast = average.copy(averageMillis = 300, id = "fast")
        val items = listOf(perKm, hourly, total, used, average, fast)
        fun sample(time: Long, km: Float, litres: Float, factor: Float): DashboardTelemetry {
            val packet = SensorsPacket(distance = km, cons_fuel = litres, speed = 50f).apply {
                inj_ffd = 6f
                inj_ffh = 3f
            }
            val trip = TripState(startKm = 0f, startLitres = 30f, correction = factor).at(packet, null)
            return DashboardTelemetry(packet, Connected, sampledAtMillis = time, trip = trip)
        }
        val first = sample(0, 100f, 36f, 1f)
        val second = sample(100, 200f, 50f, 1f)
        val changed = sample(100, 200f, 50f, 1.1f)
        val results = DashboardTelemetrySession(DashboardLayout(items))
            .observe(flowOf(first, second, changed, second), unusedCharts).toList()
        val live = results[2]
        assertEquals(11f, live.value(requireNotNull(average.source)))
        assertEquals(8.8f, live.value(average))
        assertEquals(14.3f, live.value(used))
        assertEquals(22f, live.trip.fuel)
        assertEquals(200f, live.trip.distance)
        assertEquals(2, live.trace(average).size)
        assertEquals(6.6f, live.trace(average).first().value, 0.00001f)
        assertEquals(live.trace(average), live.trace(fast))
        for (element in listOf(perKm, hourly, total)) {
            assertEquals(results[1].trace(element), live.trace(element))
            assertEquals(results[1].value(element), live.value(element))
        }
        assertEquals(results[1].averages, results.last().averages)
        val snapshot = SensorChartSnapshot(Connected, listOf(
            SensorChartPacketSample(0, requireNotNull(first.packet)),
            SensorChartPacketSample(100, requireNotNull(second.packet)),
        ))
        val chart = live.chartReadings(snapshot, items.mapNotNull { it.source }.toSet())
        for ((source, points) in chart) assertEquals(live.value(source), points.last().value)
    }

    @Test
    fun tripCorrectionAppliesOnceAfterCounterWrap() {
        val trip = TripState(startKm = 99998f, startLitres = 9998f, odometer = 498f,
            fuelCounter = 38f, correction = 1.13f)
        assertEquals(45.2f, requireNotNull(trip.fuel), 0.00001f)
        assertEquals(9.04f, requireNotNull(trip.average), 0.00001f)
        assertNull(trip.copy(odometer = trip.startKm).average)
        assertNull(trip.copy(fuelCounter = null).fuel)
    }

    @Test
    fun stoppedCarBreaksOnlyPerDistanceTraceAndTripResetDropsPriorSamples() = runBlocking {
        val perKm = graph(GaugeType.FUEL_CONSUMPTION, 1000)
        val hourly = graph(GaugeType.FUEL_CONSUMPTION_HOURLY, 1000)
        val trip = graph(GaugeType.DISTANCE, 1000).copy(trip = true)
        fun sample(time: Long, speed: Float, flow: Float, start: Float): DashboardTelemetry {
            val packet = SensorsPacket(speed = speed, distance = 10f).apply { inj_ffd = flow; inj_ffh = flow }
            return DashboardTelemetry(packet, Connected, sampledAtMillis = time, trip = TripState(startKm = start).at(packet, null))
        }
        val samples = flowOf(sample(0, 20f, 9f, 0f), sample(100, 0f, 0f, 0f), sample(200, 5f, 3f, 10f))
        val last = DashboardTelemetrySession(DashboardLayout(listOf(perKm, hourly, trip)))
            .observe(samples, unusedCharts).toList().last()
        assertEquals(listOf(9f, Float.NaN, 3f), last.trace(perKm).map { it.value })
        assertEquals(4f, last.value(hourly))
        assertEquals(0f, last.trace(trip).single().value)
    }

    @Test
    fun thirtyLongWindowsExpireOldSamplesWithoutChartSubscriptions() = runBlocking {
        val items = GaugeType.entries.take(30).map { graph(it, 60000).copy(kind = DashboardKind.Value) }
        val samples = flow {
            for (i in 0..600) emit(DashboardTelemetry(SensorsPacket(rpm = i), Connected, sampledAtMillis = i * 100L))
        }
        val last = DashboardTelemetrySession(DashboardLayout(items)).observe(samples, unusedCharts).last()
        assertEquals(30, last.averages.size)
        assertTrue(last.averages.values.all { it.trace.isEmpty() })
        assertEquals(300.5f, last.value(items.first()))
    }

    @Test
    fun constantPhaseKeepsTheUpperDialEndpoint() = runBlocking {
        val item = graph(GaugeType.END_INJ_PHASE, 300)
        val first = DashboardTelemetry(SensorsPacket(injTimEnd = 720f), Connected)
        val samples = flowOf(first, first.copy(sampledAtMillis = 100))
        val last = DashboardTelemetrySession(DashboardLayout(listOf(item))).observe(samples, unusedCharts).last()
        assertEquals(720f, last.value(item))
    }

    @Test
    fun injectionPhaseAveragesAcrossTheCycleBoundary() = runBlocking {
        val item = graph(GaugeType.BEGIN_INJ_PHASE, 300)
        val samples = flowOf(DashboardTelemetry(SensorsPacket(injTimBegin = 719f), Connected),
            DashboardTelemetry(SensorsPacket(injTimBegin = 1f), Connected, sampledAtMillis = 100))
        val result = DashboardTelemetrySession(DashboardLayout(listOf(item))).observe(samples, unusedCharts).toList().last()
        assertEquals(0f, requireNotNull(result.value(item)), .001f)
    }

    @Test
    fun reserveKeepsItsOwnWindowWhenTheGaugeRespondsFaster() = runBlocking {
        val fuel = graph(GaugeType.FUEL_LEVEL, 300)
        val layout = DashboardLayout(listOf(fuel), fuelAverageSeconds = 5)
            .add(DashboardKind.Icon, null, systemSignal = DashboardSignal.FuelReserve).first
        val samples = flow {
            for (second in 0L..13L) emit(fuelSample(second * 1000, if (second < 5) 12f else 2f))
            // The 5-second mean first falls to 4 L at 8 s.
        }
        val readings = DashboardTelemetrySession(layout).observe(samples, unusedCharts).toList()
        assertEquals(2f, readings[5].value(fuel))
        val lamp = layout.elements.last()
        assertTrue(readings.dropLast(1).all { it.condition(lamp) == DashboardCondition.Inactive })
        assertEquals(DashboardCondition.Active, readings.last().condition(lamp))
    }

    @Test
    fun fuelAverageUsesOnlyNewSamplesAndKeepsGraphAndReserveInSync() = runBlocking {
        val fuel = graph(GaugeType.FUEL_LEVEL, 5000)
        val layout = DashboardLayout(listOf(fuel), fuelAverageSeconds = 5)
            .add(DashboardKind.Icon, null, systemSignal = DashboardSignal.FuelReserve).first
        val lamp = layout.elements.last()
        val first = fuelSample(0, 8f)
        val second = fuelSample(1000, 2f)
        val samples = flowOf(first, second, second.copy(warnings = DashboardWarnings(activeErrorMask = 1 shl 20)),
            fuelSample(4999, 8f), fuelSample(5000, 0f), fuelSample(16000, 7f))
        val readings = DashboardTelemetrySession(layout).observe(samples, unusedCharts).toList()
        assertEquals(listOf(8f, 5f, 5f, 6f, 10f / 3f, 7f), readings.map { it.value(fuel) })
        assertEquals(DashboardCondition.Inactive, readings[1].condition(lamp))
        assertEquals(DashboardCondition.Inactive, readings[3].condition(lamp))
        assertEquals(2f, readings[1].value(GaugeType.FUEL_LEVEL))
        assertEquals(1, readings[1].averages.size)
        for (reading in readings) {
            assertEquals(1234f, reading.value(GaugeType.RPM))
            assertEquals(reading.value(fuel), reading.trace(fuel).last().value)
        }
        assertEquals(2, readings[2].trace(fuel).size)
        assertEquals(1, readings.last().trace(fuel).size)
    }

    @Test
    fun averagedFuelGraphAndRawRpmGraphKeepIndependentTraces() = runBlocking {
        val fuel = graph(GaugeType.FUEL_LEVEL, 10000)
        val rpm = DashboardSource(GaugeType.RPM)
        val layout = DashboardLayout(listOf(fuel), fuelAverageSeconds = 10)
            .add(DashboardKind.Graph, null, rpm).first
        val charts = SensorChartSession(flowOf(Connected), { flowOf(SensorsPacket(ftls = 99f, rpm = 2500)) }, System::nanoTime)
        val samples = flowOf(fuelSample(0, 10f), fuelSample(100, 6f))
        val reading = withTimeout(2000) {
            DashboardTelemetrySession(layout).observe(samples, charts).first { !it.history[rpm].isNullOrEmpty() }
        }
        assertEquals(listOf(10f, 8f), reading.trace(fuel).map { it.value })
        assertEquals(2500f, reading.history.getValue(rpm).single().value)
    }

    @Test
    fun fuelAverageResetsAcrossMissingDataAndHonorsEachInterval() = runBlocking {
        val start = fuelSample(0, 0f)
        val next = fuelSample(100, 12f)
        val raw = flowOf(start, next)
        assertEquals(listOf(start, next), DashboardTelemetrySession(DashboardLayout()).observe(raw, unusedCharts).toList())
        for (seconds in listOf(5, 10, 30, 60)) {
            val fuel = graph(GaugeType.FUEL_LEVEL, seconds * 1000)
            val session = DashboardTelemetrySession(DashboardLayout(listOf(fuel)))
            val stream = flowOf(start, next, fuelSample(seconds * 1000L, 12f),
                next.copy(connection = Disconnected), fuelSample(61000, 4f),
                next.copy(firmware = FirmwareInfoPacket(options = 1 shl 17)), fuelSample(62000, 10f),
                DashboardTelemetry(), fuelSample(63000, 0f))
            assertEquals(listOf(0f, 6f, 12f, null, 4f, null, 10f, null, 0f),
                session.observe(stream, unusedCharts).toList().map { it.value(fuel) })
        }
    }

    private val reserveLamp = DashboardLayout().add(DashboardKind.Icon, null, systemSignal = DashboardSignal.FuelReserve)
        .first.elements.single()

    @Test
    fun reserveUsesFiveContinuousSecondsAndStrictReleaseWithHysteresis() = runBlocking {
        val samples = flow {
            for (time in listOf(0L, 1300, 2800, 4000, 4900, 5000)) emit(fuelSample(time, 5f))
            emit(fuelSample(5100, 5.5f))
            emit(fuelSample(5200, 5.51f))
            for (time in 5300L..9300L step 1000) emit(fuelSample(time, 0f))
            emit(fuelSample(10200, 5.01f))
            for (time in 10300L..15300L step 1000) emit(fuelSample(time, 5f))
        }
        val states = DashboardTelemetrySession(DashboardLayout(listOf(reserveLamp)))
            .observe(samples, unusedCharts).toList().map { it.condition(reserveLamp) }
        assertTrue(states.take(5).all { it == DashboardCondition.Inactive })
        assertEquals(listOf(DashboardCondition.Active, DashboardCondition.Active), states.slice(5..6))
        assertTrue(states.drop(7).dropLast(1).all { it == DashboardCondition.Inactive })
        assertEquals(DashboardCondition.Active, states.last())
    }

    @Test
    fun reserveUsesEachLampsThresholdIncludingZero() = runBlocking {
        assertEquals(DashboardIcon.FuelLevel, reserveLamp.icon)
        assertEquals(0xffffd600L, reserveLamp.active.color)
        val empty = reserveLamp.copy(id = "empty", fuelReserveLitres = 0f)
        val early = reserveLamp.copy(id = "early", fuelReserveLitres = 6.5f)
        val layout = DashboardLayout(listOf(reserveLamp, empty, early))
        val samples = flow {
            for (second in 0L..11L) emit(fuelSample(second * 1000, if (second < 6) 5.01f else 0f))
        }
        val readings = DashboardTelemetrySession(layout).observe(samples, unusedCharts).toList()
        assertEquals(DashboardCondition.Active, readings[5].condition(early))
        assertEquals(DashboardCondition.Inactive, readings[5].condition(reserveLamp))
        assertEquals(DashboardCondition.Inactive, readings[10].condition(empty))
        assertTrue(layout.elements.all { readings.last().condition(it) == DashboardCondition.Active })
    }

    @Test
    fun reserveRestartsAfterGapAndIgnoresRepeatedTimestampsAndTripReset() = runBlocking {
        val samples = flow {
            for (second in 0L..3L) emit(fuelSample(second * 1000, 4f))
            emit(fuelSample(5000, 4f))
            emit(fuelSample(5000, 4f).copy(warnings = DashboardWarnings(activeErrorMask = 1 shl 20)))
            for (second in 6L..10L) emit(fuelSample(second * 1000, 4f).copy(trip = TripState(startKm = 1f)))
        }
        val session = DashboardTelemetrySession(DashboardLayout(listOf(reserveLamp)))
        repeat(2) {
            val readings = session.observe(samples, unusedCharts).toList()
            assertTrue(readings.dropLast(1).all { it.condition(reserveLamp) == DashboardCondition.Inactive })
            assertEquals(DashboardCondition.Active, readings.last().condition(reserveLamp))
        }
    }

    @Test
    fun missingFuelClearsActiveAndPendingReserve() = runBlocking {
        val live = fuelSample(6000, 4f)
        for (missing in listOf(live.copy(packet = null), live.copy(connection = Disconnected),
            live.copy(firmware = FirmwareInfoPacket(options = 1 shl 17)), fuelSample(6000, Float.NaN))) {
            val samples = flow {
                for (second in 0L..5L) emit(fuelSample(second * 1000, 4f))
                emit(missing)
                emit(fuelSample(6100, 4f))
                emit(missing.copy(sampledAtMillis = 7000))
                for (second in 8L..13L) emit(fuelSample(second * 1000, 4f))
            }
            val readings = DashboardTelemetrySession(DashboardLayout(listOf(reserveLamp)))
                .observe(samples, unusedCharts).toList()
            assertEquals(DashboardCondition.Active, readings[5].condition(reserveLamp))
            assertEquals(DashboardCondition.Unavailable, readings[6].condition(reserveLamp))
            assertTrue(!reserveLamp.isVisible(readings[6].condition(reserveLamp)))
            assertEquals(DashboardCondition.Inactive, readings[7].condition(reserveLamp))
            assertEquals(DashboardCondition.Inactive, readings[readings.lastIndex - 1].condition(reserveLamp))
            assertEquals(DashboardCondition.Active, readings.last().condition(reserveLamp))
        }
    }

    @Test
    fun disconnectedAndUnsupportedReadingsAreMissingWhileZeroSpeedIsReal() {
        val packet = SensorsPacket(rpm = 620, speed = 0f, ops = 0f)
        val live = DashboardTelemetry(packet, Connected, firmware = FirmwareInfoPacket(options = 1 shl 17))
        assertEquals(0f, live.value(GaugeType.VEHICLE_SPEED))
        assertNull(live.value(GaugeType.OIL_PRESSURE))
        assertNull(live.copy(connection = Disconnected).value(GaugeType.RPM))
    }

    @Test
    fun graphsKeepTripAndEcuSourcesSeparateAndUseTheSameBaselineAsLiveValues() {
        val raw = DashboardSource(GaugeType.CONSUMED_FUEL)
        val used = raw.copy(trip = true)
        val average = DashboardSource(GaugeType.FUEL_CONSUMPTION, trip = true)
        val distance = DashboardSource(GaugeType.DISTANCE, trip = true)
        val start = SensorsPacket(distance = 500f, cons_fuel = 30f)
        val end = SensorsPacket(distance = 550f, cons_fuel = 34f)
        val trip = TripState(startKm = 500f, startLitres = 30f).at(end, null)
        val live = DashboardTelemetry(end, Connected, trip = trip)
        val snapshot = SensorChartSnapshot(Connected, listOf(
            SensorChartPacketSample(0, start), SensorChartPacketSample(50, end),
        ))
        val sources = setOf(raw, used, average, distance)
        val chart = live.chartReadings(snapshot, sources)
        assertEquals(34f, live.value(raw))
        assertEquals(4f, live.value(used))
        assertEquals(50f, live.value(distance))
        assertEquals(8f, live.value(average))
        assertTrue(chart.getValue(average).first().value.isNaN())
        for (source in sources) assertEquals(live.value(source), chart.getValue(source).last().value)
        val stale = live.copy(trip = trip.at(null, null))
        assertNull(stale.value(used))
        assertTrue(stale.chartReadings(snapshot, sources).getValue(used).isEmpty())
    }

    @Test
    fun resettingAfterCounterWrapExcludesOldSamplesOnlyFromTripGraphs() {
        val before = SensorsPacket(distance = 99999f, cons_fuel = 9999f)
        val now = SensorsPacket(distance = 3f, cons_fuel = 2f)
        val trip = TripState(startKm = 1f, startLitres = 1f).at(now, null)
        val live = DashboardTelemetry(now, Connected, trip = trip)
        val snapshot = SensorChartSnapshot(Connected, listOf(
            SensorChartPacketSample(0, before), SensorChartPacketSample(50, now),
        ))
        val raw = DashboardSource(GaugeType.DISTANCE)
        val distance = raw.copy(trip = true)
        val fuel = DashboardSource(GaugeType.CONSUMED_FUEL, trip = true)
        val chart = live.chartReadings(snapshot, setOf(raw, distance, fuel))
        assertEquals(99999f, chart.getValue(raw).first().value)
        assertTrue(chart.getValue(distance).first().value.isNaN())
        assertTrue(chart.getValue(fuel).first().value.isNaN())
        assertEquals(2f, chart.getValue(distance).last().value)
        assertEquals(1f, chart.getValue(fuel).last().value)
    }

    @Test
    fun chartRetainsAnUnavailableSampleBetweenTwoReadings() {
        val points = listOf(
            SensorsPacket(airtempSensor = 0f).apply { isAddI2Enabled = true },
            SensorsPacket(),
            SensorsPacket(airtempSensor = 3f).apply { isAddI2Enabled = true },
        ).mapIndexed { index, packet -> SensorChartPacketSample(index * 20L, packet) }
        val live = DashboardTelemetry(connection = Connected)
        val readings = live.chartReadings(SensorChartSnapshot(Connected, points), setOf(DashboardSource(GaugeType.IAT)))
            .getValue(DashboardSource(GaugeType.IAT))
        assertEquals(0f, readings[0].value)
        assertTrue(readings[1].value.isNaN())
        assertEquals(3f, readings[2].value)
        assertTrue(live.copy(connection = Disconnected).chartReadings(SensorChartSnapshot(Connected, points), setOf(DashboardSource(GaugeType.IAT))).isEmpty())
    }

    @Test
    fun oilLampUsesTheHeldWarningAndKeepsUnavailableSeparate() {
        val element = DashboardElement("oil", DashboardKind.Icon, DashboardBounds(0f, 0f, .1f, .1f),
            systemSignal = DashboardSignal.OilPressure)
        val live = DashboardTelemetry(SensorsPacket(ops = 5f), Connected, DashboardWarnings(lowOilPressure = true))
        assertEquals(DashboardCondition.Active, live.condition(element))
        val messageOnly = live.copy(warnings = DashboardWarnings(activeErrorMask = 1 shl 20))
        assertEquals(DashboardCondition.Inactive, messageOnly.condition(element))
        assertEquals(DashboardCondition.Active, messageOnly.condition(element.withCondition(errorBit = 20)))
        assertEquals(DashboardCondition.Unavailable, live.copy(connection = Disconnected).condition(element))
    }

    @Test
    fun throttleUsesItsBitOnInjectedFirmwareAndUnsupportedStateIsUnavailable() {
        val live = DashboardTelemetry(SensorsPacket(sensorsFlags = 1 shl 1), Connected,
            firmware = FirmwareInfoPacket(options = 1 shl 28))
        val element = DashboardElement("bit", DashboardKind.Indicator, DashboardBounds(0f, 0f, .1f, .1f),
            indicator = IndicatorType.THROTTLE)
        assertEquals(DashboardCondition.Active, live.condition(element))
        assertEquals(DashboardCondition.Unavailable, live.condition(element.copy(indicator = IndicatorType.FI_FUEL)))
    }

    @Test
    fun errorConditionsUseTheHeldBitIndependentlyOfTheLamp() {
        val layer = DashboardLayout().add(DashboardKind.Text, null).first.elements.single()
        for (bit in 0..25) {
            val bound = layer.withCondition(errorBit = bit)
            val live = DashboardTelemetry(SensorsPacket(), Connected, DashboardWarnings(1 shl bit))
            assertEquals(DashboardCondition.Active, live.condition(bound))
            assertEquals(DashboardCondition.Inactive, live.condition(layer.withCondition(errorBit = (bit + 1) % 26)))
            assertEquals(DashboardCondition.Unavailable, live.copy(packet = null).condition(bound))
            assertEquals(DashboardCondition.Unavailable, live.copy(connection = Disconnected).condition(bound))
            val lampOnly = DashboardTelemetry(SensorsPacket(sensorsFlags = 1 shl 4), Connected)
            assertEquals(DashboardCondition.Inactive, lampOnly.condition(bound))
        }
        val live = DashboardTelemetry(SensorsPacket(), Connected, DashboardWarnings(-1))
        for (bit in listOf(-1, 26, 31, 32)) {
            assertEquals(DashboardCondition.Unavailable, live.condition(layer.copy(errorBit = bit)))
        }
    }
}
