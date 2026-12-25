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
package org.secu3.android.network.models

import org.junit.Assert.assertEquals
import org.junit.Test

class GitHubReleaseTest {

    @Test
    fun displayNameReturnsReleaseNameWhenPresent() {
        val release = release(name = "Secu3Droid 0.19.0")

        assertEquals("Secu3Droid 0.19.0", release.displayName)
    }

    @Test
    fun displayNameFallsBackToTagNameWhenReleaseNameIsBlank() {
        val release = release(name = " ")

        assertEquals("v0.19.0", release.displayName)
    }

    @Test
    fun displayNameFallsBackToTagNameWhenReleaseNameIsNull() {
        val release = release(name = null)

        assertEquals("v0.19.0", release.displayName)
    }

    private fun release(name: String?): GitHubRelease {
        return GitHubRelease(
            url = "",
            htmlUrl = "",
            assetsUrl = "",
            uploadUrl = "",
            tarballUrl = "",
            zipballUrl = "",
            id = 1,
            nodeId = "",
            tagName = "v0.19.0",
            targetCommitish = "master",
            name = name,
            body = "",
            draft = false,
            prerelease = false,
            createdAt = "",
            publishedAt = "",
            author = author(),
            assets = emptyList(),
        )
    }

    private fun author(): Author {
        return Author(
            login = "",
            id = 1,
            nodeId = "",
            avatarUrl = "",
            gravatarId = "",
            url = "",
            htmlUrl = "",
            followersUrl = "",
            followingUrl = "",
            gistsUrl = "",
            starredUrl = "",
            subscriptionsUrl = "",
            organizationsUrl = "",
            reposUrl = "",
            eventsUrl = "",
            receivedEventsUrl = "",
            type = "User",
            siteAdmin = false,
        )
    }
}
