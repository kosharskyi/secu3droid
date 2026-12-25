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
package org.secu3.android.ui.sensors

import org.junit.Assert.assertEquals
import org.junit.Test
import org.secu3.android.utils.Task

class SensorTaskGateTest {
    @Test
    fun onlyResumedRouteDispatchesSettledPageAndResumeReissuesCurrentTask() {
        val tasks = mutableListOf<Task>()
        val gate = SensorTaskGate(initialPage = 9, sendTask = tasks::add)

        gate.selectPage(1)
        assertEquals(emptyList<Task>(), tasks)
        gate.setResumed(true)
        gate.setResumed(true)
        assertEquals(listOf(Task.Secu3ReadRawSensors), tasks)

        gate.selectPage(0)
        assertEquals(listOf(Task.Secu3ReadRawSensors, Task.Secu3ReadSensors), tasks)
        gate.setResumed(false)
        gate.selectPage(1)
        assertEquals(listOf(Task.Secu3ReadRawSensors, Task.Secu3ReadSensors), tasks)
        gate.setResumed(true)
        assertEquals(listOf(Task.Secu3ReadRawSensors, Task.Secu3ReadSensors, Task.Secu3ReadRawSensors), tasks)
    }

    @Test
    fun connectedTransitionReissuesTheSelectedPageTaskOnlyWhileSensorsIsResumed() {
        val tasks = mutableListOf<Task>()
        val gate = SensorTaskGate(initialPage = 1, sendTask = tasks::add)

        gate.reissueCurrentTask()
        assertEquals(emptyList<Task>(), tasks)

        gate.setResumed(true)
        gate.reissueCurrentTask()
        gate.selectPage(0)
        gate.reissueCurrentTask()
        gate.setResumed(false)
        gate.reissueCurrentTask()

        assertEquals(
            listOf(Task.Secu3ReadRawSensors, Task.Secu3ReadRawSensors, Task.Secu3ReadSensors, Task.Secu3ReadSensors),
            tasks,
        )
    }
}
