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
import org.secu3.android.connection.ConnectionState
import org.secu3.android.domain.sensors.DashboardWarnings
import org.secu3.android.domain.sensors.SensorChartSession
import org.secu3.android.domain.sensors.SensorChartSample
import org.secu3.android.domain.sensors.SensorChartSnapshot
import org.secu3.android.models.packets.input.FirmwareInfoPacket
import org.secu3.android.models.packets.input.SensorsPacket
import org.secu3.android.models.sensors.GaugeType
import org.secu3.android.models.sensors.IndicatorType

internal data class DashboardWindow(val source: DashboardSource, val millis: Int)

internal data class DashboardAverage(val value: Float?, val trace: List<SensorChartSample>)

internal data class DashboardTelemetry(
    val packet: SensorsPacket? = null,
    val connection: ConnectionState? = null,
    val warnings: DashboardWarnings = DashboardWarnings(),
    val firmware: FirmwareInfoPacket? = null,
    val history: Map<DashboardSource, List<SensorChartSample>> = emptyMap(),
    val trip: TripState = TripState(),
    val sampledAtMillis: Long = 0L,
    val averages: Map<DashboardWindow, DashboardAverage> = emptyMap(),
    val peaks: Map<String, DashboardPeaks> = emptyMap(),
    val fresh: Boolean = true,
    val alerts: Map<String, DashboardLimit> = emptyMap(),
    val reserveActive: Map<Float, Boolean> = emptyMap(),
) {
    fun value(type: GaugeType): Float? {
        val current = packet?.takeIf { connection == Connected } ?: return null
        return reading(type, current)
    }

    fun value(source: DashboardSource): Float? =
        if (source.trip) trip.value(source.gauge).takeIf { connection == Connected } else value(source.gauge)

    fun value(element: DashboardElement): Float? {
        val window = element.window ?: return element.source?.let(::value)
        return averages[window]?.value
    }

    fun trace(element: DashboardElement): List<SensorChartSample> {
        val window = element.traceWindow ?: return history[element.source].orEmpty()
        val trace = averages[window]?.trace.orEmpty()
        val duration = element.sparkline?.historySeconds?.times(1000L) ?: SensorChartSession.WINDOW_MILLIS
        val left = (trace.lastOrNull()?.elapsedMillis ?: return emptyList()) - duration
        if (trace.first().elapsedMillis >= left) return trace
        val index = trace.binarySearchBy(left) { it.elapsedMillis }
        return trace.subList(if (index < 0) index.inv() else index, trace.size)
    }

    private fun inBand(gauge: GaugeType, band: DashboardBand): Boolean? =
        value(gauge)?.let { DashboardLimits.defaults(gauge)?.match(it)?.band == band }

    fun condition(element: DashboardElement): DashboardCondition {
        val data = packet?.takeIf { connection == Connected }
        val active: Boolean? = when (element.systemSignal) {
            DashboardSignal.Connection -> connection?.let { if (it == Connected) data?.let { true } else false }
            DashboardSignal.OilPressure -> data?.takeUnless { firmware?.isSecu3T == true }?.let { warnings.lowOilPressure }
            DashboardSignal.HotCoolant -> inBand(GaugeType.TEMPERATURE, DashboardBand.High)
            DashboardSignal.Overheat -> inBand(GaugeType.TEMPERATURE, DashboardBand.CriticalHigh)
            DashboardSignal.LowVoltage -> inBand(GaugeType.VOLTAGE, DashboardBand.Low)
            DashboardSignal.CriticalVoltage -> inBand(GaugeType.VOLTAGE, DashboardBand.CriticalLow)
            DashboardSignal.HotOil -> inBand(GaugeType.OTS, DashboardBand.High)
            DashboardSignal.CriticalOilTemperature -> inBand(GaugeType.OTS, DashboardBand.CriticalHigh)
            DashboardSignal.SpeedThreshold -> value(GaugeType.VEHICLE_SPEED)?.let { it >= element.speedThreshold }
            DashboardSignal.FuelReserve -> reserveActive[element.reserveThreshold]
            DashboardSignal.Knock -> value(GaugeType.KNOCK_RETARD)?.let { it > 0f }
            null -> when {
                element.errorBit != null -> data?.let { warnings.errorActive(element.errorBit) }
                else -> element.indicator?.let { type -> data?.let { indicator(type, it) } }
            }
        }
        return when (active) {
            true -> DashboardCondition.Active
            false -> DashboardCondition.Inactive
            null -> DashboardCondition.Unavailable
        }
    }

    fun chartReadings(
        snapshot: SensorChartSnapshot,
        sources: Set<DashboardSource>,
    ): Map<DashboardSource, List<SensorChartSample>> {
        if (connection != Connected || snapshot.connectionState != Connected) return emptyMap()
        val packets = snapshot.packetHistory
        val trips = if (trip.odometer != null && !trip.needsReset && sources.any { it.trip }) {
            packets.map { trip.at(it.packet, firmware) }
        } else emptyList()
        return sources.associateWith { source ->
            if (source.trip) {
                val end = trips.lastOrNull() ?: return@associateWith emptyList()
                trips.mapIndexed { index, point ->
                    val value = point.historyValue(source.gauge, end)
                    SensorChartSample(packets[index].elapsedMillis, value ?: Float.NaN)
                }
            } else packets.map { sample ->
                SensorChartSample(sample.elapsedMillis, reading(source.gauge, sample.packet) ?: Float.NaN)
            }
        }
    }

    private fun indicator(type: IndicatorType, packet: SensorsPacket): Boolean? {
        if (firmware != null) {
            val available = when (type) {
                IndicatorType.FI_FUEL -> !firmware.isFuelInjectEnabled &&
                    (!firmware.isCarbAfrEnabled || firmware.isGdControlEnabled)
                IndicatorType.POWER_VALVE -> !firmware.isFuelInjectEnabled
                IndicatorType.AE, IndicatorType.REV_LIM_FUEL_CUT, IndicatorType.AFTERSTART_ENR ->
                    firmware.isFuelInjectEnabled || firmware.isGdControlEnabled
                IndicatorType.FLOOD_CLEAR_MODE ->
                    firmware.isFuelInjectEnabled || firmware.isGdControlEnabled || firmware.isSmControlEnabled
                IndicatorType.IAC_CLOSED_LOOP -> firmware.isFuelInjectEnabled
                IndicatorType.EPAS_I_INPUT, IndicatorType.GPA4_I, IndicatorType.REFPRS_I, IndicatorType.ALTRN_I ->
                    !firmware.isSecu3T
                else -> true
            }
            if (!available) return null
        }
        return if (type == IndicatorType.SYSTEM_LOCKED) warnings.immobilizerLocked else type.isActive(packet)
    }

    private fun reading(type: GaugeType, packet: SensorsPacket): Float? {
        val available = when (type) {
            GaugeType.IAT -> packet.isAddI2Enabled
            GaugeType.KNOCK_RETARD -> packet.knkret_use
            GaugeType.FUEL_CONSUMPTION -> packet.speed > 0f && firmware?.isFuelInjectEnabled != false
            GaugeType.INJ_PW, GaugeType.INJ_DUTY, GaugeType.BEGIN_INJ_PHASE, GaugeType.END_INJ_PHASE,
            GaugeType.FUEL_CONSUMPTION_HZ, GaugeType.FUEL_CONSUMPTION_HOURLY, GaugeType.CONSUMED_FUEL ->
                firmware?.isFuelInjectEnabled != false
            GaugeType.CHOKE_POSITION -> firmware?.isSmControlEnabled != false && firmware?.isFuelInjectEnabled != true
            GaugeType.IAT2, GaugeType.GRTS, GaugeType.FUEL_LEVEL, GaugeType.OIL_PRESSURE, GaugeType.OTS,
            GaugeType.EXHAUST_GAS_TEMP, GaugeType.FUEL_TEMP, GaugeType.GAS_PRESSURE_SENS,
            GaugeType.FUEL_PRESSURE_SENS, GaugeType.APPS1 -> firmware?.isSecu3T != true
            GaugeType.EST_TORQUE, GaugeType.REQ_TORQUE -> firmware?.let { it.isObdSupported && it.isFuelInjectEnabled } != false
            GaugeType.GAS_DISPENSER -> firmware?.isGdControlEnabled != false
            GaugeType.FAN_DUTY -> firmware?.isCoolingFanPwmEnabled != false
            GaugeType.WBO_AFR, GaugeType.AFR_DIFF -> packet.afr > 0f
            GaugeType.WBO_AFR2, GaugeType.AFR_DIFF2 -> packet.afr2 > 0f
            GaugeType.WBO_AFR_TABL -> packet.afrMap > 0f
            else -> true
        }
        return if (available) type.getGaugeItem(packet).takeIf(Float::isFinite) else null
    }
}
