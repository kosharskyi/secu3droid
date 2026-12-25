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

import androidx.lifecycle.SavedStateHandle
import dagger.Provides
import dagger.hilt.android.scopes.ViewModelScoped
import javax.inject.Provider
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.android.components.ViewModelComponent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import org.secu3.android.connection.ConnectionState
import org.secu3.android.models.packets.base.InputPacket
import org.secu3.android.models.packets.base.OutputPacket

/** One editor owns a single source, shared by its page controls and host. */
interface ParameterSource {
    /** Local editor availability. The live host uses the same connection emission as its status indicator. */
    val ready: Flow<Boolean>
    val capabilities: Flow<ParameterCapabilities>
    val currentCapabilities: ParameterCapabilities
    val ecu: EcuActions? get() = null

    fun start(scope: CoroutineScope, eventHandler: (ParameterSessionEvent) -> Unit)
    fun activatePage(page: ParameterPage)
    fun deactivatePage()
    fun pause()
    fun refreshPage(page: ParameterPage)
    fun closePageSession(preserveWrites: Boolean = false)
    fun isDbwSupported(): Boolean = currentCapabilities.dbw

    /** Consume the edited fields synchronously. The control may mutate or restore them on return. */
    fun <P> write(parameters: P, kind: ParameterWrite = ParameterWrite.Configuration): Boolean
        where P : InputPacket, P : OutputPacket

    interface EcuActions {
        val connectionStates: Flow<ConnectionState>
        val saveState: StateFlow<ParameterSaveState>
        fun save()
        fun isFunctionsPageActive(): Boolean
        suspend fun readPositionVoltage(sensor: PositionSensor): Float?
        fun sendCommand(snapshot: OutputPacket): Boolean
    }
}

@Module
@InstallIn(ViewModelComponent::class)
internal object ParameterSourceModule {
    const val FIRMWARE_ARGUMENT = "firmwareParameters"

    @Provides
    @ViewModelScoped
    fun provideParameterSource(handle: SavedStateHandle, live: Provider<ParameterSession>): ParameterSource =
        if (handle.get<Boolean>(FIRMWARE_ARGUMENT) == true) FirmwareParameterSource() else live.get()
}
