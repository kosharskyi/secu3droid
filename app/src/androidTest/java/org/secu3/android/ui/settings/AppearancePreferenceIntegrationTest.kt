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
package org.secu3.android.ui.settings

import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.core.view.WindowInsetsControllerCompat
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.secu3.android.R
import org.secu3.android.ui.MainActivity
import org.secu3.android.utils.prefs.AppearanceMode
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking

class AppearancePreferenceIntegrationTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    @Test
    fun choosingDarkUpdatesRootBarsImmediatelyAndSurvivesActivityRecreation() {
        val previous = runBlocking { compose.activity.userPrefs.settings.first().appearanceMode }
        try {
            compose.onNodeWithTag("start-settings").performClick()
            compose.waitForIdle()
            compose.onNodeWithText(compose.activity.getString(R.string.appearance_title)).performClick()
            compose.onNodeWithText(compose.activity.getString(R.string.appearance_dark)).performClick()
            compose.waitForIdle()

            compose.waitUntil(5_000) {
                runBlocking { compose.activity.userPrefs.settings.first().appearanceMode == AppearanceMode.Dark }
            }
            assertEquals(AppearanceMode.Dark, runBlocking { compose.activity.userPrefs.settings.first().appearanceMode })
            compose.activityRule.scenario.onActivity { activity ->
                assertEquals(
                    false,
                    WindowInsetsControllerCompat(activity.window, activity.window.decorView).isAppearanceLightStatusBars,
                )
            }
            compose.onNodeWithText(compose.activity.getString(R.string.appearance_dark)).assertIsDisplayed()

            compose.activityRule.scenario.recreate()
            compose.waitForIdle()
            assertEquals(AppearanceMode.Dark, runBlocking { compose.activity.userPrefs.settings.first().appearanceMode })
            compose.onNodeWithText(compose.activity.getString(R.string.appearance_dark)).assertIsDisplayed()
            compose.activityRule.scenario.onActivity { activity ->
                assertEquals(
                    false,
                    WindowInsetsControllerCompat(activity.window, activity.window.decorView).isAppearanceLightStatusBars,
                )
            }
        } finally {
            compose.activityRule.scenario.onActivity { activity ->
                runBlocking { activity.userPrefs.setAppearanceMode(previous) }
            }
            compose.waitForIdle()
        }
    }
}
