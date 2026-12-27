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
package org.secu3.android.ui.logger.settings

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.secu3.android.R
import org.secu3.android.ui.compose.SecuComposeTheme

class LogSettingsScreenTest {
    @get:Rule val compose = createComposeRule()
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val initial = LogSettingsUiState(
        showLogControls = true,
        autoLogging = false,
        writeCsvHeader = true,
        csvDelimiter = ";",
        writeBinaryLog = false,
        exportFolder = "EngineLogs",
    )

    @Test fun narrowToolbarShowsEntireLogTitleBetweenBothActions() {
        compose.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, 1.3f)) {
                SecuComposeTheme {
                    Box(Modifier.width(320.dp)) {
                        LogSettingsScreen(initial, false, {}, { _, _ -> }, {}, {}, {}, {}, {}, {})
                    }
                }
            }
        }
        val title = context.getString(R.string.log_settings_title)
        val layouts = mutableListOf<TextLayoutResult>()
        compose.onNodeWithText(title).assertIsDisplayed()
            .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
        val layout = layouts.single()
        assertTrue(!layout.hasVisualOverflow && !layout.isLineEllipsized(layout.lineCount - 1))
        compose.onNodeWithContentDescription(context.getString(R.string.back)).assertIsDisplayed()
        compose.onNodeWithContentDescription(context.getString(R.string.settings_reset_action, title)).assertIsDisplayed()
    }

    @Test fun toolbarResetDoesNotResetExportFolder() {
        var requested = false
        compose.setContent {
            LogSettingsScreen(
                initial, false, {}, { _, _ -> }, {}, {}, {}, {},
                onResetFolder = { error("Unexpected folder reset") },
                onReset = { requested = true },
            )
        }
        compose.onNodeWithContentDescription(
            context.getString(R.string.settings_reset_action, context.getString(R.string.log_settings_title)),
        ).assertIsDisplayed().performClick()
        compose.runOnIdle { assertTrue(requested) }
    }

    @Test fun togglesShowPersistedValuesAndReportChanges() {
        val toggled = mutableListOf<Pair<Int, Boolean>>()
        compose.setContent {
            SecuComposeTheme {
                LogSettingsScreen(
                    state = initial,
                    showDelimiter = false,
                    onNavigateUp = {},
                    onToggle = { key, value -> toggled += key to value },
                    onOpenDelimiter = {},
                    onSelectDelimiter = {},
                    onDismissDelimiter = {},
                    onChooseFolder = {},
                    onResetFolder = {},
                )
            }
        }

        val toggles = listOf(
            Triple(R.string.pref_show_log_controls_key, R.string.pref_show_log_controls_title, initial.showLogControls),
            Triple(R.string.pref_auto_logging_key, R.string.pref_auto_logging_title, initial.autoLogging),
            Triple(R.string.pref_log_csv_write_title_key, R.string.pref_log_csv_write_title, initial.writeCsvHeader),
        )
        toggles.forEach { (key, title, checked) ->
            val toggle = compose.onNodeWithTag("settings-toggle-$key").performScrollTo()
            if (checked) toggle.assertIsOn() else toggle.assertIsOff()
            compose.onNodeWithText(context.getString(title)).performClick()
        }
        compose.runOnIdle { assertEquals(toggles.map { (key, _, checked) -> key to !checked }, toggled) }
    }

    @Test fun formatUsesCommittedSelectionAndDisablesCsvUntilRestored() {
        val state = mutableStateOf(initial)
        val showDelimiter = mutableStateOf(false)
        val changes = mutableListOf<Pair<Int, Boolean>>()
        compose.setContent {
            SecuComposeTheme {
                LogSettingsScreen(
                    state = state.value,
                    showDelimiter = showDelimiter.value,
                    onNavigateUp = {},
                    onToggle = { key, value -> changes += key to value },
                    onOpenDelimiter = { showDelimiter.value = true },
                    onSelectDelimiter = {},
                    onDismissDelimiter = { showDelimiter.value = false },
                    onChooseFolder = {},
                    onResetFolder = {},
                )
            }
        }
        val csv = compose.onNodeWithText(context.getString(R.string.log_format_csv))
        val binary = compose.onNodeWithText(context.getString(R.string.log_format_s3l))
        val header = compose.onNodeWithTag("settings-toggle-${R.string.pref_log_csv_write_title_key}")
        val delimiter = compose.onNodeWithText(context.getString(R.string.pref_log_csv_delimiter_title))
        csv.performScrollTo().assertIsSelected().performClick()
        binary.performScrollTo().assertIsNotSelected().performClick()
        csv.assertIsSelected()
        compose.runOnIdle { assertEquals(listOf(R.string.pref_write_binary_log_key to true), changes) }
        delimiter.performScrollTo().performClick()
        compose.runOnIdle {
            assertTrue(showDelimiter.value)
            state.value = initial.copy(writeBinaryLog = true)
        }
        binary.performScrollTo().assertIsSelected().performClick()
        csv.assertIsNotSelected()
        compose.runOnIdle { assertEquals(false, showDelimiter.value) }
        header.performScrollTo().assertIsNotEnabled().assertIsOn()
        delimiter.performScrollTo().assertIsNotEnabled()
        compose.onNodeWithTag("settings-export-folder-row").assertIsEnabled()
        csv.performScrollTo().performClick()
        compose.runOnIdle {
            assertEquals(listOf(true, false).map { R.string.pref_write_binary_log_key to it }, changes)
            state.value = initial
        }
        header.performScrollTo().assertIsEnabled().assertIsOn()
        delimiter.performScrollTo().assertIsEnabled()
    }

    @Test fun onlyFolderActionsAreBlockedWhileSaving() {
        val state = mutableStateOf(initial.copy(customFolder = true, savingFolder = true))
        var resets = 0
        compose.setContent {
            SecuComposeTheme {
                LogSettingsScreen(
                    state = state.value,
                    showDelimiter = false,
                    onNavigateUp = {},
                    onToggle = { _, _ -> },
                    onOpenDelimiter = {},
                    onSelectDelimiter = {},
                    onDismissDelimiter = {},
                    onChooseFolder = {},
                    onResetFolder = { resets++ },
                )
            }
        }
        compose.onNodeWithTag("settings-export-folder-row").assertIsNotEnabled()
        val reset = compose.onNodeWithTag("settings-export-reset-row")
        reset.assertIsNotEnabled()
        compose.onNodeWithTag("settings-toggle-${R.string.pref_show_log_controls_key}").assertIsEnabled()
        compose.runOnIdle { state.value = initial.copy(customFolder = true) }
        reset.performScrollTo().assertIsEnabled().performClick()
        compose.runOnIdle {
            assertEquals(1, resets)
            state.value = initial
        }
        reset.assertDoesNotExist()
    }

    @Test fun longExportLocationWrapsAndRowActionWorksAtNarrowWidthAndLargeFontInBothThemes() {
        val darkTheme = mutableStateOf(false)
        val exportLocation = "content://com.example.documents/tree/" + "engine-log-folder/".repeat(5)
        val state = initial.copy(exportFolder = exportLocation)
        var folderSelections = 0
        compose.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale = 1.7f)) {
                SecuComposeTheme(darkTheme = darkTheme.value) {
                    Box(Modifier.width(280.dp)) {
                        LogSettingsScreen(
                            state = state,
                            showDelimiter = false,
                            onNavigateUp = {},
                            onToggle = { _, _ -> },
                            onOpenDelimiter = {},
                            onSelectDelimiter = {},
                            onDismissDelimiter = {},
                            onChooseFolder = { folderSelections++ },
                            onResetFolder = {},
                        )
                    }
                }
            }
        }

        val folderSummary = compose.onNodeWithTag("settings-export-folder-summary", useUnmergedTree = true).performScrollTo().assertIsDisplayed()
        assertTrue(folderSummary.fetchSemanticsNode().boundsInRoot.height > context.resources.displayMetrics.density * 60f)
        compose.onNodeWithText(context.getString(R.string.pref_log_export_directory_title)).performScrollTo().performClick()
        compose.runOnIdle { assertEquals(1, folderSelections) }

        darkTheme.value = true
        compose.onNodeWithTag("settings-export-folder-summary", useUnmergedTree = true).performScrollTo().assertIsDisplayed()
        compose.onNodeWithText(context.getString(R.string.pref_log_export_directory_title)).performScrollTo().performClick()
        compose.runOnIdle { assertEquals(2, folderSelections) }
    }
}
