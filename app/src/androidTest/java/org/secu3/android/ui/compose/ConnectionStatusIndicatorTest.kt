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
package org.secu3.android.ui.compose

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.secu3.android.R
import org.secu3.android.connection.Connected
import org.secu3.android.connection.ConnectionState
import org.secu3.android.connection.Disconnected
import org.secu3.android.connection.Connecting
import org.secu3.android.connection.Reconnecting
import org.secu3.android.connection.UsbAwaitingEcu

class ConnectionStatusIndicatorTest {
    @get:Rule val compose = createComposeRule()
    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    @Test
    fun statusUsesFixedIconSlotAndLocalizedAccessibilityLabelAtLargeFontScale() {
        val state = mutableStateOf<ConnectionState?>(Connected)
        compose.setContent {
            CompositionLocalProvider(LocalDensity provides Density(density = 1f, fontScale = 2f)) {
                ConnectionStatusIndicator(state.value, testTag = "toolbar-status")
            }
        }

        compose.onNodeWithContentDescription(context.getString(R.string.home_connection_connected)).assertExists()
        compose.runOnIdle { state.value = Connecting }
        compose.onNodeWithContentDescription(context.getString(R.string.home_connection_connecting)).assertExists()
        compose.runOnIdle { state.value = Reconnecting }
        compose.onNodeWithContentDescription(context.getString(R.string.home_connection_connecting)).assertExists()
        compose.runOnIdle { state.value = UsbAwaitingEcu }
        compose.onNodeWithContentDescription(context.getString(R.string.home_connection_connecting)).assertExists()
        compose.runOnIdle { state.value = Disconnected }
        compose.onNodeWithContentDescription(context.getString(R.string.home_connection_disconnected)).assertExists()
        compose.runOnIdle { state.value = null }
        compose.onNodeWithContentDescription(context.getString(R.string.connection_status_unknown)).assertExists()
        compose.onNodeWithText(context.getString(R.string.connection_status_unknown)).assertDoesNotExist()
        val statusBounds = compose.onNodeWithTag("toolbar-status", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        assertEquals(48f, statusBounds.width, 0f)
        assertEquals(48f, statusBounds.height, 0f)
    }

    @Test
    fun nullConnectionStateHasDistinctNoDataLabel() {
        compose.setContent { SecuComposeTheme { ConnectionStatusIndicator(null, testTag = "toolbar-status") } }

        compose.onNodeWithContentDescription(context.getString(R.string.connection_status_unknown)).assertExists()
        compose.onNodeWithContentDescription(context.getString(R.string.home_connection_disconnected)).assertDoesNotExist()
    }

    @Test
    fun longPressShowsFullLocalizedStatusTooltip() {
        val connectedLabel = context.getString(R.string.home_connection_connected)
        compose.setContent { SecuComposeTheme { ConnectionStatusIndicator(Connected, testTag = "toolbar-status") } }

        compose.onNodeWithText(connectedLabel).assertDoesNotExist()
        compose.onNodeWithTag("toolbar-status", useUnmergedTree = true).performTouchInput { longClick() }
        compose.onNodeWithText(connectedLabel).assertIsDisplayed()
    }

    @Test
    fun narrowLargeFontToolbarKeepsTitleSettingsAndStatusInSeparateSlots() {
        val title = "A deliberately long destination title"
        var settingsCalls = 0
        compose.setContent {
            CompositionLocalProvider(LocalDensity provides Density(density = 1f, fontScale = 2f)) {
                SecuComposeTheme {
                    Box(Modifier.width(320.dp)) {
                        SecuTopAppBar(
                            title = title,
                            connectionState = Connected,
                            onNavigateUp = {},
                            actions = {
                                IconButton(
                                    onClick = { settingsCalls++ },
                                    modifier = Modifier.testTag("toolbar-settings"),
                                ) {
                                    Icon(painterResource(R.drawable.ic_settings), contentDescription = "Settings")
                                }
                            },
                        )
                    }
                }
            }
        }

        compose.onNodeWithText(title).assertIsDisplayed()
        compose.onNodeWithContentDescription(context.getString(R.string.home_connection_connected)).assertExists()
        val titleBounds = compose.onNodeWithText(title).fetchSemanticsNode().boundsInRoot
        val settingsBounds = compose.onNodeWithTag("toolbar-settings").fetchSemanticsNode().boundsInRoot
        val statusBounds = compose.onNodeWithTag("connection-status-indicator", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        assertEquals(48f, statusBounds.width, 0f)
        org.junit.Assert.assertTrue(titleBounds.right <= statusBounds.left)
        org.junit.Assert.assertTrue(statusBounds.right <= settingsBounds.left)
        org.junit.Assert.assertTrue(settingsBounds.right <= 320f)
        compose.onNodeWithTag("toolbar-settings").performClick()
        assertEquals(1, settingsCalls)
    }
}
