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
    fun disconnectedAndUnsupportedReadingsAreMissingWhileZeroSpeedIsReal() {
        val packet = SensorsPacket(rpm = 620, speed = 0f, ops = 0f)
        val live = DashboardTelemetry(packet, Connected, firmware = FirmwareInfoPacket(options = 1 shl 17))
        assertEquals(0f, live.value(GaugeType.VEHICLE_SPEED))
        assertNull(live.value(GaugeType.OIL_PRESSURE))
        assertNull(live.copy(connection = Disconnected).value(GaugeType.RPM))
    }

    @Test
    fun chartRetainsAnUnavailableSampleBetweenTwoReadings() {
        val points = listOf(
            SensorsPacket(airtempSensor = 0f).apply { isAddI2Enabled = true },
            SensorsPacket(),
            SensorsPacket(airtempSensor = 3f).apply { isAddI2Enabled = true },
        ).mapIndexed { index, packet -> SensorChartPacketSample(index * 20L, packet) }
        val live = DashboardTelemetry(connection = Connected)
        val readings = live.chartReadings(SensorChartSnapshot(Connected, points), setOf(GaugeType.IAT))
            .getValue(GaugeType.IAT)
        assertEquals(0f, readings[0].value)
        assertTrue(readings[1].value.isNaN())
        assertEquals(3f, readings[2].value)
        assertTrue(live.copy(connection = Disconnected).chartReadings(SensorChartSnapshot(Connected, points), setOf(GaugeType.IAT)).isEmpty())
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
