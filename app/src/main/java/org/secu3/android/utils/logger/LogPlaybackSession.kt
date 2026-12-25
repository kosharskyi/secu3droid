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
package org.secu3.android.utils.logger

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.secu3.android.utils.FileHelper
import java.io.File
import java.io.IOException
import javax.inject.Inject
import kotlin.time.TimeSource

internal enum class LogPlaybackSpeed(val factor: Double, val label: String) {
    Eighth(0.125, "⅛×"), Quarter(0.25, "¼×"), Third(1.0 / 3, "⅓×"), Half(0.5, "½×"),
    Normal(1.0, "1×"), Double(2.0, "2×"), Triple(3.0, "3×"), Quadruple(4.0, "4×"),
    Eight(8.0, "8×"), Sixteen(16.0, "16×"),
}

internal sealed interface LogPlaybackState {
    data object Loading : LogPlaybackState
    data class Failed(val reason: LogReadFailure) : LogPlaybackState
    data class Ready(
        val durationMillis: Long,
        val sampleCount: Long,
        val timelineEvents: List<LogTimelineEvent>,
        val sample: LogSample,
        val positionMillis: Long = 0L,
        val isPlaying: Boolean,
        val speed: LogPlaybackSpeed = LogPlaybackSpeed.Normal,
        val pauseOnMarks: Boolean = false,
        val pauseOnCheckEngine: Boolean = false,
        val chartHistory: List<LogSample> = emptyList(),
    ) : LogPlaybackState {
        val atEnd: Boolean get() = sample.recordIndex == sampleCount - 1
    }
}

internal class LogPlaybackSession @Inject constructor(
    private val fileHelper: FileHelper,
    private val reader: SensorLogReader,
) {
    private sealed interface Target {
        data class Time(val millis: Long, val steps: Int = 0) : Target
        data class Record(val index: Long, val replay: Boolean = false) : Target
    }

    private val mutableState = MutableStateFlow<LogPlaybackState>(LogPlaybackState.Loading)
    val state = mutableState.asStateFlow()

    private lateinit var scope: CoroutineScope
    private lateinit var log: IndexedSensorLog
    private var playback: Job? = null
    private var pendingTarget: Target? = null
    private var isVisible = false
    private var chartsEnabled = false
    private var historyNeedsRefresh = false

    fun open(filename: String, scope: CoroutineScope) {
        this.scope = scope
        scope.launch {
            readLog {
                val file = withContext(Dispatchers.IO) {
                    val directory = fileHelper.logsDir.canonicalFile
                    File(directory, filename).takeIf {
                        it.name == filename && it.canonicalFile.parentFile == directory && it.isFile
                    } ?: throw LogReadException(LogReadFailure.Unavailable)
                }
                log = reader.open(file)
                val sample = log.sample(0)
                mutableState.value = LogPlaybackState.Ready(
                    durationMillis = log.durationMillis,
                    sampleCount = log.sampleCount,
                    timelineEvents = log.events,
                    sample = sample,
                    chartHistory = history(sample, 0),
                    isPlaying = log.sampleCount > 1,
                )
                restartPlayback()
            }
        }
    }

    fun setVisible(visible: Boolean) {
        if (visible == isVisible) return
        isVisible = visible
        restartPlayback()
    }

    fun setChartsEnabled(enabled: Boolean) {
        if (enabled == chartsEnabled) return
        chartsEnabled = enabled
        historyNeedsRefresh = true
        restartPlayback()
    }

    fun togglePlaying() {
        val current = ready() ?: return
        if (current.sampleCount <= 1) return
        val shouldPlay = !current.isPlaying
        if (shouldPlay && pendingTarget == null && current.atEnd) pendingTarget = Target.Record(0, replay = true)
        mutableState.value = current.copy(isPlaying = shouldPlay)
        restartPlayback()
    }

    fun seekTo(positionMillis: Long) {
        val current = ready() ?: return
        pendingTarget = Target.Time(positionMillis.coerceIn(0L, current.durationMillis))
        restartPlayback()
    }

    fun stepBy(records: Int) {
        val current = ready() ?: return
        pendingTarget = when (val target = pendingTarget) {
            is Target.Time -> target.copy(steps = target.steps + records)
            is Target.Record -> Target.Record((target.index + records).coerceIn(0, current.sampleCount - 1))
            null -> Target.Record((current.sample.recordIndex + records).coerceIn(0, current.sampleCount - 1))
        }
        mutableState.value = current.copy(isPlaying = false)
        restartPlayback()
    }

    fun setSpeed(speed: LogPlaybackSpeed) {
        val current = ready() ?: return
        if (current.speed == speed) return
        mutableState.value = current.copy(speed = speed)
        restartPlayback()
    }

    fun setPauseOnMarks(enabled: Boolean) {
        ready()?.let { mutableState.value = it.copy(pauseOnMarks = enabled) }
    }

    fun setPauseOnCheckEngine(enabled: Boolean) {
        ready()?.let { mutableState.value = it.copy(pauseOnCheckEngine = enabled) }
    }

    private fun restartPlayback() {
        val current = ready() ?: return
        playback?.cancel()
        if (pendingTarget == null && !historyNeedsRefresh && (!current.isPlaying || !isVisible)) return
        playback = scope.launch {
            readLog {
                when (val target = pendingTarget) {
                    is Target.Time -> {
                        val sought = log.sampleAt(target.millis)
                        if (target.steps == 0) {
                            publish(sought, target.millis)
                        } else {
                            val stepped = log.sample(sought.recordIndex + target.steps)
                            publish(stepped, stepped.elapsedMillis)
                        }
                    }
                    is Target.Record -> {
                        val sample = log.sample(target.index)
                        publish(sample, sample.elapsedMillis, target.replay && sample.eventMask and stopMask() != 0)
                    }
                    null -> if (historyNeedsRefresh) publish(current.sample, current.positionMillis)
                }
                pendingTarget = null
                val start = ready() ?: return@readLog
                val clock = TimeSource.Monotonic.markNow()
                while (isVisible && ready()?.isPlaying == true) {
                    delay(UPDATE_MILLIS)
                    val position = (start.positionMillis + (clock.elapsedNow().inWholeMilliseconds * start.speed.factor).toLong())
                        .coerceAtMost(start.durationMillis)
                    val preceding = ready() ?: break
                    val sample = log.sampleAt(position)
                    val mask = stopMask()
                    val pause = if (mask != 0 && preceding.sample.recordIndex < sample.recordIndex) {
                        log.firstEventIn(preceding.sample.recordIndex + 1, sample.recordIndex, mask)
                    } else null
                    if (pause == null) publish(sample, position) else publish(pause, pause.elapsedMillis, stop = true)
                }
            }
        }
    }

    private suspend fun publish(sample: LogSample, position: Long, stop: Boolean = false) {
        val history = history(sample, position)
        val current = ready() ?: return
        historyNeedsRefresh = false
        mutableState.value = current.copy(
            sample = sample,
            positionMillis = position,
            chartHistory = history,
            isPlaying = current.isPlaying && !stop && sample.recordIndex < current.sampleCount - 1,
        )
    }

    private suspend fun history(sample: LogSample, position: Long): List<LogSample> =
        if (chartsEnabled) log.chartHistory(sample.recordIndex, position) else emptyList()

    private fun stopMask(): Int {
        val current = ready() ?: return 0
        return (if (current.pauseOnMarks) LogEvent.MARK_MASK else 0) or
            (if (current.pauseOnCheckEngine) LogEvent.CheckEngine.mask else 0)
    }

    private fun ready() = state.value as? LogPlaybackState.Ready

    private suspend inline fun readLog(read: () -> Unit) {
        try {
            read()
        } catch (failure: LogReadException) {
            mutableState.value = LogPlaybackState.Failed(failure.reason)
        } catch (_: IOException) {
            mutableState.value = LogPlaybackState.Failed(LogReadFailure.Unavailable)
        } catch (_: SecurityException) {
            mutableState.value = LogPlaybackState.Failed(LogReadFailure.Unavailable)
        }
    }

    private companion object {
        const val UPDATE_MILLIS = 100L
    }
}
