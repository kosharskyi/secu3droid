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
package org.secu3.android.ui.sensors

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import org.secu3.android.db.SensorConfigurationRepository
import org.secu3.android.db.models.GaugeState
import org.secu3.android.db.models.IndicatorState
import org.secu3.android.models.sensors.GaugeType
import org.secu3.android.models.sensors.IndicatorType

internal data class ChoiceRequest<T>(val requestId: Long, val choices: List<T>)

internal class SensorCardEditor(
    private val repository: SensorConfigurationRepository,
    private val scope: CoroutineScope,
) {
    private var nextChoiceRequestId = 0L
    private val showAddGaugeFlow = MutableStateFlow<ChoiceRequest<GaugeType>?>(null)
    val showAddGauge = showAddGaugeFlow.asStateFlow()
    private val showAddChartFlow = MutableStateFlow<ChoiceRequest<GaugeType>?>(null)
    val showAddChart = showAddChartFlow.asStateFlow()
    private val showAddIndicatorFlow = MutableStateFlow<ChoiceRequest<IndicatorType>?>(null)
    val showAddIndicator = showAddIndicatorFlow.asStateFlow()

    fun consumeGaugeChoices(requestId: Long) {
        if (showAddGaugeFlow.value?.requestId == requestId) showAddGaugeFlow.value = null
    }

    fun consumeChartChoices(requestId: Long) {
        if (showAddChartFlow.value?.requestId == requestId) showAddChartFlow.value = null
    }

    fun consumeIndicatorChoices(requestId: Long) {
        if (showAddIndicatorFlow.value?.requestId == requestId) showAddIndicatorFlow.value = null
    }

    fun addGaugeClick() {
        scope.launch {
            showAddGaugeFlow.value = ChoiceRequest(++nextChoiceRequestId, repository.getAvailableGaugeTypes())
        }
    }

    fun addChartClick() {
        scope.launch {
            showAddChartFlow.value = ChoiceRequest(++nextChoiceRequestId, repository.getAvailableChartTypes())
        }
    }

    fun addGauge(gauge: GaugeType) { scope.launch { repository.addGauge(gauge) } }
    fun addChart(gauge: GaugeType) { scope.launch { repository.addChart(gauge) } }
    fun deleteGauge(gauge: GaugeType) { scope.launch { repository.deleteGauge(gauge) } }
    fun deleteChart(gauge: GaugeType) { scope.launch { repository.deleteChart(gauge) } }
    fun updateGaugeState(gaugeState: GaugeState) { scope.launch { repository.setNumericView(gaugeState.id, gaugeState.isNumericView) } }

    fun renameGauge(id: Int, name: String) { scope.launch { repository.renameGauge(id, name) } }
    fun renameIndicator(id: Int, name: String) { scope.launch { repository.renameIndicator(id, name) } }

    fun addIndicatorClick() {
        scope.launch {
            showAddIndicatorFlow.value = ChoiceRequest(++nextChoiceRequestId, repository.getAvailableIndicatorTypes())
        }
    }

    fun addIndicator(indicator: IndicatorType) { scope.launch { repository.addIndicator(indicator) } }
    fun deleteIndicator(indicator: IndicatorType) { scope.launch { repository.deleteIndicator(indicator) } }
    fun gaugesSwiped(swipedList: List<GaugeState>) { scope.launch { repository.reorderGauges(swipedList) } }
    fun indicatorsSwiped(swipedList: List<IndicatorState>) { scope.launch { repository.reorderIndicators(swipedList) } }
}
