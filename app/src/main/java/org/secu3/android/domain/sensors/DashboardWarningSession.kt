package org.secu3.android.domain.sensors

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.buffer
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.secu3.android.connection.Connected
import org.secu3.android.connection.ConnectionState
import org.secu3.android.connection.Secu3ConnectionManager
import org.secu3.android.domain.errors.ErrorsSession
import org.secu3.android.models.packets.base.InputPacket
import org.secu3.android.models.packets.input.SensorsPacket
import org.secu3.android.utils.prefs.UserPrefs
import javax.inject.Inject

data class DashboardWarnings(
    val activeErrorMask: Int = 0,
    val lowOilPressure: Boolean = false,
    val immobilizerLocked: Boolean = false,
) {
    fun errorActive(bit: Int): Boolean? =
        if (bit in 0 until ErrorsSession.ERROR_COUNT) activeErrorMask and (1 shl bit) != 0 else null
}

class DashboardWarningSession internal constructor(
    private val connectionStates: Flow<ConnectionState>,
    private val errorHoldMillis: Flow<Int>,
    private val packets: (() -> Unit) -> Flow<InputPacket>,
) {
    @Inject
    constructor(manager: Secu3ConnectionManager, prefs: UserPrefs) : this(
        manager.connectionStateFlow,
        prefs.observeSettings { }.map { it.dashboardErrorHoldMillis },
        manager::receivedPacketFlow,
    )

    @OptIn(ExperimentalCoroutinesApi::class)
    fun observe(onSubscribed: () -> Unit): Flow<DashboardWarnings> =
        connectionStates.flatMapLatest { state ->
            if (state == Connected) observeConnected(onSubscribed) else flowOf(DashboardWarnings())
        }.buffer(0)

    private fun observeConnected(onSubscribed: () -> Unit): Flow<DashboardWarnings> = channelFlow {
        val warnings = MutableStateFlow(DashboardWarnings())
        launch { warnings.collect { send(it) } }

        // A slow or retrying settings read must not block sensor mode or the oil lamp.
        val hold = errorHoldMillis.stateIn(this, SharingStarted.Eagerly, UserPrefs.DEFAULT_DASHBOARD_ERROR_HOLD_MILLIS)
        var oilExpiry: Job? = null
        val expiry = arrayOfNulls<Job>(ErrorsSession.ERROR_COUNT)
        packets(onSubscribed).filterIsInstance<SensorsPacket>().collect { packet ->
            val reported = packet.ecuErrors and ((1 shl ErrorsSession.ERROR_COUNT) - 1)
            val duration = hold.value.toLong()
            val oil = reported and (1 shl 20) != 0
            if (oil) {
                oilExpiry?.cancelAndJoin()
                oilExpiry = launch {
                    delay(ErrorsSession.HOLD_DURATION_MILLIS)
                    warnings.update { it.copy(lowOilPressure = false) }
                }
            }
            for (bit in expiry.indices) {
                val mask = 1 shl bit
                if (reported and mask == 0) continue
                expiry[bit]?.cancelAndJoin()
                expiry[bit] = launch {
                    delay(duration)
                    warnings.update { it.copy(activeErrorMask = it.activeErrorMask and mask.inv()) }
                }
            }
            warnings.update {
                DashboardWarnings(
                    activeErrorMask = it.activeErrorMask or reported,
                    lowOilPressure = oil || it.lowOilPressure,
                    immobilizerLocked = packet.sys_locked != 0,
                )
            }
        }
    }.buffer(Channel.CONFLATED).flowOn(Dispatchers.Default)
}
