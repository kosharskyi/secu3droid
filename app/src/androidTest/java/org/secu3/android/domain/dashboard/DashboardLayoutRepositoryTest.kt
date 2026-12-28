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
package org.secu3.android.domain.dashboard

import android.content.Context
import android.content.ContextWrapper
import android.graphics.Bitmap
import android.net.Uri
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import org.secu3.android.connection.Connected
import org.secu3.android.models.packets.input.SensorsPacket
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.secu3.android.domain.dashboard.DashboardLayoutRepository.Companion.DEFAULT_DESIGN_ID
import org.secu3.android.models.DashboardGaugeStyle
import org.secu3.android.models.sensors.GaugeType
import org.secu3.android.models.sensors.IndicatorType
import org.secu3.android.utils.prefs.IsolatedUserPrefs
import org.secu3.android.utils.prefs.UserPrefs
import java.io.File
import java.io.IOException
import java.nio.file.Files

@RunWith(AndroidJUnit4::class)
class DashboardLayoutRepositoryTest {
    @Test fun pageOrderPersistsSkipsDamageAndFollowsDeletion() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<Context>()
        val directory = Files.createTempDirectory(app.cacheDir.toPath(), "dashboard-pages").toFile()
        val context = object : ContextWrapper(app) {
            override fun getCacheDir() = directory
            override fun getFilesDir() = directory
        }
        val fixture = IsolatedUserPrefs(context, "dashboard-pages")
        try {
            val repo = DashboardLayoutRepository(fixture.dataStore, context)
            assertEquals(DashboardPages(), repo.designCatalog.first().pages)
            for (name in listOf("B", "C", "D")) repo.createDesign(name, DashboardTemplate.Empty)
            val (main, b, c, d) = repo.designCatalog.first().designs.map { it.id }
            val pages = DashboardPages(true, listOf(c, main, b, d), false, 40, false, false, true)
            repo.savePages(pages)
            repo.renameDesign(b, "Renamed")
            repo.selectDesign(b, main)
            val restored = DashboardLayoutRepository(fixture.dataStore, context)
            val deck = restored.activeLayout.first()
            assertEquals(pages, deck.pages)
            assertEquals("Renamed", deck.names[b])
            assertEquals(b, deck.activeId)
            for (invalid in listOf(pages.copy(thresholdPercent = 21), pages.copy(designIds = listOf(b, b)),
                pages.copy(designIds = listOf("unknown")))) {
                assertTrue(runCatching { repo.savePages(invalid) }.exceptionOrNull() is IOException)
            }
            assertTrue(runCatching { repo.selectDesign(c, main) }.exceptionOrNull() is IOException)
            repo.deleteDesign(b)
            assertEquals(d, repo.activeLayout.first().activeId)
            fixture.dataStore.edit { it[stringPreferencesKey("dashboard_layout_v1")] = "{bad" }
            assertEquals(listOf(c, d), repo.activeLayout.first().pages.designIds)
            repo.deleteDesign(d)
            assertEquals(c, repo.activeLayout.first().activeId)
            assertEquals(listOf(c, main), repo.designCatalog.first().pages.designIds)
            assertTrue(!repo.activeLayout.first().pages.available)
        } finally {
            fixture.close()
            directory.deleteRecursively()
        }
    }

    @Test
    fun tripUsesFreshCountersAcrossRestartsAndHandlesWrapAndReset() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val name = "trip-${System.nanoTime()}"
        var fixture = IsolatedUserPrefs(context, name)
        var computer = TripComputer(fixture.dataStore)
        suspend fun read(km: Float, litres: Float): TripState {
            val packet = SensorsPacket(distance = km, cons_fuel = litres)
            return computer.observe(flowOf(packet), flowOf(Connected), flowOf(null)).first().trip
        }
        try {
            val start = read(120f, 30f)
            assertTrue(start.needsReset)
            computer.reset(start)
            assertNull(read(120f, 31f).average)
            computer.setResetKey(24)
            fixture.dataStore.edit { it[floatPreferencesKey("trip_fuel_correction")] = 1.1f }
            fixture.close()
            fixture = IsolatedUserPrefs(context, name)
            computer = TripComputer(fixture.dataStore)
            val resumed = read(170f, 34f)
            assertEquals(50f, resumed.distance)
            assertEquals(4f, resumed.fuel)
            assertEquals(8f, resumed.average)
            assertEquals(24, resumed.resetKey)
            val offline = computer.observe(flowOf(null), flowOf(Connected), flowOf(null)).first().trip
            assertNull(offline.distance)
            val stale = computer.observe(flowOf(SensorsPacket(distance = 180f, cons_fuel = 35f)),
                flowOf(Connected), flowOf(null)).first { it.trip.odometer == null }
            assertNull(stale.trip.odometer)
            assertNull(stale.trip.distance)
            assertEquals(180f, stale.packet?.distance)
            assertTrue(runCatching { computer.reset(offline) }.exceptionOrNull() is IOException)
            assertTrue(read(119f, 34f).needsReset)
            assertNull(read(170f, 29f).fuel)
            computer.setResetKey(null)
            computer.reset(read(98000f, 9800f))
            val wrapped = read(1000f, 100f)
            assertEquals(3000f, wrapped.distance)
            assertEquals(300f, wrapped.fuel)
            assertNull(wrapped.resetKey)
            assertTrue(computer.saveCorrection(1f, 1.1f))
            assertFalse(computer.saveCorrection(1f, 1.2f))
            fixture.close()
            fixture = IsolatedUserPrefs(context, name)
            computer = TripComputer(fixture.dataStore)
            assertEquals(1.1f, computer.correction.first())
            assertEquals(330f, read(1000f, 100f).fuel)
            computer.reset(read(1000f, 100f))
            val next = read(1050f, 104f)
            assertEquals(4.4f, next.fuel)
            assertEquals(8.8f, next.average)
            fixture.dataStore.edit { it[floatPreferencesKey("fuel_consumption_correction")] = Float.NaN }
            assertEquals(1f, computer.correction.first())
        } finally {
            fixture.close()
        }
    }

    @Test
    fun designsStartWithFactoryLayoutAndPersistTheirSelectionAndIcons() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<Context>()
        val directory = Files.createTempDirectory(app.cacheDir.toPath(), "dashboard").toFile()
        val context = object : ContextWrapper(app) {
            override fun getFilesDir() = directory
        }
        val file = File(directory, "dashboard.preferences_pb")
        lateinit var expected: DashboardLayout
        lateinit var trackDesign: DashboardDesign
        try {
            val firstJob = SupervisorJob()
            try {
                val store = PreferenceDataStoreFactory.create(scope = CoroutineScope(firstJob + Dispatchers.IO)) { file }
                val repo = DashboardLayoutRepository(store, context)
                val factory = repo.loadForEditing(DEFAULT_DESIGN_ID)
                assertEquals(DashboardLayout.factory(), factory)
                assertEquals(factory, repo.designGallery.first().single().layout)

                val png = writePng(directory)
                val unused = repo.importIcon(Uri.fromFile(png))
                val retained = repo.importIcon(Uri.fromFile(png))
                assertTrue(png.delete())
                val lamp = factory.elements.first { it.id == "check-engine" }.copy(customIcon = retained, tintIcon = false)
                expected = factory.copy(fuelAverageSeconds = 30).change(lamp).layer(setOf("lock"), forward = false)
                    .addReadout(DashboardSource(GaugeType.CONSUMED_FUEL, trip = true)).first
                for (id in listOf("coolant-value", "voltage-value", "fuel-value")) {
                    expected = expected.change(expected.elements.single { it.id == id }.copy(fontSize = 12f))
                }
                val fuel = expected.elements.single { it.id == "fuel-value" }
                expected = expected.change(fuel.copy(decimalPlaces = 0, limits = DashboardLimits(
                    listOf(DashboardLimit(DashboardBand.Low, 7.5f, 0xffcc8833)), highlightBackground = true,
                )))
                expected = expected.change(factory.elements.first().copy(
                    gaugeStyle = DashboardGaugeStyle.Sport, scaleRange = DashboardScaleRange(9.5f, 16f),
                ))
                expected = expected.add(DashboardKind.Bar, null, DashboardSource(GaugeType.FUEL_LEVEL)).first
                expected = expected.change(expected.elements.last().copy(
                    instrumentColors = DashboardInstrumentColors(scale = 0xff26a69a, value = 0L),
                ))
                expected = expected.add(DashboardKind.Icon, null, systemSignal = DashboardSignal.FuelReserve).first
                expected = expected.change(expected.elements.last().copy(fuelReserveLitres = 6.5f))
                expected = expected.add(DashboardKind.Text, null, errorBit = 0).first
                expected = expected.add(DashboardKind.Indicator, null, errorBit = 25).first
                expected = expected.addReadout(DashboardSource(GaugeType.FUEL_CONSUMPTION_HOURLY)).first
                val group = expected.elements.last { it.kind == DashboardKind.Group }
                expected = expected.change(group.copy(systemSignal = DashboardSignal.SpeedThreshold, speedThresholdKmh = 12))
                val connection = expected.elements.single { it.id == "connection" }
                expected = expected.change(connection.copy(
                    active = connection.active.copy(background = 0x80ef5350),
                    inactive = connection.inactive.copy(background = 0L),
                    unavailable = connection.unavailable.copy(visible = false, background = 0xff808080),
                ))
                repo.save(DEFAULT_DESIGN_ID, expected)
                assertFalse(File(directory, "dashboard-icons/$unused.png").exists())
                assertTrue(File(directory, "dashboard-icons/$retained.png").exists())

                repo.createDesign(" Track ")
                repo.createDesign("Road", DashboardTemplate.Empty)
                val catalog = repo.designCatalog.first()
                assertEquals(listOf(null, "Track", "Road"), catalog.designs.map { it.name })
                assertEquals(DEFAULT_DESIGN_ID, catalog.activeDesignId)
                assertEquals(expected, requireNotNull(repo.activeLayout.first().layout))
                trackDesign = catalog.designs.single { it.name == "Track" }
                assertEquals(DashboardLayout.factory(), repo.loadForEditing(trackDesign.id))
                repo.renameDesign(DEFAULT_DESIGN_ID, " Original ")
                repo.renameDesign(trackDesign.id, "Circuit")
                trackDesign = trackDesign.copy(name = "Circuit")

                UserPrefs(context, store).setDashboardErrorHoldMillis(15_000)
                repo.selectDesign(trackDesign.id)
                repo.save(trackDesign.id, DashboardLayout())
                assertEquals(DashboardLayout(), requireNotNull(repo.activeLayout.first().layout))
                assertTrue(File(directory, "dashboard-icons/$retained.png").exists())
            } finally {
                firstJob.cancelAndJoin()
            }
            val secondJob = SupervisorJob()
            try {
                val reopened = PreferenceDataStoreFactory.create(scope = CoroutineScope(secondJob + Dispatchers.IO)) { file }
                val prefs = UserPrefs(context, reopened)
                assertEquals(15_000, prefs.settings.first().dashboardErrorHoldMillis)
                val repo = DashboardLayoutRepository(reopened, context)
                val catalog = repo.designCatalog.first()
                assertEquals(trackDesign, catalog.activeDesign)
                assertEquals(DashboardLayout(), requireNotNull(repo.activeLayout.first().layout))
                assertEquals(DashboardLayout(), repo.loadForEditing(catalog.designs.single { it.name == "Road" }.id))
                assertEquals("Original", catalog.designs.single { it.id == DEFAULT_DESIGN_ID }.name)
                val restored = repo.loadForEditing(DEFAULT_DESIGN_ID)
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
                repo.save(DEFAULT_DESIGN_ID, earlierLayout)
                val json = requireNotNull(reopened.data.first()[stringPreferencesKey("dashboard_layout_v1")])
                assertFalse(json.contains("showDialTitle") || json.contains("themeSurface") || json.contains("shortCaption"))
                assertFalse(json.contains("scaleRange"))
                assertFalse(json.contains("barVertical") || json.contains("barReversed") || json.contains("iconRotation"))
                assertFalse(json.contains("\"background\""))
                assertFalse(json.contains("packVisibleChildren") || json.contains("limits"))
                reopened.edit {
                    it[stringPreferencesKey("dashboard_layout_v1")] = json
                        .replace(",\"trip\":false", "").replace(",\"fuelAverageSeconds\":0", "")
                }
                assertEquals(earlierLayout, repo.loadForEditing(DEFAULT_DESIGN_ID))
                assertEquals(trackDesign, repo.designCatalog.first().activeDesign)
                repo.selectDesign(DEFAULT_DESIGN_ID)
                assertEquals(earlierLayout, requireNotNull(repo.activeLayout.first().layout))

                val key = stringPreferencesKey("dashboard_layout_v1")
                val fuel = earlierLayout.elements.first().copy(gauge = GaugeType.FUEL_LEVEL)
                val old = DashboardLayout(listOf(fuel, fuel.copy(id = "graph", kind = DashboardKind.Graph)), fuelAverageSeconds = 30)
                repo.save(DEFAULT_DESIGN_ID, old)
                reopened.edit { it[key] = requireNotNull(it[key]).replace(",\"averageMillis\":0", "") }
                val migrated = requireNotNull(repo.activeLayout.first().layout)
                assertEquals(listOf(30000, 30000), migrated.elements.map { it.averageMillis })
                val edited = migrated.change(fuel.copy(averageMillis = 0, roundingStep = .05f))
                repo.save(DEFAULT_DESIGN_ID, edited)
                assertEquals(edited, repo.loadForEditing(DEFAULT_DESIGN_ID))
                assertEquals(30, edited.fuelAverageSeconds)

                repo.save(DEFAULT_DESIGN_ID, DashboardLayout())
                assertEquals(DashboardLayout(), requireNotNull(repo.activeLayout.first().layout))
                assertTrue(File(directory, "dashboard-icons").listFiles().orEmpty().isEmpty())
            } finally {
                secondJob.cancelAndJoin()
            }
        } finally {
            directory.deleteRecursively()
        }
    }

    @Test
    fun templateDesignsReopenAsIndependentEditableLayouts() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<Context>()
        val directory = Files.createTempDirectory(app.cacheDir.toPath(), "dashboard-templates").toFile()
        val context = object : ContextWrapper(app) {
            override fun getCacheDir() = directory
            override fun getFilesDir() = directory
        }
        val fixture = IsolatedUserPrefs(context, "templates")
        try {
            val repo = DashboardLayoutRepository(fixture.dataStore, context)
            val original = requireNotNull(repo.activeLayout.first().layout)
            for (template in DashboardTemplate.entries) {
                repo.createDesign(template.name, template)
                val id = repo.designCatalog.first().designs.last().id
                val draft = repo.loadForEditing(id)
                assertEquals(template.layout(), draft)
                val changed = draft.add(DashboardKind.Text, null).first
                repo.save(id, changed)
                assertEquals(changed, repo.loadForEditing(id))
                assertEquals(draft, template.layout())
            }
            assertEquals(DEFAULT_DESIGN_ID, repo.designCatalog.first().activeDesignId)
            assertEquals(original, requireNotNull(repo.activeLayout.first().layout))
        } finally {
            fixture.close()
            directory.deleteRecursively()
        }
    }

    @Test
    fun deletingDesignsUpdatesSelectionAndPrunesOnlyUnreferencedIcons() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<Context>()
        val directory = Files.createTempDirectory(app.cacheDir.toPath(), "dashboard-delete").toFile()
        val context = object : ContextWrapper(app) {
            override fun getCacheDir() = directory
            override fun getFilesDir() = directory
        }
        val fixture = IsolatedUserPrefs(context, "dashboard-delete")
        try {
            val repo = DashboardLayoutRepository(fixture.dataStore, context)
            repo.createDesign("Track")
            repo.createDesign("Road")
            val catalog = repo.designCatalog.first()
            val track = catalog.designs.single { it.name == "Track" }
            val road = catalog.designs.single { it.name == "Road" }
            val factory = repo.loadForEditing(track.id)
            val png = writePng(directory)
            val shared = repo.importIcon(Uri.fromFile(png))
            val exclusive = repo.importIcon(Uri.fromFile(png))
            val trackLayout = factory.change(factory.elements.single { it.id == "check-engine" }.copy(customIcon = shared))
            val mainLayout = trackLayout.change(factory.elements.single { it.id == "oil" }.copy(customIcon = exclusive))
            repo.save(DEFAULT_DESIGN_ID, mainLayout)
            repo.createDesign("Copy", DashboardDesignSource.Copy(DEFAULT_DESIGN_ID))
            val copy = repo.designCatalog.first().designs.last()
            assertEquals(mainLayout, repo.loadForEditing(copy.id))
            repo.save(copy.id, trackLayout)
            assertEquals(mainLayout, repo.loadForEditing(DEFAULT_DESIGN_ID))
            repo.deleteDesign(track.id)

            repo.deleteDesign(road.id)
            assertEquals(DEFAULT_DESIGN_ID, repo.designCatalog.first().activeDesignId)
            assertEquals(mainLayout, requireNotNull(repo.activeLayout.first().layout))
            assertNull(fixture.dataStore.data.first()[stringPreferencesKey("dashboard_layout_${road.id}")])

            repo.deleteDesign(DEFAULT_DESIGN_ID)
            assertEquals(DashboardDesignCatalog(listOf(copy), copy.id), repo.designCatalog.first())
            assertEquals(trackLayout, requireNotNull(repo.activeLayout.first().layout))
            assertNull(fixture.dataStore.data.first()[stringPreferencesKey("dashboard_layout_v1")])
            val icons = File(directory, DashboardLayoutRepository.ICON_DIRECTORY)
            assertTrue(File(icons, "$shared.png").isFile)
            assertFalse(File(icons, "$exclusive.png").exists())
        } finally {
            fixture.close()
            directory.deleteRecursively()
        }
    }

    @Test
    fun invalidDesignIsIsolatedAndCannotBeActivatedOrCopied() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<Context>()
        val directory = Files.createTempDirectory(app.cacheDir.toPath(), "dashboard-invalid").toFile()
        val context = object : ContextWrapper(app) {
            override fun getCacheDir() = directory
            override fun getFilesDir() = directory
        }
        val fixture = IsolatedUserPrefs(context, "dashboard-invalid")
        try {
            val repo = DashboardLayoutRepository(fixture.dataStore, context)
            suspend fun expectFailure(action: suspend () -> Unit) {
                try {
                    action()
                    throw AssertionError("Expected failed dashboard operation")
                } catch (_: IOException) { }
            }
            expectFailure { repo.deleteDesign(DEFAULT_DESIGN_ID) }
            repo.createDesign("Damaged")
            val original = repo.designCatalog.first()
            val id = original.designs.last().id
            fixture.dataStore.edit { it[stringPreferencesKey("dashboard_layout_$id")] = "{bad data" }
            val gallery = repo.designGallery.first()
            assertEquals(DashboardLayout.factory(), gallery.first().layout)
            assertTrue(gallery.first().active)
            assertNull(gallery.last().layout)
            expectFailure { repo.selectDesign(id) }
            expectFailure { repo.deleteDesign(DEFAULT_DESIGN_ID) }
            expectFailure { repo.createDesign("Copy", DashboardDesignSource.Copy(id)) }
            expectFailure { repo.renameDesign("missing", "Test") }
            assertEquals(original, repo.designCatalog.first())
            repo.createDesign("Fallback", DashboardTemplate.Empty)
            repo.deleteDesign(DEFAULT_DESIGN_ID)
            assertEquals("Fallback", repo.designCatalog.first().activeDesign.name)
            assertEquals(DashboardLayout(), requireNotNull(repo.activeLayout.first().layout))
        } finally {
            fixture.close()
            directory.deleteRecursively()
        }
    }

    @Test
    fun archiveRoundTripRemapsSharedIconsAndSurvivesSourceDeletionAndRestart() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<Context>()
        val directory = Files.createTempDirectory(app.cacheDir.toPath(), "transfer").toFile()
        val context = object : ContextWrapper(app) {
            override fun getCacheDir() = directory
            override fun getFilesDir() = directory
        }
        var fixture = IsolatedUserPrefs(context, "transfer")
        try {
            val repo = DashboardLayoutRepository(fixture.dataStore, context)
            val archive = DashboardDesignArchive(context, repo)
            val file = File(directory, "Панель.s3dd")
            val uri = Uri.fromFile(file)
            val png = writePng(directory)
            val shared = repo.importIcon(Uri.fromFile(png))
            val original = DashboardLayout.factory()
            val bar = DashboardElement("bar", DashboardKind.Bar, DashboardBounds(.1f, .2f, .3f, .4f),
                gauge = GaugeType.RPM, barVertical = true, barReversed = true, barStyle = DashboardBarStyle.Segmented,
                limits = DashboardLimits(listOf(DashboardLimit(DashboardBand.High, 4000f)),
                    advanced = AdvancedLimits(50f, 500, 1000, condition = LimitCondition(
                        DashboardSource(GaugeType.DISTANCE, true), LimitComparison.AtLeast, 1f),
                        warning = LimitFeedback(LimitEffect.Pulse, LimitSound.Repeat, 3000))),
                peakHold = DashboardPeakHold(DashboardPeakMode.Both, null, true, 0L, 0xffabcdef),
                barThickness = 100, barSegments = 3, barColorZones = true, barFromZero = true,
                barShowValue = false, barShowTicks = false, barShowMarker = false)
            val spark = DashboardSparkline(style = SparklineStyle.Histogram, placement = SparklinePlacement.Bottom,
                historySeconds = 60, scale = SparklineScale.Custom, range = DashboardScaleRange(-25f, 25f),
                color = 0L, opacity = 60, showZeroLine = true)
            val number = DashboardElement("spark", DashboardKind.Value, bar.bounds, gauge = GaugeType.EGO_CORR, sparkline = spark,
                numberStyle = DashboardNumberStyle(DashboardNumberFont.Digital14, true, 5,
                    DashboardNumberPadding.Segments, -5, 0))
            val layout = original.copy(elements = original.elements.map {
                when (it.id) {
                    "check-engine" -> it.copy(customIcon = shared, iconRotation = 90)
                    "oil" -> it.copy(customIcon = shared, iconRotation = 180)
                    else -> it
                }
            } + bar + number)
            val icon = layout.elements.first { it.customIcon != null }
            for (invalid in listOf(icon.copy(iconRotation = 45), icon.copy(barVertical = true),
                icon.copy(numberStyle = number.numberStyle),
                number.copy(numberStyle = DashboardNumberStyle(minimumDigits = 9)),
                number.copy(numberStyle = DashboardNumberStyle(letterSpacing = -11)),
                number.copy(numberStyle = DashboardNumberStyle(ghostOpacity = 41)),
                icon.copy(sparkline = spark), number.copy(sparkline = spark.copy(range = null)),
                number.copy(sparkline = spark.copy(historySeconds = 12)), number.copy(sparkline = spark.copy(opacity = 0)),
                number.copy(sparkline = spark.copy(lineWidth = 5f)), number.copy(sparkline = spark.copy(color = -1L)),
                bar.copy(limits = DashboardLimits.coolant.copy(advanced = AdvancedLimits(hysteresis = 5f))),
                bar.copy(limits = DashboardLimits.coolant.copy(advanced = AdvancedLimits(delayMillis = 42))),
                icon.copy(peakHold = bar.peakHold), bar.copy(peakHold = DashboardPeakHold(DashboardPeakMode.Minimum, 2)),
                bar.copy(peakHold = DashboardPeakHold(DashboardPeakMode.Both, maximumColor = -1L)),
                icon.copy(barReversed = true), bar.copy(iconRotation = 90), icon.copy(barStyle = DashboardBarStyle.Led),
                bar.copy(barSegments = 2), bar.copy(barSegments = 101), bar.copy(barThickness = 9), bar.copy(barThickness = 101))) {
                val json = repo.encodeLayout(layout.change(invalid)).toString()
                assertTrue(runCatching { repo.decode(json) }.exceptionOrNull() is DashboardLayoutRepository.InvalidDashboardLayout)
            }
            repo.save(DEFAULT_DESIGN_ID, layout)
            archive.export(uri, DEFAULT_DESIGN_ID, "Панель")
            val design = archive.read(uri)
            assertEquals("Панель", design.name)
            assertEquals(layout, design.layout)
            assertEquals(setOf(shared), design.icons.keys)
            assertEquals(1, repo.designCatalog.first().designs.size)
            val icons = File(directory, DashboardLayoutRepository.ICON_DIRECTORY)
            val before = icons.listFiles()!!.toSet()
            val catalogKey = stringPreferencesKey("dashboard_designs_v1")
            fixture.dataStore.edit { it[catalogKey] = "invalid catalog" }
            assertTrue(runCatching { repo.importDesign("Copy", design) }.exceptionOrNull() is IOException)
            assertEquals(before, icons.listFiles()!!.toSet())
            fixture.dataStore.edit { it.remove(catalogKey) }
            val filler = File(icons, "filler")
            java.io.RandomAccessFile(filler, "rw").use { it.setLength(DashboardLayoutRepository.MAX_ICONS.toLong()) }
            assertTrue(runCatching { repo.importDesign("Copy", design) }.exceptionOrNull() is IOException)
            assertTrue(filler.delete())
            assertEquals(before, icons.listFiles()!!.toSet())
            assertEquals(1, repo.designCatalog.first().designs.size)
            repeat(2) { repo.importDesign("Copy", design) }
            assertEquals(DEFAULT_DESIGN_ID, repo.designCatalog.first().activeDesignId)
            assertTrue(file.delete())
            repo.deleteDesign(DEFAULT_DESIGN_ID)
            fixture.close()
            fixture = IsolatedUserPrefs(context, "transfer")
            val restored = DashboardLayoutRepository(fixture.dataStore, context)
            val copies = restored.designGallery.first()
            assertEquals(2, copies.size)
            val ids = copies.map { item ->
                val saved = requireNotNull(item.layout)
                val icon = saved.elements.mapNotNull { it.customIcon }.distinct().single()
                assertTrue(icon != shared)
                assertTrue(File(directory, "dashboard-icons/$icon.png").readBytes().contentEquals(png.readBytes()))
                assertEquals(layout, saved.copy(elements = saved.elements.map {
                    if (it.customIcon == null) it else it.copy(customIcon = shared)
                }))
                icon
            }
            assertEquals(2, ids.distinct().size)
        } finally {
            fixture.close()
            directory.deleteRecursively()
        }
        Unit
    }

    @Test
    fun emptyArchiveAndMalformedInputsLeaveTheCatalogAloneUntilConfirmed() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val fixture = IsolatedUserPrefs(context, "archive-${System.nanoTime()}")
        val file = File.createTempFile("archive", ".s3dd", context.cacheDir)
        val uri = Uri.fromFile(file)
        try {
            val repo = DashboardLayoutRepository(fixture.dataStore, context)
            val archive = DashboardDesignArchive(context, repo)
            repo.createDesign("Empty", DashboardTemplate.Empty)
            val before = repo.designCatalog.first()
            archive.export(uri, before.designs.last().id, "Main")
            assertEquals(DashboardLayout(), archive.read(uri).layout)
            assertTrue(runCatching { archive.read(uri, external = true) }.isFailure)
            file.writeText("not a zip")
            assertTrue(runCatching { archive.read(uri) }.isFailure)
            val valid = """{"version":1,"name":"Test","layout":{"elements":[]}}"""
            suspend fun reject(json: String, extra: String? = null) {
                java.util.zip.ZipOutputStream(file.outputStream()).use { zip ->
                    zip.putNextEntry(java.util.zip.ZipEntry("design.json"))
                    zip.write(json.toByteArray())
                    if (extra != null) {
                        zip.putNextEntry(java.util.zip.ZipEntry(extra))
                        zip.write(byteArrayOf(1))
                    }
                }
                assertTrue(runCatching { archive.read(uri) }.isFailure)
            }
            reject(valid.replace("1", "2"))
            reject(valid, "icons/extra.png")
            reject(" ".repeat(2 * 1024 * 1024) + valid)
            val id = java.util.UUID.randomUUID().toString()
            val layout = DashboardLayout.factory()
            val icon = layout.elements.first().copy(customIcon = id)
            val missing = valid.replace("""{"elements":[]}""", repo.encodeLayout(layout.change(icon)).toString())
            reject(missing)
            reject(missing, "icons/$id.png")
            assertEquals(before, repo.designCatalog.first())
        } finally {
            fixture.close()
            file.delete()
        }
        Unit
    }

    private fun writePng(directory: File): File {
        val png = File(directory, "source.png")
        val bitmap = Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888)
        png.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        bitmap.recycle()
        return png
    }
}
