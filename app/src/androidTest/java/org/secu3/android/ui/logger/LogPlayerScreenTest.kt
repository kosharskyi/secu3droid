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

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.secu3.android.R
import org.secu3.android.db.models.GaugeState
import org.secu3.android.models.sensors.GaugeType
import org.secu3.android.ui.compose.SecuComposeTheme
import org.secu3.android.ui.logger.player.LogPlayerScreen
import org.secu3.android.ui.sensors.GaugeDialRenderer
import org.secu3.android.ui.sensors.SensorsScreen
import org.secu3.android.ui.sensors.models.GaugeItem
import org.secu3.android.ui.sensors.models.SensorPresentationCatalog
import org.secu3.android.utils.logger.LocalLogRecord
import org.secu3.android.utils.logger.LogEvent
import org.secu3.android.utils.logger.LogPlaybackSpeed
import org.secu3.android.utils.logger.LogPlaybackState
import org.secu3.android.utils.logger.LogSample
import org.secu3.android.utils.logger.LogTimelineEvent

class LogPlayerScreenTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun playerReusesGaugeGridAtPhoneAndTabletWidths() {
        val width = mutableStateOf(360.dp)
        val duration = 10_000L
        val last = LogSample(1L, duration, LocalLogRecord(duration, FloatArray(GaugeType.entries.size), 0, 1))
        val events = listOf(LogTimelineEvent(duration, LogEvent.Mark1))
        val gauges = GaugeType.entries.take(4).mapIndexed { index, type ->
            GaugeItem(GaugeState(gaugeType = type, idx = index, isNumericView = true, customName = "Channel $index"), "10")
        }
        val renderer = GaugeDialRenderer()
        val catalog = SensorPresentationCatalog()
        var playClicks = 0
        compose.setContent {
            val density = LocalDensity.current.density
            CompositionLocalProvider(LocalDensity provides Density(density, 1f)) {
                SecuComposeTheme {
                    Box(Modifier.requiredWidth(width.value)) {
                        LogPlayerScreen(
                            filename = "log.csv",
                            state = LogPlaybackState.Ready(duration, 2, events, last, duration, false),
                            onNavigateUp = {},
                            onTogglePlaying = { playClicks++ },
                            onSeek = {},
                            onStep = {},
                            onSpeed = {},
                            onPauseOnMarks = {},
                            onPauseOnCheckEngine = {},
                        ) { playhead ->
                            SensorsScreen(
                                gauges, emptyList(), null, null, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {},
                                presentationCatalog = catalog,
                                renderer = renderer,
                                chartEndMillis = playhead,
                            )
                        }
                    }
                }
            }
        }

        fun top(index: Int) =
            compose.onNodeWithTag("gauge-${gauges[index].state.gaugeType.name}").getUnclippedBoundsInRoot().top

        compose.onNodeWithText("Channel 0").assertIsDisplayed()
        assertTrue(top(2) > top(0))
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        compose.onNodeWithContentDescription(context.getString(R.string.log_player_replay)).performClick()
        compose.runOnIdle {
            assertEquals(1, playClicks)
            width.value = 900.dp
        }
        assertEquals(top(0), top(2))
        compose.onNodeWithTag("log-player-events").assertExists()
        compose.onNodeWithTag("log-player-event-Mark1").assertExists()
    }

    @Test
    fun shortWindowsKeepControlsAndNumericReadingsVisibleAcrossFontScales() {
        val size = mutableStateOf(640 to 320)
        val scale = mutableStateOf(1f)
        val duration = 7_200_000L
        val sample = LogSample(1L, 1000L, LocalLogRecord(1000L, FloatArray(GaugeType.entries.size), 0, 7))
        val events = LogEvent.entries.map { LogTimelineEvent(1000L, it) }
        val state = LogPlaybackState.Ready(duration, 3, events, sample, 1000L, false)
        var speed = LogPlaybackSpeed.Normal
        var steps = 0
        val gauges = GaugeType.entries.take(4).mapIndexed { index, type ->
            GaugeItem(GaugeState(gaugeType = type, idx = index, isNumericView = true), "10")
        }
        val renderer = GaugeDialRenderer()
        val catalog = SensorPresentationCatalog()
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        compose.setContent {
            CompositionLocalProvider(LocalDensity provides Density(1f, scale.value)) {
                SecuComposeTheme {
                    Box(Modifier.requiredSize(size.value.first.dp, size.value.second.dp)
                        .consumeWindowInsets(PaddingValues(128.dp))) {
                        LogPlayerScreen(
                            "log.s3l", state, {}, {}, {}, { steps += it }, { speed = it }, {}, {},
                        ) { playhead ->
                            SensorsScreen(
                                gauges, emptyList(), null, null, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {},
                                presentationCatalog = catalog, renderer = renderer, chartEndMillis = playhead,
                            )
                        }
                    }
                }
            }
        }
        val windows = listOf(320 to 568, 360 to 800, 560 to 280, 640 to 320, 800 to 360, 800 to 480, 960 to 540, 1280 to 800)
        for (font in listOf(1f, 1.5f, 2f)) {
            for (window in windows) {
                compose.runOnIdle { size.value = window; scale.value = font }
                fun height(tag: String) = compose.onNodeWithTag(tag).fetchSemanticsNode().size.height
                val panel = height("log-player-controls")
                val content = height("log-player-content")
                val label = "$window at $font: $panel / $content"
                if (window.second < 480) {
                    assertTrue(label, panel <= 64 && content >= window.second * .7f)
                    compose.onNodeWithTag("gauge-value-RPM", useUnmergedTree = true).assertIsDisplayed()
                } else {
                    assertTrue(label, content >= 200)
                }
                compose.onNodeWithTag("log-player-toggle").assertIsDisplayed()
                compose.onNodeWithContentDescription(context.getString(R.string.log_player_seek)).assertIsDisplayed()
            }
        }
        compose.runOnIdle { size.value = 320 to 280 }
        val options = compose.onNodeWithContentDescription(context.getString(R.string.log_player_options))
        options.performClick()
        compose.onNodeWithText(context.getString(R.string.log_player_next_record)).performScrollTo().performClick()
        compose.runOnIdle { assertEquals(1, steps) }
        options.performClick()
        compose.onNodeWithText(context.getString(R.string.log_player_speed)).performScrollTo().performClick()
        compose.onNodeWithText(LogPlaybackSpeed.Sixteen.label).performScrollTo().performClick()
        compose.runOnIdle { assertEquals(LogPlaybackSpeed.Sixteen, speed) }
        options.performClick()
        compose.onNodeWithText(context.getString(R.string.log_player_fullscreen)).performScrollTo().performClick()
        compose.onNodeWithTag("log-player-controls").assertDoesNotExist()
        compose.onNodeWithTag("log-player-event-Mark1").assertExists()
        compose.onNodeWithContentDescription(context.getString(R.string.log_player_show_controls)).performClick()
        compose.onNodeWithTag("log-player-compact").assertIsDisplayed()
    }

    @Test
    fun singleRecordHasNoTimelineAndCannotPlayOrSeek() {
        val sample = LogSample(0, 0, LocalLogRecord(0, FloatArray(GaugeType.entries.size), 0, 0))
        val state = LogPlaybackState.Ready(0, 1, emptyList(), sample, isPlaying = false)
        compose.setContent {
            SecuComposeTheme {
                Box(Modifier.requiredSize(480.dp, 280.dp)) {
                    LogPlayerScreen("single.csv", state, {}, {}, {}, {}, {}, {}, {}) {}
                }
            }
        }
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        compose.onNodeWithTag("log-player-toggle").assertIsNotEnabled()
        compose.onNodeWithContentDescription(context.getString(R.string.log_player_seek)).assertIsNotEnabled()
        compose.onNodeWithTag("log-player-events").assertDoesNotExist()
    }
}
