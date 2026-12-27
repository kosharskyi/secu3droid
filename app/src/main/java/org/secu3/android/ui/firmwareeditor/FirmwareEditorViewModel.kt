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
package org.secu3.android.ui.firmwareeditor

import android.content.Context
import android.net.Uri
import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import org.secu3.android.R
import org.secu3.android.domain.firmware.FirmwareEditorSession
import org.secu3.android.domain.firmware.FirmwareEditorSession.Result
import org.secu3.android.domain.firmware.FirmwareEditorSession.State
import org.secu3.android.domain.firmware.FirmwareExportFormat
import org.secu3.android.domain.firmware.FirmwareTransferSession
import org.secu3.android.ui.FIRMWARE_EDITOR_ROUTE
import org.secu3.android.ui.FIRMWARE_IO_ROUTE
import org.secu3.android.ui.FIRMWARE_TOOLS_ROUTE
import org.secu3.android.ui.messages.UiMessageDuration
import org.secu3.android.ui.messages.UiMessageQueue

internal sealed interface EditorStep {
    enum class Next { Open, Read, Close, Leave }
    class Read(val transfer: FirmwareEditorSession.Transfer) : EditorStep
    data object Ready : EditorStep
    class Confirm(val next: Next, val revision: State) : EditorStep
    class Format(val next: Next?) : EditorStep
    sealed interface Picker : EditorStep
    class Open(val discard: State?) : Picker
    class Import(val revision: State) : Picker
    class CopyWarning(val prompt: Result.Incompatible) : EditorStep
    class ImportWarning(val prompt: Result.ParameterCrcMismatch) : EditorStep
    class Save(val format: FirmwareExportFormat, val next: Next?, val name: String) : Picker
    class Waiting(val picker: Picker) : EditorStep
    data object Working : EditorStep
    data object Leave : EditorStep
    class Error(@StringRes val message: Int) : EditorStep
}

@HiltViewModel
internal class FirmwareEditorViewModel @Inject constructor(
    @ApplicationContext context: Context,
    freshSession: FirmwareEditorSession,
    private val messages: UiMessageQueue,
    private val transfers: FirmwareTransferSession,
) : ViewModel() {
    val session = transfers.editor ?: freshSession
    private val resolver = context.contentResolver
    val document = session.state
    private val current = MutableStateFlow<EditorStep>(EditorStep.Ready)
    val step = current.asStateFlow()

    fun request(next: EditorStep.Next) {
        if (current.value !== EditorStep.Ready) return
        val revision = document.value
        if (revision?.needsSave == true) current.value = EditorStep.Confirm(next, revision)
        else proceed(next)
    }

    fun discard(prompt: EditorStep.Confirm) {
        if (current.value === prompt) proceed(prompt.next, prompt.revision)
    }

    private fun proceed(next: EditorStep.Next?, discard: State? = null) {
        when (next) {
            null -> current.value = EditorStep.Ready
            EditorStep.Next.Open -> current.value = EditorStep.Open(discard)
            EditorStep.Next.Read -> {
                current.value = session.usbRead(discard ?: document.value, discard)?.let(EditorStep::Read)
                    ?: EditorStep.Error(R.string.editor_conflict)
            }
            EditorStep.Next.Close, EditorStep.Next.Leave -> {
                current.value = EditorStep.Working
                viewModelScope.launch {
                    val result = session.close(discard)
                    if (result == Result.Success) {
                        transfers.leaveEditor(session)
                        current.value = if (next == EditorStep.Next.Leave) EditorStep.Leave else EditorStep.Ready
                    } else current.value = failure(result)
                }
            }
        }
    }

    fun claimRead(request: EditorStep.Read) = current.compareAndSet(request, EditorStep.Ready)

    fun writeRequest(revision: State) =
        if (current.value === EditorStep.Ready) session.usbWrite(revision) else null

    fun canOpenParameters(revision: State) =
        current.value === EditorStep.Ready && document.value === revision && revision.image.details.editable

    fun importParameters(revision: State) {
        if (canOpenParameters(revision)) current.value = EditorStep.Import(revision)
    }

    fun selectIo(revision: State, slot: Int, plug: Int) = editIo { session.selectIo(revision, slot, plug) }

    fun setIoInverted(revision: State, slot: Int, inverted: Boolean) =
        editIo { session.setIoInverted(revision, slot, inverted) }

    private fun editIo(action: suspend () -> Result) {
        if (!current.compareAndSet(EditorStep.Ready, EditorStep.Working)) return
        viewModelScope.launch {
            when (action()) {
                Result.Success -> transfers.clearEditorResult(session)
                Result.Unchanged -> Unit
                else -> messages.publish(R.string.editor_conflict, UiMessageDuration.LONG, FIRMWARE_IO_ROUTE)
            }
            current.value = EditorStep.Ready
        }
    }

    fun showReadWarning(prompt: Result.Incompatible) {
        current.compareAndSet(EditorStep.Ready, EditorStep.CopyWarning(prompt))
    }

    fun confirmCopy(warning: EditorStep.CopyWarning, onSuccess: () -> Unit) {
        if (!current.compareAndSet(warning, EditorStep.Working)) return
        viewModelScope.launch {
            val result = session.confirmCopy(warning.prompt)
            if (result == Result.Success) {
                transfers.clearEditorResult(session)
                onSuccess()
                current.value = EditorStep.Ready
            } else current.value = failure(result)
        }
    }

    fun confirmImport(warning: EditorStep.ImportWarning, onSuccess: () -> Unit = {}) {
        if (!current.compareAndSet(warning, EditorStep.Working)) return
        viewModelScope.launch { finishImport(session.confirmImport(warning.prompt), onSuccess) }
    }

    fun parametersApplied() = transfers.clearEditorResult(session)

    fun saveAs() {
        val active = current.value
        if (active is EditorStep.Confirm) current.value = EditorStep.Format(active.next)
        else if (active === EditorStep.Ready && document.value != null) current.value = EditorStep.Format(null)
    }

    fun chooseFormat(format: FirmwareExportFormat) {
        val choice = current.value as? EditorStep.Format ?: return
        val name = document.value?.image?.details?.name.orEmpty()
        val stem = name.substringBeforeLast('.').ifBlank { "SECU-3-FLASH" }
        current.value = EditorStep.Save(format, choice.next, "$stem.${format.extension}")
    }

    fun dismiss(dialog: EditorStep) {
        if (current.compareAndSet(dialog, EditorStep.Ready) && dialog is EditorStep.CopyWarning && dialog.prompt.uri == null) {
            transfers.clearEditorResult(session)
        }
    }

    fun beginPicker(picker: EditorStep.Picker) = current.compareAndSet(picker, EditorStep.Waiting(picker))

    fun pickerResult(uri: Uri?, launchFailed: Boolean = false, onSuccess: () -> Unit = {}) {
        val request = (current.value as? EditorStep.Waiting)?.picker ?: return
        if (uri == null) {
            current.value = if (launchFailed) EditorStep.Error(R.string.firmware_picker_failed) else EditorStep.Ready
            return
        }
        current.value = EditorStep.Working
        viewModelScope.launch {
            val result = when (request) {
                is EditorStep.Open -> session.openFile(resolver, uri, request.discard)
                is EditorStep.Save -> session.save(resolver, uri, request.format)
                is EditorStep.Import -> return@launch finishImport(session.importParameters(request.revision, resolver, uri), onSuccess)
            }
            if (result is Result.Incompatible) current.value = EditorStep.CopyWarning(result)
            else if (result != Result.Success) current.value = failure(result)
            else {
                transfers.clearEditorResult(session)
                onSuccess()
                if (request is EditorStep.Save && request.next == null) {
                    messages.publish(R.string.editor_saved, UiMessageDuration.SHORT, FIRMWARE_TOOLS_ROUTE)
                }
                proceed((request as? EditorStep.Save)?.next)
            }
        }
    }

    private fun finishImport(result: Result, onSuccess: () -> Unit) {
        current.value = when (result) {
            is Result.ParameterCrcMismatch -> EditorStep.ImportWarning(result)
            Result.Invalid -> EditorStep.Error(R.string.firmware_invalid_eeprom)
            Result.Success, Result.Unchanged -> {
                if (result == Result.Success) {
                    transfers.clearEditorResult(session)
                    onSuccess()
                }
                messages.publish(R.string.editor_imported, UiMessageDuration.SHORT, FIRMWARE_EDITOR_ROUTE)
                EditorStep.Ready
            }
            else -> failure(result)
        }
    }

    private fun failure(result: Result) = EditorStep.Error(when (result) {
        Result.Invalid -> R.string.firmware_invalid_file
        Result.Unreadable -> R.string.firmware_unreadable
        Result.SaveFailed -> R.string.editor_save_failed
        else -> R.string.editor_conflict
    })
}
