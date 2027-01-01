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
package org.secu3.android.domain.dashboard

import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.onStart
import org.secu3.android.connection.BluetoothLiveness
import org.secu3.android.connection.Connected

internal data class TripSummary(val trip: TripState, val durationMillis: Long) {
    val averageSpeed = trip.distance?.takeIf { durationMillis > 0 }?.let { it * 3_600_000f / durationMillis }
}

internal class AutomaticTripSession(
    private val timeoutMillis: Long = 5_000,
    private val bluetooth: StateFlow<BluetoothLiveness?>? = null,
) {
    private val completed = MutableStateFlow<TripSummary?>(null)
    val summary = completed.asStateFlow()

    private val started = MutableStateFlow<Long?>(null)
    val startedAt = started.asStateFlow()
    private var lastMillis = 0L
    private var current: TripState? = null

    fun dismiss() {
        completed.value = null
    }

    fun clear() {
        current = null
        started.value = null
        dismiss()
    }

    suspend fun monitor(samples: Flow<DashboardTelemetry>, showSummary: Boolean = true) {
        if (!showSummary) dismiss()
        // Both transport loss and a silent connected adapter stop delivering fresh packets.
        // Returning from settings or sleep starts a fresh observation window for a pending trip.
        samples.filter { it.connection == Connected && it.packet != null }
            .distinctUntilChangedBy { it.sampledAtMillis }
            .onStart { emit(DashboardTelemetry()) }
            .collectLatest { sample ->
                sample.packet?.let { record(sample, it.rpm) }
                val trip = current ?: return@collectLatest
                delay(timeoutMillis)
                awaitBluetoothRecovery()
                if (showSummary) completed.value = TripSummary(trip, lastMillis - requireNotNull(started.value))
                current = null
                started.value = null
            }
    }

    private suspend fun awaitBluetoothRecovery() {
        val status = bluetooth ?: return
        // One firmware frame after a reopen can itself be followed by another timeout.
        // Require traffic across a full sensor window on each replacement socket.
        var windowStart = lastMillis
        val active = status.first { link ->
            if (link == null || link.connectedSince > lastMillis) return@first true
            val frame = link.lastFrameAt ?: return@first false
            if (link.retrying) return@first false
            if (link.openedAt > windowStart) windowStart = frame
            frame - windowStart >= timeoutMillis
        } ?: return
        if (active.connectedSince > lastMillis) return
        // The frame that ended silence may still be in the parser or dashboard sampler.
        delay(2 * TripComputer.SAMPLE_INTERVAL_MS)
    }

    private fun record(sample: DashboardTelemetry, rpm: Int) {
        dismiss()
        val reading = sample.trip
        val counters = current ?: run {
            if (rpm <= 0) return
            started.value = sample.sampledAtMillis
            TripState(startKm = reading.odometer, startLitres = reading.fuelCounter)
        }
        lastMillis = sample.sampledAtMillis
        current = counters.copy(
            odometer = reading.odometer ?: counters.odometer,
            fuelCounter = if (sample.firmware?.isFuelInjectEnabled == false) null else reading.fuelCounter ?: counters.fuelCounter,
            correction = if (reading.storageError) counters.correction else reading.correction,
        )
    }
}
