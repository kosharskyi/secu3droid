package org.secu3.android.connection

import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.first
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

    @Test fun replacedAttemptCannotConfirmItsSuccessor() = runBlocking {
        val connection = TestConnection()
        try {
            val first = connection.start()
            val second = connection.start()
            assertTrue(first != second)
            assertTrue(connection.isConnected)
            assertFalse(connection.isReady)
            connection.receivePacket(first, firmware())
            assertFalse(connection.isReady)
            connection.receivePacket(second, firmware())
            assertTrue(connection.isReady)
            assertEquals(second, connection.readyAttemptId)
            connection.stopConnection()
            assertFalse(connection.isReady)
            assertEquals(Disconnected, connection.currentConnectionState)
        } finally { connection.shutdown() }
    }

    @Test fun subscribedRequestCannotAcceptReplyFromReplacementAttempt() = runBlocking {
        val connection = TestConnection()
        val subscribed = CompletableDeferred<Unit>()
        try {
            connection.start()
            val reply = async(start = CoroutineStart.UNDISPATCHED) {
                withTimeoutOrNull(200) { connection.receivedPacketFlow { subscribed.complete(Unit) }.first() }
            }
            subscribed.await()
            val replacement = connection.start()
            connection.receivePacket(replacement, firmware())
            assertNull(reply.await())
        } finally { connection.stopConnection(); connection.shutdown() }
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
            val attempt = connection.start()
            connection.enqueue(attempt, firmware("first"))
            assertEquals("first", withTimeout(2_000) { delivered.receive() })
            connection.enqueue(attempt, firmware("second"))
            connection.enqueue(attempt, firmware("third"))
            connection.enqueue(attempt, firmware("fourth"))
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

    @Test fun retryInTheSameRunSkipsQueuedFramesFromItsPredecessor() = runBlocking {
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
            val first = connection.start()
            connection.enqueue(first, firmware("first"))
            assertEquals("first", withTimeout(2_000) { delivered.receive() })
            connection.enqueue(first, firmware("stale"))
            val replacement = connection.retry()
            connection.enqueue(replacement, firmware("fresh"))
            release.complete(Unit)
            assertEquals("fresh", withTimeout(2_000) { delivered.receive() })
            assertEquals(replacement, connection.readyAttemptId)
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
        suspend fun start(): Long {
            val started = CompletableDeferred<Long>()
            launchConnection { job ->
                val attempt = beginAttempt(job)!!
                check(installEndpoint(Unit))
                started.complete(attempt)
                awaitCancellation()
            }
            return withTimeout(2_000) { started.await() }
        }
        fun enqueue(attempt: Long, packet: RawPacket) = enqueuePacket(attempt, packet)
        fun retry(): Long {
            val owner = checkNotNull(connectionJob)
            publishState(owner, Reconnecting)
            return checkNotNull(beginAttempt(owner))
        }
        fun shutdown() { scope.cancel(); backgroundScope.cancel() }
        override fun onFirmwarePacket(job: Job, attempt: Long) = markConnected(job, attempt)
        override fun isEndpointOpen(endpoint: Unit) = true
        override fun writeEndpoint(endpoint: Unit, bytes: ByteArray) = Unit
        override fun closeEndpoint(endpoint: Unit) = Unit
    }
    private fun firmware(tag: String = "SECU-3 test firmware") = RawPacket(
        intArrayOf('@'.code, 'y'.code) + tag.padEnd(52).map { it.code }.toIntArray() +
            intArrayOf(0, 0, 0, 0, 0x10, 0, 0),
    )
}
