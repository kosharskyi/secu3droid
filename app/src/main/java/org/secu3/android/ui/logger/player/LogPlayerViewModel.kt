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
package org.secu3.android.ui.logger.player

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import org.secu3.android.R
import org.secu3.android.db.SensorConfigurationRepository
import org.secu3.android.domain.sensors.SensorChartSample
import org.secu3.android.models.InjectionTimingMode
import org.secu3.android.ui.LOG_PLAYER_ROUTE
import org.secu3.android.ui.messages.UiMessageDuration
import org.secu3.android.ui.messages.UiMessageQueue
import org.secu3.android.ui.sensors.GaugeDialRenderer
import org.secu3.android.ui.sensors.SensorCardEditor
import org.secu3.android.ui.sensors.models.GaugeItem
import org.secu3.android.ui.sensors.models.IndicatorItem
import org.secu3.android.ui.sensors.models.SensorPresentationCatalog
import org.secu3.android.utils.logger.LogPlaybackSession
import org.secu3.android.utils.logger.LogPlaybackSpeed
import org.secu3.android.utils.logger.LogPlaybackState
import org.secu3.android.utils.prefs.UserPrefs

internal const val LOG_FILENAME_ARGUMENT = "filename"

@HiltViewModel
internal class LogPlayerViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val session: LogPlaybackSession,
    repository: SensorConfigurationRepository,
    userPrefs: UserPrefs,
    uiMessageQueue: UiMessageQueue,
    val presentationCatalog: SensorPresentationCatalog,
    val renderer: GaugeDialRenderer,
) : ViewModel() {
    val filename = checkNotNull(savedStateHandle.get<String>(LOG_FILENAME_ARGUMENT))
    val state = session.state
    val cardEditor = SensorCardEditor(repository, viewModelScope)
    val settings = userPrefs.observeSettings {
        uiMessageQueue.publish(R.string.preferences_storage_error, UiMessageDuration.LONG, scope = LOG_PLAYER_ROUTE)
    }.stateIn(viewModelScope, SharingStarted.Eagerly, null)
    private val gaugeStates = repository.observeGaugeStates()
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    private val chartTypes = gaugeStates.map { cards ->
        cards.filter { it.isChart }.map { it.gaugeType }.toSet()
    }.distinctUntilChanged()
    private val sample = state.map { (it as? LogPlaybackState.Ready)?.sample }.distinctUntilChanged()
    private val fuelCalibration = settings.map {
        it?.fuelFlowPulsesPerLitre ?: UserPrefs.DEFAULT_FUEL_FLOW_PULSES_PER_LITRE
    }.distinctUntilChanged()

    val gauges = combine(gaugeStates, sample, settings) { cards, frame, prefs ->
        val timing = prefs?.injectionTimingMode ?: InjectionTimingMode.Default
        val pulses = prefs?.fuelFlowPulsesPerLitre ?: UserPrefs.DEFAULT_FUEL_FLOW_PULSES_PER_LITRE
        cards.map { card ->
            val type = card.gaugeType
            val reading = frame?.let { presentationCatalog.formatReading(type, it.gauge(type, pulses), timing) }.orEmpty()
            GaugeItem(card, reading)
        }
    }

    val indicators = combine(repository.observeIndicatorStates(), sample) { cards, frame ->
        cards.map { IndicatorItem(it, frame?.isActive(it.indicatorType) == true) }
    }

    val charts = combine(
        chartTypes,
        state.map { (it as? LogPlaybackState.Ready)?.chartHistory.orEmpty() }.distinctUntilChanged(),
        fuelCalibration,
    ) { types, history, pulses ->
        types.associateWith { type ->
            history.mapNotNull { frame ->
                val value = frame.gauge(type, pulses)
                if (value.isFinite()) SensorChartSample(frame.elapsedMillis, value) else null
            }
        }
    }.flowOn(Dispatchers.Default)

    init {
        session.open(filename, viewModelScope)
        viewModelScope.launch {
            chartTypes.map { it.isNotEmpty() }.distinctUntilChanged().collect(session::setChartsEnabled)
        }
    }

    fun setVisible(visible: Boolean) = session.setVisible(visible)
    fun togglePlaying() = session.togglePlaying()
    fun seekTo(positionMillis: Long) = session.seekTo(positionMillis)
    fun stepBy(records: Int) = session.stepBy(records)
    fun setSpeed(speed: LogPlaybackSpeed) = session.setSpeed(speed)
    fun setPauseOnMarks(enabled: Boolean) = session.setPauseOnMarks(enabled)
    fun setPauseOnCheckEngine(enabled: Boolean) = session.setPauseOnCheckEngine(enabled)
}
