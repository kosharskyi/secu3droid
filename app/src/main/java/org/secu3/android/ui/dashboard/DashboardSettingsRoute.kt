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

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavBackStackEntry
import org.secu3.android.R
import org.secu3.android.domain.dashboard.DashboardDesignArchive
import org.secu3.android.models.InjectionTimingMode
import org.secu3.android.ui.MainActivity

@Composable
internal fun DashboardSettingsRoute(
    entry: NavBackStackEntry,
    onOpenTrip: (() -> Unit)?,
    activity: MainActivity,
    darkTheme: Boolean?,
    timingMode: InjectionTimingMode,
    onDarkThemeChange: (Boolean) -> Unit,
    onOpenEditor: (String) -> Unit,
    onNavigateUp: () -> Unit,
) {
    val viewModel: DashboardSettingsViewModel = viewModel(
        viewModelStoreOwner = entry,
        factory = activity.defaultViewModelProviderFactory,
        extras = entry.defaultViewModelCreationExtras,
    )
    val state by viewModel.state.collectAsStateWithLifecycle()
    val transfer = activity.dashboardTransfer
    var exportId by rememberSaveable { mutableStateOf<String?>(null) }
    val create = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(DashboardDesignArchive.MIME)) { uri ->
        val id = exportId
        exportId = null
        if (uri != null && id != null) transfer.export(uri, id, activity.getString(R.string.dashboard_default_design))
    }
    val open = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) transfer.open(uri)
    }
    var previewId by rememberSaveable { mutableStateOf<String?>(null) }
    val preview = state.gallery?.find { it.design.id == previewId }?.layout
    DashboardSystemBars(activity.window, fullscreen = preview != null)
    DashboardSettingsScreen(
        preview = preview,
        onPreview = { previewId = it },
        onImport = { open.launch(arrayOf("*/*")) },
        onExport = { id, name ->
            exportId = id
            create.launch(name.replace('/', '_').replace('\\', '_').take(80) + ".s3dd")
        },
        state = state,
        darkTheme = darkTheme,
        timingMode = timingMode,
        presentationCatalog = viewModel.presentationCatalog,
        gaugeDialRenderer = viewModel.gaugeDialRenderer,
        barRenderer = viewModel.barRenderer,
        onDarkThemeChange = onDarkThemeChange,
        onShowDialog = viewModel::showDialog,
        isValidDesignName = viewModel::isValidDesignName,
        onErrorHoldChange = viewModel::setErrorHold,
        onSavePages = viewModel::savePages,
        onSaveName = viewModel::saveName,
        onSelectDesign = viewModel::selectDesign,
        onDeleteDesign = viewModel::deleteDesign,
        onOpenEditor = onOpenEditor,
        onNavigateUp = onNavigateUp,
        onOpenTrip = onOpenTrip,
    )
}
