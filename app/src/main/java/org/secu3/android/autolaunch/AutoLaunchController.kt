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

    private data class PendingConnection(val token: String, val address: String, val fromPower: Boolean)
    private var pending: PendingConnection? = null
    private val autoConnection = Mutex()

    fun hasLaunchPermission(): Boolean = Build.VERSION.SDK_INT < Build.VERSION_CODES.Q ||
        Settings.canDrawOverlays(context)

    suspend fun setEnabled(enabled: Boolean): Boolean = preferenceUpdate.withLock {
        if (enabled && !hasLaunchPermission()) return@withLock false

        userPrefs.setAutoLaunchEnabled(enabled)
        if (enabled && !startMonitoring()) {
            userPrefs.setAutoLaunchEnabled(false)
            return@withLock false
        }
        true
    }

    internal suspend fun onAppResumed() = preferenceUpdate.withLock {
        try {
            if (isEnabled()) startMonitoring()
        } catch (failure: IOException) {
            Log.w(TAG, "Cannot restore charger monitoring", failure)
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
        if (!isEnabled()) return
        startMonitoring()
        openApp()
    }

    internal suspend fun onPowerConnected() = autoConnection.withLock {
        val settings = userPrefs.settings.first()
        if (settings.isAutoLaunchEnabled && hasLaunchPermission()) {
            if (settings.isAutoConnectEnabled) launchForDevice(settings, fromPower = true)
            else openApp()
        }
    }

    internal suspend fun onBluetoothPresent(address: String) = autoConnection.withLock {
        val settings = userPrefs.settings.first()
        if (settings.isBluetoothAutoLaunchEnabled && BluetoothDeviceAddress.matches(address, settings.bluetoothDeviceAddress)) {
            launchForDevice(settings, fromPower = false)
        }
    }

    private suspend fun launchForDevice(settings: UserPrefs.Settings, fromPower: Boolean) {
        val unlocked = context.getSystemService(KeyguardManager::class.java)?.isKeyguardLocked == false
        val address = BluetoothDeviceAddress.normalize(settings.bluetoothDeviceAddress)
        if (address == null || connections.isConnectionRunning || !canConnect()) {
            if (fromPower && unlocked) openApp()
            return
        }
        if (settings.isWakeLockEnabled) {
            if (unlocked) openApp()
            connections.startBtConnection(address)
        } else if (unlocked) {
            val request = PendingConnection(UUID.randomUUID().toString(), address, fromPower)
            pending = request
            openApp(request.token)
        }
    }

    internal suspend fun onAutomaticLaunchResumed(token: String) = autoConnection.withLock {
        val request = pending?.takeIf { it.token == token } ?: return@withLock
        val settings = userPrefs.settings.first()
        val enabled = if (request.fromPower) settings.isAutoLaunchEnabled && settings.isAutoConnectEnabled && hasLaunchPermission()
            else settings.isBluetoothAutoLaunchEnabled
        if (enabled && BluetoothDeviceAddress.matches(request.address, settings.bluetoothDeviceAddress) && canConnect()) {
            connections.startBtConnection(request.address)
        }
        pending = null
    }

    private suspend fun canConnect(): Boolean =
        permissions.connectionPermissions(systemPicker = true).all {
            context.checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED
        } && bluetoothSetup.isEnabled && bluetoothSetup.savedBondedDevice() != null

    private suspend fun isEnabled(): Boolean = userPrefs.settings.first().isAutoLaunchEnabled && hasLaunchPermission()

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

    private fun openApp(token: String? = null) {
        try {
            val intent = Intent(context, MainActivity::class.java)
                .setAction(ACTION_OPEN_APP)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            if (token != null) intent.putExtra(EXTRA_CONNECTION_REQUEST, token)
            context.startActivity(intent)
        } catch (failure: SecurityException) {
            Log.w(TAG, "Cannot open Secu3droid automatically", failure)
        }
    }

    internal companion object {
        const val ACTION_OPEN_APP = "org.secu3.android.OPEN_APP"
        const val EXTRA_CONNECTION_REQUEST = "org.secu3.android.AUTO_CONNECTION_REQUEST"
        const val TAG = "AutoLaunchController"
    }
}
