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
package org.secu3.android.ui.logger.player

import android.text.format.DateUtils
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.Dp
import kotlin.math.roundToLong
import org.secu3.android.R
import org.secu3.android.ui.compose.SecuTopAppBar
import org.secu3.android.utils.logger.LogEvent
import org.secu3.android.utils.logger.LogPlaybackSpeed
import org.secu3.android.utils.logger.LogPlaybackState
import org.secu3.android.utils.logger.LogReadFailure
import org.secu3.android.utils.logger.LogTimelineEvent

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
    var fullscreen by rememberSaveable(filename) { mutableStateOf(false) }
    BackHandler(enabled = fullscreen) { fullscreen = false }
    BoxWithConstraints(Modifier.fillMaxSize().safeDrawingPadding()) {
        val density = LocalDensity.current
        val maxControlsHeight = constraints.maxHeight - with(density) { 200.dp.roundToPx() }
        var tooTall by remember(filename, constraints, density, LocalConfiguration.current) { mutableStateOf(false) }
        val compact = maxHeight < 480.dp || tooTall
        val portrait = maxHeight > maxWidth
        Column(Modifier.fillMaxSize()) {
            if (!fullscreen || state !is LogPlaybackState.Ready) {
                Column(
                    Modifier.fillMaxWidth().testTag("log-player-controls").onSizeChanged {
                        if (!compact && state is LogPlaybackState.Ready && it.height > maxControlsHeight) {
                            tooTall = true
                        }
                    },
                ) {
                    if (!compact || state !is LogPlaybackState.Ready) {
                        SecuTopAppBar(filename, onNavigateUp = onNavigateUp, showStatus = false, actions = {
                            if (state is LogPlaybackState.Ready) FullscreenButton { fullscreen = true }
                        })
                    }
                    if (state is LogPlaybackState.Ready) {
                        if (portrait && !compact && state.timelineEvents.isNotEmpty()) {
                            Spacer(Modifier.height(8.dp))
                        }
                        PlaybackControls(
                            filename, state, compact, onNavigateUp, { fullscreen = true },
                            onTogglePlaying, onSeek, onStep, onSpeed, onPauseOnMarks, onPauseOnCheckEngine,
                        )
                        HorizontalDivider()
                    }
                }
            }
            Box(Modifier.fillMaxWidth().weight(1f).testTag("log-player-content"), contentAlignment = Alignment.Center) {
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
                    is LogPlaybackState.Ready -> {
                        sensors(state.positionMillis)
                        if (fullscreen) {
                            FilledTonalIconButton(
                                onClick = { fullscreen = false },
                                modifier = Modifier.align(Alignment.TopEnd).padding(4.dp),
                            ) {
                                Icon(painterResource(R.drawable.ic_fullscreen_exit), stringResource(R.string.log_player_show_controls))
                            }
                            if (state.sample.eventMask != 0) {
                                Box(Modifier.align(Alignment.TopStart).padding(4.dp).background(MaterialTheme.colorScheme.surface, MaterialTheme.shapes.small)) {
                                    EventBadges(state.sample.eventMask)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FullscreenButton(onClick: () -> Unit) {
    IconButton(onClick = onClick) {
        Icon(painterResource(R.drawable.ic_fullscreen), stringResource(R.string.log_player_fullscreen))
    }
}

@Composable
private fun PlaybackControls(
    filename: String,
    state: LogPlaybackState.Ready,
    compact: Boolean,
    onNavigateUp: () -> Unit,
    onFullscreen: () -> Unit,
    onTogglePlaying: () -> Unit,
    onSeek: (Long) -> Unit,
    onStep: (Int) -> Unit,
    onSpeed: (LogPlaybackSpeed) -> Unit,
    onPauseOnMarks: (Boolean) -> Unit,
    onPauseOnCheckEngine: (Boolean) -> Unit,
) {
    var dragPosition by remember(compact) { mutableStateOf<Float?>(null) }
    val duration = state.durationMillis
    val fraction = dragPosition ?: if (duration > 0L) (state.positionMillis.toDouble() / duration).toFloat() else 0f
    val position = dragPosition?.let { (it.toDouble() * duration).roundToLong() } ?: state.positionMillis
    val positionText = DateUtils.formatElapsedTime(position / 1000)
    val durationText = DateUtils.formatElapsedTime(duration / 1000)
    val seekLabel = stringResource(R.string.log_player_seek)
    val (icon, label) = when {
        state.isPlaying -> R.drawable.ic_pause to R.string.log_player_pause
        state.atEnd && state.sampleCount > 1 -> R.drawable.ic_replay to R.string.log_player_replay
        else -> R.drawable.ic_play to R.string.log_player_play
    }
    val time = stringResource(R.string.log_player_position, positionText, durationText)
    val timeStyle = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum")
    val density = LocalDensity.current
    val measurer = rememberTextMeasurer()
    val longestTime = stringResource(R.string.log_player_position, durationText, durationText)
    val (elapsedWidth, totalWidth) = remember(measurer, longestTime, timeStyle) {
        with(density) {
            measurer.measure(durationText, timeStyle).size.width.toDp() + 8.dp to
                measurer.measure(longestTime, timeStyle).size.width.toDp() + 8.dp
        }
    }
    val speedStyle = MaterialTheme.typography.labelLarge
    val speedWidth = remember(measurer, speedStyle) {
        val widest = LogPlaybackSpeed.entries.maxOf { measurer.measure(it.label, speedStyle).size.width }
        with(density) { (widest.toDp() + 12.dp).coerceAtLeast(48.dp) }
    }
    val seekBar: @Composable () -> Unit = {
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
    }
    val transport: @Composable (Boolean) -> Unit = { steps ->
        if (steps) {
            IconButton(onClick = { onStep(-1) }, enabled = state.sample.recordIndex > 0L) {
                Icon(painterResource(R.drawable.ic_skip_previous), stringResource(R.string.log_player_previous_record))
            }
        }
        FilledIconButton(onClick = onTogglePlaying, enabled = state.sampleCount > 1, modifier = Modifier.testTag("log-player-toggle")) {
            Icon(painterResource(icon), stringResource(label))
        }
        if (steps) {
            IconButton(onClick = { onStep(1) }, enabled = !state.atEnd) {
                Icon(painterResource(R.drawable.ic_skip_next), stringResource(R.string.log_player_next_record))
            }
        }
    }
    if (!compact) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
            seekBar()
            FlowRow(itemVerticalAlignment = Alignment.CenterVertically) {
                Row(verticalAlignment = Alignment.CenterVertically) { transport(true) }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    SpeedMenu(state.speed, onSpeed, speedWidth)
                    PlaybackOptions(state, onPauseOnMarks, onPauseOnCheckEngine)
                }
                Text(time, style = timeStyle, modifier = Modifier.width(totalWidth).padding(horizontal = 4.dp))
            }
            EventLegend(state.timelineEvents, state.sample.eventMask)
        }
        return
    }

    BoxWithConstraints(Modifier.fillMaxWidth().testTag("log-player-compact")) {
        val events = state.timelineEvents.isNotEmpty()
        // Reserve Back, Play, More and a usable seek track before adding optional controls.
        var remaining = maxWidth - 144.dp - 100.dp - if (events) 48.dp else 0.dp
        val steps = remaining >= 96.dp
        if (steps) remaining -= 96.dp
        val expand = remaining >= 48.dp
        if (expand) remaining -= 48.dp
        val elapsed = remaining >= elapsedWidth
        val showSpeed = remaining >= elapsedWidth + speedWidth
        if (showSpeed) remaining -= speedWidth
        val total = remaining >= totalWidth
        Row(Modifier.fillMaxWidth().heightIn(min = 56.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onNavigateUp) {
                Icon(painterResource(R.drawable.ic_toolbar_arrow_back), stringResource(R.string.back))
            }
            transport(steps)
            Column(Modifier.weight(1f)) { seekBar() }
            if (events) EventBadges(state.sample.eventMask)
            if (elapsed) {
                Text(
                    if (total) time else positionText, style = timeStyle, maxLines = 1, textAlign = TextAlign.Center,
                    modifier = Modifier.width(if (total) totalWidth else elapsedWidth),
                )
            }
            if (showSpeed) SpeedMenu(state.speed, onSpeed, speedWidth)
            PlaybackOptions(state, onPauseOnMarks, onPauseOnCheckEngine) { dismiss ->
                Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                    Text(filename, style = MaterialTheme.typography.titleSmall)
                    Text(time, style = timeStyle)
                }
                HorizontalDivider()
                if (!showSpeed) SpeedMenu(state.speed, { onSpeed(it); dismiss() })
                if (!steps) {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.log_player_previous_record)) },
                        enabled = state.sample.recordIndex > 0L, onClick = { onStep(-1); dismiss() },
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.log_player_next_record)) },
                        enabled = !state.atEnd, onClick = { onStep(1); dismiss() },
                    )
                }
                if (!expand) DropdownMenuItem(
                    text = { Text(stringResource(R.string.log_player_fullscreen)) },
                    onClick = { dismiss(); onFullscreen() },
                )
                if (events) Box(Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                    EventLegend(state.timelineEvents, state.sample.eventMask)
                }
            }
            if (expand) FullscreenButton(onFullscreen)
        }
    }
}

@Composable
private fun PlaybackTimeline(events: List<LogTimelineEvent>, duration: Long) {
    val description = stringResource(R.string.log_player_timeline_events)
    val colors = eventColors()
    // The continuous Material3 slider travels between the centers of its 4 dp thumb.
    Canvas(
        Modifier.fillMaxWidth().padding(horizontal = 2.dp).height(15.dp)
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
private fun EventBadges(mask: Int) {
    val colors = eventColors()
    // These digits are fixed-size symbols. The menu exposes full, scalable event names.
    val numberSize = with(LocalDensity.current) { 13.dp.toSp() }
    FlowRow(Modifier.size(48.dp), maxItemsInEachRow = 2) {
        for (kind in LogEvent.entries) {
            val active = mask and kind.mask != 0
            val engine = kind == LogEvent.CheckEngine
            val label = if (engine) stringResource(R.string.sensors_frag_status_check_engine_label)
                else stringResource(R.string.log_player_mark, kind.ordinal + 1)
            val status = stringResource(if (active) R.string.sensors_status_accessibility_on else R.string.sensors_status_accessibility_off)
            val color = colors[kind.ordinal]
            Box(
                Modifier.size(24.dp).semantics { contentDescription = label; stateDescription = status }
                    .testTag("log-player-event-${kind.name}").padding(1.dp)
                    .background(if (active) color else Color.Transparent, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                val tint = if (active) MaterialTheme.colorScheme.surface else MaterialTheme.colorScheme.onSurfaceVariant
                if (engine) Icon(painterResource(R.drawable.ic_check_engine), null, Modifier.size(16.dp), tint)
                else Text((kind.ordinal + 1).toString(), color = tint, style = MaterialTheme.typography.labelSmall, fontSize = numberSize, lineHeight = numberSize)
            }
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
private fun SpeedMenu(speed: LogPlaybackSpeed, onSpeed: (LogPlaybackSpeed) -> Unit, buttonWidth: Dp? = null) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    val description = stringResource(R.string.log_player_speed)
    Box {
        if (buttonWidth == null) {
            DropdownMenuItem(
                text = { Text(description) },
                trailingIcon = { Text(speed.label) },
                onClick = { expanded = true },
            )
        } else {
            TextButton(
                onClick = { expanded = true },
                contentPadding = PaddingValues(horizontal = 4.dp),
                modifier = Modifier.width(buttonWidth).semantics {
                    contentDescription = description
                    stateDescription = speed.label
                },
            ) {
                Text(speed.label)
            }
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
private fun PlaybackOptions(
    state: LogPlaybackState.Ready,
    onPauseOnMarks: (Boolean) -> Unit,
    onPauseOnCheckEngine: (Boolean) -> Unit,
    extra: @Composable (dismiss: () -> Unit) -> Unit = {},
) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    Box {
        IconButton(onClick = { expanded = true }) {
            Icon(painterResource(R.drawable.ic_more), stringResource(R.string.log_player_options))
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            extra { expanded = false }
            DropdownMenuItem(
                text = { Text(stringResource(R.string.log_player_pause_at_mark)) },
                leadingIcon = { Icon(painterResource(R.drawable.ic_flag), null, Modifier.size(24.dp)) },
                trailingIcon = { Checkbox(checked = state.pauseOnMarks, onCheckedChange = null) },
                onClick = { onPauseOnMarks(!state.pauseOnMarks) },
            )
            DropdownMenuItem(
                text = { Text(stringResource(R.string.log_player_pause_at_check_engine)) },
                leadingIcon = { Icon(painterResource(R.drawable.ic_check_engine), null, Modifier.size(24.dp)) },
                trailingIcon = { Checkbox(checked = state.pauseOnCheckEngine, onCheckedChange = null) },
                onClick = { onPauseOnCheckEngine(!state.pauseOnCheckEngine) },
            )
        }
    }
}
