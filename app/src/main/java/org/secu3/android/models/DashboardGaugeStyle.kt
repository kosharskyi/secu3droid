package org.secu3.android.models

/** Names are stored in dashboard documents. */
enum class DashboardGaugeStyle(val preferenceValue: String) {
    Classic("classic"),
    PreciseArc("precise_arc"),
    ThinNeedle("thin_needle"),
    FilledArc("filled_arc"),
    TriangularNeedle("triangular_needle"),
    Sport("sport");

    val hasOuterLabels get() = this == PreciseArc || this == ThinNeedle
    val hasFooter get() = this == Classic || this == ThinNeedle

    companion object {
        val Default = FilledArc

        fun fromPreference(value: String?): DashboardGaugeStyle =
            entries.firstOrNull { it.preferenceValue == value } ?: Default
    }
}
