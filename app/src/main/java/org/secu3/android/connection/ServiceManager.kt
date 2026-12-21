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
    private enum class State { STOPPED, STARTING, RUNNING }

    private var state = State.STOPPED
    private var stopAfterPromotion = false

    @Synchronized
    fun startForegroundService() {
        if (state == State.STARTING) {
            if (stopAfterPromotion) {
                stopAfterPromotion = false
                log("deferred_stop_cancelled")
            }
            return
        }

        if (state == State.RUNNING) return
        state = State.STARTING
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
                state = State.STOPPED
            }
        } catch (failure: Exception) {
            state = State.STOPPED
            throw failure
        }
    }

    @Synchronized
    fun stopService() {
        if (state == State.STARTING) {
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
        if (state != State.STARTING) return
        state = State.RUNNING
        log("foreground_started")
        if (stopAfterPromotion) {
            stopAfterPromotion = false
            stopPlatformService()
        }
    }

    @Synchronized
    internal fun onServiceDestroyed() {
        // A previous instance can be torn down while its replacement is starting.
        if (state == State.RUNNING) state = State.STOPPED
    }

    private fun serviceIntent() = Intent(context, SecuConnectionService::class.java)

    private fun stopPlatformService() {
        try {
            val stopped = context.stopService(serviceIntent())
            state = State.STOPPED
            if (stopped) log("stop_requested")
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
