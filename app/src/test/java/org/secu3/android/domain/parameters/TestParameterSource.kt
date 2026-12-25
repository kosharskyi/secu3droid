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

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import org.secu3.android.connection.Connected
import org.secu3.android.models.packets.base.InputPacket
import org.secu3.android.models.packets.base.OutputPacket
import org.secu3.android.models.packets.input.FirmwareInfoPacket

/** Test transport for the controls' existing wire, deferred ownership and admission assertions. */
internal open class TestParameterSource(
    private val firmware: () -> FirmwareInfoPacket? = { null },
    private val isFunctionsPageActive: () -> Boolean = { false },
    private val readPositionVoltage: suspend (PositionSensor) -> Float? = { null },
    private val isDbwSupported: () -> Boolean = { false },
    private val updates: Flow<FirmwareInfoPacket?> = flowOf(null),
    private val send: (OutputPacket, ParameterWrite) -> Boolean = { _, _ -> true },
) : ParameterSource, ParameterSource.EcuActions {
    override val ready = flowOf(true)
    override val currentCapabilities get() = ParameterCapabilities(firmware(), isDbwSupported.invoke())
    override val capabilities = updates.map { ParameterCapabilities(it, isDbwSupported.invoke()) }
    override val ecu: ParameterSource.EcuActions? get() = this
    override val connectionStates = flowOf(Connected)
    override val saveState = MutableStateFlow(ParameterSaveState())

    override fun start(scope: CoroutineScope, eventHandler: (ParameterSessionEvent) -> Unit) = Unit
    override fun activatePage(page: ParameterPage) = Unit
    override fun deactivatePage() = Unit
    override fun pause() = Unit
    override fun refreshPage(page: ParameterPage) = Unit
    override fun closePageSession(preserveWrites: Boolean) = Unit
    override fun isFunctionsPageActive() = isFunctionsPageActive.invoke()
    override suspend fun readPositionVoltage(sensor: PositionSensor) = readPositionVoltage.invoke(sensor)
    override fun save() = error("Unexpected EEPROM write")
    override fun sendCommand(snapshot: OutputPacket) = send(snapshot, ParameterWrite.Operational)
    override fun <P> write(parameters: P, kind: ParameterWrite): Boolean where P : InputPacket, P : OutputPacket =
        send(ParameterSession.Snapshot(parameters), kind)
}
