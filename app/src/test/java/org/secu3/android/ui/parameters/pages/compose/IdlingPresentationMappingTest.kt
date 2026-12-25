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
package org.secu3.android.ui.parameters.pages.compose

import org.junit.Assert.assertEquals
import org.junit.Test

class IdlingPresentationMappingTest {
    @Test
    fun metadataMatchesExistingEditorLimitsAndIntegerFields() {
        assertEquals(24, IdlingNumber.entries.size)
        val integerFields = listOf(
            IdlingNumber.RPM, IdlingNumber.DEAD_BAND, IdlingNumber.RPM_ADD,
            IdlingNumber.INTEGRATOR_RPM, IdlingNumber.IAC_DB,
        )
        assertEquals(integerFields, IdlingNumber.entries.filter { it.integer })
        assertEquals(
            listOf(2, 2, 3, 3, 0, 0, 2, 1, 0, 3, 3, 3, 3, 2, 2, 0, 1, 1, 1, 0, 3, 2, 2, 1),
            IdlingNumber.entries.map { it.precision },
        )
        assertEquals(
            listOf(.01f, .01f, .025f, .025f, 5f, 1f, .2f, .5f, 10f, .005f, .005f, .005f, .005f, .01f, .01f, 10f, .1f, .5f, .5f, 1f, .005f, .05f, .05f, .1f),
            IdlingNumber.entries.map { it.step },
        )
        assertEquals(
            listOf(0f, 0f, -15f, -15f, 0f, 0f, -40f, 0f, 0f, 0f, 0f, 0f, 0f, 1f, 1f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f),
            IdlingNumber.entries.map { it.min },
        )
        assertEquals(
            listOf(10f, 10f, 30f, 30f, 1800f, 500f, 300f, 100f, 2000f, 5f, 5f, 5f, 5f, 2.99f, 2.99f, 1200f, 100f, 100f, 100f, 500f, 5f, 48f, 48f, 500f),
            IdlingNumber.entries.map { it.max },
        )
        assertEquals(7, IdlingFlag.entries.size)
    }
}
