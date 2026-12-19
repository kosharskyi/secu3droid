package org.secu3.android.ui.logger

import android.app.Instrumentation
import android.content.ActivityNotFoundException
import android.content.Intent
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToKey
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.secu3.android.R
import org.secu3.android.ui.LOGS_ROUTE
import org.secu3.android.ui.MainActivity

class SecuLogsShareTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    @Test fun missingLogIsRemovedWithoutOpeningChooser() {
        checkShareFailure(deleteSource = true) { error("A missing file cannot be shared") }
    }

    @Test fun missingChooserLeavesLogAvailable() {
        checkShareFailure { throw ActivityNotFoundException() }
    }

    @Test fun blockedChooserLeavesLogAvailable() {
        checkShareFailure { throw SecurityException() }
    }

    private fun checkShareFailure(deleteSource: Boolean = false, onChooser: () -> Nothing) {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val directory = File(context.filesDir, "logs").apply { mkdirs() }
        val file = File.createTempFile("share-test-", ".csv", directory)
        var launches = 0
        val monitor = object : Instrumentation.ActivityMonitor() {
            override fun onStartActivity(intent: Intent): Instrumentation.ActivityResult? {
                if (intent.action != Intent.ACTION_CHOOSER) return null
                launches++
                onChooser()
            }
        }
        instrumentation.addMonitor(monitor)
        try {
            compose.onNodeWithContentDescription("Logs icon").performClick()
            val list = hasScrollToIndexAction()
            compose.waitUntil(5_000) { compose.onAllNodes(list).fetchSemanticsNodes().isNotEmpty() }
            compose.onNode(list).performScrollToKey(file.absolutePath)
            val row = compose.onNodeWithText(file.name).assertIsDisplayed()
            if (deleteSource) assertTrue(file.delete())
            val share = hasContentDescription(context.getString(R.string.share_log_file))
            compose.onNode(share and hasAnyAncestor(hasText(file.name))).performClick()

            val message = context.getString(if (deleteSource) R.string.log_share_unavailable else R.string.log_share_failed)
            compose.waitUntil(5_000) { compose.onAllNodesWithText(message).fetchSemanticsNodes().isNotEmpty() }
            compose.onNodeWithText(message).assertIsDisplayed()
            if (deleteSource) {
                compose.waitUntil(5_000) { compose.onAllNodesWithText(file.name).fetchSemanticsNodes().isEmpty() }
            } else {
                row.assertIsDisplayed()
            }
            compose.runOnIdle {
                assertEquals(if (deleteSource) 0 else 1, launches)
                assertEquals(LOGS_ROUTE, compose.activity.rootNavigationController?.currentDestination?.route)
            }
        } finally {
            instrumentation.removeMonitor(monitor)
            file.delete()
        }
    }
}
