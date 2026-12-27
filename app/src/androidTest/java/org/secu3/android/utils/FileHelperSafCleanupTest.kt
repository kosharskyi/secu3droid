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
package org.secu3.android.utils

import org.secu3.android.ui.logger.SecuLogsUiState
import android.content.ContentProvider
import android.content.ContentResolver
import android.content.ContentValues
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.ParcelFileDescriptor
import android.provider.DocumentsContract
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.test.platform.app.InstrumentationRegistry
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModelStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.io.IOException
import java.io.FileNotFoundException
import org.secu3.android.ui.logger.SecuLogsViewModel
import org.secu3.android.ui.logger.SecuLogsEffect
import org.secu3.android.ui.messages.UiMessageQueue
import org.secu3.android.utils.logger.SecuLogger
import org.secu3.android.utils.logger.SensorLogEncoder
import org.secu3.android.utils.prefs.IsolatedUserPrefs
import org.secu3.android.utils.prefs.UserPrefs
import org.secu3.android.utils.analytics.UsageAnalytics
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.TimeUnit
import java.util.concurrent.CountDownLatch

class FileHelperSafCleanupTest {
    private lateinit var root: File
    private lateinit var context: Context
    private lateinit var helper: FileHelper
    private lateinit var provider: FakeDocumentsProvider
    private lateinit var treeUri: Uri
    private lateinit var analyticsPrefs: IsolatedUserPrefs
    private lateinit var analytics: UsageAnalytics
    private val analyticsEvents = CopyOnWriteArrayList<Pair<String, Bundle>>()

    @Before
    fun setUp() {
        assumeTrue(Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q)
        val base = InstrumentationRegistry.getInstrumentation().targetContext
        analyticsPrefs = IsolatedUserPrefs(base, "saf-analytics-${System.nanoTime()}")
        analytics = UsageAnalytics(
            base,
            analyticsPrefs.prefs,
            debugBuild = false,
            updateSdkCollection = {},
            sendEvent = { name, params -> analyticsEvents += name to Bundle(params) },
        )
        runBlocking { analytics.setUserConsent(true) }
        root = File(base.cacheDir, "saf-cleanup-${System.nanoTime()}").apply { mkdirs() }
        provider = FakeDocumentsProvider(File(root, "provider-output"))
        val resolver = ContentResolver.wrap(provider)
        context = object : ContextWrapper(base) {
            override fun getFilesDir() = File(root, "files").also { it.mkdirs() }
            override fun getCacheDir() = File(root, "cache").also { it.mkdirs() }
            override fun getContentResolver() = resolver
        }
        helper = FileHelper(context, analytics)
        treeUri = DocumentsContract.buildTreeDocumentUri(AUTHORITY, "primary:TestLogs")
        runBlocking { analyticsPrefs.prefs.setLogExportDirectoryUri(treeUri.toString()) }
    }

    @After
    fun tearDown() {
        if (::root.isInitialized) root.deleteRecursively()
        if (::analyticsPrefs.isInitialized) runBlocking { analyticsPrefs.close() }
    }

    @Test
    fun customTreeExportKeepsSuccessfullyWrittenDocumentAndUsesCsvMime() = runBlocking {
        analyticsEvents.clear()
        val source = File(root, "engine.CSV").apply { writeText("rpm;map\n1000;42\n") }

        val destination = helper.exportLog(source, analyticsPrefs.prefs)

        assertEquals("TestLogs", destination)
        assertEquals("text/csv", provider.createdMimeType)
        assertEquals("engine.CSV", provider.createdDisplayName)
        assertEquals("rpm;map\n1000;42\n", provider.outputFile.readText())
        assertEquals(0, provider.deleteCalls)
        assertExportResult("success")
    }

    @Test
    fun defaultDownloadsMediaStoreExportReportsOnlyAfterPendingWriteIsPublished() = runBlocking {
        analyticsEvents.clear()
        analyticsPrefs.prefs.setLogExportDirectoryUri(null)
        val source = File(root, "downloads-${System.nanoTime()}.csv").apply { writeText("rpm;map") }

        val destination = helper.exportLog(source, analyticsPrefs.prefs)

        assertEquals(helper.defaultLogExportDirectoryLabel, destination)
        assertEquals("rpm;map", provider.outputFile.readText())
        assertEquals(1, provider.insertCalls)
        assertEquals(1, provider.updateCalls)
        assertEquals(0, provider.publishedPendingValue)
        assertExportResult("success")
    }

    @Test
    fun failedResetKeepsPreviousTree() = runBlocking {
        val readOnly = object : DataStore<Preferences> by analyticsPrefs.dataStore {
            override suspend fun updateData(transform: suspend (Preferences) -> Preferences): Preferences {
                throw IOException("simulated settings write failure")
            }
        }
        val prefs = UserPrefs(context, readOnly)
        val error = runCatching { helper.changeExportFolder(prefs, null) }.exceptionOrNull()
        assertTrue(error is IOException)
        assertEquals(treeUri.toString(), prefs.settings.first().logExportDirectoryUri)
        assertTrue(analyticsEvents.none { it.first == "log_export_result" })
    }

    @Test
    fun malformedSavedFolderNeverFallsBackToDownloads() = runBlocking {
        val prefs = analyticsPrefs.prefs
        prefs.setLogExportDirectoryUri("invalid")
        val source = File(root, "log.csv").apply { writeText("data") }
        val error = runCatching { helper.exportLog(source, prefs) }.exceptionOrNull()
        assertTrue(error is FileHelper.ExportFolderUnavailable)
        assertEquals(0, provider.insertCalls)
        assertEquals(0, provider.createCalls)
        assertEquals("invalid", prefs.settings.first().logExportDirectoryUri)
        assertExportResult("failure")
    }

    @Test
    fun resettingFolderWaitsForActiveExportAndKeepsItsFile() = runBlocking {
        val prefs = analyticsPrefs.prefs
        val source = File(root, "active.s3l").apply { writeText("selected data") }
        val opened = CountDownLatch(1)
        val finish = CountDownLatch(1)
        provider.beforeOpen = {
            opened.countDown()
            check(finish.await(10, TimeUnit.SECONDS))
        }
        val writing = async(Dispatchers.IO) { helper.exportLog(source, prefs) }
        try {
            assertTrue(opened.await(5, TimeUnit.SECONDS))
            val reset = async(start = CoroutineStart.UNDISPATCHED) { helper.changeExportFolder(prefs, null) }
            assertNull(withTimeoutOrNull(250) { reset.await() })
            assertEquals(treeUri.toString(), prefs.settings.first().logExportDirectoryUri)
            finish.countDown()
            assertEquals("TestLogs", writing.await())
            assertEquals(FileHelper.FolderResult.Saved, reset.await())
            assertNull(prefs.settings.first().logExportDirectoryUri)
            assertEquals("selected data", provider.outputFile.readText())
            assertEquals(0, provider.deleteCalls)
            assertExportResult("success")
        } finally {
            finish.countDown()
        }
    }

    @Test
    fun restoredPendingExportIsConsumedOnlyOnceAfterPermissionGrant() = runBlocking {
        val source = File(root, "restored.csv").apply { writeText("selected log") }
        val state = SavedStateHandle(mapOf(SecuLogsViewModel.KEY_PENDING_EXPORT to source.absolutePath))
        withLogsViewModel(state) { viewModel ->
            InstrumentationRegistry.getInstrumentation().runOnMainSync {
                viewModel.onDownloadPermissionResult(true)
                assertNull(state.get<String>(SecuLogsViewModel.KEY_PENDING_EXPORT))
                viewModel.onDownloadPermissionResult(true)
            }

            assertEquals(SecuLogsEffect.ExportSucceeded("TestLogs"), withTimeout(5_000) { viewModel.effects.first() })
            assertEquals(1, provider.createCalls)
            assertEquals(source.name, provider.createdDisplayName)
            assertEquals("selected log", provider.outputFile.readText())
            assertNull(withTimeoutOrNull(300) { viewModel.effects.first() })
        }
    }

    @Test
    fun missingSourceAfterDocumentCreationReportsOnlyExportFailure() = runBlocking {
        withLogsViewModel(SavedStateHandle()) { viewModel ->
            viewModel.exportFile(File(root, "missing.csv"))
            assertEquals(SecuLogsEffect.ExportFailed, withTimeout(5_000) { viewModel.effects.first() })
            assertEquals(1, provider.deleteCalls)
            assertExportResult("failure")
        }
    }

    @Test
    fun deniedPendingExportIsConsumedWithoutCreatingADocument() = runBlocking {
        val source = File(root, "denied.csv").apply { writeText("private log") }
        val state = SavedStateHandle()
        withLogsViewModel(state) { viewModel ->
            InstrumentationRegistry.getInstrumentation().runOnMainSync {
                viewModel.requestDownloadPermission(source)
                assertEquals(source.absolutePath, state.get<String>(SecuLogsViewModel.KEY_PENDING_EXPORT))
                viewModel.onDownloadPermissionResult(false)
                assertNull(state.get<String>(SecuLogsViewModel.KEY_PENDING_EXPORT))
                viewModel.onDownloadPermissionResult(true)
                viewModel.onDownloadPermissionResult(false)
            }

            assertEquals(SecuLogsEffect.PermissionDenied, withTimeout(5_000) { viewModel.effects.first() })
            assertEquals(0, provider.createCalls)
            assertFalse(provider.outputFile.exists())
            assertNull(withTimeoutOrNull(300) { viewModel.effects.first() })
        }
    }

    private suspend fun withLogsViewModel(
        state: SavedStateHandle,
        helper: FileHelper = this.helper,
        block: suspend (SecuLogsViewModel) -> Unit,
    ) {
        val fixture = IsolatedUserPrefs(context, "pending-export-${System.nanoTime()}")
        val logger = SecuLogger(fixture.prefs, helper, UiMessageQueue(), SensorLogEncoder(), org.secu3.android.utils.analytics.UsageAnalytics(context, fixture.prefs))
        val store = ViewModelStore()
        lateinit var viewModel: SecuLogsViewModel
        try {
            fixture.prefs.setLogExportDirectoryUri(treeUri.toString())
            InstrumentationRegistry.getInstrumentation().runOnMainSync {
                viewModel = SecuLogsViewModel(helper, fixture.prefs, state, logger)
                store.put("pending-export", viewModel)
            }
            block(viewModel)
        } finally {
            InstrumentationRegistry.getInstrumentation().runOnMainSync { store.clear() }
            logger.shutdownForTests()
            fixture.close()
        }
    }

    @Test
    fun shareIntentUsesExportMimeForSelectedFile() = runBlocking {
        val base = InstrumentationRegistry.getInstrumentation().targetContext
        val realHelper = FileHelper(base, analytics)
        val csv = File.createTempFile("share-mime-", ".CSV", realHelper.logsDir).apply { writeText("csv-data") }
        val s3l = File.createTempFile("share-mime-", ".S3L", realHelper.logsDir).apply { writeBytes(byteArrayOf(1, 2, 3)) }
        try {
            withLogsViewModel(SavedStateHandle(), realHelper) { viewModel ->
                val csvIntent = requireNotNull(viewModel.getShareIntent(csv))
                val csvUri = csvIntent.getParcelableExtra<Uri>(Intent.EXTRA_STREAM)
                assertEquals(Intent.ACTION_SEND, csvIntent.action)
                assertEquals("text/csv", csvIntent.type)
                assertEquals("content", csvUri?.scheme)
                assertEquals(csv.name, csvUri?.lastPathSegment)
                assertEquals("csv-data", base.contentResolver.openInputStream(csvUri!!)?.use { it.bufferedReader().readText() })
                assertEquals(Intent.FLAG_GRANT_READ_URI_PERMISSION, csvIntent.flags)

                val s3lIntent = requireNotNull(viewModel.getShareIntent(s3l))
                val s3lUri = s3lIntent.getParcelableExtra<Uri>(Intent.EXTRA_STREAM)
                assertEquals("application/octet-stream", s3lIntent.type)
                assertEquals(s3l.name, s3lUri?.lastPathSegment)
                assertEquals(byteArrayOf(1, 2, 3).toList(), base.contentResolver.openInputStream(s3lUri!!)?.use { it.readBytes().toList() })
                assertEquals(Intent.FLAG_GRANT_READ_URI_PERMISSION, s3lIntent.flags)

                val other = File.createTempFile("share-mime-", ".bin", realHelper.logsDir)
                try {
                    assertEquals("application/octet-stream", requireNotNull(viewModel.getShareIntent(other)).type)
                } finally {
                    other.delete()
                }
            }
        } finally {
            csv.delete()
            s3l.delete()
        }
    }

    @Test
    fun logListReadFailureCanRetryToAnEmptyDirectory() = runBlocking {
        val path = File(context.filesDir, "logs")
        assertTrue(path.createNewFile())
        withLogsViewModel(SavedStateHandle()) { viewModel ->
            withTimeout(5_000) { viewModel.state.first { it == SecuLogsUiState.Error } }
            assertTrue(path.delete())
            viewModel.refreshFiles()
            withTimeout(5_000) { viewModel.state.first { it == SecuLogsUiState.Loaded(emptyList()) } }
        }
    }

    @Test
    fun missingShareSourceRefreshesOnlyTheMissingRow() = runBlocking {
        val removed = File(helper.logsDir, "removed.csv").apply { writeText("removed") }
        val retained = File(helper.logsDir, "retained.s3l").apply { writeText("retained") }
        withLogsViewModel(SavedStateHandle()) { viewModel ->
            withTimeout(5_000) { viewModel.state.first { it is SecuLogsUiState.Loaded && removed in it.files } }
            assertTrue(removed.delete())
            assertNull(viewModel.getShareIntent(removed))
            assertEquals(SecuLogsEffect.LogUnavailable, withTimeout(5_000) { viewModel.effects.first() })
            withTimeout(5_000) { viewModel.state.first { it == SecuLogsUiState.Loaded(listOf(retained)) } }
            assertNull(viewModel.getShareIntent(helper.logsDir))
            assertEquals(SecuLogsEffect.LogUnavailable, withTimeout(5_000) { viewModel.effects.first() })
        }
    }

    @Test
    fun unreadableLogCannotBeShared() = runBlocking {
        val file = File(helper.logsDir, "private.csv").apply { writeText("private") }
        assertTrue(file.setReadable(false, false))
        withLogsViewModel(SavedStateHandle()) { viewModel ->
            assertNull(viewModel.getShareIntent(file))
            assertEquals(SecuLogsEffect.LogUnavailable, withTimeout(5_000) { viewModel.effects.first() })
        }
    }

    @Test
    fun readableFileOutsideProviderPathsCannotBeShared() = runBlocking {
        val outside = File(root, "outside.csv").apply { writeText("outside") }
        withLogsViewModel(SavedStateHandle()) { viewModel ->
            assertNull(viewModel.getShareIntent(outside))
            assertEquals(SecuLogsEffect.ShareFailed, withTimeout(5_000) { viewModel.effects.first() })
        }
    }

    @Test
    fun outputOpenFailureDeletesCreatedDocument() = runBlocking {
        analyticsEvents.clear()
        val source = File(root, "engine.s3l").apply { writeBytes(byteArrayOf(1, 2, 3)) }
        provider.failOpen = true

        val error = runCatching { helper.exportLog(source, analyticsPrefs.prefs) }.exceptionOrNull()

        assertTrue(error is FileNotFoundException)
        assertEquals("application/octet-stream", provider.createdMimeType)
        assertEquals(1, provider.deleteCalls)
        assertEquals(provider.createdDocumentUri, provider.deletedDocumentUri)
        assertFalse(provider.outputFile.exists())
        assertExportResult("failure")
    }

    @Test
    fun sourceReadFailureDeletesCreatedDocument() = runBlocking {
        analyticsEvents.clear()
        val source = File(root, "missing.csv")

        val error = runCatching { helper.exportLog(source, analyticsPrefs.prefs) }.exceptionOrNull()

        assertTrue(error is FileNotFoundException)
        assertTrue(error?.message.orEmpty().contains("missing.csv"))
        assertEquals(1, provider.deleteCalls)
        assertEquals(provider.createdDocumentUri, provider.deletedDocumentUri)
        assertFalse(provider.outputFile.exists())
        assertExportResult("failure")
    }

    @Test
    fun cleanupFailureIsSuppressedWithoutReplacingOriginalWriteFailure() = runBlocking {
        analyticsEvents.clear()
        val source = File(root, "engine.csv").apply { writeText("data") }
        provider.failOpen = true
        provider.failDelete = true

        val error = runCatching { helper.exportLog(source, analyticsPrefs.prefs) }.exceptionOrNull()

        assertSame(provider.openFailure, error)
        assertEquals(provider.createdDocumentUri, provider.deletedDocumentUri)
        assertEquals(1, error?.suppressed?.size)
        assertEquals("cleanup failed", error?.suppressed?.single()?.message)
        assertExportResult("failure")
    }

    @Test
    fun cancelledExportCleansCreatedDocumentWithoutRecordingFailure() = runBlocking {
        val source = File(root, "cancelled.csv").apply { writeText("data") }
        provider.cancelOpen = true

        val error = runCatching { helper.exportLog(source, analyticsPrefs.prefs) }.exceptionOrNull()

        assertTrue(error is CancellationException)
        assertEquals(1, provider.deleteCalls)
        assertTrue(analyticsEvents.none { it.first == "log_export_result" })
    }

    private fun assertExportResult(result: String) {
        val event = analyticsEvents.single { it.first == "log_export_result" }
        assertEquals(result, event.second.getString("result"))
        assertEquals(1, analyticsEvents.count { it.first == "log_export_result" })
    }

    private class FakeDocumentsProvider(val outputFile: File) : ContentProvider() {
        var beforeOpen: (() -> Unit)? = null
        var failOpen = false
        var cancelOpen = false
        var failDelete = false
        var deleteCalls = 0
        var createCalls = 0
        var insertCalls = 0
        var updateCalls = 0
        var publishedPendingValue = -1
        var createdMimeType: String? = null
        var createdDisplayName: String? = null
        var createdDocumentUri: Uri? = null
        var deletedDocumentUri: Uri? = null
        val openFailure = FileNotFoundException("output open failed")

        override fun onCreate() = true

        override fun call(authority: String, method: String, arg: String?, extras: Bundle?): Bundle? = when (method) {
            METHOD_CREATE_DOCUMENT -> {
                createCalls++
                createdMimeType = extras?.getString(DocumentsContract.Document.COLUMN_MIME_TYPE)
                createdDisplayName = extras?.getString(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
                createdDocumentUri = Uri.parse("content://$AUTHORITY/document/new")
                Bundle().apply { putParcelable(EXTRA_URI, createdDocumentUri) }
            }
            METHOD_DELETE_DOCUMENT -> {
                deleteCalls++
                deletedDocumentUri = extras?.getParcelable(EXTRA_URI)
                if (failDelete) throw IllegalStateException("cleanup failed")
                outputFile.delete()
                Bundle()
            }
            else -> error("Unexpected documents operation: $method")
        }

        override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
            beforeOpen?.invoke()
            if (cancelOpen) throw CancellationException("test cancellation")
            if (failOpen) throw openFailure
            outputFile.parentFile?.mkdirs()
            return ParcelFileDescriptor.open(
                outputFile,
                ParcelFileDescriptor.MODE_CREATE or ParcelFileDescriptor.MODE_TRUNCATE or ParcelFileDescriptor.MODE_WRITE_ONLY,
            )
        }

        override fun query(uri: Uri, projection: Array<out String>?, selection: String?, selectionArgs: Array<out String>?, sortOrder: String?): Cursor =
            MatrixCursor(projection ?: emptyArray())

        override fun getType(uri: Uri): String? = null
        override fun insert(uri: Uri, values: ContentValues?): Uri? {
            insertCalls++
            createdMimeType = values?.getAsString("mime_type")
            createdDisplayName = values?.getAsString("_display_name")
            return Uri.parse("content://$AUTHORITY/document/media")
        }
        override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0
        override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int {
            updateCalls++
            publishedPendingValue = values?.getAsInteger("is_pending") ?: -1
            return 1
        }
    }

    private companion object {
        const val AUTHORITY = "org.secu3.android.test.documents"
        const val METHOD_CREATE_DOCUMENT = "android:createDocument"
        const val METHOD_DELETE_DOCUMENT = "android:deleteDocument"
        const val EXTRA_URI = "uri"
    }
}
