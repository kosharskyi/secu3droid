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
package org.secu3.android.ui.sensors.settings

import org.secu3.android.ui.compose.SettingsResetState
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import org.secu3.android.R
import org.secu3.android.ui.messages.UiMessageDuration
import org.secu3.android.ui.messages.UiMessageQueue
import org.secu3.android.models.SensorGaugeStyle
import org.secu3.android.utils.prefs.UserPrefs

data class SensorsSettingsUiState(
    val oldView: Boolean = false,
    val gaugeStyle: SensorGaugeStyle = SensorGaugeStyle.Default,
)

@HiltViewModel
class SensorsSettingsViewModel @Inject constructor(
    private val userPrefs: UserPrefs,
    private val uiMessageQueue: UiMessageQueue,
) : ViewModel() {
    internal val reset = SettingsResetState(viewModelScope, uiMessageQueue)

    fun requestSensorReset() =
        reset.request(R.string.settings_reset_sensor, userPrefs::resetSensorSettings)

    private val _state = MutableStateFlow<SensorsSettingsUiState?>(null)
    val state: StateFlow<SensorsSettingsUiState?> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            userPrefs.observeSettings { uiMessageQueue.publish(R.string.preferences_storage_error, UiMessageDuration.LONG, scope = "sensor-settings") }
                .collect { settings -> _state.value = readState(settings) }
        }
    }

    fun setOldView(enabled: Boolean) {
        persist { userPrefs.setOldSensorViewEnabled(enabled) }
    }

    fun setGaugeStyle(style: SensorGaugeStyle) {
        persist { userPrefs.setSensorGaugeStyle(style) }
    }

    private fun persist(write: suspend () -> Unit) {
        viewModelScope.launch {
            try {
                write()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: IOException) {
                uiMessageQueue.publish(R.string.preferences_storage_error, UiMessageDuration.LONG, scope = "sensor-settings")
            }
        }
    }

    private fun readState(settings: UserPrefs.Settings) = SensorsSettingsUiState(
        oldView = settings.oldSensorViewEnabled,
        gaugeStyle = settings.sensorGaugeStyle,
    )

}
