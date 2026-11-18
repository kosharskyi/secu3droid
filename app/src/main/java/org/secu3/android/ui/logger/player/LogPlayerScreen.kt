package org.secu3.android.ui.logger.player

import android.text.format.DateUtils
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import kotlin.math.roundToLong
import org.secu3.android.R
import org.secu3.android.ui.compose.SecuTopAppBar
import org.secu3.android.utils.logger.LogEvent
import org.secu3.android.utils.logger.LogPlaybackSpeed
import org.secu3.android.utils.logger.LogPlaybackState
import org.secu3.android.utils.logger.LogReadFailure
import org.secu3.android.utils.logger.LogTimelineEvent

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun LogPlayerScreen(
    filename: String,
    state: LogPlaybackState,
    onNavigateUp: () -> Unit,
    onTogglePlaying: () -> Unit,
    onSeek: (Long) -> Unit,
    onStep: (Int) -> Unit,
    onSpeed: (LogPlaybackSpeed) -> Unit,
    onPauseOnMarks: (Boolean) -> Unit,
    onPauseOnCheckEngine: (Boolean) -> Unit,
    sensors: @Composable (playheadMillis: Long) -> Unit,
) {
    Scaffold(topBar = { SecuTopAppBar(filename, onNavigateUp = onNavigateUp, showStatus = false) }) { insets ->
        Box(Modifier.fillMaxSize().padding(insets).consumeWindowInsets(insets), contentAlignment = Alignment.Center) {
            when (state) {
                LogPlaybackState.Loading -> CircularProgressIndicator()
                is LogPlaybackState.Failed -> Text(
                    text = stringResource(
                        when (state.reason) {
                            LogReadFailure.Empty -> R.string.log_player_empty
                            LogReadFailure.Unsupported -> R.string.log_player_unsupported
                            LogReadFailure.Damaged -> R.string.log_player_damaged
                            LogReadFailure.Unavailable -> R.string.log_player_unavailable
                        },
                    ),
                    modifier = Modifier.padding(24.dp),
                )
                is LogPlaybackState.Ready -> Column(Modifier.fillMaxSize()) {
                    PlaybackControls(state, onTogglePlaying, onSeek, onStep, onSpeed, onPauseOnMarks, onPauseOnCheckEngine)
                    HorizontalDivider()
                    Box(Modifier.weight(1f)) { sensors(state.positionMillis) }
                }
            }
        }
    }
}

@Composable
private fun PlaybackControls(
    state: LogPlaybackState.Ready,
    onTogglePlaying: () -> Unit,
    onSeek: (Long) -> Unit,
    onStep: (Int) -> Unit,
    onSpeed: (LogPlaybackSpeed) -> Unit,
    onPauseOnMarks: (Boolean) -> Unit,
    onPauseOnCheckEngine: (Boolean) -> Unit,
) {
    var dragPosition by remember { mutableStateOf<Float?>(null) }
    val duration = state.durationMillis
    val fraction = dragPosition ?: if (duration > 0L) (state.positionMillis.toDouble() / duration).toFloat() else 0f
    val position = dragPosition?.let { (it.toDouble() * duration).roundToLong() } ?: state.positionMillis
    val positionText = DateUtils.formatElapsedTime(position / 1000)
    val durationText = DateUtils.formatElapsedTime(duration / 1000)
    val seekLabel = stringResource(R.string.log_player_seek)
    val (icon, label) = when {
        state.isPlaying -> Icons.Default.Pause to R.string.log_player_pause
        state.atEnd && state.sampleCount > 1 -> Icons.Default.Replay to R.string.log_player_replay
        else -> Icons.Default.PlayArrow to R.string.log_player_play
    }
    Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp)) {
        if (state.timelineEvents.isNotEmpty()) {
            PlaybackTimeline(state.timelineEvents, duration)
        }
        Slider(
            value = fraction,
            onValueChange = { dragPosition = it },
            onValueChangeFinished = {
                dragPosition?.let { onSeek((it.toDouble() * duration).roundToLong()) }
                dragPosition = null
            },
            enabled = duration > 0L,
            modifier = Modifier.fillMaxWidth().semantics {
                contentDescription = seekLabel
                stateDescription = positionText
            },
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            itemVerticalAlignment = Alignment.CenterVertically,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { onStep(-1) }, enabled = state.sample.recordIndex > 0L) {
                    Icon(Icons.Default.SkipPrevious, stringResource(R.string.log_player_previous_record))
                }
                FilledIconButton(
                    onClick = onTogglePlaying,
                    enabled = state.sampleCount > 1,
                    modifier = Modifier.testTag("log-player-toggle"),
                ) {
                    Icon(icon, stringResource(label))
                }
                IconButton(onClick = { onStep(1) }, enabled = !state.atEnd) {
                    Icon(Icons.Default.SkipNext, stringResource(R.string.log_player_next_record))
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                SpeedMenu(state.speed, onSpeed)
                PauseOptionsMenu(state, onPauseOnMarks, onPauseOnCheckEngine)
            }
            Text(
                stringResource(R.string.log_player_position, positionText, durationText),
                style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"),
                modifier = Modifier.padding(horizontal = 4.dp),
            )
        }
        EventLegend(state.timelineEvents, state.sample.eventMask)
    }
}

@Composable
private fun PlaybackTimeline(events: List<LogTimelineEvent>, duration: Long) {
    val description = stringResource(R.string.log_player_timeline_events)
    val colors = eventColors()
    Canvas(
        Modifier.fillMaxWidth().padding(horizontal = 10.dp).height(20.dp)
            .semantics { contentDescription = description }.testTag("log-player-events"),
    ) {
        val lane = size.height / LogEvent.entries.size
        for (event in events) {
            val fraction = if (duration > 0L) (event.elapsedMillis.toDouble() / duration).toFloat() else 0f
            val x = fraction * size.width
            val y = event.kind.ordinal * lane
            drawLine(
                colors[event.kind.ordinal],
                Offset(x, y + 1.dp.toPx()),
                Offset(x, y + lane - 1.dp.toPx()),
                strokeWidth = 2.dp.toPx(),
                cap = StrokeCap.Round,
            )
        }
    }
}

@Composable
private fun EventLegend(events: List<LogTimelineEvent>, activeMask: Int) {
    val kinds = remember(events) { events.map { it.kind }.distinct() }
    if (kinds.isEmpty()) return
    val colors = eventColors()
    FlowRow(
        Modifier.padding(start = 4.dp, bottom = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
        itemVerticalAlignment = Alignment.CenterVertically,
    ) {
        for (kind in kinds) {
            val active = activeMask and kind.mask != 0
            val status = stringResource(if (active) R.string.sensors_status_accessibility_on else R.string.sensors_status_accessibility_off)
            val color = colors[kind.ordinal]
            Row(
                modifier = Modifier.semantics(mergeDescendants = true) { stateDescription = status }
                    .testTag("log-player-event-${kind.name}"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Canvas(Modifier.size(8.dp)) {
                    if (active) drawCircle(color)
                    else drawCircle(color, radius = (size.minDimension - 2.dp.toPx()) / 2,
                        style = androidx.compose.ui.graphics.drawscope.Stroke(1.dp.toPx()))
                }
                Text(
                    text = if (kind == LogEvent.CheckEngine) stringResource(R.string.sensors_frag_status_check_engine_label)
                    else stringResource(R.string.log_player_mark, kind.ordinal + 1),
                    color = if (active) color else MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.labelMedium,
                )
            }
        }
    }
}

@Composable
private fun eventColors(): List<Color> {
    val dark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    return remember(dark) {
        if (dark) listOf(Color(0xFFFF8A80), Color(0xFF8EDA9B), Color(0xFF8CC6FF), Color(0xFFFFD66D))
        else listOf(Color(0xFFA52020), Color(0xFF216A33), Color(0xFF1259A4), Color(0xFF785600))
    }
}

@Composable
private fun SpeedMenu(speed: LogPlaybackSpeed, onSpeed: (LogPlaybackSpeed) -> Unit) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    val description = stringResource(R.string.log_player_speed)
    Box {
        TextButton(
            onClick = { expanded = true },
            modifier = Modifier.semantics {
                contentDescription = description
                stateDescription = speed.label
            },
        ) {
            Text(speed.label)
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            for (option in LogPlaybackSpeed.entries) {
                DropdownMenuItem(
                    text = { Text(option.label) },
                    onClick = { onSpeed(option); expanded = false },
                )
            }
        }
    }
}

@Composable
private fun PauseOptionsMenu(
    state: LogPlaybackState.Ready,
    onPauseOnMarks: (Boolean) -> Unit,
    onPauseOnCheckEngine: (Boolean) -> Unit,
) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    Box {
        IconButton(onClick = { expanded = true }) {
            Icon(Icons.Default.MoreVert, stringResource(R.string.log_player_options))
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.log_player_pause_at_mark)) },
                trailingIcon = { Checkbox(checked = state.pauseOnMarks, onCheckedChange = null) },
                onClick = { onPauseOnMarks(!state.pauseOnMarks) },
            )
            DropdownMenuItem(
                text = { Text(stringResource(R.string.log_player_pause_at_check_engine)) },
                trailingIcon = { Checkbox(checked = state.pauseOnCheckEngine, onCheckedChange = null) },
                onClick = { onPauseOnCheckEngine(!state.pauseOnCheckEngine) },
            )
        }
    }
}
