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
package org.secu3.android.ui.sensors.models

import org.secu3.android.domain.dashboard.DashboardScaleRange
import org.secu3.android.models.sensors.GaugeType
import java.text.NumberFormat
import java.util.Locale
import kotlin.math.ceil
import kotlin.math.log10
import kotlin.math.roundToInt
import org.secu3.android.models.InjectionTimingMode

/** A configured position on a sensor gauge's shared scale. */
internal data class GaugeTick(
    val index: Int,
    val fraction: Float,
    val value: Float,
    val angleDegrees: Float,
)

/**
 * Shared scale semantics with optional Dashboard bounds. Sensors renderers use these configured tick
 * values, angles, sections, and normalization. Dashboard's FilledArc and TriangularNeedle styles
 * retain eleven unlabeled decorative marks; the borrowed Classic, PreciseArc, and ThinNeedle styles
 * use configured ticks while sharing this scale's range and section semantics.
 */
internal class GaugeScale(
    val type: GaugeType,
    private val presentation: GaugePresentation,
    val injectionTimingMode: InjectionTimingMode = InjectionTimingMode.Default,
    range: DashboardScaleRange? = null,
) {
    private val phase = type == GaugeType.BEGIN_INJ_PHASE || type == GaugeType.END_INJ_PHASE
    val defaultMin = if (phase) injectionTimingMode.minValue else presentation.minValue
    val defaultMax = if (phase) injectionTimingMode.maxValue else presentation.maxValue
    val minValue = range?.min ?: defaultMin
    val maxValue = range?.max ?: defaultMax
    private val labelDivisor = if (type == GaugeType.RPM) RPM_TICK_DIVISOR else 1f
    private val customLabelDigits = range?.let {
        val step = (maxValue.toDouble() - minValue) / (presentation.tickCount - 1).coerceAtLeast(1) / labelDivisor
        maxOf(
            ceil(-log10(step)).toInt(),
            (minValue / labelDivisor).toBigDecimal().stripTrailingZeros().scale(),
            (maxValue / labelDivisor).toBigDecimal().stripTrailingZeros().scale(),
        ).coerceAtLeast(0)
    }
    val sections: List<GaugeSection> = presentation.sections
    val ticks: List<GaugeTick> = (0 until presentation.tickCount).map { index ->
        val fraction = if (presentation.tickCount <= 1) 0f else index.toFloat() / (presentation.tickCount - 1)
        GaugeTick(
            index = index,
            fraction = fraction,
            value = if (fraction == 1f) maxValue else minValue + (maxValue - minValue) * fraction,
            angleDegrees = START_ANGLE_DEGREES + SWEEP_ANGLE_DEGREES * fraction,
        )
    }
    val majorLabelTicks: List<GaugeTick> = if (type == GaugeType.RPM) {
        ticks.filter { it.index % 2 == 0 }
    } else {
        ticks
    }

    fun normalized(value: Float?): Float? = value?.let {
        ((it - minValue) / (maxValue - minValue)).coerceIn(0f, 1f)
    }

    fun sectionFor(value: Float?): GaugeSection? {
        val fraction = value?.takeIf(Float::isFinite)?.let(::normalized) ?: return null
        return sections.firstOrNull { section ->
            fraction >= section.start && (fraction < section.end || (section.end == 1f && fraction == 1f))
        }
    }

    fun angleAt(fraction: Float): Float = START_ANGLE_DEGREES + SWEEP_ANGLE_DEGREES * fraction

    fun sweepFor(fraction: Float): Float = SWEEP_ANGLE_DEGREES * fraction

    fun format(tick: GaugeTick): String = formatValue(tick.value / labelDivisor)

    val multiplierLabel: String? get() = if (type == GaugeType.RPM) RPM_MULTIPLIER_LABEL else null

    fun formatValue(value: Float): String {
        if (!value.isFinite()) return "—"
        if (customLabelDigits != null) {
            return NumberFormat.getNumberInstance().apply {
                isGroupingUsed = false
                maximumFractionDigits = customLabelDigits
            }.format(value)
        }
        return String.format(Locale.getDefault(), "%d", value.roundToInt())
    }

    companion object {
        const val START_ANGLE_DEGREES = 135f
        const val SWEEP_ANGLE_DEGREES = 270f
        private const val RPM_TICK_DIVISOR = 100f
        const val RPM_MULTIPLIER_LABEL = "×100"
    }
}
