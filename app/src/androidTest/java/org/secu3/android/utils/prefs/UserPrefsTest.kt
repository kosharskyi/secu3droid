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
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.secu3.android.models.InjectionTimingMode
import org.secu3.android.models.SensorGaugeStyle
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
                assertFalse(settings.isBackgroundWorkEnabled)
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
    fun launchChoicesAreIndependentAndDashboardModePreservesManualChoice() = runBlocking {
        val fixture = IsolatedUserPrefs(context, UUID.randomUUID().toString())
        try {
            val prefs = fixture.prefs
            prefs.setPowerLaunchEnabled(true)
            assertFalse(prefs.settings.first().isBootLaunchEnabled)
            assertFalse(prefs.settings.first().isAutoConnectEnabled)
            prefs.setBootLaunchEnabled(true)
            prefs.setPowerLaunchEnabled(false)
            assertTrue(prefs.settings.first().isBootLaunchEnabled)
            assertFalse(prefs.settings.first().isPowerLaunchEnabled)
            prefs.setDashboardModeEnabled(true)
            assertTrue(prefs.settings.first().isAutoConnectEnabled)
            prefs.setDashboardModeEnabled(false)
            assertFalse(prefs.settings.first().isAutoConnectEnabled)
        } finally {
            fixture.close()
        }
    }

    @Test fun sectionResetsOnlyRemoveTheirOwnKeysAndSurviveReopening() = runBlocking {
        val name = UUID.randomUUID().toString()
        val fixture = IsolatedUserPrefs(context, name)
        val baseline = try {
            val prefs = fixture.prefs
            prefs.setBluetoothDeviceAddress("00:11:22:33:44:55")
            prefs.setConnectionNotificationPermissionRequested(true)
            prefs.setLogExportDirectoryUri("content://example/tree/logs")
            prefs.setUsageAnalyticsEnabled(true)
            prefs.setDashboardErrorHoldMillis(5000)
            prefs.setAutoReadSavedErrors(false)
            fixture.dataStore.edit {
                it[intPreferencesKey("trip_reset_button")] = 24
                it[androidx.datastore.preferences.core.floatPreferencesKey("trip_start_litres")] = 12f
                it[androidx.datastore.preferences.core.stringPreferencesKey("dashboard_layout_v1")] = "design"
            }
            val original = fixture.dataStore.data.first()
            val defaults = prefs.settings.first()
            prefs.setConnectionRetries(12)
            prefs.setBackgroundWorkEnabled(true)
            prefs.setBootLaunchEnabled(true)
            prefs.setPowerLaunchEnabled(true)
            prefs.setWakeScreenOnPower(true)
            prefs.setDashboardOverLockscreen(true)
            prefs.setAutoConnectEnabled(true)
            prefs.setDashboardModeEnabled(true)
            prefs.setShowTripSummary(false)
            prefs.setFuelFlowPulsesPerLitre(8000)
            prefs.setInjectionTimingMode(InjectionTimingMode.Atdc360)
            val trip = org.secu3.android.domain.dashboard.TripComputer(fixture.dataStore)
            assertTrue(trip.saveCorrection(1f, 1.2f))
            prefs.setOldSensorViewEnabled(true)
            prefs.setSensorGaugeStyle(SensorGaugeStyle.Sport)
            prefs.setShowLogControls(true)
            prefs.setAutoLoggingEnabled(true)
            prefs.setBinaryLogFormatEnabled(true)
            prefs.setCsvTitleEnabled(true)
            prefs.setCsvDelimiter("|")

            var expected = prefs.settings.first()
            prefs.resetSensorSettings()
            expected = expected.copy(oldSensorViewEnabled = false, sensorGaugeStyle = SensorGaugeStyle.Default)
            assertEquals(expected, prefs.settings.first())
            prefs.resetConnectionSettings()
            expected = expected.copy(connectionRetries = 5, isBackgroundWorkEnabled = false)
            assertEquals(expected, prefs.settings.first())
            prefs.resetLogSettings()
            expected = expected.copy(showLogControls = false, isAutoLoggingEnabled = false,
                isBinaryLogFormatEnabled = false, isCsvTitleEnabled = false, csvDelimiter = ";")
            assertEquals(expected, prefs.settings.first())
            assertEquals(1.2f, trip.correction.first())
            prefs.resetInstrumentSettings()
            assertEquals(1f, trip.correction.first())
            assertEquals(expected.copy(fuelFlowPulsesPerLitre = 16000, injectionTimingMode = InjectionTimingMode.Default),
                prefs.settings.first())
            prefs.resetAutoLaunchSettings()
            prefs.resetAutoLaunchSettings()
            assertEquals(defaults, prefs.settings.first())
            assertEquals(original, fixture.dataStore.data.first())
            original
        } finally {
            fixture.close()
        }
        val reopened = IsolatedUserPrefs(context, name)
        try {
            assertEquals(baseline, reopened.dataStore.data.first())
        } finally {
            reopened.close()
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
            assertFalse(initial.isAutoLoggingEnabled)
            assertFalse(initial.isUsageAnalyticsEnabled)
            assertEquals(LogExportDestination.DefaultDownloads, initial.logExportDestination)
            assertEquals(";", initial.csvDelimiter)
            assertEquals(SensorGaugeStyle.PreciseArc, initial.sensorGaugeStyle)
            assertEquals(InjectionTimingMode.Default, initial.injectionTimingMode)
            assertEquals(UserPrefs.DEFAULT_FUEL_FLOW_PULSES_PER_LITRE, initial.fuelFlowPulsesPerLitre)
            prefs.setShowLogControls(true)
            prefs.setAutoLoggingEnabled(true)
            prefs.setUsageAnalyticsEnabled(true)
            prefs.setCsvDelimiter("|")
            val updated = prefs.settings.first()
            assertTrue(updated.isAutoConnectEnabled)
            assertTrue(updated.showLogControls)
            assertTrue(updated.isAutoLoggingEnabled)
            assertTrue(updated.isUsageAnalyticsEnabled)
            prefs.setUsageAnalyticsEnabled(false)
            assertFalse(prefs.settings.first().isUsageAnalyticsEnabled)
            assertEquals("|", updated.csvDelimiter)

            for (showControls in listOf(false, true)) {
                for (automaticLogging in listOf(false, true)) {
                    prefs.setShowLogControls(showControls)
                    prefs.setAutoLoggingEnabled(automaticLogging)
                    val combination = prefs.settings.first()
                    assertEquals(showControls, combination.showLogControls)
                    assertEquals(automaticLogging, combination.isAutoLoggingEnabled)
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
    fun retiredBluetoothObservationRetriesWithoutChangingSelectionOrEnablingAutoConnect() = runBlocking {
        val fixture = IsolatedUserPrefs(context, UUID.randomUUID().toString())
        val key = booleanPreferencesKey("bluetooth_auto_launch")
        val address = "00:11:22:33:44:55"
        try {
            val prefs = fixture.prefs
            prefs.setBluetoothDeviceAddress(address)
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
            prefs.setBluetoothDeviceAddress("00:11:22:33:44:55")
            val selected = prefs.settings.first()
            assertEquals("00:11:22:33:44:55", selected.bluetoothDeviceAddress)
            val legacyKey = booleanPreferencesKey("bluetooth_auto_launch")
            fixture.dataStore.edit { it[legacyKey] = true }
            prefs.setBluetoothDeviceAddress("00:11:22:33:44:55")
            assertEquals(true, fixture.dataStore.data.first()[legacyKey])
            prefs.setBluetoothDeviceAddress("00:11:22:33:44:66")
            assertNull(fixture.dataStore.data.first()[legacyKey])
            prefs.setBluetoothDeviceAddress(null)
            assertNull(prefs.settings.first().bluetoothDeviceAddress)
            assertFalse(prefs.saveConnectionRetries("0"))
            assertFalse(prefs.saveConnectionRetries("bad"))
            assertTrue(prefs.saveConnectionRetries("7"))
            assertEquals(7, prefs.settings.first().connectionRetries)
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
}
