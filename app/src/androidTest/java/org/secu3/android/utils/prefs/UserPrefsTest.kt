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
package org.secu3.android.utils.prefs

import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.secu3.android.R
import org.secu3.android.models.InjectionTimingMode
import org.secu3.android.models.DashboardGaugeStyle
import org.secu3.android.models.SensorGaugeStyle
import org.secu3.android.models.sensors.GaugeType
import java.util.UUID

class UserPrefsTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    @Test
    fun dashboardErrorHoldRejectsUnsupportedValuesWithoutRepairingTheStore() = runBlocking {
        val fixture = IsolatedUserPrefs(context, UUID.randomUUID().toString())
        try {
            val key = intPreferencesKey("dashboard_error_hold_ms")
            val prefs = fixture.prefs
            assertEquals(3_000, prefs.settings.first().dashboardErrorHoldMillis)
            assertNull(fixture.dataStore.data.first()[key])
            for (duration in listOf(3_000, 5_000, 10_000, 15_000, 30_000)) {
                prefs.setDashboardErrorHoldMillis(duration)
                assertEquals(duration, prefs.settings.first().dashboardErrorHoldMillis)
            }
            for (invalid in listOf(500, 1_000, 2_000, 60_000)) {
                assertTrue(runCatching { prefs.setDashboardErrorHoldMillis(invalid) }.exceptionOrNull() is IllegalArgumentException)
                fixture.dataStore.edit { it[key] = invalid }
                assertEquals(3_000, prefs.settings.first().dashboardErrorHoldMillis)
                assertEquals(invalid, fixture.dataStore.data.first()[key])
            }
        } finally {
            fixture.close()
        }
    }

    @Test
    fun screenWakeRequiresPowerAndDashboardAccessAlsoRequiresDashboardMode() = runBlocking {
        val fixture = IsolatedUserPrefs(context, UUID.randomUUID().toString())
        try {
            val prefs = fixture.prefs
            prefs.setBootLaunchEnabled(true)
            val initial = prefs.settings.first()
            assertFalse(initial.wakeScreenOnPower)
            assertFalse(initial.dashboardOverLockscreen)
            for (bits in 0..15) {
                prefs.setPowerLaunchEnabled(bits and 1 != 0)
                prefs.setWakeScreenOnPower(bits and 2 != 0)
                prefs.setDashboardModeEnabled(bits and 4 != 0)
                prefs.setDashboardOverLockscreen(bits and 8 != 0)
                val settings = prefs.settings.first()
                assertEquals(bits and 3 == 3, settings.shouldWakeScreen)
                assertEquals(bits == 15, settings.canShowLockedDashboard)
                assertTrue(settings.isBootLaunchEnabled)
                assertFalse(settings.isWakeLockEnabled)
            }
            prefs.setPowerLaunchEnabled(false)
            assertFalse(prefs.settings.first().canShowLockedDashboard)
            prefs.setPowerLaunchEnabled(true)
            assertTrue(prefs.settings.first().canShowLockedDashboard)
        } finally {
            fixture.close()
        }
    }

    @Test
    fun launchChoicesInheritTheCombinedSettingUntilEditedIndependently() = runBlocking {
        val fixture = IsolatedUserPrefs(context, UUID.randomUUID().toString())
        try {
            val prefs = fixture.prefs
            val legacy = booleanPreferencesKey("auto_launch_enabled")
            for (stored in listOf(null, false, true)) {
                for (powerFirst in listOf(false, true)) {
                    fixture.dataStore.edit {
                        it.clear()
                        if (stored != null) it[legacy] = stored
                        it[booleanPreferencesKey("connect_on_power")] = true
                    }
                    val enabled = stored == true
                    val initial = prefs.settings.first()
                    assertEquals(enabled, initial.isBootLaunchEnabled)
                    assertEquals(enabled, initial.isPowerLaunchEnabled)
                    if (powerFirst) prefs.setPowerLaunchEnabled(!enabled)
                    else prefs.setBootLaunchEnabled(!enabled)
                    val changed = prefs.settings.first()
                    assertEquals(if (powerFirst) enabled else !enabled, changed.isBootLaunchEnabled)
                    assertEquals(if (powerFirst) !enabled else enabled, changed.isPowerLaunchEnabled)
                    assertEquals(enabled, changed.isAutoConnectEnabled)
                    if (powerFirst) prefs.setBootLaunchEnabled(!enabled)
                    else prefs.setPowerLaunchEnabled(!enabled)
                    val both = prefs.settings.first()
                    assertEquals(!enabled, both.isBootLaunchEnabled)
                    assertEquals(!enabled, both.isPowerLaunchEnabled)
                    assertEquals(enabled, both.isAutoConnectEnabled)
                }
            }
        } finally {
            fixture.close()
        }
    }

    @Test
    fun onlyAnActiveChargerOptInMigratesAndDashboardModePreservesManualChoice() = runBlocking {
        val fixture = IsolatedUserPrefs(context, UUID.randomUUID().toString())
        try {
            val prefs = fixture.prefs
            val launch = booleanPreferencesKey(context.getString(R.string.pref_power_launch_key))
            fixture.dataStore.edit { it[booleanPreferencesKey("connect_on_power")] = true }
            assertFalse(prefs.settings.first().isAutoConnectEnabled)
            fixture.dataStore.edit { it[launch] = true }
            assertTrue(prefs.settings.first().isAutoConnectEnabled)
            prefs.setPowerLaunchEnabled(false)
            assertTrue(prefs.settings.first().isAutoConnectEnabled)
            prefs.setAutoConnectEnabled(false)
            prefs.setDashboardModeEnabled(true)
            assertTrue(prefs.settings.first().isAutoConnectEnabled)
            prefs.setDashboardModeEnabled(false)
            assertFalse(prefs.settings.first().isAutoConnectEnabled)
        } finally {
            fixture.close()
        }
    }

    @Test
    fun defaultsAndExplicitValuesAreReadFromOneSettingsSnapshot() = runBlocking {
        val fixture = IsolatedUserPrefs(context, UUID.randomUUID().toString())
        try {
            val prefs = fixture.prefs
            val initial = prefs.settings.first()
            assertFalse(initial.isAutoConnectEnabled)
            prefs.setAutoConnectEnabled(true)
            assertFalse(initial.showLogControls)
            assertFalse(initial.isAlwaysWriteLogEnabled)
            assertFalse(initial.isUsageAnalyticsEnabled)
            assertEquals(LogExportDestination.DefaultDownloads, initial.logExportDestination)
            assertEquals(";", initial.csvDelimiter)
            assertEquals(SensorGaugeStyle.PreciseArc, initial.sensorGaugeStyle)
            assertEquals(InjectionTimingMode.Default, initial.injectionTimingMode)
            assertEquals(UserPrefs.DEFAULT_FUEL_FLOW_PULSES_PER_LITRE, initial.fuelFlowPulsesPerLitre)
            assertEquals(GaugeType.RPM, initial.dashboardLeftGauge)
            assertEquals(GaugeType.VEHICLE_SPEED, initial.dashboardRightGauge)
            assertEquals(DashboardGaugeStyle.FilledArc, initial.dashboardGaugeStyle)
            prefs.setShowLogControls(true)
            prefs.setAlwaysWriteLogEnabled(true)
            prefs.setUsageAnalyticsEnabled(true)
            prefs.setCsvDelimiter("|")
            val updated = prefs.settings.first()
            assertTrue(updated.isAutoConnectEnabled)
            assertTrue(updated.showLogControls)
            assertTrue(updated.isAlwaysWriteLogEnabled)
            assertTrue(updated.isUsageAnalyticsEnabled)
            prefs.setUsageAnalyticsEnabled(false)
            assertFalse(prefs.settings.first().isUsageAnalyticsEnabled)
            assertEquals("|", updated.csvDelimiter)

            for (showControls in listOf(false, true)) {
                for (automaticLogging in listOf(false, true)) {
                    prefs.setShowLogControls(showControls)
                    prefs.setAlwaysWriteLogEnabled(automaticLogging)
                    val combination = prefs.settings.first()
                    assertEquals(showControls, combination.showLogControls)
                    assertEquals(automaticLogging, combination.isAlwaysWriteLogEnabled)
                }
            }
        } finally {
            fixture.close()
        }
    }

    @Test
    fun savedErrorAutoReadDefaultsToEnabledAndPersistsAnExplicitOffValue() = runBlocking {
        val name = UUID.randomUUID().toString()
        val key = booleanPreferencesKey(UserPrefs.AUTO_READ_SAVED_ERRORS_KEY)
        val fixture = IsolatedUserPrefs(context, name)
        try {
            assertTrue(fixture.prefs.settings.first().autoReadSavedErrors)
            assertNull(fixture.dataStore.data.first()[key])
            fixture.prefs.setAutoReadSavedErrors(false)
        } finally {
            fixture.close()
        }

        val reopened = IsolatedUserPrefs(context, name)
        try {
            assertFalse(reopened.prefs.settings.first().autoReadSavedErrors)
        } finally {
            reopened.close()
        }
    }

    @Test
    fun fuelFlowCalibrationDefaultsValidatesBoundsAndPersistsInSettingsSnapshot() = runBlocking {
        val fixture = IsolatedUserPrefs(context, UUID.randomUUID().toString())
        try {
            val prefs = fixture.prefs
            val initial = prefs.settings.first()
            assertEquals(16_000, initial.fuelFlowPulsesPerLitre)
            listOf("", "0", "999", "32001", "2147483648", "not a number").forEach { value ->
                assertFalse("$value must be rejected", prefs.saveFuelFlowPulsesPerLitre(value))
                assertEquals(16_000, prefs.settings.first().fuelFlowPulsesPerLitre)
            }
            assertTrue(prefs.saveFuelFlowPulsesPerLitre("1000"))
            assertEquals(1_000, prefs.settings.first().fuelFlowPulsesPerLitre)
            assertTrue(prefs.saveFuelFlowPulsesPerLitre("32000"))
            assertEquals(32_000, prefs.settings.first().fuelFlowPulsesPerLitre)
            prefs.setFuelFlowPulsesPerLitre(8_000)
            assertEquals(8_000, prefs.settings.first().fuelFlowPulsesPerLitre)
        } finally {
            fixture.close()
        }
    }

    @Test
    fun dashboardGaugeSettingsDefaultUnknownAndPersistAtomicallyWithoutChangingSensorStyle() = runBlocking {
        val fixture = IsolatedUserPrefs(context, UUID.randomUUID().toString())
        try {
            val leftKey = stringPreferencesKey(UserPrefs.DASHBOARD_LEFT_GAUGE_KEY)
            val rightKey = stringPreferencesKey(UserPrefs.DASHBOARD_RIGHT_GAUGE_KEY)
            val styleKey = stringPreferencesKey(UserPrefs.DASHBOARD_GAUGE_STYLE_KEY)
            val sensorStyleKey = stringPreferencesKey(UserPrefs.SENSOR_GAUGE_STYLE_KEY)
            fixture.dataStore.edit {
                it[leftKey] = "UNKNOWN_SENSOR"
                it[rightKey] = GaugeType.WBO_AFR_TABL.name
                it[styleKey] = "unknown_dashboard_style"
                it[sensorStyleKey] = SensorGaugeStyle.ThinNeedle.preferenceValue
            }
            val withUnknown = fixture.prefs.settings.first()
            assertEquals(GaugeType.RPM, withUnknown.dashboardLeftGauge)
            assertEquals(GaugeType.WBO_AFR_TABL, withUnknown.dashboardRightGauge)
            assertEquals(DashboardGaugeStyle.FilledArc, withUnknown.dashboardGaugeStyle)
            assertEquals(SensorGaugeStyle.ThinNeedle, withUnknown.sensorGaugeStyle)
            assertEquals("unknown_dashboard_style", fixture.dataStore.data.first()[styleKey])

            fixture.prefs.setDashboardGaugeSettings(GaugeType.MAP2, GaugeType.CONSUMED_FUEL, DashboardGaugeStyle.FilledArc)
            val saved = fixture.prefs.settings.first()
            assertEquals(GaugeType.MAP2, saved.dashboardLeftGauge)
            assertEquals(GaugeType.CONSUMED_FUEL, saved.dashboardRightGauge)
            assertEquals(DashboardGaugeStyle.FilledArc, saved.dashboardGaugeStyle)
            assertEquals(SensorGaugeStyle.ThinNeedle, saved.sensorGaugeStyle)
            val persisted = fixture.dataStore.data.first()
            assertEquals(GaugeType.MAP2.name, persisted[leftKey])
            assertEquals(GaugeType.CONSUMED_FUEL.name, persisted[rightKey])
            assertEquals(DashboardGaugeStyle.FilledArc.preferenceValue, persisted[styleKey])
            fixture.prefs.setSensorGaugeStyle(SensorGaugeStyle.Sport)
            assertEquals("sport", fixture.dataStore.data.first()[sensorStyleKey])
            assertEquals(SensorGaugeStyle.Sport, fixture.prefs.settings.first().sensorGaugeStyle)
        } finally {
            fixture.close()
        }
    }

    @Test
    fun retiredBluetoothObservationRetriesWithoutChangingSelectionOrEnablingAutoConnect() = runBlocking {
        val fixture = IsolatedUserPrefs(context, UUID.randomUUID().toString())
        val key = booleanPreferencesKey("bluetooth_auto_launch")
        val address = "00:11:22:33:44:55"
        try {
            val prefs = fixture.prefs
            prefs.setBluetoothDevice(address, "ECU")
            prefs.clearLegacyBluetoothObservation { error("Fresh install") }
            val before = prefs.settings.first()
            fixture.dataStore.edit { it[key] = true }
            prefs.clearLegacyBluetoothObservation { assertEquals(address, it); false }
            assertEquals(true, fixture.dataStore.data.first()[key])
            prefs.clearLegacyBluetoothObservation { assertEquals(address, it); true }
            assertNull(fixture.dataStore.data.first()[key])
            assertEquals(before, prefs.settings.first())
            prefs.clearLegacyBluetoothObservation { error("Already stopped") }
        } finally {
            fixture.close()
        }
    }

    @Test
    fun bluetoothIdentityAndRetryValidationUseAtomicExplicitWrites() = runBlocking {
        val fixture = IsolatedUserPrefs(context, UUID.randomUUID().toString())
        try {
            val prefs = fixture.prefs
            prefs.setBluetoothDevice("00:11:22:33:44:55", "ECU")
            val selected = prefs.settings.first()
            assertEquals("00:11:22:33:44:55", selected.bluetoothDeviceAddress)
            assertEquals("ECU", selected.bluetoothDeviceName)
            val legacyKey = booleanPreferencesKey("bluetooth_auto_launch")
            fixture.dataStore.edit { it[legacyKey] = true }
            prefs.setBluetoothDevice("00:11:22:33:44:55", "Renamed")
            assertEquals(true, fixture.dataStore.data.first()[legacyKey])
            prefs.setBluetoothDevice("00:11:22:33:44:66", "Replacement")
            assertNull(fixture.dataStore.data.first()[legacyKey])
            prefs.clearBluetoothDeviceAddress()
            assertNull(prefs.settings.first().bluetoothDeviceAddress)
            prefs.setBluetoothDevice(null, null)
            val cleared = prefs.settings.first()
            assertNull(cleared.bluetoothDeviceAddress)
            assertNull(cleared.bluetoothDeviceName)
            assertFalse(prefs.saveConnectionRetries("0"))
            assertFalse(prefs.saveConnectionRetries("bad"))
            assertTrue(prefs.saveConnectionRetries("7"))
            assertEquals(7, prefs.settings.first().connectionRetries)
        } finally {
            fixture.close()
        }
    }

    @Test
    fun legacyAttemptLimitsAreNormalizedWithoutRewritingStorage() = runBlocking {
        val fixture = IsolatedUserPrefs(context, UUID.randomUUID().toString())
        val key = stringPreferencesKey(context.getString(R.string.pref_connection_retries_key))
        try {
            assertEquals(5, fixture.prefs.settings.first().connectionRetries)
            for ((raw, expected) in mapOf(
                "" to 5, "abc" to 5, "0" to 5, "-1" to 5, "009" to 9,
                "50" to 30, "2147483647" to 30, "2147483648" to 5,
            )) {
                fixture.dataStore.edit { it[key] = raw }
                assertEquals(expected, fixture.prefs.settings.first().connectionRetries)
                assertEquals(raw, fixture.dataStore.data.first()[key])
            }
        } finally {
            fixture.close()
        }
    }

    @Test
    fun retryValidationRejectsInvalidTextAndCanonicalizesPositiveIntegers() = runBlocking {
        val fixture = IsolatedUserPrefs(context, UUID.randomUUID().toString())
        try {
            val prefs = fixture.prefs
            val original = prefs.settings.first().connectionRetries
            listOf("", "-1", "0", "31", "2147483647", "2147483648", "999999999999999999999999").forEach { invalid ->
                assertFalse("$invalid must be rejected", prefs.saveConnectionRetries(invalid))
                assertEquals(original, prefs.settings.first().connectionRetries)
            }
            for (limit in listOf(1, 30)) {
                assertTrue(prefs.saveConnectionRetries(limit.toString()))
                assertEquals(limit, prefs.settings.first().connectionRetries)
            }
            assertTrue(runCatching { prefs.setConnectionRetries(31) }.exceptionOrNull() is IllegalArgumentException)
            assertTrue(prefs.saveConnectionRetries("009"))
            assertEquals(9, prefs.settings.first().connectionRetries)
        } finally {
            fixture.close()
        }
    }

    @Test
    fun exportDestinationCanBeSelectedAndCleared() = runBlocking {
        val fixture = IsolatedUserPrefs(context, UUID.randomUUID().toString())
        try {
            val prefs = fixture.prefs
            val uri = "content://com.android.externalstorage.documents/tree/primary%3ASecu3"
            prefs.setLogExportDirectoryUri(uri)
            assertEquals(LogExportDestination.CustomTree(uri), prefs.settings.first().logExportDestination)
            assertEquals(uri, prefs.settings.first().logExportDirectoryUri)
            prefs.setLogExportDirectoryUri(null)
            assertEquals(LogExportDestination.DefaultDownloads, prefs.settings.first().logExportDestination)
            assertNull(prefs.settings.first().logExportDirectoryUri)
        } finally {
            fixture.close()
        }
    }

    @Test
    fun retiredColumnKeyIsNotPartOfSettingsOrWrites() = runBlocking {
        val fixture = IsolatedUserPrefs(context, UUID.randomUUID().toString())
        try {
            val retiredKey = stringPreferencesKey("columns_count")
            fixture.dataStore.edit { it[retiredKey] = "3" }
            fixture.prefs.setOldSensorViewEnabled(true)
            assertEquals("3", fixture.dataStore.data.first()[retiredKey])
            assertTrue(fixture.prefs.settings.first().oldSensorViewEnabled)
        } finally {
            fixture.close()
        }
    }
}
