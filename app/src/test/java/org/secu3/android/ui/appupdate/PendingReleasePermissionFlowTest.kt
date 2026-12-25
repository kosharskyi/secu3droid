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

import org.junit.Assert.assertEquals
import org.junit.Test
import org.secu3.android.network.models.Author
import org.secu3.android.network.models.GitHubRelease

class PendingReleasePermissionFlowTest {
    @Test fun permissionResultConsumesOnlyTheSelectedReleaseOnce() {
        val flow = PendingReleasePermissionFlow()
        val selected = release(1)
        flow.begin(selected)
        flow.begin(release(2))
        assertEquals(release(2), flow.complete(granted = true))
        assertEquals(null, flow.complete(granted = true))
    }

    @Test fun cancelAndDeniedResultNeverProduceARelease() {
        val flow = PendingReleasePermissionFlow()
        flow.begin(release(1))
        flow.cancel()
        assertEquals(null, flow.complete(granted = true))
        flow.begin(release(2))
        assertEquals(null, flow.complete(granted = false))
    }

    private fun release(id: Int) = GitHubRelease(
        url = "", htmlUrl = "", assetsUrl = "", uploadUrl = "", tarballUrl = "", zipballUrl = "",
        id = id, nodeId = "", tagName = "v$id", targetCommitish = "main", name = "Release $id",
        body = "", draft = false, prerelease = false, createdAt = "", publishedAt = "",
        author = Author(
            login = "", id = 1, nodeId = "", avatarUrl = "", gravatarId = "", url = "", htmlUrl = "",
            followersUrl = "", followingUrl = "", gistsUrl = "", starredUrl = "", subscriptionsUrl = "",
            organizationsUrl = "", reposUrl = "", eventsUrl = "", receivedEventsUrl = "", type = "User", siteAdmin = false,
        ), assets = emptyList(),
    )
}
