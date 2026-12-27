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

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavBackStackEntry
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import org.secu3.android.R
import org.secu3.android.ui.MainActivity
import org.secu3.android.ui.compose.SecuComposeTheme
import kotlinx.coroutines.launch
import kotlinx.coroutines.CancellationException
import java.io.IOException
import java.io.File

@Composable
internal fun SecuLogsRoute(
    entry: NavBackStackEntry,
    activity: MainActivity,
    onNavigateUp: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenLog: (File) -> Unit,
) {
    val viewModel: SecuLogsViewModel = viewModel(
        viewModelStoreOwner = entry,
        factory = activity.defaultViewModelProviderFactory,
        extras = entry.defaultViewModelCreationExtras,
    )
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val coroutineScope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    var state by remember(viewModel) { mutableStateOf(viewModel.state.value) }
    var pendingDeletePath by remember(viewModel) { mutableStateOf(viewModel.pendingDeletePath.value) }
    val permissionRequest = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        viewModel.onDownloadPermissionResult(granted)
    }
    LaunchedEffect(lifecycle, viewModel, snackbarHostState) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            launch { viewModel.state.collect { state = it } }
            launch { viewModel.pendingDeletePath.collect { pendingDeletePath = it } }
            launch {
                viewModel.effects.collect { effect ->
                    val message = when (effect) {
                        SecuLogsEffect.LogUnavailable -> activity.getString(R.string.log_share_unavailable)
                        SecuLogsEffect.ShareFailed -> activity.getString(R.string.log_share_failed)
                        SecuLogsEffect.PermissionDenied -> activity.getString(R.string.log_export_permission_denied)
                        SecuLogsEffect.ActiveLogDeleteRejected -> activity.getString(R.string.log_delete_active_rejected)
                        SecuLogsEffect.DeleteFailed -> activity.getString(R.string.log_delete_failed)
                        is SecuLogsEffect.ExportSucceeded -> activity.getString(R.string.log_export_success, effect.destination)
                        SecuLogsEffect.PreferencesFailed -> activity.getString(R.string.preferences_storage_error)
                        SecuLogsEffect.ExportFolderUnavailable -> activity.getString(R.string.log_folder_unavailable)
                        SecuLogsEffect.ExportFailed -> activity.getString(R.string.log_export_failed)
                    }
                    snackbarHostState.showSnackbar(message)
                }
            }
        }
    }
    val pendingDeleteFile = pendingDeletePath?.let(::File)

    SecuComposeTheme {
        SecuLogsScreen(
            state = state,
            onRetry = viewModel::refreshFiles,
            snackbarHostState = snackbarHostState,
            onBackClick = onNavigateUp,
            onOpenSettings = onOpenSettings,
            onOpenLog = onOpenLog,
            onShareClick = { file ->
                coroutineScope.launch {
                    val intent = viewModel.getShareIntent(file) ?: return@launch
                    if (entry.lifecycle.currentState != Lifecycle.State.RESUMED) return@launch
                    try {
                        activity.startActivity(Intent.createChooser(intent, null))
                    } catch (_: ActivityNotFoundException) {
                        snackbarHostState.showSnackbar(activity.getString(R.string.log_share_failed))
                    } catch (_: SecurityException) {
                        snackbarHostState.showSnackbar(activity.getString(R.string.log_share_failed))
                    }
                }
            },
            onDownloadClick = { file ->
                coroutineScope.launch {
                    try {
                        if (viewModel.requiresDefaultDownloadsPermission() &&
                            ContextCompat.checkSelfPermission(activity, Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED
                        ) {
                            viewModel.requestDownloadPermission(file)
                            permissionRequest.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
                        } else {
                            viewModel.exportFile(file)
                        }
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (failure: IOException) {
                        activity.uiMessageQueue.publish(R.string.preferences_storage_error, org.secu3.android.ui.messages.UiMessageDuration.LONG, scope = "logs")
                    }
                }
            },
            pendingDeleteFile = pendingDeleteFile,
            onDeleteRequest = viewModel::requestDelete,
            onDeleteCancel = viewModel::cancelDelete,
            onDeleteConfirm = viewModel::confirmDelete,
        )
    }
}
