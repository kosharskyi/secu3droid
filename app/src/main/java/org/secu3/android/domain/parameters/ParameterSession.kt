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

import org.secu3.android.connection.WriteOutcome
import kotlinx.coroutines.Deferred
import dagger.hilt.android.scopes.ViewModelScoped
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import org.secu3.android.connection.Connected
import org.secu3.android.connection.ConnectionState
import org.secu3.android.connection.Secu3ConnectionManager
import org.secu3.android.models.packets.base.InputPacket
import org.secu3.android.models.packets.base.OutputPacket
import org.secu3.android.models.packets.input.FirmwareInfoPacket
import org.secu3.android.models.packets.out.params.AccelerationParamPacket
import org.secu3.android.models.packets.out.params.AdcCorrectionsParamPacket
import org.secu3.android.models.packets.out.params.AnglesParamPacket
import org.secu3.android.models.packets.out.params.CarburParamPacket
import org.secu3.android.models.packets.out.params.ChokeControlParPacket
import org.secu3.android.models.packets.out.params.CkpsParamPacket
import org.secu3.android.models.packets.out.params.DbwParamPacket
import org.secu3.android.models.packets.out.params.FunSetParamPacket
import org.secu3.android.models.packets.out.params.GasDoseParamPacket
import org.secu3.android.models.packets.out.params.IdlingParamPacket
import org.secu3.android.models.packets.out.params.InjctrParPacket
import org.secu3.android.models.packets.out.params.KnockParamPacket
import org.secu3.android.models.packets.out.params.LambdaParamPacket
import org.secu3.android.models.packets.out.params.LtftParamPacket
import org.secu3.android.models.packets.out.params.MiscellaneousParamPacket
import org.secu3.android.models.packets.out.params.SecurityParamPacket
import org.secu3.android.models.packets.out.params.StarterParamPacket
import org.secu3.android.models.packets.out.params.TemperatureParamPacket
import org.secu3.android.models.packets.out.params.UniOutParamPacket
import org.secu3.android.utils.Task
import java.util.concurrent.TimeoutException
import javax.inject.Inject
import kotlin.coroutines.coroutineContext

sealed interface ParameterReadResult {
    data class Packet(val packet: InputPacket) : ParameterReadResult
    data class Functions(val parameters: FunctionParameters) : ParameterReadResult
}

enum class ParameterWrite { Configuration, Key, Operational }

data class ParameterSaveState(
    val pendingWrites: Int = 0,
    val pendingConfiguration: Int = 0,
    val changed: Boolean = false,
    val saving: Boolean = false,
    val unconfirmed: Boolean = false,
    val failedPages: Set<ParameterPage> = emptySet(),
) {
    val writeFailed get() = failedPages.isNotEmpty()
    val needsConfirmation get() = writeFailed || changed || pendingConfiguration > 0 || unconfirmed
    val canSave get() = !saving && pendingWrites == 0
}

sealed interface ParameterSessionEvent {
    data class WriteRejected(val kind: ParameterWrite) : ParameterSessionEvent
    data object WriteFailed : ParameterSessionEvent
    data object Invalidated : ParameterSessionEvent
    data object FunctionsDeactivated : ParameterSessionEvent
    data class PageLoading(val page: ParameterPage) : ParameterSessionEvent
    data class PageLoaded(val page: ParameterPage, val result: ParameterReadResult) : ParameterSessionEvent
    data class PageFailed(val page: ParameterPage) : ParameterSessionEvent
    data object ConnectionLost : ParameterSessionEvent
    enum class SaveFinished : ParameterSessionEvent {
        Confirmed, WriteErrors, NewChanges, Unconfirmed
    }
}

/** Owns parameter page reads, cache validity, command ordering, and session cleanup. */
@ViewModelScoped
class ParameterSession internal constructor(
    override val connectionStates: Flow<ConnectionState>,
    private val isTransportConnected: () -> Boolean,
    private val firmware: StateFlow<FirmwareInfoPacket?>,
    private val exchange: ParameterExchange,
    private val sendPacketToEcu: (OutputPacket) -> Deferred<WriteOutcome>?,
) : ParameterSource, ParameterSource.EcuActions {
    @Inject
    constructor(connectionManager: Secu3ConnectionManager, exchange: ParameterExchange) : this(
        connectionStates = connectionManager.connectionStateFlow,
        isTransportConnected = { connectionManager.isConnected },
        firmware = connectionManager.firmwareInfo,
        exchange = exchange,
        sendPacketToEcu = connectionManager::sendOutPacket,
    )

    private val readGate = ParameterPageReadGate()
    private val readJobs = mutableMapOf<ParameterPage, Job>()
    private val loadedPages = mutableSetOf<ParameterPage>()
    private var scope: CoroutineScope? = null
    private var eventHandler: ((ParameterSessionEvent) -> Unit)? = null
    private var connectionJob: Job? = null
    private var saveJob: Job? = null
    private var dbwProbeJob: Job? = null
    private val mutableDbwSupport = MutableStateFlow<Boolean?>(null)
    internal val dbwSupport = mutableDbwSupport.asStateFlow()

    override val ecu get() = this
    override val ready = connectionStates.map { it == Connected }
    override val capabilities = combine(firmware, dbwSupport, ::capabilitiesFor)
    override val currentCapabilities get() = capabilitiesFor(firmware.value, dbwSupport.value)

    private fun capabilitiesFor(info: FirmwareInfoPacket?, dbw: Boolean?) =
        ParameterCapabilities(info, dbwConfirmed = info != null && dbw == true)

    private var connected = false
    private var paused = false
    private var activePage: ParameterPage? = null
    private var sessionId = 0
    private val mutableSaveState = MutableStateFlow(ParameterSaveState())
    override val saveState = mutableSaveState.asStateFlow()
    private var configurationRevision = 0L
    private var writeSession = 0L
    private var writeRevision = 0L

    override fun start(scope: CoroutineScope, eventHandler: (ParameterSessionEvent) -> Unit) {
        if (connectionJob != null) return
        this.scope = scope
        this.eventHandler = eventHandler
        connectionJob = scope.launch(start = CoroutineStart.UNDISPATCHED) {
            connectionStates.collect(::onConnectionState)
        }
    }

    override fun activatePage(page: ParameterPage) {
        if (!connected || !isTransportConnected()) return
        if (page == ParameterPage.EL_THROTTLE && !hasConfirmedDbw()) return
        if (!readGate.isActive(page)) dbwProbeJob?.cancel()
        if (page != ParameterPage.FUNCTIONS && readGate.isActive(ParameterPage.FUNCTIONS)) deactivatePage()
        paused = false
        activePage = page
        readGate.activate(page)
        loadPage(page)
    }

    override fun deactivatePage() {
        dbwProbeJob?.cancel()
        val functionsWasActive = readGate.isActive(ParameterPage.FUNCTIONS)
        readGate.deactivate()
        if (functionsWasActive) eventHandler?.invoke(ParameterSessionEvent.FunctionsDeactivated)
    }

    /** A host pause cancels pending work and forces a fresh read when the route resumes. */
    override fun pause() {
        paused = true
        sessionId++
        activePage = null
        deactivatePage()
        loadedPages.clear()
        writeRevision++
        cancelPendingWork()
    }

    override fun refreshPage(page: ParameterPage) {
        if (!canOperate()) return
        loadedPages.remove(page)
        loadPage(page)
    }

    override fun isFunctionsPageActive(): Boolean = canOperate() && readGate.isActive(ParameterPage.FUNCTIONS)

    override fun isDbwSupported(): Boolean = canOperate() && hasConfirmedDbw()

    private fun hasConfirmedDbw(): Boolean =
        currentCapabilities.supports(ParameterPage.EL_THROTTLE)

    override suspend fun readPositionVoltage(sensor: PositionSensor): Float? {
        fun canRead() = isFunctionsPageActive() && (sensor == PositionSensor.TPS || isDbwSupported())
        if (!canRead()) return null
        dbwProbeJob?.cancel()
        val session = sessionId
        try {
            val voltage = readGate.readOnce(ParameterPage.FUNCTIONS) {
                if (!isCurrent(session) || !canRead()) return@readOnce null
                val packet = exchange.readPacket(Task.Secu3ReadFunsetParam, FunSetParamPacket::class.java)
                when (sensor) {
                    PositionSensor.TPS -> packet.tps_raw
                    PositionSensor.APPS1 -> packet.apps1Raw
                }
            }
            return voltage?.takeIf { isCurrent(session) && canRead() }
        } finally {
            if (isCurrent(session)) probeDbwAfterLoad(ParameterPage.FUNCTIONS)
        }
    }

    override fun <P> write(parameters: P, kind: ParameterWrite): Boolean where P : InputPacket, P : OutputPacket {
        require(kind != ParameterWrite.Operational)
        val snapshot = when (parameters) {
            is ChokeControlParPacket -> parameters.snapshotWithManualPosition(0)
            is GasDoseParamPacket -> parameters.snapshotWithManualPosition(0)
            else -> Snapshot(parameters)
        }
        val page = when (parameters) {
            is StarterParamPacket -> ParameterPage.STARTER
            is AnglesParamPacket -> ParameterPage.ANGLES
            is IdlingParamPacket -> ParameterPage.IDLING
            is TemperatureParamPacket -> ParameterPage.TEMPERATURE
            is CarburParamPacket -> ParameterPage.FUEL_CUTOFF
            is CkpsParamPacket -> ParameterPage.CKPS
            is AdcCorrectionsParamPacket -> ParameterPage.ADC_ERRORS
            is KnockParamPacket -> ParameterPage.KNOCK
            is LambdaParamPacket -> ParameterPage.LAMBDA_CONTROL
            is AccelerationParamPacket -> ParameterPage.ACCELERATION
            is LtftParamPacket -> ParameterPage.LTFT
            is FunSetParamPacket -> ParameterPage.FUNCTIONS
            is MiscellaneousParamPacket -> ParameterPage.MISCELLANEOUS
            is SecurityParamPacket -> ParameterPage.SECURITY
            is ChokeControlParPacket -> ParameterPage.CHOKE_CONTROL
            is GasDoseParamPacket -> ParameterPage.GAS_DOSE
            is DbwParamPacket -> ParameterPage.EL_THROTTLE
            is InjctrParPacket -> ParameterPage.FUEL_INJECTION
            is UniOutParamPacket -> ParameterPage.UNIVERSAL_OUTPUTS
            else -> return false
        }
        return sendPacket(snapshot, kind, page)
    }

    override fun sendCommand(snapshot: OutputPacket): Boolean = sendPacket(snapshot, ParameterWrite.Operational, null)

    internal class Snapshot(packet: OutputPacket) : OutputPacket {
        private val bytes = packet.pack().copyOf()
        override fun pack() = bytes.copyOf()
    }

    private fun sendPacket(packet: OutputPacket, kind: ParameterWrite, page: ParameterPage?): Boolean {
        val scope = scope ?: return false
        val result = if (canOperate()) sendPacketToEcu(packet) else null
        if (result == null) {
            eventHandler?.invoke(ParameterSessionEvent.WriteRejected(kind))
            return false
        }
        val session = writeSession
        val configuration = page != null
        val count = if (configuration) 1 else 0
        val state = saveState.value
        mutableSaveState.value = state.copy(
            pendingWrites = state.pendingWrites + 1,
            pendingConfiguration = state.pendingConfiguration + count,
        )
        scope.launch {
            val outcome = result.await()
            if (session != writeSession) return@launch
            val written = outcome == WriteOutcome.Written
            if (configuration && written) configurationRevision++
            val current = saveState.value
            mutableSaveState.value = current.copy(
                pendingWrites = current.pendingWrites - 1,
                pendingConfiguration = current.pendingConfiguration - count,
                changed = current.changed || (configuration && written),
                failedPages = when {
                    page == null -> current.failedPages
                    written -> current.failedPages - page
                    else -> current.failedPages + page
                },
            )
            if (!written) eventHandler?.invoke(ParameterSessionEvent.WriteFailed)
        }
        writeRevision++
        loadedPages.removeAll { it != activePage }
        return true
    }

    override fun save() {
        val scope = scope ?: return
        if (!canOperate() || !saveState.value.canSave) return
        val session = sessionId
        val revision = configurationRevision
        mutableSaveState.value = saveState.value.copy(saving = true)
        val probe = dbwProbeJob
        probe?.cancel()
        saveJob = scope.launch {
            try {
                probe?.join()
                if (!isCurrent(session)) return@launch
                val result = if (!canOperate() || saveState.value.pendingWrites > 0) {
                    EepromSaveResult.NotStarted
                } else exchange.saveEeprom()
                if (!isCurrent(session)) return@launch
                val current = saveState.value
                val confirmed = result == EepromSaveResult.Confirmed
                mutableSaveState.value = current.copy(
                    saving = false,
                    changed = current.changed && (!confirmed || configurationRevision != revision),
                    unconfirmed = !confirmed,
                )
                val state = saveState.value
                val outcome = when {
                    !confirmed -> ParameterSessionEvent.SaveFinished.Unconfirmed
                    state.writeFailed -> ParameterSessionEvent.SaveFinished.WriteErrors
                    state.needsConfirmation -> ParameterSessionEvent.SaveFinished.NewChanges
                    else -> ParameterSessionEvent.SaveFinished.Confirmed
                }
                eventHandler?.invoke(outcome)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } finally {
                if (saveJob == coroutineContext[Job]) {
                    saveJob = null
                    if (isCurrent(session)) activePage?.let(::probeDbwAfterLoad)
                }
            }
        }
    }

    /** Ends a route-owned parameter view and emits a final UI invalidation. */
    override fun closePageSession(preserveWrites: Boolean) {
        paused = true
        sessionId++
        activePage = null
        readGate.deactivate()
        loadedPages.clear()
        mutableDbwSupport.value = null
        writeRevision++
        cancelPendingWork()
        if (!preserveWrites) resetWrites()
        eventHandler?.invoke(ParameterSessionEvent.Invalidated)
    }

    private fun onConnectionState(state: ConnectionState) {
        if (state == Connected) {
            val restored = !connected
            connected = true
            if (restored) activePage?.let { page ->
                readGate.activate(page)
                loadPage(page)
            }
        } else {
            sessionId++
            connected = false
            readGate.deactivate()
            loadedPages.clear()
            mutableDbwSupport.value = null
            writeRevision++
            cancelPendingWork()
            if (saveState.value.needsConfirmation) {
                eventHandler?.invoke(ParameterSessionEvent.ConnectionLost)
            }
            resetWrites()
            eventHandler?.invoke(ParameterSessionEvent.Invalidated)
        }
    }

    private fun resetWrites() {
        writeSession++
        mutableSaveState.value = ParameterSaveState()
    }

    private fun cancelPendingWork() {
        val state = saveState.value
        if (state.saving) mutableSaveState.value = state.copy(saving = false, unconfirmed = true)
        dbwProbeJob?.cancel()
        saveJob?.cancel()
        saveJob = null
        val jobsToCancel = readJobs.values.toList()
        readJobs.clear()
        jobsToCancel.forEach(Job::cancel)
    }

    private fun loadPage(page: ParameterPage) {
        if (page == ParameterPage.EL_THROTTLE && !isDbwSupported()) return
        if (page in loadedPages) {
            probeDbwAfterLoad(page)
            return
        }
        if (readJobs[page]?.isActive == true) return
        val scope = scope ?: return
        dbwProbeJob?.cancel()
        val session = sessionId
        eventHandler?.invoke(ParameterSessionEvent.PageLoading(page))
        var readRevision = writeRevision
        lateinit var job: Job
        job = scope.launch {
            try {
                val result = readGate.read(page, onStarted = { readRevision = writeRevision }) {
                    if (isCurrent(session) && isTransportConnected()) readPage(page) else null
                }.first()
                if (!isCurrent(session)) return@launch
                if (result == null) return@launch
                if (writeRevision == readRevision) loadedPages += page
                eventHandler?.invoke(ParameterSessionEvent.PageLoaded(page, result))
                probeDbwAfterLoad(page)
            } catch (_: TimeoutException) {
                if (isCurrent(session)) eventHandler?.invoke(ParameterSessionEvent.PageFailed(page))
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                if (isCurrent(session)) eventHandler?.invoke(ParameterSessionEvent.PageFailed(page))
            } finally {
                if (readJobs[page] === coroutineContext[Job]) readJobs.remove(page)
            }
        }
        readJobs[page] = job
    }

    private fun probeDbwAfterLoad(page: ParameterPage) {
        val scope = scope ?: return
        if (page !in loadedPages || !canOperate() || !readGate.isActive(page) || firmware.value?.isSecu3T != false ||
            mutableDbwSupport.value != null || dbwProbeJob?.isActive == true || saveJob?.isActive == true
        ) return
        val session = sessionId
        val probe = scope.launch(start = CoroutineStart.LAZY) {
            try {
                val confirmed = readGate.readOnce(page) {
                    if (!isCurrent(session) || !canOperate()) return@readOnce null
                    exchange.confirmsDbwSupport()
                }
                if (confirmed != null && isCurrent(session) && canOperate() && readGate.isActive(page)) {
                    mutableDbwSupport.value = confirmed
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                if (isCurrent(session) && canOperate() && readGate.isActive(page)) mutableDbwSupport.value = false
            } finally {
                if (dbwProbeJob === coroutineContext[Job]) dbwProbeJob = null
            }
        }
        dbwProbeJob = probe
        probe.start()
    }

    private suspend fun readPage(page: ParameterPage): ParameterReadResult? {
        return when (page) {
            ParameterPage.STARTER -> packet(Task.Secu3ReadStarterParam, StarterParamPacket::class.java)
            ParameterPage.ANGLES -> packet(Task.Secu3ReadAnglesParam, AnglesParamPacket::class.java)
            ParameterPage.IDLING -> packet(Task.Secu3ReadIdlingParam, IdlingParamPacket::class.java)
            ParameterPage.TEMPERATURE -> packet(Task.Secu3ReadTemperatureParam, TemperatureParamPacket::class.java)
            ParameterPage.FUEL_CUTOFF -> packet(Task.Secu3ReadCarburParam, CarburParamPacket::class.java)
            ParameterPage.CKPS -> packet(Task.Secu3ReadCkpsParam, CkpsParamPacket::class.java)
            ParameterPage.ADC_ERRORS -> packet(Task.Secu3ReadAdcErrorsCorrectionsParam, AdcCorrectionsParamPacket::class.java)
            ParameterPage.KNOCK -> packet(Task.Secu3ReadKnockParam, KnockParamPacket::class.java)
            ParameterPage.LAMBDA_CONTROL -> {
                val info = firmware.value ?: return null
                if (!info.isFuelInjectEnabled && !info.isCarbAfrEnabled && !info.isGdControlEnabled) null
                else packet(Task.Secu3ReadLambdaParam, LambdaParamPacket::class.java)
            }
            ParameterPage.ACCELERATION -> {
                val info = firmware.value ?: return null
                if (!info.isFuelInjectEnabled && !info.isGdControlEnabled) null
                else packet(Task.Secu3ReadAccelerationParam, AccelerationParamPacket::class.java)
            }
            ParameterPage.LTFT -> packet(Task.Secu3ReadLtftParam, LtftParamPacket::class.java)
            ParameterPage.FUNCTIONS -> ParameterReadResult.Functions(exchange.readFunctions())
            ParameterPage.MISCELLANEOUS -> packet(Task.Secu3ReadMiscellaneousParam, MiscellaneousParamPacket::class.java)
            ParameterPage.SECURITY -> packet(Task.Secu3ReadSecurityParam, SecurityParamPacket::class.java)
            ParameterPage.CHOKE_CONTROL -> packet(Task.Secu3ReadChokeControlParam, ChokeControlParPacket::class.java)
            ParameterPage.GAS_DOSE -> {
                if (firmware.value?.isGdControlEnabled != true) null
                else packet(Task.Secu3ReadGasDoseParam, GasDoseParamPacket::class.java)
            }
            ParameterPage.EL_THROTTLE -> if (isDbwSupported()) packet(Task.Secu3ReadDbwParam, DbwParamPacket::class.java) else null
            ParameterPage.FUEL_INJECTION -> {
                if (firmware.value?.isFuelInjectEnabled != true) null
                else packet(Task.Secu3ReadFuelInjectionParam, InjctrParPacket::class.java)
            }
            ParameterPage.UNIVERSAL_OUTPUTS -> packet(Task.Secu3ReadUniversalOutputsParam, UniOutParamPacket::class.java)
        }
    }

    private suspend fun <T : InputPacket> packet(task: Task, type: Class<T>): ParameterReadResult =
        ParameterReadResult.Packet(exchange.readPacket(task, type))

    private fun canOperate(): Boolean = !paused && connected && isTransportConnected()

    private fun isCurrent(session: Int): Boolean = connected && sessionId == session
}
