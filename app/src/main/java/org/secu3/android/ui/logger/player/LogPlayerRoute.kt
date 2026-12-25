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

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavBackStackEntry
import org.secu3.android.models.InjectionTimingMode
import org.secu3.android.models.SensorGaugeStyle
import org.secu3.android.ui.MainActivity
import org.secu3.android.ui.sensors.SensorsScreen

@Composable
internal fun LogPlayerRoute(
    entry: NavBackStackEntry,
    activity: MainActivity,
    onNavigateUp: () -> Unit,
) {
    val viewModel: LogPlayerViewModel = viewModel(
        viewModelStoreOwner = entry,
        factory = activity.defaultViewModelProviderFactory,
        extras = entry.defaultViewModelCreationExtras,
    )
    val state by viewModel.state.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val gauges by viewModel.gauges.collectAsStateWithLifecycle(emptyList())
    val indicators by viewModel.indicators.collectAsStateWithLifecycle(emptyList())
    val charts by viewModel.charts.collectAsStateWithLifecycle(emptyMap())
    val editor = viewModel.cardEditor
    val gaugeChoices by editor.showAddGauge.collectAsStateWithLifecycle()
    val chartChoices by editor.showAddChart.collectAsStateWithLifecycle()
    val indicatorChoices by editor.showAddIndicator.collectAsStateWithLifecycle()
    LifecycleResumeEffect(viewModel) {
        viewModel.setVisible(true)
        onPauseOrDispose { viewModel.setVisible(false) }
    }
    LogPlayerScreen(
        filename = viewModel.filename,
        state = state,
        onNavigateUp = onNavigateUp,
        onTogglePlaying = viewModel::togglePlaying,
        onSeek = viewModel::seekTo,
        onStep = viewModel::stepBy,
        onSpeed = viewModel::setSpeed,
        onPauseOnMarks = viewModel::setPauseOnMarks,
        onPauseOnCheckEngine = viewModel::setPauseOnCheckEngine,
    ) { playheadMillis ->
        SensorsScreen(
            gauges = gauges,
            indicators = indicators,
            gaugeChoices = gaugeChoices,
            indicatorChoices = indicatorChoices,
            chartChoices = chartChoices,
            onAddGaugeRequest = editor::addGaugeClick,
            onAddChartRequest = editor::addChartClick,
            onAddIndicatorRequest = editor::addIndicatorClick,
            onAddGauge = editor::addGauge,
            onAddChart = editor::addChart,
            onAddIndicator = editor::addIndicator,
            onGaugeChoicesConsumed = editor::consumeGaugeChoices,
            onChartChoicesConsumed = editor::consumeChartChoices,
            onIndicatorChoicesConsumed = editor::consumeIndicatorChoices,
            onDeleteGauge = editor::deleteGauge,
            onRenameGauge = editor::renameGauge,
            onRenameIndicator = editor::renameIndicator,
            onDeleteChart = editor::deleteChart,
            onDeleteIndicator = editor::deleteIndicator,
            onUpdateGauge = editor::updateGaugeState,
            onReorderGauges = editor::gaugesSwiped,
            onReorderIndicators = editor::indicatorsSwiped,
            gaugeStyle = settings?.sensorGaugeStyle ?: SensorGaugeStyle.Default,
            injectionTimingMode = settings?.injectionTimingMode ?: InjectionTimingMode.Default,
            presentationCatalog = viewModel.presentationCatalog,
            renderer = viewModel.renderer,
            chartSamples = charts,
            chartEndMillis = playheadMillis,
        )
    }
}
