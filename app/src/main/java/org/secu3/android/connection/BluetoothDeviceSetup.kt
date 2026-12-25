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
package org.secu3.android.connection

import android.app.Activity
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.companion.AssociationRequest
import android.companion.BluetoothDeviceFilter
import android.companion.CompanionDeviceManager
import android.companion.ObservingDevicePresenceRequest
import android.content.Context
import android.content.Intent
import android.content.IntentSender
import android.content.pm.PackageManager
import android.os.Build
import android.companion.AssociationInfo
import androidx.annotation.ChecksSdkIntAtLeast
import androidx.annotation.RequiresApi
import java.io.IOException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.first
import org.secu3.android.utils.prefs.UserPrefs

@Singleton
class BluetoothDeviceSetup @Inject constructor(
    @ApplicationContext private val context: Context,
    private val bluetoothManager: BluetoothManager,
    private val userPrefs: UserPrefs,
) {
    val supportsSystemPicker: Boolean
        get() = context.packageManager.hasSystemFeature(PackageManager.FEATURE_COMPANION_DEVICE_SETUP)

    @get:ChecksSdkIntAtLeast(api = Build.VERSION_CODES.S)
    val supportsPresence: Boolean
        get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && supportsSystemPicker

    val isEnabled: Boolean
        get() = try {
            bluetoothManager.adapter?.isEnabled == true
        } catch (_: SecurityException) {
            false
        }

    private val selectionLock = Mutex()

    sealed interface AssociationResult {
        data class Choose(val sender: IntentSender) : AssociationResult
        data class Selected(val device: BluetoothDevice) : AssociationResult
    }

    suspend fun requestAssociation(activity: Activity, address: String?): AssociationResult =
        suspendCancellableCoroutine { continuation ->
            if (!supportsSystemPicker) {
                continuation.resumeWithException(IllegalStateException("Companion device setup is unavailable"))
                return@suspendCancellableCoroutine
            }

            val filterBuilder = BluetoothDeviceFilter.Builder()
            if (address != null) filterBuilder.setAddress(requireNotNull(BluetoothDeviceAddress.normalize(address)))
            val request = AssociationRequest.Builder()
                .addDeviceFilter(filterBuilder.build())
                .setSingleDevice(address != null)
                .build()
            val manager = activity.getSystemService(Context.COMPANION_DEVICE_SERVICE) as? CompanionDeviceManager
            if (manager == null) {
                continuation.resumeWithException(IllegalStateException("Companion device manager is unavailable"))
                return@suspendCancellableCoroutine
            }

            try {
                val callback = object : CompanionDeviceManager.Callback() {
                    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
                    override fun onAssociationCreated(associationInfo: android.companion.AssociationInfo) {
                        if (continuation.isActive) {
                            val device = deviceFor(associationInfo)
                            if (device != null) continuation.resume(AssociationResult.Selected(device))
                            else continuation.resumeWithException(IllegalStateException("Missing associated device"))
                        }
                    }
                    override fun onAssociationPending(intentSender: IntentSender) {
                        if (continuation.isActive) continuation.resume(AssociationResult.Choose(intentSender))
                    }
                    @Suppress("DEPRECATION")
                    override fun onDeviceFound(chooserLauncher: IntentSender) {
                        if (continuation.isActive) continuation.resume(AssociationResult.Choose(chooserLauncher))
                    }
                    override fun onFailure(error: CharSequence?) {
                        if (continuation.isActive) {
                            continuation.resumeWithException(IllegalStateException(error?.toString() ?: "Bluetooth device search failed"))
                        }
                    }
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    manager.associate(request, activity.mainExecutor, callback)
                } else {
                    @Suppress("DEPRECATION")
                    manager.associate(request, callback, null)
                }
            } catch (failure: RuntimeException) {
                if (continuation.isActive) continuation.resumeWithException(failure)
            }
        }

    @Suppress("DEPRECATION")
    fun selectedDevice(data: Intent?): BluetoothDevice? {
        if (data == null) return null
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val association = data.getParcelableExtra(
                CompanionDeviceManager.EXTRA_ASSOCIATION,
                android.companion.AssociationInfo::class.java,
            )
            association?.let(::deviceFor)?.let { return it }
        }
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            data.getParcelableExtra(CompanionDeviceManager.EXTRA_DEVICE, BluetoothDevice::class.java)
        } else {
            @Suppress("DEPRECATION")
            data.getParcelableExtra(CompanionDeviceManager.EXTRA_DEVICE) as? BluetoothDevice
        }
    }

    @RequiresApi(33)
    private fun deviceFor(info: AssociationInfo): BluetoothDevice? {
        if (Build.VERSION.SDK_INT >= 34) info.associatedDevice?.bluetoothDevice?.let { return it }
        val address = BluetoothDeviceAddress.normalize(info.deviceMacAddress?.toString()) ?: return null
        return bluetoothAdapter()?.getRemoteDevice(address)
    }

    suspend fun savedBondedDevice(): BluetoothDevice? = selectionLock.withLock {
        val address = BluetoothDeviceAddress.normalize(userPrefs.settings.first().bluetoothDeviceAddress)
            ?: return@withLock null
        val adapter = bluetoothAdapter() ?: return@withLock null
        try {
            if (!adapter.isEnabled) return@withLock null
            val device = BluetoothDeviceAddress.find(address, adapter.bondedDevices) { it.address }
            if (device == null) {
                userPrefs.clearBluetoothDeviceAddress()
                removeAssociation(address)
            }
            device
        } catch (_: SecurityException) {
            null
        }
    }

    suspend fun saveBondedDevice(device: BluetoothDevice): Boolean = selectionLock.withLock {
        if (bondState(device) != BluetoothDevice.BOND_BONDED) return@withLock false
        try {
            val address = BluetoothDeviceAddress.normalize(device.address) ?: return@withLock false
            val previous = userPrefs.settings.first().bluetoothDeviceAddress
            userPrefs.setBluetoothDevice(address, device.name)
            if (previous != null && !BluetoothDeviceAddress.matches(previous, address)) removeAssociation(previous)
            true
        } catch (_: SecurityException) {
            false
        }
    }

    fun bondState(device: BluetoothDevice): Int? =
        try { device.bondState } catch (_: SecurityException) { null }

    fun ensureBond(device: BluetoothDevice): Int = try {
        when (val state = device.bondState) {
            BluetoothDevice.BOND_NONE -> if (device.createBond()) BluetoothDevice.BOND_BONDING else state
            else -> state
        }
    } catch (_: SecurityException) {
        BluetoothDevice.BOND_NONE
    }

    suspend fun setPresenceEnabled(enabled: Boolean): Boolean = selectionLock.withLock {
        val settings = userPrefs.settings.first()
        val address = BluetoothDeviceAddress.normalize(settings.bluetoothDeviceAddress)
        val manager = context.getSystemService(CompanionDeviceManager::class.java)
        if (!enabled) userPrefs.setBluetoothAutoLaunchEnabled(false)
        if (!supportsPresence || address == null || manager == null) return@withLock !enabled
        try {
            val association = findAssociation(manager, address) ?: return@withLock !enabled
            if (enabled && bondState(bluetoothAdapter()?.getRemoteDevice(address) ?: return@withLock false) != BluetoothDevice.BOND_BONDED) {
                return@withLock false
            }
            observe(manager, association, enabled)
            if (enabled) {
                try {
                    userPrefs.setBluetoothAutoLaunchEnabled(true)
                } catch (failure: IOException) {
                    if (!settings.isBluetoothAutoLaunchEnabled) runCatching { observe(manager, association, false) }
                    throw failure
                }
            }
            true
        } catch (_: RuntimeException) {
            kotlinx.coroutines.currentCoroutineContext().ensureActive()
            !enabled
        }
    }

    @Suppress("DEPRECATION")
    @RequiresApi(31)
    private fun observe(manager: CompanionDeviceManager, association: AssociationAddress, enabled: Boolean) {
        if (Build.VERSION.SDK_INT >= 36) {
            val request = ObservingDevicePresenceRequest.Builder().setAssociationId(requireNotNull(association.id)).build()
            if (enabled) manager.startObservingDevicePresence(request) else manager.stopObservingDevicePresence(request)
        } else {
            if (enabled) manager.startObservingDevicePresence(association.address) else manager.stopObservingDevicePresence(association.address)
        }
    }

    suspend fun discardUnselectedAssociation(address: String) = selectionLock.withLock {
        if (!BluetoothDeviceAddress.matches(address, userPrefs.settings.first().bluetoothDeviceAddress)) removeAssociation(address)
    }

    @Suppress("DEPRECATION")
    private fun removeAssociation(address: String) {
        if (!supportsSystemPicker) return
        val manager = context.getSystemService(CompanionDeviceManager::class.java) ?: return
        try {
            val association = findAssociation(manager, address) ?: return
            if (Build.VERSION.SDK_INT >= 33) manager.disassociate(requireNotNull(association.id))
            else manager.disassociate(association.address)
        } catch (_: RuntimeException) {
            // Android may already have removed the association after an unpair.
        }
    }

    fun bondedDevices(): Set<BluetoothDevice>? = try {
        bluetoothManager.adapter?.takeIf { it.isEnabled }?.bondedDevices
    } catch (_: SecurityException) {
        null
    }

    private fun bluetoothAdapter(): BluetoothAdapter? =
        try { bluetoothManager.adapter } catch (_: SecurityException) { null }

    @Suppress("DEPRECATION")
    private fun findAssociation(manager: CompanionDeviceManager, address: String): AssociationAddress? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            manager.myAssociations.firstOrNull {
                BluetoothDeviceAddress.matches(it.deviceMacAddress?.toString(), address)
            }?.let { AssociationAddress(it.deviceMacAddress?.toString() ?: return@let null, it.id) }
        } else {
            @Suppress("DEPRECATION")
            manager.associations.firstOrNull { BluetoothDeviceAddress.matches(it, address) }
                ?.let { AssociationAddress(it, null) }
        }

    private data class AssociationAddress(val address: String, val id: Int?)
}
