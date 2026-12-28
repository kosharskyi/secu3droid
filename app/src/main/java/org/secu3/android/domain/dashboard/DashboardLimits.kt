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

import androidx.annotation.Keep
import org.secu3.android.models.sensors.GaugeType

@Keep
enum class DashboardBand(val critical: Boolean) {
    CriticalLow(true), Low(false), High(false), CriticalHigh(true);

    val low get() = this == Low || this == CriticalLow
}

@Keep
data class DashboardLimit(val band: DashboardBand, val threshold: Float, val color: Long? = null) {
    fun exceeded(value: Float, margin: Float = 0f) =
        if (band.low) value < threshold + margin else value >= threshold - margin
}

@Keep enum class LimitEffect { Steady, Blink, Pulse }
@Keep enum class LimitSound { Off, Once, Repeat }
@Keep enum class LimitComparison(val symbol: String) {
    Greater(">"), AtLeast("≥"), Less("<"), AtMost("≤");

    fun accepts(value: Float, threshold: Float) = when (this) {
        Greater -> value > threshold
        AtLeast -> value >= threshold
        Less -> value < threshold
        AtMost -> value <= threshold
    }
}

@Keep
data class LimitCondition(val source: DashboardSource, val operator: LimitComparison, val threshold: Float) {
    fun isValid() = source.gauge in GaugeType.entries && operator in LimitComparison.entries && threshold.isFinite() &&
        (!source.trip || source.gauge == GaugeType.DISTANCE || source.gauge == GaugeType.CONSUMED_FUEL ||
            source.gauge == GaugeType.FUEL_CONSUMPTION)
}

@Keep
data class LimitFeedback(
    val effect: LimitEffect = LimitEffect.Steady,
    val sound: LimitSound = LimitSound.Off,
    val repeatMillis: Int = 5000,
) {
    fun isValid() = effect in LimitEffect.entries && sound in LimitSound.entries && repeatMillis in INTERVALS

    companion object {
        val INTERVALS = listOf(2000, 3000, 5000, 10000, 15000, 30000)
    }
}

@Keep
data class AdvancedLimits(
    val hysteresis: Float = 0f,
    val delayMillis: Int = 0,
    val holdMillis: Int = 0,
    val useAverage: Boolean = false,
    val condition: LimitCondition? = null,
    val warning: LimitFeedback = LimitFeedback(),
    val critical: LimitFeedback = LimitFeedback(),
) {
    fun feedback(band: DashboardBand) = if (band.critical) critical else warning

    fun validHysteresis(rules: List<DashboardLimit>) = hysteresis.isFinite() && hysteresis >= 0f &&
        rules.zipWithNext().all { (a, b) ->
            val opposite = a.band.low != b.band.low
            if (opposite) a.threshold + hysteresis <= b.threshold - hysteresis
            else hysteresis < b.threshold - a.threshold
        }

    fun isValid(rules: List<DashboardLimit>) = validHysteresis(rules) && delayMillis in DELAYS &&
        holdMillis in HOLDS && condition?.isValid() != false && warning.isValid() && critical.isValid()

    companion object {
        val HOLDS = listOf(0, 500, 1000, 2000, 3000, 5000, 10000, 15000, 30000)
        val DELAYS = HOLDS + 60000
    }
}

@Keep
data class DashboardLimits(
    val rules: List<DashboardLimit>,
    val highlightValue: Boolean = true,
    val highlightIcon: Boolean = true,
    val highlightBackground: Boolean = false,
    val advanced: AdvancedLimits? = null,
) {
    fun isValid(): Boolean = rules.isNotEmpty() && (highlightValue || highlightIcon || highlightBackground) &&
        rules.all { it.band in DashboardBand.entries && it.threshold.isFinite() &&
            (it.color == null || it.color in 0..0xffffffffL) } &&
        rules.zipWithNext().all { (a, b) -> a.band < b.band && a.threshold < b.threshold } &&
        advanced?.isValid(rules) != false

    fun match(value: Float?): DashboardLimit? {
        if (value == null || !value.isFinite()) return null
        var warning: DashboardLimit? = null
        for (rule in rules) {
            val exceeded = rule.exceeded(value)
            if (exceeded && rule.band.critical) return rule
            if (exceeded) warning = rule
        }
        return warning
    }

    companion object {
        fun defaults(gauge: GaugeType): DashboardLimits? = when (gauge) {
            GaugeType.TEMPERATURE -> coolant
            GaugeType.OTS -> oil
            GaugeType.VOLTAGE -> voltage
            else -> null
        }

        val coolant = DashboardLimits(listOf(
            DashboardLimit(DashboardBand.High, 100f), DashboardLimit(DashboardBand.CriticalHigh, 105f),
        ))
        val oil = DashboardLimits(listOf(
            DashboardLimit(DashboardBand.High, 115f), DashboardLimit(DashboardBand.CriticalHigh, 130f),
        ))
        val voltage = DashboardLimits(listOf(
            DashboardLimit(DashboardBand.CriticalLow, 11.8f), DashboardLimit(DashboardBand.Low, 12.3f),
        ))
    }
}
