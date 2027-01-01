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
package org.secu3.android.domain.dashboard

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.secu3.android.connection.BluetoothLiveness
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

    @Test fun watchdogReopensBeforeSensorsResumeWithoutSplittingCountersOrElapsedTime() = runBlocking {
        val initial = BluetoothLiveness(10, lastFrameAt = 99)
        val link = MutableStateFlow<BluetoothLiveness?>(initial)
        val automatic = AutomaticTripSession(timeoutMillis = 50, bluetooth = link)
        withTimeout(2_000) {
            automatic.monitor(flow {
                emit(sample(100, 12f, 1f))
                link.subscriptionCount.first { it > 0 } // The ordinary trip deadline passed.
                link.value = initial.copy(retrying = true)
                emit(DashboardTelemetry(connection = Reconnecting))
                val reopened = BluetoothLiveness(7_000, connectedSince = 10)
                link.value = reopened
                emit(DashboardTelemetry(connection = Connected))
                yield()
                assertNull(automatic.summary.value)
                assertEquals(100L, automatic.startedAt.value)
                link.value = reopened.copy(lastFrameAt = 7_010) // Firmware before sensors.
                yield()
                assertNull(automatic.summary.value)
                emit(sample(8_100, 14f, 1.5f, rpm = 0))
                link.value = null
            })
        }
        val summary = requireNotNull(automatic.summary.value)
        assertEquals(8_000L, summary.durationMillis)
        assertEquals(2f, summary.trip.distance)
        assertEquals(.5f, summary.trip.fuel)
    }

    @Test fun failedWatchdogOpenAndPhysicalReplacementReleasePendingTrip() = runBlocking {
        val initial = BluetoothLiveness(10, lastFrameAt = 100)
        for (loss in listOf(null, BluetoothLiveness(7_000))) {
            val link = MutableStateFlow<BluetoothLiveness?>(initial)
            val automatic = AutomaticTripSession(timeoutMillis = 10, bluetooth = link)
            withTimeout(2_000) {
                automatic.monitor(flow {
                    emit(sample(100, 12f, 1f))
                    link.subscriptionCount.first { it > 0 }
                    link.value = initial.copy(retrying = true)
                    yield()
                    assertNull(automatic.summary.value)
                    link.value = loss
                })
            }
            assertEquals(0L, automatic.summary.value?.durationMillis)
        }
    }

    @Test fun firstFrameAfterSensorDeadlineCanItselfBeTheNextSensorSample() = runBlocking {
        val link = MutableStateFlow<BluetoothLiveness?>(BluetoothLiveness(10, lastFrameAt = 100))
        val automatic = AutomaticTripSession(timeoutMillis = 10, bluetooth = link)
        withTimeout(2_000) {
            automatic.monitor(flow {
                emit(sample(100, 12f, 1f))
                link.subscriptionCount.first { it > 0 }
                link.value = BluetoothLiveness(10, lastFrameAt = 5_200)
                delay(TripComputer.SAMPLE_INTERVAL_MS)
                assertNull(automatic.summary.value)
                emit(sample(5_300, 14f, 1.5f))
                link.value = null
            })
        }
        assertEquals(5_200L, automatic.summary.value?.durationMillis)
    }

    @Test fun firmwareThenSilenceOnFirstReopenPreservesTripUntilSecondReopen() = runBlocking {
        val initial = BluetoothLiveness(10, lastFrameAt = 100)
        val link = MutableStateFlow<BluetoothLiveness?>(initial)
        val automatic = AutomaticTripSession(timeoutMillis = 10, bluetooth = link)
        withTimeout(2_000) {
            automatic.monitor(flow {
                emit(sample(100, 12f, 1f))
                link.subscriptionCount.first { it > 0 }
                val first = BluetoothLiveness(7_000, connectedSince = 10, lastFrameAt = 7_010)
                link.value = first
                delay(3 * TripComputer.SAMPLE_INTERVAL_MS)
                assertNull(automatic.summary.value)
                link.value = first.copy(retrying = true)
                yield()
                link.value = BluetoothLiveness(14_000, connectedSince = 10, lastFrameAt = 14_010)
                delay(50)
                assertEquals(100L, automatic.startedAt.value)
                emit(sample(14_100, 14f, 1.5f))
                link.value = null
            })
        }
        assertEquals(14_000L, automatic.summary.value?.durationMillis)
    }

    @Test fun nonSensorTrafficCannotHoldTheTripOpenEvenAfterRecovery() = runBlocking {
        for (openedAt in listOf(10L, 7_000L)) {
            val initial = BluetoothLiveness(openedAt, connectedSince = 10, lastFrameAt = openedAt + 1)
            val link = MutableStateFlow(initial)
            val automatic = AutomaticTripSession(timeoutMillis = 50, bluetooth = link)
            withTimeout(2_000) {
                automatic.monitor(flow {
                    emit(sample(100, 12f, 1f))
                    link.subscriptionCount.first { it > 0 }
                    for (offset in 10L..200L step 10) {
                        link.value = initial.copy(lastFrameAt = openedAt + offset)
                        yield()
                    }
                })
            }
            assertEquals(0L, automatic.summary.value?.durationMillis)
        }
    }

    @Test fun tripBoundariesRemainAvailableWithSummariesDisabled() = runBlocking {
        session.monitor(flow {
            emit(sample(1, 1f, 1f, rpm = 0))
            kotlinx.coroutines.yield()
            assertNull(session.startedAt.value)
            emit(sample(10, 1f, 1f))
            kotlinx.coroutines.yield()
            assertEquals(10L, session.startedAt.value)
            emit(DashboardTelemetry(connection = Disconnected))
            assertEquals(10L, session.startedAt.value)
        }, showSummary = false)
        assertNull(session.startedAt.value)
        assertNull(session.summary.value)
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
