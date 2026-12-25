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

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.receiveAsFlow
import org.secu3.android.R
import org.secu3.android.domain.dashboard.TripComputer
import org.secu3.android.connection.BluetoothDeviceSetup
import org.secu3.android.connection.BluetoothPermissionPolicy
import org.secu3.android.autolaunch.AutoLaunchController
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
    val bluetoothSetup: BluetoothDeviceSetup,
    val bluetoothPermissions: BluetoothPermissionPolicy,
    internal val tripComputer: TripComputer,
) : ViewModel() {
    private val _state = MutableStateFlow<SettingsUiState?>(null)
    val state: StateFlow<SettingsUiState?> = _state.asStateFlow()
    private val _dialog = MutableStateFlow<SettingsDialog?>(null)
    val dialog: StateFlow<SettingsDialog?> = _dialog.asStateFlow()
    private val autoLaunchNotificationRequest = Channel<Unit>(Channel.CONFLATED)
    internal val autoLaunchNotificationRequests = autoLaunchNotificationRequest.receiveAsFlow()

    init {
        viewModelScope.launch {
            userPrefs.observeSettings { uiMessageQueue.publish(R.string.preferences_storage_error, UiMessageDuration.LONG) }
                .combine(tripComputer.correction, ::readSettings)
                .collect { _state.value = it }
        }
    }

    fun setBooleanPreference(keyResource: Int, value: Boolean) {
        persist(write = {
            when (keyResource) {
                R.string.pref_auto_connect_key -> userPrefs.setAutoConnectEnabled(value)
                R.string.pref_dashboard_mode_key -> userPrefs.setDashboardModeEnabled(value)
                R.string.pref_trip_summary_key -> userPrefs.setShowTripSummary(value)
                R.string.pref_usage_analytics_key -> usageAnalytics.setUserConsent(value)
            }
        })
    }

    fun hasAutoLaunchPermission(): Boolean = autoLaunch.hasLaunchPermission()

    fun setAutoLaunchEnabled(enabled: Boolean) {
        persist(write = {
            if (autoLaunch.setEnabled(enabled)) {
                if (enabled) autoLaunchNotificationRequest.trySend(Unit)
            } else {
                showAutoLaunchUnavailable()
            }
        })
    }

    fun setBluetoothAutoLaunch(enabled: Boolean, requestAssociation: ((String) -> Unit)? = null) {
        persist(write = {
            if (!bluetoothSetup.setPresenceEnabled(enabled)) {
                val address = bluetoothSetup.savedBondedDevice()?.address
                if (enabled && requestAssociation != null && address != null) requestAssociation(address)
                else showBluetoothSetupError()
            }
        })
    }

    fun showBluetoothSetupError() {
        uiMessageQueue.publish(R.string.bluetooth_setup_failed, UiMessageDuration.LONG)
    }

    fun showAutoLaunchUnavailable() {
        uiMessageQueue.publish(R.string.auto_launch_unavailable, UiMessageDuration.LONG)
    }

    fun saveRetries(value: String) {
        if (userPrefs.parsePositiveConnectionRetries(value) == null) return
        persist(write = { userPrefs.saveConnectionRetries(value) }, onSuccess = ::dismissDialog)
    }

    fun isValidRetries(value: String): Boolean = userPrefs.parsePositiveConnectionRetries(value) != null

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

    private fun readSettings(settings: UserPrefs.Settings, correction: Float?): SettingsUiState =
        SettingsUiState(
            connectionRetries = settings.connectionRetriesText,
            wakeLock = settings.isWakeLockEnabled,
            appearanceMode = settings.appearanceMode,
            tripCorrection = correction,
            fuelFlowPulsesPerLitre = settings.fuelFlowPulsesPerLitre.toString(),
            injectionTimingMode = settings.injectionTimingMode,
            usageAnalyticsEnabled = settings.isUsageAnalyticsEnabled,
            autoLaunchEnabled = settings.isAutoLaunchEnabled,
            bluetoothPresenceSupported = bluetoothSetup.supportsPresence,
            bluetoothAutoLaunch = settings.isBluetoothAutoLaunchEnabled,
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
