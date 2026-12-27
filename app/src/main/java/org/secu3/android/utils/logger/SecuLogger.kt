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
package org.secu3.android.utils.logger

import org.secu3.android.utils.FileHelper

import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import org.secu3.android.R
import org.secu3.android.models.packets.input.SensorsPacket
import org.secu3.android.ui.messages.UiMessageDuration
import org.secu3.android.ui.messages.UiMessageQueue
import org.secu3.android.utils.prefs.UserPrefs
import org.secu3.android.utils.analytics.UsageAnalytics
import org.threeten.bp.LocalTime
import java.io.File
import java.io.FileOutputStream
import java.io.FileWriter
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class SecuLogger @Inject constructor(
    private val prefs: UserPrefs,
    private val fileHelper: FileHelper,
    private val uiMessageQueue: UiMessageQueue,
    private val encoder: SensorLogEncoder,
    private val usageAnalytics: UsageAnalytics,
) {
    enum class RecordingOrigin { MANUAL, AUTOMATIC }

    private data class ActiveLog(
        val origin: RecordingOrigin,
        val file: File,
        val binaryStream: FileOutputStream? = null,
        val csvWriter: FileWriter? = null,
    ) {
        val isBinary: Boolean get() = binaryStream != null
    }

    private val loggerScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val commands = LoggerCommandQueue(loggerScope) { failure ->
        Log.e("SecuLogger", "Logger command failed", failure)
    }
    private val mutableState = MutableStateFlow(false)
    internal val state: StateFlow<Boolean> = mutableState.asStateFlow()
    val isLoggerStarted: Boolean get() = mutableState.value

    private var pendingAutomatic: UserPrefs.Settings? = null
    private var activeLog: ActiveLog? = null
    private var mark: Int = 0
    private var csvDelimiter: String = ";"

    /** Delete shares the command FIFO with writes so a file cannot become active between checking and deleting it. */
    suspend fun deleteLogFile(file: File): LogDeletionResult = commands.await {
        val current = activeLog
        if (current != null && sameFile(current.file, file)) {
            return@await LogDeletionResult.Active
        }
        try {
            if (file.delete()) LogDeletionResult.Deleted else LogDeletionResult.Failed
        } catch (_: SecurityException) {
            LogDeletionResult.Failed
        }
    }

    private fun sameFile(first: File, second: File): Boolean =
        runCatching { first.canonicalFile == second.canonicalFile }
            .getOrElse { first.absoluteFile == second.absoluteFile }

    fun startLogging(origin: RecordingOrigin) {
        commands.post {
            if (isLoggerStarted) return@post
            mark = 0
            val settings = try {
                prefs.settings.first()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: IOException) {
                reportFailure("Could not read sensor log settings", failure)
                return@post
            }
            if (origin == RecordingOrigin.AUTOMATIC) {
                pendingAutomatic = settings
                mutableState.value = true
            } else {
                openLog(settings, origin)
            }
        }
    }

    private fun openLog(settings: UserPrefs.Settings, origin: RecordingOrigin, firstPacket: SensorsPacket? = null) {
        var created: File? = null
        try {
            val file = createLogFile(settings.isBinaryLogFormatEnabled)
            created = file
            val opened = if (settings.isBinaryLogFormatEnabled) {
                ActiveLog(origin, file, binaryStream = FileOutputStream(file))
            } else {
                ActiveLog(origin, file, csvWriter = FileWriter(file))
            }
            activeLog = opened
            csvDelimiter = settings.csvDelimiter
            if (opened.csvWriter != null && settings.isCsvTitleEnabled) {
                opened.csvWriter.append(encoder.csvTitle(csvDelimiter))
                opened.csvWriter.flush()
            }
            if (firstPacket != null) writePacket(opened, firstPacket)
        } catch (failure: Exception) {
            closeActiveLog(failure, created)
            return
        }
        mutableState.value = true
        usageAnalytics.logRecordingStarted(if (settings.isBinaryLogFormatEnabled) "s3l" else "csv")
    }

    fun stopAutomaticLogging() {
        commands.post {
            if (pendingAutomatic == null && activeLog?.origin != RecordingOrigin.AUTOMATIC) return@post
            closeActiveLog()
        }
    }

    fun stopLogging() {
        commands.post {
            closeActiveLog()
        }
    }

    fun setMark1() {
        commands.post { mark = 1 }
    }

    fun setMark2() {
        commands.post { mark = 2 }
    }

    fun setMark3() {
        commands.post { mark = 4 }
    }

    suspend fun logPacket(sensorsPacket: SensorsPacket) = commands.await {
        pendingAutomatic?.let { settings ->
            pendingAutomatic = null
            openLog(settings, RecordingOrigin.AUTOMATIC, sensorsPacket)
            return@await
        }
        val current = activeLog ?: return@await
        try {
            writePacket(current, sensorsPacket)
        } catch (failure: IOException) {
            closeActiveLog(failure)
        }
    }

    private fun writePacket(current: ActiveLog, sensorsPacket: SensorsPacket) {
        if (current.isBinary) {
            current.binaryStream!!.write(encoder.encodeBinaryRecord(sensorsPacket, mark, LocalTime.now()))
        } else {
            current.csvWriter!!.append(encoder.encodeCsvRow(sensorsPacket, mark, csvDelimiter, LocalTime.now()))
            current.csvWriter.flush()
        }
        mark = 0
    }

    private fun closeActiveLog(operationFailure: Exception? = null, incomplete: File? = null) {
        mark = 0
        pendingAutomatic = null
        mutableState.value = false
        val current = activeLog
        activeLog = null
        var failure = operationFailure
        try {
            current?.binaryStream?.close()
            current?.csvWriter?.close()
        } catch (closeFailure: IOException) {
            if (failure == null) failure = closeFailure else failure.addSuppressed(closeFailure)
        }
        if (incomplete != null && !runCatching { incomplete.delete() }.getOrDefault(false)) {
            Log.w("SecuLogger", "Could not remove incomplete sensor log")
        }
        if (failure is CancellationException) throw failure
        failure?.let { reportFailure("Sensor log I/O failed", it) }
    }

    private fun reportFailure(message: String, failure: Throwable) {
        Log.e("SecuLogger", message, failure)
        uiMessageQueue.publish(R.string.sensor_logger_io_error, UiMessageDuration.LONG)
    }

    private fun createLogFile(binary: Boolean): File {
        val base = if (binary) fileHelper.generateS3lFile else fileHelper.generateCsvFile
        if (base.createNewFile()) return base
        var suffix = 1
        while (true) {
            val candidate = File(base.parentFile, "${base.nameWithoutExtension}_$suffix.${base.extension}")
            if (candidate.createNewFile()) return candidate
            suffix++
        }
    }

    /** Flush accepted commands and stop the worker in tests before removing its files. */
    internal suspend fun shutdownForTests() {
        commands.closeAndJoin()
        loggerScope.coroutineContext[Job]?.cancelAndJoin()
    }

    internal suspend fun awaitCommandsForTests() {
        commands.await { Unit }
    }
}

enum class LogDeletionResult {
    Deleted,
    Active,
    Failed,
}
