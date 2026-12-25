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
package org.secu3.android.ui.settings

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import org.secu3.android.ui.compose.rememberBluetoothAssociationLauncher
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Alignment
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import org.secu3.android.ui.compose.FuelCalibrationDialog
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavBackStackEntry
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.CancellationException
import java.io.IOException
import org.secu3.android.ui.messages.UiMessageDuration
import org.secu3.android.connection.ConnectionNotificationPublisher
import org.secu3.android.R
import org.secu3.android.ui.MainActivity
import org.secu3.android.ui.compose.SecuComposeTheme

@Composable
internal fun SettingsRoute(
    entry: NavBackStackEntry,
    activity: MainActivity,
    onNavigateUp: () -> Unit,
    onOpenAbout: () -> Unit,
) {
    val viewModel: SettingsViewModel = viewModel(
        viewModelStoreOwner = entry,
        factory = activity.defaultViewModelProviderFactory,
        extras = entry.defaultViewModelCreationExtras,
    )
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val coroutineScope = rememberCoroutineScope()
    var state by remember(viewModel) { mutableStateOf(viewModel.state.value) }
    var dialog by remember(viewModel) { mutableStateOf(viewModel.dialog.value) }
    @Suppress("InlinedApi")
    val hasRuntimeNotificationPermission = {
        Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(activity, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
    }
    val hasConnectionNotificationAccess = {
        if (!hasRuntimeNotificationPermission() || !NotificationManagerCompat.from(activity).areNotificationsEnabled()) {
            false
        } else if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
            true
        } else {
            val channel = activity.getSystemService(android.app.NotificationManager::class.java)
                .getNotificationChannel(ConnectionNotificationPublisher.CHANNEL_ID)
            channel == null || channel.importance != android.app.NotificationManager.IMPORTANCE_NONE
        }
    }
    var notificationAccessGranted by remember(activity) { mutableStateOf(hasConnectionNotificationAccess()) }
    var autoLaunchPermissionGranted by remember(viewModel) { mutableStateOf(viewModel.hasAutoLaunchPermission()) }
    var autoLaunchPermissionDialog by rememberSaveable { mutableStateOf(false) }
    var notificationPermissionDialog by remember { mutableStateOf(false) }
    var notificationSettingsDialog by remember { mutableStateOf(false) }
    var openNotificationChannelSettings by remember { mutableStateOf(false) }
    val notificationPermissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        notificationAccessGranted = hasConnectionNotificationAccess()
        if (granted && notificationAccessGranted) activity.refreshConnectionNotification()
    }
    val autoLaunchPermissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        autoLaunchPermissionGranted = viewModel.hasAutoLaunchPermission()
        if (autoLaunchPermissionGranted) viewModel.setAutoLaunchEnabled(true)
    }
    val associateSavedDevice = rememberBluetoothAssociationLauncher(
        activity, viewModel.bluetoothSetup, viewModel::showBluetoothSetupError,
    ) { device ->
        if (device != null) viewModel.setBluetoothAutoLaunch(true)
    }
    val presencePermissions = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { grants ->
        if (grants.isNotEmpty() && grants.values.all { it }) viewModel.setBluetoothAutoLaunch(true, associateSavedDevice)
    }
    val requestNotificationPermission: () -> Unit = {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU || hasRuntimeNotificationPermission()) {
            notificationAccessGranted = hasConnectionNotificationAccess()
            openNotificationChannelSettings = true
            notificationSettingsDialog = true
        } else {
            coroutineScope.launch {
                try {
                    val requested = activity.userPrefs.settings.first().hasRequestedConnectionNotificationPermission
                    if (activity.shouldShowRequestPermissionRationale(Manifest.permission.POST_NOTIFICATIONS)) {
                        notificationPermissionDialog = true
                    } else if (requested) {
                        openNotificationChannelSettings = false
                        notificationSettingsDialog = true
                    } else {
                        activity.userPrefs.setConnectionNotificationPermissionRequested(true)
                        notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (failure: IOException) {
                    activity.uiMessageQueue.publish(R.string.preferences_storage_error, UiMessageDuration.LONG)
                }
            }
        }
    }
    LaunchedEffect(lifecycle, viewModel) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            launch { viewModel.state.collect { state = it } }
            launch { viewModel.dialog.collect { dialog = it } }
        }
    }
    LaunchedEffect(lifecycle, viewModel) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            viewModel.autoLaunchNotificationRequests.collect {
                if (!hasRuntimeNotificationPermission()) notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }
    androidx.compose.runtime.DisposableEffect(lifecycle, activity) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                val wasAllowed = notificationAccessGranted
                notificationAccessGranted = hasConnectionNotificationAccess()
                if (!wasAllowed && notificationAccessGranted) activity.refreshConnectionNotification()
                autoLaunchPermissionGranted = viewModel.hasAutoLaunchPermission()
            }
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }

    val loadedState = state
    if (loadedState == null) {
        SecuComposeTheme {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        }
        return
    }

    SecuComposeTheme {
        var calibrating by rememberSaveable { mutableStateOf(false) }
        if (calibrating) FuelCalibrationDialog(viewModel.tripComputer, loadedState.tripCorrection) {
            calibrating = false
        }
        SettingsContent(
            state = loadedState,
            onEditCalibration = { if (loadedState.tripCorrection != null) calibrating = true },
            dialog = dialog,
            onNavigateUp = onNavigateUp,
            onToggle = { key, value ->
                when {
                    key == R.string.pref_wakelock_key -> coroutineScope.launch {
                        try {
                            activity.onBackgroundWorkPreferenceChanged(value)
                            if (value && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !hasRuntimeNotificationPermission()) {
                                requestNotificationPermission()
                            }
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (failure: IOException) {
                            activity.uiMessageQueue.publish(R.string.preferences_storage_error, UiMessageDuration.LONG)
                        }
                    }
                    key == R.string.bluetooth_auto_launch -> {
                        val permissions = viewModel.bluetoothPermissions.connectionPermissions()
                        if (value && permissions.any { ContextCompat.checkSelfPermission(activity, it) != PackageManager.PERMISSION_GRANTED }) {
                            presencePermissions.launch(permissions)
                        } else viewModel.setBluetoothAutoLaunch(value, associateSavedDevice)
                    }
                    key == R.string.pref_auto_launch_key -> {
                        if (value && !viewModel.hasAutoLaunchPermission()) autoLaunchPermissionDialog = true
                        else viewModel.setAutoLaunchEnabled(value)
                    }
                    else -> viewModel.setBooleanPreference(key, value)
                }
            },
            autoLaunchPermissionGranted = autoLaunchPermissionGranted,
            onAutoLaunchPermission = { autoLaunchPermissionDialog = true },
            onEditRetries = { viewModel.showDialog(SettingsDialog.Retries) },
            onValidateRetries = viewModel::isValidRetries,
            onSaveRetries = viewModel::saveRetries,
            onSelectDialog = viewModel::showDialog,
            onDismissDialog = viewModel::dismissDialog,
            onShowAbout = onOpenAbout,
            onSelectAppearance = viewModel::setAppearanceMode,
            notificationAccessGranted = notificationAccessGranted,
            onConnectionNotifications = {
                if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU || hasRuntimeNotificationPermission()) {
                    notificationAccessGranted = hasConnectionNotificationAccess()
                    openNotificationChannelSettings = true
                    notificationSettingsDialog = true
                } else {
                    requestNotificationPermission()
                }
            },
            onEditFuelFlowPulsesPerLitre = {
                viewModel.showDialog(SettingsDialog.FuelFlowPulsesPerLitre)
            },
            onValidateFuelFlowPulsesPerLitre = viewModel::isValidFuelFlowPulsesPerLitre,
            onSaveFuelFlowPulsesPerLitre = viewModel::saveFuelFlowPulsesPerLitre,
            onSelectInjectionTimingMode = viewModel::setInjectionTimingMode,
        )
        if (autoLaunchPermissionDialog) {
            AlertDialog(
                onDismissRequest = { autoLaunchPermissionDialog = false },
                title = { Text(activity.getString(R.string.auto_launch_permission_title)) },
                text = { Text(activity.getString(R.string.auto_launch_permission_message)) },
                confirmButton = {
                    Button(onClick = {
                        autoLaunchPermissionDialog = false
                        val intent = Intent(
                            Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                            Uri.fromParts("package", activity.packageName, null),
                        )
                        try {
                            autoLaunchPermissionLauncher.launch(intent)
                        } catch (_: ActivityNotFoundException) {
                            viewModel.showAutoLaunchUnavailable()
                        } catch (_: SecurityException) {
                            viewModel.showAutoLaunchUnavailable()
                        }
                    }) { Text(activity.getString(R.string.auto_launch_permission_open_settings)) }
                },
                dismissButton = {
                    TextButton(onClick = { autoLaunchPermissionDialog = false }) {
                        Text(activity.getString(android.R.string.cancel))
                    }
                },
            )
        }
        if (notificationPermissionDialog) {
            AlertDialog(
                onDismissRequest = { notificationPermissionDialog = false },
                title = { Text(activity.getString(R.string.connection_notifications_rationale_title)) },
                text = { Text(activity.getString(R.string.connection_notifications_rationale_message)) },
                confirmButton = {
                    Button(onClick = {
                        notificationPermissionDialog = false
                        coroutineScope.launch {
                            try {
                                activity.userPrefs.setConnectionNotificationPermissionRequested(true)
                                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                            } catch (cancelled: CancellationException) {
                                throw cancelled
                            } catch (failure: IOException) {
                                activity.uiMessageQueue.publish(R.string.preferences_storage_error, UiMessageDuration.LONG)
                            }
                        }
                    }) { Text(activity.getString(R.string.connection_notifications_allow)) }
                },
                dismissButton = {
                    TextButton(onClick = { notificationPermissionDialog = false }) {
                        Text(activity.getString(android.R.string.cancel))
                    }
                },
            )
        }
        if (notificationSettingsDialog) {
            AlertDialog(
                onDismissRequest = { notificationSettingsDialog = false },
                title = { Text(activity.getString(R.string.connection_notifications_settings_title)) },
                text = { Text(activity.getString(R.string.connection_notifications_settings_message)) },
                confirmButton = {
                    Button(onClick = {
                        notificationSettingsDialog = false
                        val settingsIntent = if (openNotificationChannelSettings && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                            Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                                .putExtra(Settings.EXTRA_APP_PACKAGE, activity.packageName)
                        } else {
                            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
                                .setData(Uri.fromParts("package", activity.packageName, null))
                        }
                        activity.startActivity(settingsIntent)
                    }) { Text(activity.getString(R.string.connection_notifications_open_settings)) }
                },
                dismissButton = {
                    TextButton(onClick = { notificationSettingsDialog = false }) {
                        Text(activity.getString(android.R.string.cancel))
                    }
                },
            )
        }
    }
}
