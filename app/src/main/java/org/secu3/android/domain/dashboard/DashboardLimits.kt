package org.secu3.android.domain.dashboard

import androidx.annotation.Keep
import org.secu3.android.models.sensors.GaugeType

@Keep
enum class DashboardBand(val critical: Boolean) {
    CriticalLow(true), Low(false), High(false), CriticalHigh(true),
}

@Keep
data class DashboardLimit(val band: DashboardBand, val threshold: Float, val color: Long? = null)

@Keep
data class DashboardLimits(
    val rules: List<DashboardLimit>,
    val highlightValue: Boolean = true,
    val highlightIcon: Boolean = true,
    val highlightBackground: Boolean = false,
) {
    fun isValid(): Boolean = rules.isNotEmpty() && (highlightValue || highlightIcon || highlightBackground) &&
        rules.all { it.band in DashboardBand.entries && it.threshold.isFinite() &&
            (it.color == null || it.color in 0..0xffffffffL) } &&
        rules.zipWithNext().all { (a, b) -> a.band < b.band && a.threshold < b.threshold }

    fun match(value: Float?): DashboardLimit? {
        if (value == null || !value.isFinite()) return null
        var warning: DashboardLimit? = null
        for (rule in rules) {
            val exceeded = when (rule.band) {
                DashboardBand.CriticalLow, DashboardBand.Low -> value < rule.threshold
                DashboardBand.High, DashboardBand.CriticalHigh -> value >= rule.threshold
            }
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
