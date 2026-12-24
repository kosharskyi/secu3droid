package org.secu3.android.domain.sensors

import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.secu3.android.connection.Connected
import org.secu3.android.connection.ConnectionState
import org.secu3.android.connection.Disconnected
import org.secu3.android.models.packets.base.InputPacket
import org.secu3.android.models.packets.input.SensorsPacket

class DashboardWarningSessionTest {
    @Test
    fun capturesErrorFromTheFirstPacketAfterSubscription() = runBlocking {
        val connections = MutableStateFlow<ConnectionState>(Connected)
        var requested = false
        val session = DashboardWarningSession(connections) { onSubscribed ->
            flow<InputPacket> {
                onSubscribed()
                if (requested) emit(SensorsPacket(ecuErrors = 1 shl 20))
            }
        }

        val firstWarning = withTimeout(2_000) {
            session.observe { requested = true }.first { it.errorActive(20) == true }
        }
        assertEquals(DashboardWarnings(activeErrorMask = 1 shl 20), firstWarning)
    }

    @Test
    fun holdsOneOilPressureErrorEvenWhenTheNextPacketClearsIt() = runBlocking {
        val connections = MutableStateFlow<ConnectionState>(Connected)
        val packets = MutableSharedFlow<InputPacket>()
        val session = DashboardWarningSession(connections) { packets }
        val warnings = Channel<DashboardWarnings>(Channel.UNLIMITED)
        val collector = launch { session.observe {}.collect(warnings::send) }

        try {
            assertEquals(DashboardWarnings(), warnings.next())
            withTimeout(2_000) { packets.subscriptionCount.first { it == 1 } }

            packets.emit(SensorsPacket(sensorsFlags = 1 shl 10, ecuErrors = Int.MIN_VALUE, ops = 0f))
            assertEquals(DashboardWarnings(immobilizerLocked = true), warnings.next())

            packets.emit(SensorsPacket(sensorsFlags = 1 shl 10, ecuErrors = 1 shl 20))
            packets.emit(SensorsPacket())
            assertEquals(DashboardWarnings(activeErrorMask = 1 shl 20), warnings.next { !it.immobilizerLocked })
            assertEquals(DashboardWarnings(), warnings.next())
        } finally {
            collector.cancel()
        }
    }

    @Test
    fun reconnectClearsBothWarningsAndRequiresFreshPackets() = runBlocking {
        val connections = MutableStateFlow<ConnectionState>(Connected)
        val packets = MutableSharedFlow<InputPacket>()
        val session = DashboardWarningSession(connections) { packets }
        val warnings = Channel<DashboardWarnings>(Channel.UNLIMITED)
        val collector = launch { session.observe {}.collect(warnings::send) }

        try {
            assertEquals(DashboardWarnings(), warnings.next())
            withTimeout(2_000) { packets.subscriptionCount.first { it == 1 } }
            val fault = SensorsPacket(sensorsFlags = 1 shl 10, ecuErrors = 1 shl 20)
            val active = DashboardWarnings(activeErrorMask = 1 shl 20, immobilizerLocked = true)
            packets.emit(fault)
            assertEquals(active, warnings.next())

            connections.value = Disconnected
            assertEquals(DashboardWarnings(), warnings.next())
            withTimeout(2_000) { packets.subscriptionCount.first { it == 0 } }
            packets.emit(fault)
            connections.value = Connected
            assertEquals(DashboardWarnings(), warnings.next())

            withTimeout(2_000) { packets.subscriptionCount.first { it == 1 } }
            packets.emit(fault)
            assertEquals(active, warnings.next())
        } finally {
            collector.cancel()
        }
    }

    private suspend fun Channel<DashboardWarnings>.next(
        accept: (DashboardWarnings) -> Boolean = { true },
    ): DashboardWarnings = withTimeout(2_000) {
        var warning = receive()
        while (!accept(warning)) warning = receive()
        warning
    }

    @Test
    fun refreshesOnlyTheRepeatedBitAndExpiresWithoutFurtherPackets() = runBlocking {
        val packets = MutableSharedFlow<InputPacket>()
        val session = DashboardWarningSession(MutableStateFlow(Connected)) { packets }
        val warnings = Channel<DashboardWarnings>(Channel.UNLIMITED)
        val collector = launch { session.observe {}.collect(warnings::send) }
        try {
            assertEquals(DashboardWarnings(), warnings.next())
            withTimeout(2_000) { packets.subscriptionCount.first { it == 1 } }
            val first = 1 shl 11
            val both = first or (1 shl 25)
            packets.emit(SensorsPacket(ecuErrors = both or Int.MIN_VALUE))
            assertEquals(both, warnings.next().activeErrorMask)
            delay(250)
            packets.emit(SensorsPacket(ecuErrors = first))
            packets.emit(SensorsPacket())
            delay(150)
            assertTrue(warnings.tryReceive().isFailure)
            assertEquals(first, warnings.next().activeErrorMask)
            assertEquals(0, warnings.next().activeErrorMask)
        } finally {
            collector.cancel()
        }
    }
}
