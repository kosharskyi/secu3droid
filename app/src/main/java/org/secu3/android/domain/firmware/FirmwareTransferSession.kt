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
    data object ReadingInfo : Active
    data class InfoFailed(val stage: FirmwareFailure) : FirmwareTransferState
    data object Saving : Active
    data object Saved : FirmwareTransferState
    data class ConnectionFailed(val stage: FirmwareFailure) : FirmwareTransferState
    data object ReadFailed : FirmwareTransferState
    data object SaveFailed : FirmwareTransferState
    sealed interface WriteInProgress : Active
    data object Opening : WriteInProgress
    data object Starting : WriteInProgress
    data class ReadingCalibrations(val pages: Int, val total: Int) : WriteInProgress
    data object PreparingCalibrations : WriteInProgress
    data class Writing(val pages: Int) : WriteInProgress
    data object Exiting : WriteInProgress
    sealed interface WriteResult : FirmwareTransferState
    data object CalibrationFailed : WriteResult
    data object Written : WriteResult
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
    ) {
        // EEPROM files can be inspected before the loader supports EEPROM transfers.
        val canTransfer: Boolean
            get() = memory == FirmwareMemory.Flash && when (file) {
                null -> format != null && uri != null
                else -> file.memory == memory && format == null && uri == null
            }
    }

    // Admission, service handoff and UI actions are serialized on the main thread.
    private var queued: Request? = null
    var preserveCalibrations = false
        private set
    var toolsVisible = false
    val restoreTools get() = state.value.restoreTools

    fun startTransfer(context: Context, request: Request) {
        if (state.value is FirmwareTransferState.Active || unsavedDump != null) return
        if (!request.canTransfer || (request.file != null && request.file !== selectedFile)) return
        mutableMode.value = request.mode
        preserveCalibrations = request.preserveCalibrations
        queued = request
        mutableState.value = if (request.file == null) FirmwareTransferState.Reading(0) else FirmwareTransferState.Opening
        try {
            val intent = Intent(context, FirmwareTransferService::class.java).setAction(request.token)
            request.uri?.let {
                intent.setData(it).addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
            }
            if (context.startForegroundService(intent) == null) serviceFailed()
        } catch (_: RuntimeException) {
            serviceFailed()
        }
    }

    fun takeTransfer(token: String?): Request? =
        queued?.takeIf { it.token == token }?.also { queued = null }

    fun serviceFailed() {
        queued = null
        mutableState.value = FirmwareTransferState.ServiceFailed
    }

    suspend fun transfer(request: Request, resolver: ContentResolver) {
        require(request.canTransfer)
        val attached = usb.attachedDevicesSnapshot().getOrNull()?.filter(usb::supportsSerialConnection)?.singleOrNull()
        if (attached == null || !usb.samePhysicalDevice(attached, request.device) || !usb.hasUsbPermission(attached)) {
            mutableState.value = if (request.file == null) FirmwareTransferState.ConnectionFailed(FirmwareFailure.Open)
                else FirmwareTransferState.WriteFailed(FirmwareFailure.Open)
            return
        }
        if (request.file != null) write(attached, request.mode, request.file, request.preserveCalibrations)
        else readAndSave(attached, resolver, request)
    }

    fun leaveTools() {
        if (state.value is FirmwareTransferState.Active) return
        selectedFile = null
        unsavedDump = null
        preserveCalibrations = false
        clearSignature()
        mutableMode.value = BootLoaderStartMode.Software
        mutableState.value = FirmwareTransferState.Idle
    }

    var selectedFile: FirmwareFileResult.Valid? = null
        private set

    suspend fun selectFile(resolver: ContentResolver, uri: Uri, memory: FirmwareMemory): FirmwareFileResult {
        clearSelectedFile()
        val result = files.readForWrite(resolver, uri, memory)
        currentCoroutineContext().ensureActive()
        selectedFile = result as? FirmwareFileResult.Valid
        return result
    }

    fun clearSelectedFile() {
        selectedFile = null
        clearWriteResult()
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
        val image = try {
            withLoader(device, request.mode, FirmwareTransferState.Reading(0)) { loader ->
                readPages(loader) { mutableState.value = FirmwareTransferState.Reading(it) }
            }
        } catch (e: CancellationException) {
            mutableState.value = FirmwareTransferState.ReadFailed
            throw e
        } catch (e: FirmwareConnectionException) {
            mutableState.value = FirmwareTransferState.ConnectionFailed(e.stage)
            return
        } catch (_: Exception) {
            mutableState.value = FirmwareTransferState.ReadFailed
            return
        }
        saveDump(resolver, requireNotNull(request.uri), requireNotNull(request.format), FirmwareDump(request.memory, image))
    }

    private suspend fun write(
        device: UsbDevice, mode: BootLoaderStartMode, file: FirmwareFileResult.Valid, preserveCalibrations: Boolean,
    ) {
        try {
            withLoader(device, mode, FirmwareTransferState.Opening) { loader ->
                writePages(loader, file, firmware, preserveCalibrations) { mutableState.value = it }
                if (mutableMode.value == BootLoaderStartMode.Software) mutableState.value = FirmwareTransferState.Exiting
            }
            mutableState.value = FirmwareTransferState.Written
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
        mutableState.value = FirmwareTransferState.Saving
        val saved = try {
            files.save(resolver, uri, dump, format)
        } catch (failure: CancellationException) {
            unsavedDump = dump
            mutableState.value = FirmwareTransferState.SaveFailed
            throw failure
        }
        if (saved) {
            unsavedDump = null
            mutableState.value = FirmwareTransferState.Saved
        } else {
            unsavedDump = dump
            mutableState.value = FirmwareTransferState.SaveFailed
        }
    }

    companion object {
        internal fun interruptedWrite(state: FirmwareTransferState): FirmwareTransferState = when (state) {
            FirmwareTransferState.Opening -> FirmwareTransferState.WriteFailed(FirmwareFailure.Open)
            FirmwareTransferState.Starting -> FirmwareTransferState.WriteFailed(FirmwareFailure.Start)
            is FirmwareTransferState.ReadingCalibrations, FirmwareTransferState.PreparingCalibrations -> FirmwareTransferState.CalibrationFailed
            FirmwareTransferState.Exiting -> FirmwareTransferState.WriteFailed(FirmwareFailure.Exit, BootLoader.APPLICATION_PAGES)
            is FirmwareTransferState.Writing -> if (state.pages == BootLoader.APPLICATION_PAGES) FirmwareTransferState.Written
                else FirmwareTransferState.WriteFailed(FirmwareFailure.Operation, state.pages)
            else -> state
        }

        internal suspend fun writePages(
            loader: BootLoader, file: FirmwareFileResult.Valid, firmware: FirmwareImage, preserveCalibrations: Boolean,
            progress: (FirmwareTransferState.WriteInProgress) -> Unit,
        ) {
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
