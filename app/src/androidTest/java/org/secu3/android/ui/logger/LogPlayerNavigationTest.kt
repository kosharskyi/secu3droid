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

import android.view.KeyEvent
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToKey
import androidx.compose.ui.test.performSemanticsAction
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.secu3.android.R
import org.secu3.android.models.packets.input.SensorsPacket
import org.secu3.android.models.sensors.GaugeType
import org.secu3.android.ui.LOGS_ROUTE
import org.secu3.android.ui.LOG_PLAYER_ROUTE
import org.secu3.android.ui.MainActivity
import org.secu3.android.ui.SENSORS_ROUTE
import org.secu3.android.ui.logger.player.LogPlayerViewModel
import org.secu3.android.ui.sensors.SensorsViewModel
import org.secu3.android.utils.logger.LogEvent
import org.secu3.android.utils.logger.LogPlaybackSpeed
import org.secu3.android.utils.logger.LogPlaybackState
import org.secu3.android.utils.logger.SensorLogEncoder
import org.threeten.bp.LocalTime

class LogPlayerNavigationTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val encoder = SensorLogEncoder()

    @Test
    fun playbackUsesSharedSensorCardsAndVisitsEachEventAtTheSameTime() {
        val directory = File(context.filesDir, "logs").apply { mkdirs() }
        val csv = File.createTempFile("player %20 # ", ".csv", directory)
        val binary = File.createTempFile("player ", ".s3l", directory)
        val prefs = compose.activity.userPrefs
        val originalOldView = runBlocking { prefs.settings.first().oldSensorViewEnabled }
        var addedChart = false
        try {
            runBlocking { prefs.setOldSensorViewEnabled(false) }
            val atTwoMinutes = LocalTime.of(0, 2)
            csv.writeText(
                encoder.encodeCsvRow(SensorsPacket(rpm = 1200), 0, "-", LocalTime.MIDNIGHT) +
                    encoder.encodeCsvRow(SensorsPacket(rpm = 1800), 1, "-", atTwoMinutes) +
                    encoder.encodeCsvRow(SensorsPacket(rpm = 1850), 2, "-", atTwoMinutes) +
                    encoder.encodeCsvRow(SensorsPacket(rpm = 1900, sensorsFlags = 1 shl 4), 0, "-", atTwoMinutes) +
                    encoder.encodeCsvRow(SensorsPacket(rpm = 2400), 4, "-", LocalTime.of(0, 4)),
            )
            binary.writeBytes(encoder.encodeBinaryRecord(SensorsPacket(rpm = 3000), 4, LocalTime.MIDNIGHT))
            awaitNavigation()
            compose.activityRule.scenario.onActivity { it.openLogs() }
            val list = hasScrollToIndexAction()
            compose.waitUntil(5_000) { compose.onAllNodes(list).fetchSemanticsNodes().isNotEmpty() }
            compose.onNode(list).performScrollToKey(csv.absolutePath)
            compose.onNodeWithText(csv.name).assertIsDisplayed().performClick()

            var player = currentViewModel(LOG_PLAYER_ROUTE, LogPlayerViewModel::class.java)
            compose.waitUntil(10_000) { playable(player)?.isPlaying == true }
            assertEquals(csv.name, player.filename)
            assertEquals(1200f, playable(player)?.sample?.gauge(GaugeType.RPM, 16_000))
            compose.onNodeWithTag("log-player-toggle").performClick()

            compose.onNodeWithTag("sensors-add").performClick()
            compose.onNodeWithTag("sensors-add-chart").performClick()
            val choice = "sensor-chart-choice-RPM"
            val card = "sensor-chart-card-RPM"
            compose.waitUntil(10_000) {
                compose.onAllNodesWithTag(choice).fetchSemanticsNodes().isNotEmpty() ||
                    compose.onAllNodesWithTag(card).fetchSemanticsNodes().isNotEmpty()
            }
            if (compose.onAllNodesWithTag(choice).fetchSemanticsNodes().isNotEmpty()) {
                compose.onNodeWithTag(choice).performClick()
                addedChart = true
            } else {
                compose.onNodeWithText(context.getString(android.R.string.cancel)).performClick()
            }
            awaitTag(card)

            seekTo(.75f)
            compose.waitUntil(5_000) { playable(player)?.sample?.recordIndex == 3L }
            assertEquals(180_000L, playable(player)?.positionMillis)
            assertEventActive(LogEvent.CheckEngine)
            compose.onNodeWithContentDescription(context.getString(R.string.log_player_previous_record)).performClick()
            awaitPausedAt(player, 2)
            assertEquals(120_000L, playable(player)?.positionMillis)
            assertEventActive(LogEvent.Mark2)
            awaitTag("sensor-chart-plot-RPM", useUnmergedTree = true)

            compose.onNodeWithContentDescription(context.getString(R.string.log_player_fullscreen)).performClick()
            compose.onNodeWithTag("log-player-controls").assertDoesNotExist()
            compose.activityRule.scenario.recreate()
            player = currentViewModel(LOG_PLAYER_ROUTE, LogPlayerViewModel::class.java)
            assertEquals(csv.name, player.filename)
            awaitPausedAt(player, 2)
            assertEventActive(LogEvent.Mark2)
            awaitTag(card)
            compose.onNodeWithContentDescription(context.getString(R.string.log_player_show_controls)).assertIsDisplayed()
            compose.onNodeWithTag("sensors-add").performClick()
            compose.onNodeWithTag("sensors-add-chart").assertIsDisplayed()
            instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)
            compose.onNodeWithTag("sensors-add-chart").assertDoesNotExist()
            compose.onNodeWithTag("log-player-controls").assertDoesNotExist()
            instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)
            compose.onNodeWithTag("log-player-toggle").assertIsDisplayed()
            awaitPausedAt(player, 2)

            compose.runOnIdle {
                player.seekTo(180_000L)
                player.stepBy(-1)
            }
            awaitPausedAt(player, 2)

            seekTo(.49f)
            compose.waitUntil(5_000) { playable(player)?.sample?.recordIndex == 0L }
            compose.onNodeWithContentDescription(context.getString(R.string.log_player_options)).performClick()
            compose.onNodeWithText(context.getString(R.string.log_player_pause_at_mark)).performClick()
            compose.onNodeWithText(context.getString(R.string.log_player_pause_at_check_engine)).performClick()
            instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)
            compose.onNodeWithContentDescription(context.getString(R.string.log_player_speed)).performClick()
            compose.onNodeWithText(LogPlaybackSpeed.Sixteen.label).performScrollTo().performClick()
            assertEquals(LogPlaybackSpeed.Sixteen, playable(player)?.speed)

            for ((index, event) in listOf(1L to LogEvent.Mark1, 2L to LogEvent.Mark2, 3L to LogEvent.CheckEngine)) {
                compose.onNodeWithTag("log-player-toggle").performClick()
                awaitPausedAt(player, index)
                assertEventActive(event)
            }
            compose.onNodeWithTag("log-player-events").assertExists()

            instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)
            compose.waitForIdle()
            compose.activityRule.scenario.onActivity { assertEquals(LOGS_ROUTE, it.rootNavigationController?.currentDestination?.route) }
            compose.onNodeWithText(csv.name).assertIsDisplayed()
            compose.onNode(list).performScrollToKey(binary.absolutePath)
            compose.onNodeWithText(binary.name).assertIsDisplayed().performClick()
            val binaryPlayer = currentViewModel(LOG_PLAYER_ROUTE, LogPlayerViewModel::class.java)
            compose.waitUntil(10_000) { playable(binaryPlayer) != null }
            assertEquals(binary.name, binaryPlayer.filename)
            assertEquals(3000f, playable(binaryPlayer)?.sample?.gauge(GaugeType.RPM, 16_000))
            assertEventActive(LogEvent.Mark3)
            compose.onNodeWithContentDescription(context.getString(R.string.back)).performClick()
            compose.onNodeWithText(binary.name).assertIsDisplayed()

            compose.activityRule.scenario.onActivity { it.openSensors() }
            currentViewModel(SENSORS_ROUTE, SensorsViewModel::class.java)
            awaitTag(card)
        } finally {
            if (addedChart) {
                compose.activityRule.scenario.onActivity { activity ->
                    if (activity.rootNavigationController?.currentDestination?.route != SENSORS_ROUTE) activity.openSensors()
                }
                val sensors = currentViewModel(SENSORS_ROUTE, SensorsViewModel::class.java)
                sensors.cardEditor.deleteChart(GaugeType.RPM)
                runBlocking {
                    withTimeout(5_000) {
                        sensors.gauges.first { items -> items.none { it.state.isChart && it.state.gaugeType == GaugeType.RPM } }
                    }
                }
            }
            runBlocking { prefs.setOldSensorViewEnabled(originalOldView) }
            csv.delete()
            binary.delete()
        }
    }

    private fun seekTo(fraction: Float) {
        val slider = context.getString(R.string.log_player_seek)
        compose.onNodeWithContentDescription(slider).performSemanticsAction(SemanticsActions.SetProgress) { it(fraction) }
    }

    private fun assertEventActive(event: LogEvent) {
        val active = context.getString(R.string.sensors_status_accessibility_on)
        compose.onNodeWithTag("log-player-event-${event.name}")
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, active))
    }

    private fun awaitPausedAt(player: LogPlayerViewModel, recordIndex: Long) {
        compose.waitUntil(10_000) {
            playable(player)?.let { !it.isPlaying && it.sample.recordIndex == recordIndex } == true
        }
    }

    private fun awaitTag(tag: String, useUnmergedTree: Boolean = false) {
        compose.waitUntil(10_000) {
            compose.onAllNodes(hasTestTag(tag), useUnmergedTree = useUnmergedTree).fetchSemanticsNodes().isNotEmpty()
        }
    }

    private fun awaitNavigation() {
        compose.waitUntil(10_000) {
            var ready = false
            compose.activityRule.scenario.onActivity { ready = it.rootNavigationController?.currentDestination != null }
            ready
        }
    }

    private fun <T : ViewModel> currentViewModel(route: String, type: Class<T>): T {
        var result: T? = null
        compose.waitUntil(10_000) {
            compose.activityRule.scenario.onActivity { activity ->
                val host = activity.rootNavigationController
                if (host?.currentDestination?.route == route) {
                    val entry = host.getBackStackEntry(route)
                    result = ViewModelProvider(
                        entry.viewModelStore,
                        activity.defaultViewModelProviderFactory,
                        entry.defaultViewModelCreationExtras,
                    )[type]
                }
            }
            result != null
        }
        return requireNotNull(result)
    }

    private fun playable(viewModel: LogPlayerViewModel) = viewModel.state.value as? LogPlaybackState.Ready
}
