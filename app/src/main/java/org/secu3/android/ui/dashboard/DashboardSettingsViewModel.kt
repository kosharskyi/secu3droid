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
import org.secu3.android.domain.dashboard.DashboardDesignCatalog
import org.secu3.android.domain.dashboard.DashboardLayoutRepository

internal sealed interface DashboardSettingsDialog {
    data object AddDesign : DashboardSettingsDialog
    data object SelectDesign : DashboardSettingsDialog
    data class DeleteDesign(val design: DashboardDesign) : DashboardSettingsDialog
}

internal data class DashboardSettingsState(
    val catalog: DashboardDesignCatalog? = null,
    val loadFailed: Boolean = false,
    val dialog: DashboardSettingsDialog? = null,
    val saving: Boolean = false,
    val saveFailed: Boolean = false,
)

@HiltViewModel
internal class DashboardSettingsViewModel @Inject constructor(
    private val repository: DashboardLayoutRepository,
) : ViewModel() {
    private val mutableState = MutableStateFlow(DashboardSettingsState())
    val state = mutableState.asStateFlow()

    init {
        viewModelScope.launch {
            repository.designCatalog.retryWhen { failure, _ ->
                if (failure !is IOException) return@retryWhen false
                mutableState.update { it.copy(loadFailed = true) }
                delay(1_000)
                true
            }.collect { catalog ->
                mutableState.update { it.copy(catalog = catalog, loadFailed = false) }
            }
        }
    }

    fun showDialog(dialog: DashboardSettingsDialog?) {
        mutableState.update { if (it.saving) it else it.copy(dialog = dialog, saveFailed = false) }
    }

    fun isValidDesignName(name: String) = repository.isValidDesignName(name)

    fun createDesign(name: String) = save { repository.createDesign(name) }

    fun selectDesign(id: String) = save { repository.selectDesign(id) }

    fun deleteDesign(id: String) = save {
        repository.deleteDesign(id)
        // Keep the confirmation open until the list can hide the last design's delete button.
        state.first { it.catalog?.designs?.none { design -> design.id == id } == true }
    }

    private fun save(action: suspend () -> Unit) {
        if (state.value.saving || state.value.dialog == null) return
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
