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
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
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
    internal val monitoring = ChargerMonitoring(CoroutineScope(Dispatchers.Default)) {
        Log.w(TAG, "Charger monitoring did not confirm readiness within 10 seconds")
    }
    val monitoringState = monitoring.state
    private val preferenceUpdate = Mutex()

    private data class ScreenWake(val token: String, val fromBoot: Boolean)
    private var pendingWake: ScreenWake? = null
    private val autoConnection = Mutex()

    fun hasLaunchPermission(): Boolean = Build.VERSION.SDK_INT < Build.VERSION_CODES.Q ||
        Settings.canDrawOverlays(context)

    internal suspend fun resetAutoLaunchSettings() = preferenceUpdate.withLock {
        userPrefs.resetAutoLaunchSettings()
        monitoring.stop()
    }

    suspend fun setBootLaunchEnabled(enabled: Boolean): Boolean = preferenceUpdate.withLock {
        if (enabled && !hasLaunchPermission()) return@withLock false
        userPrefs.setBootLaunchEnabled(enabled)
        true
    }

    /** The result describes acceptance of the preference. The service reports readiness separately. */
    suspend fun setPowerLaunchEnabled(enabled: Boolean): Boolean = preferenceUpdate.withLock {
        if (enabled && !hasLaunchPermission()) return@withLock false

        userPrefs.setPowerLaunchEnabled(enabled)
        if (enabled) startMonitoring() else monitoring.stop()
        true
    }

    internal suspend fun retryMonitoring() = preferenceUpdate.withLock {
        if (userPrefs.settings.first().isPowerLaunchEnabled && hasLaunchPermission()) startMonitoring()
        else monitoring.stop()
    }

    internal suspend fun onAppResumed() {
        try {
            retryMonitoring()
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

    internal suspend fun onBootCompleted() = autoConnection.withLock {
        preferenceUpdate.withLock {
            val settings = userPrefs.settings.first()
            if (hasLaunchPermission()) {
                if (settings.isPowerLaunchEnabled) startMonitoring()
                if (settings.isBootLaunchEnabled) openApp(fromBoot = true)
            }
        }
    }

    internal suspend fun onPowerConnected() = autoConnection.withLock {
        val settings = userPrefs.settings.first()
        if (!settings.isPowerLaunchEnabled || !hasLaunchPermission()) return@withLock
        openApp(fromBoot = false)

        // A foreground connection entry handles USB and Bluetooth after launch.
        if (!settings.isBackgroundWorkEnabled || !settings.isAutoConnectEnabled || connections.isConnectionRunning) return@withLock
        val address = BluetoothDeviceAddress.normalize(settings.bluetoothDeviceAddress) ?: return@withLock
        if (canConnect()) connections.startBtConnection(address)
    }

    internal suspend fun consumeScreenWake(token: String): UserPrefs.Settings? = autoConnection.withLock {
        val wake = pendingWake?.takeIf { it.token == token } ?: return@withLock null
        pendingWake = null
        val settings = userPrefs.settings.first()
        val enabled = if (wake.fromBoot) settings.isBootLaunchEnabled else settings.isPowerLaunchEnabled
        settings.takeIf { enabled && hasLaunchPermission() }
    }

    private suspend fun canConnect(): Boolean =
        permissions.connectionPermissions().all {
            context.checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED
        } && bluetoothSetup.isEnabled && bluetoothSetup.savedBondedDevice() != null

    private fun startMonitoring() {
        val request = monitoring.begin() ?: return
        try {
            val intent = Intent(context, AutoLaunchService::class.java).putExtra(EXTRA_MONITOR_REQUEST, request)
            ContextCompat.startForegroundService(context, intent)
        } catch (failure: RuntimeException) {
            if (failure !is IllegalStateException && failure !is SecurityException) throw failure
            Log.w(TAG, "Cannot start charger monitoring", failure)
            monitoring.failed(request)
        }
    }

    private fun openApp(fromBoot: Boolean) {
        val wake = ScreenWake(UUID.randomUUID().toString(), fromBoot)
        pendingWake = wake
        try {
            val intent = Intent(context, MainActivity::class.java)
                .setAction(ACTION_OPEN_APP)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                .putExtra(EXTRA_SCREEN_WAKE, wake.token)
            context.startActivity(intent)
        } catch (failure: SecurityException) {
            pendingWake = null
            Log.w(TAG, "Cannot open Secu3droid automatically", failure)
        }
    }

    internal companion object {
        const val EXTRA_MONITOR_REQUEST = "monitor_request"
        const val ACTION_OPEN_APP = "org.secu3.android.OPEN_APP"
        const val EXTRA_SCREEN_WAKE = "org.secu3.android.SCREEN_WAKE"
        const val TAG = "AutoLaunchController"
    }
}

enum class MonitoringState { Stopped, Starting, Running, Failed }

/** One process-local request owns the timeout and all subsequent service callbacks. */
internal class ChargerMonitoring(
    private val scope: CoroutineScope,
    private val timeoutMillis: Long = 10_000,
    private val onTimeout: () -> Unit,
) {
    private val status = MutableStateFlow(MonitoringState.Stopped)
    val state = status.asStateFlow()
    private var current: String? = null
    private var timeout: Job? = null

    @Synchronized fun begin(): String? {
        if (status.value == MonitoringState.Starting || status.value == MonitoringState.Running) return null
        val request = UUID.randomUUID().toString()
        current = request
        status.value = MonitoringState.Starting
        timeout = scope.launch {
            delay(timeoutMillis)
            synchronized(this@ChargerMonitoring) {
                if (request == current && status.value == MonitoringState.Starting) {
                    // A slow service can still confirm this attempt until a retry supersedes it.
                    status.value = MonitoringState.Failed
                    onTimeout()
                }
            }
        }
        return request
    }

    // A sticky restart can race an explicit start from Activity resume.
    @Synchronized fun stickyRequest(): String = current ?: checkNotNull(begin())

    @Synchronized fun ready(request: String) {
        if (request != current) return
        timeout?.cancel()
        status.value = MonitoringState.Running
    }

    @Synchronized fun failed(request: String) {
        if (request != current) return
        timeout?.cancel()
        current = null
        status.value = MonitoringState.Failed
    }

    @Synchronized fun stop(request: String? = null) {
        if (request != null && request != current) return
        timeout?.cancel()
        current = null
        status.value = MonitoringState.Stopped
    }
}
