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
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Named
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.retryWhen
import kotlinx.coroutines.delay
import java.io.IOException
import org.secu3.android.R
import org.secu3.android.models.InjectionTimingMode
import org.secu3.android.models.SensorGaugeStyle

@Singleton
class UserPrefs @Inject constructor(
    @ApplicationContext context: Context,
    @Named(USER_PREFS_DATASTORE) private val dataStore: DataStore<Preferences>,
) {
    private val showLogControlsKey = booleanPreferencesKey(context.getString(R.string.pref_show_log_controls_key))
    private val autoLoggingKey = booleanPreferencesKey(context.getString(R.string.pref_auto_logging_key))
    private val writeBinaryKey = booleanPreferencesKey(context.getString(R.string.pref_write_binary_log_key))
    private val csvTitleKey = booleanPreferencesKey(context.getString(R.string.pref_log_csv_write_title_key))
    private val csvDelimiterKey = stringPreferencesKey(context.getString(R.string.pref_log_csv_delimiter_key))
    private val backgroundWorkKey = booleanPreferencesKey(context.getString(R.string.pref_background_work_key))
    private val autoConnectKey = booleanPreferencesKey(context.getString(R.string.pref_auto_connect_key))
    private val dashboardModeKey = booleanPreferencesKey(context.getString(R.string.pref_dashboard_mode_key))
    private val tripSummaryKey = booleanPreferencesKey(context.getString(R.string.pref_trip_summary_key))
    private val bootLaunchKey = booleanPreferencesKey(context.getString(R.string.pref_boot_launch_key))
    private val wakeScreenKey = booleanPreferencesKey(context.getString(R.string.pref_wake_screen_on_power_key))
    private val lockedDashboardKey = booleanPreferencesKey(context.getString(R.string.pref_dashboard_over_lockscreen_key))
    private val powerLaunchKey = booleanPreferencesKey(context.getString(R.string.pref_power_launch_key))
    private val usageAnalyticsEnabledKey = booleanPreferencesKey(USAGE_ANALYTICS_ENABLED_KEY)
    private val notificationPermissionRequestedKey = booleanPreferencesKey(context.getString(R.string.connection_notifications_permission_requested_key))
    private val appearanceKey = stringPreferencesKey(context.getString(R.string.pref_appearance_mode_key))
    private val bluetoothAddressKey = stringPreferencesKey(context.getString(R.string.pref_bluetooth_device_address_key))
    private val connectionRetriesKey = intPreferencesKey(context.getString(R.string.pref_connection_retries_key))
    private val logExportDirectoryKey = stringPreferencesKey(context.getString(R.string.pref_log_export_directory_key))
    private val oldSensorsViewKey = booleanPreferencesKey(OLD_SENSORS_VIEW_KEY)
    private val sensorGaugeStyleKey = stringPreferencesKey(SENSOR_GAUGE_STYLE_KEY)
    private val injectionTimingModeKey = stringPreferencesKey(INJECTION_TIMING_MODE_KEY)
    private val fuelFlowPulsesPerLitreKey = intPreferencesKey(FUEL_FLOW_PULSES_PER_LITRE_KEY)
    private val dashboardErrorHoldKey = intPreferencesKey("dashboard_error_hold_ms")
    private val autoReadSavedErrorsKey = booleanPreferencesKey(AUTO_READ_SAVED_ERRORS_KEY)

    val settings: Flow<Settings> = dataStore.data
        .map(::readSettings)
        .distinctUntilChanged()

    fun observeSettings(onReadFailure: (IOException) -> Unit): Flow<Settings> {
        return flow {
            var failureReported = false
            emitAll(settings
                .onEach { failureReported = false }
                .retryWhen { failure, _ ->
                    if (failure !is IOException) return@retryWhen false
                    if (!failureReported) onReadFailure(failure)
                    failureReported = true
                    delay(1_000)
                    true
                })
        }
    }

    private fun readSettings(preferences: Preferences) = Settings(
        showLogControls = preferences[showLogControlsKey] ?: false,
        isAutoLoggingEnabled = preferences[autoLoggingKey] ?: false,
        isBinaryLogFormatEnabled = preferences[writeBinaryKey] ?: false,
        isCsvTitleEnabled = preferences[csvTitleKey] ?: false,
        csvDelimiter = preferences[csvDelimiterKey] ?: ";",
        isBackgroundWorkEnabled = preferences[backgroundWorkKey] ?: false,
        autoConnect = preferences[autoConnectKey] ?: false,
        isDashboardModeEnabled = preferences[dashboardModeKey] ?: false,
        showTripSummary = preferences[tripSummaryKey] ?: true,
        isBootLaunchEnabled = preferences[bootLaunchKey] ?: false,
        wakeScreenOnPower = preferences[wakeScreenKey] ?: false,
        dashboardOverLockscreen = preferences[lockedDashboardKey] ?: false,
        isPowerLaunchEnabled = preferences[powerLaunchKey] ?: false,
        isUsageAnalyticsEnabled = preferences[usageAnalyticsEnabledKey] ?: false,
        hasRequestedConnectionNotificationPermission = preferences[notificationPermissionRequestedKey] ?: false,
        appearanceMode = AppearanceMode.fromPreference(preferences[appearanceKey]),
        bluetoothDeviceAddress = preferences[bluetoothAddressKey],
        connectionRetries = preferences[connectionRetriesKey]
            ?.takeIf { it >= MIN_CONNECTION_RETRIES }?.coerceAtMost(MAX_CONNECTION_RETRIES)
            ?: DEFAULT_CONNECTION_RETRIES,
        logExportDirectoryUri = preferences[logExportDirectoryKey],
        oldSensorViewEnabled = preferences[oldSensorsViewKey] ?: false,
        sensorGaugeStyle = SensorGaugeStyle.fromPreference(preferences[sensorGaugeStyleKey]),
        injectionTimingMode = InjectionTimingMode.fromPreference(preferences[injectionTimingModeKey]),
        fuelFlowPulsesPerLitre = preferences[fuelFlowPulsesPerLitreKey]
            ?.takeIf { it in FUEL_FLOW_PULSES_PER_LITRE_MIN..FUEL_FLOW_PULSES_PER_LITRE_MAX }
            ?: DEFAULT_FUEL_FLOW_PULSES_PER_LITRE,
        dashboardErrorHoldMillis = preferences[dashboardErrorHoldKey]?.takeIf { it in DASHBOARD_ERROR_HOLDS }
            ?: DEFAULT_DASHBOARD_ERROR_HOLD_MILLIS,
        autoReadSavedErrors = preferences[autoReadSavedErrorsKey] ?: true,
    )

    suspend fun setShowLogControls(value: Boolean) = update { this[showLogControlsKey] = value }
    suspend fun setAutoLoggingEnabled(value: Boolean) = update { this[autoLoggingKey] = value }
    suspend fun setBinaryLogFormatEnabled(value: Boolean) = update { this[writeBinaryKey] = value }
    suspend fun setCsvTitleEnabled(value: Boolean) = update { this[csvTitleKey] = value }
    suspend fun setCsvDelimiter(value: String) = update { this[csvDelimiterKey] = value }
    suspend fun setBackgroundWorkEnabled(value: Boolean) = update { this[backgroundWorkKey] = value }
    suspend fun setAutoConnectEnabled(value: Boolean) = update { this[autoConnectKey] = value }
    suspend fun setDashboardModeEnabled(value: Boolean) = update { this[dashboardModeKey] = value }
    suspend fun setShowTripSummary(value: Boolean) = update { this[tripSummaryKey] = value }
    suspend fun setBootLaunchEnabled(value: Boolean) = update { this[bootLaunchKey] = value }
    suspend fun setWakeScreenOnPower(value: Boolean) = update { this[wakeScreenKey] = value }
    suspend fun setDashboardOverLockscreen(value: Boolean) = update { this[lockedDashboardKey] = value }
    suspend fun setPowerLaunchEnabled(value: Boolean) = update { this[powerLaunchKey] = value }
    suspend fun setUsageAnalyticsEnabled(value: Boolean) = update { this[usageAnalyticsEnabledKey] = value }
    suspend fun setConnectionNotificationPermissionRequested(value: Boolean) = update { this[notificationPermissionRequestedKey] = value }
    suspend fun setAppearanceMode(value: AppearanceMode) = update { this[appearanceKey] = value.preferenceValue }
    internal suspend fun clearLegacyBluetoothObservation(stop: (String) -> Boolean) {
        val stored = dataStore.data.first()
        if (stored[legacyBluetoothAutoLaunchKey] != true) return
        val address = stored[bluetoothAddressKey]
        if (address == null || stop(address)) update { remove(legacyBluetoothAutoLaunchKey) }
    }

    suspend fun setBluetoothDeviceAddress(address: String?) = update {
        if (address == null || !address.equals(this[bluetoothAddressKey], ignoreCase = true)) remove(legacyBluetoothAutoLaunchKey)
        if (address == null) remove(bluetoothAddressKey) else this[bluetoothAddressKey] = address
    }

    suspend fun setConnectionRetries(value: Int) {
        require(value in MIN_CONNECTION_RETRIES..MAX_CONNECTION_RETRIES)
        update { this[connectionRetriesKey] = value }
    }

    suspend fun setLogExportDirectoryUri(value: String?) = update {
        if (value == null) remove(logExportDirectoryKey) else this[logExportDirectoryKey] = value
    }

    suspend fun setOldSensorViewEnabled(value: Boolean) = update { this[oldSensorsViewKey] = value }
    suspend fun setSensorGaugeStyle(value: SensorGaugeStyle) = update { this[sensorGaugeStyleKey] = value.preferenceValue }
    suspend fun setAutoReadSavedErrors(enabled: Boolean) = update { this[autoReadSavedErrorsKey] = enabled }
    suspend fun setInjectionTimingMode(value: InjectionTimingMode) = update { this[injectionTimingModeKey] = value.preferenceValue }
    suspend fun setFuelFlowPulsesPerLitre(value: Int) {
        require(value in FUEL_FLOW_PULSES_PER_LITRE_MIN..FUEL_FLOW_PULSES_PER_LITRE_MAX)
        update { this[fuelFlowPulsesPerLitreKey] = value }
    }

    suspend fun setDashboardErrorHoldMillis(value: Int) {
        require(value in DASHBOARD_ERROR_HOLDS)
        update { this[dashboardErrorHoldKey] = value }
    }

    fun parseConnectionRetries(value: String): Int? =
        value.toIntOrNull()?.takeIf { it in MIN_CONNECTION_RETRIES..MAX_CONNECTION_RETRIES }

    fun parseFuelFlowPulsesPerLitre(value: String): Int? = value.toIntOrNull()
        ?.takeIf { it in FUEL_FLOW_PULSES_PER_LITRE_MIN..FUEL_FLOW_PULSES_PER_LITRE_MAX }

    suspend fun saveFuelFlowPulsesPerLitre(value: String): Boolean {
        val pulsesPerLitre = parseFuelFlowPulsesPerLitre(value) ?: return false
        setFuelFlowPulsesPerLitre(pulsesPerLitre)
        return true
    }

    suspend fun saveConnectionRetries(value: String): Boolean {
        val retries = parseConnectionRetries(value) ?: return false
        setConnectionRetries(retries)
        return true
    }

    internal suspend fun resetConnectionSettings() = update {
        remove(connectionRetriesKey)
        remove(backgroundWorkKey)
    }

    internal suspend fun resetInstrumentSettings() = update {
        remove(fuelFlowPulsesPerLitreKey)
        remove(injectionTimingModeKey)
        remove(tripCorrectionKey)
    }

    internal suspend fun resetAutoLaunchSettings() = update {
        remove(bootLaunchKey)
        remove(powerLaunchKey)
        remove(wakeScreenKey)
        remove(autoConnectKey)
        remove(dashboardModeKey)
        remove(lockedDashboardKey)
        remove(tripSummaryKey)
    }

    internal suspend fun resetSensorSettings() = update {
        remove(oldSensorsViewKey)
        remove(sensorGaugeStyleKey)
    }

    internal suspend fun resetLogSettings() = update {
        remove(showLogControlsKey)
        remove(autoLoggingKey)
        remove(writeBinaryKey)
        remove(csvTitleKey)
        remove(csvDelimiterKey)
    }

    private suspend fun update(transform: MutablePreferences.() -> Unit) {
        dataStore.edit { it.transform() }
    }

    data class Settings(
        val showLogControls: Boolean,
        val isAutoLoggingEnabled: Boolean,
        val isBinaryLogFormatEnabled: Boolean,
        val isCsvTitleEnabled: Boolean,
        val csvDelimiter: String,
        val isBackgroundWorkEnabled: Boolean,
        private val autoConnect: Boolean,
        val isDashboardModeEnabled: Boolean,
        val showTripSummary: Boolean,
        val isBootLaunchEnabled: Boolean,
        val isPowerLaunchEnabled: Boolean,
        val wakeScreenOnPower: Boolean,
        val dashboardOverLockscreen: Boolean,
        val isUsageAnalyticsEnabled: Boolean,
        val hasRequestedConnectionNotificationPermission: Boolean,
        val appearanceMode: AppearanceMode,
        val bluetoothDeviceAddress: String?,
        val connectionRetries: Int,
        val logExportDirectoryUri: String?,
        val oldSensorViewEnabled: Boolean,
        val sensorGaugeStyle: SensorGaugeStyle,
        val injectionTimingMode: InjectionTimingMode,
        val fuelFlowPulsesPerLitre: Int,
        val dashboardErrorHoldMillis: Int,
        val autoReadSavedErrors: Boolean,
    ) {
        val shouldWakeScreen get() = isPowerLaunchEnabled && wakeScreenOnPower
        val canShowLockedDashboard get() = shouldWakeScreen && isDashboardModeEnabled && dashboardOverLockscreen
        val isAutoConnectEnabled: Boolean get() = autoConnect || isDashboardModeEnabled
        val logExportDestination: LogExportDestination
            get() = logExportDirectoryUri?.let(LogExportDestination::CustomTree) ?: LogExportDestination.DefaultDownloads
    }

    companion object {
        internal val tripCorrectionKey = floatPreferencesKey("fuel_consumption_correction")
        internal val legacyBluetoothAutoLaunchKey = booleanPreferencesKey("bluetooth_auto_launch")
        const val MIN_CONNECTION_RETRIES = 1
        const val MAX_CONNECTION_RETRIES = 30
        const val DEFAULT_CONNECTION_RETRIES = 5
        const val USER_PREFS_DATASTORE = "userPrefsDataStore"
        const val OLD_SENSORS_VIEW_KEY = "old_sensors_view"
        const val SENSOR_GAUGE_STYLE_KEY = "sensor_gauge_style"
        const val INJECTION_TIMING_MODE_KEY = "injection_timing_mode"
        const val FUEL_FLOW_PULSES_PER_LITRE_KEY = "fuel_pulses_per_litre"
        const val USAGE_ANALYTICS_ENABLED_KEY = "usage_analytics_enabled"
        const val DEFAULT_FUEL_FLOW_PULSES_PER_LITRE = 16_000
        const val FUEL_FLOW_PULSES_PER_LITRE_MIN = 1_000
        const val FUEL_FLOW_PULSES_PER_LITRE_MAX = 32_000
        const val DEFAULT_DASHBOARD_ERROR_HOLD_MILLIS = 3_000
        val DASHBOARD_ERROR_HOLDS = listOf(DEFAULT_DASHBOARD_ERROR_HOLD_MILLIS, 5_000, 10_000, 15_000, 30_000)
        const val AUTO_READ_SAVED_ERRORS_KEY = "auto_read_saved_errors"
    }
}

sealed class LogExportDestination {
    data object DefaultDownloads : LogExportDestination()
    data class CustomTree(val uri: String) : LogExportDestination()
}
