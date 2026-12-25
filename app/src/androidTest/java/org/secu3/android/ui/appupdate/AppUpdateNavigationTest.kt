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
package org.secu3.android.ui.appupdate

import android.app.DownloadManager
import android.graphics.Bitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.runner.lifecycle.ActivityLifecycleCallback
import androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry
import androidx.test.runner.lifecycle.Stage
import java.io.File
import java.util.UUID
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.secu3.android.R
import org.secu3.android.connection.BtConnection
import org.secu3.android.connection.ConnectionTestDriver
import org.secu3.android.connection.Secu3ConnectionManager
import org.secu3.android.models.packets.input.SensorsPacket
import org.secu3.android.utils.prefs.UserPrefs
import org.secu3.android.network.ApiService
import org.secu3.android.network.models.Author
import org.secu3.android.network.models.GitHubRelease
import org.secu3.android.network.releases.ReleaseRepository
import org.secu3.android.ui.*
import org.secu3.android.ui.messages.UiMessageQueue
import org.secu3.android.ui.start.BluetoothPermissionStep
import org.secu3.android.ui.start.StartScreenViewModel
import org.secu3.android.connection.Disconnected
import org.secu3.android.utils.prefs.AppPrefs
import org.secu3.android.utils.prefs.IsolatedUserPrefs
import org.threeten.bp.LocalDate
import retrofit2.Response

class AppUpdateNavigationTest {
    @get:Rule val compose = createEmptyComposeRule()
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val fixture = IsolatedUserPrefs(context, "updates-${UUID.randomUUID()}")
    private val prefs = AppPrefs(fixture.dataStore)
    private val response = CompletableDeferred<GitHubRelease>()
    private var calls = 0
    private lateinit var scenario: ActivityScenario<MainActivity>
    private lateinit var updates: AppUpdateViewModel

    @Before fun launch() = launchApp("start-settings")

    private fun launchApp(readyTag: String) {
        val api = object : ApiService {
            override suspend fun getReleases() = Result.success(emptyList<GitHubRelease>())
            override suspend fun getLatestRelease(): Response<GitHubRelease> {
                calls++
                return Response.success(response.await())
            }
        }
        val repository = ReleaseRepository(api, context.getSystemService(DownloadManager::class.java),
            prefs, true, "1.0.0-debug", LocalDate::now)
        // Seed the Activity store before the first composition, without touching real release preferences.
        val callback = ActivityLifecycleCallback { activity, stage ->
            if (activity is MainActivity && stage == Stage.CREATED) {
                updates = ViewModelProvider(activity, viewModelFactory {
                    initializer { AppUpdateViewModel(repository, UiMessageQueue()) }
                })[AppUpdateViewModel::class.java]
            }
        }
        val monitor = ActivityLifecycleMonitorRegistry.getInstance()
        monitor.addLifecycleCallback(callback)
        try {
            scenario = ActivityScenario.launch(MainActivity::class.java)
        } finally {
            monitor.removeLifecycleCallback(callback)
        }
        compose.waitUntil(10_000) { compose.onAllNodesWithTag(readyTag).fetchSemanticsNodes().isNotEmpty() }
    }

    @After fun close() {
        if (::scenario.isInitialized) scenario.close()
        runBlocking { fixture.close() }
    }

    private fun publish() {
        response.complete(release("## Changes"))
        compose.waitUntil(5_000) { updates.uiState.value.bannerTag != null }
        compose.waitForIdle()
    }

    private fun assertRoute(route: String) {
        compose.waitForIdle()
        scenario.onActivity {
            assertSame(updates, ViewModelProvider(it)[AppUpdateViewModel::class.java])
            assertEquals(route, it.rootNavigationController?.currentDestination?.route)
        }
        assertEquals(1, calls)
    }

    @Test fun startToHomePreservesTimerAndBothIndicatorsOpenDetails() {
        publish()
        compose.onNodeWithTag("update-banner").assertIsDisplayed()
        capture("start")
        compose.mainClock.advanceTimeBy(6_000)
        scenario.onActivity { it.openHome() }
        assertRoute(HOME_ROUTE)
        compose.onNodeWithTag("update-banner").assertIsDisplayed()
        compose.mainClock.advanceTimeBy(4_500)
        compose.onNodeWithTag("update-banner").assertDoesNotExist()
        capture("home-indicator")
        compose.onNodeWithTag("update-indicator").performClick()
        assertRoute(APP_UPDATE_ROUTE)
        compose.onNodeWithContentDescription(context.getString(R.string.back)).performClick()
        assertRoute(HOME_ROUTE)
        scenario.onActivity { it.openStart() }
        assertRoute(START_ROUTE)
        capture("start-indicator")
        compose.onNodeWithTag("update-banner").assertDoesNotExist()
        compose.onNodeWithTag("update-indicator").performClick()
        assertRoute(APP_UPDATE_ROUTE)
        compose.onNodeWithContentDescription(context.getString(R.string.back)).performClick()
        assertRoute(START_ROUTE)
    }

    @Test fun hiddenReleaseWaitsForDashboardAndBackRestoresDashboard() {
        scenario.onActivity { it.openSettings() }
        assertRoute(SETTINGS_ROUTE)
        publish()
        compose.onNodeWithTag("update-banner").assertDoesNotExist()
        assertNull(runBlocking { prefs.lastShownTag.first() })
        scenario.onActivity { it.openDashboard() }
        assertRoute(DASHBOARD_ROUTE)
        compose.onNodeWithTag("update-indicator").assertDoesNotExist()
        compose.onNodeWithTag("update-banner").assertIsDisplayed()
        capture("dashboard")
        compose.onNodeWithTag("update-details").performClick()
        assertRoute(APP_UPDATE_ROUTE)
        compose.onNodeWithContentDescription(context.getString(R.string.back)).performClick()
        assertRoute(DASHBOARD_ROUTE)
        compose.onNodeWithTag("update-banner").assertDoesNotExist()
    }

    @Test fun homeDialogDefersBannerUntilDismissed() {
        scenario.onActivity { it.openHome() }
        assertRoute(HOME_ROUTE)
        compose.onNodeWithText(context.getString(R.string.title_activity_diagnostics)).performScrollTo().performClick()
        publish()
        compose.onNodeWithTag("update-banner").assertDoesNotExist()
        assertNull(runBlocking { prefs.lastShownTag.first() })
        compose.onNodeWithText(context.getString(android.R.string.cancel)).performClick()
        compose.onNodeWithTag("update-banner").assertIsDisplayed().performTouchInput { swipeUp() }
        compose.onNodeWithTag("update-banner").assertDoesNotExist()
        compose.onNodeWithTag("update-indicator").assertIsDisplayed()
    }

    @Test fun startPermissionDialogDefersBannerAndRecreationKeepsItVisible() {
        scenario.onActivity {
            val entry = it.rootNavigationController!!.currentBackStackEntry!!
            ViewModelProvider(entry.viewModelStore, it.defaultViewModelProviderFactory, entry.defaultViewModelCreationExtras)
                .get(StartScreenViewModel::class.java).setBluetoothPermissionStep(BluetoothPermissionStep.RATIONALE)
        }
        compose.onNodeWithText(context.getString(R.string.permission_rationale_title)).assertIsDisplayed()
        publish()
        compose.onNodeWithTag("update-banner").assertDoesNotExist()
        assertNull(runBlocking { prefs.lastShownTag.first() })
        compose.onNodeWithText(context.getString(android.R.string.cancel)).performClick()
        compose.onNodeWithTag("update-banner").assertIsDisplayed()
        scenario.recreate()
        assertRoute(START_ROUTE)
        compose.onNodeWithTag("update-banner").assertIsDisplayed().performClick()
        assertRoute(APP_UPDATE_ROUTE)
    }

    private fun withConnection(test: (ConnectionTestDriver) -> Unit) {
        lateinit var manager: Secu3ConnectionManager
        scenario.onActivity { manager = ViewModelProvider(it)[MainActivityViewModel::class.java].connectionManager }
        val bluetooth = manager.javaClass.getDeclaredField("btConnection").apply { isAccessible = true }
        val driver = ConnectionTestDriver(manager, bluetooth.get(manager) as BtConnection)
        try {
            driver.select("BLUETOOTH")
            test(driver)
        } finally {
            manager.stopConnection()
        }
    }

    @Test fun connectionWhileReadingNotesDoesNotOpenHomeAndDisconnectReturnsToStart() {
        publish()
        compose.onNodeWithTag("update-banner").performClick()
        assertRoute(APP_UPDATE_ROUTE)
        withConnection { driver ->
            assertRoute(APP_UPDATE_ROUTE)
            driver.publish(Disconnected)
            compose.waitUntil(5_000) { compose.onAllNodesWithTag("start-settings").fetchSemanticsNodes().isNotEmpty() }
            assertRoute(START_ROUTE)
        }
    }

    @Test fun startupDashboardDefersBannerForSummaryAndKeepsReceivingTelemetry() {
        lateinit var userPrefs: UserPrefs
        scenario.onActivity { userPrefs = it.userPrefs }
        scenario.close()
        val original = runBlocking { userPrefs.settings.first() }
        try {
            runBlocking {
                userPrefs.setDashboardModeEnabled(true)
                userPrefs.setShowTripSummary(true)
            }
            calls = 0
            launchApp("dashboard-element-left")
            assertRoute(DASHBOARD_ROUTE)
            withConnection { driver ->
                fun sendReading(rpm: Int) {
                    compose.waitUntil(5_000) {
                        runBlocking { driver.packets.emit(SensorsPacket(rpm = rpm)) }
                        compose.onAllNodesWithText(rpm.toString()).fetchSemanticsNodes().isNotEmpty()
                    }
                }
                sendReading(1234)
                val title = context.getString(R.string.trip_summary_title)
                compose.waitUntil(10_000) { compose.onAllNodesWithText(title).fetchSemanticsNodes().isNotEmpty() }
                publish()
                compose.onNodeWithTag("update-banner").assertDoesNotExist()
                assertNull(runBlocking { prefs.lastShownTag.first() })
                compose.onNodeWithText(title).performClick()
                compose.onNodeWithTag("update-banner").assertIsDisplayed()
                sendReading(2345)
                compose.onNodeWithTag("update-banner").assertIsDisplayed()
                compose.onNodeWithTag("update-indicator").assertDoesNotExist()
            }
        } finally {
            runBlocking {
                userPrefs.setShowTripSummary(original.showTripSummary)
                userPrefs.setDashboardModeEnabled(original.isDashboardModeEnabled)
            }
        }
    }

    @Test fun dismissedBannerStaysHiddenAfterRecreation() {
        publish()
        compose.onNodeWithTag("update-dismiss").performClick()
        scenario.recreate()
        assertRoute(START_ROUTE)
        compose.onNodeWithTag("update-banner").assertDoesNotExist()
        compose.onNodeWithTag("update-indicator").assertIsDisplayed()
    }

    private fun capture(screen: String) {
        val name = InstrumentationRegistry.getArguments().getString("updateScreenshot") ?: return
        val image = compose.onRoot().captureToImage().asAndroidBitmap()
        File(context.getExternalFilesDir(null), "$name-$screen.png").outputStream().use {
            image.compress(Bitmap.CompressFormat.PNG, 100, it)
        }
    }

    private fun release(notes: String?) = GitHubRelease(
        url = "", htmlUrl = "https://github.com", assetsUrl = "", uploadUrl = "", tarballUrl = "", zipballUrl = "",
        id = 3, nodeId = "", tagName = "v1.6.0", targetCommitish = "main", name = "Secu3droid 1.6.0",
        body = notes, draft = false, prerelease = false, createdAt = "", publishedAt = "2026-12-24T12:00:00Z",
        author = Author(
            login = "", id = 1, nodeId = "", avatarUrl = "", gravatarId = "", url = "", htmlUrl = "",
            followersUrl = "", followingUrl = "", gistsUrl = "", starredUrl = "", subscriptionsUrl = "",
            organizationsUrl = "", reposUrl = "", eventsUrl = "", receivedEventsUrl = "", type = "User", siteAdmin = false,
        ), assets = emptyList(),
    )
}
