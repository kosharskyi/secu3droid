/*
 *    SecuDroid  - An open source, free manager for SECU-3 engine control unit
 *    Copyright (C) 2026 Vitalii O. Kosharskyi. Ukraine, Kyiv
 *
 *    This program is free software: you can redistribute it and/or modify
 *    it under the terms of the GNU General Public License as published by
 *    the Free Software Foundation, either version 3 of the License, or
 *    (at your option) any later version.
 */
package org.secu3.android.domain.parameters

import dagger.Binds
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
internal interface ParameterSourceModule {
    @Binds fun bindParameterSource(session: ParameterSession): ParameterSource
}
