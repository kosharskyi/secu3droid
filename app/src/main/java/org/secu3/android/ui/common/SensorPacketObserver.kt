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
package org.secu3.android.ui.common

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.sample
import org.secu3.android.connection.Connected
import org.secu3.android.connection.ConnectionState
import org.secu3.android.connection.Secu3ConnectionManager
import org.secu3.android.models.packets.base.InputPacket
import org.secu3.android.models.packets.input.AdcRawDatPacket
import org.secu3.android.models.packets.input.SensorsPacket
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class SensorPacketObserver internal constructor(
    private val connectionStates: Flow<ConnectionState>,
    private val packets: Flow<InputPacket>,
) {
    @Inject
    constructor(manager: Secu3ConnectionManager) : this(
        connectionStates = manager.connectionStateFlow,
        packets = manager.receivedPacketFlow,
    )

    fun observeSensors(updateIntervalMs: Long = DEFAULT_UPDATE_INTERVAL_MS): Flow<SensorsPacket?> =
        observePackets<SensorsPacket>(updateIntervalMs)

    fun observeRawSensors(updateIntervalMs: Long = DEFAULT_UPDATE_INTERVAL_MS): Flow<AdcRawDatPacket?> =
        observePackets<AdcRawDatPacket>(updateIntervalMs)

    @OptIn(ExperimentalCoroutinesApi::class, FlowPreview::class)
    private inline fun <reified T : InputPacket> observePackets(updateIntervalMs: Long): Flow<T?> {
        require(updateIntervalMs > 0) { "Sensor packet update interval must be positive" }
        return connectionStates.flatMapLatest { state ->
            if (state != Connected) {
                flowOf(null)
            } else {
                packets
                    .filterIsInstance<T>()
                    .sample(updateIntervalMs)
                    .onStart<T?> { emit(null) }
            }
        }
    }

    companion object {
        const val DEFAULT_UPDATE_INTERVAL_MS = 100L
    }
}
