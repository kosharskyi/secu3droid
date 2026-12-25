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

import org.junit.Assert.assertFalse
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.secu3.android.models.packets.out.params.ChokeControlParPacket
import org.secu3.android.models.packets.out.params.GasDoseParamPacket
import org.secu3.android.models.packets.out.params.SecurityParamPacket

class ParameterSourceTest {
    @Test
    fun localConfigurationCannotOperateActuatorsOrProgramBluetooth() {
        val writes = mutableListOf<ParameterWrite>()
        val source = object : TestParameterSource(
            send = { _, kind -> writes += kind; true },
        ) {
            override val ecu = null
        }
        val choke = ChokeControl(ManualPositionDelta(), source)
        val gas = GasDoseControl(ManualPositionDelta(), source)
        val security = SecurityControl(source)
        val chokeSettings = ChokeControlParPacket()
        val gasSettings = GasDoseParamPacket()
        choke.receive(chokeSettings)
        gas.receive(gasSettings)
        security.receive(SecurityParamPacket(btFlags = 1, iButton0 = List(6) { 0 }, iButton1 = List(6) { 0 }))

        assertFalse(choke.toggleTest())
        assertFalse(chokeSettings.testing)
        choke.manualStep(1)
        assertFalse(choke.finishManual())
        assertFalse(gas.toggleTest())
        assertFalse(gasSettings.testing)
        gas.manualStep(1)
        assertFalse(gas.finishManual())
        assertEquals(SecurityCredentialsResult.NOT_ADMITTED, security.applyCredentials("ECU", "1234"))
        assertTrue(writes.isEmpty())

        assertTrue(choke.editSteps(300f))
        assertTrue(gas.editSteps(300f))
        assertTrue(security.changeKey(0, "001122334455"))
        assertEquals(listOf(ParameterWrite.Configuration, ParameterWrite.Configuration, ParameterWrite.Key), writes)
    }
}
