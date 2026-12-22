package org.secu3.android.domain.dashboard

import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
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

    @Test
    fun fuelAverageUsesOnlyNewSamplesAndKeepsGraphAndReserveInSync() = runBlocking {
        val fuel = DashboardSource(GaugeType.FUEL_LEVEL)
        val layout = DashboardLayout(fuelAverageSeconds = 5).add(DashboardKind.Graph, null, fuel).first
            .add(DashboardKind.Icon, null, systemSignal = DashboardSignal.FuelReserve).first
        val lamp = layout.elements.last()
        val first = fuelSample(0, 8f)
        val second = fuelSample(1000, 2f)
        val samples = flowOf(first, second, second.copy(warnings = DashboardWarnings(lowOilPressure = true)),
            fuelSample(4999, 8f), fuelSample(5000, 0f), fuelSample(16000, 7f))
        val readings = DashboardTelemetrySession(layout).observe(samples, unusedCharts).toList()
        assertEquals(listOf(8f, 5f, 5f, 6f, 10f / 3f, 7f), readings.map { it.value(fuel) })
        assertEquals(DashboardCondition.Active, readings[1].condition(lamp))
        assertEquals(DashboardCondition.Inactive, readings[3].condition(lamp))
        assertEquals(2f, readings[1].packet?.ftls)
        for (reading in readings) {
            assertEquals(1234f, reading.value(GaugeType.RPM))
            assertEquals(reading.value(fuel), reading.history.getValue(fuel).last().value)
        }
        assertEquals(2, readings[2].history.getValue(fuel).size)
        assertEquals(1, readings.last().history.getValue(fuel).size)
    }

    @Test
    fun averagedFuelGraphAndRawRpmGraphKeepIndependentTraces() = runBlocking {
        val fuel = DashboardSource(GaugeType.FUEL_LEVEL)
        val rpm = DashboardSource(GaugeType.RPM)
        val layout = DashboardLayout(fuelAverageSeconds = 10).add(DashboardKind.Graph, null, fuel).first
            .add(DashboardKind.Graph, null, rpm).first
        val charts = SensorChartSession(flowOf(Connected), { flowOf(SensorsPacket(ftls = 99f, rpm = 2500)) }, System::nanoTime)
        val samples = flowOf(fuelSample(0, 10f), fuelSample(100, 6f))
        val reading = withTimeout(2000) {
            DashboardTelemetrySession(layout).observe(samples, charts).first { !it.history[rpm].isNullOrEmpty() }
        }
        assertEquals(listOf(10f, 8f), reading.history.getValue(fuel).map { it.value })
        assertEquals(2500f, reading.history.getValue(rpm).single().value)
    }

    @Test
    fun fuelAverageResetsAcrossMissingDataAndHonorsEachInterval() = runBlocking {
        val start = fuelSample(0, 0f)
        val next = fuelSample(100, 12f)
        val raw = flowOf(start, next)
        assertEquals(listOf(start, next), DashboardTelemetrySession(DashboardLayout()).observe(raw, unusedCharts).toList())
        for (seconds in listOf(5, 10, 30, 60)) {
            val session = DashboardTelemetrySession(DashboardLayout(fuelAverageSeconds = seconds))
            val stream = flowOf(start, next, fuelSample(seconds * 1000L, 12f),
                next.copy(connection = Disconnected), fuelSample(61000, 4f),
                next.copy(firmware = FirmwareInfoPacket(options = 1 shl 17)), fuelSample(62000, 10f),
                DashboardTelemetry(), fuelSample(63000, 0f))
            assertEquals(listOf(0f, 6f, 12f, null, 4f, null, 10f, null, 0f),
                session.observe(stream, unusedCharts).toList().map { it.value(GaugeType.FUEL_LEVEL) })
        }
    }

    @Test
    fun fuelReserveUsesTheUnroundedReadingAndEachLampsThreshold() {
        val lamp = DashboardLayout().add(DashboardKind.Icon, null, systemSignal = DashboardSignal.FuelReserve)
            .first.elements.single()
        assertEquals(DashboardIcon.FuelLevel, lamp.icon)
        assertEquals(0xffffd600L, lamp.active.color)
        val live = DashboardTelemetry(SensorsPacket(ftls = 5f), Connected)
        assertEquals(DashboardCondition.Active, live.condition(lamp))
        assertEquals(DashboardCondition.Inactive, live.copy(packet = SensorsPacket(ftls = 5.01f)).condition(lamp))
        assertEquals(DashboardCondition.Active, live.copy(packet = SensorsPacket(ftls = 0f)).condition(lamp))
        assertEquals(DashboardCondition.Inactive, live.condition(lamp.copy(fuelReserveLitres = 4.9f)))
        assertEquals(DashboardCondition.Active, live.condition(lamp.copy(fuelReserveLitres = 6.5f)))
        for (missing in listOf(live.copy(packet = null), live.copy(connection = Disconnected),
            live.copy(firmware = FirmwareInfoPacket(options = 1 shl 17)))) {
            assertEquals(DashboardCondition.Unavailable, missing.condition(lamp))
            assertTrue(!lamp.isVisible(missing.condition(lamp)))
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
        assertEquals(DashboardCondition.Inactive, live.copy(warnings = DashboardWarnings()).condition(element))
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
}
