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

import android.content.ContextWrapper
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.mutablePreferencesOf
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.secu3.android.di.modules.UtilsModule

class UserPrefsMigrationTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val migration = UserPrefsMigration(context)

    @Test
    fun productionStoreMigratesBeforeFirstReadAndKeepsLaterChanges() = runBlocking {
        val directory = File(context.cacheDir, UUID.randomUUID().toString()).apply { mkdirs() }
        val isolated = object : ContextWrapper(context) {
            override fun getApplicationContext() = this
            override fun getFilesDir() = directory
        }
        val address = "00:11:22:33:44:55"
        val folder = "content://example/tree/logs"
        val layout = stringPreferencesKey("dashboard_layout_v1")
        try {
            for (pass in 0..3) {
                val job = SupervisorJob()
                try {
                    val store = UtilsModule.getUserPrefsDataStore(isolated, CoroutineScope(job + Dispatchers.IO))
                    if (pass == 0) {
                        assertTrue(store.data.first().asMap().isEmpty())
                        store.edit {
                            it[booleanPreferencesKey("auto_launch_enabled")] = true
                            it[booleanPreferencesKey("writeLog")] = true
                            it[booleanPreferencesKey("alwaysWriteLog")] = true
                            it[booleanPreferencesKey("writeBinaryLog")] = true
                            it[booleanPreferencesKey("logCsvTitle")] = true
                            it[booleanPreferencesKey("wakelock")] = true
                            it[stringPreferencesKey("logCsvDelimeter")] = "|"
                            it[stringPreferencesKey("logExportDirectory")] = folder
                            it[stringPreferencesKey("bluetoothDeviceAddress")] = address
                            it[stringPreferencesKey("appearanceMode")] = "dark"
                            it[stringPreferencesKey("connectionRetries")] = "009"
                            it[stringPreferencesKey("fuel_flow_pulses_per_litre")] = "8000"
                            it[layout] = "saved design"
                        }
                        continue
                    }
                    val prefs = UserPrefs(isolated, store)
                    val settings = prefs.settings.first()
                    assertEquals(pass == 1, settings.isBootLaunchEnabled)
                    assertEquals(pass < 3, settings.isPowerLaunchEnabled)
                    assertTrue(settings.showLogControls)
                    assertTrue(settings.isAutoLoggingEnabled)
                    assertTrue(settings.isBinaryLogFormatEnabled)
                    assertTrue(settings.isCsvTitleEnabled)
                    assertTrue(settings.isBackgroundWorkEnabled)
                    assertEquals("|", settings.csvDelimiter)
                    assertEquals(folder, settings.logExportDirectoryUri)
                    assertEquals(address, settings.bluetoothDeviceAddress)
                    assertEquals(AppearanceMode.Dark, settings.appearanceMode)
                    assertEquals(if (pass == 1) 9 else 4, settings.connectionRetries)
                    assertEquals(8_000, settings.fuelFlowPulsesPerLitre)
                    val stored = store.data.first()
                    assertFalse(migration.shouldMigrate(stored))
                    assertEquals("saved design", stored[layout])
                    assertEquals(settings.connectionRetries, stored[intPreferencesKey("connection_retries")])
                    assertEquals(8_000, stored[intPreferencesKey("fuel_pulses_per_litre")])
                    if (pass == 1) {
                        prefs.setConnectionRetries(4)
                        prefs.setBootLaunchEnabled(false)
                    }
                    if (pass == 2) prefs.resetAutoLaunchSettings()
                } finally {
                    job.cancelAndJoin()
                }
            }
        } finally {
            directory.deleteRecursively()
        }
    }

    @Test
    fun legacyLaunchOnlyFillsMissingChoices() = runBlocking {
        val old = booleanPreferencesKey("auto_launch_enabled")
        val boot = booleanPreferencesKey("boot_launch_enabled")
        val power = booleanPreferencesKey("power_launch_enabled")
        val choices = listOf(null, false, true)
        for (legacy in choices) for (bootChoice in choices) for (powerChoice in choices) {
            val saved = mutablePreferencesOf()
            if (legacy != null) saved[old] = legacy
            if (bootChoice != null) saved[boot] = bootChoice
            if (powerChoice != null) saved[power] = powerChoice
            assertEquals(legacy != null, migration.shouldMigrate(saved))
            val migrated = migration.migrate(saved)
            assertFalse(migrated.contains(old))
            assertEquals(bootChoice ?: legacy, migrated[boot])
            assertEquals(powerChoice ?: legacy, migrated[power])
            assertFalse(migration.shouldMigrate(migrated))
            assertEquals(migrated, migration.migrate(migrated))
        }
        val invalid = mutablePreferencesOf(stringPreferencesKey("auto_launch_enabled") to "true")
        assertTrue(migration.shouldMigrate(invalid))
        assertEquals(emptyPreferences(), migration.migrate(invalid))
    }

    @Test
    fun currentValuesWinEvenWhenFalseAndMigrationIsIdempotent() = runBlocking {
        assertFalse(migration.shouldMigrate(emptyPreferences()))
        val expected = mutablePreferencesOf(
            booleanPreferencesKey("auto_logging") to false,
            stringPreferencesKey("csv_delimiter") to ",",
            intPreferencesKey("connection_retries") to 3,
            intPreferencesKey("fuel_pulses_per_litre") to 12_000,
        )
        val mixed = expected.toMutablePreferences().apply {
            this[booleanPreferencesKey("alwaysWriteLog")] = true
            this[stringPreferencesKey("logCsvDelimeter")] = "|"
            this[stringPreferencesKey("connectionRetries")] = "12"
            this[stringPreferencesKey("fuel_flow_pulses_per_litre")] = "14000"
        }
        val migrated = migration.migrate(mixed)
        assertEquals(expected, migrated)
        assertEquals(expected, migration.migrate(migrated))
    }

    @Test
    fun bluetoothCleanupFollowsOnlyTheOriginalAddress() = runBlocking {
        val old = stringPreferencesKey("bluetoothDeviceAddress")
        val current = stringPreferencesKey("bluetooth_device_address")
        val pending = booleanPreferencesKey("bluetooth_auto_launch")
        val address = "AA:11:22:33:44:55"
        val saved = mutablePreferencesOf(old to address, pending to true)
        val migrated = migration.migrate(saved)
        assertEquals(address, migrated[current])
        assertEquals(true, migrated[pending])
        saved[current] = address.lowercase()
        assertEquals(true, migration.migrate(saved)[pending])
        saved[current] = "BB:11:22:33:44:55"
        val changed = migration.migrate(saved)
        assertEquals(saved[current], changed[current])
        assertFalse(changed.contains(pending))
    }

    @Test
    fun numericConversionPreservesEffectiveRangesAndLeavesInvalidValuesAbsent() = runBlocking {
        val retries = stringPreferencesKey("connectionRetries")
        val pulses = stringPreferencesKey("fuel_flow_pulses_per_litre")
        for (invalid in listOf("", "abc", "0", "-1", "2147483648")) {
            val migrated = migration.migrate(mutablePreferencesOf(retries to invalid, pulses to invalid))
            assertTrue(migrated.asMap().isEmpty())
        }
        for (value in listOf(999, 1000, 32000, 32001)) {
            val migrated = migration.migrate(mutablePreferencesOf(retries to "50", pulses to value.toString()))
            assertEquals(30, migrated[intPreferencesKey("connection_retries")])
            assertEquals(value.takeIf { it in 1000..32000 }, migrated[intPreferencesKey("fuel_pulses_per_litre")])
        }
    }
}
