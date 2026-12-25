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
package org.secu3.android.network.releases

import android.app.DownloadManager
import android.content.Context
import androidx.test.platform.app.InstrumentationRegistry
import androidx.lifecycle.ViewModelStore
import org.secu3.android.ui.appupdate.AppUpdateViewModel
import org.secu3.android.ui.messages.UiMessageQueue
import java.io.IOException
import java.util.UUID
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Before
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.secu3.android.network.ApiService
import org.secu3.android.network.models.Asset
import org.secu3.android.network.models.Author
import org.secu3.android.network.models.GitHubRelease
import org.secu3.android.utils.prefs.AppPrefs
import org.secu3.android.utils.prefs.IsolatedUserPrefs
import org.threeten.bp.LocalDate
import retrofit2.Response

class ReleaseRepositoryTest {

    private lateinit var fixture: IsolatedUserPrefs
    private lateinit var appPrefs: AppPrefs
    private lateinit var downloadManager: DownloadManager

    @Before
    fun setUp() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        fixture = IsolatedUserPrefs(context, "release-repository-${UUID.randomUUID()}")
        appPrefs = AppPrefs(fixture.dataStore)
        downloadManager = context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
    }

    @After
    fun tearDown() = runBlocking { fixture.close() }

    @Test
    fun findReleaseApkAsset_returnsAssetWithExpectedReleaseName() {
        val expectedAsset = asset("Secu3Droid-v0.18.0.apk")
        val release = release(
            tagName = "v0.18.0",
            assets = listOf(
                asset("app-debug.apk"),
                expectedAsset,
                asset("Secu3Droid-v0.18.0-debug.apk")
            )
        )

        val actualAsset = repository(object : ApiService {
            override suspend fun getReleases() = Result.success(emptyList<GitHubRelease>())
            override suspend fun getLatestRelease() = Response.success(release)
        }).findReleaseApkAsset(release)

        assertEquals(expectedAsset, actualAsset)
    }

    @Test
    fun findReleaseApkAsset_ignoresApkWithVersionSuffix() {
        val release = release(
            tagName = "v0.18.0",
            assets = listOf(asset("Secu3Droid-v0.18.0-debug.apk"))
        )

        val actualAsset = repository(object : ApiService {
            override suspend fun getReleases() = Result.success(emptyList<GitHubRelease>())
            override suspend fun getLatestRelease() = Response.success(release)
        }).findReleaseApkAsset(release)

        assertNull(actualAsset)
    }

    @Test
    fun findReleaseApkAsset_ignoresGenericApkAsset() {
        val release = release(
            tagName = "v0.18.0",
            assets = listOf(asset("app-release.apk"))
        )

        val actualAsset = repository(object : ApiService {
            override suspend fun getReleases() = Result.success(emptyList<GitHubRelease>())
            override suspend fun getLatestRelease() = Response.success(release)
        }).findReleaseApkAsset(release)

        assertNull(actualAsset)
    }

    @Test
    fun findReleaseApkAsset_returnsNullWhenExpectedAssetIsMissing() {
        val release = release(tagName = "v0.18.0", assets = emptyList())

        val actualAsset = repository(object : ApiService {
            override suspend fun getReleases() = Result.success(emptyList<GitHubRelease>())
            override suspend fun getLatestRelease() = Response.success(release)
        }).findReleaseApkAsset(release)

        assertNull(actualAsset)
    }

    @Test
    fun productionChecksAtMostOncePerDayAndWritesDateAfterSuccess() = runBlocking {
        val api = CountingApi(release("v999.0.0", emptyList()))
        val today = LocalDate.of(2026, 10, 28)
        val repository = repository(api, debug = false, today = { today })

        repository.refresh()
        assertEquals("v999.0.0", repository.availableRelease.first()?.tagName)
        assertEquals(today, appPrefs.lastAppVersionCheck.first())
        repository.refresh()
        assertEquals("v999.0.0", repository.availableRelease.first()?.tagName)
        assertEquals(1, api.calls)
    }

    @Test
    fun productionSkipsChecksForTodayOrFutureTimestamp() = runBlocking {
        val api = CountingApi(release("v999.0.0", emptyList()))
        val today = LocalDate.of(2026, 10, 28)
        appPrefs.setLastAppVersionCheck(today.plusDays(1))
        val repository = repository(api, debug = false, today = { today })

        repository.refresh()
        assertNull(repository.availableRelease.first())
        assertEquals(0, api.calls)
    }

    @Test
    fun debugBuildChecksOnEveryCall() = runBlocking {
        val api = CountingApi(release("v999.0.0", emptyList()))
        val repository = repository(api, debug = true, today = { LocalDate.of(2026, 10, 28) })

        repository.refresh()
        assertEquals("v999.0.0", repository.availableRelease.first()?.tagName)
        repository.refresh()
        assertEquals("v999.0.0", repository.availableRelease.first()?.tagName)
        assertEquals(2, api.calls)
    }

    @Test
    fun concurrentProductionChecksShareOneRequest() = runBlocking {
        val requestStarted = CompletableDeferred<Unit>()
        val response = CompletableDeferred<GitHubRelease>()
        val api = object : ApiService {
            var calls = 0
            override suspend fun getReleases() = Result.success(emptyList<GitHubRelease>())
            override suspend fun getLatestRelease(): Response<GitHubRelease> {
                calls++
                requestStarted.complete(Unit)
                return Response.success(response.await())
            }
        }
        val repository = repository(api, debug = false, today = { LocalDate.of(2026, 10, 28) })
        val first = async(start = CoroutineStart.UNDISPATCHED) { repository.refresh() }
        withTimeout(2_000) { requestStarted.await() }
        val second = async(start = CoroutineStart.UNDISPATCHED) { repository.refresh() }
        response.complete(release("v999.0.0", emptyList()))

        first.await()
        second.await()
        assertEquals("v999.0.0", repository.availableRelease.first()?.tagName)
        assertEquals(1, api.calls)
    }

    @Test
    fun cancelledRequestReleasesMutexWithoutWritingDate() = runBlocking {
        val requestStarted = CompletableDeferred<Unit>()
        val api = object : ApiService {
            var calls = 0
            override suspend fun getReleases() = Result.success(emptyList<GitHubRelease>())
            override suspend fun getLatestRelease(): Response<GitHubRelease> {
                calls++
                if (calls == 1) {
                    requestStarted.complete(Unit)
                    awaitCancellation()
                }
                return Response.success(release("v999.0.0", emptyList()))
            }
        }
        val repository = repository(api, debug = false, today = { LocalDate.of(2026, 10, 28) })
        val initialDate = appPrefs.lastAppVersionCheck.first()
        val activeRequest = async(start = CoroutineStart.UNDISPATCHED) { repository.refresh() }
        withTimeout(2_000) { requestStarted.await() }
        val waitingRequest = async(start = CoroutineStart.UNDISPATCHED) { repository.refresh() }
        waitingRequest.cancelAndJoin()
        activeRequest.cancelAndJoin()

        assertEquals(initialDate, appPrefs.lastAppVersionCheck.first())
        repository.refresh()
        assertEquals("v999.0.0", repository.availableRelease.first()?.tagName)
        assertEquals(2, api.calls)
    }

    @Test
    fun successfulResponseAfterMidnightStoresResponseDay() = runBlocking {
        val yesterday = LocalDate.of(2026, 10, 27)
        val today = yesterday.plusDays(1)
        var dateReads = 0
        val api = CountingApi(release("v999.0.0", emptyList()))
        val repository = repository(api, debug = false) {
            if (dateReads++ == 0) yesterday else today
        }

        repository.refresh()
        assertEquals("v999.0.0", repository.availableRelease.first()?.tagName)
        assertEquals(today, appPrefs.lastAppVersionCheck.first())
    }

    @Test
    fun nextDayAllowsCheckAndMalformedReleaseStillConsumesThatDay() = runBlocking {
        val yesterday = LocalDate.of(2026, 10, 27)
        val today = yesterday.plusDays(1)
        appPrefs.setLastAppVersionCheck(yesterday)
        val api = CountingApi(release("invalid-version", emptyList()))

        repository(api, debug = false, today = { today }).refresh()
        assertEquals(1, api.calls)
        assertEquals(today, appPrefs.lastAppVersionCheck.first())
    }

    @Test
    fun networkFailureDoesNotWriteCheckDate() = runBlocking {
        val initialDate = appPrefs.lastAppVersionCheck.first()
        val api = object : ApiService {
            override suspend fun getReleases() = Result.success(emptyList<GitHubRelease>())
            override suspend fun getLatestRelease(): Response<GitHubRelease> = throw IOException("Offline")
        }
        repository(api, debug = false, today = { LocalDate.of(2026, 10, 28) }).refresh()
        assertEquals(initialDate, appPrefs.lastAppVersionCheck.first())
    }

    @Test
    fun releaseOlderThanInstalledVersionIsIgnoredAfterSuccessfulCheck() = runBlocking {
        val today = LocalDate.of(2026, 10, 28)
        val api = CountingApi(release("v0.19.1", emptyList()))
        val repository = repository(api, debug = false, versionName = "0.19.2", today = { today })

        repository.refresh()
        assertNull(repository.availableRelease.first())
        assertEquals(today, appPrefs.lastAppVersionCheck.first())
    }

    @Test
    fun cacheRestoresNotesAndTracksOneBannerPerTagUntilInstalled() = runBlocking {
        val release = release("v2.0.0", listOf(asset("Secu3Droid-v2.0.0.apk"))).copy(body = "# Notes")
        val api = CountingApi(release)
        val first = repository(api, debug = false)
        first.refresh()
        assertEquals(release.tagName, first.pendingBannerTag())
        first.markShown(release.tagName)
        val restored = repository(api, debug = false)
        restored.refresh()
        assertEquals(1, api.calls)
        assertEquals(release, restored.availableRelease.first())
        assertNull(restored.pendingBannerTag())
        val next = repository(CountingApi(release.copy(tagName = "v2.1.0")))
        next.refresh()
        assertEquals("v2.1.0", next.pendingBannerTag())
        val installed = repository(api, debug = false, versionName = "2.1.0")
        assertNull(installed.availableRelease.first())
        installed.refresh()
        assertNull(appPrefs.releaseJson.first())
    }

    @Test
    fun badCacheIsDiscardedAndBadResponsePreservesGoodCache() = runBlocking {
        appPrefs.saveRelease("{broken", LocalDate.now())
        val release = release("v2.0.0", emptyList())
        val api = CountingApi(release)
        repository(api, debug = false).refresh()
        assertNull(appPrefs.releaseJson.first())
        repository(api).refresh()
        val bad = repository(CountingApi(release.copy(tagName = "broken")))
        bad.refresh()
        assertEquals(release, bad.availableRelease.first())
        val offline = repository(object : ApiService {
            override suspend fun getReleases() = Result.success(emptyList<GitHubRelease>())
            override suspend fun getLatestRelease(): Response<GitHubRelease> = throw IOException("Offline")
        })
        offline.refresh()
        assertEquals(release, offline.availableRelease.first())
        val old = repository(CountingApi(release.copy(tagName = "v0.1.0")))
        old.refresh()
        assertNull(old.availableRelease.first())
    }

    @Test
    fun sharedViewModelChecksOnceAndOnlyAcknowledgesVisibleUpdates() = runBlocking {
        val item = release("v2.0.0", listOf(asset("Secu3Droid-v2.0.0.apk")))
        val api = CountingApi(item)
        val cached = repository(api)
        val store = ViewModelStore()
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        lateinit var vm: AppUpdateViewModel
        instrumentation.runOnMainSync {
            vm = AppUpdateViewModel(cached, UiMessageQueue())
            store.put("update", vm)
        }
        try {
            withTimeout(5_000) { vm.uiState.first { it.bannerTag == item.tagName && it.hasApk } }
            instrumentation.runOnMainSync { vm.hideShownBanner() }
            assertNull(appPrefs.lastShownTag.first())
            assertEquals(item.tagName, vm.uiState.value.bannerTag)
            instrumentation.runOnMainSync { vm.markShown(item.tagName) }
            withTimeout(5_000) { appPrefs.lastShownTag.first { it == item.tagName } }
            assertEquals(item.tagName, vm.uiState.value.bannerTag)
            instrumentation.runOnMainSync {
                vm.hideShownBanner()
                assertNull(vm.uiState.value.bannerTag)
                assertEquals(true, vm.beginDownload(needsRationale = true))
                assertEquals(false, vm.beginDownload(needsRationale = true))
                vm.cancelPendingPermission()
                assertEquals(false, vm.uiState.value.rationale)
                assertEquals(false, vm.uiState.value.busy)
            }
            assertNull(cached.pendingBannerTag())
            assertEquals(1, api.calls)
        } finally {
            instrumentation.runOnMainSync { store.clear() }
        }
    }

    private fun repository(
        api: ApiService,
        debug: Boolean = true,
        versionName: String = if (debug) "0.19.2-debug" else "0.19.2",
        today: () -> LocalDate = LocalDate::now,
    ) = ReleaseRepository(api, downloadManager, appPrefs, debug, versionName, today)

    private class CountingApi(private val release: GitHubRelease) : ApiService {
        var calls = 0
        override suspend fun getReleases() = Result.success(emptyList<GitHubRelease>())
        override suspend fun getLatestRelease(): Response<GitHubRelease> {
            calls++
            return Response.success(release)
        }
    }

    private fun release(tagName: String, assets: List<Asset>): GitHubRelease {
        return GitHubRelease(
            url = "",
            htmlUrl = "",
            assetsUrl = "",
            uploadUrl = "",
            tarballUrl = "",
            zipballUrl = "",
            id = 1,
            nodeId = "",
            tagName = tagName,
            targetCommitish = "master",
            name = tagName,
            body = "",
            draft = false,
            prerelease = false,
            createdAt = "",
            publishedAt = "",
            author = author(),
            assets = assets
        )
    }

    private fun asset(name: String): Asset {
        return Asset(
            url = "",
            browserDownloadUrl = "https://example.com/$name",
            id = name.hashCode(),
            nodeId = "",
            name = name,
            label = "",
            state = "uploaded",
            contentType = "application/vnd.android.package-archive",
            size = 1,
            downloadCount = 0,
            createdAt = "",
            updatedAt = "",
            uploader = author()
        )
    }

    private fun author(): Author {
        return Author(
            login = "",
            id = 1,
            nodeId = "",
            avatarUrl = "",
            gravatarId = "",
            url = "",
            htmlUrl = "",
            followersUrl = "",
            followingUrl = "",
            gistsUrl = "",
            starredUrl = "",
            subscriptionsUrl = "",
            organizationsUrl = "",
            reposUrl = "",
            eventsUrl = "",
            receivedEventsUrl = "",
            type = "User",
            siteAdmin = false
        )
    }
}
