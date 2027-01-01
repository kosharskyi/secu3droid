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
import org.junit.Assert.*
import org.junit.Test
import java.io.EOFException
import java.io.InputStream
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

class BluetoothWatchdogTest {
    private val lock = Any()
    private var now = 100L
    private val watchdog = BluetoothWatchdog(lock) { now }

    @Test fun checksumAcceptanceExtendsTheDeadlineButNoiseAndLateFramesDoNot() = runBlocking {
        watchdog.opened()
        val receiver = PacketReceiver()
        fun feed(vararg bytes: Int) {
            for (byte in bytes) receiver.receive(byte)?.let { watchdog.received() }
        }
        now = 6_099
        feed(64, '?'.code, 0, 0, 13) // Valid checksum, unknown descriptor.
        assertEquals(now, watchdog.liveness.value?.lastFrameAt)
        now = 6_100
        assertEquals(5_999L, watchdog.liveness.value!!.remainingMillis(now))
        repeat(100) { feed(88, 64, 77, 1, 2, 13, 64, 77) }
        now = 12_099
        assertFalse(watchdog.received())
        var closed = false
        watchdog.watch({ true }, {}, { closed = true })
        assertTrue(closed)
        assertTrue(watchdog.liveness.value!!.retrying)
        now += 1
        watchdog.opened()
        assertEquals(BluetoothLiveness(now, connectedSince = 100), watchdog.liveness.value)
        watchdog.clear()
        watchdog.opened()
        assertEquals(BluetoothLiveness(now), watchdog.liveness.value)
    }

    @Test fun silenceClosesBlockedReadOutsideTheLockAndRetriesOnlyOnce() = runBlocking {
        watchdog.opened()
        val reading = CountDownLatch(1)
        val closed = CountDownLatch(1)
        val input = object : InputStream() {
            override fun read(): Int {
                reading.countDown()
                check(closed.await(2, TimeUnit.SECONDS))
                return -1
            }
            override fun close() { closed.countDown() }
        }
        val reader = async(Dispatchers.IO) {
            assertThrows(EOFException::class.java) { PacketReceiver().readNext(input) }
        }
        assertTrue(reading.await(2, TimeUnit.SECONDS))
        now += 6_000
        var current = true
        var retries = 0
        repeat(2) {
            watchdog.watch(
                isCurrent = { current },
                invalidate = {
                    assertTrue(Thread.holdsLock(lock))
                    assertTrue(watchdog.liveness.value!!.retrying)
                    current = false
                    retries++
                },
                close = {
                    assertFalse(Thread.holdsLock(lock))
                    input.close()
                },
            )
        }
        reader.await()
        assertEquals(1, retries)
    }

    @Test fun cancelledOrStaleTimerCannotCloseAReplacementSocket() = runBlocking {
        watchdog.opened()
        val timer = launch(start = CoroutineStart.UNDISPATCHED) {
            watchdog.watch({ true }, { fail("unexpected retry") }, { fail("unexpected close") })
        }
        assertTrue(timer.isActive)
        watchdog.clear()
        timer.cancelAndJoin()
        now += 1
        watchdog.opened()
        now += 6_000
        watchdog.watch({ false }, { fail("stale retry") }, { fail("stale close") })
        assertFalse(watchdog.liveness.value!!.retrying)
    }
}
