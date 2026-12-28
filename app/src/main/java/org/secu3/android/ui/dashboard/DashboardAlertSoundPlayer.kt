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
package org.secu3.android.ui.dashboard

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.LifecycleResumeEffect
import org.secu3.android.domain.dashboard.DashboardBand
import kotlin.math.PI
import kotlin.math.sin

/** A short static PCM buffer avoids a timer or a second playback job for the double beep. */
internal class DashboardAlertSoundPlayer {
    private var track: AudioTrack? = null

    fun play(band: DashboardBand) {
        stop()
        try {
            val samples = signal(band)
            val output = AudioTrack.Builder()
                .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
                .setAudioFormat(AudioFormat.Builder().setSampleRate(SAMPLE_RATE)
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
                .setTransferMode(AudioTrack.MODE_STATIC)
                .setBufferSizeInBytes(samples.size * 2)
                .build()
            track = output
            if (output.write(samples, 0, samples.size) == samples.size) output.play() else stop()
        } catch (_: RuntimeException) {
            // A missing audio device must not terminate the live telemetry collection.
            stop()
        }
    }

    fun stop() {
        track?.release()
        track = null
    }

    internal fun signal(band: DashboardBand): ShortArray {
        val frequency = if (band.critical) 1175 else 784
        val length = SAMPLE_RATE * 140 / 1000
        val period = length + SAMPLE_RATE / 10
        return ShortArray(if (band.critical) period + length else length) { index ->
            val i = index % period
            val envelope = minOf(i, length - i).coerceIn(0, 96) / 96.0
            (11000 * envelope * sin(2 * PI * frequency * i / SAMPLE_RATE)).toInt().toShort()
        }
    }

    companion object {
        const val SAMPLE_RATE = 24000
    }
}

@Composable
internal fun rememberAlertPlayer(): DashboardAlertSoundPlayer {
    val player = remember { DashboardAlertSoundPlayer() }
    LifecycleResumeEffect(player) {
        onPauseOrDispose { player.stop() }
    }
    return player
}
