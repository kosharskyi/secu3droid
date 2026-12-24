/*
 *    SecuDroid  - An open source, free manager for SECU-3 engine control unit
 *    Copyright (C) 2024 Vitalii O. Kosharskyi. Ukraine, Kyiv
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

package org.secu3.android.network.releases

import com.google.gson.Gson
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import android.app.DownloadManager
import android.os.Environment
import androidx.core.net.toUri
import org.secu3.android.BuildConfig
import org.secu3.android.network.ApiService
import org.secu3.android.network.models.Asset
import org.secu3.android.network.models.GitHubRelease
import org.secu3.android.utils.prefs.AppPrefs
import org.secu3.android.utils.toResult
import org.threeten.bp.LocalDate
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class ReleaseRepository internal constructor(
    private val apiService: ApiService,
    private val downloadManager: DownloadManager,
    private val appPrefs: AppPrefs,
    private val isDebugBuild: Boolean,
    private val versionName: String,
    private val currentDate: () -> LocalDate,
) {
    @Inject
    constructor(
        apiService: ApiService,
        downloadManager: DownloadManager,
        appPrefs: AppPrefs,
    ) : this(apiService, downloadManager, appPrefs, BuildConfig.DEBUG, BuildConfig.VERSION_NAME, LocalDate::now)

    private val checkMutex = Mutex()

    private val gson = Gson()
    private val installed = Version.parse("v" + if (isDebugBuild) versionName.substringBefore("-") else versionName)

    val availableRelease = appPrefs.releaseJson.distinctUntilChanged().map { json ->
        json?.let(::decodeAvailable)
    }.flowOn(Dispatchers.Default)

    private fun decodeAvailable(json: String): GitHubRelease? = runCatching {
        gson.fromJson(json, GitHubRelease::class.java).takeIf { Version.parse(it.tagName) > installed }
    }.getOrNull()

    suspend fun refresh() = checkMutex.withLock {
        val cached = appPrefs.releaseJson.first()
        if (cached != null && decodeAvailable(cached) == null) appPrefs.saveRelease(null)
        if (!isDebugBuild && !appPrefs.lastAppVersionCheck.first().isBefore(currentDate())) return@withLock

        val release = try {
            apiService.getLatestRelease().toResult().getOrNull()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (e: Exception) {
            null
        } ?: return@withLock

        val remote = runCatching { Version.parse(release.tagName) }.getOrNull()
        when {
            remote == null -> appPrefs.setLastAppVersionCheck(currentDate())
            remote > installed -> appPrefs.saveRelease(gson.toJson(release), currentDate())
            else -> appPrefs.saveRelease(null, currentDate())
        }
    }

    suspend fun pendingBannerTag(): String? {
        val tag = availableRelease.first()?.tagName ?: return null
        return tag.takeUnless { it == appPrefs.lastShownTag.first() }
    }

    suspend fun markShown(tag: String) = appPrefs.markReleaseShown(tag)

    suspend fun downloadReleaseFile(release: GitHubRelease): Boolean = withContext(Dispatchers.IO) {
        val asset = findReleaseApkAsset(release) ?: return@withContext false
        try {
            val request = DownloadManager.Request(asset.browserDownloadUrl.toUri()).apply {
                setTitle(asset.name)
                setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, asset.name)
            }
            downloadManager.enqueue(request) > 0
        } catch (e: RuntimeException) {
            false
        }
    }

    internal fun findReleaseApkAsset(release: GitHubRelease): Asset? {
        val expectedAssetName = "Secu3Droid-${release.tagName}.apk"
        return release.assets?.firstOrNull {
            it?.name == expectedAssetName && !it.browserDownloadUrl.isNullOrBlank()
        }
    }
}
