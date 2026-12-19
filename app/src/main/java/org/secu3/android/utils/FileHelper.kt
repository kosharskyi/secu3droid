/*
 *    SecuDroid  - An open source, free manager for SECU-3 engine control unit
 *    Copyright (C) 2024 Vitaliy O. Kosharskyi. Ukraine, Kyiv
 *
 *    SECU-3  - An open source, free engine control unit
 *    Copyright (C) 2007-2024 Alexey A. Shabelnikov. Ukraine, Kyiv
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

package org.secu3.android.utils

import org.secu3.android.utils.prefs.LogExportDestination
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.DocumentsContract
import android.provider.MediaStore
import androidx.annotation.RequiresApi
import androidx.core.content.FileProvider
import androidx.core.net.toUri
import dagger.hilt.android.qualifiers.ApplicationContext
import org.threeten.bp.LocalDateTime
import org.threeten.bp.format.DateTimeFormatter
import java.io.File
import java.io.FileNotFoundException
import java.io.FileInputStream
import java.io.IOException
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.secu3.android.utils.analytics.UsageAnalytics
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class FileHelper @Inject constructor(
    @ApplicationContext private val context: Context,
    private val usageAnalytics: UsageAnalytics,
) {

    private val dateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private val rootDir = context.filesDir

    private val cacheDir = context.cacheDir

    val logsDir: File
        get() = File(rootDir, "logs").also {
            it.mkdir()
        }

    val listOfLogs: List<File>
        get() = try {
            val files = logsDir.listFiles() ?: throw IOException("Cannot list logs")
            orderLogFiles(files.toList(), dateTimeFormatter)
        } catch (failure: SecurityException) {
            throw IOException("Cannot access logs", failure)
        }

    val generateCsvFile: File
        get() {
            val name = LocalDateTime.now().format(dateTimeFormatter)
            return File(logsDir, "${name}.csv")
        }

    val generateS3lFile: File
        get() {
            val name = LocalDateTime.now().format(dateTimeFormatter)
            return File(logsDir, "${name}.s3l")
        }

    suspend fun getFileUri(file: File): Uri? = withContext(Dispatchers.IO) {
        try {
            if (!file.isFile) throw FileNotFoundException()
            FileInputStream(file).use { /* Verify read access without copying the log. */ }
        } catch (failure: SecurityException) {
            throw IOException(failure)
        }
        try {
            FileProvider.getUriForFile(context, "org.secu3.android.fileprovider", file)
        } catch (_: IllegalArgumentException) {
            null
        } catch (_: SecurityException) {
            null
        }
    }

    fun retainExportDirectoryPermission(uri: Uri, resultFlags: Int): Boolean {
        val grantedFlags = resultFlags and (Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
        return grantedFlags == 0 || runCatching {
            context.contentResolver.takePersistableUriPermission(uri, grantedFlags)
        }.isSuccess
    }

    fun saveLog(file: File, destination: LogExportDestination): String {
        return try {
            val result = when (destination) {
                LogExportDestination.DefaultDownloads -> saveLogToDefaultDownloads(file)
                is LogExportDestination.CustomTree -> saveLogToDirectoryUri(file, destination.uri)
            }
            usageAnalytics.logExportResult("success")
            result
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            usageAnalytics.logExportResult("failure")
            throw failure
        }
    }

    private fun saveLogToDefaultDownloads(file: File): String {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            return saveLogToMediaStoreDownloads(file)
        }

        val directory = File(
            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
            DEFAULT_LOG_EXPORT_DIRECTORY_NAME,
        ).also {
            it.mkdirs()
        }
        val destination = File(directory, file.name)
        file.copyTo(destination, overwrite = true)
        return defaultLogExportDirectoryLabel
    }

    private fun saveLogToDirectoryUri(file: File, directoryUri: String): String {
        val treeUri = directoryUri.toUri()
        val directoryDocumentUri = DocumentsContract.buildDocumentUriUsingTree(
            treeUri,
            DocumentsContract.getTreeDocumentId(treeUri),
        )
        val documentUri = DocumentsContract.createDocument(
            context.contentResolver,
            directoryDocumentUri,
            logFileMimeType(file),
            file.name,
        ) ?: throw IllegalStateException("Unable to create ${file.name}")

        try {
            context.contentResolver.openOutputStream(documentUri, "w")?.use { outputStream ->
                FileInputStream(file).use { inputStream ->
                    inputStream.copyTo(outputStream)
                }
            } ?: throw IOException("Unable to write ${file.name}")
        } catch (error: Exception) {
            try {
                if (!DocumentsContract.deleteDocument(context.contentResolver, documentUri)) {
                    error.addSuppressed(IOException("Unable to remove failed export ${file.name}"))
                }
            } catch (cleanupError: Exception) {
                if (cleanupError !== error) error.addSuppressed(cleanupError)
            }
            throw error
        }

        return directoryUri.toDirectoryLabel()
    }

    val defaultLogExportDirectoryLabel: String
        get() = "${Environment.DIRECTORY_DOWNLOADS}/$DEFAULT_LOG_EXPORT_DIRECTORY_NAME"

    @RequiresApi(Build.VERSION_CODES.Q)
    private fun saveLogToMediaStoreDownloads(file: File): String {
        val values = ContentValues().apply {
            put(MediaStore.Downloads.DISPLAY_NAME, file.name)
            put(MediaStore.Downloads.MIME_TYPE, logFileMimeType(file))
            put(MediaStore.Downloads.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/$DEFAULT_LOG_EXPORT_DIRECTORY_NAME")
            put(MediaStore.Downloads.IS_PENDING, 1)
        }

        val uri = context.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
            ?: throw IllegalStateException("Unable to create ${file.name}")

        try {
            context.contentResolver.openOutputStream(uri, "w")?.use { outputStream ->
                FileInputStream(file).use { inputStream ->
                    inputStream.copyTo(outputStream)
                }
            } ?: throw IllegalStateException("Unable to write ${file.name}")

            ContentValues().apply {
                put(MediaStore.Downloads.IS_PENDING, 0)
            }.also {
                context.contentResolver.update(uri, it, null, null)
            }
        } catch (e: Exception) {
            context.contentResolver.delete(uri, null, null)
            throw e
        }

        return defaultLogExportDirectoryLabel
    }

    private fun String.toDirectoryLabel(): String {
        return runCatching {
            val treeDocumentId = DocumentsContract.getTreeDocumentId(toUri())
            treeDocumentId.substringAfter(':').ifBlank { treeDocumentId }
        }.getOrDefault(this)
    }

    private companion object {
        const val DEFAULT_LOG_EXPORT_DIRECTORY_NAME = "Secu3"
    }

}

internal fun logFileMimeType(file: File): String = when (file.extension.lowercase(Locale.ROOT)) {
    "csv" -> "text/csv"
    else -> "application/octet-stream"
}

private data class LogFileOrder(
    val file: File,
    val timestamp: LocalDateTime?,
    val lastModified: Long,
)

internal fun orderLogFiles(files: List<File>, dateTimeFormatter: DateTimeFormatter): List<File> =
    files.asSequence()
        .filter(File::isFile)
        .map { file ->
            LogFileOrder(
                file = file,
                timestamp = runCatching {
                    val baseName = file.nameWithoutExtension.replace(Regex("_\\d+$"), "")
                    LocalDateTime.parse(baseName, dateTimeFormatter)
                }.getOrNull(),
                lastModified = file.lastModified(),
            )
        }
        .sortedWith { first, second ->
            when {
                first.timestamp != null && second.timestamp == null -> -1
                first.timestamp == null && second.timestamp != null -> 1
                first.timestamp != null && second.timestamp != null -> {
                    second.timestamp.compareTo(first.timestamp).takeIf { it != 0 }
                        ?: first.file.name.compareTo(second.file.name)
                }
                else -> second.lastModified.compareTo(first.lastModified).takeIf { it != 0 }
                    ?: first.file.name.compareTo(second.file.name)
            }
        }
        .map(LogFileOrder::file)
        .toList()
