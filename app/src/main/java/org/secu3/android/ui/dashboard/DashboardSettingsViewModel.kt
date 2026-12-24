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
import org.secu3.android.utils.prefs.UserPrefs
import org.secu3.android.ui.sensors.GaugeDialRenderer
import org.secu3.android.ui.sensors.models.SensorPresentationCatalog

internal sealed interface DashboardSettingsDialog {
    data object ErrorHold : DashboardSettingsDialog
    data class AddDesign(val source: DashboardDesignSource = DashboardTemplate.Classic) : DashboardSettingsDialog
    data class RenameDesign(val design: DashboardDesign) : DashboardSettingsDialog
    data class DeleteDesign(val design: DashboardDesign) : DashboardSettingsDialog
}

internal data class DashboardSettingsState(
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
) : ViewModel() {
    private val mutableState = MutableStateFlow(DashboardSettingsState())
    val state = mutableState.asStateFlow()

    init {
        viewModelScope.launch {
            prefs.observeSettings { mutableState.update { it.copy(errorHoldMillis = null) } }
                .collect { settings -> mutableState.update { it.copy(errorHoldMillis = settings.dashboardErrorHoldMillis) } }
        }
        viewModelScope.launch {
            repository.designGallery.retryWhen { failure, _ ->
                if (failure !is IOException) return@retryWhen false
                mutableState.update { it.copy(loadFailed = true) }
                delay(1_000)
                true
            }.collect { gallery ->
                mutableState.update { it.copy(gallery = gallery, loadFailed = false) }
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

    fun setErrorHold(millis: Int) = save { prefs.setDashboardErrorHoldMillis(millis) }

    fun selectDesign(id: String) = save { repository.selectDesign(id) }

    fun deleteDesign(id: String) = save {
        repository.deleteDesign(id)
        // Keep the confirmation open until the list can hide the last design's delete button.
        state.first { it.gallery?.none { item -> item.design.id == id } == true }
    }

    private fun save(action: suspend () -> Unit) {
        if (state.value.saving) return
        mutableState.update { it.copy(saving = true, saveFailed = false) }
        viewModelScope.launch {
            try {
                action()
                mutableState.update { it.copy(saving = false, dialog = null) }
            } catch (_: IOException) {
                mutableState.update { it.copy(saving = false, saveFailed = true) }
            }
        }
    }
}
