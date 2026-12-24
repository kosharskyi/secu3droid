package org.secu3.android.domain.firmware

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.hardware.usb.UsbManager
import android.os.Build
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleService
import androidx.lifecycle.lifecycleScope
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.secu3.android.R
import org.secu3.android.connection.FirmwareFailure
import org.secu3.android.ui.MainActivity

@AndroidEntryPoint
internal class FirmwareFlashService : LifecycleService() {
    @Inject lateinit var session: FirmwareFlashSession

    private var lastStartId = 0
    private val notifications by lazy { getSystemService(NotificationManager::class.java)!! }
    private val detachReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) = session.reconcileAttachments()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        super.onStartCommand(intent, flags, startId)
        lastStartId = startId
        val request = session.takeTransfer(intent?.action)
        if (request == null) {
            if (session.state.value !is FlashState.Active) stopSelfResult(startId)
            return START_NOT_STICKY
        }

        lifecycleScope.launch {
            var wakeLock: PowerManager.WakeLock? = null
            try {
                val channel = NotificationChannel(CHANNEL, getString(R.string.start_firmware), NotificationManager.IMPORTANCE_LOW)
                notifications.createNotificationChannel(channel)
                val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE else 0
                ServiceCompat.startForeground(this@FirmwareFlashService, PROGRESS, notification(session.state.value), type)
                wakeLock = getSystemService(PowerManager::class.java)!!.newWakeLock(
                    PowerManager.PARTIAL_WAKE_LOCK, "Secu3droid:FirmwareFlash",
                )
                wakeLock.acquire(10 * 60_000L)
                ContextCompat.registerReceiver(
                    this@FirmwareFlashService, detachReceiver, IntentFilter(UsbManager.ACTION_USB_DEVICE_DETACHED),
                    ContextCompat.RECEIVER_EXPORTED,
                )
            } catch (_: RuntimeException) {
                session.serviceFailed()
                finishTransfer(wakeLock)
                return@launch
            }
            val progress = launch {
                session.state.collect {
                    if (it is FlashState.Active) {
                        post(PROGRESS, it)
                        delay(350)
                    }
                }
            }
            try {
                session.transfer(request, contentResolver)
            } finally {
                progress.cancel()
                unregisterReceiver(detachReceiver)
                finishTransfer(wakeLock)
            }
        }
        return START_NOT_STICKY
    }

    private fun finishTransfer(wakeLock: PowerManager.WakeLock?) {
        if (wakeLock?.isHeld == true) wakeLock.release()
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        if (!session.toolsVisible) post(RESULT, session.state.value)
        stopSelfResult(lastStartId)
    }

    private fun post(id: Int, state: FlashState) {
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return
        // A notification refresh must never interrupt a transfer.
        runCatching { notifications.notify(id, notification(state)) }
    }

    private fun notification(state: FlashState): Notification {
        val active = state is FlashState.Active
        val open = PendingIntent.getActivity(
            this, PROGRESS, Intent(this, MainActivity::class.java).setAction(SHOW_FIRMWARE),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val builder = NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_notification_connection)
            .setContentIntent(open)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setOngoing(active)
            .setAutoCancel(!active)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .setContentTitle(getString(R.string.start_firmware))
        fun progress(title: Int, pages: Int, total: Int): String {
            builder.setContentTitle(getString(title)).setProgress(total, pages, false)
            return getString(R.string.firmware_page_progress, pages, total, pages * 100 / total)
        }
        val text = when (state) {
            is FlashState.Reading -> progress(R.string.firmware_notification_read, state.pages, BootLoader.PAGE_COUNT)
            is FlashState.ReadingCalibrations -> progress(R.string.firmware_reading_calibrations, state.pages, state.total)
            is FlashState.Writing -> progress(R.string.firmware_notification_write, state.pages, BootLoader.APPLICATION_PAGES)
            FlashState.Opening -> getString(R.string.firmware_opening)
            FlashState.Starting -> getString(R.string.firmware_starting)
            FlashState.PreparingCalibrations -> getString(R.string.firmware_preparing_calibrations)
            FlashState.Exiting -> getString(R.string.firmware_exiting)
            FlashState.Saving -> getString(R.string.firmware_saving)
            FlashState.Saved -> getString(R.string.firmware_saved)
            FlashState.Written -> getString(R.string.firmware_written)
            FlashState.CalibrationFailed -> getString(R.string.firmware_calibration_failed)
            FlashState.ServiceFailed -> getString(R.string.firmware_service_failed)
            FlashState.SaveFailed -> getString(R.string.firmware_save_failed)
            is FlashState.WriteFailed -> when (state.stage) {
                FirmwareFailure.Operation -> getString(R.string.firmware_write_partial, state.pages, BootLoader.APPLICATION_PAGES)
                FirmwareFailure.Exit -> getString(R.string.firmware_write_exit_failed)
                FirmwareFailure.Open -> getString(R.string.firmware_read_device_error)
                else -> getString(R.string.firmware_start_failed)
            }
            is FlashState.ConnectionFailed -> getString(when (state.stage) {
                FirmwareFailure.Exit -> R.string.firmware_exit_failed
                FirmwareFailure.Start -> R.string.firmware_start_failed
                FirmwareFailure.Open -> R.string.firmware_read_device_error
                else -> R.string.firmware_read_failed
            })
            else -> getString(R.string.firmware_read_failed)
        }
        val expanded = if (active) "$text\n${getString(R.string.firmware_read_warning)}" else text
        return builder.setContentText(text).setStyle(NotificationCompat.BigTextStyle().bigText(expanded)).build()
    }

    companion object {
        const val SHOW_FIRMWARE = "org.secu3.android.SHOW_FIRMWARE"
        private const val CHANNEL = "firmware_flash"
        private const val PROGRESS = 6546
        private const val RESULT = 6545

        fun dismissResult(context: Context) {
            context.getSystemService(NotificationManager::class.java)?.cancel(RESULT)
        }
    }
}
