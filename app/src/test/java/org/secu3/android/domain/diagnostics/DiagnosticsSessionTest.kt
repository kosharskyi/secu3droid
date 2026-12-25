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
package org.secu3.android.domain.diagnostics

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.onSubscription
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test
import org.secu3.android.connection.Connected
import org.secu3.android.connection.ConnectionState
import org.secu3.android.connection.Disconnected
import org.secu3.android.models.packets.base.InputPacket
import org.secu3.android.models.packets.input.DiagInputPacket
import org.secu3.android.models.packets.out.DiagOutputPacket
import org.secu3.android.models.packets.out.OpCompNc
import org.secu3.android.utils.Task
import kotlin.coroutines.CoroutineContext

class DiagnosticsSessionTest {
    @Test
    fun autoTestUsesDesktopOrderAndRepeatsGroupPatternForEachFamily() = runBlocking {
        assertAutoTestOrder(isSecu3T = true)
        assertAutoTestOrder(isSecu3T = false)
    }

    @Test
    fun autoTestRequiresNoneChannelBlocksManualCommandsAndStopsWithoutFurtherTicks() = runBlocking {
        val fixture = Fixture(initiallyConnected = true)
        fixture.session.start(fixture.scope)
        fixture.await { fixture.commands.contains(Task.Secu3OpComEnterDiagnostics) }
        fixture.emit(DiagInputPacket(flags = 0))
        fixture.await { fixture.session.state.value.controlsEnabled }

        fixture.session.selectChannel(1)
        val beforeRejectedStart = fixture.outputSnapshots.size
        fixture.session.startOutputAutoTest(fixture.scope)
        assertFalse(fixture.session.state.value.isAutoTestingOutputs)
        assertEquals(beforeRejectedStart, fixture.outputSnapshots.size)

        fixture.session.selectChannel(0)
        val beforeCancelledStart = fixture.outputSnapshots.size
        val cancelledScope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined).also { it.cancel() }
        fixture.session.startOutputAutoTest(cancelledScope)
        assertFalse(fixture.session.state.value.isAutoTestingOutputs)
        assertEquals(beforeCancelledStart, fixture.outputSnapshots.size)
        fixture.session.startOutputAutoTest(fixture.scope)
        assertEquals(true, fixture.session.state.value.isAutoTestingOutputs)
        val initialSnapshotCount = fixture.outputSnapshots.size
        fixture.session.startOutputAutoTest(fixture.scope)
        assertEquals(initialSnapshotCount, fixture.outputSnapshots.size)
        fixture.session.selectChannel(1)
        fixture.session.editFrequency(123f)
        fixture.session.editDuty(42f)
        fixture.session.setOutput(DiagnosticOutput.IGN_OUT1, true)
        fixture.session.applyAdditionalOptions(enableBlDe = true, enableTachO = true)
        assertEquals(initialSnapshotCount, fixture.outputSnapshots.size)
        assertEquals(0, fixture.session.state.value.channel)
        assertEquals(10f, fixture.session.state.value.frequency)
        assertEquals(50f, fixture.session.state.value.duty)

        fixture.session.stopOutputAutoTest()
        val afterStop = fixture.outputSnapshots.size
        assertFalse(fixture.session.state.value.isAutoTestingOutputs)
        fixture.tickAutoTest()
        assertEquals(afterStop, fixture.outputSnapshots.size)
        fixture.session.stopOutputAutoTest()
        assertEquals(afterStop, fixture.outputSnapshots.size)
        fixture.close()
    }

    @Test
    fun autoTestStopsOnLossAndLeaveAndRestoresBeforeCloseLeave() = runBlocking {
        val fixture = Fixture(initiallyConnected = true)
        fixture.session.start(fixture.scope)
        fixture.await { fixture.commands.contains(Task.Secu3OpComEnterDiagnostics) }
        fixture.emit(DiagInputPacket(flags = 0))
        fixture.await { fixture.session.state.value.controlsEnabled }
        assertFalse(fixture.session.state.value.isAutoTestingOutputs)
        fixture.session.startOutputAutoTest(fixture.scope)
        assertEquals(true, fixture.session.state.value.isAutoTestingOutputs)
        fixture.transportConnected = false
        fixture.connection.emit(Disconnected)
        fixture.await { fixture.session.state.value.input == null }
        assertFalse(fixture.session.state.value.isAutoTestingOutputs)
        val afterLoss = fixture.outputSnapshots.size
        fixture.tickAutoTest()
        assertEquals(afterLoss, fixture.outputSnapshots.size)

        fixture.transportConnected = true
        fixture.connection.emit(Connected)
        fixture.await { fixture.commands.count { it == Task.Secu3OpComEnterDiagnostics } == 2 }
        fixture.emit(OpCompNc(opCode = 6))
        fixture.await { fixture.commands.count { it == Task.Secu3DiagInput } == 1 }
        fixture.emit(DiagInputPacket(flags = 0))
        fixture.await { fixture.session.state.value.controlsEnabled }
        fixture.session.startOutputAutoTest(fixture.scope)
        fixture.emit(OpCompNc(opCode = 7))
        assertFalse(fixture.session.state.value.isAutoTestingOutputs)
        val afterLeave = fixture.outputSnapshots.size
        fixture.tickAutoTest()
        assertEquals(afterLeave, fixture.outputSnapshots.size)

        fixture.emit(DiagInputPacket(flags = 0))
        fixture.await { fixture.session.state.value.controlsEnabled }
        assertFalse(fixture.session.state.value.isAutoTestingOutputs)
        fixture.session.startOutputAutoTest(fixture.scope)
        fixture.events.clear()
        fixture.session.close()
        assertEquals(listOf("output", "task:${Task.Secu3OpComLeaveDiagnostics}", "task:${Task.Secu3ReadSensors}"), fixture.events)
        assertFalse(fixture.session.state.value.isAutoTestingOutputs)
        fixture.finish()
    }

    @Test
    fun parentScopeCancellationResetsRunningStateAndAllowsSafeRestart() = runBlocking {
        val fixture = Fixture(initiallyConnected = true)
        fixture.session.start(fixture.scope)
        fixture.await { fixture.commands.contains(Task.Secu3OpComEnterDiagnostics) }
        fixture.emit(DiagInputPacket(flags = 0))
        fixture.await { fixture.session.state.value.controlsEnabled }

        val firstRun = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        fixture.session.startOutputAutoTest(firstRun)
        firstRun.cancel()
        assertFalse(fixture.session.state.value.isAutoTestingOutputs)

        fixture.session.startOutputAutoTest(fixture.scope)
        assertEquals(true, fixture.session.state.value.isAutoTestingOutputs)
        fixture.session.stopOutputAutoTest()
        fixture.close()
    }

    @Test
    fun cancelledOldGenerationFinalizerCannotResetANewerRun() = runBlocking {
        val fixture = Fixture(initiallyConnected = true)
        fixture.session.start(fixture.scope)
        fixture.await { fixture.commands.contains(Task.Secu3OpComEnterDiagnostics) }
        fixture.emit(DiagInputPacket(flags = 0))
        fixture.await { fixture.session.state.value.controlsEnabled }

        val dispatcher = QueuedDispatcher()
        val oldScope = CoroutineScope(SupervisorJob() + dispatcher)
        fixture.session.startOutputAutoTest(oldScope)
        dispatcher.runFirst()
        fixture.tickAutoTest()
        dispatcher.runFirst()
        assertEquals(true, fixture.session.state.value.isAutoTestingOutputs)

        fixture.session.stopOutputAutoTest()
        val afterOldStop = fixture.outputSnapshots.size
        val newScope = CoroutineScope(SupervisorJob() + dispatcher)
        fixture.session.startOutputAutoTest(newScope)
        val afterNewStart = fixture.outputSnapshots.size
        dispatcher.runLast()
        dispatcher.runFirst()
        assertEquals(true, fixture.session.state.value.isAutoTestingOutputs)
        assertEquals(afterNewStart, fixture.outputSnapshots.size)
        assertEquals(afterOldStop + 1, afterNewStart)

        fixture.session.stopOutputAutoTest()
        oldScope.cancel()
        newScope.cancel()
        dispatcher.runAll()
        assertFalse(fixture.session.state.value.isAutoTestingOutputs)
        fixture.close()
    }

    @Test
    fun cancellationBeforeLazyTimerStartsDoesNotLeaveAutoTestActive() = runBlocking {
        val fixture = Fixture(initiallyConnected = true)
        fixture.session.start(fixture.scope)
        fixture.await { fixture.commands.contains(Task.Secu3OpComEnterDiagnostics) }
        fixture.emit(DiagInputPacket(flags = 0))
        fixture.await { fixture.session.state.value.controlsEnabled }

        val dispatcher = QueuedDispatcher()
        val scope = CoroutineScope(SupervisorJob() + dispatcher)
        fixture.session.startOutputAutoTest(scope)
        assertEquals(true, fixture.session.state.value.isAutoTestingOutputs)
        scope.cancel()
        dispatcher.runAll()
        assertFalse(fixture.session.state.value.isAutoTestingOutputs)
        fixture.close()
    }

    private class QueuedDispatcher : CoroutineDispatcher() {
        private val pending = ArrayDeque<Runnable>()

        override fun dispatch(context: CoroutineContext, block: Runnable) {
            pending.addLast(block)
        }

        fun runFirst() = pending.removeFirst().run()
        fun runLast() = pending.removeLast().run()

        fun runAll() {
            while (pending.isNotEmpty()) runFirst()
        }
    }

    private suspend fun assertAutoTestOrder(isSecu3T: Boolean) {
        val fixture = Fixture(initiallyConnected = true)
        fixture.session.start(fixture.scope)
        fixture.await { fixture.commands.contains(Task.Secu3OpComEnterDiagnostics) }
        fixture.emit(DiagInputPacket(flags = if (isSecu3T) 1 else 0))
        fixture.await { fixture.session.state.value.controlsEnabled }
        fixture.session.applyAdditionalOptions(enableBlDe = true, enableTachO = !isSecu3T)
        val enabledDirections = (1 shl 12) or (1 shl 14) or if (isSecu3T) 0 else (1 shl 24)
        val historyCount = fixture.session.state.value.diagnosticSamples.size
        val order = if (isSecu3T) {
            listOf(DiagnosticOutput.FE, DiagnosticOutput.IE, DiagnosticOutput.ST_BLOCK,
                DiagnosticOutput.IGN_OUT1, DiagnosticOutput.IGN_OUT2, DiagnosticOutput.IGN_OUT3,
                DiagnosticOutput.IGN_OUT4, DiagnosticOutput.CE, DiagnosticOutput.ECF,
                DiagnosticOutput.ADD_IO1, DiagnosticOutput.ADD_IO2, DiagnosticOutput.BL, DiagnosticOutput.DE)
        } else {
            listOf(DiagnosticOutput.IGN_OUT1, DiagnosticOutput.IGN_OUT2, DiagnosticOutput.IGN_OUT3,
                DiagnosticOutput.IGN_OUT4, DiagnosticOutput.IGN_OUT5, DiagnosticOutput.INJ_O1,
                DiagnosticOutput.INJ_O2, DiagnosticOutput.INJ_O3, DiagnosticOutput.INJ_O4,
                DiagnosticOutput.INJ_O5, DiagnosticOutput.ECF0, DiagnosticOutput.ADD_O2,
                DiagnosticOutput.EVAP_O, DiagnosticOutput.O2SH_O, DiagnosticOutput.COND_O,
                DiagnosticOutput.STBL_O, DiagnosticOutput.CEL_O, DiagnosticOutput.FPMP_O,
                DiagnosticOutput.PWRR_O, DiagnosticOutput.BL, DiagnosticOutput.DE,
                DiagnosticOutput.TACH_O, DiagnosticOutput.GPA6_O)
        }
        fixture.session.startOutputAutoTest(fixture.scope)
        assertEquals(enabledDirections, fixture.outputSnapshots.last().out)
        assertEquals(true, fixture.session.state.value.isAutoTestingOutputs)
        assertEquals(DiagnosticsSession.AUTO_TEST_TICK_MILLIS, 400L)

        order.forEachIndexed { index, output ->
            val priorCount = fixture.outputSnapshots.size
            fixture.tickAutoTest()
            assertEquals(priorCount + 1, fixture.outputSnapshots.size)
            assertEquals("${output.name} family=$isSecu3T step=$index",
                enabledDirections or drivenMask(output), fixture.outputSnapshots.last().out)
        }
        fixture.tickAutoTest()
        assertEquals(enabledDirections, fixture.outputSnapshots.last().out)
        val highMask = order.fold(0) { bits, output -> bits or drivenMask(output) }
        fixture.tickAutoTest()
        assertEquals(enabledDirections or highMask, fixture.outputSnapshots.last().out)
        fixture.tickAutoTest()
        assertEquals(enabledDirections, fixture.outputSnapshots.last().out)
        fixture.tickAutoTest()
        assertEquals(enabledDirections or highMask, fixture.outputSnapshots.last().out)
        fixture.tickAutoTest()
        assertEquals(enabledDirections, fixture.outputSnapshots.last().out)
        fixture.tickAutoTest()
        assertEquals(enabledDirections or highMask, fixture.outputSnapshots.last().out)
        fixture.tickAutoTest()
        assertEquals(enabledDirections, fixture.outputSnapshots.last().out)
        fixture.tickAutoTest()
        assertEquals(enabledDirections or drivenMask(order.first()), fixture.outputSnapshots.last().out)
        assertEquals(historyCount, fixture.session.state.value.diagnosticSamples.size)
        fixture.session.stopOutputAutoTest()
        fixture.close()
    }

    @Test
    fun disabledSpecialOutputsRemainHiZThroughoutSequentialAndGroupPhases() = runBlocking {
        val fixture = Fixture(initiallyConnected = true)
        fixture.session.start(fixture.scope)
        fixture.await { fixture.commands.contains(Task.Secu3OpComEnterDiagnostics) }
        fixture.emit(DiagInputPacket(flags = 0))
        fixture.await { fixture.session.state.value.controlsEnabled }
        fixture.session.startOutputAutoTest(fixture.scope)
        val directionAndStateMask = (1 shl 11) or (1 shl 12) or (1 shl 13) or (1 shl 14) or
            (1 shl 23) or (1 shl 24)
        repeat(23 + 1 + 5 + 1) {
            fixture.tickAutoTest()
            assertEquals(0, fixture.outputSnapshots.last().out and directionAndStateMask)
        }
        fixture.session.stopOutputAutoTest()
        fixture.close()
    }

    private fun drivenMask(output: DiagnosticOutput): Int = when (output) {
        DiagnosticOutput.BL -> (1 shl 11) or (1 shl 12)
        DiagnosticOutput.DE -> (1 shl 13) or (1 shl 14)
        DiagnosticOutput.TACH_O -> (1 shl 23) or (1 shl 24)
        else -> 1 shl output.bit
    }

    @Test
    fun startSubscribesBeforeEnterAndRequestsInputOnceForRepeatedAck() = runBlocking {
        val fixture = Fixture(initiallyConnected = true, acknowledgeEnterImmediately = true)
        fixture.session.start(fixture.scope)
        fixture.await { fixture.commands.contains(Task.Secu3DiagInput) }
        assertEquals(listOf(Task.Secu3OpComEnterDiagnostics, Task.Secu3DiagInput), fixture.commands)
        fixture.emit(OpCompNc().apply { opCode = 6 })
        fixture.emit(OpCompNc().apply { opCode = 6 })
        assertEquals(1, fixture.commands.count { it == Task.Secu3DiagInput })
        assertFalse(fixture.session.state.value.controlsEnabled)
        fixture.close()
    }

    @Test
    fun inputInitializesSafeBitsAndLossClearsStateRetainingGeneratorSettings() = runBlocking {
        val fixture = Fixture(initiallyConnected = true)
        fixture.session.start(fixture.scope)
        fixture.await { fixture.commands.contains(Task.Secu3OpComEnterDiagnostics) }
        fixture.emit(DiagInputPacket(flags = 1))
        fixture.await { fixture.session.state.value.controlsEnabled && fixture.outputSnapshots.size == 1 }
        assertEquals(0b11, fixture.session.state.value.outputBits)
        fixture.session.selectChannel(3)
        assertEquals(DiagnosticOutput.IGN_OUT3, fixture.session.state.value.generatorOutput)
        fixture.session.editFrequency(321f)
        fixture.session.editDuty(37.5f)
        fixture.emit(OpCompNc().apply { opCode = 7 })
        assertFalse(fixture.session.state.value.controlsEnabled)
        fixture.emit(DiagInputPacket(flags = 1))
        fixture.await { fixture.session.state.value.controlsEnabled }
        fixture.session.close()

        val reconnect = Fixture(initiallyConnected = true)
        reconnect.session.start(reconnect.scope)
        reconnect.await { reconnect.commands.contains(Task.Secu3OpComEnterDiagnostics) }
        reconnect.emit(DiagInputPacket(flags = 1))
        reconnect.await { reconnect.session.state.value.controlsEnabled }
        reconnect.session.selectChannel(3)
        assertEquals(DiagnosticOutput.IGN_OUT3, reconnect.session.state.value.generatorOutput)
        reconnect.session.editFrequency(321f)
        reconnect.session.editDuty(37.5f)
        reconnect.connection.emit(Disconnected)
        reconnect.transportConnected = false
        reconnect.await { reconnect.session.state.value.input == null }
        assertFalse(reconnect.session.state.value.controlsEnabled)
        assertEquals(0, reconnect.session.state.value.channel)
        assertEquals(0b11, reconnect.session.state.value.outputBits)
        assertEquals(321f, reconnect.session.state.value.frequency)
        assertEquals(37.5f, reconnect.session.state.value.duty)
        reconnect.transportConnected = true
        reconnect.connection.emit(Connected)
        reconnect.await { reconnect.commands.count { it == Task.Secu3OpComEnterDiagnostics } == 2 }
        assertFalse(reconnect.session.state.value.controlsEnabled)
        reconnect.emit(OpCompNc().apply { opCode = 6 })
        reconnect.await { reconnect.commands.count { it == Task.Secu3DiagInput } == 1 }
        reconnect.emit(DiagInputPacket(flags = 1))
        reconnect.await { reconnect.session.state.value.controlsEnabled }
        assertEquals(321f, reconnect.session.state.value.frequency)
        assertEquals(37.5f, reconnect.session.state.value.duty)
        reconnect.close()
    }

    @Test
    fun optionsResetEachGroupInOrderAndOutputCommandsRespectGeneratorAndDirection() = runBlocking {
        val fixture = Fixture(initiallyConnected = true)
        fixture.session.start(fixture.scope)
        fixture.await { fixture.commands.contains(Task.Secu3OpComEnterDiagnostics) }
        fixture.emit(DiagInputPacket(flags = 0))
        fixture.await { fixture.session.state.value.controlsEnabled }
        fixture.session.selectChannel(1)
        val generatorSendCount = fixture.outputSnapshots.size
        fixture.session.setOutput(DiagnosticOutput.IGN_OUT1, true)
        assertEquals(0, fixture.session.state.value.outputBits and 1)
        assertEquals(generatorSendCount, fixture.outputSnapshots.size)
        val disabledDirectionSendCount = fixture.outputSnapshots.size
        fixture.session.setOutput(DiagnosticOutput.BL, true)
        fixture.session.setOutput(DiagnosticOutput.DE, true)
        fixture.session.setOutput(DiagnosticOutput.TACH_O, true)
        assertEquals(0, fixture.session.state.value.outputBits and ((1 shl 11) or (1 shl 13) or (1 shl 23)))
        assertEquals(disabledDirectionSendCount, fixture.outputSnapshots.size)
        fixture.session.applyAdditionalOptions(enableBlDe = true, enableTachO = true)
        val lowResetSnapshots = fixture.outputSnapshots.takeLast(2).map { it.out }
        assertEquals(listOf((1 shl 12) or (1 shl 14), (1 shl 12) or (1 shl 14) or (1 shl 24)), lowResetSnapshots)
        fixture.session.setOutput(DiagnosticOutput.BL, true)
        fixture.session.setOutput(DiagnosticOutput.DE, true)
        fixture.session.setOutput(DiagnosticOutput.TACH_O, true)
        val drivenHigh = fixture.session.state.value.outputBits
        val unchangedCount = fixture.outputSnapshots.size
        fixture.session.applyAdditionalOptions(enableBlDe = true, enableTachO = true)
        assertEquals(drivenHigh, fixture.session.state.value.outputBits)
        assertEquals(unchangedCount, fixture.outputSnapshots.size)
        val before = fixture.outputSnapshots.size
        fixture.session.applyAdditionalOptions(enableBlDe = false, enableTachO = false)
        assertEquals(listOf(1 shl 23 or (1 shl 24), 0), fixture.outputSnapshots.drop(before).map { it.out })
        fixture.transportConnected = false
        val disconnectedCount = fixture.outputSnapshots.size
        fixture.session.setOutput(DiagnosticOutput.IGN_OUT2, true)
        assertEquals(disconnectedCount, fixture.outputSnapshots.size)
        fixture.session.close()
    }

    @Test
    fun repeatedSameChannelAndGeneratorValuesStillQueueCommands() = runBlocking {
        val fixture = Fixture(initiallyConnected = true)
        fixture.session.start(fixture.scope)
        fixture.await { fixture.commands.contains(Task.Secu3OpComEnterDiagnostics) }
        fixture.emit(DiagInputPacket(flags = 0))
        fixture.await { fixture.session.state.value.controlsEnabled }
        val initialCount = fixture.outputSnapshots.size
        fixture.session.selectChannel(1)
        fixture.session.selectChannel(1)
        fixture.session.editFrequency(10f)
        fixture.session.editDuty(50f)
        assertEquals(initialCount + 4, fixture.outputSnapshots.size)
        fixture.close()
    }

    @Test
    fun outputLimitsAndChannelIndicesAreValidatedByTheSession() = runBlocking {
        val fixture = Fixture(initiallyConnected = true)
        fixture.session.start(fixture.scope)
        fixture.await { fixture.commands.contains(Task.Secu3OpComEnterDiagnostics) }
        fixture.emit(DiagInputPacket(flags = 0))
        fixture.await { fixture.session.state.value.controlsEnabled }
        fixture.session.selectChannel(14)
        assertEquals(14, fixture.session.state.value.channel)
        val sendCount = fixture.outputSnapshots.size
        fixture.session.selectChannel(24)
        fixture.session.editFrequency(Float.NaN)
        fixture.session.editFrequency(9.9f)
        fixture.session.editFrequency(5000.1f)
        fixture.session.editDuty(Float.POSITIVE_INFINITY)
        fixture.session.editDuty(-0.1f)
        fixture.session.editDuty(100.1f)
        assertEquals(14, fixture.session.state.value.channel)
        assertEquals(10f, fixture.session.state.value.frequency)
        assertEquals(50f, fixture.session.state.value.duty)
        assertEquals(sendCount, fixture.outputSnapshots.size)
        fixture.session.close()
    }

    @Test
    fun familyCatalogsKeepFullProtocolOrderIncludingHiddenTachOutput() = runBlocking {
        assertEquals(13, DiagnosticOutput.secu3TChannels.size)
        assertEquals(23, DiagnosticOutput.secu3IChannels.size)
        assertEquals(DiagnosticOutput.TACH_O, DiagnosticOutput.secu3IChannels[21])
        assertEquals(DiagnosticOutput.GPA6_O, DiagnosticOutput.secu3IChannels[22])
        val fixture = Fixture(initiallyConnected = true)
        fixture.session.start(fixture.scope)
        fixture.await { fixture.commands.contains(Task.Secu3OpComEnterDiagnostics) }
        fixture.emit(DiagInputPacket(flags = 0))
        fixture.await { fixture.session.state.value.controlsEnabled }
        fixture.session.selectChannel(22)
        assertEquals(DiagnosticOutput.TACH_O, fixture.session.state.value.generatorOutput)
        fixture.close()
    }

    @Test
    fun everyOutputUsesItsExpectedWireMask() = runBlocking {
        val fixture = Fixture(initiallyConnected = true)
        fixture.session.start(fixture.scope)
        fixture.await { fixture.commands.contains(Task.Secu3OpComEnterDiagnostics) }
        fixture.emit(DiagInputPacket(flags = 0))
        fixture.await { fixture.session.state.value.controlsEnabled }
        fixture.session.applyAdditionalOptions(enableBlDe = true, enableTachO = true)
        val directionMask = (1 shl 12) or (1 shl 14) or (1 shl 24)
        val expectedOn = mapOf(
            DiagnosticOutput.IGN_OUT1 to (1 shl 0), DiagnosticOutput.IGN_OUT2 to (1 shl 1), DiagnosticOutput.IGN_OUT3 to (1 shl 2), DiagnosticOutput.IGN_OUT4 to (1 shl 3),
            DiagnosticOutput.IE to (1 shl 4), DiagnosticOutput.FE to (1 shl 5), DiagnosticOutput.ECF to (1 shl 6), DiagnosticOutput.CE to (1 shl 7), DiagnosticOutput.ST_BLOCK to (1 shl 8),
            DiagnosticOutput.ADD_IO1 to (1 shl 9), DiagnosticOutput.ADD_IO2 to (1 shl 10), DiagnosticOutput.IGN_OUT5 to (1 shl 4), DiagnosticOutput.ECF0 to (1 shl 5),
            DiagnosticOutput.INJ_O1 to (1 shl 6), DiagnosticOutput.INJ_O2 to (1 shl 7), DiagnosticOutput.INJ_O3 to (1 shl 8), DiagnosticOutput.INJ_O4 to (1 shl 9),
            DiagnosticOutput.INJ_O5 to (1 shl 10), DiagnosticOutput.BL to ((1 shl 11) or (1 shl 12)), DiagnosticOutput.DE to ((1 shl 13) or (1 shl 14)),
            DiagnosticOutput.STBL_O to (1 shl 15), DiagnosticOutput.CEL_O to (1 shl 16), DiagnosticOutput.FPMP_O to (1 shl 17), DiagnosticOutput.PWRR_O to (1 shl 18),
            DiagnosticOutput.EVAP_O to (1 shl 19), DiagnosticOutput.O2SH_O to (1 shl 20), DiagnosticOutput.COND_O to (1 shl 21), DiagnosticOutput.ADD_O2 to (1 shl 22),
            DiagnosticOutput.TACH_O to ((1 shl 23) or (1 shl 24)), DiagnosticOutput.GPA6_O to (1 shl 25),
        )
        DiagnosticOutput.entries.forEach { output ->
            fixture.session.setOutput(output, true)
            assertEquals(output.name, directionMask or expectedOn.getValue(output), fixture.session.state.value.outputBits)
            fixture.session.setOutput(output, false)
            assertEquals(output.name, directionMask, fixture.session.state.value.outputBits)
        }
        fixture.close()
    }

    @Test
    fun knownFirmwareInitializesSafeMaskImmediatelyAndRepeatedLossRetainsIt() = runBlocking {
        val fixture = Fixture(initiallyConnected = true, initialFirmwareFamily = true)
        fixture.session.start(fixture.scope)
        assertEquals(0b11, fixture.session.state.value.outputBits)
        fixture.await { fixture.commands.contains(Task.Secu3OpComEnterDiagnostics) }
        fixture.emit(DiagInputPacket(flags = 1))
        fixture.await { fixture.session.state.value.controlsEnabled }
        fixture.connection.emit(Disconnected)
        fixture.transportConnected = false
        fixture.await { fixture.session.state.value.input == null }
        fixture.connection.emit(Disconnected)
        assertEquals(0b11, fixture.session.state.value.outputBits)
        assertEquals(10f, fixture.session.state.value.frequency)
        assertEquals(50f, fixture.session.state.value.duty)
        fixture.close()

        val secu3i = Fixture(initialFirmwareFamily = false)
        secu3i.session.start(secu3i.scope)
        assertEquals(0, secu3i.session.state.value.outputBits)
        secu3i.close()
    }

    @Test
    fun closeLeavesOnlyAnEnteredLiveSession() = runBlocking {
        val offline = Fixture(initiallyConnected = false)
        offline.session.start(offline.scope)
        offline.session.close()
        offline.connection.emit(Connected)
        assertEquals(emptyList<Task>(), offline.commands)

        val live = Fixture(initiallyConnected = true)
        live.session.start(live.scope)
        live.await { live.commands.contains(Task.Secu3OpComEnterDiagnostics) }
        live.session.close()
        assertEquals(
            listOf(Task.Secu3OpComEnterDiagnostics, Task.Secu3OpComLeaveDiagnostics, Task.Secu3ReadSensors),
            live.commands,
        )
        assertNull(live.session.state.value.input)
        live.finish()
        offline.finish()
    }

    @Test
    fun eachIncomingDiagnosticPacketAddsAnImmutablePairedSample() = runBlocking {
        val fixture = Fixture(initiallyConnected = true)
        fixture.session.start(fixture.scope)
        fixture.await { fixture.commands.contains(Task.Secu3OpComEnterDiagnostics) }
        val packet = DiagInputPacket(flags = 0, ks1 = 0f, ks2 = 1.25f)
        fixture.emit(packet)
        fixture.emit(packet)
        val snapshot = fixture.session.state.value.diagnosticSamples
        assertEquals(
            listOf(
                DiagnosticSample(0, 0f, 1.25f),
                DiagnosticSample(0, 0f, 1.25f),
            ),
            snapshot,
        )

        packet.ks1 = 4.5f
        packet.ks2 = 0f
        fixture.clockNanos = 5
        fixture.emit(packet)
        assertEquals(DiagnosticSample(0, 0f, 1.25f), snapshot.last())
        assertEquals(DiagnosticSample(5, 4.5f, 0f), fixture.session.state.value.diagnosticSamples.last())
        assertThrows(UnsupportedOperationException::class.java) {
            (snapshot as MutableList<DiagnosticSample>).add(DiagnosticSample(6, 0f, 0f))
        }

        val sampleCount = fixture.session.state.value.diagnosticSamples.size
        fixture.session.selectChannel(1)
        fixture.session.editFrequency(100f)
        fixture.session.editDuty(25f)
        fixture.session.setOutput(DiagnosticOutput.IGN_OUT1, true)
        assertEquals(sampleCount, fixture.session.state.value.diagnosticSamples.size)
        fixture.close()
    }

    @Test
    fun diagnosticHistoryPrunesByTenSecondWindowAndMaximumPairCount() = runBlocking {
        val fixture = Fixture(initiallyConnected = true)
        fixture.session.start(fixture.scope)
        fixture.await { fixture.commands.contains(Task.Secu3OpComEnterDiagnostics) }
        fixture.emit(DiagInputPacket(flags = 0, ks1 = 1f, ks2 = 2f))
        fixture.clockNanos = DiagnosticsSession.DIAGNOSTIC_SAMPLE_WINDOW_NANOS
        fixture.emit(DiagInputPacket(flags = 0, ks1 = 3f, ks2 = 4f))
        assertEquals(2, fixture.session.state.value.diagnosticSamples.size)
        fixture.clockNanos++
        fixture.emit(DiagInputPacket(flags = 0, ks1 = 5f, ks2 = 0f))
        assertEquals(2, fixture.session.state.value.diagnosticSamples.size)
        assertEquals(DiagnosticsSession.DIAGNOSTIC_SAMPLE_WINDOW_NANOS, fixture.session.state.value.diagnosticSamples.first().timestampNanos)

        repeat(DiagnosticsSession.MAX_DIAGNOSTIC_SAMPLES) { index ->
            fixture.clockNanos++
            fixture.emit(DiagInputPacket(flags = 0, ks1 = index.toFloat(), ks2 = 0f))
        }
        val retained = fixture.session.state.value.diagnosticSamples
        assertEquals(DiagnosticsSession.MAX_DIAGNOSTIC_SAMPLES, retained.size)
        assertEquals(0f, retained.first().ks1)
        fixture.close()
    }

    @Test
    fun diagnosticHistoryClearsOnLeaveLossReconnectAndClose() = runBlocking {
        val fixture = Fixture(initiallyConnected = true)
        fixture.session.start(fixture.scope)
        fixture.await { fixture.commands.contains(Task.Secu3OpComEnterDiagnostics) }
        fixture.emit(DiagInputPacket(flags = 0, ks1 = 2f, ks2 = 3f))
        assertEquals(1, fixture.session.state.value.diagnosticSamples.size)
        fixture.connection.emit(Disconnected)
        fixture.transportConnected = false
        fixture.await { fixture.session.state.value.input == null }
        assertEquals(emptyList<DiagnosticSample>(), fixture.session.state.value.diagnosticSamples)

        fixture.transportConnected = true
        fixture.connection.emit(Connected)
        fixture.await { fixture.commands.count { it == Task.Secu3OpComEnterDiagnostics } == 2 }
        fixture.emit(OpCompNc().apply { opCode = 6 })
        fixture.await { fixture.commands.count { it == Task.Secu3DiagInput } == 1 }
        fixture.emit(DiagInputPacket(flags = 0, ks1 = 2f, ks2 = 3f))
        assertEquals(1, fixture.session.state.value.diagnosticSamples.size)
        fixture.emit(OpCompNc().apply { opCode = 7 })
        assertEquals(emptyList<DiagnosticSample>(), fixture.session.state.value.diagnosticSamples)
        fixture.finish()

        val closing = Fixture(initiallyConnected = true)
        closing.session.start(closing.scope)
        closing.await { closing.commands.contains(Task.Secu3OpComEnterDiagnostics) }
        closing.emit(DiagInputPacket(flags = 0, ks1 = 0f, ks2 = 0f))
        assertEquals(1, closing.session.state.value.diagnosticSamples.size)
        closing.session.close()
        assertEquals(emptyList<DiagnosticSample>(), closing.session.state.value.diagnosticSamples)
        closing.finish()
    }

    private class Fixture(
        initiallyConnected: Boolean = false,
        private val initialFirmwareFamily: Boolean? = null,
        private val acknowledgeEnterImmediately: Boolean = false,
    ) {
        val connection = MutableSharedFlow<ConnectionState>(replay = 1, extraBufferCapacity = 32).also {
            it.tryEmit(if (initiallyConnected) Connected else Disconnected)
        }
        val packets = MutableSharedFlow<InputPacket>(extraBufferCapacity = 8)
        val commands = mutableListOf<Task>()
        val outputSnapshots = mutableListOf<OutputSnapshot>()
        val events = mutableListOf<String>()
        private val autoTestTicks = Channel<Unit>(Channel.UNLIMITED)
        var clockNanos = 0L
        var transportConnected = initiallyConnected
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val session = DiagnosticsSession(
            connectionStates = connection,
            packets = { subscribed -> packets.onSubscription { subscribed() } },
            isTransportConnected = { transportConnected },
            initialFirmwareFamily = { initialFirmwareFamily },
            sendTask = { task ->
                commands += task
                events += "task:$task"
                if (acknowledgeEnterImmediately && task == Task.Secu3OpComEnterDiagnostics) {
                    packets.tryEmit(OpCompNc(opCode = 6))
                }
            },
            sendPacket = { packet ->
                outputSnapshots += OutputSnapshot(packet.out, packet.chan, packet.frq, packet.duty)
                events += "output"
            },
            monotonicNowNanos = { clockNanos },
            waitForAutoTestTick = { autoTestTicks.receive() },
        )

        suspend fun emit(packet: InputPacket) {
            packets.emit(packet)
            delay(1)
        }

        suspend fun await(condition: () -> Boolean) = withTimeout(2_000) {
            while (!condition()) delay(1)
        }

        fun tickAutoTest() {
            check(autoTestTicks.trySend(Unit).isSuccess)
        }

        fun close() {
            session.close()
            scope.cancel()
        }

        fun finish() = scope.cancel()
    }

    private data class OutputSnapshot(val out: Int, val channel: Int, val frequency: Float, val duty: Float)
}
