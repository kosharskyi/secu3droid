package org.secu3.android.domain.dashboard

import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.onStart
import org.secu3.android.connection.Connected

internal data class TripSummary(val trip: TripState, val durationMillis: Long) {
    val averageSpeed = trip.distance?.takeIf { durationMillis > 0 }?.let { it * 3_600_000f / durationMillis }
}

internal class AutomaticTripSession(private val timeoutMillis: Long = 5_000) {
    private val completed = MutableStateFlow<TripSummary?>(null)
    val summary = completed.asStateFlow()

    private var startMillis = 0L
    private var lastMillis = 0L
    private var current: TripState? = null

    fun dismiss() {
        completed.value = null
    }

    fun clear() {
        current = null
        dismiss()
    }

    suspend fun monitor(samples: Flow<DashboardTelemetry>) {
        // Both transport loss and a silent connected adapter stop delivering fresh packets.
        // Returning from settings or sleep starts a fresh observation window for a pending trip.
        samples.filter { it.connection == Connected && it.packet != null }
            .distinctUntilChangedBy { it.sampledAtMillis }
            .onStart { emit(DashboardTelemetry()) }
            .collectLatest { sample ->
                sample.packet?.let { record(sample, it.rpm) }
                val trip = current ?: return@collectLatest
                delay(timeoutMillis)
                completed.value = TripSummary(trip, lastMillis - startMillis)
                current = null
            }
    }

    private fun record(sample: DashboardTelemetry, rpm: Int) {
        dismiss()
        val reading = sample.trip
        val counters = current ?: run {
            if (rpm <= 0) return
            startMillis = sample.sampledAtMillis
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
