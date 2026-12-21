package org.secu3.android.ui.firmwaretools

import android.content.Context
import android.hardware.usb.UsbDevice
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.UUID
import javax.inject.Inject
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import org.secu3.android.R
import org.secu3.android.connection.BootLoaderStartMode
import org.secu3.android.connection.UsbSerialTransport
import org.secu3.android.domain.firmware.*

internal data class FirmwareToolsState(
    val signature: String? = null,
    val manual: Boolean = false,
    val usb: List<String> = emptyList(),
    val usbUnavailable: Boolean = false,
    val file: FirmwareFileDetails? = null,
    val error: Int? = null,
    val loading: Boolean = false,
    val flash: FlashReadState = FlashReadState.Idle,
    val canRead: Boolean = false,
    val busy: Boolean = false,
    val readError: Int? = null,
)

@HiltViewModel
internal class FirmwareToolsViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val reader: FirmwareImage,
    private val usb: UsbSerialTransport,
    private val session: FirmwareFlashSession,
) : ViewModel() {
    private val resolver get() = context.contentResolver
    private val mutableState = MutableStateFlow(FirmwareToolsState())
    val state = mutableState.asStateFlow()
    val flash = session.state
    val signature = session.signature
    private var selection: Job? = null
    private data class Request(val device: UsbDevice, val token: String, val format: FirmwareExportFormat, var uri: Uri? = null, val info: Boolean = false)
    private var pending: Request? = null

    fun setManual(value: Boolean) {
        if (!mutableState.value.busy) mutableState.value = mutableState.value.copy(manual = value)
    }

    fun refreshUsb() {
        val snapshot = usb.attachedDevicesSnapshot()
        val devices = snapshot.getOrNull()?.filter(usb::supportsSerialConnection)
        if (devices != null) {
            if (devices.isEmpty()) session.clearSignature()
            val request = pending
            if (request != null && devices.none { usb.samePhysicalDevice(it, request.device) }) {
                pending = null
                mutableState.value = mutableState.value.copy(busy = false, readError = R.string.firmware_read_device_error)
            }
            session.reconcileAttachments(devices)
        }
        mutableState.value = mutableState.value.copy(
            usb = devices?.map { device ->
                val product = try { device.productName } catch (_: SecurityException) { null }
                product?.takeIf(String::isNotBlank) ?: "%04X:%04X".format(device.vendorId, device.productId)
            } ?: mutableState.value.usb,
            usbUnavailable = snapshot.isFailure,
            canRead = devices?.size == 1,
        )
    }

    fun beginInfo(): String? {
        if (mutableState.value.busy) return null
        val device = usb.attachedDevicesSnapshot().getOrNull()?.filter(usb::supportsSerialConnection)?.singleOrNull()
        if (device == null) {
            mutableState.value = mutableState.value.copy(readError = R.string.firmware_read_device_error)
            return null
        }
        session.clearSignature()
        val token = UUID.randomUUID().toString()
        pending = Request(device, token, FirmwareExportFormat.Bin, info = true)
        mutableState.value = mutableState.value.copy(busy = true, readError = null)
        return token
    }

    fun infoReady(token: String): Boolean {
        val request = pending?.takeIf { it.token == token && it.info } ?: return false
        val device = usb.attachedDevice(request.device) ?: run { finishRequest(); return false }
        if (usb.hasUsbPermission(device)) {
            completePermission(token, device, true)
            return false
        }
        return true
    }

    fun beginDestination(format: FirmwareExportFormat, retry: Boolean): Boolean {
        if (mutableState.value.busy) return false
        val device = if (retry) null else usb.attachedDevicesSnapshot().getOrNull()?.filter(usb::supportsSerialConnection)?.singleOrNull()
        if (!retry && device == null) {
            mutableState.value = mutableState.value.copy(readError = R.string.firmware_read_device_error)
            return false
        }
        pending = device?.let { Request(it, UUID.randomUUID().toString(), format) }
        mutableState.value = mutableState.value.copy(busy = true, readError = null)
        return true
    }

    fun destinationResult(uri: Uri?, format: FirmwareExportFormat, retry: Boolean): String? {
        if (uri == null) {
            pending = null
            mutableState.value = mutableState.value.copy(busy = false)
            return null
        }
        if (retry) {
            viewModelScope.launch {
                try { session.retrySave(resolver, uri, format) }
                finally { mutableState.value = mutableState.value.copy(busy = false) }
            }
            return null
        }
        val request = pending ?: return finishRequest()
        val device = usb.attachedDevice(request.device) ?: return finishRequest()
        request.uri = uri
        if (usb.hasUsbPermission(device)) {
            completePermission(request.token, device, true)
            return null
        }
        return request.token
    }

    fun resumePermission() {
        val request = pending ?: return
        if (request.uri == null && !request.info) return
        val attached = usb.attachedDevice(request.device)
        if (attached != null && usb.hasUsbPermission(attached)) completePermission(request.token, attached, true)
    }

    fun destinationLaunchFailed() {
        pending = null
        mutableState.value = mutableState.value.copy(busy = false, readError = R.string.firmware_save_failed)
    }

    fun permissionDevice(token: String): UsbDevice? = pending?.takeIf { it.token == token }?.device

    fun completePermission(token: String, device: UsbDevice?, granted: Boolean) {
        val request = pending ?: return
        if (request.token != token) return
        val uri = request.uri
        if (!request.info && uri == null) return
        val attached = usb.attachedDevice(request.device)
        if (!granted || device == null || !usb.samePhysicalDevice(device, request.device) ||
            attached == null || !usb.hasUsbPermission(attached)) {
            finishRequest()
            return
        }
        pending = null
        viewModelScope.launch {
            try {
                val mode = if (mutableState.value.manual) BootLoaderStartMode.Manual else BootLoaderStartMode.Software
                if (request.info) session.readSignature(attached, mode)
                else if (uri != null) session.readAndSave(attached, resolver, uri, request.format, mode)
            } finally {
                if (session.mode.value == BootLoaderStartMode.Manual) mutableState.value = mutableState.value.copy(manual = true)
                mutableState.value = mutableState.value.copy(busy = false)
            }
        }
    }

    private fun finishRequest(): String? {
        pending = null
        mutableState.value = mutableState.value.copy(busy = false, readError = R.string.firmware_read_device_error)
        return null
    }

    fun canLeave(): Boolean {
        if (flash.value is FlashReadState.Reading || flash.value == FlashReadState.ReadingInfo || flash.value == FlashReadState.Saving) return false
        pending = null
        mutableState.value = mutableState.value.copy(busy = false)
        return true
    }

    fun clearFile() {
        selection?.cancel()
        mutableState.value = mutableState.value.copy(file = null, error = null, loading = false)
    }

    fun selectFile(uri: Uri) {
        selection?.cancel()
        mutableState.value = mutableState.value.copy(file = null, error = null, loading = true)
        selection = viewModelScope.launch {
            val result = reader.read(resolver, uri)
            mutableState.value = mutableState.value.copy(
                file = (result as? FirmwareFileResult.Valid)?.details,
                loading = false,
                error = when (result) {
                    is FirmwareFileResult.Valid -> null
                    FirmwareFileResult.Invalid -> R.string.firmware_invalid_file
                    FirmwareFileResult.Unreadable -> R.string.firmware_unreadable
                },
            )
        }
    }
}
