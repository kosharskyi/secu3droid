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
package org.secu3.android.ui.dashboard

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.retryWhen
import org.secu3.android.connection.Secu3ConnectionManager
import org.secu3.android.R
import org.secu3.android.domain.dashboard.DashboardLayout
import org.secu3.android.domain.dashboard.DashboardBand
import org.secu3.android.domain.dashboard.DashboardTelemetrySession
import org.secu3.android.domain.dashboard.DashboardDeck
import org.secu3.android.domain.dashboard.DashboardPeakSession
import org.secu3.android.models.InjectionTimingMode
import org.secu3.android.domain.dashboard.DashboardLayoutRepository
import org.secu3.android.domain.dashboard.DashboardTelemetry
import org.secu3.android.domain.dashboard.AutomaticTripSession
import org.secu3.android.domain.dashboard.TripComputer
import org.secu3.android.domain.sensors.DashboardWarningSession
import org.secu3.android.domain.sensors.SensorChartSession
import org.secu3.android.ui.common.SensorPacketObserver
import org.secu3.android.ui.sensors.GaugeDialRenderer
import org.secu3.android.ui.sensors.models.SensorPresentationCatalog
import org.secu3.android.utils.Task
import org.secu3.android.utils.prefs.UserPrefs
import java.io.IOException
import javax.inject.Inject

@HiltViewModel
class DashboardViewModel @Inject constructor(
    manager: Secu3ConnectionManager,
    sensorPacketObserver: SensorPacketObserver,
    warningSession: DashboardWarningSession,
    private val chartSession: SensorChartSession,
    private val repository: DashboardLayoutRepository,
    userPrefs: UserPrefs,
    internal val tripComputer: TripComputer,
    val presentationCatalog: SensorPresentationCatalog,
    val gaugeDialRenderer: GaugeDialRenderer,
    val barRenderer: DashboardBarRenderer,
) : ViewModel() {
    val layout = repository.activeLayout.map<DashboardDeck, Result<DashboardDeck>> { Result.success(it) }
        .retryWhen { failure, _ ->
            if (failure !is IOException) return@retryWhen false
            emit(Result.failure(failure))
            delay(1_000)
            true
        }
    val timingMode = userPrefs.observeSettings { }.map { it.injectionTimingMode }.distinctUntilChanged()

    private val samples = combine(
        tripComputer.observe(sensorPacketObserver.observeSensors(TripComputer.SAMPLE_INTERVAL_MS), manager.connectionStateFlow, manager.firmwareInfo),
        warningSession.observe { manager.sendNewTask(Task.Secu3ReadSensors) },
    ) { sample, warnings -> sample.copy(warnings = warnings) }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(replayExpirationMillis = 0), DashboardTelemetry())

    private val automaticTrip = AutomaticTripSession(bluetooth = manager.bluetoothLiveness)
    internal val summary = automaticTrip.summary
    private val peaks = mutableMapOf<String, DashboardPeakSession>()
    internal fun dismissSummary() = automaticTrip.dismiss()

    internal val trip = samples.map { it.trip }.distinctUntilChanged()
    private val messages = Channel<Int>(Channel.BUFFERED)
    internal val tripMessages = messages.receiveAsFlow()

    fun resetTrip() = writeTrip(R.string.trip_done) { tripComputer.reset(samples.value.trip) }

    fun setTripResetKey(key: Int?) = writeTrip(R.string.trip_saved) { tripComputer.setResetKey(key) }

    private fun writeTrip(success: Int, action: suspend () -> Unit) {
        viewModelScope.launch {
            try {
                action()
                messages.send(success)
            } catch (_: IOException) {
                messages.send(R.string.trip_failed)
            }
        }
    }

    internal suspend fun selectPage(from: String, to: String) = repository.selectDesign(to, from)

    internal fun telemetry(
        layouts: Map<String, DashboardLayout>,
        active: Flow<String>,
        timing: InjectionTimingMode,
        showSummary: Boolean,
        onSound: (DashboardBand) -> Unit,
    ) = DashboardTelemetrySession(layouts)
        .observePages(samples, chartSession, active, peaks, timing, automaticTrip, showSummary, onSound)
}
