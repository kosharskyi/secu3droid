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
package org.secu3.android.ui.appupdate

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.browser.customtabs.CustomTabsIntent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.compose.LifecycleResumeEffect
import org.secu3.android.R
import org.secu3.android.ui.APP_UPDATE_ROUTE
import org.secu3.android.ui.MainActivity
import org.secu3.android.ui.compose.ConfirmationDialog
import org.secu3.android.ui.messages.UiMessageDuration

@Composable
internal fun AppUpdateRoute(vm: AppUpdateViewModel, activity: MainActivity, onBack: () -> Unit) {
    val state by vm.uiState.collectAsStateWithLifecycle()
    val tag = state.release?.tagName
    LifecycleResumeEffect(tag) {
        if (tag != null) vm.dismissBanner(tag)
        onPauseOrDispose { }
    }
    val permission = Manifest.permission.WRITE_EXTERNAL_STORAGE
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission(), vm::completePermission)
    AppUpdateScreen(
        state, onBack,
        onDownload = {
            val request = Build.VERSION.SDK_INT < Build.VERSION_CODES.Q &&
                ContextCompat.checkSelfPermission(activity, permission) != PackageManager.PERMISSION_GRANTED
            val explain = request && activity.shouldShowRequestPermissionRationale(permission)
            if (vm.beginDownload(explain) && !explain) {
                if (request) launcher.launch(permission) else vm.completePermission(true)
            }
        },
        onLink = { url ->
            val uri = url.toUri()
            if (uri.scheme in listOf("https", "http") && !uri.host.isNullOrBlank()) {
                try {
                    CustomTabsIntent.Builder().build().launchUrl(activity, uri)
                } catch (_: ActivityNotFoundException) {
                    activity.uiMessageQueue.publish(R.string.app_update_link_error, UiMessageDuration.LONG, APP_UPDATE_ROUTE)
                }
            }
        },
    )
    if (state.rationale) {
        ConfirmationDialog(
            title = R.string.download_manager_permission_rationale_title,
            message = R.string.download_manager_permission_rationale_message,
            onConfirm = { vm.confirmRationale(); launcher.launch(permission) },
            onCancel = { vm.completePermission(false) },
        )
    }
}
