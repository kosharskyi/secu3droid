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
internal class FirmwareTransferService : LifecycleService() {
    @Inject lateinit var session: FirmwareTransferSession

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
            if (session.state.value !is FirmwareTransferState.Active) stopSelfResult(startId)
            return START_NOT_STICKY
        }

        lifecycleScope.launch {
            var wakeLock: PowerManager.WakeLock? = null
            try {
                val channel = NotificationChannel(CHANNEL, getString(R.string.start_firmware), NotificationManager.IMPORTANCE_LOW)
                notifications.createNotificationChannel(channel)
                val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE else 0
                ServiceCompat.startForeground(this@FirmwareTransferService, PROGRESS, notification(session.state.value), type)
                wakeLock = getSystemService(PowerManager::class.java)!!.newWakeLock(
                    PowerManager.PARTIAL_WAKE_LOCK, "Secu3droid:FirmwareTransfer",
                )
                wakeLock.acquire(10 * 60_000L)
                ContextCompat.registerReceiver(
                    this@FirmwareTransferService, detachReceiver, IntentFilter(UsbManager.ACTION_USB_DEVICE_DETACHED),
                    ContextCompat.RECEIVER_EXPORTED,
                )
            } catch (_: RuntimeException) {
                session.serviceFailed()
                finishTransfer(wakeLock)
                return@launch
            }
            val progress = launch {
                session.state.collect {
                    if (it is FirmwareTransferState.Active) {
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

    private fun post(id: Int, state: FirmwareTransferState) {
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return
        // A notification refresh must never interrupt a transfer.
        runCatching { notifications.notify(id, notification(state)) }
    }

    private fun notification(state: FirmwareTransferState): Notification {
        val active = state is FirmwareTransferState.Active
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
        fun progress(title: Int, completed: Int, total: Int, text: Int = R.string.firmware_page_progress): String {
            builder.setContentTitle(getString(title)).setProgress(total, completed, false)
            return getString(text, completed, total, completed * 100 / total)
        }
        fun eeprom(title: Int, value: BootLoader.EepromProgress?, pending: Int): String = when (value) {
            null -> getString(title)
            is BootLoader.EepromProgress.Blocks -> progress(
                title, value.verified, BootLoader.EEPROM_BLOCK_COUNT, R.string.firmware_block_progress,
            )
            is BootLoader.EepromProgress.Classic -> progress(
                title, value.bytes, FirmwareMemory.Eeprom.size, if (value.confirmed) R.string.firmware_verified_bytes else pending,
            )
        }
        val text = when (state) {
            is FirmwareTransferState.Reading -> progress(R.string.firmware_notification_read, state.pages, BootLoader.PAGE_COUNT)
            is FirmwareTransferState.ReadingEeprom -> eeprom(R.string.firmware_reading_eeprom, state.progress, R.string.firmware_received_bytes)
            is FirmwareTransferState.WritingEeprom -> if (state.progress == null) getString(R.string.firmware_eeprom_probing)
                else eeprom(R.string.firmware_writing_eeprom, state.progress, R.string.firmware_sent_bytes)
            is FirmwareTransferState.ReadingCalibrations -> progress(R.string.firmware_reading_calibrations, state.pages, state.total)
            is FirmwareTransferState.Writing -> progress(R.string.firmware_notification_write, state.pages, BootLoader.APPLICATION_PAGES)
            FirmwareTransferState.Opening -> getString(R.string.firmware_opening)
            FirmwareTransferState.Starting -> getString(R.string.firmware_starting)
            FirmwareTransferState.PreparingCalibrations -> getString(R.string.firmware_preparing_calibrations)
            is FirmwareTransferState.Exiting -> getString(R.string.firmware_exiting)
            is FirmwareTransferState.Saving -> getString(R.string.firmware_saving, state.memory.label)
            FirmwareTransferState.ReadIntoEditor -> getString(R.string.editor_read_success)
            is FirmwareTransferState.ConfirmCopy -> getString(R.string.firmware_incompatible)
            FirmwareTransferState.InvalidEditorImage -> getString(R.string.editor_read_invalid)
            is FirmwareTransferState.Saved -> getString(R.string.firmware_saved, state.memory.label)
            is FirmwareTransferState.Written -> getString(R.string.firmware_written, state.memory.label)
            FirmwareTransferState.EepromWriteFailed.Probe -> getString(R.string.firmware_eeprom_probe_failed)
            FirmwareTransferState.EepromWriteFailed.Blocks -> getString(R.string.firmware_eeprom_partial)
            FirmwareTransferState.EepromWriteFailed.Classic -> getString(R.string.firmware_eeprom_unconfirmed)
            FirmwareTransferState.EepromWriteFailed.Exit -> getString(R.string.firmware_eeprom_exit_failed)
            FirmwareTransferState.CalibrationFailed -> getString(R.string.firmware_calibration_failed)
            FirmwareTransferState.ServiceFailed -> getString(R.string.firmware_service_failed)
            is FirmwareTransferState.SaveFailed -> getString(R.string.firmware_save_failed, state.memory.label)
            is FirmwareTransferState.WriteFailed -> when (state.stage) {
                FirmwareFailure.Operation -> getString(R.string.firmware_write_partial, state.pages, BootLoader.APPLICATION_PAGES)
                FirmwareFailure.Exit -> getString(R.string.firmware_write_exit_failed)
                FirmwareFailure.Open -> getString(R.string.firmware_read_device_error)
                else -> getString(R.string.firmware_start_failed)
            }
            is FirmwareTransferState.ReadFailed -> when (state.stage) {
                FirmwareFailure.Exit -> getString(R.string.firmware_exit_failed)
                FirmwareFailure.Start -> getString(R.string.firmware_start_failed)
                FirmwareFailure.Open -> getString(R.string.firmware_read_device_error)
                else -> getString(R.string.firmware_read_failed, state.memory.label)
            }
            else -> getString(R.string.start_firmware)
        }
        val expanded = if (active && state !is FirmwareTransferState.Saving) "$text\n${getString(R.string.firmware_read_warning)}" else text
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
