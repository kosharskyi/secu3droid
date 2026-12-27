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

import android.content.Context
import androidx.datastore.core.DataMigration
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import org.secu3.android.R

internal class UserPrefsMigration(context: Context) : DataMigration<Preferences> {
    private val flags = mapOf(
        booleanPreferencesKey("writeLog") to booleanPreferencesKey(context.getString(R.string.pref_show_log_controls_key)),
        booleanPreferencesKey("alwaysWriteLog") to booleanPreferencesKey(context.getString(R.string.pref_auto_logging_key)),
        booleanPreferencesKey("writeBinaryLog") to booleanPreferencesKey(context.getString(R.string.pref_write_binary_log_key)),
        booleanPreferencesKey("logCsvTitle") to booleanPreferencesKey(context.getString(R.string.pref_log_csv_write_title_key)),
        booleanPreferencesKey("wakelock") to booleanPreferencesKey(context.getString(R.string.pref_background_work_key)),
    )
    private val address = stringPreferencesKey(context.getString(R.string.pref_bluetooth_device_address_key))
    private val strings = mapOf(
        stringPreferencesKey("logCsvDelimeter") to stringPreferencesKey(context.getString(R.string.pref_log_csv_delimiter_key)),
        stringPreferencesKey("logExportDirectory") to stringPreferencesKey(context.getString(R.string.pref_log_export_directory_key)),
        stringPreferencesKey("bluetoothDeviceAddress") to address,
        stringPreferencesKey("appearanceMode") to stringPreferencesKey(context.getString(R.string.pref_appearance_mode_key)),
    )
    private val oldLaunch = booleanPreferencesKey("auto_launch_enabled")
    private val bootLaunch = booleanPreferencesKey(context.getString(R.string.pref_boot_launch_key))
    private val powerLaunch = booleanPreferencesKey(context.getString(R.string.pref_power_launch_key))
    private val oldRetries = stringPreferencesKey("connectionRetries")
    private val retries = intPreferencesKey(context.getString(R.string.pref_connection_retries_key))
    private val oldPulses = stringPreferencesKey("fuel_flow_pulses_per_litre")
    private val pulses = intPreferencesKey(UserPrefs.FUEL_FLOW_PULSES_PER_LITRE_KEY)

    override suspend fun shouldMigrate(currentData: Preferences): Boolean =
        flags.keys.any { currentData.contains(it) } || strings.keys.any { currentData.contains(it) } ||
            currentData.contains(oldLaunch) || currentData.contains(oldRetries) || currentData.contains(oldPulses)

    override suspend fun migrate(currentData: Preferences): Preferences {
        val saved = currentData.asMap()
        val updated = currentData.toMutablePreferences()
        for ((old, key) in flags) {
            updated.remove(old)
            val value = saved[old] as? Boolean ?: continue
            if (!updated.contains(key)) updated[key] = value
        }
        for ((old, key) in strings) {
            updated.remove(old)
            val value = saved[old] as? String ?: continue
            if (!updated.contains(key)) {
                updated[key] = value
            } else if (key == address && !value.equals(updated[address], ignoreCase = true)) {
                // A pending Android observation belongs only to the original adapter.
                updated.remove(UserPrefs.legacyBluetoothAutoLaunchKey)
            }
        }
        updated.remove(oldLaunch)
        (saved[oldLaunch] as? Boolean)?.let { enabled ->
            if (!updated.contains(bootLaunch)) updated[bootLaunch] = enabled
            if (!updated.contains(powerLaunch)) updated[powerLaunch] = enabled
        }
        updated.remove(oldRetries)
        (saved[oldRetries] as? String)?.toIntOrNull()?.let { value ->
            if (!updated.contains(retries) && value >= UserPrefs.MIN_CONNECTION_RETRIES) {
                updated[retries] = value.coerceAtMost(UserPrefs.MAX_CONNECTION_RETRIES)
            }
        }
        updated.remove(oldPulses)
        (saved[oldPulses] as? String)?.toIntOrNull()?.let { value ->
            if (!updated.contains(pulses) && value in UserPrefs.FUEL_FLOW_PULSES_PER_LITRE_MIN..UserPrefs.FUEL_FLOW_PULSES_PER_LITRE_MAX) {
                updated[pulses] = value
            }
        }
        return updated.toPreferences()
    }

    override suspend fun cleanUp() = Unit
}
