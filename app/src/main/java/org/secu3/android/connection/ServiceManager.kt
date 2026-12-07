package org.secu3.android.connection

import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log
import com.google.firebase.crashlytics.FirebaseCrashlytics
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import org.secu3.android.BuildConfig

/** Sends Android service commands; connection policy stays in Secu3ConnectionManager. */
@Singleton
class ServiceManager @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    private var isStarting = false
    private var stopAfterPromotion = false

    @Synchronized
    fun startForegroundService() {
        if (isStarting) {
            if (stopAfterPromotion) {
                stopAfterPromotion = false
                log("deferred_stop_cancelled")
            }
            return
        }

        isStarting = true
        try {
            val intent = serviceIntent()
            val component = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
            if (component != null) {
                log("start_requested")
            } else {
                isStarting = false
            }
        } catch (failure: Exception) {
            isStarting = false
            throw failure
        }
    }

    @Synchronized
    fun stopService() {
        if (isStarting) {
            if (!stopAfterPromotion) {
                stopAfterPromotion = true
                log("stop_deferred")
            }
        } else {
            stopPlatformService()
        }
    }

    @Synchronized
    internal fun onForegroundStarted() {
        if (!isStarting) return
        isStarting = false
        log("foreground_started")
        if (stopAfterPromotion) {
            stopAfterPromotion = false
            stopPlatformService()
        }
    }

    private fun serviceIntent() = Intent(context, SecuConnectionService::class.java)

    private fun stopPlatformService() {
        try {
            if (context.stopService(serviceIntent())) log("stop_requested")
        } catch (failure: Exception) {
            Log.e(TAG, "Could not stop connection service", failure)
        }
    }

    private fun log(stage: String) {
        Log.d(TAG, stage)
        if (!BuildConfig.DEBUG) {
            runCatching { FirebaseCrashlytics.getInstance().log("connection_service $stage") }
                .onFailure { Log.w(TAG, "Could not log connection service stage", it) }
        }
    }

    private companion object { const val TAG = "ServiceManager" }
}
