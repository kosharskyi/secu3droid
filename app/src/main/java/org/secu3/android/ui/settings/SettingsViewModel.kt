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
package org.secu3.android.ui.settings

import org.secu3.android.ui.compose.SettingsResetState
import org.secu3.android.connection.Secu3ConnectionManager
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import org.secu3.android.R
import org.secu3.android.domain.dashboard.TripComputer
import org.secu3.android.autolaunch.AutoLaunchController
import org.secu3.android.autolaunch.MonitoringState
import org.secu3.android.utils.prefs.AppearanceMode
import org.secu3.android.models.InjectionTimingMode
import org.secu3.android.utils.prefs.UserPrefs
import org.secu3.android.ui.messages.UiMessageDuration
import org.secu3.android.ui.messages.UiMessageQueue
import org.secu3.android.utils.analytics.UsageAnalytics

@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val userPrefs: UserPrefs,
    private val uiMessageQueue: UiMessageQueue,
    private val usageAnalytics: UsageAnalytics,
    private val autoLaunch: AutoLaunchController,
    internal val tripComputer: TripComputer,
    private val connections: Secu3ConnectionManager,
) : ViewModel() {
    internal val reset = SettingsResetState(viewModelScope, uiMessageQueue)

    fun requestConnectionReset() =
        reset.request(R.string.settings_reset_connection, connections::resetConnectionSettings)

    fun requestInstrumentReset() =
        reset.request(R.string.settings_reset_instrument, userPrefs::resetInstrumentSettings)

    fun requestAutoLaunchReset() =
        reset.request(R.string.settings_reset_autolaunch, autoLaunch::resetAutoLaunchSettings)

    private val _state = MutableStateFlow<SettingsUiState?>(null)
    val state: StateFlow<SettingsUiState?> = _state.asStateFlow()
    private val _dialog = MutableStateFlow<SettingsDialog?>(null)
    val dialog: StateFlow<SettingsDialog?> = _dialog.asStateFlow()

    init {
        viewModelScope.launch {
            combine(
                userPrefs.observeSettings { uiMessageQueue.publish(R.string.preferences_storage_error, UiMessageDuration.LONG) },
                tripComputer.correction,
                autoLaunch.monitoringState,
                ::readSettings,
            ).collect { _state.value = it }
        }
    }

    fun setBooleanPreference(keyResource: Int, value: Boolean) {
        persist(write = {
            when (keyResource) {
                R.string.pref_dashboard_over_lockscreen_key -> userPrefs.setDashboardOverLockscreen(value)
                R.string.pref_auto_connect_key -> userPrefs.setAutoConnectEnabled(value)
                R.string.pref_dashboard_mode_key -> userPrefs.setDashboardModeEnabled(value)
                R.string.pref_trip_summary_key -> userPrefs.setShowTripSummary(value)
                R.string.pref_usage_analytics_key -> usageAnalytics.setUserConsent(value)
            }
        })
    }

    fun hasAutoLaunchPermission(): Boolean = autoLaunch.hasLaunchPermission()

    fun setBootLaunchEnabled(enabled: Boolean) {
        persist(write = {
            if (!autoLaunch.setBootLaunchEnabled(enabled)) showAutoLaunchUnavailable()
        })
    }

    fun setPowerLaunchEnabled(enabled: Boolean) {
        persist(write = {
            if (!autoLaunch.setPowerLaunchEnabled(enabled)) showAutoLaunchUnavailable()
        })
    }

    fun retryMonitoring() = persist(write = autoLaunch::retryMonitoring)

    fun showAutoLaunchUnavailable() {
        uiMessageQueue.publish(R.string.auto_launch_unavailable, UiMessageDuration.LONG)
    }

    fun saveRetries(value: String) {
        if (userPrefs.parseConnectionRetries(value) == null) return
        persist(write = { userPrefs.saveConnectionRetries(value) }, onSuccess = ::dismissDialog)
    }

    fun isValidRetries(value: String): Boolean = userPrefs.parseConnectionRetries(value) != null

    fun saveFuelFlowPulsesPerLitre(value: String) {
        if (userPrefs.parseFuelFlowPulsesPerLitre(value) == null) return
        persist(
            write = { userPrefs.saveFuelFlowPulsesPerLitre(value) },
            onSuccess = ::dismissDialog,
        )
    }

    fun isValidFuelFlowPulsesPerLitre(value: String): Boolean =
        userPrefs.parseFuelFlowPulsesPerLitre(value) != null

    fun setAppearanceMode(mode: AppearanceMode) {
        persist(write = { userPrefs.setAppearanceMode(mode) }, onSuccess = ::dismissDialog)
    }

    fun setInjectionTimingMode(mode: InjectionTimingMode) {
        persist(write = { userPrefs.setInjectionTimingMode(mode) }, onSuccess = ::dismissDialog)
    }

    fun showDialog(dialog: SettingsDialog?) {
        _dialog.value = dialog
    }

    fun dismissDialog() {
        _dialog.value = null
    }

    private fun readSettings(settings: UserPrefs.Settings, correction: Float?, monitoring: MonitoringState): SettingsUiState =
        SettingsUiState(
            connectionRetries = settings.connectionRetries.toString(),
            backgroundWork = settings.isBackgroundWorkEnabled,
            appearanceMode = settings.appearanceMode,
            tripCorrection = correction,
            fuelFlowPulsesPerLitre = settings.fuelFlowPulsesPerLitre.toString(),
            injectionTimingMode = settings.injectionTimingMode,
            usageAnalyticsEnabled = settings.isUsageAnalyticsEnabled,
            bootLaunchEnabled = settings.isBootLaunchEnabled,
            dashboardOverLockscreen = settings.dashboardOverLockscreen,
            powerLaunchEnabled = settings.isPowerLaunchEnabled,
            monitoring = monitoring,
            autoConnect = settings.isAutoConnectEnabled,
            dashboardMode = settings.isDashboardModeEnabled,
            showTripSummary = settings.showTripSummary,
        )

    private fun persist(write: suspend () -> Unit, onSuccess: () -> Unit = {}) {
        viewModelScope.launch {
            try {
                write()
                onSuccess()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: IOException) {
                uiMessageQueue.publish(R.string.preferences_storage_error, UiMessageDuration.LONG)
            }
        }
    }
}
