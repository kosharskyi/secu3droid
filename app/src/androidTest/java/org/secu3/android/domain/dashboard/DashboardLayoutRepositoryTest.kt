package org.secu3.android.domain.dashboard

import android.content.Context
import android.content.ContextWrapper
import android.graphics.Bitmap
import android.net.Uri
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.secu3.android.models.DashboardGaugeStyle
import org.secu3.android.models.sensors.GaugeType
import org.secu3.android.models.sensors.IndicatorType
import org.secu3.android.utils.prefs.UserPrefs
import java.io.File
import java.nio.file.Files

@RunWith(AndroidJUnit4::class)
class DashboardLayoutRepositoryTest {
    @Test
    fun legacyGaugeChoicesAndImportedIconSurviveReopeningTheStore() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<Context>()
        val directory = Files.createTempDirectory(app.cacheDir.toPath(), "dashboard").toFile()
        val context = object : ContextWrapper(app) {
            override fun getFilesDir() = directory
        }
        val file = File(directory, "dashboard.preferences_pb")
        lateinit var expected: DashboardLayout
        try {
            val firstJob = SupervisorJob()
            try {
                val store = PreferenceDataStoreFactory.create(scope = CoroutineScope(firstJob + Dispatchers.IO)) { file }
                store.edit {
                    it[stringPreferencesKey(UserPrefs.DASHBOARD_LEFT_GAUGE_KEY)] = GaugeType.VOLTAGE.name
                    it[stringPreferencesKey(UserPrefs.DASHBOARD_RIGHT_GAUGE_KEY)] = GaugeType.VEHICLE_SPEED.name
                    it[stringPreferencesKey(UserPrefs.DASHBOARD_GAUGE_STYLE_KEY)] = DashboardGaugeStyle.ThinNeedle.preferenceValue
                }
                val repo = DashboardLayoutRepository(store, UserPrefs(context, store), context)
                val factory = repo.loadForEditing()
                assertEquals(GaugeType.VOLTAGE, factory.elements.first().gauge)
                assertEquals(DashboardGaugeStyle.ThinNeedle, factory.elements.first().gaugeStyle)

                val png = File(directory, "source.png")
                val bitmap = Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888)
                png.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
                bitmap.recycle()
                val unused = repo.importIcon(Uri.fromFile(png))
                val retained = repo.importIcon(Uri.fromFile(png))
                assertTrue(png.delete())
                val lamp = factory.elements.first { it.id == "check-engine" }.copy(customIcon = retained, tintIcon = false)
                expected = factory.change(lamp).layer(setOf("lock"), forward = false)
                repo.save(expected)
                assertFalse(File(directory, "dashboard-icons/$unused.png").exists())
                assertTrue(File(directory, "dashboard-icons/$retained.png").exists())
            } finally {
                firstJob.cancelAndJoin()
            }
            val secondJob = SupervisorJob()
            try {
                val reopened = PreferenceDataStoreFactory.create(scope = CoroutineScope(secondJob + Dispatchers.IO)) { file }
                val repo = DashboardLayoutRepository(reopened, UserPrefs(context, reopened), context)
                val restored = repo.layouts.first()
                assertEquals(expected, restored)
                val warnings = restored.elements.single { it.packVisibleChildren == true }
                assertEquals(
                    listOf("connection", "check-engine", "lock", "oil"),
                    restored.elements.filter { it.parentId == warnings.id }.take(4).map { it.id },
                )

                val earlierLayout = DashboardLayout(listOf(
                    DashboardElement("dial", DashboardKind.Dial, DashboardBounds(.1f, .1f, .4f, .6f), gauge = GaugeType.RPM),
                    DashboardElement(
                        "throttle", DashboardKind.Indicator, DashboardBounds(.6f, .1f, .2f, .1f),
                        indicator = IndicatorType.THROTTLE,
                    ),
                ))
                repo.save(earlierLayout)
                val json = requireNotNull(reopened.data.first()[stringPreferencesKey("dashboard_layout_v1")])
                assertFalse(json.contains("showDialTitle") || json.contains("themeSurface") || json.contains("shortCaption"))
                assertFalse(json.contains("packVisibleChildren"))
                assertEquals(earlierLayout, repo.layouts.first())

                repo.save(DashboardLayout())
                assertEquals(DashboardLayout(), repo.layouts.first())
                assertTrue(File(directory, "dashboard-icons").listFiles().orEmpty().isEmpty())
            } finally {
                secondJob.cancelAndJoin()
            }
        } finally {
            directory.deleteRecursively()
        }
    }
}
