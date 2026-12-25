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
package org.secu3.android.network.releases

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class VersionTest {

    @Test
    fun parse_rejectsVersionWithoutTagPrefix() {
        try {
            Version.parse("0.18.0")
        } catch (e: IllegalArgumentException) {
            return
        }

        throw AssertionError("Expected version without v prefix to be rejected")
    }

    @Test
    fun parse_acceptsTaggedReleaseVersion() {
        assertEquals(Version(0, 18, 0), Version.parse("v0.18.0"))
    }

    @Test
    fun parse_acceptsUppercaseTaggedReleaseVersion() {
        assertEquals(Version(1, 2, 3), Version.parse("V1.2.3"))
    }

    @Test
    fun parse_rejectsVersionSuffix() {
        try {
            Version.parse("v0.18.0-debug")
        } catch (e: NumberFormatException) {
            return
        }

        throw AssertionError("Expected version suffix to be rejected")
    }

    @Test
    fun compareTo_ordersVersionsByMajorMinorPatch() {
        assertTrue(Version.parse("v0.19.0") > Version.parse("v0.18.9"))
        assertTrue(Version.parse("v1.0.0") > Version.parse("v0.99.99"))
        assertTrue(Version.parse("v0.18.1") > Version.parse("v0.18.0"))
    }
}
