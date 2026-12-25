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
package org.secu3.android.ui.parameters.dialogs

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.platform.app.InstrumentationRegistry
import android.view.KeyEvent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.secu3.android.ui.compose.SecuComposeTheme

class ParameterChoiceDialogTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun cancelClosesWithoutSelecting() {
        val open = mutableStateOf(true)
        val selected = mutableListOf<Int>()
        compose.setContent {
            SecuComposeTheme {
                if (open.value) ParameterChoiceDialog(
                    title = "Choice",
                    choices = listOf(ParameterChoice(41, "Forty one", "choice-41")),
                    onDismiss = { open.value = false },
                    onSelect = selected::add,
                )
            }
        }

        compose.onNodeWithText(InstrumentationRegistry.getInstrumentation().targetContext.getString(android.R.string.cancel)).performClick()
        compose.waitForIdle()

        assertTrue(selected.isEmpty())
        compose.onAllNodesWithTag("choice-41").assertCountEquals(0)
    }

    @Test
    fun selectingLateChoicePreservesCallerIdAndDismisses() {
        val open = mutableStateOf(true)
        val selected = mutableListOf<Int>()
        val choices = (0..30).map { ParameterChoice(0x0400 + it, "Choice $it", "choice-$it") }
        compose.setContent {
            SecuComposeTheme {
                if (open.value) ParameterChoiceDialog(
                    title = "Choice",
                    choices = choices,
                    onDismiss = { open.value = false },
                    onSelect = selected::add,
                )
            }
        }

        compose.onNodeWithTag("choice-30").performScrollTo().performClick()
        compose.waitForIdle()

        assertEquals(listOf(0x041E), selected)
        compose.onAllNodesWithTag("choice-30").assertCountEquals(0)
    }

    @Test
    fun backDismissesWithoutSelecting() {
        val open = mutableStateOf(true)
        val selected = mutableListOf<Int>()
        compose.setContent {
            SecuComposeTheme {
                if (open.value) ParameterChoiceDialog(
                    title = "Choice",
                    choices = listOf(ParameterChoice(7, "Seven", "choice-7")),
                    onDismiss = { open.value = false },
                    onSelect = selected::add,
                )
            }
        }

        compose.onNodeWithTag("choice-7").assertIsDisplayed()
        InstrumentationRegistry.getInstrumentation().sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)
        compose.waitForIdle()

        assertTrue(selected.isEmpty())
        compose.onAllNodesWithTag("choice-7").assertCountEquals(0)
    }
}
