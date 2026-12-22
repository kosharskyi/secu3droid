package org.secu3.android.domain.dashboard

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.secu3.android.connection.Connected
import org.secu3.android.connection.Disconnected
import org.secu3.android.domain.sensors.DashboardWarnings
import org.secu3.android.domain.sensors.SensorChartPacketSample
import org.secu3.android.domain.sensors.SensorChartSnapshot
import org.secu3.android.models.packets.input.FirmwareInfoPacket
import org.secu3.android.models.packets.input.SensorsPacket
import org.secu3.android.models.sensors.GaugeType
import org.secu3.android.models.sensors.IndicatorType

class DashboardTelemetryTest {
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
