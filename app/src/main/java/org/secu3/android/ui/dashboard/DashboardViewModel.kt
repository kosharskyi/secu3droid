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
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.retryWhen
import org.secu3.android.connection.Secu3ConnectionManager
import org.secu3.android.R
import org.secu3.android.domain.dashboard.DashboardKind
import org.secu3.android.domain.dashboard.DashboardLayout
import org.secu3.android.domain.dashboard.DashboardLayoutRepository
import org.secu3.android.domain.dashboard.DashboardTelemetry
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
    repository: DashboardLayoutRepository,
    userPrefs: UserPrefs,
    private val tripComputer: TripComputer,
    val presentationCatalog: SensorPresentationCatalog,
    val gaugeDialRenderer: GaugeDialRenderer,
) : ViewModel() {
    val layout = repository.activeLayout.map<DashboardLayout, Result<DashboardLayout>> { Result.success(it) }
        .retryWhen { failure, _ ->
            if (failure !is IOException) return@retryWhen false
            emit(Result.failure(failure))
            delay(1_000)
            true
        }
    val timingMode = userPrefs.observeSettings { }.map { it.injectionTimingMode }.distinctUntilChanged()

    private val samples = combine(
        tripComputer.observe(sensorPacketObserver.observeSensors(100L), manager.connectionStateFlow, manager.firmwareInfo),
        warningSession.observe { manager.sendNewTask(Task.Secu3ReadSensors) },
    ) { sample, warnings -> sample.copy(warnings = warnings) }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(replayExpirationMillis = 0), DashboardTelemetry())

    internal val trip = samples.map { it.trip }.distinctUntilChanged()
    private val messages = Channel<Int>(Channel.BUFFERED)
    internal val tripMessages = messages.receiveAsFlow()

    fun validCorrection(value: String) = tripComputer.parseCorrection(value) != null

    fun resetTrip() = writeTrip(R.string.trip_done) { tripComputer.reset(samples.value.trip) }

    fun configureTrip(correction: String, key: Int?) = writeTrip(R.string.trip_saved) { tripComputer.configure(correction, key) }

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

    internal fun telemetry(layout: DashboardLayout) = layout.elements
        .filter { it.kind == DashboardKind.Graph }
        .mapNotNull { it.source }
        .toSet()
        .let { sources ->
            if (sources.isEmpty()) samples
            else combine(samples, chartSession.observe()) { latest, snapshot ->
                latest.copy(history = latest.chartReadings(snapshot, sources))
            }
        }.onStart { emit(DashboardTelemetry()) }
}
