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

import android.app.KeyguardManager
import android.content.pm.PackageManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings
import android.util.Log
import androidx.core.content.ContextCompat
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.IOException
import java.util.UUID
import org.secu3.android.connection.BluetoothDeviceAddress
import org.secu3.android.connection.BluetoothDeviceSetup
import org.secu3.android.connection.BluetoothPermissionPolicy
import org.secu3.android.connection.Secu3ConnectionManager
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.secu3.android.ui.MainActivity
import org.secu3.android.utils.prefs.UserPrefs

@Singleton
class AutoLaunchController @Inject constructor(
    @ApplicationContext private val context: Context,
    private val userPrefs: UserPrefs,
    private val bluetoothSetup: BluetoothDeviceSetup,
    private val permissions: BluetoothPermissionPolicy,
    private val connections: Secu3ConnectionManager,
) {
    private val preferenceUpdate = Mutex()

    private data class PendingConnection(val token: String, val address: String)
    private var pending: PendingConnection? = null
    private var wakeToken: String? = null
    private val autoConnection = Mutex()

    fun hasLaunchPermission(): Boolean = Build.VERSION.SDK_INT < Build.VERSION_CODES.Q ||
        Settings.canDrawOverlays(context)

    internal suspend fun resetAutoLaunchSettings() = preferenceUpdate.withLock {
        userPrefs.resetAutoLaunchSettings()
    }

    suspend fun setBootLaunchEnabled(enabled: Boolean): Boolean = preferenceUpdate.withLock {
        if (enabled && !hasLaunchPermission()) return@withLock false
        userPrefs.setBootLaunchEnabled(enabled)
        true
    }

    suspend fun setPowerLaunchEnabled(enabled: Boolean): Boolean = preferenceUpdate.withLock {
        if (enabled && !hasLaunchPermission()) return@withLock false

        userPrefs.setPowerLaunchEnabled(enabled)
        if (enabled && !startMonitoring()) {
            userPrefs.setPowerLaunchEnabled(false)
            return@withLock false
        }
        true
    }

    internal suspend fun onAppResumed() = preferenceUpdate.withLock {
        try {
            if (userPrefs.settings.first().isPowerLaunchEnabled && hasLaunchPermission()) startMonitoring()
        } catch (failure: IOException) {
            Log.w(TAG, "Cannot restore charger monitoring", failure)
        }
        try {
            bluetoothSetup.stopLegacyPresenceObservation()
        } catch (failure: IOException) {
            Log.w(TAG, "Cannot clear legacy Bluetooth observation", failure)
        }
    }

    internal suspend fun connectOnStart(onBluetoothUnavailable: () -> Unit) = autoConnection.withLock {
        if (connections.isConnectionRunning || connections.automaticConnectionCancelled) return@withLock
        val settings = userPrefs.settings.first()
        if (!settings.isAutoConnectEnabled) return@withLock
        val address = BluetoothDeviceAddress.normalize(settings.bluetoothDeviceAddress) ?: return@withLock
        if (canConnect()) connections.startBtConnection(address)
        else onBluetoothUnavailable()
    }

    internal suspend fun onBootCompleted() {
        val settings = userPrefs.settings.first()
        if (!hasLaunchPermission()) return
        if (settings.isPowerLaunchEnabled) startMonitoring()
        if (settings.isBootLaunchEnabled) openApp()
    }

    internal suspend fun onPowerConnected() = autoConnection.withLock {
        val settings = userPrefs.settings.first()
        if (settings.isPowerLaunchEnabled && hasLaunchPermission()) {
            launchForDevice(settings)
        }
    }

    private suspend fun launchForDevice(settings: UserPrefs.Settings) {
        // Wake independently of adapter availability. A visible connection entry can use USB
        // or Bluetooth, while a background Bluetooth start still requires its own opt-in.
        wakeToken = if (settings.shouldWakeScreen) UUID.randomUUID().toString() else null
        if (settings.shouldWakeScreen) {
            pending = null
            openApp(wake = wakeToken)
            if (!settings.isBackgroundWorkEnabled || !settings.isAutoConnectEnabled) return
        }
        if (!settings.isAutoConnectEnabled) {
            openApp()
            return
        }
        val openNormally = !settings.shouldWakeScreen &&
            context.getSystemService(KeyguardManager::class.java)?.isKeyguardLocked == false
        val address = BluetoothDeviceAddress.normalize(settings.bluetoothDeviceAddress)
        if (address == null || connections.isConnectionRunning || !canConnect()) {
            if (openNormally) openApp()
            return
        }
        if (settings.isBackgroundWorkEnabled) {
            if (openNormally) openApp()
            connections.startBtConnection(address)
        } else if (openNormally) {
            val request = PendingConnection(UUID.randomUUID().toString(), address)
            pending = request
            openApp(request.token)
        }
    }

    internal suspend fun consumeScreenWake(token: String): UserPrefs.Settings? = autoConnection.withLock {
        if (wakeToken != token) return@withLock null
        wakeToken = null
        userPrefs.settings.first().takeIf { it.shouldWakeScreen && hasLaunchPermission() }
    }

    internal suspend fun onAutomaticLaunchResumed(token: String) = autoConnection.withLock {
        val request = pending?.takeIf { it.token == token } ?: return@withLock
        val settings = userPrefs.settings.first()
        val launchEnabled = settings.isPowerLaunchEnabled && hasLaunchPermission()
        if (settings.isAutoConnectEnabled && launchEnabled &&
            BluetoothDeviceAddress.matches(request.address, settings.bluetoothDeviceAddress) && canConnect()
        ) {
            connections.startBtConnection(request.address)
        }
        pending = null
    }

    private suspend fun canConnect(): Boolean =
        permissions.connectionPermissions().all {
            context.checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED
        } && bluetoothSetup.isEnabled && bluetoothSetup.savedBondedDevice() != null

    private fun startMonitoring(): Boolean {
        try {
            ContextCompat.startForegroundService(context, Intent(context, AutoLaunchService::class.java))
            return true
        } catch (failure: IllegalStateException) {
            Log.w(TAG, "Cannot start charger monitoring", failure)
        } catch (failure: SecurityException) {
            Log.w(TAG, "Cannot start charger monitoring", failure)
        }
        return false
    }

    private fun openApp(token: String? = null, wake: String? = null) {
        try {
            val intent = Intent(context, MainActivity::class.java)
                .setAction(ACTION_OPEN_APP)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            if (token != null) intent.putExtra(EXTRA_CONNECTION_REQUEST, token)
            if (wake != null) intent.putExtra(EXTRA_SCREEN_WAKE, wake)
            context.startActivity(intent)
        } catch (failure: SecurityException) {
            Log.w(TAG, "Cannot open Secu3droid automatically", failure)
        }
    }

    internal companion object {
        const val ACTION_OPEN_APP = "org.secu3.android.OPEN_APP"
        const val EXTRA_SCREEN_WAKE = "org.secu3.android.SCREEN_WAKE"
        const val EXTRA_CONNECTION_REQUEST = "org.secu3.android.AUTO_CONNECTION_REQUEST"
        const val TAG = "AutoLaunchController"
    }
}
