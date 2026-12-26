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

import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.hardware.usb.UsbDevice
import android.net.Uri
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.job
import org.secu3.android.connection.FirmwareConnectionException
import org.secu3.android.connection.FirmwareFailure
import org.secu3.android.connection.BootLoaderStartMode
import org.secu3.android.connection.UsbFirmwareConnection
import org.secu3.android.connection.UsbSerialTransport

internal sealed interface FirmwareTransferState {
    val restoreTools: Boolean get() = this != Idle && this != ReadingInfo && this !is InfoFailed

    data object Idle : FirmwareTransferState
    data object ServiceFailed : FirmwareTransferState
    sealed interface Active : FirmwareTransferState
    data class Reading(val pages: Int) : Active
    data class ReadingEeprom(val progress: BootLoader.EepromProgress? = null) : Active
    data object ReadingInfo : Active
    data class InfoFailed(val stage: FirmwareFailure) : FirmwareTransferState
    data class Saving(val memory: FirmwareMemory) : Active
    data object ReadIntoEditor : FirmwareTransferState
    class ConfirmCopy(val prompt: FirmwareEditorSession.Result.Incompatible) : FirmwareTransferState
    data object InvalidEditorImage : FirmwareTransferState
    data class Saved(val memory: FirmwareMemory) : FirmwareTransferState
    data class ReadFailed(val memory: FirmwareMemory, val stage: FirmwareFailure) : FirmwareTransferState
    data class SaveFailed(val memory: FirmwareMemory) : FirmwareTransferState
    sealed interface WriteInProgress : Active
    data object Opening : WriteInProgress
    data object Starting : WriteInProgress
    data class ReadingCalibrations(val pages: Int, val total: Int) : WriteInProgress
    data object PreparingCalibrations : WriteInProgress
    data class Writing(val pages: Int) : WriteInProgress
    data class WritingEeprom(val progress: BootLoader.EepromProgress? = null) : WriteInProgress
    data class Exiting(val memory: FirmwareMemory) : WriteInProgress
    sealed interface WriteResult : FirmwareTransferState
    data object CalibrationFailed : WriteResult
    data class Written(val memory: FirmwareMemory) : WriteResult
    enum class EepromWriteFailed : WriteResult { Probe, Blocks, Classic, Exit }
    data class WriteFailed(val stage: FirmwareFailure, val pages: Int = 0) : WriteResult
}

@Singleton
internal class FirmwareTransferSession @Inject constructor(
    private val connection: UsbFirmwareConnection,
    private val firmware: FirmwareImage,
    private val files: FirmwareFileStore,
    private val usb: UsbSerialTransport,
) {
    data class Request(
        val device: UsbDevice,
        val mode: BootLoaderStartMode,
        val memory: FirmwareMemory,
        val format: FirmwareExportFormat?,
        val file: FirmwareFileResult.Valid?,
        val preserveCalibrations: Boolean,
        val token: String = UUID.randomUUID().toString(),
        val uri: Uri? = null,
        val editor: FirmwareEditorSession.Transfer? = null,
    ) {
        val writing get() = file != null || editor?.writing == true
        val canTransfer: Boolean
            get() = when {
                editor != null -> memory == FirmwareMemory.Flash && format == null && uri == null && file == null &&
                    (writing || !preserveCalibrations) && editor.isCurrent
                preserveCalibrations -> false
                file == null -> format != null && memory.supports(format) && uri != null
                else -> memory == FirmwareMemory.Eeprom && file is FirmwareFileResult.Eeprom && format == null && uri == null
            }

        val initialState: FirmwareTransferState.Active
            get() = when {
                writing -> FirmwareTransferState.Opening
                memory == FirmwareMemory.Eeprom -> FirmwareTransferState.ReadingEeprom()
                else -> FirmwareTransferState.Reading(0)
            }
    }

    // Admission, service handoff and UI actions are serialized on the main thread.
    private var queued: Request? = null
    var preserveCalibrations = false
    var toolsVisible = false
    // Retain only a domain document, never the route or its ViewModel, across task removal.
    var editor: FirmwareEditorSession? = null
        private set
    private var reserved: FirmwareEditorSession.Transfer? = null
    var writeMemory = FirmwareMemory.Flash
        private set
    val restoreTools get() = editor != null || state.value.restoreTools

    fun startTransfer(context: Context, request: Request): Boolean {
        if (state.value is FirmwareTransferState.Active || unsavedDump != null) return false
        if (!request.canTransfer || (request.file != null && request.file !== selectedFile)) return false
        if (request.editor != null && editor != null && editor !== request.editor.session) return false
        if (request.editor != null) {
            if (!request.editor.reserve()) return false
            reserved = request.editor
            editor = request.editor.session
        }
        writeMemory = request.memory
        if (request.writing && request.memory == FirmwareMemory.Flash) preserveCalibrations = request.preserveCalibrations
        mutableMode.value = request.mode
        queued = request
        mutableState.value = request.initialState
        try {
            val intent = Intent(context, FirmwareTransferService::class.java).setAction(request.token)
            request.uri?.let {
                intent.setData(it).addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
            }
            if (context.startForegroundService(intent) == null) serviceFailed()
        } catch (_: RuntimeException) {
            serviceFailed()
        }
        return true
    }

    fun takeTransfer(token: String?): Request? =
        queued?.takeIf { it.token == token }?.also { queued = null }

    fun serviceFailed() {
        queued = null
        releaseEditor()
        mutableState.value = FirmwareTransferState.ServiceFailed
    }

    private fun releaseEditor() {
        reserved?.release()
        reserved = null
    }

    fun clearEditorResult(document: FirmwareEditorSession) {
        if (editor === document && writeMemory == FirmwareMemory.Flash &&
            state.value !is FirmwareTransferState.Active && unsavedDump == null) {
            mutableState.value = FirmwareTransferState.Idle
        }
    }

    fun leaveEditor(document: FirmwareEditorSession) {
        if (editor !== document || state.value is FirmwareTransferState.Active) return
        clearEditorResult(document)
        editor = null
    }

    suspend fun transfer(request: Request, resolver: ContentResolver) {
        require(request.canTransfer && request.editor === reserved)
        try {
            val attached = usb.attachedDevicesSnapshot().getOrNull()?.filter(usb::supportsSerialConnection)?.singleOrNull()
            if (attached == null || !usb.samePhysicalDevice(attached, request.device) || !usb.hasUsbPermission(attached)) {
                mutableState.value = if (request.writing) FirmwareTransferState.WriteFailed(FirmwareFailure.Open)
                    else FirmwareTransferState.ReadFailed(request.memory, FirmwareFailure.Open)
                return
            }
            if (request.writing) write(attached, request)
            else readAndSave(attached, resolver, request)
        } finally {
            releaseEditor()
        }
    }

    fun leaveTools() {
        if (editor != null || state.value is FirmwareTransferState.Active) return
        selectedFile = null
        unsavedDump = null
        preserveCalibrations = false
        clearSignature()
        mutableMode.value = BootLoaderStartMode.Software
        mutableState.value = FirmwareTransferState.Idle
    }

    var selectedFile: FirmwareFileResult.Eeprom? = null
        private set

    suspend fun selectEeprom(resolver: ContentResolver, uri: Uri): FirmwareFileResult {
        clearSelectedFile()
        val result = files.readEeprom(resolver, uri)
        currentCoroutineContext().ensureActive()
        selectedFile = result as? FirmwareFileResult.Eeprom
        return result
    }

    fun clearSelectedFile() {
        selectedFile = null
        if (writeMemory == FirmwareMemory.Eeprom) clearWriteResult()
    }

    fun clearWriteResult() {
        if (mutableState.value is FirmwareTransferState.WriteResult) mutableState.value = FirmwareTransferState.Idle
    }

    private var unsavedDump: FirmwareDump? = null
    private var activeDevice: UsbDevice? = null
    private var activeJob: Job? = null
    private val mutableState = MutableStateFlow<FirmwareTransferState>(FirmwareTransferState.Idle)
    val state = mutableState.asStateFlow()

    private val mutableSignature = MutableStateFlow<String?>(null)
    val signature = mutableSignature.asStateFlow()
    fun clearSignature() { mutableSignature.value = null }
    private val mutableMode = MutableStateFlow(BootLoaderStartMode.Software)
    val mode = mutableMode.asStateFlow()

    private suspend fun <T> withLoader(
        device: UsbDevice,
        mode: BootLoaderStartMode,
        initial: FirmwareTransferState.Active,
        operation: suspend (BootLoader) -> T,
    ): T {
        check(activeJob == null)
        mutableMode.value = mode
        activeDevice = device
        activeJob = currentCoroutineContext().job
        mutableState.value = initial
        return try {
            connection.withBootLoader(device, mode, onMode = { mutableMode.value = it }, onOpened = {
                if (initial == FirmwareTransferState.Opening) mutableState.value = FirmwareTransferState.Starting
            }, operation = operation)
        } finally {
            activeDevice = null
            activeJob = null
        }
    }

    suspend fun readSignature(device: UsbDevice, mode: BootLoaderStartMode) {
        try {
            val signature = withLoader(device, mode, FirmwareTransferState.ReadingInfo) { loader ->
                UsbFirmwareConnection.readSignature(loader)
            }
            mutableSignature.value = signature
            mutableState.value = FirmwareTransferState.Idle
        } catch (e: CancellationException) {
            mutableState.value = FirmwareTransferState.InfoFailed(FirmwareFailure.Operation)
            throw e
        } catch (e: FirmwareConnectionException) {
            mutableState.value = FirmwareTransferState.InfoFailed(e.stage)
        } catch (_: Exception) {
            mutableState.value = FirmwareTransferState.InfoFailed(FirmwareFailure.Operation)
        }
    }

    fun reconcileAttachments(devices: List<UsbDevice>? = usb.attachedDevicesSnapshot().getOrNull()) {
        val device = activeDevice ?: return
        if (devices?.none { usb.samePhysicalDevice(it, device) } == true) activeJob?.cancel()
    }

    private suspend fun readAndSave(device: UsbDevice, resolver: ContentResolver, request: Request) {
        try {
            val image = withLoader(device, request.mode, request.initialState) { loader ->
                readMemory(loader, request.memory) { mutableState.value = it }
            }
            if (request.editor != null) {
                mutableState.value = when (val result = request.editor.acceptRead(image.bytes)) {
                    FirmwareEditorSession.Result.Success -> FirmwareTransferState.ReadIntoEditor
                    is FirmwareEditorSession.Result.Incompatible -> FirmwareTransferState.ConfirmCopy(result)
                    else -> FirmwareTransferState.InvalidEditorImage
                }
            } else {
                saveDump(resolver, requireNotNull(request.uri), requireNotNull(request.format), image)
            }
        } catch (e: CancellationException) {
            if (mutableState.value !is FirmwareTransferState.SaveFailed) {
                mutableState.value = FirmwareTransferState.ReadFailed(request.memory, FirmwareFailure.Operation)
            }
            throw e
        } catch (e: Exception) {
            val stage = (e as? FirmwareConnectionException)?.stage ?: FirmwareFailure.Operation
            mutableState.value = FirmwareTransferState.ReadFailed(request.memory, stage)
        }
    }

    private suspend fun write(device: UsbDevice, request: Request) {
        try {
            val file = request.file ?: withContext(Dispatchers.Default) { checkNotNull(request.editor).prepareWrite() }
            withLoader(device, request.mode, FirmwareTransferState.Opening) { loader ->
                writeMemory(loader, file, firmware, request.preserveCalibrations) { mutableState.value = it }
                if (mutableMode.value == BootLoaderStartMode.Software) mutableState.value = FirmwareTransferState.Exiting(file.memory)
            }
            mutableState.value = FirmwareTransferState.Written(file.memory)
        } catch (e: Exception) {
            mutableState.value = interruptedWrite(mutableState.value)
            if (e is CancellationException) throw e
        }
    }

    suspend fun retrySave(resolver: ContentResolver, uri: Uri, format: FirmwareExportFormat) {
        val dump = unsavedDump ?: return
        saveDump(resolver, uri, format, dump)
    }

    internal suspend fun saveDump(resolver: ContentResolver, uri: Uri, format: FirmwareExportFormat, dump: FirmwareDump) {
        if (!dump.memory.supports(format)) return
        mutableState.value = FirmwareTransferState.Saving(dump.memory)
        val saved = try {
            files.save(resolver, uri, dump, format)
        } catch (failure: CancellationException) {
            unsavedDump = dump
            mutableState.value = FirmwareTransferState.SaveFailed(dump.memory)
            throw failure
        }
        if (saved) {
            unsavedDump = null
            mutableState.value = FirmwareTransferState.Saved(dump.memory)
        } else {
            unsavedDump = dump
            mutableState.value = FirmwareTransferState.SaveFailed(dump.memory)
        }
    }

    companion object {
        internal fun interruptedWrite(state: FirmwareTransferState): FirmwareTransferState = when (state) {
            FirmwareTransferState.Opening -> FirmwareTransferState.WriteFailed(FirmwareFailure.Open)
            FirmwareTransferState.Starting -> FirmwareTransferState.WriteFailed(FirmwareFailure.Start)
            is FirmwareTransferState.ReadingCalibrations, FirmwareTransferState.PreparingCalibrations -> FirmwareTransferState.CalibrationFailed
            is FirmwareTransferState.Exiting -> when (state.memory) {
                FirmwareMemory.Flash -> FirmwareTransferState.WriteFailed(FirmwareFailure.Exit, BootLoader.APPLICATION_PAGES)
                FirmwareMemory.Eeprom -> FirmwareTransferState.EepromWriteFailed.Exit
            }
            is FirmwareTransferState.WritingEeprom -> when (val progress = state.progress) {
                null -> FirmwareTransferState.EepromWriteFailed.Probe
                is BootLoader.EepromProgress.Blocks -> if (progress.verified == BootLoader.EEPROM_BLOCK_COUNT)
                    FirmwareTransferState.Written(FirmwareMemory.Eeprom) else FirmwareTransferState.EepromWriteFailed.Blocks
                is BootLoader.EepromProgress.Classic -> if (progress.confirmed)
                    FirmwareTransferState.Written(FirmwareMemory.Eeprom) else FirmwareTransferState.EepromWriteFailed.Classic
            }
            is FirmwareTransferState.Writing -> if (state.pages == BootLoader.APPLICATION_PAGES) FirmwareTransferState.Written(FirmwareMemory.Flash)
                else FirmwareTransferState.WriteFailed(FirmwareFailure.Operation, state.pages)
            else -> state
        }

        internal suspend fun writeMemory(
            loader: BootLoader, file: FirmwareFileResult.Valid, firmware: FirmwareImage, preserveCalibrations: Boolean,
            progress: (FirmwareTransferState.WriteInProgress) -> Unit,
        ) {
            if (file is FirmwareFileResult.Eeprom) {
                require(!preserveCalibrations)
                progress(FirmwareTransferState.WritingEeprom())
                loader.writeEeprom(file.preparedBytes()) { progress(FirmwareTransferState.WritingEeprom(it)) }
                return
            }
            val bytes = file.preparedBytes()
            require(bytes.size == BootLoader.PAGE_SIZE * BootLoader.PAGE_COUNT)
            if (preserveCalibrations) {
                progress(FirmwareTransferState.PreparingCalibrations)
                val first = firmware.calibrationReadStart(bytes) / BootLoader.PAGE_SIZE
                val total = BootLoader.APPLICATION_PAGES - first
                progress(FirmwareTransferState.ReadingCalibrations(0, total))
                val ecu = readPages(loader, first, BootLoader.APPLICATION_PAGES) {
                    progress(FirmwareTransferState.ReadingCalibrations(it, total))
                }
                progress(FirmwareTransferState.PreparingCalibrations)
                firmware.mergeCalibrations(bytes, ecu)
                delay(250)
            }
            currentCoroutineContext().ensureActive()
            // !P erases the page before the loader receives the payload or acknowledges it.
            progress(FirmwareTransferState.Writing(0))
            for (page in 0 until BootLoader.APPLICATION_PAGES) {
                currentCoroutineContext().ensureActive()
                val offset = page * BootLoader.PAGE_SIZE
                loader.writePage(page, bytes.copyOfRange(offset, offset + BootLoader.PAGE_SIZE))
                progress(FirmwareTransferState.Writing(page + 1))
            }
        }

        internal suspend fun readMemory(
            loader: BootLoader, memory: FirmwareMemory, progress: (FirmwareTransferState.Active) -> Unit,
        ): FirmwareDump {
            val bytes = when (memory) {
                FirmwareMemory.Flash -> readPages(loader) { progress(FirmwareTransferState.Reading(it)) }
                FirmwareMemory.Eeprom -> loader.readEeprom { progress(FirmwareTransferState.ReadingEeprom(it)) }
            }
            return FirmwareDump(memory, bytes)
        }

        internal suspend fun readPages(
            loader: BootLoader, first: Int = 0, end: Int = BootLoader.PAGE_COUNT, progress: (Int) -> Unit,
        ): ByteArray {
            val bytes = ByteArray(BootLoader.PAGE_SIZE * (end - first))
            for (page in first until end) {
                currentCoroutineContext().ensureActive()
                loader.readPage(page).copyInto(bytes, (page - first) * BootLoader.PAGE_SIZE)
                progress(page - first + 1)
            }
            return bytes
        }
    }
}
