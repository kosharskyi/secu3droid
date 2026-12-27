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

import org.secu3.android.utils.logger.SecuLogger.RecordingOrigin
import org.secu3.android.utils.FileHelper

import android.content.Context
import android.content.ContextWrapper
import android.os.Bundle
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.secu3.android.models.packets.input.SensorsPacket
import org.secu3.android.ui.messages.UiMessageQueue
import org.secu3.android.utils.prefs.IsolatedUserPrefs
import org.secu3.android.utils.prefs.UserPrefs
import java.io.File
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.TimeUnit
import org.secu3.android.utils.analytics.UsageAnalytics
import kotlin.concurrent.thread

class SecuLoggerDeleteTest {
    private lateinit var testRoot: File
    private lateinit var context: Context
    private lateinit var logger: SecuLogger
    private lateinit var prefs: UserPrefs
    private lateinit var files: FileHelper
    private lateinit var prefsFixture: IsolatedUserPrefs
    private lateinit var messages: UiMessageQueue

    @Before
    fun setUp() {
        val base = InstrumentationRegistry.getInstrumentation().targetContext
        testRoot = File(base.cacheDir, "secu-logger-delete-${UUID.randomUUID()}").also { it.mkdirs() }
        context = object : ContextWrapper(base) {
            override fun getFilesDir() = File(testRoot, "files").also { it.mkdirs() }
            override fun getCacheDir() = File(testRoot, "cache").also { it.mkdirs() }
        }
        prefsFixture = IsolatedUserPrefs(context, testRoot.name)
        prefs = prefsFixture.prefs
        val analytics = org.secu3.android.utils.analytics.UsageAnalytics(context, prefs)
        files = FileHelper(context, analytics)
        messages = UiMessageQueue()
        logger = SecuLogger(prefs, files, messages, SensorLogEncoder(), analytics)
    }

    @After
    fun tearDown() {
        runBlocking {
            logger.stopLogging()
            logger.awaitCommandsForTests()
            logger.shutdownForTests()
            prefsFixture.close()
        }
        testRoot.deleteRecursively()
    }

    @Test
    fun recordingStartedAnalyticsFollowsOneSuccessfulNewFileOpen() = runBlocking {
        val events = CopyOnWriteArrayList<Pair<String, Bundle>>()
        val analytics = UsageAnalytics(
            context,
            prefs,
            debugBuild = false,
            updateSdkCollection = {},
            sendEvent = { name, params -> events += name to Bundle(params) },
        )
        val recordingLogger = SecuLogger(prefs, files, messages, SensorLogEncoder(), analytics)
        try {
            analytics.setUserConsent(true)
            analytics.start()
            recordingLogger.startLogging(RecordingOrigin.MANUAL)
            withTimeout(5_000) { recordingLogger.awaitCommandsForTests() }
            recordingLogger.startLogging(RecordingOrigin.MANUAL)
            withTimeout(5_000) { recordingLogger.awaitCommandsForTests() }

            assertTrue(recordingLogger.isLoggerStarted)
            assertEquals(1, events.count { it.first == "log_recording_started" })
            assertEquals("csv", events.single().second.getString("format"))

            recordingLogger.stopLogging()
            prefs.setBinaryLogFormatEnabled(true)
            recordingLogger.startLogging(RecordingOrigin.AUTOMATIC)
            recordingLogger.stopAutomaticLogging()
            recordingLogger.startLogging(RecordingOrigin.AUTOMATIC)
            recordingLogger.awaitCommandsForTests()
            assertEquals(1, events.size)
            recordingLogger.logPacket(SensorsPacket())
            recordingLogger.logPacket(SensorsPacket())
            assertEquals(listOf("csv", "s3l"), events.map { it.second.getString("format") })
        } finally {
            recordingLogger.stopLogging()
            withTimeout(5_000) { recordingLogger.awaitCommandsForTests() }
            recordingLogger.shutdownForTests()
            analytics.stopForTests()
        }
    }

    @Test
    fun automaticStopUsesTheOriginOfTheOpenFileInCommandOrder() = runBlocking {
        prefs.setBinaryLogFormatEnabled(true)
        logger.startLogging(RecordingOrigin.AUTOMATIC)
        logger.startLogging(RecordingOrigin.MANUAL)
        logger.awaitCommandsForTests()
        assertTrue(logger.isLoggerStarted)
        logger.stopAutomaticLogging()
        logger.awaitCommandsForTests()
        assertFalse(logger.isLoggerStarted)

        logger.startLogging(RecordingOrigin.MANUAL)
        logger.stopAutomaticLogging()
        logger.awaitCommandsForTests()
        assertTrue(logger.isLoggerStarted)
    }

    @Test
    fun automaticCsvKeepsStartSettingsAndFirstMarkUntilTheFirstPacket() = runBlocking {
        prefs.setCsvTitleEnabled(true)
        prefs.setCsvDelimiter("|")
        logger.startLogging(RecordingOrigin.AUTOMATIC)
        logger.awaitCommandsForTests()
        assertTrue(logger.isLoggerStarted)
        assertTrue(files.listOfLogs.isEmpty())
        prefs.setBinaryLogFormatEnabled(true)
        prefs.setCsvTitleEnabled(false)
        prefs.setCsvDelimiter(";")
        logger.setMark1()
        logger.setMark3()
        logger.startLogging(RecordingOrigin.MANUAL)
        logger.logPacket(SensorsPacket(rpm = 1234))
        val file = files.listOfLogs.single()
        assertEquals("csv", file.extension)
        assertEquals(LogDeletionResult.Active, logger.deleteLogFile(file))
        logger.logPacket(SensorsPacket(rpm = 2345))
        logger.stopAutomaticLogging()
        logger.awaitCommandsForTests()
        assertFalse(logger.isLoggerStarted)
        val rows = file.readLines()
        assertEquals(3, rows.size)
        assertTrue(rows.first().startsWith("Time|"))
        val data = rows.drop(1).map { it.split('|') }
        assertEquals(listOf("1234", "2345"), data.map { it[1].trim() })
        assertEquals(listOf("4", "0"), data.map { it[it.lastIndex - 2].trim() })
    }

    @Test
    fun stoppedAutomaticStartLeavesNoFileAndNoPendingMark() = runBlocking {
        for (binary in listOf(false, true)) {
            prefs.setBinaryLogFormatEnabled(binary)
            logger.startLogging(RecordingOrigin.AUTOMATIC)
            logger.setMark2()
            logger.stopLogging()
            logger.logPacket(SensorsPacket())
            assertFalse(logger.isLoggerStarted)
            assertTrue(files.listOfLogs.isEmpty())
        }
        prefs.setBinaryLogFormatEnabled(false)
        logger.startLogging(RecordingOrigin.AUTOMATIC)
        logger.logPacket(SensorsPacket())
        val columns = files.listOfLogs.single().readLines().single().split(';')
        assertEquals("0", columns[columns.lastIndex - 2].trim())
    }

    @Test
    fun automaticOpenFailureRequiresANewStart() = runBlocking {
        val path = File(context.filesDir, "logs")
        path.writeText("not a directory")
        logger.startLogging(RecordingOrigin.AUTOMATIC)
        logger.awaitCommandsForTests()
        assertTrue(logger.isLoggerStarted)
        logger.logPacket(SensorsPacket())
        assertFalse(logger.isLoggerStarted)
        assertTrue(path.delete())
        logger.logPacket(SensorsPacket())
        assertTrue(files.listOfLogs.isEmpty())
        assertEquals(1, messages.pending.value.count { it.textRes == org.secu3.android.R.string.sensor_logger_io_error })
        logger.startLogging(RecordingOrigin.AUTOMATIC)
        logger.logPacket(SensorsPacket())
        assertTrue(files.listOfLogs.single().length() > 0L)
    }

    @Test
    fun failedFirstCsvRowRemovesOnlyTheNewFileAndDisarmsRecording() = runBlocking {
        val existing = File(files.logsDir, "existing.csv").apply { writeText("keep") }
        prefs.setCsvTitleEnabled(true)
        // Force a formatting exception after the header has been written.
        prefs.setCsvDelimiter("%q")
        logger.startLogging(RecordingOrigin.AUTOMATIC)
        logger.logPacket(SensorsPacket())
        assertFalse(logger.isLoggerStarted)
        assertEquals(listOf(existing), files.listOfLogs)
        assertEquals("keep", existing.readText())
        prefs.setCsvDelimiter(";")
        logger.logPacket(SensorsPacket())
        assertEquals(listOf(existing), files.listOfLogs)
        assertEquals(1, messages.pending.value.count { it.textRes == org.secu3.android.R.string.sensor_logger_io_error })
        logger.startLogging(RecordingOrigin.AUTOMATIC)
        logger.logPacket(SensorsPacket())
        assertEquals(2, files.listOfLogs.single { it != existing }.readLines().size)
    }

    @Test
    fun activeCsvLogCannotBeDeletedAndRecordingAndPendingMarkContinue() = runBlocking {
        prefs.setBinaryLogFormatEnabled(false)
        logger.startLogging(RecordingOrigin.MANUAL)
        logger.awaitCommandsForTests()
        val activeFile = files.listOfLogs.single()
        logger.setMark1()
        logger.setMark2()
        logger.setMark3()
        logger.startLogging(RecordingOrigin.AUTOMATIC)
        logger.stopAutomaticLogging()

        assertEquals(LogDeletionResult.Active, logger.deleteLogFile(activeFile))
        assertTrue(logger.isLoggerStarted)
        logger.logPacket(SensorsPacket())
        logger.logPacket(SensorsPacket())
        logger.stopLogging()
        logger.awaitCommandsForTests()

        val firstSessionMarks = activeFile.readText().trimEnd().split("\r\n").map { row ->
            val columns = row.split(';')
            columns[columns.lastIndex - 2].trim()
        }
        assertEquals(listOf("4", "0"), firstSessionMarks)

        val filesBeforeRestart = files.listOfLogs.toSet()
        logger.setMark2()
        logger.startLogging(RecordingOrigin.MANUAL)
        logger.awaitCommandsForTests()
        val restartedFile = files.listOfLogs.singleOrNull { it !in filesBeforeRestart } ?: activeFile
        logger.logPacket(SensorsPacket())
        logger.stopLogging()
        logger.awaitCommandsForTests()

        val restartedMarkColumns = restartedFile.readText().trimEnd().split("\r\n").map { row ->
            val columns = row.split(';')
            columns[columns.lastIndex - 2].trim()
        }
        assertEquals("0", restartedMarkColumns.last())
        assertEquals(LogDeletionResult.Deleted, logger.deleteLogFile(activeFile))
        assertFalse(activeFile.exists())
    }

    @Test
    fun activeS3lLogCannotBeDeletedAndRecordingContinues() = runBlocking {
        prefs.setBinaryLogFormatEnabled(true)
        logger.startLogging(RecordingOrigin.MANUAL)
        logger.awaitCommandsForTests()
        val activeFile = files.listOfLogs.single()

        assertEquals(LogDeletionResult.Active, logger.deleteLogFile(activeFile))
        logger.logPacket(SensorsPacket())
        logger.stopLogging()
        logger.awaitCommandsForTests()

        assertEquals(252L, activeFile.length())
        assertEquals(LogDeletionResult.Deleted, logger.deleteLogFile(activeFile))
    }

    @Test
    fun loggerHasNoAutomaticPolicyAndDoesNotUseControlVisibilityAsPermission() = runBlocking {
        assertFalse(prefs.settings.first().showLogControls)
        assertFalse(prefs.settings.first().isAutoLoggingEnabled)
        logger.logPacket(SensorsPacket(rpm = 500))
        logger.awaitCommandsForTests()
        assertFalse(logger.isLoggerStarted)
        assertTrue(files.listOfLogs.isEmpty())

        prefs.setShowLogControls(true)
        prefs.setAutoLoggingEnabled(true)
        logger.logPacket(SensorsPacket(rpm = 1_000))
        logger.awaitCommandsForTests()
        assertFalse("logger has no automatic-start policy", logger.isLoggerStarted)

        logger.startLogging(RecordingOrigin.MANUAL)
        withTimeout(5_000) { logger.state.first { it } }
        val activeFile = files.listOfLogs.single()
        prefs.setShowLogControls(false)
        prefs.setAutoLoggingEnabled(false)
        logger.logPacket(SensorsPacket(rpm = 2_000))
        assertTrue("settings policy is owned by manager, not logger", logger.isLoggerStarted)
        assertTrue(activeFile.readText().contains("2000"))
        logger.stopLogging()
        logger.awaitCommandsForTests()
        assertFalse(logger.isLoggerStarted)
    }

    @Test
    fun openFailurePublishesErrorAndLoggerCanRestart() = runBlocking {
        prefs.setBinaryLogFormatEnabled(false)
        val logsPath = File(context.filesDir, "logs")
        logsPath.deleteRecursively()
        logsPath.writeText("not a directory")

        logger.startLogging(RecordingOrigin.MANUAL)
        logger.awaitCommandsForTests()
        assertFalse(logger.isLoggerStarted)
        val error = messages.pending.value.single { it.textRes == org.secu3.android.R.string.sensor_logger_io_error }

        messages.acknowledge(error.id)
        assertTrue(messages.pending.value.none { it.textRes == org.secu3.android.R.string.sensor_logger_io_error })

        assertTrue(logsPath.delete())
        logger.startLogging(RecordingOrigin.MANUAL)
        logger.awaitCommandsForTests()
        assertTrue(logger.isLoggerStarted)
        logger.stopLogging()
        logger.awaitCommandsForTests()
    }

    @Test
    fun writeFailureClosesActiveFilePublishesOneErrorAndAllowsRestart() = runBlocking {
        prefs.setBinaryLogFormatEnabled(false)
        logger.startLogging(RecordingOrigin.MANUAL)
        logger.awaitCommandsForTests()
        val activeLogField = SecuLogger::class.java.getDeclaredField("activeLog").apply { isAccessible = true }
        val activeLog = activeLogField.get(logger)
        val writerField = activeLog!!::class.java.getDeclaredField("csvWriter").apply { isAccessible = true }
        (writerField.get(activeLog) as java.io.FileWriter).close()

        logger.logPacket(SensorsPacket(rpm = 1_500))
        logger.awaitCommandsForTests()

        assertFalse(logger.isLoggerStarted)
        assertEquals(
            1,
            messages.pending.value.count { it.textRes == org.secu3.android.R.string.sensor_logger_io_error },
        )

        logger.startLogging(RecordingOrigin.MANUAL)
        logger.awaitCommandsForTests()
        assertTrue(logger.isLoggerStarted)
        assertEquals(
            1,
            messages.pending.value.count { it.textRes == org.secu3.android.R.string.sensor_logger_io_error },
        )
        logger.stopLogging()
        logger.awaitCommandsForTests()
    }

    @Test
    fun unrelatedLogCanBeDeletedWhileRecordingAndDeleteFailureIsReported() = runBlocking {
        prefs.setBinaryLogFormatEnabled(false)
        logger.startLogging(RecordingOrigin.MANUAL)
        logger.awaitCommandsForTests()
        val activeFile = files.listOfLogs.single()
        val unrelatedFile = File(files.logsDir, "unrelated.csv").apply { writeText("old") }

        assertEquals(LogDeletionResult.Deleted, logger.deleteLogFile(unrelatedFile))
        assertTrue(logger.isLoggerStarted)
        logger.logPacket(SensorsPacket())
        assertTrue(activeFile.length() > 0)

        val nonEmptyDirectory = File(files.logsDir, "directory.csv").apply {
            mkdir()
            File(this, "child").writeText("keep")
        }
        assertEquals(LogDeletionResult.Failed, logger.deleteLogFile(nonEmptyDirectory))
        assertTrue(logger.isLoggerStarted)
    }

    @Test
    fun startEnqueuesWithoutWaitingForDeletionAndRunsAfterIt() = runBlocking {
        prefs.setBinaryLogFormatEnabled(false)
        val fileEnteredDelete = CountDownLatch(1)
        val allowDelete = CountDownLatch(1)
        val fileToDelete = File(files.logsDir, "blocking.csv").apply { writeText("old") }
        val blockingFile = object : File(fileToDelete.absolutePath) {
            override fun delete(): Boolean {
                fileEnteredDelete.countDown()
                check(allowDelete.await(5, TimeUnit.SECONDS))
                return super.delete()
            }
        }
        var result: LogDeletionResult? = null
        val deleteThread = thread {
            result = runBlocking { logger.deleteLogFile(blockingFile) }
        }
        try {
            assertTrue(fileEnteredDelete.await(5, TimeUnit.SECONDS))
            logger.startLogging(RecordingOrigin.MANUAL)
            assertFalse(logger.isLoggerStarted)
        } finally {
            allowDelete.countDown()
            deleteThread.join(5_000)
        }

        assertEquals(LogDeletionResult.Deleted, result)
        logger.awaitCommandsForTests()
        assertTrue(logger.isLoggerStarted)
        logger.logPacket(SensorsPacket())
        logger.stopLogging()
        assertTrue(files.logsDir.listFiles()?.any { it.extension == "csv" && it.length() > 0 } == true)
    }
}
