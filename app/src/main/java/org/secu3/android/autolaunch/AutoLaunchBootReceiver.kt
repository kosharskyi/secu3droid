package org.secu3.android.autolaunch

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import dagger.hilt.android.AndroidEntryPoint
import java.io.IOException
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

@AndroidEntryPoint
class AutoLaunchBootReceiver : BroadcastReceiver() {
    @Inject lateinit var autoLaunch: AutoLaunchController

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED) return

        val pending = goAsync()
        CoroutineScope(Dispatchers.Main).launch {
            try {
                withTimeoutOrNull(5_000) { autoLaunch.onBootCompleted() }
            } catch (failure: IOException) {
                Log.w("AutoLaunchBootReceiver", "Cannot read auto-launch preference at boot", failure)
            } finally {
                pending.finish()
            }
        }
    }
}
