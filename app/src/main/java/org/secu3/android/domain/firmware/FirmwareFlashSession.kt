package org.secu3.android.domain.firmware

import android.content.ContentResolver
import android.hardware.usb.UsbDevice
import android.net.Uri
import dagger.hilt.android.scopes.ViewModelScoped
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.job
import org.secu3.android.connection.FirmwareConnectionException
import org.secu3.android.connection.FirmwareFailure
import org.secu3.android.connection.BootLoaderStartMode
import org.secu3.android.connection.UsbFirmwareConnection
import org.secu3.android.connection.UsbSerialTransport

internal sealed interface FlashReadState {
    data object Idle : FlashReadState
    data class Reading(val pages: Int) : FlashReadState
    data object ReadingInfo : FlashReadState
    data class InfoFailed(val stage: FirmwareFailure) : FlashReadState
    data object Saving : FlashReadState
    data object Saved : FlashReadState
    data class ConnectionFailed(val stage: FirmwareFailure) : FlashReadState
    data object ReadFailed : FlashReadState
    data object SaveFailed : FlashReadState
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
    }

    private var unsavedImage: ByteArray? = null
    private var readingDevice: UsbDevice? = null
    private var readJob: Job? = null
    private val mutableState = MutableStateFlow<FlashReadState>(FlashReadState.Idle)
    val state = mutableState.asStateFlow()

    private val mutableSignature = MutableStateFlow<String?>(null)
    val signature = mutableSignature.asStateFlow()
    fun clearSignature() { mutableSignature.value = null }
    private val mutableMode = MutableStateFlow(BootLoaderStartMode.Software)
    val mode = mutableMode.asStateFlow()

    suspend fun readSignature(device: UsbDevice, mode: BootLoaderStartMode) {
        mutableMode.value = mode
        readingDevice = device
        readJob = currentCoroutineContext().job
        mutableState.value = FlashReadState.ReadingInfo
        try {
            val signature = connection.withBootLoader(device, mode, { mutableMode.value = it }) { loader ->
                UsbFirmwareConnection.readSignature(loader)
            }
            mutableSignature.value = signature
            mutableState.value = FlashReadState.Idle
        } catch (e: CancellationException) {
            mutableState.value = FlashReadState.InfoFailed(FirmwareFailure.Operation)
            throw e
        } catch (e: FirmwareConnectionException) {
            mutableState.value = FlashReadState.InfoFailed(e.stage)
        } catch (_: Exception) {
            mutableState.value = FlashReadState.InfoFailed(FirmwareFailure.Operation)
        } finally {
            readingDevice = null
            readJob = null
        }
    }

    fun reconcileAttachments(devices: List<UsbDevice>) {
        val device = readingDevice ?: return
        if (devices.none { usb.samePhysicalDevice(it, device) }) readJob?.cancel()
    }

    suspend fun readAndSave(device: UsbDevice, resolver: ContentResolver, uri: Uri, format: FirmwareExportFormat, mode: BootLoaderStartMode = BootLoaderStartMode.Software) {
        mutableMode.value = mode
        readingDevice = device
        readJob = currentCoroutineContext().job
        mutableState.value = FlashReadState.Reading(0)
        val image = try {
            connection.withBootLoader(device, mode, { mutableMode.value = it }) { loader ->
                readPages(loader) { mutableState.value = it }
            }
        } catch (e: CancellationException) {
            mutableState.value = FlashReadState.ReadFailed
            throw e
        } catch (e: FirmwareConnectionException) {
            mutableState.value = FlashReadState.ConnectionFailed(e.stage)
            return
        } catch (_: Exception) {
            mutableState.value = FlashReadState.ReadFailed
            return
        } finally {
            readingDevice = null
            readJob = null
        }
        saveDump(resolver, uri, format, image)
    }

    suspend fun retrySave(resolver: ContentResolver, uri: Uri, format: FirmwareExportFormat) {
        val image = unsavedImage ?: return
        saveDump(resolver, uri, format, image)
    }

    internal suspend fun saveDump(resolver: ContentResolver, uri: Uri, format: FirmwareExportFormat, image: ByteArray) {
        mutableState.value = FlashReadState.Saving
        if (files.save(resolver, uri, image, format)) {
            unsavedImage = null
            mutableState.value = FlashReadState.Saved
        } else {
            unsavedImage = image
            mutableState.value = FlashReadState.SaveFailed
        }
    }

    companion object {
        internal suspend fun readPages(loader: BootLoader, progress: (FlashReadState) -> Unit): ByteArray {
            val bytes = ByteArray(BootLoader.PAGE_SIZE * BootLoader.PAGE_COUNT)
            for (page in 0 until BootLoader.PAGE_COUNT) {
                currentCoroutineContext().ensureActive()
                loader.readPage(page).copyInto(bytes, page * BootLoader.PAGE_SIZE)
                progress(FlashReadState.Reading(page + 1))
            }
            return bytes
        }
    }
}
