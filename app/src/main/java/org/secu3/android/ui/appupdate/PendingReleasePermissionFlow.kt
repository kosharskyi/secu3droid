package org.secu3.android.ui.appupdate

import org.secu3.android.network.models.GitHubRelease

internal class PendingReleasePermissionFlow {
    private var requestedRelease: GitHubRelease? = null
    fun begin(release: GitHubRelease) { requestedRelease = release }
    fun complete(granted: Boolean): GitHubRelease? = requestedRelease.also { requestedRelease = null }.takeIf { granted }
    fun cancel(): Boolean {
        val wasPending = requestedRelease != null
        requestedRelease = null
        return wasPending
    }
}
