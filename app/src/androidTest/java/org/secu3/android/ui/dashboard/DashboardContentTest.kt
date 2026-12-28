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
package org.secu3.android.ui.dashboard

import org.secu3.android.domain.dashboard.DashboardSparkline
import org.secu3.android.domain.dashboard.SparklineStyle
import org.secu3.android.domain.dashboard.SparklineScale
import org.secu3.android.domain.dashboard.SparklinePlacement
import org.secu3.android.domain.sensors.SensorChartSample
import org.secu3.android.domain.dashboard.DashboardAverage
import org.secu3.android.domain.dashboard.DashboardBarStyle
import org.secu3.android.domain.dashboard.DashboardPeak
import org.secu3.android.domain.dashboard.DashboardPeaks
import org.secu3.android.domain.dashboard.DashboardPeakHold
import org.secu3.android.domain.dashboard.DashboardPeakMode
import org.secu3.android.domain.dashboard.DashboardBand
import org.secu3.android.domain.dashboard.DashboardLimit
import org.secu3.android.domain.dashboard.DashboardLimits
import org.secu3.android.domain.dashboard.DashboardScaleRange
import org.secu3.android.ui.sensors.models.GaugeScale
import android.content.ContextWrapper
import androidx.lifecycle.SavedStateHandle
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.secu3.android.domain.dashboard.DashboardLayoutRepository
import org.secu3.android.utils.prefs.IsolatedUserPrefs
import java.nio.file.Files
import android.graphics.Bitmap
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.foundation.background
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.test.onParent
import androidx.compose.ui.test.onRoot
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import org.secu3.android.models.DashboardGaugeStyle
import android.view.KeyEvent
import android.view.View
import androidx.compose.ui.platform.LocalView
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.ui.unit.IntOffset
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import org.secu3.android.domain.dashboard.TripSummary
import org.secu3.android.domain.dashboard.TripState
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.DeviceConfigurationOverride
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.ForcedSize
import androidx.compose.ui.test.WindowInsets
import androidx.compose.ui.platform.testTag
import androidx.core.graphics.Insets
import androidx.core.view.WindowInsetsCompat
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import org.secu3.android.R
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.click
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pinch
import androidx.compose.ui.test.swipe
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.secu3.android.domain.sensors.DashboardWarnings
import org.secu3.android.connection.Connected
import org.secu3.android.connection.Disconnected
import org.secu3.android.domain.dashboard.DashboardAppearance
import org.secu3.android.domain.dashboard.DashboardBounds
import org.secu3.android.domain.dashboard.DashboardCondition
import org.secu3.android.domain.dashboard.DashboardElement
import org.secu3.android.domain.dashboard.DashboardNumberStyle
import org.secu3.android.domain.dashboard.DashboardNumberFont
import org.secu3.android.domain.dashboard.DashboardNumberPadding
import org.secu3.android.domain.dashboard.DashboardInstrumentColors
import org.secu3.android.domain.dashboard.DashboardKind
import org.secu3.android.domain.dashboard.DashboardLayout
import org.secu3.android.domain.dashboard.DashboardTelemetry
import org.secu3.android.models.packets.input.SensorsPacket
import org.secu3.android.models.sensors.GaugeType
import org.secu3.android.models.sensors.IndicatorType
import org.secu3.android.ui.compose.SecuComposeTheme
import org.secu3.android.ui.sensors.GaugeDialRenderer
import org.secu3.android.ui.sensors.models.SensorPresentationCatalog

class DashboardContentTest {
    @get:Rule
    val compose = createComposeRule()
    private val barRenderer = DashboardBarRenderer()

    @OptIn(ExperimentalTestApi::class)
    @Test
    fun tripSummaryFitsDashboardWindowsAndDismissesOnTap() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val summary = TripSummary(TripState(10f, 2f, odometer = 52.8f, fuelCounter = 5.42f), 2_912_000)
        var window by mutableStateOf(DpSize(360.dp, 800.dp))
        var dismissed = false
        compose.setContent {
            DeviceConfigurationOverride(DeviceConfigurationOverride.ForcedSize(window)) {
                DashboardTheme(true) { DashboardTripSummary(summary) { dismissed = true } }
            }
        }
        val readings = listOf(
            "%.1f".format(42.8) + " " + context.getString(R.string.units_km),
            "00:48:32",
            "%.1f".format(52.9) + " " + context.getString(R.string.units_km_h),
            "%.2f".format(3.42) + " " + context.getString(R.string.units_liter),
            "%.2f".format(7.99) + " " + context.getString(R.string.units_l_per_100km),
        )
        for (size in listOf(window, DpSize(500.dp, 400.dp), DpSize(800.dp, 360.dp),
            DpSize(800.dp, 1280.dp), DpSize(1280.dp, 800.dp))) {
            compose.runOnIdle { window = size }
            val cards = readings.map { compose.onNodeWithText(it, useUnmergedTree = true) }
            val bounds = cards.map { it.onParent().getUnclippedBoundsInRoot() }
            for (row in bounds.groupBy { it.top }.values) {
                assertEquals("Uneven cards at $size: $row", 1, row.map { it.bottom }.distinct().size)
            }
            for (card in cards) {
                card.performScrollTo().assertIsDisplayed()
                val results = mutableListOf<TextLayoutResult>()
                card.performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(results) }
                val layout = results.single()
                assertEquals(1, layout.lineCount)
                assertTrue("Clipped at $size: ${layout.layoutInput.text}", !layout.hasVisualOverflow)
            }
        }
        compose.onNodeWithText(context.getString(R.string.trip_summary_dismiss)).performClick()
        compose.runOnIdle { assertTrue(dismissed) }
    }

    @OptIn(ExperimentalTestApi::class)
    @Test
    fun tripTabsAdaptToPhoneAndTabletWindows() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val catalog = SensorPresentationCatalog()
        val trip = TripState(
            startKm = 1000f, startLitres = 90f, odometer = 1124.6f, fuelCounter = 100.42f,
            resetKey = KeyEvent.KEYCODE_F8,
        )
        var window by mutableStateOf(DpSize(360.dp, 800.dp))
        var saved: Int? = trip.resetKey
        val cutout = WindowInsetsCompat.Builder()
            .setInsets(WindowInsetsCompat.Type.displayCutout(), Insets.of(48, 0, 0, 0))
            .build()
        compose.setContent {
            DeviceConfigurationOverride(DeviceConfigurationOverride.ForcedSize(window)) {
                DeviceConfigurationOverride(DeviceConfigurationOverride.WindowInsets(cutout)) {
                    Box(Modifier.fillMaxSize().testTag("trip-window")) {
                        DashboardTheme(false) {
                            DashboardTripScreen(trip, catalog, {}, {}, {}, onSave = { saved = it })
                        }
                    }
                }
            }
        }
        val sizes = listOf(
            DpSize(360.dp, 800.dp), DpSize(800.dp, 360.dp),
            DpSize(800.dp, 1280.dp), DpSize(1280.dp, 800.dp),
        )
        for (size in sizes) {
            compose.runOnIdle { window = size }
            val bounds = compose.onNodeWithTag("trip-window").getUnclippedBoundsInRoot()
            val tabs = compose.onNodeWithTag("trip-tabs").getUnclippedBoundsInRoot()
            assertEquals(bounds.left, tabs.left)
            assertEquals(bounds.right, tabs.right)
            val distance = compose.onNodeWithText(context.getString(R.string.sensors_frag_distance_label))
                .assertIsDisplayed().getUnclippedBoundsInRoot()
            if (size.width == 360.dp) {
                // The cutout adds space beyond the page and card padding (16 dp each).
                assertTrue(distance.left - bounds.left > 32.dp)
            }
            val fuel = compose.onNodeWithText(context.getString(R.string.sensors_frag_consumed_fuel_label))
                .assertIsDisplayed().getUnclippedBoundsInRoot()
            // ForcedSize can fit an 800 x 1280 dp request into only 500 dp on a short host.
            val measuredWidth = bounds.right - bounds.left
            assertEquals("requested=$size measured=$bounds", measuredWidth >= 640.dp, distance.top == fuel.top)
            compose.onNodeWithText(context.getString(R.string.trip_reset)).performScrollTo().assertIsDisplayed()
            compose.onNodeWithText(context.getString(R.string.title_activity_settings)).performClick()
            compose.onNodeWithTag("trip-calibration").performScrollTo().assertIsDisplayed()
            compose.onNodeWithText("F8").performScrollTo().assertIsDisplayed()
            compose.onNodeWithText(context.getString(R.string.save)).performScrollTo().assertIsNotEnabled()
            compose.onNodeWithText(context.getString(R.string.trip_tab)).performClick()
        }
        compose.onNodeWithText(context.getString(R.string.title_activity_settings)).performClick()
        compose.onNodeWithText(context.getString(R.string.trip_clear)).performScrollTo().performClick()
        compose.onNodeWithText(context.getString(R.string.save)).performScrollTo().performClick()
        compose.runOnIdle { assertEquals(null, saved) }
    }

    @Test
    fun sourcePickerShowsTheCurrentOutputAndIgnoresAnImmediateSecondTap() {
        val catalog = SensorPresentationCatalog()
        val element = DashboardElement(
            "output", DashboardKind.Indicator, DashboardBounds(0f, 0f, 1f, 1f),
            indicator = IndicatorType.UNIV_OUT2,
        )
        var changed: DashboardElement? = null
        var fieldOffset by mutableStateOf(IntOffset.Zero)
        compose.setContent {
            SecuComposeTheme {
                Box(Modifier.offset { fieldOffset }) {
                    DashboardSourceField(catalog, false, element) { changed = it }
                }
            }
        }
        val field = compose.onNodeWithTag("dashboard-source-condition")
        field.performClick()
        val selected = compose.onNodeWithTag("dashboard-source-UNIV_OUT2")
        selected.assertIsDisplayed().assertIsSelected()
        val other = compose.onNodeWithTag("dashboard-source-UNIV_OUT3")
        // Position the field under the next row, as in the compact landscape editor.
        val row = other.fetchSemanticsNode()
        val center = compose.runOnIdle { row.layoutInfo.coordinates.localToScreen(row.size.let { Offset(it.width / 2f, it.height / 2f) }) }
        compose.onNodeWithTag("dashboard-catalog-close").performClick()
        val anchor = field.fetchSemanticsNode()
        compose.runOnIdle {
            val origin = anchor.layoutInfo.coordinates.localToScreen(Offset.Zero)
            fieldOffset = IntOffset(0, (center.y - origin.y - anchor.size.height / 2).toInt())
        }
        field.performTouchInput { click() }
        other.performTouchInput { click() }
        compose.runOnIdle { assertEquals(null, changed) }
        selected.assertIsDisplayed()
        val search = compose.onNodeWithTag("dashboard-source-search")
        search.assertIsNotFocused().performClick().assertIsFocused()
        search.performTextReplacement("OilPressure")
        search.performImeAction()
        search.assertIsNotFocused()
        compose.onNodeWithTag("dashboard-source-OilPressure").assertIsDisplayed()
        compose.onNodeWithTag("dashboard-source-clear").performClick()
        selected.assertIsDisplayed().assertIsSelected()
        other.performTouchInput {
            advanceEventTime(android.view.ViewConfiguration.getDoubleTapTimeout().toLong() + 1)
            click()
        }
        compose.runOnIdle { assertEquals(IndicatorType.UNIV_OUT3, changed?.indicator) }
    }

    @Test
    fun universalOutputColorsFollowLiveStateWithCustomAndInheritedForeground() {
        val group = DashboardElement("group", DashboardKind.Group, DashboardBounds(0f, 0f, 1f, 1f))
        val output = DashboardElement(
            "output", DashboardKind.Indicator, DashboardBounds(0f, 0f, 1f, 1f),
            parentId = group.id, indicator = IndicatorType.UNIV_OUT2, text = "Heater", fontSize = 40f,
        )
        var parent by mutableStateOf(group)
        var lamp by mutableStateOf(output)
        var packet by mutableStateOf<SensorsPacket?>(SensorsPacket(uniOutput = 2))
        compose.setContent {
            SecuComposeTheme(false) {
                DashboardCanvas(
                    DashboardLayout(listOf(parent, lamp)), SensorPresentationCatalog(), GaugeDialRenderer(), barRenderer,
                    Modifier.fillMaxSize(), telemetry = DashboardTelemetry(packet, Connected),
                )
            }
        }
        fun checkColor(expected: Long) {
            val bitmap = compose.onNodeWithTag("dashboard-element-output").captureToImage().asAndroidBitmap()
            val pixels = IntArray(bitmap.width * bitmap.height)
            bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
            assertTrue(expected.toInt() in pixels)
        }
        checkColor(0xff247447)
        compose.runOnIdle { parent = group.copy(foreground = 0xffff0000) }
        checkColor(0xffff0000)
        compose.runOnIdle { packet = SensorsPacket(uniOutput = 1) }
        checkColor(0xff526575)
        compose.runOnIdle { lamp = output.copy(foreground = 0xff0000ff) }
        checkColor(0xff526575)
        compose.runOnIdle { packet = SensorsPacket(uniOutput = 2) }
        checkColor(0xff0000ff)
        compose.runOnIdle { lamp = lamp.copy(active = DashboardAppearance(color = 0xffff00ff, background = 0xffef5350)) }
        checkColor(0xffff00ff)
        compose.runOnIdle { packet = null }
        checkColor(0xff7b8d9b)
    }

    @Test
    fun indicatorBackgroundFollowsPacketsAndPreviewWithoutPaintingItsGroup() {
        val group = DashboardElement(
            "group", DashboardKind.Group, DashboardBounds(0f, 0f, 1f, 1f), background = 0xff123456,
        )
        var lamp by mutableStateOf(DashboardElement(
            "output", DashboardKind.Indicator, DashboardBounds(.25f, .25f, .5f, .5f),
            parentId = group.id, indicator = IndicatorType.UNIV_OUT2, text = "Heater",
            background = 0xff00ffff, themeSurface = true,
            active = DashboardAppearance(background = 0xffef5350),
            inactive = DashboardAppearance(background = 0L),
            unavailable = DashboardAppearance(background = 0xff808080),
        ))
        var packet by mutableStateOf<SensorsPacket?>(SensorsPacket(uniOutput = 2))
        var preview by mutableStateOf<DashboardCondition?>(null)
        var dark by mutableStateOf(false)
        compose.setContent {
            SecuComposeTheme(dark) {
                DashboardCanvas(
                    DashboardLayout(listOf(group, lamp)), SensorPresentationCatalog(), GaugeDialRenderer(), barRenderer,
                    Modifier.fillMaxSize(), telemetry = DashboardTelemetry(packet, Connected), preview = preview,
                )
            }
        }
        fun checkBackground(expected: Long) {
            val bitmap = compose.onNodeWithTag("dashboard-element-group").captureToImage().asAndroidBitmap()
            assertEquals(group.background!!.toInt(), bitmap.getPixel(bitmap.width / 8, bitmap.height / 8))
            assertEquals(expected.toInt(), bitmap.getPixel(bitmap.width / 3, bitmap.height / 3))
        }
        checkBackground(0xffef5350)
        compose.runOnIdle { packet = SensorsPacket(uniOutput = 0) }
        checkBackground(0xff123456)
        compose.runOnIdle { packet = null }
        checkBackground(0xff808080)
        compose.runOnIdle {
            dark = true
            preview = DashboardCondition.Active
        }
        checkBackground(0xffef5350)
        compose.runOnIdle { lamp = lamp.copy(active = DashboardAppearance()) }
        checkBackground(0xff00ffff)
        compose.runOnIdle { preview = DashboardCondition.Unavailable }
        checkBackground(0xff808080)
        compose.runOnIdle { lamp = lamp.copy(indicator = null) }
        checkBackground(0xff00ffff)
        compose.runOnIdle { lamp = lamp.copy(kind = DashboardKind.Text, indicator = IndicatorType.UNIV_OUT2) }
        checkBackground(0xff00ffff)
    }

    @Test
    fun barAndGraphColorsCanBeEditedAndResetIndependently() {
        val catalog = SensorPresentationCatalog()
        val renderer = GaugeDialRenderer()
        var item by mutableStateOf(DashboardElement(
            "fuel", DashboardKind.Bar, DashboardBounds(.04f, .1f, .46f, .3f),
            gauge = GaugeType.FUEL_LEVEL, foreground = 0x8026a69a,
        ))
        compose.setContent {
            SecuComposeTheme(true) {
                Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface)) {
                    DashboardProperties(
                        item, null, null, false, 1, {}, catalog, renderer, barRenderer,
                        org.secu3.android.models.InjectionTimingMode.Default, false, { item = it },
                        {}, {}, {}, {}, {}, {}, {}, {},
                    )
                }
            }
        }
        fun click(tag: String) = compose.onNodeWithTag("dashboard-$tag").performScrollTo().performClick()
        for (kind in listOf(DashboardKind.Bar, DashboardKind.Graph)) {
            compose.runOnIdle { item = item.copy(kind = kind, foreground = 0x8026a69a, instrumentColors = null) }
            click("color-value")
            val hex = compose.onNodeWithTag("dashboard-hex-value")
            hex.performScrollTo().performTextReplacement("#00000000")
            hex.performImeAction()
            compose.runOnIdle {
                assertEquals(0L, item.readingColor)
                assertEquals(0x8026a69a, item.foreground)
            }
            click("auto-value")
            compose.runOnIdle { assertEquals(null, item.readingColor) }
            click("swatch-value-#FFD54F")
            click("color-value")
            click("color-scale")
            click("swatch-scale-#26C6DA")
            compose.runOnIdle {
                assertEquals(DashboardInstrumentColors(0xff26c6da, 0xffffd54f), item.instrumentColors)
                assertEquals(null, item.foreground)
            }
            click("auto-scale")
            compose.runOnIdle { assertEquals(DashboardInstrumentColors(value = 0xffffd54f), item.instrumentColors) }
            click("color-scale")
        }
    }

    @Test
    fun transparentReadingKeepsTheScaleVisible() {
        val bar = DashboardElement(
            "fuel", DashboardKind.Bar, DashboardBounds(.09f, .12f, .36f, .34f), gauge = GaugeType.FUEL_LEVEL,
            fontSize = 34f, instrumentColors = DashboardInstrumentColors(0xff26c6da, 0xffffd54f),
        )
        val graph = bar.copy(id = "graph", kind = DashboardKind.Graph, bounds = bar.bounds.copy(x = .55f))
        val instruments = listOf(bar, graph)
        val hidden = instruments.map {
            it.copy(id = it.id + "-hidden", bounds = it.bounds.copy(y = .57f),
                instrumentColors = it.instrumentColors!!.copy(value = 0L))
        }
        compose.setContent {
            SecuComposeTheme(true) {
                DashboardCanvas(
                    DashboardLayout(instruments + hidden), SensorPresentationCatalog(), GaugeDialRenderer(), barRenderer,
                    Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface), preview = DashboardCondition.Active,
                )
            }
        }
        for (item in instruments + hidden) {
            val image = compose.onNodeWithTag("dashboard-element-${item.id}").captureToImage().asAndroidBitmap()
            val pixels = IntArray(image.width * image.height)
            image.getPixels(pixels, 0, image.width, 0, 0, image.width, image.height)
            assertTrue(0xff26c6da.toInt() in pixels)
            assertEquals(item in instruments, 0xffffd54f.toInt() in pixels)
        }
    }

    @OptIn(ExperimentalTestApi::class)
    @Test
    fun digitalReadoutsReservePositionsAndHideInactiveSegmentsWithoutData() {
        val style = DashboardNumberStyle(DashboardNumberFont.Digital7, minimumDigits = 4,
            padding = DashboardNumberPadding.Segments, ghostOpacity = 25)
        val value = DashboardElement("digits", DashboardKind.Value, DashboardBounds(0f, 0f, 1f, 1f),
            gauge = GaugeType.RPM, fontSize = 60f, foreground = 0xffffffff, background = 0xff000000)
        var window by mutableStateOf(DpSize(360.dp, 800.dp))
        var rpm by mutableStateOf<Int?>(7)
        var current by mutableStateOf(style)
        compose.setContent {
            DeviceConfigurationOverride(DeviceConfigurationOverride.ForcedSize(window)) {
                SecuComposeTheme {
                    DashboardCanvas(DashboardLayout(listOf(value.copy(numberStyle = current))),
                        SensorPresentationCatalog(), GaugeDialRenderer(), barRenderer, Modifier.fillMaxSize(),
                        telemetry = DashboardTelemetry(rpm?.let { SensorsPacket(rpm = it) }, Connected))
                }
            }
        }
        val node = compose.onNodeWithTag("dashboard-element-digits")
        fun width() = node.fetchSemanticsNode().children.single().boundsInRoot.width
        fun pixels(): Bitmap = node.captureToImage().asAndroidBitmap()
        for (size in listOf(window, DpSize(800.dp, 360.dp), DpSize(800.dp, 1280.dp),
            DpSize(1280.dp, 800.dp), DpSize(320.dp, 400.dp))) {
            compose.runOnIdle { window = size; rpm = 7 }
            val reserved = width()
            assertTrue(reserved > 0f)
            for (reading in listOf(1111, 8888)) {
                compose.runOnIdle { rpm = reading }
                assertEquals(reserved, width(), 1f)
            }
        }
        compose.runOnIdle { rpm = 7 }
        val withGhost = pixels()
        compose.runOnIdle { current = style.copy(ghostOpacity = 0) }
        assertFalse(withGhost.sameAs(pixels()))
        compose.runOnIdle { rpm = null }
        val unavailable = pixels()
        compose.runOnIdle { current = style }
        assertTrue(unavailable.sameAs(pixels()))
        compose.runOnIdle { current = DashboardNumberStyle(DashboardNumberFont.Racing, true); rpm = 1111 }
        val narrow = width()
        compose.runOnIdle { rpm = 8888 }
        assertEquals(narrow, width(), 1f)
    }

    @OptIn(ExperimentalTestApi::class)
    @Test
    fun barFillStartsAtTheSelectedEdgeAcrossWindows() {
        val bars = List(4) { index ->
            DashboardElement("bar$index", DashboardKind.Bar,
                DashboardBounds(.05f + index % 2 * .5f, .05f + index / 2 * .5f, .4f, .4f),
                gauge = GaugeType.FUEL_LEVEL, scaleRange = DashboardScaleRange(0f, 100f),
                instrumentColors = DashboardInstrumentColors(0xffff0000, 0L),
                barVertical = index >= 2, barReversed = index % 2 == 1)
        }
        var window by mutableStateOf(DpSize(360.dp, 800.dp))
        var percent by mutableStateOf<Int?>(25)
        compose.setContent {
            DeviceConfigurationOverride(DeviceConfigurationOverride.ForcedSize(window)) {
                SecuComposeTheme {
                    DashboardCanvas(DashboardLayout(bars), SensorPresentationCatalog(), GaugeDialRenderer(), barRenderer,
                        Modifier.fillMaxSize(), telemetry = DashboardTelemetry(percent?.let { SensorsPacket(ftls = it.toFloat()) }, Connected))
                }
            }
        }
        for (size in listOf(window, DpSize(800.dp, 360.dp), DpSize(800.dp, 1280.dp),
            DpSize(500.dp, 400.dp), DpSize(1280.dp, 800.dp))) {
            for (value in if (size.width == 1280.dp) listOf(null, 0, 25, 50, 75, 100) else listOf(25)) {
                compose.runOnIdle { window = size; percent = value }
                for (bar in bars) {
                    val node = compose.onNodeWithTag("dashboard-element-${bar.id}")
                    val image = node.captureToImage().asAndroidBitmap()
                    val vertical = bar.barVertical == true
                    val length = if (vertical) {
                        val layer = node.fetchSemanticsNode()
                        (layer.children.single().boundsInRoot.top - layer.boundsInRoot.top).toInt()
                    } else image.width
                    val cross = if (vertical) image.width else image.height
                    for (quarter in 0..3) {
                        val sample = length * (2 * quarter + 1) / 8
                        val axis = if (vertical != bar.barReversed) length - sample - 1 else sample
                        val filled = (0 until cross).any {
                            val pixel = if (vertical) image.getPixel(it, axis) else image.getPixel(axis, it)
                            pixel == android.graphics.Color.RED
                        }
                        assertEquals("$size ${bar.id} at $value quarter $quarter", quarter * 25 < (value ?: 0), filled)
                    }
                }
            }
        }
    }

    @OptIn(ExperimentalTestApi::class)
    @Test
    fun peakMarkersReachEveryStyleAndDisappearWithTheReading() {
        val hold = DashboardPeakHold(DashboardPeakMode.Both, maximumColor = 0xffff00ff, minimumColor = 0xff00ffff)
        val base = DashboardElement("base", DashboardKind.Bar, DashboardBounds(0f, 0f, .25f, .25f),
            gauge = GaugeType.RPM, peakHold = hold, barShowMarker = false, barShowTicks = false, barShowValue = false,
            scaleRange = DashboardScaleRange(0f, 8000f), showDialTitle = false)
        val items = (DashboardBarStyle.entries.map { base.copy(barStyle = it) } +
            DashboardBarStyle.entries.map { base.copy(barStyle = it, barVertical = true, barReversed = true) } +
            DashboardGaugeStyle.entries.map { base.copy(kind = DashboardKind.Dial, gaugeStyle = it) })
            .mapIndexed { i, item ->
                item.copy(id = "layer$i", bounds = base.bounds.copy(x = (i % 4) * .25f, y = (i / 4) * .25f))
            }
        var window by mutableStateOf(DpSize(800.dp, 360.dp))
        var live by mutableStateOf(true)
        val peaks = items.associate { it.id to DashboardPeaks(DashboardPeak(1200f), DashboardPeak(6800f)) }
        compose.setContent {
            DeviceConfigurationOverride(DeviceConfigurationOverride.ForcedSize(window)) {
                SecuComposeTheme {
                    DashboardCanvas(DashboardLayout(items), SensorPresentationCatalog(), GaugeDialRenderer(), barRenderer,
                        Modifier.fillMaxSize(), telemetry = DashboardTelemetry(
                            if (live) SensorsPacket(rpm = 4000) else null, Connected, peaks = peaks))
                }
            }
        }
        for (size in listOf(window, DpSize(360.dp, 800.dp), DpSize(800.dp, 1280.dp), DpSize(1280.dp, 800.dp))) {
            compose.runOnIdle { window = size }
            val image = compose.onRoot().captureToImage().asAndroidBitmap()
            for (item in items) {
                val bounds = compose.onNodeWithTag("dashboard-element-${item.id}").fetchSemanticsNode().boundsInRoot
                val width = bounds.width.toInt()
                val pixels = IntArray(width * bounds.height.toInt())
                image.getPixels(pixels, 0, width, bounds.left.toInt(), bounds.top.toInt(), width, bounds.height.toInt())
                for (color in listOf(android.graphics.Color.MAGENTA, android.graphics.Color.CYAN)) {
                    assertTrue("$size ${item.id} $color", color in pixels)
                }
            }
        }
        compose.runOnIdle { live = false }
        val empty = compose.onRoot().captureToImage().asAndroidBitmap()
        val pixels = IntArray(empty.width * empty.height)
        empty.getPixels(pixels, 0, empty.width, 0, 0, empty.width, empty.height)
        assertTrue(android.graphics.Color.MAGENTA !in pixels && android.graphics.Color.CYAN !in pixels)
    }

    @Test
    fun barStylesFollowBothAxesAndHideOnlyTheReading() {
        val bars = DashboardBarStyle.entries.flatMapIndexed { row, style ->
            List(4) { column ->
                DashboardElement("$style$column", DashboardKind.Bar,
                    DashboardBounds(.25f * column, .25f * row, .25f, .25f), gauge = GaugeType.FUEL_LEVEL,
                    scaleRange = DashboardScaleRange(0f, 100f), barStyle = style, barVertical = column >= 2,
                    barReversed = column % 2 == 1, barShowValue = false, barShowTicks = false,
                    barShowMarker = false, barThickness = 60, barSegments = 20, foreground = 0xffff0000)
            }
        }
        var value by mutableStateOf<Int?>(null)
        compose.setContent {
            SecuComposeTheme {
                DashboardCanvas(DashboardLayout(bars), SensorPresentationCatalog(), GaugeDialRenderer(), barRenderer,
                    Modifier.fillMaxSize(), telemetry = DashboardTelemetry(value?.let { SensorsPacket(ftls = it.toFloat()) }, Connected))
            }
        }
        for (sample in listOf(null, -10, 0, 25, 50, 75, 100, 110)) {
            compose.runOnIdle { value = sample }
            val image = compose.onRoot().captureToImage().asAndroidBitmap()
            for (bar in bars) {
                val layer = compose.onNodeWithTag("dashboard-element-${bar.id}").fetchSemanticsNode()
                val reading = layer.children.single().config
                assertTrue(reading[SemanticsProperties.ContentDescription].single().isNotBlank())
                assertTrue(SemanticsProperties.Text !in reading)
                val box = layer.boundsInRoot
                val vertical = bar.barVertical == true
                val length = (if (vertical) box.height else box.width).toInt()
                val hits = (0 until length).filter { i ->
                    val offset = if (vertical != bar.barReversed) length - 1 - i else i
                    val x = if (vertical) box.center.x.toInt() else box.left.toInt() + offset
                    val y = if (vertical) box.top.toInt() + offset else box.center.y.toInt()
                    image.getPixel(x, y) == android.graphics.Color.RED
                }
                val fraction = (sample ?: 0).coerceIn(0, 100) / 100f
                val marker = bar.barStyle == DashboardBarStyle.Marker
                if (sample == null || (!marker && fraction == 0f)) {
                    assertTrue("${bar.id} at $sample", hits.isEmpty())
                } else {
                    assertTrue("${bar.id} at $sample", hits.isNotEmpty())
                    if (marker) {
                        assertEquals(.1f + .8f * fraction, (hits.first() + hits.last()) / (2f * length), .04f)
                    } else {
                        assertTrue(hits.first() < length * .04f)
                        assertEquals(fraction, hits.last().toFloat() / length, .04f)
                    }
                }
            }
        }
    }

    @OptIn(ExperimentalTestApi::class)
    @Test
    fun segmentedBarsKeepTheirCountAndLowZonesAcrossWindows() {
        val layers = listOf(3, 20, 100).mapIndexed { index, count ->
            DashboardElement("count$count", DashboardKind.Bar, DashboardBounds(.03f, .33f * index, .94f, .31f),
                gauge = GaugeType.FUEL_LEVEL, scaleRange = DashboardScaleRange(0f, 100f),
                barStyle = if (count == 20) DashboardBarStyle.Led else DashboardBarStyle.Segmented,
                barSegments = count, barThickness = 100, barShowMarker = false, barShowValue = false,
                barShowTicks = false, barColorZones = true, foreground = 0xff00ff00,
                limits = DashboardLimits(listOf(DashboardLimit(DashboardBand.Low, 40f, 0xffff0000))))
        }
        var window by mutableStateOf(DpSize(360.dp, 800.dp))
        compose.setContent {
            DeviceConfigurationOverride(DeviceConfigurationOverride.ForcedSize(window)) {
                SecuComposeTheme {
                    DashboardCanvas(DashboardLayout(layers), SensorPresentationCatalog(), GaugeDialRenderer(), barRenderer,
                        Modifier.fillMaxSize(), telemetry = DashboardTelemetry(SensorsPacket(ftls = 100f), Connected))
                }
            }
        }
        for (size in listOf(window, DpSize(800.dp, 360.dp), DpSize(800.dp, 1280.dp),
            DpSize(500.dp, 400.dp), DpSize(1280.dp, 800.dp))) {
            compose.runOnIdle { window = size }
            for (bar in layers) {
                val image = compose.onNodeWithTag("dashboard-element-${bar.id}").captureToImage().asAndroidBitmap()
                val count = requireNotNull(bar.barSegments)
                val y = image.height / 2
                for (i in 0 until count) {
                    val fraction = (i + .5f) / count
                    val expected = if (fraction < .4f) android.graphics.Color.RED else android.graphics.Color.GREEN
                    assertEquals("$size segment $i of $count", expected, image.getPixel((image.width * fraction).toInt(), y))
                }
                if (bar.barStyle == DashboardBarStyle.Led) {
                    val diameter = (0 until image.height).count { image.getPixel(image.width / (2 * count), it) == android.graphics.Color.RED }
                    assertTrue(diameter <= image.width / count && diameter > image.width / count * .65f)
                }
            }
        }
    }

    @Test
    fun solidThicknessIsMonotonicThroughTheLegacyDefault() {
        val layers = listOf(31, null, 33).mapIndexed { index, thickness ->
            DashboardElement("solid$index", DashboardKind.Bar, DashboardBounds(.05f, .33f * index, .9f, .3f),
                gauge = GaugeType.FUEL_LEVEL, foreground = 0xffff0000, barShowValue = false, barThickness = thickness)
        }
        compose.setContent {
            SecuComposeTheme {
                DashboardCanvas(DashboardLayout(layers), SensorPresentationCatalog(), GaugeDialRenderer(), barRenderer,
                    Modifier.fillMaxSize(), telemetry = DashboardTelemetry(SensorsPacket(ftls = 100f), Connected))
            }
        }
        val heights = layers.map { layer ->
            val image = compose.onNodeWithTag("dashboard-element-${layer.id}").captureToImage().asAndroidBitmap()
            (0 until image.height).count { image.getPixel(image.width / 2, it) == android.graphics.Color.RED }
        }
        assertTrue(heights.toString(), heights.first() > 0 && heights.zipWithNext().all { (a, b) -> b >= a && b <= a * 1.1f + 1 })
    }

    @Test
    fun zeroOriginUsesEditedRangeAndLeadingLedUsesRawThreshold() {
        val bar = DashboardElement("zero", DashboardKind.Bar, DashboardBounds(.05f, .2f, .9f, .4f),
            gauge = GaugeType.EGO_CORR, scaleRange = DashboardScaleRange(-20f, 80f), barFromZero = true,
            foreground = 0xff00ff00, barShowTicks = false, barShowMarker = false, barShowValue = false)
        var item by mutableStateOf(bar)
        var telemetry by mutableStateOf(DashboardTelemetry(SensorsPacket(lambdaCorr = -15f), Connected))
        compose.setContent {
            SecuComposeTheme {
                DashboardCanvas(DashboardLayout(listOf(item)), SensorPresentationCatalog(), GaugeDialRenderer(), barRenderer,
                    Modifier.fillMaxSize(), telemetry = telemetry)
            }
        }
        fun image() = compose.onNodeWithTag("dashboard-element-zero").captureToImage().asAndroidBitmap()
        fun pixel(bitmap: Bitmap, percent: Float) = bitmap.getPixel((bitmap.width * percent / 100).toInt(), bitmap.height / 2)
        val green = android.graphics.Color.GREEN
        image().let {
            assertEquals(green, pixel(it, 12f))
            assertTrue(pixel(it, 30f) != green)
        }
        compose.runOnIdle { telemetry = DashboardTelemetry(SensorsPacket(lambdaCorr = 0f), Connected) }
        image().let { assertTrue(pixel(it, 12f) != green && pixel(it, 30f) != green) }
        compose.runOnIdle {
            item = bar.copy(barStyle = DashboardBarStyle.Led, barColorZones = true, averageMillis = 1000,
                limits = DashboardLimits(listOf(DashboardLimit(DashboardBand.High, 40f, 0xffff0000))))
            telemetry = DashboardTelemetry(SensorsPacket(lambdaCorr = 40f), Connected,
                averages = mapOf(requireNotNull(item.window) to DashboardAverage(25f, emptyList())))
        }
        image().let {
            assertEquals(green, pixel(it, 22.5f))
            assertEquals(android.graphics.Color.RED, pixel(it, 42.5f))
            assertTrue(pixel(it, 52.5f) != green)
        }
        compose.runOnIdle { item = item.copy(instrumentColors = DashboardInstrumentColors(scale = 0L)) }
        image().let {
            assertEquals(pixel(it, 22.5f), pixel(it, 42.5f))
            assertEquals(pixel(it, 52.5f), pixel(it, 42.5f))
        }
    }

    @Test
    fun rectangularIconFitsAtEveryClockwiseRotation() {
        val red = android.graphics.Color.RED
        val blue = android.graphics.Color.BLUE
        val bitmap = Bitmap.createBitmap(80, 40, Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(blue)
        bitmap.setPixels(IntArray(40 * 40) { red }, 0, 40, 0, 0, 40, 40)
        val icons = mapOf("shared" to bitmap.asImageBitmap())
        val layers = DashboardElement.ICON_ROTATIONS.mapIndexed { index, degrees ->
            DashboardElement("icon$degrees", DashboardKind.Icon,
                DashboardBounds(.05f + index % 2 * .5f, .05f + index / 2 * .5f, .4f, .4f),
                customIcon = "shared", tintIcon = false, iconRotation = degrees)
        }
        compose.setContent {
            CompositionLocalProvider(LocalDashboardPreviewIcons provides icons) {
                SecuComposeTheme {
                    DashboardCanvas(DashboardLayout(layers), SensorPresentationCatalog(), GaugeDialRenderer(), barRenderer, Modifier.fillMaxSize())
                }
            }
        }
        for (layer in layers) {
            val image = compose.onNodeWithTag("dashboard-element-${layer.id}").captureToImage().asAndroidBitmap()
            val degrees = requireNotNull(layer.iconRotation)
            val vertical = degrees == 90 || degrees == 270
            val length = if (vertical) minOf(image.height, image.width * 2) else minOf(image.width, image.height * 2)
            val x = image.width / 2
            val y = image.height / 2
            val offset = length * (if (degrees < 180) 45 else -45) / 100
            assertEquals(red, if (vertical) image.getPixel(x, y - offset) else image.getPixel(x - offset, y))
            assertEquals(blue, if (vertical) image.getPixel(x, y + offset) else image.getPixel(x + offset, y))
        }
    }

    @Test
    fun tintedEngineIconKeepsItsAspectRatioAfterRotation() {
        val layers = DashboardElement.ICON_ROTATIONS.mapIndexed { index, degrees ->
            DashboardElement("engine$degrees", DashboardKind.Icon,
                DashboardBounds(.05f + index % 2 * .5f, .05f + index / 2 * .5f, .4f, .4f),
                foreground = 0xffff0000, iconRotation = degrees)
        }
        compose.setContent {
            SecuComposeTheme {
                DashboardCanvas(DashboardLayout(layers), SensorPresentationCatalog(), GaugeDialRenderer(), barRenderer, Modifier.fillMaxSize())
            }
        }
        for (layer in layers) {
            val image = compose.onNodeWithTag("dashboard-element-${layer.id}").captureToImage().asAndroidBitmap()
            val pixels = IntArray(image.width * image.height)
            image.getPixels(pixels, 0, image.width, 0, 0, image.width, image.height)
            val bounds = android.graphics.Rect()
            pixels.forEachIndexed { index, color ->
                if (color == android.graphics.Color.RED) {
                    val x = index % image.width
                    val y = index / image.width
                    bounds.union(x, y, x + 1, y + 1)
                }
            }
            val vertical = layer.iconRotation == 90 || layer.iconRotation == 270
            assertEquals(if (vertical) 37f / 54f else 54f / 37f, bounds.width().toFloat() / bounds.height(), .12f)
        }
    }

    @Test
    fun fullTankFillsOnlyTheBarWithTheMatchingScale() {
        val bar = DashboardElement(
            "fuel", DashboardKind.Bar, DashboardBounds(.1f, .1f, .8f, .35f),
            gauge = GaugeType.FUEL_LEVEL, foreground = 0xffff0000,
        )
        val tank = bar.copy(id = "tank", bounds = bar.bounds.copy(y = .55f), scaleRange = DashboardScaleRange(0f, 45f))
        val catalog = SensorPresentationCatalog()
        compose.setContent {
            SecuComposeTheme {
                DashboardCanvas(
                    DashboardLayout(listOf(bar, tank)), catalog, GaugeDialRenderer(), barRenderer, Modifier.fillMaxSize(),
                    telemetry = DashboardTelemetry(SensorsPacket(ftls = 45f), Connected),
                )
            }
        }
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val unit = context.getString(catalog.gauge(GaugeType.FUEL_LEVEL).units)
        val reading = catalog.formatValue(GaugeType.FUEL_LEVEL, 45f)
        compose.onAllNodes(hasText("$reading $unit"), useUnmergedTree = true).assertCountEquals(2)
        for (item in listOf(bar, tank)) {
            val image = compose.onNodeWithTag("dashboard-element-${item.id}").captureToImage().asAndroidBitmap()
            val filled = (0 until image.height).any { image.getPixel(image.width * 9 / 10, it) == android.graphics.Color.RED }
            assertEquals(item == tank, filled)
        }
    }

    @OptIn(ExperimentalTestApi::class)
    @Test
    fun twelveSparklinesFitBothOrientationsAndDisappearOnDisconnect() {
        val items = List(12) { i ->
            DashboardElement("spark$i", DashboardKind.Value, DashboardBounds(i % 3 / 3f, i / 3 * .25f, .333f, .25f),
                gauge = GaugeType.VOLTAGE, fontSize = 16f, sparkline = DashboardSparkline(
                    style = SparklineStyle.entries[i % 3], placement = SparklinePlacement.entries[i / 3 % 2],
                    historySeconds = 60, opacity = 100, lineWidth = 3f, color = 0xffff00ff))
        }
        val trace = List(601) { SensorChartSample(it * 100L, 10f + (it % 100) / 25f) }
        val window = requireNotNull(items.first().traceWindow)
        val layout = DashboardLayout(items)
        val catalog = SensorPresentationCatalog()
        val dial = GaugeDialRenderer()
        var size by mutableStateOf(DpSize(360.dp, 800.dp))
        var state by mutableStateOf(DashboardTelemetry(SensorsPacket(voltage = 10f), Connected,
            averages = mapOf(window to DashboardAverage(10f, trace))))
        compose.setContent {
            DeviceConfigurationOverride(DeviceConfigurationOverride.ForcedSize(size)) {
                SecuComposeTheme { DashboardCanvas(layout, catalog, dial, barRenderer, Modifier.fillMaxSize(), telemetry = state) }
            }
        }
        fun checkPlots(expected: Boolean) {
            val bitmap = compose.onRoot().captureToImage().asAndroidBitmap()
            for (item in items) {
                val bounds = compose.onNodeWithTag("dashboard-element-${item.id}").fetchSemanticsNode().boundsInRoot
                val width = bounds.width.toInt()
                val pixels = IntArray(width * bounds.height.toInt())
                bitmap.getPixels(pixels, 0, width, bounds.left.toInt(), bounds.top.toInt(), width, bounds.height.toInt())
                assertEquals("$size ${item.id}", expected, android.graphics.Color.MAGENTA in pixels)
            }
        }
        for (windowSize in listOf(size, DpSize(800.dp, 360.dp), DpSize(800.dp, 1280.dp), DpSize(1280.dp, 800.dp))) {
            compose.runOnIdle { size = windowSize }
            checkPlots(true)
        }
        compose.runOnIdle { state = DashboardTelemetry(connection = Disconnected) }
        checkPlots(false)
    }

    @Test
    fun numericPropertiesSelectAverageAndRoundingIndependently() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val catalog = SensorPresentationCatalog()
        val renderer = GaugeDialRenderer()
        var item by mutableStateOf(DashboardElement("rpm", DashboardKind.Value, DashboardBounds(0f, 0f, 1f, 1f),
            gauge = GaugeType.RPM))
        compose.setContent {
            SecuComposeTheme {
                Box(Modifier.fillMaxSize()) {
                    DashboardProperties(
                        item, null, null, false, 0, {}, catalog, renderer, barRenderer,
                        org.secu3.android.models.InjectionTimingMode.Default, false, { item = it },
                        {}, {}, {}, {}, {}, {}, {}, {},
                    )
                }
            }
        }
        fun choose(label: Int, option: String) {
            compose.onNodeWithText(context.getString(label)).performScrollTo().performClick()
            compose.onNodeWithText(option).performScrollTo().assertIsDisplayed().performClick()
        }
        choose(org.secu3.android.R.string.dashboard_editor_average, "2 " + context.getString(org.secu3.android.R.string.units_sec))
        choose(org.secu3.android.R.string.dashboard_editor_rounding_step, "50")
        compose.runOnIdle {
            assertEquals(2000, item.averageMillis)
            assertEquals(50f, item.roundingStep)
        }
        compose.onNodeWithTag("dashboard-spark").performScrollTo().performClick()
        compose.runOnIdle { assertEquals(DashboardSparkline(), item.sparkline) }
        choose(R.string.dashboard_spark_scale, context.getString(R.string.dashboard_spark_custom))
        compose.onNodeWithTag("dashboard-scale").performScrollTo().performClick()
        compose.onNodeWithTag("dashboard-scale-max").performTextReplacement("8500")
        compose.onNodeWithTag("dashboard-scale-apply").performClick()
        compose.runOnIdle {
            assertEquals(8500f, item.sparkline?.range?.max)
            assertEquals(null, item.scaleRange)
        }
        compose.onNodeWithTag("dashboard-spark").performScrollTo().performClick()
        compose.runOnIdle { assertEquals(null, item.sparkline) }
    }

    @Test
    fun rpmReadoutsUseIndependentProcessingOnTheSameCanvas() {
        val raw = DashboardElement("rpm", DashboardKind.Value, DashboardBounds(0f, 0f, .5f, .5f), gauge = GaugeType.RPM)
        val processed = raw.copy(id = "average", bounds = raw.bounds.copy(x = .5f), averageMillis = 300, roundingStep = 50f)
        val layout = DashboardLayout(listOf(raw, processed))
        val telemetry = DashboardTelemetry(SensorsPacket(rpm = 941), Connected,
            averages = mapOf(requireNotNull(processed.window) to org.secu3.android.domain.dashboard.DashboardAverage(823f, emptyList())))
        compose.setContent {
            SecuComposeTheme {
                DashboardCanvas(layout, SensorPresentationCatalog(), GaugeDialRenderer(), barRenderer, Modifier.fillMaxSize(), telemetry = telemetry)
            }
        }
        compose.onNodeWithText("941").assertIsDisplayed()
        compose.onNodeWithText("800").assertIsDisplayed()
    }

    @Test
    fun changingScaleAndErrorBindingAreSeparateUndoableEdits() = runBlocking {
        val app = InstrumentationRegistry.getInstrumentation().targetContext
        val directory = Files.createTempDirectory(app.cacheDir.toPath(), "scale-editor").toFile()
        val context = object : ContextWrapper(app) {
            override fun getCacheDir() = directory
            override fun getFilesDir() = directory
        }
        val fixture = IsolatedUserPrefs(context, "scale")
        try {
            val editor = DashboardEditorViewModel(
                DashboardLayoutRepository(fixture.dataStore, context),
                SavedStateHandle(mapOf(DASHBOARD_DESIGN_ID_ARGUMENT to DashboardLayoutRepository.DEFAULT_DESIGN_ID)),
                SensorPresentationCatalog(), GaugeDialRenderer(), barRenderer,
            )
            val original = withTimeout(5000) { editor.state.first { it.layout != null }.layout!! }
            val dial = original.elements.first { it.kind == DashboardKind.Dial }
            val error = dial.withCondition(errorBit = 11)
            val updated = error.copy(scaleRange = DashboardScaleRange(0f, 45f), averageMillis = 300, roundingStep = 5f)
            compose.runOnIdle {
                editor.change(error)
                editor.undo()
                assertEquals(original, editor.state.value.layout)
                editor.redo()
                assertEquals(original.change(error), editor.state.value.layout)
                editor.change(updated)
                editor.undo()
                assertEquals(original.change(error), editor.state.value.layout)
                editor.redo()
                assertEquals(original.change(updated), editor.state.value.layout)
                val number = original.elements.first { it.kind == DashboardKind.Value }
                val withSpark = number.copy(sparkline = DashboardSparkline(historySeconds = 60))
                editor.change(withSpark)
                editor.undo()
                assertEquals(original.change(updated), editor.state.value.layout)
                editor.redo()
                assertEquals(original.change(updated).change(withSpark), editor.state.value.layout)
                editor.select(number.id)
                editor.duplicate()
                assertEquals(2, editor.state.value.layout!!.elements.count { it.sparkline == withSpark.sparkline })
            }
        } finally {
            fixture.close()
            directory.deleteRecursively()
        }
    }

    @Test
    fun scaleEditorValidatesAppliesAndRestoresDefaults() {
        val fuel = GaugeType.FUEL_LEVEL
        val defaults = GaugeScale(fuel, SensorPresentationCatalog().gauge(fuel))
        var bar by mutableStateOf(DashboardElement("bar", DashboardKind.Bar, DashboardBounds(0f, 0f, 1f, 1f), gauge = fuel))
        compose.setContent {
            SecuComposeTheme { DashboardScaleField(bar, defaults, "L") { bar = it } }
        }
        compose.onNodeWithTag("dashboard-scale").performClick()
        val apply = compose.onNodeWithTag("dashboard-scale-apply")
        val max = compose.onNodeWithTag("dashboard-scale-max")
        max.performScrollTo().performTextReplacement("0")
        apply.assertIsNotEnabled()
        compose.onNodeWithTag("dashboard-scale-min").performScrollTo().performTextReplacement("-1,5")
        max.performScrollTo().performTextReplacement("45")
        apply.performClick()
        compose.runOnIdle { assertEquals(DashboardScaleRange(-1.5f, 45f), bar.scaleRange) }
        compose.onNodeWithTag("dashboard-scale").performClick()
        compose.onNodeWithTag("dashboard-scale-reset").performScrollTo().performClick()
        apply.performClick()
        compose.runOnIdle { assertEquals(null, bar.scaleRange) }
    }

    @Test
    fun barsAndGraphsShowOnlyReadingsUnlessACaptionIsAdded() {
        val catalog = SensorPresentationCatalog()
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val rpm = catalog.gauge(GaugeType.RPM)
        val title = context.getString(rpm.title)
        val unit = context.getString(rpm.units)
        val bar = DashboardElement("bar", DashboardKind.Bar, DashboardBounds(.1f, .1f, .8f, .2f), gauge = GaugeType.RPM)
        val graph = bar.copy(id = "graph", kind = DashboardKind.Graph, bounds = DashboardBounds(.1f, .4f, .8f, .3f))
        val caption = bar.copy(id = "caption", kind = DashboardKind.Caption, bounds = DashboardBounds(.1f, .8f, .8f, .2f))
        var preview by mutableStateOf<DashboardCondition?>(null)
        compose.setContent {
            SecuComposeTheme {
                DashboardCanvas(
                    DashboardLayout(listOf(bar, graph, caption)), catalog, GaugeDialRenderer(), barRenderer, Modifier.fillMaxSize(),
                    telemetry = DashboardTelemetry(SensorsPacket(rpm = 0), Connected), preview = preview,
                )
            }
        }
        for ((condition, value) in listOf(null to 0f, DashboardCondition.Active to 3360f)) {
            compose.runOnIdle { preview = condition }
            compose.onAllNodes(hasText(title), useUnmergedTree = true).assertCountEquals(1)
            val reading = catalog.formatValue(GaugeType.RPM, value)
            compose.onAllNodes(hasText("$reading $unit".trim()), useUnmergedTree = true).assertCountEquals(2)
        }
    }

    @Test
    fun analogDialsExposeReadingsWithoutNumericFootersInBothThemes() {
        var dark by mutableStateOf(false)
        var preview by mutableStateOf(DashboardCondition.Active)
        val dials = DashboardGaugeStyle.entries.mapIndexed { index, style ->
            DashboardElement(
                style.name, DashboardKind.Dial,
                DashboardBounds(index % 3 / 3f, index / 3 * .43f, 1f / 3f, .43f),
                gauge = GaugeType.RPM, gaugeStyle = style, showDialTitle = false, fontSize = 25f, unitFontSize = 10f,
            )
        }
        val bar = DashboardElement("bar", DashboardKind.Bar, DashboardBounds(.1f, .86f, .8f, .14f),
            gauge = GaugeType.VOLTAGE, fontSize = 10f, labelFontSize = 9f)
        val catalog = SensorPresentationCatalog()
        val renderer = GaugeDialRenderer()
        compose.setContent {
            SecuComposeTheme(dark) {
                DashboardCanvas(DashboardLayout(dials + bar), catalog, renderer, barRenderer,
                    Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface), preview = preview)
            }
        }
        for (theme in listOf(false, true)) {
            compose.runOnIdle { dark = theme }
            val reading = catalog.formatValue(GaugeType.RPM, 3360f)
            val context = InstrumentationRegistry.getInstrumentation().targetContext
            val units = context.getString(catalog.gauge(GaugeType.RPM).units)
            compose.onAllNodes(hasText(reading), useUnmergedTree = true).assertCountEquals(4)
            compose.onAllNodes(
                SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "$reading $units"),
                useUnmergedTree = true,
            ).assertCountEquals(2)
            if (InstrumentationRegistry.getArguments().getString("captureDesignScreenshots") == "true") {
                val bitmap = compose.onRoot().captureToImage().asAndroidBitmap()
                val cache = InstrumentationRegistry.getInstrumentation().targetContext.cacheDir
                File(cache, "dials-dark-$theme.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
            }
        }
        compose.runOnIdle { preview = DashboardCondition.Unavailable }
        compose.onAllNodes(hasText("—"), useUnmergedTree = true).assertCountEquals(4)
    }

    @Test
    fun safetyIconVisibilityIsEditableWithoutAffectingOtherElements() {
        var preview by mutableStateOf<DashboardCondition?>(DashboardCondition.Active)
        val icon = DashboardElement(
            "ce", DashboardKind.Icon, DashboardBounds(.1f, .1f, .1f, .1f),
            indicator = IndicatorType.CHECK_ENGINE, inactive = DashboardAppearance(visible = false),
        )
        val value = DashboardElement("number", DashboardKind.Value, DashboardBounds(.4f, .4f, .2f, .2f), gauge = GaugeType.RPM)
        val layout = DashboardLayout(listOf(icon, value))
        compose.setContent {
            SecuComposeTheme {
                DashboardCanvas(layout, SensorPresentationCatalog(), GaugeDialRenderer(), barRenderer, Modifier.fillMaxSize(), preview = preview)
            }
        }
        val before = compose.onNodeWithTag("dashboard-element-number").fetchSemanticsNode().boundsInRoot
        compose.onAllNodes(hasTestTag("dashboard-element-ce")).assertCountEquals(1)
        compose.runOnIdle { preview = DashboardCondition.Inactive }
        compose.onAllNodes(hasTestTag("dashboard-element-ce")).assertCountEquals(0)
        assertEquals(before, compose.onNodeWithTag("dashboard-element-number").fetchSemanticsNode().boundsInRoot)
        compose.runOnIdle { preview = DashboardCondition.Unavailable }
        compose.onNodeWithText("—").assertExists()
    }

    @Test
    fun movingResizingAndPinchingKeepTextSize() {
        val text = DashboardElement("text", DashboardKind.Text, DashboardBounds(.25f, .25f, .4f, .4f), text = "Test")
        var layout by mutableStateOf(DashboardLayout(listOf(text)))
        var selected by mutableStateOf(setOf(text.id))
        var editCount = 0
        compose.setContent {
            SecuComposeTheme {
                Box(Modifier.fillMaxSize()) {
                    DashboardCanvas(
                        layout, SensorPresentationCatalog(), GaugeDialRenderer(), barRenderer, Modifier.fillMaxSize(),
                        preview = DashboardCondition.Active, selection = selected,
                        onSelect = { selected = setOfNotNull(it) },
                        onEditElement = { editCount++ },
                        onTransform = { _, bounds -> layout = layout.change(layout.elements.single().copy(bounds = bounds)) },
                    )
                }
            }
        }
        val canvas = compose.onNodeWithTag("dashboard-canvas")
        canvas.performTouchInput {
            swipe(Offset(width * .4f, height * .4f), Offset(width * .5f, height * .46f))
        }
        lateinit var moved: DashboardBounds
        compose.runOnIdle {
            moved = layout.elements.single().bounds
            assertTrue(moved.x > text.bounds.x)
            assertTrue(moved.y > text.bounds.y)
        }
        canvas.performTouchInput {
            val handle = Offset(width * (moved.x + moved.width) - 2f, height * (moved.y + moved.height) - 2f)
            swipe(handle, handle + Offset(width * .09f, height * .04f))
        }
        lateinit var resized: DashboardBounds
        compose.runOnIdle {
            resized = layout.elements.single().bounds
            assertTrue(resized.width > moved.width)
            assertTrue(resized.height > moved.height)
        }
        canvas.performTouchInput {
            val center = Offset(width * (resized.x + resized.width / 2f), height * (resized.y + resized.height / 2f))
            val inner = Offset(width * .05f, 0f)
            val outer = inner * 1.15f
            pinch(center - inner, center - outer, center + inner, center + outer)
        }
        compose.runOnIdle {
            val updated = layout.elements.single()
            assertTrue(updated.bounds.width > resized.width)
            assertEquals(resized.width / resized.height, updated.bounds.width / updated.bounds.height, .015f)
            assertEquals(text.fontSize, updated.fontSize)
            assertEquals(0, editCount)
        }
    }

    @Test
    fun draggingASelectedDialEdgeKeepsTheOppositeEdgeInPlace() {
        val dial = DashboardElement("dial", DashboardKind.Dial, DashboardBounds(.22f, .24f, .52f, .50f), gauge = GaugeType.RPM)
        var layout by mutableStateOf(DashboardLayout(listOf(dial)))
        var selection by mutableStateOf(emptySet<String>())
        var snap by mutableStateOf(false)
        compose.setContent {
            SecuComposeTheme {
                DashboardCanvas(
                    layout, SensorPresentationCatalog(), GaugeDialRenderer(), barRenderer, Modifier.fillMaxSize(),
                    selection = selection, onSelect = { selection = setOfNotNull(it) }, snap = snap,
                    onEditElement = {},
                    onTransform = { _, bounds -> layout = layout.change(dial.copy(bounds = bounds)) },
                )
            }
        }
        val canvas = compose.onNodeWithTag("dashboard-canvas")
        canvas.performTouchInput { click(Offset(width * .48f, height * .49f)) }
        compose.runOnIdle { assertEquals(setOf(dial.id), selection) }

        val drags = listOf(
            Triple(Offset(.74f, .49f), Offset(.62f, .56f), DashboardBounds(.22f, .24f, .40f, .50f)),
            Triple(Offset(.22f, .49f), Offset(.287f, .42f), DashboardBounds(.30f, .24f, .32f, .50f)),
            Triple(Offset(.46f, .24f), Offset(.52f, .32f), DashboardBounds(.30f, .30f, .32f, .44f)),
            Triple(Offset(.46f, .74f), Offset(.42f, .56f), DashboardBounds(.30f, .30f, .32f, .25f)),
        )
        for ((index, drag) in drags.withIndex()) {
            if (index == 1) compose.runOnIdle { snap = true }
            val (from, to, expected) = drag
            canvas.performTouchInput {
                swipe(Offset(width * from.x, height * from.y), Offset(width * to.x, height * to.y))
            }
            compose.runOnIdle {
                val actual = layout.elements.single().bounds
                assertEquals(expected.x, actual.x, .005f)
                assertEquals(expected.y, actual.y, .005f)
                assertEquals(expected.width, actual.width, .005f)
                assertEquals(expected.height, actual.height, .005f)
            }
        }
    }

    @Test
    fun guidesAlignWithVisibleSiblingsBetweenGridLinesAndReleaseWhenDraggedAway() {
        val moving = DashboardElement("moving", DashboardKind.Text, DashboardBounds(.10f, .10f, .14f, .14f))
        val row = moving.copy(id = "row", bounds = moving.bounds.copy(x = .70f, y = .373f))
        val column = moving.copy(id = "column", bounds = moving.bounds.copy(x = .337f, y = .72f))
        val hidden = moving.copy(
            id = "hidden", bounds = moving.bounds.copy(x = .340f, y = .376f),
            indicator = IndicatorType.THROTTLE, inactive = DashboardAppearance(visible = false),
        )
        val initial = DashboardLayout(listOf(moving, row, column, hidden))
        var layout by mutableStateOf(initial)
        var guides by mutableStateOf(true)
        compose.setContent {
            SecuComposeTheme {
                DashboardCanvas(
                    layout, SensorPresentationCatalog(), GaugeDialRenderer(), barRenderer, Modifier.fillMaxSize(),
                    preview = DashboardCondition.Inactive, onSelect = {}, snap = true, guides = guides,
                    onTransform = { _, bounds -> layout = layout.change(moving.copy(bounds = bounds)) },
                )
            }
        }
        val canvas = compose.onNodeWithTag("dashboard-canvas")
        val lines = compose.onNodeWithTag("dashboard-alignment-guides")
        fun assertPosition(x: Float, y: Float) = compose.runOnIdle {
            val bounds = layout.elements.single { it.id == moving.id }.bounds
            assertEquals(x, bounds.x, .001f)
            assertEquals(y, bounds.y, .001f)
        }
        canvas.performTouchInput {
            down(Offset(width * .17f, height * .17f))
            moveTo(Offset(width * .410f, height * .446f))
        }
        assertPosition(.337f, .373f)
        lines.assertIsDisplayed()
        canvas.performTouchInput { moveTo(Offset(width * .57f, height * .57f)) }
        assertPosition(.50f, .50f)
        lines.assertDoesNotExist()
        canvas.performTouchInput {
            moveTo(Offset(width * .410f, height * .446f))
            up()
        }
        assertPosition(.337f, .373f)
        lines.assertDoesNotExist()

        compose.runOnIdle {
            layout = initial
            guides = false
        }
        canvas.performTouchInput {
            swipe(Offset(width * .17f, height * .17f), Offset(width * .410f, height * .446f))
        }
        assertPosition(.35f, .40f)
        lines.assertDoesNotExist()
    }

    @Test
    fun frameGuidesAndResizeShowMeasurementsAndKeepOppositeEdgesFixed() {
        val b = DashboardBounds(.12f, .14f, .2f, .2f)
        val moving = DashboardElement("moving", DashboardKind.Text, b)
        val sibling = moving.copy(id = "other", bounds = DashboardBounds(.733f, .71f, .2f, .2f))
        var layout by mutableStateOf(DashboardLayout(listOf(moving, sibling)))
        compose.setContent {
            SecuComposeTheme {
                DashboardCanvas(
                    layout, SensorPresentationCatalog(), GaugeDialRenderer(), barRenderer, Modifier.fillMaxSize(),
                    selection = setOf(moving.id), onSelect = {}, guides = true, snap = true,
                    onTransform = { _, bounds -> layout = layout.change(moving.copy(bounds = bounds)) },
                )
            }
        }
        val canvas = compose.onNodeWithTag("dashboard-canvas")
        val lines = compose.onNodeWithTag("dashboard-alignment-guides")
        val info = compose.onNodeWithTag("dashboard-transform-info")
        canvas.performTouchInput {
            down(Offset(width * .32f, height * .34f))
            moveTo(Offset(width * .735f, height * .502f))
        }
        lines.assertIsDisplayed()
        info.assertIsDisplayed()
        compose.runOnIdle {
            val resized = layout.elements.first().bounds
            assertEquals(b.x, resized.x, .0001f)
            assertEquals(b.y, resized.y, .0001f)
            assertEquals(.733f, resized.x + resized.width, .0001f)
            assertEquals(.5f, resized.y + resized.height, .0001f)
        }
        canvas.performTouchInput { up() }
        lines.assertDoesNotExist()
        info.assertDoesNotExist()
        compose.runOnIdle { layout = DashboardLayout(listOf(moving)) }
        canvas.performTouchInput {
            down(Offset(width * .22f, height * .24f))
            moveTo(Offset(width * .502f, height * .102f))
        }
        lines.assertIsDisplayed()
        compose.runOnIdle {
            val aligned = layout.elements.first().bounds
            assertEquals(.4f, aligned.x, .0001f)
            assertEquals(0f, aligned.y, .0001f)
        }
        canvas.performTouchInput { up() }
        info.assertDoesNotExist()
    }

    @Test
    fun guidesAlignCentersInThePaddedGroupFrame() {
        val group = DashboardElement(
            "group", DashboardKind.Group, DashboardBounds(.20f, .20f, .60f, .60f), padding = 16f,
        )
        val moving = DashboardElement(
            "moving", DashboardKind.Text, DashboardBounds(.10f, .10f, .24f, .20f), parentId = group.id,
        )
        val sibling = moving.copy(id = "sibling", bounds = DashboardBounds(.55f, .55f, .12f, .25f))
        val frame = group.contentBounds()
        val unrelated = moving.copy(
            id = "unrelated", parentId = null,
            bounds = moving.bounds.copy(x = .493f, y = .30f).inside(frame),
        )
        var layout by mutableStateOf(DashboardLayout(listOf(group, moving, sibling, unrelated)))
        compose.setContent {
            SecuComposeTheme {
                DashboardCanvas(
                    layout, SensorPresentationCatalog(), GaugeDialRenderer(), barRenderer, Modifier.fillMaxSize(),
                    selection = setOf(moving.id), onSelect = {}, guides = true,
                    onTransform = { id, bounds ->
                        val element = layout.elements.single { it.id == id }
                        layout = layout.change(element.copy(bounds = bounds))
                    },
                )
            }
        }
        compose.onNodeWithTag("dashboard-canvas").performTouchInput {
            val from = Offset(width * (frame.x + .22f * frame.width), height * (frame.y + .20f * frame.height))
            val to = Offset(width * (frame.x + .613f * frame.width), height * (frame.y + .40f * frame.height))
            swipe(from, to)
        }
        compose.runOnIdle {
            val bounds = layout.elements.single { it.id == moving.id }.bounds
            assertEquals(.49f, bounds.x, .001f)
            assertEquals(.30f, bounds.y, .003f)
            assertEquals(group, layout.elements.first())
        }
    }

    @Test
    fun selectsOnTapAndOpensElementActionsOnLongPress() {
        val element = DashboardElement("note", DashboardKind.Text, DashboardBounds(.2f, .2f, .4f, .4f), text = "Note")
        var selected by mutableStateOf(emptySet<String>())
        val edited = mutableListOf<String>()
        compose.setContent {
            SecuComposeTheme {
                DashboardCanvas(
                    DashboardLayout(listOf(element)), SensorPresentationCatalog(), GaugeDialRenderer(), barRenderer, Modifier.fillMaxSize(),
                    onSelect = { selected = setOfNotNull(it) }, selection = selected, onEditElement = { edited += it },
                )
            }
        }
        val canvas = compose.onNodeWithTag("dashboard-canvas")
        canvas.performTouchInput { click(Offset(width * .4f, height * .4f)) }
        compose.onNodeWithTag("dashboard-edit-element").assertExists()
        compose.runOnIdle { assertTrue(edited.isEmpty()) }
        canvas.performTouchInput { longClick(Offset(width * .4f, height * .4f)) }
        compose.runOnIdle { assertEquals(listOf(element.id), edited) }
    }

    @Test
    fun gearFootprintKeepsSmallElementsReachable() {
        val element = DashboardElement("note", DashboardKind.Text, DashboardBounds(.3f, .5f, .03f, .03f), text = "Note")
        var layout by mutableStateOf(DashboardLayout(listOf(element)))
        compose.setContent {
            SecuComposeTheme {
                Box(Modifier.fillMaxSize()) {
                    DashboardCanvas(
                        layout, SensorPresentationCatalog(), GaugeDialRenderer(), barRenderer, Modifier.fillMaxSize(),
                        onSelect = {}, protectedControl = dashboardControlPosition(),
                        onTransform = { _, bounds -> layout = layout.change(element.copy(bounds = bounds)) },
                    )
                    DashboardControls(onClick = {})
                }
            }
        }
        val canvas = compose.onNodeWithTag("dashboard-canvas")
        val origin = canvas.fetchSemanticsNode().boundsInRoot.topLeft
        val initial = compose.onNodeWithTag("dashboard-element-note").fetchSemanticsNode().boundsInRoot
        val gear = compose.onNodeWithTag("dashboard-controls").fetchSemanticsNode().boundsInRoot
        canvas.performTouchInput {
            swipe(Offset(width * .315f, height * .515f), gear.center - origin)
        }
        val moved = compose.onNodeWithTag("dashboard-element-note").fetchSemanticsNode().boundsInRoot
        assertTrue(moved.left > initial.left + 1f)
        assertFalse(gear.contains(moved.topLeft) && gear.contains(moved.bottomRight))
    }

    @Test
    fun limitEditorRejectsInvertedBoundsAndAppliesDecimalCommaOnce() {
        val reading = DashboardLayout.factory().elements.single { it.id == "coolant-value" }
        val changes = mutableListOf<DashboardElement>()
        compose.setContent {
            SecuComposeTheme {
                DashboardLimitField(reading, SensorPresentationCatalog(),
                    DashboardLayout.factory().elements.single { it.id == "coolant-icon" }) {
                    changes.add(it)
                }
            }
        }
        compose.onNodeWithTag("dashboard-limits").performClick()
        val high = compose.onNodeWithTag("dashboard-limit-High")
        high.performScrollTo().performTextReplacement("110")
        compose.onNodeWithTag("dashboard-limits-apply").assertIsNotEnabled()
        high.performTextReplacement("97,5")
        compose.onNodeWithTag("dashboard-limits-apply").performClick()
        compose.runOnIdle { assertEquals(97.5f, changes.single().limits?.rules?.first()?.threshold) }
    }

    @Test
    fun advancedLimitsValidateMarginsAndSaveOneCombinedChange() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val reading = DashboardLayout.factory().elements.single { it.id == "coolant-value" }
        val changes = mutableListOf<DashboardElement>()
        compose.setContent {
            SecuComposeTheme {
                DashboardLimitField(reading, SensorPresentationCatalog(), null) { changes.add(it) }
            }
        }
        compose.onNodeWithTag("dashboard-limits").performClick()
        compose.onNodeWithTag("alert-advanced").performScrollTo().performClick()
        val margin = compose.onNodeWithTag("alert-hysteresis")
        margin.performScrollTo().performTextReplacement("5")
        compose.onNodeWithTag("dashboard-limits-apply").assertIsNotEnabled()
        margin.performTextReplacement("1,5")
        fun choose(id: Int) = compose.onNodeWithText(context.getString(id)).performScrollTo().performClick()
        choose(R.string.dashboard_alert_condition)
        compose.onNodeWithText(context.getString(R.string.dashboard_editor_sensor)).performClick()
        compose.onNodeWithTag("dashboard-limits-apply").assertIsNotEnabled()
        compose.onNodeWithTag("alert-threshold").performScrollTo().performTextReplacement("800")
        compose.onNodeWithTag("dashboard-limits-apply").performClick()
        compose.runOnIdle {
            val advanced = requireNotNull(changes.single().limits?.advanced)
            assertEquals(1.5f, advanced.hysteresis)
            assertEquals(800f, advanced.condition?.threshold)
            assertEquals(GaugeType.RPM, advanced.condition?.source?.gauge)
        }
    }

    @Test
    fun dialLimitsReplaceFactoryZonesAndResetAcrossStyles() {
        val warning = 0xffff00ffL
        val critical = 0xff00ffffL
        val normal = 0xff247447L
        val limits = DashboardLimits(listOf(
            DashboardLimit(DashboardBand.High, 100f, warning),
            DashboardLimit(DashboardBand.CriticalHigh, 140f, critical),
        ), highlightValue = false, highlightBackground = true)
        val speed = DashboardLayout.factory().elements.single { it.id == "right" }.copy(
            bounds = DashboardBounds(0f, 0f, 1f, 1f), limits = limits,
        )
        var dial by mutableStateOf(speed)
        var packet by mutableStateOf(SensorsPacket(speed = 60f))
        compose.setContent {
            SecuComposeTheme(false) {
                DashboardCanvas(
                    DashboardLayout(listOf(dial)), SensorPresentationCatalog(), GaugeDialRenderer(), barRenderer,
                    Modifier.fillMaxSize(), telemetry = DashboardTelemetry(packet, Connected),
                )
            }
        }
        fun image() = compose.onNodeWithTag("dashboard-element-right").captureToImage().asAndroidBitmap()
        fun contains(color: Long): Boolean {
            val bitmap = image()
            val pixels = IntArray(bitmap.width * bitmap.height)
            bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
            return color.toInt() in pixels
        }
        assertTrue(contains(normal))
        compose.runOnIdle { packet = SensorsPacket(speed = 99.9f) }
        assertFalse(contains(warning))
        compose.runOnIdle { packet = SensorsPacket(speed = 100f) }
        for (style in DashboardGaugeStyle.entries) {
            compose.runOnIdle { dial = speed.copy(gaugeStyle = style) }
            if (style == DashboardGaugeStyle.Classic) {
                val bitmap = image()
                assertEquals(warning.toInt(), bitmap.getPixel(bitmap.width / 2, bitmap.height / 2))
            } else {
                assertTrue(style.name, contains(warning))
            }
        }
        compose.runOnIdle {
            dial = speed
            packet = SensorsPacket(speed = 140f)
        }
        assertTrue(contains(critical))
        compose.runOnIdle {
            dial = speed.copy(limits = null)
            packet = SensorsPacket(speed = 60f)
        }
        assertFalse(contains(normal))
        compose.runOnIdle {
            dial = speed.copy(gauge = GaugeType.RPM, limits = DashboardLimits(listOf(
                DashboardLimit(DashboardBand.High, 5000f, warning),
            )))
            packet = SensorsPacket(rpm = 4000)
        }
        assertTrue(contains(normal))
        compose.runOnIdle { packet = SensorsPacket(rpm = 5000) }
        assertTrue(contains(warning))
    }

    @Test
    fun selectedCardMovesAsAGroupUntilATapSelectsItsValue() {
        val layout = DashboardLayout.factory()
        var selection by mutableStateOf(setOf("coolant"))
        var moved: String? = null
        compose.setContent {
            SecuComposeTheme {
                DashboardCanvas(
                    layout, SensorPresentationCatalog(), GaugeDialRenderer(), barRenderer, Modifier.fillMaxSize(),
                    selection = selection, onSelect = { selection = setOfNotNull(it) },
                    onTransform = { id, _ -> moved = id },
                )
            }
        }
        val canvas = compose.onNodeWithTag("dashboard-canvas")
        fun drag() = canvas.performTouchInput {
            swipe(Offset(width * .186f, height * .897f), Offset(width * .186f, height * .75f))
        }
        drag()
        compose.runOnIdle { assertEquals("coolant", moved) }
        canvas.performTouchInput { click(Offset(width * .186f, height * .897f)) }
        compose.runOnIdle { assertEquals(setOf("coolant-value"), selection) }
        drag()
        compose.runOnIdle { assertEquals("coolant-value", moved) }
    }

    @Test
    fun coolantAlertClearsOnDisconnectAndDoesNotAffectFuel() {
        val packet = SensorsPacket(temperature = 105f, ftls = 0f)
        var telemetry by mutableStateOf(DashboardTelemetry(packet, Connected))
        compose.setContent {
            SecuComposeTheme {
                DashboardCanvas(DashboardLayout.factory(), SensorPresentationCatalog(), GaugeDialRenderer(), barRenderer,
                    Modifier.fillMaxSize(), telemetry = telemetry)
            }
        }
        val alert = SemanticsMatcher.keyIsDefined(SemanticsProperties.StateDescription)
        val coolant = compose.onNodeWithTag("dashboard-element-coolant-value")
        coolant.assert(alert)
        compose.onNodeWithTag("dashboard-element-fuel-value").assert(!alert)
        compose.runOnIdle { telemetry = DashboardTelemetry() }
        coolant.assert(!alert)
    }

    @Test
    fun factoryRendersFuelAndGasModeWithoutDiagnosticSignals() {
        var telemetry by mutableStateOf(DashboardTelemetry(SensorsPacket(ftls = 17.5f), Connected))
        compose.setContent {
            SecuComposeTheme {
                DashboardCanvas(
                    DashboardLayout.factory(), SensorPresentationCatalog(), GaugeDialRenderer(), barRenderer,
                    Modifier.fillMaxSize(), telemetry = telemetry,
                )
            }
        }
        compose.onNodeWithTag("dashboard-element-coolant-icon").assertIsDisplayed()
        compose.onNodeWithTag("dashboard-element-voltage-icon").assertIsDisplayed()
        compose.onNodeWithTag("dashboard-element-fuel-icon").assertIsDisplayed()
        compose.onNode(hasAnyAncestor(hasTestTag("dashboard-element-fuel-value")) and hasText("17.5"), useUnmergedTree = true).assertIsDisplayed()
        compose.onNodeWithTag("dashboard-element-gas-valve").assertDoesNotExist()
        compose.runOnIdle {
            val flags = (1 shl 1) or (1 shl 2) or (1 shl 5) or (1 shl 8)
            telemetry = DashboardTelemetry(SensorsPacket(ftls = 17.5f, knockRetard = 2f, sensorsFlags = flags), Connected)
        }
        compose.onNodeWithTag("dashboard-element-gas-valve").assertIsDisplayed()
        for (id in listOf("throttle", "fan", "knock", "rev-limit", "load", "tps")) {
            compose.onNodeWithTag("dashboard-element-$id").assertDoesNotExist()
        }
        compose.onNodeWithTag("dashboard-element-fuel").assertIsDisplayed()
        compose.runOnIdle { telemetry = DashboardTelemetry() }
        compose.onNode(hasAnyAncestor(hasTestTag("dashboard-element-fuel-value")) and hasText("—"), useUnmergedTree = true).assertIsDisplayed()
        compose.onNodeWithTag("dashboard-element-gas-valve").assertDoesNotExist()
    }

    @Test
    fun activeWarningsCloseTheGapAndSelectionFollowsTheirRenderedPosition() {
        var layout by mutableStateOf(DashboardLayout.factory())
        val sample = SensorsPacket(voltage = 13.8f, temperature = 85f, sensorsFlags = (1 shl 4) or (1 shl 2))
        var telemetry by mutableStateOf(DashboardTelemetry(sample, Connected))
        var selection by mutableStateOf(emptySet<String>())
        val edited = mutableListOf<String>()
        compose.setContent {
            SecuComposeTheme {
                DashboardCanvas(
                    layout, SensorPresentationCatalog(), GaugeDialRenderer(), barRenderer, Modifier.fillMaxSize(),
                    telemetry = telemetry, selection = selection, onSelect = { selection = setOfNotNull(it) },
                    onEditElement = { edited += it },
                    onTransform = { id, bounds ->
                        layout = layout.change(layout.elements.single { it.id == id }.copy(bounds = bounds))
                    },
                )
            }
        }
        val canvas = compose.onNodeWithTag("dashboard-canvas")
        val group = compose.onNodeWithTag("dashboard-element-warnings").fetchSemanticsNode().boundsInRoot
        val engine = compose.onNodeWithTag("dashboard-element-check-engine").fetchSemanticsNode().boundsInRoot
        val gasMode = compose.onNodeWithTag("dashboard-element-gas-valve")
        val initial = gasMode.fetchSemanticsNode().boundsInRoot
        assertEquals(engine.right + group.width * .01f, initial.left, 2f)
        assertEquals(engine.top, initial.top, 1f)
        compose.onNodeWithTag("dashboard-element-oil").assertDoesNotExist()
        compose.onNodeWithTag("dashboard-element-lock").assertDoesNotExist()

        compose.runOnIdle {
            telemetry = DashboardTelemetry(sample.copy(sensorsFlags = 1 shl 2), Connected)
        }
        val connection = compose.onNodeWithTag("dashboard-element-connection").fetchSemanticsNode().boundsInRoot
        val moved = gasMode.fetchSemanticsNode().boundsInRoot
        assertTrue(moved.left < initial.left)
        assertEquals(connection.right + group.width * .01f, moved.left, 2f)

        val origin = canvas.fetchSemanticsNode().boundsInRoot.topLeft
        canvas.performTouchInput { click(moved.center - origin) }
        compose.runOnIdle { assertEquals(setOf("gas-valve"), selection) }
        canvas.performTouchInput { longClick(connection.center - origin) }
        compose.runOnIdle { assertEquals(listOf("connection"), edited) }
        canvas.performTouchInput {
            swipe(moved.center - origin, moved.center - origin + Offset(width * .03f, height * .04f))
        }
        compose.runOnIdle {
            assertEquals(setOf("warnings"), selection)
            assertTrue(layout.elements.single { it.id == "warnings" }.bounds.x > .035f)
        }
    }

    @Test
    fun focusedDashboardReceivesVolumeHoldThroughAndroidView() {
        lateinit var root: View
        var resets = 0
        val key = KeyEvent.KEYCODE_VOLUME_UP
        compose.setContent {
            root = LocalView.current.rootView
            Box(Modifier.fillMaxSize().tripResetKey(key) { resets++ })
        }
        compose.runOnIdle {
            val now = android.os.SystemClock.uptimeMillis()
            val down = now - 2200
            assertTrue(root.dispatchKeyEvent(KeyEvent(down, down, KeyEvent.ACTION_DOWN, key, 0)))
            assertTrue(root.dispatchKeyEvent(KeyEvent(down, now, KeyEvent.ACTION_UP, key, 0)))
            assertEquals(1, resets)
        }
    }

    @Test
    fun tripAndTotalReadingsCanShareTheCanvas() {
        val packet = SensorsPacket(distance = 1050f, cons_fuel = 94f, speed = 30f).apply { inj_ffd = 5f }
        val trip = TripState(startKm = 1000f, startLitres = 90f).at(packet, null)
        val telemetry = DashboardTelemetry(packet, Connected, trip = trip)
        val types = listOf(GaugeType.DISTANCE, GaugeType.CONSUMED_FUEL, GaugeType.FUEL_CONSUMPTION)
        val layout = DashboardLayout((types + types).mapIndexed { i, gauge ->
            DashboardElement("value-$i", DashboardKind.Value, DashboardBounds(.5f * (i / 3), .3f * (i % 3), .5f, .25f),
                gauge = gauge, trip = i >= 3)
        })
        compose.setContent {
            SecuComposeTheme {
                DashboardCanvas(layout, SensorPresentationCatalog(), GaugeDialRenderer(), barRenderer, Modifier.fillMaxSize(), telemetry = telemetry)
            }
        }
        for (text in listOf("1050.0", "94.000", "5.00", "50.0", "4.000", "8.00")) {
            compose.onNodeWithText(text).assertIsDisplayed()
        }
    }

    @Test
    fun liveValueDistinguishesZeroFromUnavailable() {
        var telemetry by mutableStateOf(DashboardTelemetry())
        val layout = DashboardLayout(listOf(
            DashboardElement("rpm", DashboardKind.Value, DashboardBounds(.1f, .1f, .5f, .3f), gauge = GaugeType.RPM),
        ))
        compose.setContent {
            SecuComposeTheme {
                DashboardCanvas(layout, SensorPresentationCatalog(), GaugeDialRenderer(), barRenderer, Modifier.fillMaxSize(), telemetry = telemetry)
            }
        }
        compose.onNodeWithText("—").assertExists()
        compose.runOnIdle { telemetry = DashboardTelemetry(SensorsPacket(rpm = 0), Connected) }
        compose.onNodeWithText("0").assertExists()
    }

    @Test
    fun errorPickerSearchesRestoresAndClearsTheSelectedInput() {
        val catalog = SensorPresentationCatalog()
        var layer by mutableStateOf(DashboardLayout().add(DashboardKind.Text, null).first.elements.single())
        compose.setContent {
            SecuComposeTheme { DashboardSourceField(catalog, false, layer) { layer = it } }
        }
        val field = compose.onNodeWithTag("dashboard-source-condition")
        field.performClick()
        compose.onNodeWithTag("dashboard-source-search").performTextReplacement("ADD_I1")
        val input = compose.onNodeWithTag("dashboard-source-CE_11")
        input.assertIsDisplayed().performClick()
        compose.runOnIdle { assertEquals(11, layer.errorBit) }
        field.performClick()
        input.assertIsDisplayed().assertIsSelected()
        compose.onNodeWithTag("dashboard-source-list").performScrollToIndex(0)
        compose.onNodeWithTag("dashboard-source-none").performClick()
        compose.runOnIdle { assertFalse(layer.hasCondition) }
    }

    @OptIn(ExperimentalTestApi::class)
    @Test
    fun packedErrorMessagesFollowTelemetryAndPreviewAcrossWindowSizes() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val title = context.resources.getStringArray(R.array.errors_ecu_errors_names)[11]
        val group = DashboardElement("group", DashboardKind.Group, DashboardBounds(0f, 0f, 1f, 1f), packVisibleChildren = true)
        val first = DashboardElement("first", DashboardKind.Text, DashboardBounds(0f, 0f, 1f, .25f),
            parentId = group.id, text = "Custom warning").withCondition(errorBit = 0)
        val second = first.copy(id = "second", kind = DashboardKind.Indicator, text = "", errorBit = 11)
        val layout = DashboardLayout(listOf(group, first, second))
        var mask by mutableStateOf(0)
        var preview by mutableStateOf<DashboardCondition?>(null)
        var window by mutableStateOf(DpSize(360.dp, 800.dp))
        compose.setContent {
            DeviceConfigurationOverride(DeviceConfigurationOverride.ForcedSize(window)) {
                SecuComposeTheme {
                    DashboardCanvas(layout, SensorPresentationCatalog(), GaugeDialRenderer(), barRenderer, Modifier.fillMaxSize(),
                        telemetry = DashboardTelemetry(SensorsPacket(), Connected, DashboardWarnings(mask)), preview = preview)
                }
            }
        }
        val custom = compose.onNodeWithText(first.text)
        val automatic = compose.onNodeWithText(title)
        for (size in listOf(window, DpSize(800.dp, 360.dp), DpSize(800.dp, 1280.dp), DpSize(1280.dp, 800.dp))) {
            compose.runOnIdle { window = size; mask = 1 or (1 shl 11) }
            custom.assertIsDisplayed()
            val top = automatic.assertIsDisplayed().fetchSemanticsNode().boundsInRoot.top
            compose.runOnIdle { mask = 1 shl 11 }
            custom.assertDoesNotExist()
            assertTrue(automatic.fetchSemanticsNode().boundsInRoot.top < top)
            compose.runOnIdle { mask = 0 }
            automatic.assertDoesNotExist()
        }
        for (state in DashboardCondition.entries) {
            compose.runOnIdle { preview = state }
            if (state == DashboardCondition.Active) custom.assertIsDisplayed() else custom.assertDoesNotExist()
        }
    }
}
