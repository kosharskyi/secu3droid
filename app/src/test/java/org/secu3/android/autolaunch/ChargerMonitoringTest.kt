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
package org.secu3.android.autolaunch

import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ChargerMonitoringTest {
    @Test fun requestAloneDoesNotMeanReadyAndLateConfirmationCanRecover() = runBlocking {
        var timeouts = 0
        val monitor = ChargerMonitoring(this, 10) { timeouts++ }
        val attempt = requireNotNull(monitor.begin())
        assertEquals(MonitoringState.Starting, monitor.state.value)
        assertNull(monitor.begin())
        withTimeout(2_000) { monitor.state.first { it == MonitoringState.Failed } }
        assertEquals(1, timeouts)
        monitor.ready(attempt)
        assertEquals(MonitoringState.Running, monitor.state.value)
        assertNull(monitor.begin())
        monitor.failed(attempt)
        assertEquals(MonitoringState.Failed, monitor.state.value)
    }

    @Test fun retryRetiresTimedOutRequestAndIgnoresItsCallbacks() = runBlocking {
        val monitor = ChargerMonitoring(this, 10) {}
        val old = requireNotNull(monitor.begin())
        withTimeout(2_000) { monitor.state.first { it == MonitoringState.Failed } }
        val next = requireNotNull(monitor.begin())
        monitor.ready(old)
        assertEquals(MonitoringState.Starting, monitor.state.value)
        monitor.ready(next)
        monitor.failed(old)
        monitor.stop(old)
        assertEquals(MonitoringState.Running, monitor.state.value)
    }

    @Test fun stickyRestartConfirmsAnExistingRequestOrStartsAFreshOne() = runBlocking {
        val monitor = ChargerMonitoring(this) { error("Unexpected timeout") }
        val first = requireNotNull(monitor.begin())
        assertEquals(first, monitor.stickyRequest())
        monitor.ready(first)
        monitor.failed(first)
        val restarted = monitor.stickyRequest()
        assertEquals(MonitoringState.Starting, monitor.state.value)
        monitor.ready(restarted)
        monitor.failed(first)
        assertEquals(MonitoringState.Running, monitor.state.value)
    }

    @Test fun optOutAndFailedInitializationCannotBeUndoneByALateCallback() = runBlocking {
        val monitor = ChargerMonitoring(this) { error("Canceled attempt timed out") }
        val first = requireNotNull(monitor.begin())
        monitor.stop()
        monitor.ready(first)
        monitor.failed(first)
        assertEquals(MonitoringState.Stopped, monitor.state.value)
        val second = requireNotNull(monitor.begin())
        monitor.failed(second)
        monitor.ready(second)
        assertEquals(MonitoringState.Failed, monitor.state.value)
        monitor.stop()
        assertEquals(MonitoringState.Stopped, monitor.state.value)
    }
}
