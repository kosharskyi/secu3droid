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

import kotlinx.coroutines.CompletableDeferred
import org.secu3.android.connection.WriteOutcome
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.onSubscription
import kotlinx.coroutines.flow.onCompletion
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.After
import org.junit.Test
import org.secu3.android.connection.Connected
import org.secu3.android.connection.Disconnected
import org.secu3.android.connection.ConnectionState
import org.secu3.android.domain.ecu.EcuExchange
import org.secu3.android.models.packets.base.InputPacket
import org.secu3.android.models.packets.base.OutputPacket
import org.secu3.android.models.packets.input.FirmwareInfoPacket
import org.secu3.android.models.packets.out.OpCompNc
import org.secu3.android.models.packets.out.params.AnglesParamPacket
import org.secu3.android.models.packets.out.params.DbwParamPacket
import org.secu3.android.models.packets.out.params.StarterParamPacket
import org.secu3.android.models.packets.out.params.ChokeControlParPacket
import org.secu3.android.models.packets.out.params.GasDoseParamPacket
import org.junit.Assert.assertArrayEquals
import org.secu3.android.utils.Task

class ParameterSessionTest {
    private val activeHarnesses = mutableListOf<SessionHarness>()

    @After
    fun cleanup() {
        activeHarnesses.forEach(SessionHarness::close)
        activeHarnesses.clear()
    }

    @Test
    fun successfulPagesAreCachedAndWritesInvalidateOnlyOtherPages() = runBlocking {
        val harness = newHarness()
        harness.start()
        yield()
        harness.session.activatePage(ParameterPage.STARTER)
        harness.awaitLoaded(ParameterPage.STARTER)
        harness.session.deactivatePage()

        harness.session.activatePage(ParameterPage.ANGLES)
        harness.awaitLoaded(ParameterPage.ANGLES)
        harness.session.deactivatePage()

        harness.session.activatePage(ParameterPage.STARTER)
        yield()
        assertEquals(1, harness.count(Task.Secu3ReadStarterParam))
        harness.session.write(StarterParamPacket())
        harness.session.deactivatePage()

        harness.session.activatePage(ParameterPage.STARTER)
        yield()
        assertEquals("The active page remains cached after a write", 1, harness.count(Task.Secu3ReadStarterParam))
        harness.session.deactivatePage()
        harness.session.activatePage(ParameterPage.ANGLES)
        harness.awaitLoaded(ParameterPage.ANGLES, expectedCount = 2)
        assertEquals(2, harness.count(Task.Secu3ReadAnglesParam))

        harness.session.refreshPage(ParameterPage.ANGLES)
        harness.awaitLoaded(ParameterPage.ANGLES, expectedCount = 3)
        assertEquals(3, harness.count(Task.Secu3ReadAnglesParam))
    }

    @Test
    fun pauseRejectsLateReplyAndResumeStartsFreshRead() = runBlocking {
        val harness = newHarness(replyImmediately = false)
        harness.start()
        yield()
        harness.session.activatePage(ParameterPage.STARTER)
        harness.awaitRequest(Task.Secu3ReadStarterParam)
        harness.session.pause()
        yield()
        harness.packets.emit(StarterParamPacket(starterOff = 77))
        harness.repliesEnabled = true
        harness.session.activatePage(ParameterPage.STARTER)
        harness.awaitRequest(Task.Secu3ReadStarterParam, expectedCount = 2)
        harness.awaitLoaded(ParameterPage.STARTER)

        assertEquals(2, harness.count(Task.Secu3ReadStarterParam))
        assertEquals(1, harness.events.filterIsInstance<ParameterSessionEvent.PageLoaded>().count { it.page == ParameterPage.STARTER })
        assertTrue(harness.requests.contains(Task.Secu3ReadSensors))
    }

    @Test
    fun connectionLossInvalidatesAndBlocksOperationsUntilConnectedEvent() = runBlocking {
        val harness = newHarness()
        harness.start()
        yield()
        harness.session.activatePage(ParameterPage.STARTER)
        harness.awaitLoaded(ParameterPage.STARTER)
        val commandCount = harness.requests.size
        harness.transportConnected = false
        assertFalse(harness.session.write(StarterParamPacket()))
        harness.session.activatePage(ParameterPage.ANGLES)
        yield()
        assertEquals(commandCount, harness.requests.size)

        harness.connectionStates.emit(Disconnected)
        harness.transportConnected = true
        harness.connectionStates.emit(Connected)
        harness.awaitLoaded(ParameterPage.STARTER, expectedCount = 2)
        assertEquals(2, harness.count(Task.Secu3ReadStarterParam))
    }

    @Test
    fun pendingSaveIsSingleFlightAndConnectionLossCancelsItsConfirmation() = runBlocking {
        val harness = newHarness(replyImmediately = false)
        harness.start()
        yield()
        harness.session.save()
        harness.awaitRequest(Task.Secu3OpComSaveEeprom)
        harness.session.save()
        yield()
        assertEquals(1, harness.count(Task.Secu3OpComSaveEeprom))
        assertTrue(harness.session.saveState.value.saving)

        harness.session.pause()
        yield()
        assertFalse(harness.events.any { it is ParameterSessionEvent.SaveFinished })
        harness.session.save()
        assertEquals("Save admission is closed while paused", 1, harness.count(Task.Secu3OpComSaveEeprom))
        harness.repliesEnabled = true
        harness.session.activatePage(ParameterPage.STARTER)
        harness.awaitLoaded(ParameterPage.STARTER)

        harness.session.save()
        harness.awaitRequest(Task.Secu3OpComSaveEeprom, expectedCount = 2)
        harness.connectionStates.emit(Disconnected)
        yield()
        harness.packets.emit(OpCompNc(opCode = 1))
        harness.connectionStates.emit(Connected)
        yield()
        assertFalse(harness.events.any { it is ParameterSessionEvent.SaveFinished })

        harness.session.save()
        harness.awaitRequest(Task.Secu3OpComSaveEeprom, expectedCount = 3)
        harness.packets.emit(OpCompNc(opCode = 1))
        withTimeout(1_000) {
            while (harness.events.filterIsInstance<ParameterSessionEvent.SaveFinished>().isEmpty()) yield()
        }
        assertEquals(ParameterSessionEvent.SaveFinished.Confirmed, harness.events.filterIsInstance<ParameterSessionEvent.SaveFinished>().single())
    }

    @Test
    fun nextPageCapturesWriteRevisionAfterPreviousReadCleanup() = runBlocking {
        val harness = newHarness(replyImmediately = false, holdReadCleanup = true)
        harness.start()
        yield()
        harness.session.activatePage(ParameterPage.STARTER)
        harness.awaitRequest(Task.Secu3ReadStarterParam)
        harness.session.activatePage(ParameterPage.ANGLES)
        withTimeout(1_000) { harness.cleanupStarted.await() }

        harness.session.write(StarterParamPacket())
        harness.releaseCleanup.complete(Unit)
        harness.awaitRequest(Task.Secu3ReadAnglesParam)
        harness.packets.emit(AnglesParamPacket(maxAngle = 9f))
        harness.awaitLoaded(ParameterPage.ANGLES)
        harness.session.deactivatePage()
        harness.session.activatePage(ParameterPage.ANGLES)
        yield()
        assertEquals("The read waited for cleanup and began after the write", 1, harness.count(Task.Secu3ReadAnglesParam))
    }

    @Test
    fun dbwProbeYieldsToPageReadsAndSaveAndRequiresFreshProofAfterReconnect() = runBlocking {
        val harness = newHarness().apply { firmware.value = FirmwareInfoPacket(options = 0) }
        harness.start()
        harness.session.activatePage(ParameterPage.STARTER)
        harness.awaitLoaded(ParameterPage.STARTER)
        harness.awaitRequest(Task.Secu3ReadDbwParam)
        assertFalse(harness.session.isDbwSupported())

        harness.session.activatePage(ParameterPage.ANGLES)
        harness.awaitLoaded(ParameterPage.ANGLES)
        harness.awaitRequest(Task.Secu3ReadDbwParam, 2)
        val firstProbe = harness.requests.indexOf(Task.Secu3ReadDbwParam)
        assertEquals(
            listOf(Task.Secu3ReadSensors, Task.Secu3ReadAnglesParam),
            harness.requests.subList(firstProbe + 1, firstProbe + 3),
        )

        val probeBeforeSave = harness.requests.lastIndexOf(Task.Secu3ReadDbwParam)
        harness.session.save()
        harness.awaitRequest(Task.Secu3OpComSaveEeprom)
        assertEquals(
            listOf(Task.Secu3ReadSensors, Task.Secu3OpComSaveEeprom),
            harness.requests.subList(probeBeforeSave + 1, probeBeforeSave + 3),
        )
        harness.packets.emit(OpCompNc(opCode = 1))
        harness.awaitRequest(Task.Secu3ReadDbwParam, 3)
        harness.packets.emit(DbwParamPacket())
        withTimeout(1_000) { harness.session.dbwSupport.first { it == true } }
        assertTrue(harness.session.isDbwSupported())

        harness.transportConnected = false
        harness.connectionStates.emit(Disconnected)
        withTimeout(1_000) { harness.session.dbwSupport.first { it == null } }
        assertFalse(harness.session.isDbwSupported())
        harness.transportConnected = true
        harness.connectionStates.emit(Connected)
        harness.awaitLoaded(ParameterPage.ANGLES, 2)
        harness.awaitRequest(Task.Secu3ReadDbwParam, 4)
        assertFalse(harness.session.isDbwSupported())
        harness.packets.emit(DbwParamPacket())
        withTimeout(1_000) { harness.session.dbwSupport.first { it == true } }
        assertTrue(harness.session.isDbwSupported())
    }

    @Test
    fun dbwProbeTimesOutOnceAndLeavesOtherPagesUsable() = runBlocking {
        val harness = newHarness().apply { firmware.value = FirmwareInfoPacket(options = 0) }
        harness.start()
        harness.session.activatePage(ParameterPage.STARTER)
        harness.awaitLoaded(ParameterPage.STARTER)
        harness.awaitRequest(Task.Secu3ReadDbwParam)
        withTimeout(2_000) { harness.session.dbwSupport.first { it == false } }
        assertFalse(harness.session.isDbwSupported())
        assertEquals(Task.Secu3ReadSensors, harness.requests.last())
        harness.session.activatePage(ParameterPage.ANGLES)
        harness.awaitLoaded(ParameterPage.ANGLES)
        assertEquals(1, harness.count(Task.Secu3ReadDbwParam))
        assertFalse(harness.events.any { it is ParameterSessionEvent.PageFailed })
    }

    @Test
    fun secu3tNeverRequestsDbw() = runBlocking {
        val harness = newHarness().apply { firmware.value = FirmwareInfoPacket(options = 1 shl 17) }
        harness.start()
        harness.session.activatePage(ParameterPage.STARTER)
        harness.awaitLoaded(ParameterPage.STARTER)
        harness.session.activatePage(ParameterPage.EL_THROTTLE)
        yield()
        assertFalse(harness.session.isDbwSupported())
        assertEquals(0, harness.count(Task.Secu3ReadDbwParam))
    }

    @Test
    fun confirmedDbwPageCanResumeAfterHostPause() = runBlocking {
        val harness = newHarness().apply { firmware.value = FirmwareInfoPacket(options = 0) }
        harness.start()
        harness.session.activatePage(ParameterPage.STARTER)
        harness.awaitRequest(Task.Secu3ReadDbwParam)
        harness.packets.emit(DbwParamPacket())
        withTimeout(1_000) { harness.session.dbwSupport.first { it == true } }
        harness.session.activatePage(ParameterPage.EL_THROTTLE)
        harness.awaitRequest(Task.Secu3ReadDbwParam, 2)
        harness.packets.emit(DbwParamPacket())
        harness.awaitLoaded(ParameterPage.EL_THROTTLE)

        harness.session.pause()
        assertFalse(harness.session.isDbwSupported())
        harness.session.activatePage(ParameterPage.EL_THROTTLE)
        harness.awaitRequest(Task.Secu3ReadDbwParam, 3)
        harness.packets.emit(DbwParamPacket())
        harness.awaitLoaded(ParameterPage.EL_THROTTLE, 2)
        assertTrue(harness.session.isDbwSupported())
    }

    @Test fun rejectedAndFailedWritesAreDistinctAndOldFailuresDoNotCrossReconnect() = runBlocking {
        val harness = newHarness()
        harness.start()
        val packet = StarterParamPacket()
        harness.write = null
        assertFalse(harness.session.write(packet))
        assertEquals(ParameterSessionEvent.WriteRejected(ParameterWrite.Configuration), harness.events.last())
        val pending = CompletableDeferred<WriteOutcome>()
        harness.write = pending
        assertTrue(harness.session.write(packet))
        harness.session.pause()
        pending.complete(WriteOutcome.Failed)
        assertEquals(ParameterSessionEvent.WriteFailed, harness.events.last())
        assertTrue(harness.session.saveState.value.writeFailed)
        assertFalse(harness.session.saveState.value.changed)
        harness.session.activatePage(ParameterPage.STARTER)
        val old = CompletableDeferred<WriteOutcome>()
        harness.write = old
        assertTrue(harness.session.write(packet))
        harness.connectionStates.emit(Disconnected)
        harness.connectionStates.emit(Connected)
        old.complete(WriteOutcome.Failed)
        assertEquals(1, harness.events.count { it == ParameterSessionEvent.WriteFailed })
    }

    @Test fun configurationFailuresAreIndependentAndDoNotIncludeOperationalCommands() = runBlocking {
        val h = newHarness()
        h.start()
        val session = h.session
        val state = session.saveState
        h.write = CompletableDeferred(WriteOutcome.Failed)
        session.sendCommand(StarterParamPacket())
        assertFalse(state.value.needsConfirmation)
        session.write(StarterParamPacket())
        session.write(StarterParamPacket())
        session.write(AnglesParamPacket())
        assertEquals(setOf(ParameterPage.STARTER, ParameterPage.ANGLES), state.value.failedPages)
        session.pause()
        session.activatePage(ParameterPage.STARTER)
        h.awaitLoaded(ParameterPage.STARTER)
        assertTrue(state.value.needsConfirmation)
        h.write = CompletableDeferred(WriteOutcome.Written)
        session.write(AnglesParamPacket())
        assertEquals(setOf(ParameterPage.STARTER), state.value.failedPages)
        h.connectionStates.emit(Disconnected)
        h.connectionStates.emit(Connected)
        assertEquals(ParameterSaveState(), state.value)
    }

    @Test fun partialSaveRequiresResendingFailedPageThenSavingAgain() = runBlocking {
        val h = newHarness()
        h.start()
        val session = h.session
        val state = session.saveState
        session.activatePage(ParameterPage.STARTER)
        session.write(StarterParamPacket())
        h.write = CompletableDeferred(WriteOutcome.Failed)
        session.write(AnglesParamPacket())
        session.save()
        h.awaitRequest(Task.Secu3OpComSaveEeprom)
        h.packets.emit(OpCompNc(opCode = 1))
        withTimeout(2_000) { state.first { !it.saving } }
        assertTrue(state.value.needsConfirmation)
        assertEquals(setOf(ParameterPage.ANGLES), state.value.failedPages)
        assertEquals(ParameterSessionEvent.SaveFinished.WriteErrors, h.events.last())
        assertFalse(state.value.changed)
        h.write = CompletableDeferred(WriteOutcome.Written)
        session.write(StarterParamPacket())
        assertTrue(state.value.writeFailed)
        session.write(AnglesParamPacket())
        assertFalse(state.value.writeFailed)
        assertTrue(state.value.needsConfirmation)
        session.save()
        h.awaitRequest(Task.Secu3OpComSaveEeprom, 2)
        h.packets.emit(OpCompNc(opCode = 1))
        withTimeout(2_000) { state.first { !it.saving } }
        assertEquals(ParameterSaveState(), state.value)
    }

    @Test fun pendingWritesBlockSaveAndAConfirmationCoversOnlyEarlierChanges() = runBlocking {
        val h = newHarness()
        h.start()
        val session = h.session
        val state = session.saveState
        val pending = CompletableDeferred<WriteOutcome>()
        h.write = pending
        assertTrue(session.write(StarterParamPacket()))
        assertTrue(state.value.needsConfirmation)
        assertFalse(state.value.canSave)
        session.save()
        assertEquals(0, h.count(Task.Secu3OpComSaveEeprom))
        pending.complete(WriteOutcome.Written)
        assertTrue(state.value.changed)
        session.save()
        h.awaitRequest(Task.Secu3OpComSaveEeprom)
        assertTrue(state.value.saving)
        session.write(AnglesParamPacket())
        h.packets.emit(OpCompNc(opCode = 1))
        withTimeout(2_000) { state.first { !it.saving } }
        assertTrue(state.value.changed)
        session.save()
        h.awaitRequest(Task.Secu3OpComSaveEeprom, 2)
        session.sendCommand(StarterParamPacket())
        h.packets.emit(OpCompNc(opCode = 1))
        withTimeout(2_000) { state.first { !it.saving } }
        assertEquals(ParameterSaveState(), state.value)
        assertEquals(
            listOf(ParameterSessionEvent.SaveFinished.NewChanges, ParameterSessionEvent.SaveFinished.Confirmed),
            h.events.filterIsInstance<ParameterSessionEvent.SaveFinished>(),
        )
    }

    @Test fun timeoutAndChildNavigationKeepChangesUntilDisconnect() = runBlocking {
        val h = newHarness()
        h.start()
        val session = h.session
        val state = session.saveState
        session.sendCommand(StarterParamPacket())
        assertFalse(state.value.needsConfirmation)
        session.write(StarterParamPacket(), ParameterWrite.Key)
        session.pause()
        session.closePageSession(preserveWrites = true)
        assertTrue(state.value.changed)
        session.activatePage(ParameterPage.STARTER)
        session.save()
        withTimeout(3_000) { state.first { it.unconfirmed } }
        assertTrue(state.value.changed && state.value.canSave)
        session.save()
        assertTrue(state.value.saving)
        session.pause()
        assertTrue(state.value.unconfirmed && !state.value.saving)
        h.connectionStates.emit(Disconnected)
        assertTrue(h.events.contains(ParameterSessionEvent.ConnectionLost))
        h.connectionStates.emit(Connected)
        assertEquals(ParameterSaveState(), state.value)
    }

    @Test
    fun admittedCommandsKeepOriginalBytesAndOrdinaryStepperEditsNeverReplayMovement() {
        val h = newHarness()
        h.start()
        val starter = StarterParamPacket().parse(
            intArrayOf('@'.code, 'o'.code) + IntArray(19) + intArrayOf(0xCA, 0xFE),
        ) as StarterParamPacket
        val choke = ChokeControlParPacket(manualPositionD = 15)
        val gas = GasDoseParamPacket(manualPositionD = -28)
        val expected = listOf(starter.pack(), choke.snapshotWithManualPosition(0).pack(), gas.snapshotWithManualPosition(0).pack())
        val source: ParameterSource = h.session
        assertTrue(source.write(starter))
        assertTrue(source.write(choke))
        assertTrue(source.write(gas))
        starter.starterOff = 6000
        choke.smSteps = 111
        gas.steps = 500
        assertEquals(15, choke.manualPositionD)
        assertEquals(-28, gas.manualPositionD)
        assertEquals(3, h.snapshots.size)
        h.snapshots.forEachIndexed { index, command ->
            command.pack().fill(99)
            assertArrayEquals(expected[index], command.pack())
        }
    }

    private fun newHarness(replyImmediately: Boolean = true, holdReadCleanup: Boolean = false) =
        SessionHarness(replyImmediately, holdReadCleanup).also(activeHarnesses::add)

    private class SessionHarness(replyImmediately: Boolean = true, holdReadCleanup: Boolean = false) {
        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val connectionStates = MutableSharedFlow<ConnectionState>(replay = 1, extraBufferCapacity = 8).also { it.tryEmit(Connected) }
        val packets = MutableSharedFlow<InputPacket>()
        val requests = mutableListOf<Task>()
        val events = mutableListOf<ParameterSessionEvent>()
        var transportConnected = true
        val firmware = MutableStateFlow<FirmwareInfoPacket?>(null)
        var repliesEnabled = replyImmediately
        val cleanupStarted = kotlinx.coroutines.CompletableDeferred<Unit>()
        val releaseCleanup = kotlinx.coroutines.CompletableDeferred<Unit>()

        private val exchange = ParameterExchange(
            ecuExchange = EcuExchange { onSubscribed ->
                packets.onSubscription { onSubscribed() }.onCompletion { cause ->
                    if (holdReadCleanup && cause is kotlinx.coroutines.CancellationException) {
                        withContext(NonCancellable) {
                            cleanupStarted.complete(Unit)
                            releaseCleanup.await()
                        }
                    }
                }
            },
            sendTask = { task ->
                requests += task
                if (repliesEnabled) {
                    when (task) {
                        Task.Secu3ReadStarterParam -> scope.launch { packets.emit(StarterParamPacket(starterOff = 3)) }
                        Task.Secu3ReadAnglesParam -> scope.launch { packets.emit(AnglesParamPacket(maxAngle = 5f)) }
                        else -> Unit
                    }
                }
            },
            isConnected = { transportConnected },
            timeoutMillis = 1_000,
        )

        var write: CompletableDeferred<WriteOutcome>? = CompletableDeferred(WriteOutcome.Written)
        val snapshots = mutableListOf<OutputPacket>()
        val session = ParameterSession(
            connectionStates = connectionStates,
            isTransportConnected = { transportConnected },
            firmware = firmware,
            exchange = exchange,
            sendPacketToEcu = { snapshots += it; write },
        )

        fun start() = session.start(scope) { events += it }

        fun close() {
            releaseCleanup.complete(Unit)
            session.closePageSession()
            scope.cancel()
        }

        fun count(task: Task) = requests.count { it == task }

        suspend fun awaitRequest(task: Task, expectedCount: Int = 1) {
            withTimeout(1_000) {
                while (count(task) < expectedCount) yield()
            }
        }

        suspend fun awaitLoaded(page: ParameterPage, expectedCount: Int = 1) {
            val loaded = withTimeoutOrNull(1_000) {
                while (events.filterIsInstance<ParameterSessionEvent.PageLoaded>().count { it.page == page } < expectedCount) yield()
                true
            }
            assertTrue("No loaded $page event; requests=$requests events=$events", loaded == true)
        }
    }
}
