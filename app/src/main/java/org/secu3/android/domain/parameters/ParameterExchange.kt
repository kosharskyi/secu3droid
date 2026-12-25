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
package org.secu3.android.domain.parameters

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import org.secu3.android.domain.ecu.EcuExchange
import org.secu3.android.connection.Secu3ConnectionManager
import org.secu3.android.models.FnName
import org.secu3.android.models.packets.base.InputPacket
import org.secu3.android.models.packets.input.FnNameDatPacket
import org.secu3.android.models.packets.out.OpCompNc
import org.secu3.android.models.packets.out.params.DbwParamPacket
import org.secu3.android.models.packets.out.params.FunSetParamPacket
import org.secu3.android.utils.Task
import java.util.concurrent.TimeoutException
import javax.inject.Inject
import javax.inject.Singleton

data class FunctionParameters(
    val names: FnNameDatPacket,
    val settings: FunSetParamPacket,
)

enum class EepromSaveResult {
    Confirmed,
    Unconfirmed,
    NotStarted,
}

@Singleton
class ParameterExchange internal constructor(
    private val ecuExchange: EcuExchange,
    private val sendTask: (Task) -> Unit,
    private val isConnected: () -> Boolean,
    private val timeoutMillis: Long = RESPONSE_TIMEOUT_MILLIS,
) {
    @Inject
    constructor(connectionManager: Secu3ConnectionManager, ecuExchange: EcuExchange) : this(
        ecuExchange = ecuExchange,
        sendTask = connectionManager::sendNewTask,
        isConnected = { connectionManager.isConnected },
    )

    private val saveRequestMutex = Mutex()

    suspend fun <T : InputPacket> readPacket(task: Task, packetType: Class<T>): T = request(
        task = task,
        restoreSensors = true,
    ) { packets ->
        packetType.cast(packets.first { packetType.isInstance(it) })
            ?: error("Received packet was not an instance of ${packetType.simpleName}")
    }

    internal suspend fun confirmsDbwSupport(): Boolean = try {
        request(
            task = Task.Secu3ReadDbwParam,
            restoreSensors = true,
            responseTimeoutMillis = minOf(timeoutMillis, DBW_PROBE_TIMEOUT_MILLIS),
        ) { packets -> packets.filterIsInstance<DbwParamPacket>().first() }
        true
    } catch (_: TimeoutException) {
        false
    }

    suspend fun readFunctions(): FunctionParameters {
        val names = request(Task.Secu3ReadFnNameDat, restoreSensors = true) { packets ->
            var namesPacket: FnNameDatPacket? = null
            packets.filterIsInstance<FnNameDatPacket>().first { packet ->
                val accumulated = namesPacket ?: packet.also {
                    it.fnNameList = MutableList(packet.tablesNumber) { FnName(-1, "placeholder name") }
                    namesPacket = it
                }
                accumulated.fnNameList[packet.fnName.index] = packet.fnName
                accumulated.isAllFnNamesReceived
            }
            checkNotNull(namesPacket)
        }
        val settings = readPacket(Task.Secu3ReadFunsetParam, FunSetParamPacket::class.java)
        return FunctionParameters(names, settings)
    }

    suspend fun saveEeprom(onStarted: () -> Unit = {}): EepromSaveResult {
        if (!saveRequestMutex.tryLock()) return EepromSaveResult.NotStarted
        try {
            if (!isConnected()) return EepromSaveResult.NotStarted

            request(
                task = Task.Secu3OpComSaveEeprom,
                restoreSensors = false,
                onRequestStarted = onStarted,
            ) { packets ->
                packets.filterIsInstance<OpCompNc>().first { it.isEepromParamSave }
            }
            return EepromSaveResult.Confirmed
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            return EepromSaveResult.Unconfirmed
        } finally {
            saveRequestMutex.unlock()
        }
    }

    private suspend fun <T> request(
        task: Task,
        restoreSensors: Boolean,
        onRequestStarted: () -> Unit = {},
        responseTimeoutMillis: Long = timeoutMillis,
        receive: suspend (Flow<InputPacket>) -> T,
    ): T {
        try {
            return ecuExchange.request(
                timeoutMillis = responseTimeoutMillis,
                sendRequest = {
                    sendTask(task)
                    onRequestStarted()
                },
                receive = receive,
            )
        } finally {
            if (restoreSensors) sendTask(Task.Secu3ReadSensors)
        }
    }

    private companion object {
        const val RESPONSE_TIMEOUT_MILLIS = 10_000L
        // The firmware can send at intervals up to 255 ten-millisecond ticks.
        const val DBW_PROBE_TIMEOUT_MILLIS = 3_000L
    }
}
