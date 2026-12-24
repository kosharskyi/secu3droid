package org.secu3.android.domain.dashboard

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.secu3.android.connection.Connected
import org.secu3.android.connection.Disconnected
import org.secu3.android.connection.Reconnecting
import org.secu3.android.connection.UsbReconnectingAwaitingEcu
import org.secu3.android.models.packets.input.FirmwareInfoPacket
import org.secu3.android.models.packets.input.SensorsPacket

class AutomaticTripSessionTest {
    private val session = AutomaticTripSession(timeoutMillis = 50)
    private fun sample(time: Long, km: Float, litres: Float, rpm: Int = 800): DashboardTelemetry {
        val packet = SensorsPacket(rpm = rpm, distance = km, cons_fuel = litres)
        return DashboardTelemetry(packet, Connected, sampledAtMillis = time, trip = TripState().at(packet, null))
    }

    @Test fun ignitionAndInitialConnectionFailureAreNotTrips() = runBlocking {
        session.monitor(flowOf(DashboardTelemetry(), sample(1, 2f, 3f, rpm = 0), DashboardTelemetry(connection = Disconnected)))
        assertNull(session.summary.value)
    }

    @Test fun shortBluetoothLossAndManualResetDoNotSplitTheTrip() = runBlocking {
        val last = sample(3_601_000, 130f, 23f, rpm = 0)
        session.monitor(flowOf(
            sample(0, 50f, 5f, rpm = 0),
            sample(1000, 70f, 20f),
            DashboardTelemetry(connection = Reconnecting),
            last.copy(trip = last.trip.copy(startKm = 120f, startLitres = 22f, correction = 1.1f)),
            last.copy(trip = TripState()), // manual readings expire after two seconds
            DashboardTelemetry(connection = Disconnected),
            DashboardTelemetry(connection = UsbReconnectingAwaitingEcu),
        ))
        val result = requireNotNull(session.summary.value)
        assertEquals(3_600_000L, result.durationMillis)
        assertEquals(60f, result.averageSpeed)
        assertEquals(60f, result.trip.distance)
        assertEquals(3.3f, result.trip.fuel!!, .001f)
        assertEquals(5.5f, result.trip.average!!, .001f)
    }

    @Test fun silentSocketCompletesOnceAndNewPacketsDismissEvenAtZeroRpm() = runBlocking {
        session.monitor(flowOf(sample(1, 99999f, 9999f), sample(2001, 2f, 1f)))
        val result = requireNotNull(session.summary.value)
        assertEquals(3f, result.trip.distance)
        assertEquals(2f, result.trip.fuel)
        session.monitor(flowOf(DashboardTelemetry(connection = Reconnecting)))
        assertEquals(result, session.summary.value)
        session.monitor(flowOf(sample(8000, 2f, 1f, rpm = 0)))
        assertNull(session.summary.value)
        session.monitor(flowOf(sample(9000, 2f, 1f)))
        val next = requireNotNull(session.summary.value)
        assertEquals(0f, next.trip.distance)
        assertNull(next.averageSpeed)
        assertNull(next.trip.average)
        session.dismiss()
        session.monitor(flowOf(DashboardTelemetry(connection = Disconnected)))
        assertNull(session.summary.value)
    }

    @Test fun timeOutsideLiveMonitoringDoesNotEndAnUninterruptedTrip() = runBlocking {
        try {
            session.monitor(flow {
                emit(sample(1, 20f, 2f))
                throw CancellationException("Dashboard hidden")
            })
        } catch (_: CancellationException) {
            // Returning from the editor starts a new collection on the same session.
        }
        session.monitor(flowOf(sample(60_001, 21f, 3f)))
        val result = requireNotNull(session.summary.value)
        assertEquals(60_000L, result.durationMillis)
        assertEquals(1f, result.trip.distance)
    }

    @Test fun stationaryTripWithNoInjectionHasNoConsumption() = runBlocking {
        val last = sample(1001, 30f, 0f).copy(firmware = FirmwareInfoPacket())
        session.monitor(flowOf(sample(1, 30f, 0f), last, DashboardTelemetry(connection = Reconnecting)))
        val result = requireNotNull(session.summary.value)
        assertEquals(0f, result.averageSpeed)
        assertNull(result.trip.fuel)
        assertNull(result.trip.average)
        session.clear()
        assertNull(session.summary.value)
    }
}
