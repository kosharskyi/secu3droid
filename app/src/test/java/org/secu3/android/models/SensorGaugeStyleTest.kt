package org.secu3.android.models

import org.junit.Assert.assertEquals
import org.junit.Test

class SensorGaugeStyleTest {
    @Test
    fun bothSelectorsCoverEveryDialAndKeepDistinctPreferenceKeys() {
        assertEquals(DashboardGaugeStyle.entries, SensorGaugeStyle.entries.map { it.dial })
        SensorGaugeStyle.entries.forEach {
            assertEquals(it, SensorGaugeStyle.fromPreference(it.preferenceValue))
            assertEquals(it.dial, DashboardGaugeStyle.fromPreference(it.dial.preferenceValue))
        }
    }

    @Test
    fun missingAndUnknownPreferencesUsePreciseArcWhileSavedChoicesArePreserved() {
        assertEquals(SensorGaugeStyle.PreciseArc, SensorGaugeStyle.fromPreference(null))
        assertEquals(SensorGaugeStyle.PreciseArc, SensorGaugeStyle.fromPreference("unknown"))
        assertEquals(SensorGaugeStyle.Current, SensorGaugeStyle.fromPreference("current"))
        assertEquals(SensorGaugeStyle.ThinNeedle, SensorGaugeStyle.fromPreference("thin_needle"))
    }
}
