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
import kotlin.math.roundToInt

internal data class TripState(
    val startKm: Float? = null,
    val startLitres: Float? = null,
    val resetKey: Int? = null,
    val storageError: Boolean = false,
    val odometer: Float? = null,
    val fuelCounter: Float? = null,
    val correction: Float = 1f,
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
        if (litres != null && end.litres != null && litres > end.litres) return null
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
    internal companion object {
        const val SAMPLE_INTERVAL_MS = 100L
    }

    private val distanceKey = floatPreferencesKey("trip_start_km")
    private val fuelKey = floatPreferencesKey("trip_start_litres")
    private val buttonKey = intPreferencesKey("trip_reset_button")

    private val correctionKey = UserPrefs.tripCorrectionKey
    private val decimal = Regex("""(?:[0-9]+(?:[.,][0-9]*)?|[.,][0-9]+)""")

    private fun storedCorrection(prefs: Preferences) =
        prefs[correctionKey]?.takeIf { it in 0.5f..1.5f } ?: 1f

    private val settings = store.data.map<Preferences, TripState?> {
        TripState(it[distanceKey], it[fuelKey], it[buttonKey], correction = storedCorrection(it))
    }.distinctUntilChanged().retryWhen { failure, _ ->
        if (failure !is IOException) return@retryWhen false
        emit(null)
        delay(1000)
        true
    }

    internal val correction = settings.map { it?.correction }.distinctUntilChanged()

    internal fun positiveAmount(text: String): Double? = text.trim().takeIf(decimal::matches)
        ?.replace(',', '.')?.toDoubleOrNull()?.takeIf { it.isFinite() && it > 0 }

    internal fun displayedAmount(edited: String?, snapshot: Float?): Double? =
        if (edited == null) snapshot?.toDouble()?.takeIf { it.isFinite() && it > 0 } else positiveAmount(edited)

    private fun roundedCorrection(value: Double): Float? =
        value.takeIf { it in 0.5..1.5 }?.let { (it * 1000).roundToInt() / 1000f }

    internal fun parseCorrection(text: String): Float? = positiveAmount(text)?.let(::roundedCorrection)

    internal fun calculateCorrection(current: Float, displayed: Double, filled: Double): Float? {
        if (displayed <= 0 || filled <= 0) return null
        // Restore the three-decimal factor before doing the ratio in Double.
        val factor = (current * 1000).roundToInt() / 1000.0
        return roundedCorrection(factor * (filled / displayed))
    }

    internal suspend fun saveCorrection(expected: Float, value: Float): Boolean {
        val rounded = requireNotNull(roundedCorrection(value.toDouble()))
        var saved = false
        store.edit { prefs ->
            if (storedCorrection(prefs) == expected) {
                prefs[correctionKey] = rounded
                saved = true
            }
        }
        return saved
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    internal fun observe(
        packets: Flow<SensorsPacket?>,
        connections: Flow<ConnectionState>,
        firmware: Flow<FirmwareInfoPacket?>,
    ): Flow<DashboardTelemetry> {
        val fresh = packets.transformLatest { packet ->
            val sample = DashboardTelemetry(packet, sampledAtMillis = System.nanoTime() / 1_000_000L)
            emit(sample to true)
            if (packet != null) {
                delay(2000)
                emit(sample to false)
            }
        }
        return combine(fresh, connections, firmware, settings) { (sample, valid), connection, info, prefs ->
            val trip = if (prefs == null) TripState(storageError = true)
                else prefs.at(sample.packet.takeIf { valid && connection == Connected }, info)
            sample.copy(connection = connection, firmware = info, trip = trip, fresh = valid)
        }
    }

    internal suspend fun reset(trip: TripState) {
        val km = trip.odometer ?: throw IOException("No current odometer")
        store.edit {
            it[distanceKey] = km
            if (trip.fuelCounter != null) it[fuelKey] = trip.fuelCounter else it.remove(fuelKey)
        }
    }

    suspend fun setResetKey(button: Int?) {
        store.edit {
            if (button != null) it[buttonKey] = button else it.remove(buttonKey)
        }
    }
}
