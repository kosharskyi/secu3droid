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
package org.secu3.android.ui.firmwaretools

import android.content.Context
import android.hardware.usb.UsbDevice
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import org.secu3.android.R
import org.secu3.android.connection.BootLoaderStartMode
import org.secu3.android.connection.UsbSerialTransport
import org.secu3.android.domain.firmware.*
import org.secu3.android.domain.firmware.FirmwareTransferSession.Request

internal data class FirmwareToolsState(
    val signature: String? = null,
    val manual: Boolean = false,
    val preserveCalibrations: Boolean = false,
    val usbDeviceCount: Int? = 0,
    val writeMemory: FirmwareMemory = FirmwareMemory.Flash,
    val file: FirmwareFileDetails? = null,
    val eepromName: String? = null,
    val error: Int? = null,
    val loading: Boolean = false,
    val transfer: FirmwareTransferState = FirmwareTransferState.Idle,
    val busy: Boolean = false,
    val readError: Int? = null,
    val writeConfirmation: String? = null,
) {
    val fileName get() = file?.name ?: eepromName
    val canOpenEditor get() = !busy && !loading && writeConfirmation == null && transfer !is FirmwareTransferState.Active
    val canOperate: Boolean get() = usbDeviceCount == 1 && !busy && !loading && transfer !is FirmwareTransferState.SaveFailed
    val mode get() = if (manual) BootLoaderStartMode.Manual else BootLoaderStartMode.Software
}

@HiltViewModel
internal class FirmwareToolsViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val usb: UsbSerialTransport,
    private val session: FirmwareTransferSession,
) : ViewModel() {
    private val resolver get() = context.contentResolver
    private val mutableState = MutableStateFlow(FirmwareToolsState(
        writeMemory = session.selectedFile?.memory ?: FirmwareMemory.Flash,
        file = (session.selectedFile as? FirmwareFileResult.Flash)?.details,
        eepromName = (session.selectedFile as? FirmwareFileResult.Eeprom)?.name,
        manual = session.mode.value == BootLoaderStartMode.Manual,
        preserveCalibrations = if (session.editor != null) session.editorPreserveCalibrations else session.preserveCalibrations,
    ))
    val state = mutableState.asStateFlow()
    val transfer = session.state
    val signature = session.signature
    private var selection: Job? = null
    private var pickerMemory: FirmwareMemory? = null
    val busy get() = mutableState.value.busy || transfer.value is FirmwareTransferState.Active
    private var pending: Request? = null
    private var retryFormat: FirmwareExportFormat? = null
    private val permissionRequest get() = pending?.takeIf {
        mutableState.value.writeConfirmation == null && (it.format == null || it.uri != null)
    }

    init {
        viewModelScope.launch {
            session.mode.collect { mode ->
                mutableState.value = mutableState.value.copy(manual = mode == BootLoaderStartMode.Manual)
            }
        }
    }

    fun setVisible(visible: Boolean) {
        session.toolsVisible = visible
        if (visible) FirmwareTransferService.dismissResult(context)
    }

    fun setManual(value: Boolean) {
        if (!busy) mutableState.value = mutableState.value.copy(manual = value)
    }

    fun setPreserveCalibrations(value: Boolean) {
        if (busy) return
        session.clearWriteResult()
        session.preserveCalibrations = value
        mutableState.value = mutableState.value.copy(preserveCalibrations = value)
    }

    fun setEditorPreserveCalibrations(value: Boolean) {
        if (!busy) mutableState.value = mutableState.value.copy(preserveCalibrations = value)
    }

    private fun devices() = usb.attachedDevicesSnapshot().getOrNull()?.filter(usb::supportsSerialConnection)

    fun refreshUsb() {
        val devices = devices()
        if (devices != null) {
            if (devices.isEmpty()) session.clearSignature()
            val request = pending
            if (request != null && (devices.size != 1 || !usb.samePhysicalDevice(devices.single(), request.device))) {
                finishRequest()
            }
            session.reconcileAttachments(devices)
        }
        mutableState.value = mutableState.value.copy(usbDeviceCount = devices?.size)
    }

    private fun beginRequest(
        memory: FirmwareMemory = FirmwareMemory.Flash, format: FirmwareExportFormat? = null, file: FirmwareFileResult.Valid? = null,
        editor: FirmwareEditorSession.Transfer? = null,
    ): Request? {
        val current = mutableState.value
        if (busy || current.loading || transfer.value is FirmwareTransferState.SaveFailed) return null
        if (file != null) session.clearWriteResult()
        val writing = file != null || editor?.writing == true
        val device = devices()?.singleOrNull()
        if (device == null || editor?.isCurrent == false) {
            finishRequest(writing = writing)
            return null
        }
        val request = Request(device, current.mode, memory, format, file,
            preserveCalibrations = writing && memory == FirmwareMemory.Flash && current.preserveCalibrations,
            editor = editor)
        pending = request
        mutableState.value = current.copy(
            busy = true, readError = null, error = current.error.takeIf { current.fileName == null },
            writeConfirmation = request.token.takeIf { writing },
        )
        return request
    }

    fun beginInfo(): String? {
        val request = beginRequest() ?: return null
        session.clearSignature()
        return checkPermission(request)
    }

    fun beginWrite() {
        val file = session.selectedFile ?: return
        if (file.memory != mutableState.value.writeMemory) return
        beginRequest(memory = file.memory, file = file)
    }

    fun clearEditorErrors() {
        mutableState.value = mutableState.value.copy(readError = null, error = null)
    }

    fun beginEditorTransfer(editor: FirmwareEditorSession.Transfer): String? {
        clearEditorErrors()
        val request = beginRequest(editor = editor) ?: return null
        return if (editor.writing) null else checkPermission(request)
    }

    fun answerWrite(token: String, confirmed: Boolean): String? {
        val request = pending ?: return null
        if (request.token != token || mutableState.value.writeConfirmation != token) return null
        if (!confirmed) pending = null
        mutableState.value = mutableState.value.copy(writeConfirmation = null, busy = confirmed)
        if (!confirmed) return null
        return checkPermission(request)
    }

    fun beginDestination(memory: FirmwareMemory, format: FirmwareExportFormat, retry: Boolean): Boolean {
        if (!retry) return beginRequest(memory, format) != null
        if (busy || transfer.value != FirmwareTransferState.SaveFailed(memory)) return false
        retryFormat = format
        mutableState.value = mutableState.value.copy(busy = true, readError = null)
        return true
    }

    fun destinationResult(uri: Uri?): String? {
        val format = retryFormat
        if (format == null && (pending?.format == null || pending?.uri != null)) return null
        retryFormat = null
        if (uri == null) {
            pending = null
            mutableState.value = mutableState.value.copy(busy = false)
            return null
        }
        if (format != null) {
            viewModelScope.launch {
                try { session.retrySave(resolver, uri, format) }
                finally { mutableState.value = mutableState.value.copy(busy = false) }
            }
            return null
        }
        val request = pending?.copy(uri = uri) ?: return null
        pending = request
        return checkPermission(request)
    }

    private fun currentDevice(request: Request): UsbDevice? {
        if (request.mode != mutableState.value.mode || request.editor?.isCurrent == false ||
            (request.file != null && request.file !== session.selectedFile)
        ) return null
        return devices()?.singleOrNull()?.takeIf { usb.samePhysicalDevice(it, request.device) }
    }

    private fun checkPermission(request: Request): String? {
        val device = currentDevice(request) ?: run { finishRequest(); return null }
        if (!usb.hasUsbPermission(device)) return request.token
        completePermission(request.token, device, true)
        return null
    }

    // A lost permission denial during recreation must not trap the editor in the waiting state.
    fun cancelEditorPermission(): Boolean {
        if (permissionRequest?.editor == null || transfer.value is FirmwareTransferState.Active) return false
        pending = null
        mutableState.value = mutableState.value.copy(busy = false)
        return true
    }

    fun resumePermission() {
        val request = permissionRequest ?: return
        val attached = currentDevice(request)
        if (attached != null && usb.hasUsbPermission(attached)) completePermission(request.token, attached, true)
    }

    fun destinationLaunchFailed() {
        pending = null
        retryFormat = null
        mutableState.value = mutableState.value.copy(busy = false, readError = R.string.firmware_picker_failed)
    }

    fun permissionDevice(token: String): UsbDevice? = permissionRequest?.takeIf { it.token == token }?.device

    fun completePermission(token: String, device: UsbDevice?, granted: Boolean) {
        val request = permissionRequest?.takeIf { it.token == token } ?: return
        val attached = currentDevice(request)
        if (!granted || device == null || !usb.samePhysicalDevice(device, request.device) ||
            attached == null || !usb.hasUsbPermission(attached)) {
            finishRequest()
            return
        }
        pending = null
        mutableState.value = mutableState.value.copy(busy = false)
        if (request.editor != null || request.file != null || request.format != null) {
            if (!session.startTransfer(context, request)) finishRequest(request.writing)
        } else viewModelScope.launch { session.readSignature(attached, request.mode) }
    }

    private fun finishRequest(writing: Boolean = pending?.writing == true) {
        pending = null
        val error = R.string.firmware_read_device_error
        mutableState.value = if (writing) mutableState.value.copy(busy = false, error = error, readError = null, writeConfirmation = null)
            else mutableState.value.copy(busy = false, readError = error)
    }

    fun canOpenEditor(): Boolean = state.value.canOpenEditor && transfer.value !is FirmwareTransferState.Active

    fun canLeave(): Boolean {
        if (transfer.value is FirmwareTransferState.Active || session.editor != null) return false
        mutableState.value.writeConfirmation?.let {
            answerWrite(it, false)
            return false
        }
        pending = null
        retryFormat = null
        pickerMemory = null
        selection?.cancel()
        session.leaveTools()
        mutableState.value = mutableState.value.copy(busy = false)
        return true
    }

    fun setWriteMemory(memory: FirmwareMemory) {
        if (busy || mutableState.value.writeMemory == memory) return
        clearFile()
        mutableState.value = mutableState.value.copy(writeMemory = memory)
    }

    fun clearFile() {
        if (busy) return
        selection?.cancel()
        session.clearSelectedFile()
        mutableState.value = mutableState.value.copy(file = null, eepromName = null, error = null, loading = false)
    }

    fun beginSelection(): Boolean {
        if (busy || mutableState.value.loading) return false
        pickerMemory = mutableState.value.writeMemory
        mutableState.value = mutableState.value.copy(busy = true)
        return true
    }

    fun selectionResult(uri: Uri?, launchFailed: Boolean = false) {
        val memory = pickerMemory ?: return
        pickerMemory = null
        mutableState.value = mutableState.value.copy(
            busy = false, error = if (launchFailed) R.string.firmware_picker_failed else mutableState.value.error,
        )
        if (uri == null) return
        mutableState.value = mutableState.value.copy(file = null, eepromName = null, error = null, loading = true)
        selection = viewModelScope.launch {
            val result = session.selectFile(resolver, uri, memory)
            mutableState.value = mutableState.value.copy(
                file = (result as? FirmwareFileResult.Flash)?.details,
                eepromName = (result as? FirmwareFileResult.Eeprom)?.name,
                loading = false,
                error = when (result) {
                    is FirmwareFileResult.Valid -> null
                    FirmwareFileResult.Invalid -> if (memory == FirmwareMemory.Eeprom) R.string.firmware_invalid_eeprom
                        else R.string.firmware_invalid_file
                    FirmwareFileResult.Unreadable -> R.string.firmware_unreadable
                },
            )
        }
    }
}
