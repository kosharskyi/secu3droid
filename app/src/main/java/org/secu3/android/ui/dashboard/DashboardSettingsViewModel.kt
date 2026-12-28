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
import dagger.hilt.android.lifecycle.HiltViewModel
import java.io.IOException
import javax.inject.Inject
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.retryWhen
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.secu3.android.domain.dashboard.DashboardDesign
import org.secu3.android.domain.dashboard.DashboardDesignPreview
import org.secu3.android.domain.dashboard.DashboardDesignSource
import org.secu3.android.domain.dashboard.DashboardLayoutRepository
import org.secu3.android.domain.dashboard.DashboardTemplate
import org.secu3.android.domain.dashboard.DashboardPages
import org.secu3.android.utils.prefs.UserPrefs
import org.secu3.android.ui.sensors.GaugeDialRenderer
import org.secu3.android.ui.sensors.models.SensorPresentationCatalog

internal sealed interface DashboardSettingsDialog {
    data class Pages(val draft: DashboardPages) : DashboardSettingsDialog
    data object General : DashboardSettingsDialog
    data object ErrorHold : DashboardSettingsDialog
    data class AddDesign(val source: DashboardDesignSource = DashboardTemplate.Classic) : DashboardSettingsDialog
    data class RenameDesign(val design: DashboardDesign) : DashboardSettingsDialog
    data class DeleteDesign(val design: DashboardDesign) : DashboardSettingsDialog
}

internal data class DashboardSettingsState(
    val pages: DashboardPages = DashboardPages(),
    val errorHoldMillis: Int? = null,
    val gallery: List<DashboardDesignPreview>? = null,
    val loadFailed: Boolean = false,
    val dialog: DashboardSettingsDialog? = null,
    val saving: Boolean = false,
    val saveFailed: Boolean = false,
)

@HiltViewModel
internal class DashboardSettingsViewModel @Inject constructor(
    private val prefs: UserPrefs,
    private val repository: DashboardLayoutRepository,
    val presentationCatalog: SensorPresentationCatalog,
    val gaugeDialRenderer: GaugeDialRenderer,
    val barRenderer: DashboardBarRenderer,
) : ViewModel() {
    private val mutableState = MutableStateFlow(DashboardSettingsState())
    val state = mutableState.asStateFlow()

    init {
        viewModelScope.launch {
            prefs.observeSettings { mutableState.update { it.copy(errorHoldMillis = null) } }
                .collect { settings -> mutableState.update { it.copy(errorHoldMillis = settings.dashboardErrorHoldMillis) } }
        }
        viewModelScope.launch {
            repository.gallerySettings.retryWhen { failure, _ ->
                if (failure !is IOException) return@retryWhen false
                mutableState.update { it.copy(loadFailed = true) }
                delay(1_000)
                true
            }.collect { (pages, gallery) ->
                mutableState.update { it.copy(pages = pages, gallery = gallery, loadFailed = false) }
            }
        }
    }

    fun showDialog(dialog: DashboardSettingsDialog?) {
        mutableState.update { if (it.saving) it else it.copy(dialog = dialog, saveFailed = false) }
    }

    fun isValidDesignName(name: String) = repository.isValidDesignName(name)

    fun saveName(name: String) {
        when (val dialog = state.value.dialog) {
            is DashboardSettingsDialog.AddDesign -> save { repository.createDesign(name, dialog.source) }
            is DashboardSettingsDialog.RenameDesign -> save { repository.renameDesign(dialog.design.id, name) }
            else -> Unit
        }
    }

    fun savePages(pages: DashboardPages) = save(DashboardSettingsDialog.General) { repository.savePages(pages) }

    fun setErrorHold(millis: Int) = save(DashboardSettingsDialog.General) { prefs.setDashboardErrorHoldMillis(millis) }

    fun selectDesign(id: String) = save { repository.selectDesign(id) }

    fun deleteDesign(id: String) = save {
        repository.deleteDesign(id)
        // Keep the confirmation open until the list can hide the last design's delete button.
        state.first { it.gallery?.none { item -> item.design.id == id } == true }
    }

    private fun save(nextDialog: DashboardSettingsDialog? = null, action: suspend () -> Unit) {
        if (state.value.saving) return
        mutableState.update { it.copy(saving = true, saveFailed = false) }
        viewModelScope.launch {
            try {
                action()
                mutableState.update { it.copy(saving = false, dialog = nextDialog) }
            } catch (_: IOException) {
                mutableState.update { it.copy(saving = false, saveFailed = true) }
            }
        }
    }
}
