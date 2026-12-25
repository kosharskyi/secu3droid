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

import android.graphics.Bitmap
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.secu3.android.R
import org.secu3.android.network.models.Author
import org.secu3.android.network.models.GitHubRelease
import org.secu3.android.ui.compose.SecuComposeTheme

class AppUpdateScreenTest {
    @get:Rule val compose = createComposeRule()
    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    @Test fun longNotesKeepDownloadAccessibleAndOpenGithub() {
        var downloads = 0
        var backs = 0
        var link = ""
        var dark by mutableStateOf(false)
        val item = release("## Improvements\n\n- **USB** support\n- *Bluetooth*\n\n" +
            "> Update notes\n\n---\n\n1. First\n2. Second\n\n`Code`\n\n" + "More details.\n\n".repeat(40))
        compose.setContent {
            SecuComposeTheme(dark) {
                AppUpdateScreen(AppUpdateState(loading = false, release = item, hasApk = true), { backs++ }, { downloads++ }, { link = it })
            }
        }
        compose.onNodeWithText("Improvements").assertExists()
        compose.onNodeWithText("USB support", substring = true).assertExists()
        capture("light")
        compose.runOnIdle { dark = true }
        capture("dark")
        compose.onNodeWithTag("update-download").assertIsDisplayed().performClick()
        compose.onNodeWithTag("update-github").performScrollTo().assertIsDisplayed().performClick()
        compose.onNodeWithTag("update-download").assertIsDisplayed()
        compose.onNodeWithContentDescription(context.getString(R.string.back)).performClick()
        compose.runOnIdle {
            assertEquals(1, downloads)
            assertEquals(1, backs)
            assertEquals(item.htmlUrl, link)
        }
    }

    @Test fun missingNotesAndApkAreExplained() {
        compose.setContent {
            SecuComposeTheme {
                AppUpdateScreen(AppUpdateState(false, release(null)), {}, {}, {})
            }
        }
        compose.onNodeWithText(context.getString(R.string.app_update_empty)).assertExists()
        compose.onNodeWithText(context.getString(R.string.app_update_missing)).assertExists()
        compose.onNodeWithTag("update-download").assertIsNotEnabled()
    }

    @Test fun onlyWebLinksAreInteractive() {
        compose.setContent {
            ReleaseNotesContent("[Open](https://github.com)\n\n[Ignore](file:///test)", {})
        }
        compose.onNodeWithText("Open").assert(hasClickAction() or hasAnyDescendant(hasClickAction()))
        compose.onNodeWithText("Ignore").assertHasNoClickAction()
    }

    private fun capture(theme: String) {
        val name = InstrumentationRegistry.getArguments().getString("updateScreenshot") ?: return
        val bitmap = compose.onRoot().captureToImage().asAndroidBitmap()
        File(context.getExternalFilesDir(null), "$name-$theme.png").outputStream().use {
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
        }
    }

    private fun release(notes: String?) = GitHubRelease(
        url = "", htmlUrl = "https://github.com", assetsUrl = "", uploadUrl = "", tarballUrl = "", zipballUrl = "",
        id = 3, nodeId = "", tagName = "v1.6.0", targetCommitish = "main", name = "Secu3droid 1.6.0",
        body = notes, draft = false, prerelease = false, createdAt = "", publishedAt = "2026-12-24T12:00:00Z",
        author = Author(
            login = "", id = 1, nodeId = "", avatarUrl = "", gravatarId = "", url = "", htmlUrl = "",
            followersUrl = "", followingUrl = "", gistsUrl = "", starredUrl = "", subscriptionsUrl = "",
            organizationsUrl = "", reposUrl = "", eventsUrl = "", receivedEventsUrl = "", type = "User", siteAdmin = false,
        ), assets = emptyList(),
    )
}
