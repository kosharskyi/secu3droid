package org.secu3.android.domain.firmware

import android.content.ContentResolver
import android.hardware.usb.UsbDevice
import android.net.Uri
import dagger.hilt.android.scopes.ViewModelScoped
import javax.inject.Inject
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

internal sealed interface FlashState {
    data object Idle : FlashState
    sealed interface Active : FlashState
    data class Reading(val pages: Int) : Active
    data object ReadingInfo : Active
    data class InfoFailed(val stage: FirmwareFailure) : FlashState
    data object Saving : Active
    data object Saved : FlashState
    data class ConnectionFailed(val stage: FirmwareFailure) : FlashState
    data object ReadFailed : FlashState
    data object SaveFailed : FlashState
    sealed interface WriteInProgress : Active
    data object Opening : WriteInProgress
    data object Starting : WriteInProgress
    data class ReadingCalibrations(val pages: Int, val total: Int) : WriteInProgress
    data object PreparingCalibrations : WriteInProgress
    data class Writing(val pages: Int) : WriteInProgress
    data object Exiting : WriteInProgress
    sealed interface WriteResult : FlashState
    data object CalibrationFailed : WriteResult
    data object Written : WriteResult
    data class WriteFailed(val stage: FirmwareFailure, val pages: Int = 0) : WriteResult
}

@ViewModelScoped
internal class FirmwareFlashSession @Inject constructor(
    private val connection: UsbFirmwareConnection,
    private val files: FirmwareImage,
    private val usb: UsbSerialTransport,
) {
    var selectedFile: FirmwareFileResult.Valid? = null
        private set

    suspend fun selectFile(resolver: ContentResolver, uri: Uri): FirmwareFileResult {
        clearSelectedFile()
        val result = files.readForWrite(resolver, uri)
        currentCoroutineContext().ensureActive()
        selectedFile = result as? FirmwareFileResult.Valid
        return result
    }

    fun clearSelectedFile() {
        selectedFile = null
        clearWriteResult()
    }

    fun clearWriteResult() {
        if (mutableState.value is FlashState.WriteResult) mutableState.value = FlashState.Idle
    }

    private var unsavedImage: ByteArray? = null
    private var activeDevice: UsbDevice? = null
    private var activeJob: Job? = null
    private val mutableState = MutableStateFlow<FlashState>(FlashState.Idle)
    val state = mutableState.asStateFlow()

    private val mutableSignature = MutableStateFlow<String?>(null)
    val signature = mutableSignature.asStateFlow()
    fun clearSignature() { mutableSignature.value = null }
    private val mutableMode = MutableStateFlow(BootLoaderStartMode.Software)
    val mode = mutableMode.asStateFlow()

    private suspend fun <T> withLoader(
        device: UsbDevice,
        mode: BootLoaderStartMode,
        initial: FlashState.Active,
        operation: suspend (BootLoader) -> T,
    ): T {
        check(activeJob == null)
        mutableMode.value = mode
        activeDevice = device
        activeJob = currentCoroutineContext().job
        mutableState.value = initial
        return try {
            connection.withBootLoader(device, mode, onMode = { mutableMode.value = it }, onOpened = {
                if (initial == FlashState.Opening) mutableState.value = FlashState.Starting
            }, operation = operation)
        } finally {
            activeDevice = null
            activeJob = null
        }
    }

    suspend fun readSignature(device: UsbDevice, mode: BootLoaderStartMode) {
        try {
            val signature = withLoader(device, mode, FlashState.ReadingInfo) { loader ->
                UsbFirmwareConnection.readSignature(loader)
            }
            mutableSignature.value = signature
            mutableState.value = FlashState.Idle
        } catch (e: CancellationException) {
            mutableState.value = FlashState.InfoFailed(FirmwareFailure.Operation)
            throw e
        } catch (e: FirmwareConnectionException) {
            mutableState.value = FlashState.InfoFailed(e.stage)
        } catch (_: Exception) {
            mutableState.value = FlashState.InfoFailed(FirmwareFailure.Operation)
        }
    }

    fun reconcileAttachments(devices: List<UsbDevice>) {
        val device = activeDevice ?: return
        if (devices.none { usb.samePhysicalDevice(it, device) }) activeJob?.cancel()
    }

    suspend fun readAndSave(device: UsbDevice, resolver: ContentResolver, uri: Uri, format: FirmwareExportFormat, mode: BootLoaderStartMode = BootLoaderStartMode.Software) {
        val image = try {
            withLoader(device, mode, FlashState.Reading(0)) { loader ->
                readPages(loader) { mutableState.value = FlashState.Reading(it) }
            }
        } catch (e: CancellationException) {
            mutableState.value = FlashState.ReadFailed
            throw e
        } catch (e: FirmwareConnectionException) {
            mutableState.value = FlashState.ConnectionFailed(e.stage)
            return
        } catch (_: Exception) {
            mutableState.value = FlashState.ReadFailed
            return
        }
        saveDump(resolver, uri, format, image)
    }

    suspend fun write(
        device: UsbDevice, mode: BootLoaderStartMode, file: FirmwareFileResult.Valid, preserveCalibrations: Boolean,
    ) {
        if (file !== selectedFile || unsavedImage != null || mutableState.value is FlashState.Active) return
        try {
            withLoader(device, mode, FlashState.Opening) { loader ->
                writePages(loader, file, files, preserveCalibrations) { mutableState.value = it }
                if (mutableMode.value == BootLoaderStartMode.Software) mutableState.value = FlashState.Exiting
            }
            mutableState.value = FlashState.Written
        } catch (e: Exception) {
            mutableState.value = interruptedWrite(mutableState.value)
            if (e is CancellationException) throw e
        }
    }

    suspend fun retrySave(resolver: ContentResolver, uri: Uri, format: FirmwareExportFormat) {
        val image = unsavedImage ?: return
        saveDump(resolver, uri, format, image)
    }

    internal suspend fun saveDump(resolver: ContentResolver, uri: Uri, format: FirmwareExportFormat, image: ByteArray) {
        mutableState.value = FlashState.Saving
        if (files.save(resolver, uri, image, format)) {
            unsavedImage = null
            mutableState.value = FlashState.Saved
        } else {
            unsavedImage = image
            mutableState.value = FlashState.SaveFailed
        }
    }

    companion object {
        internal fun interruptedWrite(state: FlashState): FlashState = when (state) {
            FlashState.Opening -> FlashState.WriteFailed(FirmwareFailure.Open)
            FlashState.Starting -> FlashState.WriteFailed(FirmwareFailure.Start)
            is FlashState.ReadingCalibrations, FlashState.PreparingCalibrations -> FlashState.CalibrationFailed
            FlashState.Exiting -> FlashState.WriteFailed(FirmwareFailure.Exit, BootLoader.APPLICATION_PAGES)
            is FlashState.Writing -> if (state.pages == BootLoader.APPLICATION_PAGES) FlashState.Written
                else FlashState.WriteFailed(FirmwareFailure.Operation, state.pages)
            else -> state
        }

        internal suspend fun writePages(
            loader: BootLoader, file: FirmwareFileResult.Valid, files: FirmwareImage, preserveCalibrations: Boolean,
            progress: (FlashState.WriteInProgress) -> Unit,
        ) {
            val bytes = file.preparedBytes()
            require(bytes.size == BootLoader.PAGE_SIZE * BootLoader.PAGE_COUNT)
            if (preserveCalibrations) {
                progress(FlashState.PreparingCalibrations)
                val first = files.calibrationReadStart(bytes) / BootLoader.PAGE_SIZE
                val total = BootLoader.APPLICATION_PAGES - first
                progress(FlashState.ReadingCalibrations(0, total))
                val ecu = readPages(loader, first, BootLoader.APPLICATION_PAGES) {
                    progress(FlashState.ReadingCalibrations(it, total))
                }
                progress(FlashState.PreparingCalibrations)
                files.mergeCalibrations(bytes, ecu)
                delay(250)
            }
            currentCoroutineContext().ensureActive()
            // !P erases the page before the loader receives the payload or acknowledges it.
            progress(FlashState.Writing(0))
            for (page in 0 until BootLoader.APPLICATION_PAGES) {
                currentCoroutineContext().ensureActive()
                val offset = page * BootLoader.PAGE_SIZE
                loader.writePage(page, bytes.copyOfRange(offset, offset + BootLoader.PAGE_SIZE))
                progress(FlashState.Writing(page + 1))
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
