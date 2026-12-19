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
