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

import org.secu3.android.models.DashboardGaugeStyle
import org.secu3.android.models.sensors.GaugeType

enum class DashboardTemplate : DashboardDesignSource {
    Classic, Digital, Sport, Travel, Monitoring, Empty;

    fun layout(): DashboardLayout = when (this) {
        Classic -> DashboardLayout.factory()
        Empty -> DashboardLayout()
        Digital -> DashboardLayout(DashboardLayout.warningLayers() + listOf(
            instrument("rpm", DashboardKind.Bar, GaugeType.RPM, DashboardBounds(.035f, .235f, .93f, .20f)),
        ) + speed(.035f, .45f, .93f, .305f, 72f) + row(.77f, .195f,
            GaugeType.TEMPERATURE, GaugeType.VOLTAGE, GaugeType.FUEL_LEVEL))
        Sport -> DashboardLayout(DashboardLayout.warningLayers() + listOf(
            DashboardElement("rpm", DashboardKind.Dial, DashboardBounds(.277f, .235f, .446f, .73f),
                gauge = GaugeType.RPM, gaugeStyle = DashboardGaugeStyle.TriangularNeedle,
                showDialTitle = false, fontSize = 46f, unitFontSize = 16f),
        ) + speed(.035f, .235f, .23f, .345f, 43f) +
            card(GaugeType.WBO_AFR, DashboardBounds(.035f, .60f, .23f, .365f)) +
            card(GaugeType.SYNTHETIC_LOAD, DashboardBounds(.735f, .235f, .23f, .23f)) +
            card(GaugeType.TEMPERATURE, DashboardBounds(.735f, .485f, .23f, .23f)) +
            card(GaugeType.OTS, DashboardBounds(.735f, .735f, .23f, .23f)))
        Travel -> DashboardLayout(DashboardLayout.warningLayers() +
            speed(.035f, .235f, .45f, .355f, 74f) +
            card(GaugeType.DISTANCE, DashboardBounds(.50f, .235f, .465f, .17f), trip = true) +
            card(GaugeType.DISTANCE, DashboardBounds(.50f, .42f, .465f, .17f)) +
            card(GaugeType.FUEL_CONSUMPTION, DashboardBounds(.035f, .61f, .30f, .355f)) +
            card(GaugeType.FUEL_CONSUMPTION, DashboardBounds(.35f, .61f, .30f, .355f), trip = true) +
            card(GaugeType.CONSUMED_FUEL, DashboardBounds(.665f, .61f, .30f, .355f), trip = true))
        Monitoring -> DashboardLayout(DashboardLayout.warningLayers() + listOf(
            instrument("rpm", DashboardKind.Graph, GaugeType.RPM, DashboardBounds(.035f, .235f, .458f, .30f)),
            instrument("map", DashboardKind.Graph, GaugeType.MAP, DashboardBounds(.507f, .235f, .458f, .30f)),
        ) + row(.55f, .20f, GaugeType.TEMPERATURE, GaugeType.IAT, GaugeType.OIL_PRESSURE, GaugeType.VOLTAGE) +
            row(.765f, .20f, GaugeType.IAC_VALVE, GaugeType.INJ_PW, GaugeType.WBO_AFR, GaugeType.CURRENT_ANGLE))
    }

    private fun instrument(id: String, kind: DashboardKind, gauge: GaugeType, bounds: DashboardBounds) =
        DashboardElement(id, kind, bounds, gauge = gauge, themeSurface = true, padding = 6f,
            corner = 12f, fontSize = 18f, labelFontSize = 13f)

    private fun speed(x: Float, y: Float, width: Float, height: Float, size: Float) = listOf(
        DashboardElement("speed", DashboardKind.Group, DashboardBounds(x, y, width, height)),
        DashboardElement("speed-value", DashboardKind.Value, DashboardBounds(0f, 0f, 1f, .78f),
            parentId = "speed", gauge = GaugeType.VEHICLE_SPEED, fontSize = size),
        DashboardElement("speed-unit", DashboardKind.Unit, DashboardBounds(0f, .78f, 1f, .22f),
            parentId = "speed", gauge = GaugeType.VEHICLE_SPEED, fontSize = 16f),
    )

    private fun row(y: Float, height: Float, vararg gauges: GaugeType): List<DashboardElement> {
        val width = (.93f - .014f * (gauges.size - 1)) / gauges.size
        return gauges.flatMapIndexed { index, gauge ->
            card(gauge, DashboardBounds(.035f + index * (width + .014f), y, width, height))
        }
    }

    private fun card(gauge: GaugeType, bounds: DashboardBounds, trip: Boolean = false): List<DashboardElement> {
        val id = if (trip) "trip-${gauge.name}" else gauge.name
        when (gauge) {
            GaugeType.TEMPERATURE, GaugeType.VOLTAGE, GaugeType.FUEL_LEVEL, GaugeType.OTS,
            GaugeType.IAT, GaugeType.OIL_PRESSURE -> return DashboardLayout.iconCard(id, gauge, bounds)
            else -> Unit
        }
        val icon = when (gauge) {
            GaugeType.DISTANCE -> if (trip) DashboardIcon.Trip else DashboardIcon.Distance
            GaugeType.FUEL_CONSUMPTION -> DashboardIcon.Consumption
            GaugeType.CONSUMED_FUEL -> DashboardIcon.ConsumedFuel
            else -> null
        }
        val tall = bounds.height > .30f
        val wide = bounds.width > .40f
        val showUnit = gauge != GaugeType.WBO_AFR
        val unitX = if (showUnit) .69f else .96f
        val captionX = if (icon == null) .055f else .21f
        return listOfNotNull(
            DashboardElement(id, DashboardKind.Group, bounds, corner = 12f, themeSurface = true),
            DashboardElement("$id-label", DashboardKind.Caption, DashboardBounds(captionX, .06f, .945f - captionX, .30f),
                parentId = id, gauge = gauge, trip = trip, shortCaption = true, fontSize = 13f),
            DashboardElement("$id-value", DashboardKind.Value,
                if (tall) DashboardBounds(.04f, .36f, .92f, if (showUnit) .40f else .55f) else DashboardBounds(.04f, .38f, unitX - .04f, .55f),
                parentId = id, gauge = gauge, trip = trip, fontSize = if (tall) 31f else if (wide) 24f else 20f),
            if (!showUnit) null else DashboardElement("$id-unit", DashboardKind.Unit,
                if (tall) DashboardBounds(.04f, .76f, .92f, .20f) else DashboardBounds(unitX, .38f, .96f - unitX, .55f),
                parentId = id, gauge = gauge, trip = trip, fontSize = if (tall) 15f else 12f),
            icon?.let {
                DashboardElement("$id-icon", DashboardKind.Icon, DashboardBounds(.04f, .06f, .15f, .30f),
                    parentId = id, icon = it)
            },
        )
    }
}
