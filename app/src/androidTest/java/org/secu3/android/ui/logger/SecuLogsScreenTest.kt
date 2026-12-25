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

import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.foundation.layout.width
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.secu3.android.R
import org.secu3.android.ui.compose.SecuComposeTheme
import java.io.File

class SecuLogsScreenTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val testDir = File(context.cacheDir, "logs-screen-test")

    @After
    fun tearDown() {
        testDir.deleteRecursively()
    }

    @Test
    fun loadingAndErrorOnlyShowEmptyMessageAfterSuccessfulRetry() {
        val state = mutableStateOf<SecuLogsUiState>(SecuLogsUiState.Loading)
        var settingsOpened = false
        composeTestRule.setContent {
            SecuLogsScreen(
                state = state.value,
                onRetry = { state.value = SecuLogsUiState.Loaded(emptyList()) },
                snackbarHostState = SnackbarHostState(),
                onBackClick = {},
                onOpenSettings = { settingsOpened = true },
                onOpenLog = {},
                onShareClick = {},
                onDownloadClick = {},
                pendingDeleteFile = null,
                onDeleteRequest = {},
                onDeleteCancel = {},
                onDeleteConfirm = {},
            )
        }

        val empty = composeTestRule.onNodeWithText(context.getString(R.string.empty_logs_list))
        empty.assertDoesNotExist()
        composeTestRule.runOnIdle { state.value = SecuLogsUiState.Error }
        empty.assertDoesNotExist()
        composeTestRule.onNodeWithText(context.getString(R.string.logs_read_error)).assertIsDisplayed()
        composeTestRule.onNodeWithText(context.getString(R.string.retry)).performClick()
        empty.assertIsDisplayed()
        composeTestRule.onAllNodesWithText(context.getString(R.string.save)).assertCountEquals(0)
        composeTestRule.onNodeWithContentDescription(context.getString(R.string.log_settings_title))
            .assertIsDisplayed().performClick()
        composeTestRule.runOnIdle { assertTrue(settingsOpened) }
    }

    @Test
    fun logFileShowsNameAndActions() {
        val file = createLogFile("secu-log-001.csv")

        composeTestRule.setContent {
            SecuLogsScreen(
                state = SecuLogsUiState.Loaded(listOf(file)),
                onRetry = {},
                snackbarHostState = SnackbarHostState(),
                onBackClick = {},
                onOpenSettings = {},
                onOpenLog = {},
                onShareClick = {},
                onDownloadClick = {},
                pendingDeleteFile = null,
                onDeleteRequest = {},
                onDeleteCancel = {},
                onDeleteConfirm = {},
            )
        }

        composeTestRule.onNodeWithText(file.name).assertIsDisplayed()
        composeTestRule.onNodeWithText(context.getString(R.string.save)).assertIsDisplayed()
        composeTestRule.onNodeWithContentDescription(context.getString(R.string.share_log_file)).assertIsDisplayed()
        composeTestRule.onNodeWithContentDescription(context.getString(R.string.delete_log_file)).assertIsDisplayed()
    }

    @Test
    fun saveButtonInvokesDownloadCallback() {
        val file = createLogFile("secu-log-save.csv")
        var savedFile: File? = null

        composeTestRule.setContent {
            SecuLogsScreen(
                state = SecuLogsUiState.Loaded(listOf(file)),
                onRetry = {},
                snackbarHostState = SnackbarHostState(),
                onBackClick = {},
                onOpenSettings = {},
                onOpenLog = {},
                onShareClick = {},
                onDownloadClick = { savedFile = it },
                pendingDeleteFile = null,
                onDeleteRequest = {},
                onDeleteCancel = {},
                onDeleteConfirm = {},
            )
        }

        composeTestRule.onNodeWithText(context.getString(R.string.save)).performClick()

        assertEquals(file, savedFile)
    }

    @Test
    fun shareButtonInvokesShareCallback() {
        val file = createLogFile("secu-log-share.csv")
        var sharedFile: File? = null

        composeTestRule.setContent {
            SecuLogsScreen(
                state = SecuLogsUiState.Loaded(listOf(file)),
                onRetry = {},
                snackbarHostState = SnackbarHostState(),
                onBackClick = {},
                onOpenSettings = {},
                onOpenLog = {},
                onShareClick = { sharedFile = it },
                onDownloadClick = {},
                pendingDeleteFile = null,
                onDeleteRequest = {},
                onDeleteCancel = {},
                onDeleteConfirm = {},
            )
        }

        composeTestRule.onNodeWithContentDescription(context.getString(R.string.share_log_file)).performClick()

        assertEquals(file, sharedFile)
    }

    @Test
    fun deleteConfirmationInvokesDeleteCallback() {
        val file = createLogFile("secu-log-delete.csv")
        var deletedFile: File? = null
        val pendingDelete = mutableStateOf<File?>(null)

        composeTestRule.setContent {
            SecuLogsScreen(
                state = SecuLogsUiState.Loaded(listOf(file)),
                onRetry = {},
                snackbarHostState = SnackbarHostState(),
                onBackClick = {},
                onOpenSettings = {},
                onOpenLog = {},
                onShareClick = {},
                onDownloadClick = {},
                pendingDeleteFile = pendingDelete.value,
                onDeleteRequest = { pendingDelete.value = it },
                onDeleteCancel = { pendingDelete.value = null },
                onDeleteConfirm = { deletedFile = pendingDelete.value; pendingDelete.value = null },
            )
        }

        composeTestRule.onNodeWithContentDescription(context.getString(R.string.delete_log_file)).performClick()
        composeTestRule.onNodeWithText(context.getString(R.string.dialog_confirm_delete_log_file_title)).assertIsDisplayed()
        composeTestRule.onNodeWithText(context.getString(R.string.dialog_confirm_delete_log_message, file.name)).assertIsDisplayed()
        composeTestRule.onNodeWithText(context.getString(android.R.string.cancel)).performClick()
        assertEquals(null, deletedFile)
        composeTestRule.onNodeWithText(file.name).assertIsDisplayed()

        composeTestRule.onNodeWithContentDescription(context.getString(R.string.delete_log_file)).performClick()
        composeTestRule.onNodeWithText(context.getString(R.string.delete)).performClick()
        assertEquals(file, deletedFile)
    }

    @Test
    fun backButtonInvokesBackCallback() {
        var clicked = false

        composeTestRule.setContent {
            SecuLogsScreen(
                state = SecuLogsUiState.Loaded(emptyList()),
                onRetry = {},
                snackbarHostState = SnackbarHostState(),
                onBackClick = { clicked = true },
                onOpenSettings = {},
                onOpenLog = {},
                onShareClick = {},
                onDownloadClick = {},
                pendingDeleteFile = null,
                onDeleteRequest = {},
                onDeleteCancel = {},
                onDeleteConfirm = {},
            )
        }

        composeTestRule.onNodeWithContentDescription(context.getString(R.string.back)).performClick()

        assertTrue(clicked)
    }

    @Test
    fun longFilenameAndActionsRemainUsableAtNarrowWidthAndLargeFontInBothThemes() {
        val name = "secu-logger-session-with-a-deliberately-long-filename-for-wrapping.csv"
        val file = createLogFile(name)
        val darkTheme = mutableStateOf(false)
        var shares = 0
        var downloads = 0
        var deleteRequests = 0
        val largeFontConfiguration = context.resources.configuration.apply {
            fontScale = 1.7f
        }

        composeTestRule.setContent {
            CompositionLocalProvider(LocalConfiguration provides largeFontConfiguration) {
                SecuComposeTheme(darkTheme = darkTheme.value) {
                    androidx.compose.foundation.layout.Box(modifier = androidx.compose.ui.Modifier.width(280.dp)) {
                        SecuLogsScreen(
                            state = SecuLogsUiState.Loaded(listOf(file)),
                            onRetry = {},
                            snackbarHostState = SnackbarHostState(),
                            onBackClick = {},
                            onOpenSettings = {},
                            onOpenLog = {},
                            onShareClick = { shares++ },
                            onDownloadClick = { downloads++ },
                            pendingDeleteFile = null,
                            onDeleteRequest = { deleteRequests++ },
                            onDeleteCancel = {},
                            onDeleteConfirm = {},
                        )
                    }
                }
            }
        }

        repeat(2) {
            val filename = composeTestRule.onNodeWithText(name).performScrollTo().assertIsDisplayed()
            filename.assertHeightIsAtLeast(60.dp)
            composeTestRule.onNodeWithContentDescription(context.getString(R.string.share_log_file))
                .performScrollTo().performClick()
            composeTestRule.onNodeWithText(context.getString(R.string.save))
                .performScrollTo().performClick()
            composeTestRule.onNodeWithContentDescription(context.getString(R.string.delete_log_file))
                .performScrollTo().performClick()
            darkTheme.value = true
            composeTestRule.waitForIdle()
        }

        assertEquals(2, shares)
        assertEquals(2, downloads)
        assertEquals(2, deleteRequests)
    }

    private fun createLogFile(name: String): File {
        testDir.mkdirs()
        return File(testDir, name).apply {
            writeText("rpm;map;tps\n900;35;0\n")
        }
    }
}
