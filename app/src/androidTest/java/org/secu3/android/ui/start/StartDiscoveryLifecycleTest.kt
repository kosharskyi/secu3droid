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
package org.secu3.android.ui.start

import android.Manifest
import android.bluetooth.BluetoothManager
import android.os.Build
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import android.accessibilityservice.AccessibilityService
import android.location.LocationManager
import androidx.core.location.LocationManagerCompat
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import androidx.compose.ui.test.onNodeWithText
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModelProvider
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Before
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.secu3.android.ui.MainActivity
import org.secu3.android.ui.START_ROUTE

class StartDiscoveryLifecycleTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    @Before fun grantOnlyPermissionsThatWereInitiallyMissing() {
        val targetPackageName = compose.activity.packageName
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return
        val needed = listOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT)
        needed.forEach { permission ->
            if (compose.activity.checkSelfPermission(permission) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
                InstrumentationRegistry.getInstrumentation().uiAutomation.grantRuntimePermission(targetPackageName, permission)
            }
        }
    }

    @Test fun cancellingSystemPickerReturnsToIdleWithoutSelectingAnAdapter() {
        val (vm, _) = viewModelAndEnabledAdapter()
        val activity = compose.activity
        assumeTrue(vm.bluetoothSetup.supportsSystemPicker)
        assumeTrue(LocationManagerCompat.isLocationEnabled(activity.getSystemService(LocationManager::class.java)))
        assumeTrue(runBlocking { activity.userPrefs.settings.first().bluetoothDeviceAddress } == null)
        val automation = InstrumentationRegistry.getInstrumentation().uiAutomation
        compose.onNodeWithTag("start-connect-button").performClick()
        compose.waitUntil(10_000) {
            automation.rootInActiveWindow?.packageName?.toString() == "com.android.companiondevicemanager"
        }
        assertTrue(automation.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK))
        compose.waitUntil(10_000) {
            automation.rootInActiveWindow?.packageName?.toString() == activity.packageName
        }
        assertFalse(vm.uiState.value.connecting)
        assertEquals(null, vm.uiState.value.bluetoothDevices)
        assertEquals(null, runBlocking { activity.userPrefs.settings.first().bluetoothDeviceAddress })
    }

    @Test fun openPickerReturnsWithCurrentBondsWithoutScanningOrSelecting() {
        val (vm, adapter) = viewModelAndEnabledAdapter()
        assumeTrue(!adapter.isDiscovering)
        val prefs = compose.activity.userPrefs
        val original = runBlocking { prefs.settings.first().bluetoothDeviceAddress }
        compose.runOnIdle { vm.showPairedDevices() }
        compose.onNodeWithTag("bluetooth-device-sheet").assertExists()
        compose.activityRule.scenario.moveToState(Lifecycle.State.CREATED)
        compose.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
        compose.onNodeWithText(compose.activity.getString(org.secu3.android.R.string.bluetooth_paired_devices)).assertExists()
        compose.runOnIdle {
            assertEquals(adapter.bondedDevices.map { it.address }.sorted(), vm.uiState.value.bluetoothDevices?.map { it.id })
            assertFalse(adapter.isDiscovering)
            assertFalse(vm.uiState.value.connecting)
        }
        assertEquals(original, runBlocking { prefs.settings.first().bluetoothDeviceAddress })
    }

    @Test fun dismissedPickerDoesNotReopenAfterPause() {
        val (vm, _) = viewModelAndEnabledAdapter()
        compose.runOnIdle {
            vm.showPairedDevices()
            assertTrue(vm.uiState.value.bluetoothDevices != null)
            vm.dismissBluetoothDevices()
        }
        compose.activityRule.scenario.moveToState(Lifecycle.State.CREATED)
        compose.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
        compose.onNodeWithTag("bluetooth-device-sheet").assertDoesNotExist()
        assertEquals(null, vm.uiState.value.bluetoothDevices)
    }

    private fun viewModelAndEnabledAdapter(): Pair<StartScreenViewModel, android.bluetooth.BluetoothAdapter> {
        compose.waitUntil(5_000) {
            var navigationReady = false
            compose.activityRule.scenario.onActivity { activity ->
                navigationReady = activity.rootNavigationController?.currentDestination != null
            }
            navigationReady
        }
        var result: Pair<StartScreenViewModel, android.bluetooth.BluetoothAdapter>? = null
        compose.activityRule.scenario.onActivity { activity ->
            val manager = activity.getSystemService(BluetoothManager::class.java)
            val adapter = manager?.adapter
            assumeTrue("Bluetooth adapter is unavailable", adapter != null)
            assumeTrue("Bluetooth is disabled; test does not change global Bluetooth state", adapter!!.isEnabled)
            val entry = requireNotNull(activity.rootNavigationController).getBackStackEntry(START_ROUTE)
            val vm = ViewModelProvider(entry.viewModelStore, activity.defaultViewModelProviderFactory, entry.defaultViewModelCreationExtras)[StartScreenViewModel::class.java]
            result = vm to adapter
        }
        return requireNotNull(result)
    }
}
