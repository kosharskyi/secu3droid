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
import android.net.Uri
import dagger.hilt.android.scopes.ViewModelScoped
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withContext

@ViewModelScoped
internal class FirmwareEditorSession @Inject constructor(
    private val firmware: FirmwareImage,
    private val files: FirmwareFileStore,
) {
    // A null URI identifies an ECU dump. A discard decision applies to this exact revision.
    class State(
        val image: FirmwareInspection, val uri: Uri?, baseline: FirmwareInspection, firmware: FirmwareImage,
    ) {
        val modified = !image.sameContent(baseline)
        val ioRemapping by lazy { if (image.details.editable) FirmwareIoRemapping(image, firmware) else null }
        val needsSave get() = modified || uri == null
    }

    sealed interface Result {
        data object Success : Result
        data object Unchanged : Result
        data object Busy : Result
        data object UnsavedChanges : Result
        data object NoImage : Result
        data object Invalid : Result
        data object Unreadable : Result
        data object SaveFailed : Result
        class Incompatible internal constructor(val revision: State?, val image: FirmwareInspection, val uri: Uri?) : Result
        class ParameterCrcMismatch internal constructor(val revision: State, val dump: FirmwareFileResult.Eeprom) : Result
    }

    private val operation = Mutex()
    private val current = MutableStateFlow<State?>(null)
    val state = current.asStateFlow()
    private var baseline: FirmwareInspection? = null
    private var importedParameters: FirmwareInspection? = null
    // A CKPS edit can be saved before either of the pages that recalculate the constants is edited.
    private var calculationCylinders: Long? = null
    private var savedCalculationCylinders: Long? = null

    fun usbRead(revision: State?, discard: State? = null): Transfer? =
        if (revision === current.value && !requiresConfirmation(discard)) Transfer(revision, writing = false, discard) else null

    fun usbWrite(revision: State): Transfer? =
        if (revision === current.value && revision.image.details.editable) Transfer(revision, writing = true) else null

    // Hold the same lock as file actions from admission until service completion, including the handoff.
    inner class Transfer internal constructor(
        private val revision: State?, val writing: Boolean, private val discard: State? = null,
    ) {
        val session get() = this@FirmwareEditorSession
        val isCurrent get() = current.value === revision && if (writing) revision?.image?.details?.editable == true
            else !requiresConfirmation(discard)

        fun reserve(): Boolean {
            if (!operation.tryLock(this)) return false
            if (isCurrent) return true
            release()
            return false
        }

        fun release() = operation.unlock(this)

        fun prepareWrite(): FirmwareFileResult.Flash {
            check(writing && operation.holdsLock(this) && isCurrent)
            val prepared = firmware.prepareEditorSave(checkNotNull(revision).image)
            return FirmwareFileResult.Flash(prepared.details, prepared.originalBytes())
        }

        suspend fun acceptRead(bytes: ByteArray): Result {
            check(!writing && operation.holdsLock(this) && isCurrent)
            val image = withContext(Dispatchers.Default) { firmware.inspectForEditor(bytes) } ?: return Result.Invalid
            val name = SimpleDateFormat("'FW'HHmmss-ddMMyyyy'.bin'", Locale.ROOT).format(Date())
            return inspectReplacement(image.asFile(name, FirmwareExportFormat.Bin), null)
        }
    }

    suspend fun openFile(resolver: ContentResolver, uri: Uri, discard: State? = null): Result =
        replace(uri, discard) { files.readForEditor(resolver, uri) }

    suspend fun openDump(bytes: ByteArray, discard: State? = null): Result =
        replace(null, discard) { withContext(Dispatchers.Default) { firmware.inspectForEditor(bytes) } }

    private suspend fun replace(uri: Uri?, discard: State?, read: suspend () -> FirmwareInspection?): Result =
        exclusive {
            if (requiresConfirmation(discard)) return@exclusive Result.UnsavedChanges
            val image = try {
                read() ?: return@exclusive Result.Invalid
            } catch (_: IOException) {
                return@exclusive Result.Unreadable
            }
            inspectReplacement(image, uri)
        }

    private suspend fun inspectReplacement(image: FirmwareInspection, uri: Uri?): Result {
        if (!image.details.editable) return Result.Incompatible(current.value, image, uri)
        val repaired = withContext(Dispatchers.Default) { FirmwareIoRemapping(image, firmware).repairConnections() }
        return accept(repaired, uri, original = image)
    }

    suspend fun confirmCopy(prompt: Result.Incompatible): Result = exclusive {
        if (current.value !== prompt.revision) return@exclusive Result.UnsavedChanges
        accept(prompt.image, prompt.uri)
    }

    suspend fun close(discard: State? = null): Result = exclusive {
        if (requiresConfirmation(discard)) return@exclusive Result.UnsavedChanges
        baseline = null
        importedParameters = null
        current.value = null
        Result.Success
    }

    private fun requiresConfirmation(discard: State?): Boolean {
        val active = current.value ?: return false
        return active.needsSave && active !== discard
    }

    suspend fun selectIo(revision: State, slotId: Int, plugId: Int): Result =
        editIo(revision) { select(slotId, plugId) }

    suspend fun setIoInverted(revision: State, slotId: Int, inverted: Boolean): Result =
        editIo(revision) { setInverted(slotId, inverted) }

    private suspend fun editIo(revision: State, edit: FirmwareIoRemapping.() -> FirmwareInspection?): Result = exclusive {
        if (current.value !== revision) return@exclusive Result.Busy
        val edited = withContext(Dispatchers.Default) { revision.ioRemapping?.edit() }
            ?: return@exclusive Result.Invalid
        if (edited === revision.image) return@exclusive Result.Unchanged
        update(edited, revision)
        Result.Success
    }

    fun beginParameters(): ParameterEdit? {
        val revision = current.value ?: return null
        if (!revision.image.details.editable || operation.isLocked) return null
        return ParameterEdit(revision, importedParameters ?: baseline ?: return null)
    }

    inner class ParameterEdit internal constructor(private val revision: State, private val saved: FirmwareInspection) {
        val fields = FirmwareParameters(revision.image)
        val options = checkNotNull(revision.image.details.options)
        val isCurrent get() = current.value === revision
        var constantCylinders = calculationCylinders ?: fields.read(FirmwareParameters.Field.CKPS_ENGINE_CYL)
        val savedConstantCylinders get() = savedCalculationCylinders ?: savedValue(FirmwareParameters.Field.CKPS_ENGINE_CYL)
        val cylindersChanged get() = constantCylinders != fields.read(FirmwareParameters.Field.CKPS_ENGINE_CYL)

        val tableNames get() = revision.image.tableNames(firmware)
        private val savedFields by lazy { FirmwareParameters(saved) }

        fun savedValue(field: FirmwareParameters.Field, index: Int = 0) = savedFields.read(field, index)

        suspend fun apply(): Result = exclusive {
            if (!isCurrent) return@exclusive Result.Invalid
            val edited = withContext(Dispatchers.Default) { fields.editedImage(firmware) }
                ?: return@exclusive Result.Invalid
            calculationCylinders = constantCylinders
            if (!edited.sameContent(revision.image)) update(edited, revision)
            Result.Success
        }
    }

    suspend fun importParameters(revision: State, resolver: ContentResolver, uri: Uri): Result = exclusive {
        if (current.value !== revision) return@exclusive Result.Busy
        if (!revision.image.details.editable) return@exclusive Result.Invalid
        when (val file = files.readEeprom(resolver, uri)) {
            FirmwareFileResult.Unreadable -> Result.Unreadable
            is FirmwareFileResult.Eeprom -> {
                val bytes = file.preparedBytes()
                if (firmware.hasValidParameterCrc(bytes)) applyImport(revision, bytes)
                else Result.ParameterCrcMismatch(revision, file)
            }
            else -> Result.Invalid
        }
    }

    suspend fun confirmImport(prompt: Result.ParameterCrcMismatch): Result = exclusive {
        if (current.value !== prompt.revision) return@exclusive Result.Busy
        applyImport(prompt.revision, prompt.dump.preparedBytes())
    }

    private suspend fun applyImport(revision: State, bytes: ByteArray): Result {
        val imported = withContext(Dispatchers.Default) { firmware.importParameters(revision.image, bytes) }
            ?: return Result.Invalid
        // Manager reattaches the remapping controller after an accepted EEPROM import.
        val edited = withContext(Dispatchers.Default) { FirmwareIoRemapping(imported, firmware).repairConnections() }
        if (edited.sameContent(revision.image)) return Result.Unchanged
        if (!imported.sameContent(revision.image)) {
            // An I/O-only repair must not replace the reference for undoing parameter edits.
            importedParameters = imported
            calculationCylinders = null
            savedCalculationCylinders = null
        }
        update(edited, revision)
        return Result.Success
    }

    suspend fun editData(offset: Int, data: ByteArray): Result = exclusive {
        val active = current.value ?: return@exclusive Result.NoImage
        val edited = withContext(Dispatchers.Default) {
            firmware.editData(active.image, offset, data)
        } ?: return@exclusive Result.Invalid
        update(edited, active)
        Result.Success
    }

    private fun update(edited: FirmwareInspection, active: State) {
        current.value = State(edited, active.uri, checkNotNull(baseline), firmware)
    }

    suspend fun save(resolver: ContentResolver, uri: Uri, format: FirmwareExportFormat): Result = exclusive {
        val active = current.value ?: return@exclusive Result.NoImage
        val name = files.displayName(resolver, uri)
        val outputFormat = firmware.fileFormat(name) ?: format
        val prepared = withContext(Dispatchers.Default) { firmware.prepareEditorSave(active.image) }
        val dump = FirmwareDump(FirmwareMemory.Flash, prepared.originalBytes())
        if (!files.save(resolver, uri, dump, outputFormat)) return@exclusive Result.SaveFailed
        accept(prepared.asFile(name, outputFormat), uri, calculationCylinders)
    }

    private suspend fun accept(
        image: FirmwareInspection, uri: Uri?, cylinders: Long? = null, original: FirmwareInspection = image,
    ): Result {
        currentCoroutineContext().ensureActive()
        baseline = original
        importedParameters = null
        calculationCylinders = cylinders
        savedCalculationCylinders = cylinders
        current.value = State(image, uri, original, firmware)
        return Result.Success
    }

    private suspend inline fun exclusive(action: () -> Result): Result {
        if (!operation.tryLock()) return Result.Busy
        try {
            currentCoroutineContext().ensureActive()
            return action()
        } finally {
            operation.unlock()
        }
    }
}
