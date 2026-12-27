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
package org.secu3.android.ui.logger.settings

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import androidx.core.net.toUri
import org.secu3.android.ui.compose.SettingsResetState
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.IOException
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import org.secu3.android.R
import org.secu3.android.ui.messages.UiMessageDuration
import org.secu3.android.ui.messages.UiMessageQueue
import org.secu3.android.utils.FileHelper
import org.secu3.android.utils.prefs.UserPrefs

internal data class LogSettingsUiState(
    val showLogControls: Boolean,
    val autoLogging: Boolean,
    val writeCsvHeader: Boolean,
    val csvDelimiter: String,
    val writeBinaryLog: Boolean,
    val exportFolder: String,
    val customFolder: Boolean = false,
    val folderUnavailable: Boolean = false,
    val savingFolder: Boolean = false,
)

@HiltViewModel
internal class LogSettingsViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val userPrefs: UserPrefs,
    private val fileHelper: FileHelper,
    private val uiMessageQueue: UiMessageQueue,
) : ViewModel() {
    internal val reset = SettingsResetState(viewModelScope, uiMessageQueue)

    fun requestLogReset() =
        reset.request(R.string.settings_reset_log, userPrefs::resetLogSettings)

    private val _state = MutableStateFlow<LogSettingsUiState?>(null)
    val state = _state.asStateFlow()
    private val _showDelimiter = MutableStateFlow(false)
    val showDelimiter = _showDelimiter.asStateFlow()

    private var currentFolder: String? = null
    private var folderCheck: Job? = null
    private var savingFolder = false

    init {
        viewModelScope.launch {
            userPrefs.observeSettings { reportStorageError() }.collect { settings ->
                val changed = currentFolder != settings.logExportDirectoryUri
                currentFolder = settings.logExportDirectoryUri
                _state.value = LogSettingsUiState(
                    showLogControls = settings.showLogControls,
                    autoLogging = settings.isAutoLoggingEnabled,
                    writeCsvHeader = settings.isCsvTitleEnabled,
                    csvDelimiter = settings.csvDelimiter,
                    writeBinaryLog = settings.isBinaryLogFormatEnabled,
                    exportFolder = folderSummary(settings.logExportDirectoryUri),
                    customFolder = currentFolder != null,
                    folderUnavailable = !changed && _state.value?.folderUnavailable == true,
                    savingFolder = savingFolder,
                )
                if (changed) refreshFolder()
            }
        }
    }

    fun setBooleanPreference(keyResource: Int, value: Boolean) {
        persist {
            when (keyResource) {
                R.string.pref_show_log_controls_key -> userPrefs.setShowLogControls(value)
                R.string.pref_auto_logging_key -> userPrefs.setAutoLoggingEnabled(value)
                R.string.pref_log_csv_write_title_key -> userPrefs.setCsvTitleEnabled(value)
                R.string.pref_write_binary_log_key -> userPrefs.setBinaryLogFormatEnabled(value)
            }
        }
    }

    fun openDelimiter() {
        _showDelimiter.value = true
    }

    fun dismissDelimiter() {
        _showDelimiter.value = false
    }

    fun setDelimiter(value: String) {
        persist {
            userPrefs.setCsvDelimiter(value)
            dismissDelimiter()
        }
    }

    fun refreshFolder() {
        folderCheck?.cancel()
        val uri = currentFolder ?: return
        if (savingFolder) return
        folderCheck = viewModelScope.launch {
            val available = fileHelper.isExportFolderAvailable(uri.toUri())
            _state.value = _state.value?.copy(folderUnavailable = !available)
        }
    }

    fun saveExportFolder(uri: Uri?, resultFlags: Int = 0) {
        if (savingFolder) return
        folderCheck?.cancel()
        savingFolder = true
        _state.value = _state.value?.copy(savingFolder = true)
        viewModelScope.launch {
            try {
                val message = when (fileHelper.changeExportFolder(userPrefs, uri, resultFlags)) {
                    FileHelper.FolderResult.Saved -> null
                    FileHelper.FolderResult.NoWriteAccess -> R.string.log_folder_no_write
                    FileHelper.FolderResult.GrantFailed -> R.string.log_folder_grant_failed
                    FileHelper.FolderResult.Unavailable -> R.string.log_folder_unavailable
                }
                if (message != null) uiMessageQueue.publish(message, UiMessageDuration.LONG)
            } catch (_: IOException) {
                reportStorageError()
            } finally {
                savingFolder = false
                _state.value = _state.value?.copy(savingFolder = false)
                refreshFolder()
            }
        }
    }

    private fun persist(write: suspend () -> Unit) {
        viewModelScope.launch {
            try {
                write()
            } catch (failure: IOException) {
                reportStorageError()
            }
        }
    }

    private fun reportStorageError() {
        uiMessageQueue.publish(R.string.preferences_storage_error, UiMessageDuration.LONG)
    }

    private fun folderSummary(uri: String?): String {
        if (uri == null) return context.getString(R.string.pref_log_export_directory_default)
        val folder = runCatching {
            val treeDocumentId = DocumentsContract.getTreeDocumentId(uri.toUri())
            treeDocumentId.substringAfter(':').ifBlank { treeDocumentId }
        }.getOrNull()
        return folder?.takeIf { it.isNotBlank() } ?: context.getString(R.string.log_folder_unknown)
    }
}
