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
package org.secu3.android.ui.logger

import kotlinx.coroutines.Job
import android.content.Intent
import android.os.Build
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.CancellationException
import org.secu3.android.utils.FileHelper
import org.secu3.android.utils.prefs.LogExportDestination
import org.secu3.android.utils.logger.LogDeletionResult
import org.secu3.android.utils.logger.SecuLogger
import org.secu3.android.utils.prefs.UserPrefs
import org.secu3.android.utils.logFileMimeType
import java.io.File
import java.io.IOException
import org.secu3.android.R
import org.secu3.android.ui.messages.UiMessageDuration
import org.secu3.android.ui.messages.UiMessageQueue

@HiltViewModel
class SecuLogsViewModel @Inject constructor(
    private val fileHelper: FileHelper,
    private val userPrefs: UserPrefs,
    private val savedStateHandle: SavedStateHandle,
    private val secuLogger: SecuLogger,
    private val uiMessageQueue: UiMessageQueue,
) : ViewModel() {
    private var refreshJob: Job? = null
    private val _state = MutableStateFlow<SecuLogsUiState>(SecuLogsUiState.Loading)
    val state: StateFlow<SecuLogsUiState> = _state.asStateFlow()
    val pendingDeletePath: StateFlow<String?> = savedStateHandle.getStateFlow(KEY_PENDING_DELETE, null)
    private val effectsChannel = Channel<SecuLogsEffect>(Channel.BUFFERED)
    val effects = effectsChannel.receiveAsFlow()

    init {
        refreshFiles()
    }

    fun refreshFiles() {
        refreshJob?.cancel()
        if (_state.value is SecuLogsUiState.Error) _state.value = SecuLogsUiState.Loading
        refreshJob = viewModelScope.launch {
            _state.value = withContext(Dispatchers.IO) {
                try {
                    SecuLogsUiState.Loaded(fileHelper.listOfLogs)
                } catch (_: IOException) {
                    SecuLogsUiState.Error
                }
            }
        }
    }

    suspend fun requiresDefaultDownloadsPermission(): Boolean =
        userPrefs.settings.first().logExportDestination is LogExportDestination.DefaultDownloads && Build.VERSION.SDK_INT <= Build.VERSION_CODES.P

    fun requestDelete(file: File) {
        savedStateHandle[KEY_PENDING_DELETE] = file.absolutePath
    }

    fun cancelDelete() {
        savedStateHandle[KEY_PENDING_DELETE] = null
    }

    fun confirmDelete() {
        val path = pendingDeletePath.value ?: return
        cancelDelete()
        viewModelScope.launch {
            val result = secuLogger.deleteLogFile(File(path))
            refreshFiles()
            val failureEffect = when (result) {
                LogDeletionResult.Deleted -> null
                LogDeletionResult.Active -> SecuLogsEffect.ActiveLogDeleteRejected
                LogDeletionResult.Failed -> SecuLogsEffect.DeleteFailed
            }
            failureEffect?.let { effectsChannel.send(it) }
        }
    }

    fun requestDownloadPermission(file: File) {
        savedStateHandle[KEY_PENDING_EXPORT] = file.absolutePath
    }

    fun onDownloadPermissionResult(granted: Boolean) {
        val path = savedStateHandle.get<String>(KEY_PENDING_EXPORT) ?: return
        savedStateHandle[KEY_PENDING_EXPORT] = null
        if (granted) exportFile(File(path)) else effectsChannel.trySend(SecuLogsEffect.PermissionDenied)
    }

    fun exportFile(file: File) {
        viewModelScope.launch {
            effectsChannel.send(saveLogFile(file))
        }
    }

    private suspend fun saveLogFile(file: File): SecuLogsEffect = withContext(Dispatchers.IO) {
        try {
            val destination = fileHelper.saveLog(file, userPrefs.settings.first().logExportDestination)
            SecuLogsEffect.ExportSucceeded(destination)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: IOException) {
            uiMessageQueue.publish(R.string.preferences_storage_error, UiMessageDuration.LONG, scope = "logs")
            SecuLogsEffect.ExportFailed
        } catch (failure: Exception) {
            SecuLogsEffect.ExportFailed
        }
    }

    suspend fun getShareIntent(file: File): Intent? {
        val fileUri = try {
            fileHelper.getFileUri(file)
        } catch (_: IOException) {
            refreshFiles()
            effectsChannel.send(SecuLogsEffect.LogUnavailable)
            return null
        }
        if (fileUri == null) {
            effectsChannel.send(SecuLogsEffect.ShareFailed)
            return null
        }
        return Intent().apply {
            action = Intent.ACTION_SEND
            putExtra(Intent.EXTRA_STREAM, fileUri)
            type = logFileMimeType(file)
            flags = Intent.FLAG_GRANT_READ_URI_PERMISSION
        }
    }

    companion object {
        internal const val KEY_PENDING_EXPORT = "pending_log_export_path"
        internal const val KEY_PENDING_DELETE = "pending_log_delete_path"
    }
}

sealed interface SecuLogsUiState {
    data object Loading : SecuLogsUiState
    data object Error : SecuLogsUiState
    data class Loaded(val files: List<File>) : SecuLogsUiState
}

sealed interface SecuLogsEffect {
    data object LogUnavailable : SecuLogsEffect
    data object ShareFailed : SecuLogsEffect
    data object PermissionDenied : SecuLogsEffect
    data object ActiveLogDeleteRejected : SecuLogsEffect
    data object DeleteFailed : SecuLogsEffect
    data class ExportSucceeded(val destination: String) : SecuLogsEffect
    data object ExportFailed : SecuLogsEffect
}
