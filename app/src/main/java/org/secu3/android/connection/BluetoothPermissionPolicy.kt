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

import android.Manifest
import android.annotation.SuppressLint
import android.os.Build
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class BluetoothPermissionPolicy @Inject constructor() {
    @SuppressLint("InlinedApi")
    fun connectionPermissions(
        apiLevel: Int = Build.VERSION.SDK_INT,
        manufacturer: String = Build.MANUFACTURER,
        brand: String = Build.BRAND,
        model: String = Build.MODEL,
    ): Array<String> {
        if (apiLevel < 31) return arrayOf(Manifest.permission.BLUETOOTH)
        val permissions = arrayOf(Manifest.permission.BLUETOOTH_CONNECT, Manifest.permission.BLUETOOTH_SCAN)
        return if (apiLevel == 31 && isXiaomiDevice(manufacturer, brand, model)) {
            permissions + Manifest.permission.BLUETOOTH
        } else permissions
    }

    private fun isXiaomiDevice(manufacturer: String, brand: String, model: String): Boolean =
        manufacturer.equals("Xiaomi", ignoreCase = true) ||
            brand.equals("Xiaomi", ignoreCase = true) ||
            brand.equals("POCO", ignoreCase = true) ||
            model.contains("POCO", ignoreCase = true)
}
