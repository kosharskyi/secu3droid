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
package org.secu3.android.ui.compose

import android.app.Activity
import android.bluetooth.BluetoothDevice
import android.companion.CompanionDeviceManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import android.content.Intent
import android.location.LocationManager
import android.provider.Settings
import androidx.core.location.LocationManagerCompat
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CancellationException
import org.secu3.android.connection.BluetoothDeviceSetup

@Composable
internal fun rememberBluetoothAssociationLauncher(
    activity: Activity,
    setup: BluetoothDeviceSetup,
    onError: () -> Unit,
    onTimeout: () -> Unit = onError,
    onSelection: (BluetoothDevice?) -> Unit,
): (String?) -> Unit {
    val selection by rememberUpdatedState(onSelection)
    val error by rememberUpdatedState(onError)
    val timeout by rememberUpdatedState(onTimeout)
    var preparing by rememberSaveable { mutableStateOf(false) }
    var launched by rememberSaveable { mutableStateOf(false) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { result ->
        launched = false
        val device = if (result.resultCode == Activity.RESULT_OK) setup.selectedDevice(result.data) else null
        if (device == null) {
            when {
                result.resultCode == Activity.RESULT_CANCELED -> Unit
                Build.VERSION.SDK_INT >= 34 && result.resultCode == CompanionDeviceManager.RESULT_USER_REJECTED -> Unit
                Build.VERSION.SDK_INT >= 34 && result.resultCode == CompanionDeviceManager.RESULT_DISCOVERY_TIMEOUT -> timeout()
                else -> error()
            }
        }
        selection(device)
    }
    var filterAddress by rememberSaveable { mutableStateOf<String?>(null) }
    var waitingForLocation by rememberSaveable { mutableStateOf(false) }
    fun locationEnabled() = activity.getSystemService(LocationManager::class.java)?.let {
        LocationManagerCompat.isLocationEnabled(it)
    } == true
    val location = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        waitingForLocation = false
        preparing = locationEnabled()
    }
    LaunchedEffect(preparing) {
        if (preparing) {
            try {
                when (val result = setup.requestAssociation(activity, filterAddress)) {
                    is BluetoothDeviceSetup.AssociationResult.Choose -> {
                        launcher.launch(IntentSenderRequest.Builder(result.sender).build())
                        launched = true
                    }
                    is BluetoothDeviceSetup.AssociationResult.Selected -> selection(result.device)
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                error()
            }
            preparing = false
        }
    }
    return { address ->
        if (!launched && !preparing && !waitingForLocation) {
            filterAddress = address
            if (locationEnabled()) preparing = true
            else {
                waitingForLocation = true
                try {
                    location.launch(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS))
                } catch (_: android.content.ActivityNotFoundException) {
                    waitingForLocation = false
                    error()
                }
            }
        }
    }
}
