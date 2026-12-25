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
package org.secu3.android.connection

import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import org.junit.Assert.*
import org.junit.Test
import org.secu3.android.models.RawPacket
import org.secu3.android.models.packets.input.FirmwareInfoPacket

class ConnectionLifecycleTest {
    @Test fun pendingStateQueueRetainsFastTransitionsWithinOneRun() = runBlocking {
        val connection = TestConnection()
        try {
            connection.publishStates(Connected, Reconnecting, Connected)
            val events = mutableListOf<ConnectionEvent>()
            connection.consumePendingEvents(events::add)

            assertEquals(listOf(Connecting, Connected, Reconnecting, Connected), events.map { it.state })
            assertTrue(events.all { it.end == null })
        } finally { connection.stopConnection(); connection.shutdown() }
    }

    @Test fun replacementDiscardsUndeliveredStatusesFromThePreviousRun() = runBlocking {
        val connection = TestConnection()
        try {
            connection.publishStates(Connected, Reconnecting)
            connection.start()
            val events = mutableListOf<ConnectionEvent>()
            connection.consumePendingEvents(events::add)

            assertEquals(listOf(Connecting), events.map { it.state })
            assertTrue(events.all { it.end == null })
        } finally { connection.stopConnection(); connection.shutdown() }
    }

    @Test fun firmwareConfirmsConnectionUntilStop() = runBlocking {
        val connection = TestConnection()
        try {
            connection.start()
            assertTrue(connection.isConnected)
            assertFalse(connection.isReady)
            connection.confirmFirmware(firmware())
            assertTrue(connection.isReady)
            connection.stopConnection()
            assertFalse(connection.isReady)
            assertEquals(Disconnected, connection.currentConnectionState)
        } finally { connection.shutdown() }
    }

    @Test fun queuedFramesKeepTheirOrderWhileSubscriberIsSlow() = runBlocking {
        val connection = TestConnection()
        val delivered = Channel<String>(Channel.UNLIMITED)
        val release = CompletableDeferred<Unit>()
        val collector = launch(start = CoroutineStart.UNDISPATCHED) {
            connection.receivedPacketFlow.collect { packet ->
                val tag = (packet as FirmwareInfoPacket).tag.trimEnd()
                delivered.send(tag)
                if (tag == "first") release.await()
            }
        }
        try {
            connection.start()
            connection.enqueue(firmware("first"))
            assertEquals("first", withTimeout(2_000) { delivered.receive() })
            connection.enqueue(firmware("second"))
            connection.enqueue(firmware("third"))
            connection.enqueue(firmware("fourth"))
            release.complete(Unit)
            assertEquals(listOf("second", "third", "fourth"), withTimeout(2_000) {
                List(3) { delivered.receive() }
            })
        } finally {
            collector.cancel()
            connection.stopConnection()
            connection.shutdown()
        }
    }

    private class TestConnection : Connection<Unit>() {
        suspend fun publishStates(vararg states: ConnectionState) {
            val published = CompletableDeferred<Unit>()
            launchConnection { job ->
                states.forEach { publishState(job, it) }
                published.complete(Unit)
                awaitCancellation()
            }
            withTimeout(2_000) { published.await() }
        }
        suspend fun start() {
            val started = CompletableDeferred<Unit>()
            launchConnection {
                check(installEndpoint(Unit))
                started.complete(Unit)
                awaitCancellation()
            }
            withTimeout(2_000) { started.await() }
        }
        fun enqueue(packet: RawPacket) = enqueuePacket(packet)
        suspend fun confirmFirmware(packet: RawPacket) = receivePacket(checkNotNull(connectionJob), packet)
        fun shutdown() { scope.cancel(); backgroundScope.cancel() }
        override fun onFirmwarePacket(job: Job) = publishState(job, Connected)
        override fun isEndpointOpen(endpoint: Unit) = true
        override fun writeEndpoint(endpoint: Unit, bytes: ByteArray) = Unit
        override fun closeEndpoint(endpoint: Unit) = Unit
    }
    private fun firmware(tag: String = "SECU-3 test firmware") = RawPacket(
        intArrayOf('@'.code, 'y'.code) + tag.padEnd(52).map { it.code }.toIntArray() +
            intArrayOf(0, 0, 0, 0, 0x10, 0, 0),
    )
}
