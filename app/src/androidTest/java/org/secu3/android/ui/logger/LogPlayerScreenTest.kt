package org.secu3.android.ui.logger

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.getUnclippedBoundsInRoot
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
            GaugeItem(GaugeState(gaugeType = type, idx = index, isNumericView = true), "10")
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
}
