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

import android.app.AppOpsManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import dagger.hilt.android.AndroidEntryPoint
import java.io.IOException
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import org.secu3.android.R
import org.secu3.android.utils.prefs.UserPrefs

@AndroidEntryPoint
class AutoLaunchService : Service() {
    @Inject lateinit var autoLaunch: AutoLaunchController
    @Inject lateinit var userPrefs: UserPrefs

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var settingsJob: Job? = null
    private var request: String? = null
    private var foreground = false
    private var receiverRegistered = false
    private var watchingPermission = false
    private val overlayPermissionListener = AppOpsManager.OnOpChangedListener { _, _ ->
        scope.launch {
            if (!autoLaunch.hasLaunchPermission()) {
                request?.let(autoLaunch.monitoring::stop)
                stopSelf()
            }
        }
    }
    private val powerReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action != Intent.ACTION_POWER_CONNECTED) return
            scope.launch {
                try {
                    autoLaunch.onPowerConnected()
                } catch (failure: IOException) {
                    Log.w(TAG, "Cannot read auto-launch preference on charger connection", failure)
                }
            }
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // Android can recreate a sticky service without the original intent.
        val attempt = intent?.getStringExtra(AutoLaunchController.EXTRA_MONITOR_REQUEST)
            ?: autoLaunch.monitoring.stickyRequest()
        settingsJob?.cancel()
        request = attempt
        try {
            if (!receiverRegistered) registerMonitoring()
        } catch (failure: RuntimeException) {
            Log.w(TAG, "Cannot initialize charger monitoring", failure)
            autoLaunch.monitoring.failed(attempt)
            releaseMonitoring()
            stopSelf(startId)
            return START_NOT_STICKY
        }

        settingsJob = scope.launch {
            if (autoLaunch.hasLaunchPermission()) {
                userPrefs.observeSettings { failure ->
                    Log.w(TAG, "Cannot read auto-launch preference while monitoring the charger", failure)
                }.first { settings ->
                    val enabled = settings.isPowerLaunchEnabled && autoLaunch.hasLaunchPermission()
                    if (enabled) autoLaunch.monitoring.ready(attempt)
                    !enabled
                }
            }
            autoLaunch.monitoring.stop(attempt)
            stopSelf(startId)
        }
        return START_STICKY
    }

    private fun registerMonitoring() {
        val serviceType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
        } else {
            0
        }
        ServiceCompat.startForeground(this, NOTIFICATION_ID, notification(), serviceType)
        foreground = true
        ContextCompat.registerReceiver(
            this,
            powerReceiver,
            IntentFilter(Intent.ACTION_POWER_CONNECTED),
            ContextCompat.RECEIVER_NOT_EXPORTED,
        )
        receiverRegistered = true
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            getSystemService(AppOpsManager::class.java).startWatchingMode(
                AppOpsManager.OPSTR_SYSTEM_ALERT_WINDOW, packageName, overlayPermissionListener,
            )
            watchingPermission = true
        }
    }

    override fun onDestroy() {
        scope.cancel()
        // Expected stops and initialization failures already retired this request.
        request?.let(autoLaunch.monitoring::failed)
        releaseMonitoring()
        super.onDestroy()
    }

    private fun releaseMonitoring() {
        if (receiverRegistered) {
            unregisterReceiver(powerReceiver)
            receiverRegistered = false
        }
        if (watchingPermission) {
            getSystemService(AppOpsManager::class.java).stopWatchingMode(overlayPermissionListener)
            watchingPermission = false
        }
        if (foreground) {
            ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
            foreground = false
        }
    }

    private fun notification(): Notification {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            getSystemService(NotificationManager::class.java).createNotificationChannel(
                NotificationChannel(CHANNEL_ID, getString(R.string.pref_auto_launch_title), NotificationManager.IMPORTANCE_LOW),
            )
        }
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification_auto_launch)
            .setContentTitle(getString(R.string.app_name))
            .setContentText(getString(R.string.auto_launch_notification))
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setOngoing(true)
            .build()
    }

    private companion object {
        const val TAG = "AutoLaunchService"
        const val CHANNEL_ID = "auto_launch"
        const val NOTIFICATION_ID = 6544
    }
}
