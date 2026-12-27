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

import android.net.Uri
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.secu3.android.domain.dashboard.DashboardArrangement
import org.secu3.android.domain.dashboard.DashboardBounds
import org.secu3.android.domain.dashboard.DashboardCondition
import org.secu3.android.domain.dashboard.DashboardElement
import org.secu3.android.domain.dashboard.DashboardKind
import org.secu3.android.domain.dashboard.DashboardLayout
import org.secu3.android.domain.dashboard.DashboardLayoutRepository
import org.secu3.android.domain.dashboard.DashboardSignal
import org.secu3.android.domain.dashboard.DashboardSource
import org.secu3.android.models.sensors.IndicatorType
import org.secu3.android.ui.sensors.GaugeDialRenderer
import org.secu3.android.ui.sensors.models.SensorPresentationCatalog
import java.io.IOException
import javax.inject.Inject

data class DashboardEditorState(
    val layout: DashboardLayout? = null,
    val designName: String? = null,
    val selection: Set<String> = emptySet(),
    val dirty: Boolean = false,
    val saving: Boolean = false,
    val saved: Boolean = false,
    val loadFailed: Boolean = false,
    val invalidLayout: Boolean = false,
    val saveFailed: Boolean = false,
    val importFailed: Boolean = false,
    val importing: Boolean = false,
    val canUndo: Boolean = false,
    val canRedo: Boolean = false,
    val snap: Boolean = false,
    val guides: Boolean = true,
    val preview: DashboardCondition = DashboardCondition.Inactive,
)

@HiltViewModel
class DashboardEditorViewModel @Inject constructor(
    private val repository: DashboardLayoutRepository,
    savedStateHandle: SavedStateHandle,
    val presentationCatalog: SensorPresentationCatalog,
    val gaugeDialRenderer: GaugeDialRenderer,
    val barRenderer: DashboardBarRenderer,
) : ViewModel() {
    private val designId = requireNotNull(savedStateHandle.get<String>(DASHBOARD_DESIGN_ID_ARGUMENT))
    private val mutableState = MutableStateFlow(DashboardEditorState())
    val state = mutableState.asStateFlow()

    private var baseline: DashboardLayout? = null
    private val undoHistory = ArrayDeque<DashboardEditorState>()
    private val redoHistory = ArrayDeque<DashboardEditorState>()
    private var transformStart: DashboardEditorState? = null

    init {
        load()
    }

    fun load() {
        if (state.value.layout != null) return
        mutableState.update { it.copy(loadFailed = false, invalidLayout = false) }
        viewModelScope.launch {
            try {
                val design = repository.designCatalog.first().designs.firstOrNull { it.id == designId }
                mutableState.update { it.copy(designName = design?.name) }
                val layout = repository.loadForEditing(designId)
                baseline = layout
                mutableState.update { it.copy(layout = layout) }
            } catch (failure: IOException) {
                mutableState.update {
                    it.copy(loadFailed = true, invalidLayout = failure is DashboardLayoutRepository.InvalidDashboardLayout)
                }
            }
        }
    }

    fun recover() {
        if (state.value.invalidLayout) {
            mutableState.update { it.copy(layout = DashboardLayout.factory(), loadFailed = false, dirty = true) }
        }
    }

    fun select(id: String?, multiple: Boolean = false) {
        mutableState.update { current ->
            val selection = when {
                id == null -> emptySet()
                !multiple -> setOf(id)
                id in current.selection -> current.selection - id
                else -> current.selection + id
            }
            current.copy(selection = selection, importFailed = false)
        }
    }

    fun add(kind: DashboardKind, source: DashboardSource?, indicator: IndicatorType?, signal: DashboardSignal?, errorBit: Int?) =
        edit { layout, selection -> layout.add(kind, selection.singleOrNull(), source, indicator, signal, errorBit) }

    fun addReadout(source: DashboardSource) = edit { layout, _ -> layout.addReadout(source) }

    fun change(element: DashboardElement) = edit(recordUndo = transformStart == null) { layout, selection ->
        layout.change(element) to selection
    }

    fun beginTransform() {
        if (!state.value.saving) transformStart = state.value
    }

    fun transform(id: String, bounds: DashboardBounds) {
        if (transformStart == null) return
        edit(recordUndo = false) { layout, selection ->
            val element = layout.elements.find { it.id == id } ?: return@edit layout to selection
            layout.change(element.copy(bounds = bounds)) to selection
        }
    }

    fun endTransform() {
        val snapshot = transformStart ?: return
        transformStart = null
        if (snapshot.layout != state.value.layout) {
            rememberUndo(snapshot)
            mutableState.update { it.copy(canUndo = true, canRedo = false) }
        }
    }

    fun group() = edit { layout, selection -> layout.group(selection) }
    fun arrange(action: DashboardArrangement) = edit { layout, selection -> layout.arrange(selection, action) to selection }
    fun ungroup() = edit { layout, selection -> layout.ungroup(selection, state.value.preview) }
    fun duplicate() = edit { layout, selection -> layout.duplicate(selection) }
    fun delete() = edit { layout, selection -> layout.delete(selection) to emptySet() }
    fun layer(forward: Boolean) = edit { layout, selection -> layout.layer(selection, forward) to selection }
    fun moveLayer(id: String, targetId: String) = edit { layout, _ -> layout.moveLayer(id, targetId) to setOf(id) }
    fun setFuelAverage(seconds: Int) = edit { layout, selection ->
        layout.copy(fuelAverageSeconds = seconds) to selection
    }

    fun newLayout() = edit { _, _ -> DashboardLayout() to emptySet() }
    fun reset() = edit { _, _ -> DashboardLayout.factory() to emptySet() }

    fun toggleSnap() = mutableState.update { it.copy(snap = !it.snap) }
    fun toggleGuides() = mutableState.update { it.copy(guides = !it.guides) }
    fun preview(condition: DashboardCondition) = mutableState.update { it.copy(preview = condition) }

    fun undo() = restore(undoHistory, redoHistory)
    fun redo() = restore(redoHistory, undoHistory)

    private fun restore(from: ArrayDeque<DashboardEditorState>, to: ArrayDeque<DashboardEditorState>) {
        val current = state.value
        if (current.saving || current.importing || transformStart != null) return
        val snapshot = from.removeLastOrNull() ?: return
        to.addLast(current)
        mutableState.value = current.copy(
            layout = snapshot.layout, selection = snapshot.selection, dirty = snapshot.layout != baseline,
            canUndo = undoHistory.isNotEmpty(), canRedo = redoHistory.isNotEmpty(),
            saveFailed = false, importFailed = false,
        )
    }

    fun save() {
        val current = state.value
        val layout = current.layout ?: return
        if (current.saving || current.importing) return
        mutableState.update { it.copy(saving = true, saveFailed = false) }
        viewModelScope.launch {
            try {
                repository.save(designId, layout)
                baseline = layout
                mutableState.update { it.copy(dirty = false, saving = false, saved = true) }
            } catch (_: IOException) {
                mutableState.update { it.copy(saving = false, saveFailed = true) }
            }
        }
    }

    fun importIcon(elementId: String, uri: Uri) {
        if (state.value.importing || state.value.saving) return
        mutableState.update { it.copy(importing = true, importFailed = false) }
        viewModelScope.launch {
            try {
                val id = repository.importIcon(uri)
                edit { layout, selection ->
                    val element = layout.elements.find { it.id == elementId } ?: return@edit layout to selection
                    layout.change(element.copy(customIcon = id, tintIcon = false)) to selection
                }
            } catch (_: IOException) {
                mutableState.update { it.copy(importFailed = true) }
            } catch (_: SecurityException) {
                mutableState.update { it.copy(importFailed = true) }
            } finally {
                mutableState.update { it.copy(importing = false) }
            }
        }
    }

    private fun edit(
        recordUndo: Boolean = true,
        operation: (DashboardLayout, Set<String>) -> Pair<DashboardLayout, Set<String>>,
    ) {
        val current = state.value
        val layout = current.layout ?: return
        if (current.saving || current.saved) return
        val (updated, selection) = operation(layout, current.selection)
        if (updated == layout) return
        if (recordUndo) rememberUndo(current)
        mutableState.value = current.copy(
            layout = updated, selection = selection, dirty = updated != baseline,
            canUndo = undoHistory.isNotEmpty(), canRedo = redoHistory.isNotEmpty(), saveFailed = false,
        )
    }

    private fun rememberUndo(state: DashboardEditorState) {
        redoHistory.clear()
        if (undoHistory.size == 30) undoHistory.removeFirst()
        undoHistory.addLast(state)
    }
}
