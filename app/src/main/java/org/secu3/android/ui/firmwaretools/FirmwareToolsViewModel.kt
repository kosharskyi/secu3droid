package org.secu3.android.ui.firmwaretools

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import org.secu3.android.connection.UsbSerialTransport
import org.secu3.android.domain.firmware.FirmwareImage
import org.secu3.android.domain.firmware.FirmwareFileResult
import org.secu3.android.domain.firmware.FirmwareFileDetails
import javax.inject.Inject

internal data class FirmwareToolsState(
    val usb: List<String> = emptyList(),
    val usbUnavailable: Boolean = false,
    val file: FirmwareFileDetails? = null,
    val error: Int? = null,
    val loading: Boolean = false,
)

@HiltViewModel
internal class FirmwareToolsViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val reader: FirmwareImage,
    private val usb: UsbSerialTransport,
) : ViewModel() {
    private val resolver get() = context.contentResolver
    private val mutableState = MutableStateFlow(FirmwareToolsState())
    val state = mutableState.asStateFlow()
    private var selection: Job? = null

    fun refreshUsb() {
        val snapshot = usb.attachedDevicesSnapshot()
        mutableState.value = mutableState.value.copy(
            usb = snapshot.getOrNull()?.filter(usb::supportsSerialConnection)?.map {
                val product = try { it.productName } catch (_: SecurityException) { null }
                product?.takeIf(String::isNotBlank) ?: "%04X:%04X".format(it.vendorId, it.productId)
            }
                ?: mutableState.value.usb,
            usbUnavailable = snapshot.isFailure,
        )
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
                    FirmwareFileResult.Invalid -> org.secu3.android.R.string.firmware_invalid_file
                    FirmwareFileResult.Unreadable -> org.secu3.android.R.string.firmware_unreadable
                },
            )
        }
    }
}
