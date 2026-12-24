package org.secu3.android.ui.appupdate

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import java.io.IOException
import javax.inject.Inject
import kotlinx.coroutines.delay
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

    init {
        viewModelScope.launch {
            try {
                repository.availableRelease.collect { release ->
                    state.update {
                        it.copy(loading = false, release = release, hasApk = release?.let(repository::findReleaseApkAsset) != null)
                    }
                    if (release != null) repository.markShown(release.tagName)
                }
            } catch (_: IOException) {
                state.update { it.copy(loading = false) }
                messages.publish(R.string.preferences_storage_error, UiMessageDuration.LONG)
            }
        }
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
