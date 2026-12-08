package org.secu3.android.autolaunch

import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings
import android.util.Log
import androidx.core.content.ContextCompat
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.IOException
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
) {
    private val preferenceUpdate = Mutex()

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

    internal suspend fun onBootCompleted() {
        if (!isEnabled()) return
        startMonitoring()
        openApp()
    }

    internal suspend fun onPowerConnected() {
        if (isEnabled()) openApp()
    }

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

    private fun openApp() {
        try {
            context.startActivity(Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (failure: SecurityException) {
            Log.w(TAG, "Cannot open Secu3droid automatically", failure)
        }
    }

    private companion object {
        const val TAG = "AutoLaunchController"
    }
}
