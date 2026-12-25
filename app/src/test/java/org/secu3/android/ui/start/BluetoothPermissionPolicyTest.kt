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
package org.secu3.android.ui.start

import android.Manifest
import org.junit.Assert.assertArrayEquals
import org.secu3.android.connection.BluetoothPermissionPolicy
import org.junit.Test

class BluetoothPermissionPolicyTest {
    private val policy = BluetoothPermissionPolicy()

    @Test fun api31XiaomiIncludesLegacyBluetoothPermissionButLaterVersionsDoNot() {
        assertArrayEquals(
            arrayOf(Manifest.permission.BLUETOOTH_CONNECT, Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH),
            policy.connectionPermissions(31, manufacturer = "Xiaomi", brand = "", model = ""),
        )
        assertArrayEquals(
            arrayOf(Manifest.permission.BLUETOOTH_CONNECT, Manifest.permission.BLUETOOTH_SCAN),
            policy.connectionPermissions(32, manufacturer = "Xiaomi", brand = "", model = ""),
        )
    }

    @Test fun bothPickersUseOnlyBluetoothOnLegacyAndroid() {
        for (api in 26..30) {
            assertArrayEquals(
                arrayOf(Manifest.permission.BLUETOOTH),
                policy.connectionPermissions(api, manufacturer = "", brand = "", model = ""),
            )
        }
        assertArrayEquals(
            arrayOf(Manifest.permission.BLUETOOTH_CONNECT, Manifest.permission.BLUETOOTH_SCAN),
            policy.connectionPermissions(33, manufacturer = "", brand = "", model = ""),
        )
    }

    @Test fun api31OemExceptionMatchesXiaomiPocoAndPocoModelCaseInsensitively() {
        val expected = arrayOf(Manifest.permission.BLUETOOTH_CONNECT, Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH)
        assertArrayEquals(expected, policy.connectionPermissions(31, manufacturer = "", brand = "pOcO", model = ""))
        assertArrayEquals(expected, policy.connectionPermissions(31, manufacturer = "", brand = "", model = "POCO F5"))
        assertArrayEquals(
            arrayOf(Manifest.permission.BLUETOOTH_CONNECT, Manifest.permission.BLUETOOTH_SCAN),
            policy.connectionPermissions(31, manufacturer = "", brand = "", model = "Redmi"),
        )
    }
}
