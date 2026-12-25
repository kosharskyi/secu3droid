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
package org.secu3.android.domain.ecu

import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withTimeout
import org.secu3.android.connection.Secu3ConnectionManager
import org.secu3.android.models.packets.base.InputPacket
import java.util.concurrent.TimeoutException
import javax.inject.Inject
import javax.inject.Singleton

/** Owns subscribe-before-command ordering and the deadline for one ECU response exchange. */
@Singleton
class EcuExchange internal constructor(
    private val receivedPackets: (onSubscribed: () -> Unit) -> Flow<InputPacket>,
) {
    @Inject
    constructor(connectionManager: Secu3ConnectionManager) : this(connectionManager::receivedPacketFlow)

    suspend fun <T> request(
        timeoutMillis: Long,
        sendRequest: () -> Unit,
        receive: suspend (Flow<InputPacket>) -> T,
    ): T {
        try {
            return withTimeout(timeoutMillis) {
                receive(receivedPackets { sendRequest() })
            }
        } catch (timeout: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            throw TimeoutException("ECU response timed out").apply { initCause(timeout) }
        }
    }
}
