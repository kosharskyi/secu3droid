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
package org.secu3.android.ui.diagnostics

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.secu3.android.ui.compose.SecuComposeTheme

@Composable
internal fun DiagnosticsRoute(
    viewModel: DiagnosticsViewModel,
    onNavigateUp: () -> Unit,
    onAdditionalSettings: () -> Unit,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val firmware by viewModel.firmwareInfo.collectAsStateWithLifecycle()
    val connection by viewModel.connectionState.collectAsStateWithLifecycle(initialValue = null)
    SecuComposeTheme {
        DiagnosticsScreen(
            isSecu3T = firmware?.isSecu3T,
            hasTpic8101 = firmware?.isTPIC8101,
            connectionStatus = connection,
            state = state,
            onNavigateUp = onNavigateUp,
            onAdditionalSettings = onAdditionalSettings,
            onOutputChanged = viewModel::setOutput,
            onStartOutputAutoTest = viewModel::startOutputAutoTest,
            onStopOutputAutoTest = viewModel::stopOutputAutoTest,
            onChannelSelected = viewModel::selectChannel,
            onFrequencyEdit = viewModel::editFrequency,
            onDutyEdit = viewModel::editDuty,
        )
    }
}
