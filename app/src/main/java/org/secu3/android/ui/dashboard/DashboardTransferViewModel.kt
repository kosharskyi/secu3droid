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
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import org.secu3.android.R
import org.secu3.android.domain.dashboard.DashboardDesignArchive
import org.secu3.android.domain.dashboard.DashboardLayoutRepository
import org.secu3.android.ui.messages.UiMessageDuration
import org.secu3.android.ui.messages.UiMessageQueue
import org.secu3.android.ui.sensors.GaugeDialRenderer
import org.secu3.android.ui.sensors.models.SensorPresentationCatalog
import javax.inject.Inject

@HiltViewModel
internal class DashboardTransferViewModel @Inject constructor(
    private val archive: DashboardDesignArchive,
    private val repository: DashboardLayoutRepository,
    private val messages: UiMessageQueue,
    val catalog: SensorPresentationCatalog,
    val renderer: GaugeDialRenderer,
    val barRenderer: DashboardBarRenderer,
) : ViewModel() {
    private val pending = MutableStateFlow<DashboardDesignArchive.Design?>(null)
    val preview = pending.asStateFlow()
    private val working = MutableStateFlow(false)
    val busy = working.asStateFlow()

    fun open(uri: Uri, external: Boolean = false) {
        if (pending.value != null || working.value) {
            messages.publish(R.string.dashboard_transfer_busy, UiMessageDuration.SHORT)
            return
        }
        transfer(R.string.dashboard_import_failed) { pending.value = archive.read(uri, external) }
    }

    fun dismiss() {
        if (!working.value) pending.value = null
    }

    fun validName(name: String) = repository.isValidDesignName(name)

    fun confirm(name: String) {
        val design = pending.value ?: return
        transfer(R.string.dashboard_import_save_failed) {
            repository.importDesign(name, design)
            pending.value = null
            messages.publish(R.string.dashboard_imported, UiMessageDuration.SHORT)
        }
    }

    fun export(uri: Uri, id: String, defaultName: String) = transfer(R.string.dashboard_export_failed) {
        archive.export(uri, id, defaultName)
        messages.publish(R.string.dashboard_exported, UiMessageDuration.SHORT)
    }

    private fun transfer(error: Int, action: suspend () -> Unit) {
        if (working.value) return
        working.value = true
        viewModelScope.launch {
            try {
                action()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                messages.publish(error, UiMessageDuration.LONG)
            } finally {
                working.value = false
            }
        }
    }
}
