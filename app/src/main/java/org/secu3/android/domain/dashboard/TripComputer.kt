package org.secu3.android.domain.dashboard

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.retryWhen
import kotlinx.coroutines.flow.transformLatest
import org.secu3.android.connection.Connected
import org.secu3.android.connection.ConnectionState
import org.secu3.android.models.packets.input.FirmwareInfoPacket
import org.secu3.android.models.packets.input.SensorsPacket
import org.secu3.android.models.sensors.GaugeType
import org.secu3.android.utils.prefs.UserPrefs
import java.io.IOException
import javax.inject.Inject
import javax.inject.Named
import javax.inject.Singleton

internal data class TripState(
    val startKm: Float? = null,
    val startLitres: Float? = null,
    val correction: Float = 1f,
    val resetKey: Int? = null,
    val storageError: Boolean = false,
    val odometer: Float? = null,
    val fuelCounter: Float? = null,
) {
    private val km = delta(odometer, startKm, 100000f)
    private val litres = delta(fuelCounter, startLitres, 10000f)
    val needsReset = startKm == null || (odometer != null && km == null) ||
        (fuelCounter != null && startLitres != null && litres == null)
    val distance = km.takeUnless { needsReset }
    val fuel = litres?.times(correction)?.takeUnless { needsReset }
    val average = if (distance != null && distance > 0f && fuel != null) fuel * 100f / distance else null

    fun value(type: GaugeType): Float? = when (type) {
        GaugeType.DISTANCE -> distance
        GaugeType.CONSUMED_FUEL -> fuel
        GaugeType.FUEL_CONSUMPTION -> average
        else -> null
    }

    fun historyValue(type: GaugeType, end: TripState): Float? {
        // A pre-reset packet from before a wrap can look like a nearly full counter.
        if (distance == null || end.distance == null || distance > end.distance) return null
        if (fuel != null && end.fuel != null && fuel > end.fuel) return null
        return value(type)
    }

    fun at(packet: SensorsPacket?, firmware: FirmwareInfoPacket?) = copy(
        odometer = packet?.distance?.takeIf { it in 0f..100000f },
        fuelCounter = packet?.cons_fuel?.takeIf { firmware?.isFuelInjectEnabled != false && it in 0f..10000f },
    )

    private fun delta(current: Float?, start: Float?, limit: Float): Float? = when {
        current == null || start == null -> null
        current >= start -> current - start
        start - current > limit / 2f -> limit - start + current
        else -> null
    }
}

@Singleton
class TripComputer @Inject constructor(
    @Named(UserPrefs.USER_PREFS_DATASTORE) private val store: DataStore<Preferences>,
) {
    private val distanceKey = floatPreferencesKey("trip_start_km")
    private val fuelKey = floatPreferencesKey("trip_start_litres")
    private val correctionKey = floatPreferencesKey("trip_fuel_correction")
    private val buttonKey = intPreferencesKey("trip_reset_button")

    private val settings = store.data.map<Preferences, TripState?> {
        TripState(it[distanceKey], it[fuelKey], it[correctionKey] ?: 1f, it[buttonKey])
    }.distinctUntilChanged().retryWhen { failure, _ ->
        if (failure !is IOException) return@retryWhen false
        emit(null)
        delay(1000)
        true
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    internal fun observe(
        packets: Flow<SensorsPacket?>,
        connections: Flow<ConnectionState>,
        firmware: Flow<FirmwareInfoPacket?>,
    ): Flow<DashboardTelemetry> {
        val fresh = packets.transformLatest { packet ->
            emit(packet to true)
            if (packet != null) {
                delay(2000)
                emit(packet to false)
            }
        }
        return combine(fresh, connections, firmware, settings) { (packet, valid), connection, info, prefs ->
            val trip = if (prefs == null) TripState(storageError = true)
                else prefs.at(packet.takeIf { valid && connection == Connected }, info)
            DashboardTelemetry(packet, connection, firmware = info, trip = trip)
        }
    }

    internal suspend fun reset(trip: TripState) {
        val km = trip.odometer ?: throw IOException("No current odometer")
        store.edit {
            it[distanceKey] = km
            if (trip.fuelCounter != null) it[fuelKey] = trip.fuelCounter else it.remove(fuelKey)
        }
    }

    fun parseCorrection(text: String) = text.trim().replace(',', '.').toFloatOrNull()?.takeIf { it in .5f..2f }

    suspend fun configure(correction: String, button: Int?) {
        val factor = requireNotNull(parseCorrection(correction))
        store.edit {
            it[correctionKey] = factor
            if (button != null) it[buttonKey] = button else it.remove(buttonKey)
        }
    }
}
