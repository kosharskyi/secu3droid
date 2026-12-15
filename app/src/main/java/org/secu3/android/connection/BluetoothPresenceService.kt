package org.secu3.android.connection

import android.companion.CompanionDeviceManager
import android.companion.CompanionDeviceService
import android.companion.DevicePresenceEvent
import android.os.Build
import android.util.Log
import androidx.annotation.RequiresApi
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject
import java.io.IOException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import org.secu3.android.autolaunch.AutoLaunchController

@AndroidEntryPoint
@RequiresApi(Build.VERSION_CODES.S)
class BluetoothPresenceService : CompanionDeviceService() {
    @Inject lateinit var autoLaunchController: AutoLaunchController

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @Deprecated("Required to receive presence callbacks on Android 12 and 12L")
    @Suppress("DEPRECATION")
    override fun onDeviceAppeared(address: String) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) onBluetoothConnected(address)
    }

    @Deprecated("Required by the Android 12 service contract")
    override fun onDeviceDisappeared(address: String) = Unit

    @Deprecated("Required to receive presence callbacks on Android 13 through 15")
    @Suppress("DEPRECATION")
    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    override fun onDeviceAppeared(associationInfo: android.companion.AssociationInfo) {
        if (Build.VERSION.SDK_INT < 36) associationInfo.deviceMacAddress?.toString()?.let(::onBluetoothConnected)
    }

    @Suppress("DEPRECATION")
    @RequiresApi(Build.VERSION_CODES.BAKLAVA)
    override fun onDevicePresenceEvent(event: DevicePresenceEvent) {
        if (event.event != DevicePresenceEvent.EVENT_BT_CONNECTED && event.event != DevicePresenceEvent.EVENT_BLE_APPEARED) return
        val manager = getSystemService(COMPANION_DEVICE_SERVICE) as? CompanionDeviceManager ?: return
        runCatching {
            manager.myAssociations.firstOrNull { it.id == event.associationId }
                ?.deviceMacAddress?.toString()
        }.getOrNull()?.let(::onBluetoothConnected)
    }

    private fun onBluetoothConnected(address: String) {
        scope.launch {
            try {
                autoLaunchController.onBluetoothPresent(address)
            } catch (failure: IOException) {
                Log.w(TAG, "Could not prepare an automatic Bluetooth connection", failure)
            }
        }
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    private companion object {
        const val TAG = "BluetoothPresenceService"
    }
}
