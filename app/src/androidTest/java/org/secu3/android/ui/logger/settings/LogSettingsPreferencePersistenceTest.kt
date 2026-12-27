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

import android.app.Activity
import android.content.ContentResolver
import android.content.ContextWrapper
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.SystemClock
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import androidx.lifecycle.Lifecycle
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.secu3.android.R
import org.secu3.android.ui.MainActivity
import org.secu3.android.ui.LOGS_ROUTE
import org.secu3.android.ui.LOG_SETTINGS_ROUTE
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.secu3.android.utils.FileHelper
import org.secu3.android.utils.prefs.IsolatedUserPrefs

class LogSettingsPreferencePersistenceTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    @Test fun automaticLoggingPreferencePersistsWithoutStartingUntilConnectionAdmission() {
        val initial = runBlocking { compose.activity.userPrefs.settings.first() }
        val files = FileHelper(compose.activity, org.secu3.android.utils.analytics.UsageAnalytics(compose.activity, compose.activity.userPrefs))
        val existingLogs = files.listOfLogs.toSet()
        try {
            runBlocking {
                compose.activity.userPrefs.setShowLogControls(true)
                compose.activity.userPrefs.setAutoLoggingEnabled(false)
            }
            openLogSettings()
            val tag = "settings-toggle-${R.string.pref_auto_logging_key}"
            compose.onNodeWithTag(tag).performScrollTo().assertIsOff().performClick()
            compose.waitUntil(5_000) {
                runBlocking { compose.activity.userPrefs.settings.first().isAutoLoggingEnabled }
            }
            compose.activityRule.scenario.recreate()
            compose.waitForIdle()
            compose.onNodeWithTag(tag).performScrollTo().assertIsOn()
            assertEquals("Settings alone do not admit a logger session", existingLogs, files.listOfLogs.toSet())
            compose.activityRule.scenario.recreate()
            compose.waitForIdle()
            assertEquals("Activity recreation does not admit a logger session", existingLogs, files.listOfLogs.toSet())
        } finally {
            runBlocking {
                compose.activity.userPrefs.setAutoLoggingEnabled(initial.isAutoLoggingEnabled)
                compose.activity.userPrefs.setShowLogControls(initial.showLogControls)
            }
            compose.waitForIdle()
        }
    }

    @Test fun showLogControlsPersistsAcrossRecreationAndReentryAndTracksExternalChanges() {
        val originalValue = runBlocking { compose.activity.userPrefs.settings.first().showLogControls }
        try {
            openLogSettings()
            assertEquals(LOG_SETTINGS_ROUTE, compose.activity.rootNavigationController?.currentDestination?.route)
            val toggle = compose.onNodeWithTag("settings-toggle-${R.string.pref_show_log_controls_key}")
            if (originalValue) toggle.assertIsOn() else toggle.assertIsOff()
            compose.onNodeWithText(compose.activity.getString(R.string.pref_show_log_controls_title)).performClick()
            compose.waitForIdle()
            val changedValue = !originalValue
            if (changedValue) toggle.assertIsOn() else toggle.assertIsOff()
            compose.waitUntil(5_000) {
                runBlocking { compose.activity.userPrefs.settings.first().showLogControls == changedValue }
            }
            assertEquals(changedValue, runBlocking { compose.activity.userPrefs.settings.first().showLogControls })

            compose.activityRule.scenario.recreate()
            compose.waitForIdle()
            if (changedValue) compose.onNodeWithTag("settings-toggle-${R.string.pref_show_log_controls_key}").assertIsOn()
            else compose.onNodeWithTag("settings-toggle-${R.string.pref_show_log_controls_key}").assertIsOff()

            runBlocking { compose.activity.userPrefs.setShowLogControls(originalValue) }
            compose.waitForIdle()
            if (originalValue) compose.onNodeWithTag("settings-toggle-${R.string.pref_show_log_controls_key}").assertIsOn()
            else compose.onNodeWithTag("settings-toggle-${R.string.pref_show_log_controls_key}").assertIsOff()

            compose.onNodeWithContentDescription(compose.activity.getString(R.string.back)).performClick()
            compose.waitForIdle()
            assertEquals(LOGS_ROUTE, compose.activity.rootNavigationController?.currentDestination?.route)
            compose.onNodeWithContentDescription(compose.activity.getString(R.string.log_settings_title)).performClick()
            if (originalValue) compose.onNodeWithTag("settings-toggle-${R.string.pref_show_log_controls_key}").assertIsOn()
            else compose.onNodeWithTag("settings-toggle-${R.string.pref_show_log_controls_key}").assertIsOff()
        } finally {
            runBlocking { compose.activity.userPrefs.setShowLogControls(originalValue) }
            compose.waitForIdle()
        }
    }

    @Test fun cancelingFolderPickerKeepsSavedDirectory() {
        val initial = runBlocking { compose.activity.userPrefs.settings.first().logExportDirectoryUri }
        openLogSettings()
        compose.onNodeWithTag("settings-export-folder-row").performScrollTo().performClick()
        compose.waitUntil(10_000) {
            InstrumentationRegistry.getInstrumentation().uiAutomation.rootInActiveWindow?.packageName
                ?.toString()?.endsWith(".documentsui") == true
        }
        dismissFolderPicker()
        assertEquals(initial, runBlocking { compose.activity.userPrefs.settings.first().logExportDirectoryUri })
    }

    @Test fun successfulFolderPickerResultWithoutUriKeepsSavedDirectory() {
        val initial = runBlocking { compose.activity.userPrefs.settings.first().logExportDirectoryUri }
        openLogSettings()
        compose.onNodeWithTag("settings-export-folder-row").performScrollTo().performClick()
        compose.waitUntil(10_000) {
            InstrumentationRegistry.getInstrumentation().uiAutomation.rootInActiveWindow?.packageName
                ?.toString()?.endsWith(".documentsui") == true
        }
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            val registry = compose.activity.activityResultRegistry
            val state = Bundle().also(registry::onSaveInstanceState)
            val keys = requireNotNull(state.getStringArrayList("KEY_COMPONENT_ACTIVITY_REGISTERED_KEYS"))
            val codes = requireNotNull(state.getIntegerArrayList("KEY_COMPONENT_ACTIVITY_REGISTERED_RCS"))
            val launchedKey = requireNotNull(state.getStringArrayList("KEY_COMPONENT_ACTIVITY_LAUNCHED_KEYS")).single()
            check(registry.dispatchResult(codes[keys.indexOf(launchedKey)], Activity.RESULT_OK, null))
        }
        dismissFolderPicker()
        assertEquals(initial, runBlocking { compose.activity.userPrefs.settings.first().logExportDirectoryUri })
    }

    private fun dismissFolderPicker() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        // DocumentsUI remembers the previous tree. Back can navigate up before it dismisses.
        var nextBack = 0L
        compose.waitUntil(10_000) {
            if (compose.activity.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) return@waitUntil true
            val now = SystemClock.uptimeMillis()
            if (now >= nextBack && instrumentation.uiAutomation.rootInActiveWindow?.packageName
                    ?.toString()?.endsWith(".documentsui") == true
            ) {
                instrumentation.sendKeyDownUpSync(android.view.KeyEvent.KEYCODE_BACK)
                nextBack = SystemClock.uptimeMillis() + 1_000
            }
            false
        }
        compose.onNodeWithTag("settings-export-folder-row").performScrollTo().assertIsDisplayed()
    }

    @Test fun deniedOrUnconfirmedWriteGrantKeepsPreviousFolder() = runBlocking {
        val base = InstrumentationRegistry.getInstrumentation().targetContext
        val uri = Uri.parse("content://example/tree/logs")
        val previous = "content://example/tree/old"
        val grants = mutableListOf<Pair<Uri, Int>>()
        val releases = mutableListOf<Pair<Uri, Int>>()
        var failGrant = true
        val resolver = object : ContentResolver(base) {
            override fun getPersistedUriPermissions() = emptyList<android.content.UriPermission>()
            override fun takePersistableUriPermission(uri: Uri, modeFlags: Int) {
                grants += uri to modeFlags
                if (failGrant) throw SecurityException("grant denied")
            }
            override fun releasePersistableUriPermission(uri: Uri, modeFlags: Int) {
                releases += uri to modeFlags
            }
        }
        val context = object : ContextWrapper(base) {
            override fun getContentResolver() = resolver
        }
        val fixture = IsolatedUserPrefs(context, "settings-folder-${System.nanoTime()}")
        try {
            val prefs = fixture.prefs
            prefs.setLogExportDirectoryUri(previous)
            val helper = FileHelper(context, org.secu3.android.utils.analytics.UsageAnalytics(context, prefs))
            val read = Intent.FLAG_GRANT_READ_URI_PERMISSION
            val write = Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            val extra = Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION or Intent.FLAG_GRANT_PREFIX_URI_PERMISSION
            for (flags in listOf(extra, read or extra)) {
                assertEquals(FileHelper.FolderResult.NoWriteAccess, helper.changeExportFolder(prefs, uri, flags))
            }
            assertEquals(FileHelper.FolderResult.Unavailable, helper.changeExportFolder(prefs, Uri.EMPTY, write))
            assertEquals(emptyList<Pair<Uri, Int>>(), grants)
            assertEquals(FileHelper.FolderResult.GrantFailed, helper.changeExportFolder(prefs, uri, write or extra))
            failGrant = false
            assertEquals(FileHelper.FolderResult.GrantFailed, helper.changeExportFolder(prefs, uri, read or write or extra))
            assertEquals(listOf(uri to write, uri to (read or write)), grants)
            assertEquals(listOf(uri to (read or write)), releases)
            assertEquals(previous, prefs.settings.first().logExportDirectoryUri)
            assertEquals(FileHelper.FolderResult.Saved, helper.changeExportFolder(prefs, null))
            assertEquals(null, prefs.settings.first().logExportDirectoryUri)
        } finally {
            fixture.close()
        }
    }

    @Test fun brokenSavedLocationCanBeResetAfterRecreation() {
        val prefs = compose.activity.userPrefs
        val previous = runBlocking { prefs.settings.first().logExportDirectoryUri }
        try {
            runBlocking { prefs.setLogExportDirectoryUri("invalid") }
            openLogSettings()
            compose.activityRule.scenario.recreate()
            val warning = compose.activity.getString(R.string.log_folder_unavailable)
            compose.waitUntil(5_000) {
                compose.onAllNodes(androidx.compose.ui.test.hasText(warning)).fetchSemanticsNodes().isNotEmpty()
            }
            compose.onNodeWithText(warning).performScrollTo().assertIsDisplayed()
            compose.onNodeWithText(compose.activity.getString(R.string.log_folder_unknown)).performScrollTo().assertIsDisplayed()
            compose.onNodeWithTag("settings-export-reset-row").performScrollTo().performClick()
            compose.waitUntil(5_000) { runBlocking { prefs.settings.first().logExportDirectoryUri == null } }
            compose.onNodeWithText(compose.activity.getString(R.string.pref_log_export_directory_default))
                .performScrollTo().assertIsDisplayed()
            compose.onNodeWithTag("settings-export-reset-row").assertDoesNotExist()
            compose.onNodeWithText(warning).assertDoesNotExist()
        } finally {
            runBlocking { prefs.setLogExportDirectoryUri(previous) }
        }
    }

    @Test fun csvSettingsSurviveBinarySelectionAndRecreation() {
        val prefs = compose.activity.userPrefs
        val original = runBlocking { prefs.settings.first() }
        val resources = compose.activity.resources
        val values = resources.getStringArray(R.array.csv_delimiters_values)
        val label = resources.getStringArray(R.array.csv_delimiters)[values.indexOf("|")]
        val headerTag = "settings-toggle-${R.string.pref_log_csv_write_title_key}"
        try {
            runBlocking {
                prefs.setBinaryLogFormatEnabled(false)
                prefs.setCsvTitleEnabled(false)
                prefs.setCsvDelimiter(";")
            }
            openLogSettings()
            compose.onNodeWithTag(headerTag).performScrollTo().assertIsOff().performClick()
            compose.onNodeWithText(resources.getString(R.string.pref_log_csv_delimiter_title))
                .performScrollTo().performClick()
            compose.onNodeWithText(label).performScrollTo().performClick()
            compose.waitUntil(5_000) {
                runBlocking { prefs.settings.first().let { it.csvDelimiter == "|" && it.isCsvTitleEnabled } }
            }
            compose.onNodeWithText(label).performScrollTo().assertIsDisplayed()
            compose.onNodeWithText(resources.getString(R.string.log_format_s3l)).performScrollTo().performClick()
            compose.waitUntil(5_000) { runBlocking { prefs.settings.first().isBinaryLogFormatEnabled } }
            compose.activityRule.scenario.recreate()
            compose.waitForIdle()
            compose.onNodeWithText(resources.getString(R.string.log_format_s3l)).performScrollTo().assertIsSelected()
            compose.onNodeWithTag(headerTag).performScrollTo().assertIsNotEnabled().assertIsOn()
            compose.onNodeWithText(label).performScrollTo().assertIsNotEnabled()
            compose.onNodeWithText(resources.getString(R.string.log_format_csv)).performScrollTo().performClick()
            compose.waitUntil(5_000) { runBlocking { !prefs.settings.first().isBinaryLogFormatEnabled } }
            compose.onNodeWithTag(headerTag).performScrollTo().assertIsEnabled().assertIsOn()
            compose.onNodeWithText(label).performScrollTo().assertIsEnabled()
        } finally {
            runBlocking {
                prefs.setCsvDelimiter(original.csvDelimiter)
                prefs.setCsvTitleEnabled(original.isCsvTitleEnabled)
                prefs.setBinaryLogFormatEnabled(original.isBinaryLogFormatEnabled)
            }
        }
    }

    private fun openLogSettings() {
        compose.onNodeWithTag("start-logs").performClick()
        compose.onNodeWithContentDescription(compose.activity.getString(R.string.log_settings_title)).performClick()
        compose.waitForIdle()
        compose.onNodeWithText(compose.activity.getString(R.string.log_settings_title)).assertIsDisplayed()
    }
}
