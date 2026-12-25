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
package org.secu3.android.ui.dashboard

import android.content.Context
import android.content.Intent
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.core.content.FileProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.secu3.android.domain.dashboard.DashboardDesignArchive
import org.secu3.android.domain.dashboard.DashboardLayoutRepository
import org.secu3.android.ui.MainActivity
import org.secu3.android.utils.prefs.IsolatedUserPrefs
import java.io.File

class DashboardImportTest {
    @get:Rule val compose = createEmptyComposeRule()

    @Test
    fun viewIntentShowsEditablePreviewOnceAndCanReopenAfterCancellation() {
        val app = ApplicationProvider.getApplicationContext<Context>()
        val directory = File(app.filesDir, "logs").apply { mkdirs() }
        val file = File.createTempFile("Test", ".s3dd", directory)
        val fixture = IsolatedUserPrefs(app, "view-${System.nanoTime()}")
        try {
            val uri = FileProvider.getUriForFile(app, "org.secu3.android.fileprovider", file)
            val repo = DashboardLayoutRepository(fixture.dataStore, fixture.prefs, app)
            runBlocking {
                DashboardDesignArchive(app, repo).export(uri, DashboardLayoutRepository.DEFAULT_DESIGN_ID, "Preview")
            }
            val intent = Intent(Intent.ACTION_VIEW).setDataAndType(uri, "application/octet-stream")
                .setPackage(app.packageName).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
            for (type in listOf("application/octet-stream", "application/zip", DashboardDesignArchive.MIME)) {
                val request = Intent(intent).setDataAndType(uri, type)
                assertEquals(MainActivity::class.java.name, request.resolveActivity(app.packageManager)?.className)
            }
            ActivityScenario.launch<MainActivity>(intent).use { scenario ->
                val field = compose.onNodeWithTag("dashboard-design-name")
                fun awaitField() {
                    compose.waitUntil(10_000) {
                        compose.onAllNodesWithTag("dashboard-design-name").fetchSemanticsNodes().size == 1
                    }
                    field.performScrollTo().assertIsDisplayed()
                }
                awaitField()
                field.assertTextContains("Preview").performTextReplacement("Road")
                scenario.recreate()
                awaitField()
                field.assertTextContains("Road")
                compose.onNodeWithText(app.getString(android.R.string.cancel)).performScrollTo().performClick()
                scenario.recreate()
                field.assertDoesNotExist()
                app.startActivity(intent)
                awaitField()
                field.assertTextContains("Preview")
                compose.onNodeWithTag("dashboard-create-design").performScrollTo().assertIsDisplayed()
                compose.onNodeWithText(app.getString(android.R.string.cancel)).performScrollTo().performClick()
            }
        } finally {
            runBlocking { fixture.close() }
            file.delete()
        }
    }
}
