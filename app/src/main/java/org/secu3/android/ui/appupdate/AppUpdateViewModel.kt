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

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import java.io.IOException
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.secu3.android.R
import org.secu3.android.network.models.GitHubRelease
import org.secu3.android.network.releases.ReleaseRepository
import org.secu3.android.ui.APP_UPDATE_ROUTE
import org.secu3.android.ui.messages.UiMessageDuration
import org.secu3.android.ui.messages.UiMessageQueue

internal data class AppUpdateState(
    val loading: Boolean = true,
    val release: GitHubRelease? = null,
    val bannerTag: String? = null,
    val hasApk: Boolean = false,
    val busy: Boolean = false,
    val rationale: Boolean = false,
)

@HiltViewModel
internal class AppUpdateViewModel @Inject constructor(
    private val repository: ReleaseRepository,
    private val messages: UiMessageQueue,
) : ViewModel() {
    private val pending = PendingReleasePermissionFlow()
    private val state = MutableStateFlow(AppUpdateState())
    val uiState = state.asStateFlow()

    private var acknowledgedTag: String? = null

    init {
        releaseTask {
            repository.availableRelease.collect { release ->
                state.update {
                    it.copy(loading = false, release = release, hasApk = release?.let(repository::findReleaseApkAsset) != null)
                }
            }
        }
        releaseTask {
            withContext(Dispatchers.IO) { repository.refresh() }
            val tag = repository.pendingBannerTag()
            // Details may have been opened from the cache while the request was in flight.
            if (tag != acknowledgedTag) state.update { it.copy(bannerTag = tag) }
        }
    }

    private fun releaseTask(block: suspend () -> Unit) {
        viewModelScope.launch {
            try {
                block()
            } catch (_: IOException) {
                state.update { it.copy(loading = false) }
                messages.publish(R.string.preferences_storage_error, UiMessageDuration.LONG)
            }
        }
    }

    fun markShown(tag: String) {
        if (acknowledgedTag == tag) return
        acknowledgedTag = tag
        releaseTask { repository.markShown(tag) }
    }

    fun dismissBanner(tag: String) {
        markShown(tag)
        hideShownBanner()
    }

    fun hideShownBanner() {
        if (state.value.bannerTag == acknowledgedTag) state.update { it.copy(bannerTag = null) }
    }

    fun cancelPendingPermission() {
        if (pending.cancel()) state.update { it.copy(busy = false, rationale = false) }
    }

    fun beginDownload(needsRationale: Boolean): Boolean {
        val current = state.value
        val release = current.release ?: return false
        if (current.busy || !current.hasApk) return false
        pending.begin(release)
        state.update { it.copy(busy = true, rationale = needsRationale) }
        return true
    }

    fun confirmRationale() {
        state.update { it.copy(rationale = false) }
    }

    fun completePermission(granted: Boolean) {
        val release = pending.complete(granted)
        if (release == null) {
            state.update { it.copy(busy = false, rationale = false) }
            return
        }
        viewModelScope.launch {
            val started = repository.downloadReleaseFile(release)
            messages.publish(
                if (started) R.string.app_update_started else R.string.app_update_failed,
                UiMessageDuration.SHORT, scope = APP_UPDATE_ROUTE,
            )
            delay(600)
            state.update { it.copy(busy = false) }
        }
    }
}
