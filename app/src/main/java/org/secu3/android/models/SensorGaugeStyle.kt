package org.secu3.android.models

/** Persisted globally; changing dial style never changes a gauge's numeric-view setting. */
enum class SensorGaugeStyle(
    val dial: DashboardGaugeStyle,
    val preferenceValue: String = dial.preferenceValue,
) {
    Current(DashboardGaugeStyle.Classic, "current"),
    PreciseArc(DashboardGaugeStyle.PreciseArc),
    ThinNeedle(DashboardGaugeStyle.ThinNeedle),
    FilledArc(DashboardGaugeStyle.FilledArc),
    TriangularNeedle(DashboardGaugeStyle.TriangularNeedle),
    Sport(DashboardGaugeStyle.Sport);

    companion object {
        val Default: SensorGaugeStyle = PreciseArc

        fun fromPreference(value: String?): SensorGaugeStyle = entries.firstOrNull { it.preferenceValue == value } ?: Default
    }
}
