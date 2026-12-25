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
package org.secu3.android.ui.sensors

import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import android.graphics.Bitmap
import androidx.room.Room
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredHeight
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.Density
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.click
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.performSemanticsAction
import androidx.test.platform.app.InstrumentationRegistry
import android.content.res.Configuration
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import kotlinx.coroutines.runBlocking
import java.util.Locale
import org.secu3.android.R
import org.secu3.android.models.SensorGaugeStyle
import org.secu3.android.db.AppDatabase
import org.secu3.android.db.models.GaugeState
import org.secu3.android.db.models.IndicatorState
import org.secu3.android.ui.compose.SecuComposeTheme
import org.secu3.android.ui.sensors.models.GaugeItem
import org.secu3.android.ui.sensors.models.GaugeScale
import org.secu3.android.ui.sensors.models.SensorPresentationCatalog
import org.secu3.android.models.sensors.GaugeType
import org.secu3.android.ui.sensors.models.IndicatorItem
import org.secu3.android.models.sensors.IndicatorType

class SensorsScreenTest {
    private val presentationCatalog = SensorPresentationCatalog()
    private val renderer = GaugeDialRenderer()
    private val tickFormattingScale = GaugeScale(GaugeType.ADD1, presentationCatalog.gauge(GaugeType.ADD1))
    @get:Rule val compose = createComposeRule()
    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    @Test fun renameTargetsTheSelectedCardAndSupportsCancelAndReset() {
        var cards by mutableStateOf(listOf(
            GaugeItem(GaugeState(1, GaugeType.RPM, 0, isNumericView = true), "1150"),
            GaugeItem(GaugeState(2, GaugeType.RPM, 1, isChart = true), "1150"),
        ))
        var indicator by mutableStateOf(IndicatorState(1, IndicatorType.UNIV_OUT2, 0))
        compose.setContent {
            SecuComposeTheme {
                SensorsScreen(
                    cards, listOf(IndicatorItem(indicator, true)), null, null, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {},
                    presentationCatalog = presentationCatalog, renderer = renderer,
                    onRenameGauge = { id, name ->
                        cards = cards.map { if (it.state.id == id) it.copy(state = it.state.copy(customName = name)) else it }
                    },
                    onRenameIndicator = { id, name ->
                        assertEquals(indicator.id, id)
                        indicator = indicator.copy(customName = name.ifEmpty { null })
                    },
                )
            }
        }
        fun open(tag: String) {
            compose.onNodeWithTag(tag).performScrollTo().performClick()
            compose.onNodeWithText(context.getString(R.string.sensor_rename)).performClick()
        }
        fun save() = compose.onNodeWithText(context.getString(R.string.save)).performClick()
        for ((tag, name) in listOf("gauge-RPM" to "Engine", "sensor-chart-card-RPM" to "History", "indicator-UNIV_OUT2" to "Heater")) {
            open(tag)
            compose.onNode(hasSetTextAction()).performTextReplacement(name)
            save()
            compose.onNodeWithTag(tag).assertTextContains(name)
        }
        open("indicator-UNIV_OUT2")
        compose.onNodeWithText(context.getString(R.string.sensor_restore_name)).performClick()
        compose.onNodeWithText(context.getString(android.R.string.cancel)).performClick()
        compose.onNodeWithTag("indicator-UNIV_OUT2").assertTextContains("Heater")
        open("indicator-UNIV_OUT2")
        compose.onNodeWithText(context.getString(R.string.sensor_restore_name)).performClick()
        save()
        compose.onNodeWithTag("indicator-UNIV_OUT2").assertTextContains(
            context.getString(presentationCatalog.indicatorTitle(IndicatorType.UNIV_OUT2)),
        )
    }

    @Test fun modernDialLabelsUseReadableActualTickValuesWithoutClippingOrOverlap() {
        val density = Density(compose.density.density, fontScale = 1f)
        val types = listOf(GaugeType.RPM, GaugeType.TPS_DOT)
        for (type in types) {
            val measured = renderer.measureNewGaugeDial(GaugeScale(type, presentationCatalog.gauge(type)), 102.dp, density, 14.dp)
            val labels = measured.labels
            val indices = labels.map { it.index }
            val scale = GaugeScale(type, presentationCatalog.gauge(type))
            val faceRadius = with(density) { measured.faceRadius.toPx() }
            val halfStroke = with(density) { 2.5.dp.toPx() }
            val bandGap = with(density) { 3.dp.toPx() }
            val maxLabelCenterX = with(density) { 102.dp.toPx() / 2f + 14.dp.toPx() - 2.dp.toPx() }
            val labelGap = with(density) { 3.dp.toPx() }
            assertTrue("${type.name} should retain labels", labels.isNotEmpty())
            assertTrue("${type.name} should retain a readable central value", measured.faceRadius >= (18.5.dp + 32.dp / kotlin.math.sqrt(2f)))
            assertTrue("${type.name} labels stay at least 10sp", measured.labelTextSizePx >= with(density) { 10.sp.toPx() })
            assertTrue("${type.name} labels stay at or below 12sp", measured.labelTextSizePx <= with(density) { 12.sp.toPx() })
            assertEquals("${type.name} min endpoint", 0, indices.first())
            assertEquals("${type.name} max endpoint", presentationCatalog.gauge(type).tickCount - 1, indices.last())
            assertTrue("${type.name} should include intermediate values", labels.size >= 5)
            assertEquals("${type.name} should not repeat rounded labels", labels.size, labels.map { it.text }.distinct().size)
            assertTrue("${type.name} tick labels should be integers", labels.all { !it.text.contains('.') && !it.text.contains(',') })
            if (type == GaugeType.RPM) {
                assertEquals((0..16 step 2).toList(), indices)
                assertEquals((0..80 step 10).map { it.toString() }, labels.map { it.text })
                assertEquals("×100", scale.multiplierLabel)
                assertTrue("RPM labels should cover both sides of the arc", labels.any { it.centerX < -faceRadius / 2f } && labels.any { it.centerX > faceRadius / 2f })
            } else {
                assertTrue("${type.name} should cover both sides", labels.any { it.tick.fraction in 0.1f..0.4f } && labels.any { it.tick.fraction in 0.6f..0.9f })
                assertTrue("${type.name} should retain its midpoint", indices.contains((presentationCatalog.gauge(type).tickCount - 1) / 2))
            }
            labels.forEach { label ->
                val expectedFraction = label.index.toFloat() / (presentationCatalog.gauge(type).tickCount - 1)
                val expected = presentationCatalog.gauge(type).minValue + (presentationCatalog.gauge(type).maxValue - presentationCatalog.gauge(type).minValue) * expectedFraction
                assertEquals(expected, label.value, .001f)
                assertEquals(scale.format(label.tick), label.text)
                assertTrue("${type.name} label ${label.text} should fit the card overflow", kotlin.math.abs(label.centerX) + label.width / 2f <= maxLabelCenterX)
                val angle = Math.toRadians(135.0 + 270.0 * expectedFraction)
                val projectedHalfExtent = kotlin.math.abs(kotlin.math.cos(angle).toFloat()) * label.width / 2f +
                    kotlin.math.abs(kotlin.math.sin(angle).toFloat()) * label.height / 2f
                val labelRadius = kotlin.math.hypot(label.centerX, label.centerY)
                assertTrue("${type.name} label ${label.text} should clear the range band", labelRadius - projectedHalfExtent >= faceRadius + halfStroke + bandGap - 1f)
            }
            for (first in labels.indices) for (second in first + 1 until labels.size) {
                val one = labels[first]
                val two = labels[second]
                val clearX = kotlin.math.abs(one.centerX - two.centerX) >= (one.width + two.width) / 2f + labelGap
                val clearY = kotlin.math.abs(one.centerY - two.centerY) >= (one.height + two.height) / 2f + labelGap
                assertTrue("${type.name} labels ${one.text} and ${two.text} overlap", clearX || clearY)
            }
        }

        val spaciousTpsDial = renderer.measureNewGaugeDial(
            GaugeScale(GaugeType.TPS_DOT, presentationCatalog.gauge(GaugeType.TPS_DOT)),
            240.dp,
            density,
            14.dp,
        )
        assertEquals(with(density) { 12.sp.toPx() }, spaciousTpsDial.labelTextSizePx, .01f)
    }

    @Test fun everyModernScaleFitsAtFontScaledMinimumGridWidth() {
        val largerFontDensity = Density(compose.density.density, fontScale = 1.3f)
        val width = 150.dp * 1.3f - 48.dp
        for (type in GaugeType.entries) {
            val scale = GaugeScale(type, presentationCatalog.gauge(type))
            val measured = renderer.measureNewGaugeDial(scale, width, largerFontDensity, 14.dp)
            assertTrue("${type.name} should retain labels around the arc", measured.labels.size >= 5)
            assertEquals(0, measured.labels.first().index)
            assertEquals(scale.ticks.lastIndex, measured.labels.last().index)
            val maxCenterX = with(largerFontDensity) { width.toPx() / 2f + 14.dp.toPx() - 2.dp.toPx() }
            val centerY = with(largerFontDensity) { measured.centerY.toPx() }
            val height = with(largerFontDensity) { measured.height.toPx() }
            measured.labels.forEach { label ->
                assertTrue("${type.name} ${label.text} should fit the grid width", kotlin.math.abs(label.centerX) + label.width / 2f <= maxCenterX)
                val top = centerY + label.centerY - label.height / 2f
                val bottom = centerY + label.centerY + label.height / 2f
                assertTrue("${type.name} ${label.text} should stay within measured height", top >= 0f && bottom <= height)
            }
            for (first in measured.labels.indices) for (second in first + 1 until measured.labels.size) {
                val one = measured.labels[first]
                val two = measured.labels[second]
                val clearX = kotlin.math.abs(one.centerX - two.centerX) >= (one.width + two.width) / 2f + with(largerFontDensity) { 3.dp.toPx() }
                val clearY = kotlin.math.abs(one.centerY - two.centerY) >= (one.height + two.height) / 2f + with(largerFontDensity) { 3.dp.toPx() }
                assertTrue("${type.name} labels ${one.text} and ${two.text} overlap", clearX || clearY)
            }
        }
    }

    @Test fun everyModernScaleFitsAtMinimumGridWidth() {
        val density = Density(compose.density.density, fontScale = 1f)
        val width = 150.dp - 48.dp
        for (type in GaugeType.entries) {
            val scale = GaugeScale(type, presentationCatalog.gauge(type))
            val measured = renderer.measureNewGaugeDial(scale, width, density, 14.dp)
            assertTrue("${type.name} should retain labels at 102dp; selected=${measured.labels.map { it.text }} size=${with(density) { measured.labelTextSizePx.toSp() }}", measured.labels.size >= 5)
            assertEquals("${type.name} min endpoint", 0, measured.labels.first().index)
            assertEquals("${type.name} max endpoint", scale.ticks.lastIndex, measured.labels.last().index)
            assertTrue("${type.name} should keep distinct integer labels", measured.labels.map { it.text }.distinct().size == measured.labels.size && measured.labels.all { it.text.toIntOrNull() != null })
            val maxCenterX = with(density) { width.toPx() / 2f + 14.dp.toPx() - 2.dp.toPx() }
            val centerY = with(density) { measured.centerY.toPx() }
            val height = with(density) { measured.height.toPx() }
            measured.labels.forEach { label ->
                assertTrue("${type.name} ${label.text} should fit the grid width", kotlin.math.abs(label.centerX) + label.width / 2f <= maxCenterX)
                val top = centerY + label.centerY - label.height / 2f
                val bottom = centerY + label.centerY + label.height / 2f
                assertTrue("${type.name} ${label.text} should stay within measured height", top >= 0f && bottom <= height)
            }
            for (first in measured.labels.indices) for (second in first + 1 until measured.labels.size) {
                val one = measured.labels[first]
                val two = measured.labels[second]
                val clearX = kotlin.math.abs(one.centerX - two.centerX) >= (one.width + two.width) / 2f + with(density) { 3.dp.toPx() }
                val clearY = kotlin.math.abs(one.centerY - two.centerY) >= (one.height + two.height) / 2f + with(density) { 3.dp.toPx() }
                assertTrue("${type.name} labels ${one.text} and ${two.text} overlap", clearX || clearY)
            }
        }
    }

    @Test fun rendersPersistedGaugeAndIndicatorValuesAndActiveState() {
        compose.setContent { SecuComposeTheme {
            SensorsScreen(
                listOf(GaugeItem(GaugeState(4, GaugeType.RPM, 0, true), "1234")),
                listOf(IndicatorItem(IndicatorState(2, IndicatorType.CHECK_ENGINE, 0), true), IndicatorItem(IndicatorState(3, IndicatorType.THROTTLE, 1), false)),
                null, null, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {},

                    presentationCatalog = presentationCatalog, renderer = renderer,
                )
        } }
        compose.onNodeWithTag("gauge-RPM").assertIsDisplayed()
        compose.onNodeWithText("1234").assertIsDisplayed()
        compose.onNodeWithTag("indicator-CHECK_ENGINE")
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, context.getString(R.string.sensors_status_accessibility_on)))
        compose.onNodeWithTag("indicator-THROTTLE")
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, context.getString(R.string.sensors_status_accessibility_off)))
        compose.onAllNodesWithText(context.getString(R.string.sensors_status_accessibility_on)).assertCountEquals(0)
        compose.onAllNodesWithText(context.getString(R.string.sensors_status_accessibility_off)).assertCountEquals(0)
    }

    @Test fun gaugeCardsPreserveRepositoryPrecisionAcrossNumericAndDialStyles() {
        val selectedStyle = mutableStateOf(SensorGaugeStyle.Current)
        val gauges = listOf(
            GaugeItem(GaugeState(1, GaugeType.ADD1, 0, true), "0.012"),
            GaugeItem(GaugeState(2, GaugeType.KNOCK_SIGNAL, 1, false), "0.012"),
            GaugeItem(GaugeState(3, GaugeType.INJ_PW, 2, false), "2.34"),
            GaugeItem(GaugeState(4, GaugeType.VEHICLE_SPEED, 3, false), "12.9"),
        )
        compose.setContent {
            SecuComposeTheme {
                SensorsScreen(
                    gauges = gauges,
                    indicators = emptyList(),
                    gaugeChoices = null,
                    indicatorChoices = null,
                    onAddGaugeRequest = {},
                    onAddIndicatorRequest = {},
                    onAddGauge = {},
                    onAddIndicator = {},
                    onGaugeChoicesConsumed = {},
                    onIndicatorChoicesConsumed = {},
                    onDeleteGauge = {},
                    onDeleteIndicator = {},
                    onUpdateGauge = {},
                    onReorderGauges = {},
                    onReorderIndicators = {},
                    gaugeStyle = selectedStyle.value,

                    presentationCatalog = presentationCatalog, renderer = renderer,
                )
            }
        }

        for (style in SensorGaugeStyle.entries) {
            compose.runOnIdle { selectedStyle.value = style }
            compose.waitForIdle()

            compose.onNodeWithTag("gauge-value-ADD1", useUnmergedTree = true).assertTextEquals("0.012")
            if (style == SensorGaugeStyle.Current) {
                compose.onAllNodesWithText("0.012").assertCountEquals(2)
                compose.onAllNodesWithText("2.34").assertCountEquals(1)
                compose.onAllNodesWithText("12.9").assertCountEquals(1)
            }

            assertDialDescription(GaugeType.KNOCK_SIGNAL, "0.012")
            assertDialDescription(GaugeType.INJ_PW, "2.34")
            assertDialDescription(GaugeType.VEHICLE_SPEED, "12.9")
        }
    }

    @Test fun indicatorColorsCommunicateStateInBothThemesWhileSemanticsRemainAvailable() {
        val darkTheme = mutableStateOf(false)
        val available = mutableStateOf(true)
        val active = mutableStateOf(true)
        compose.setContent {
            SecuComposeTheme(darkTheme = darkTheme.value) {
                SensorsScreen(
                    emptyList(),
                    listOf(IndicatorItem(IndicatorState(1, IndicatorType.CHECK_ENGINE, 0), active.value)),
                    null, null, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {},
                    dataAvailable = available.value,

                    presentationCatalog = presentationCatalog, renderer = renderer,
                )
            }
        }

        fun indicatorBackgroundColor(): Int {
            val bitmap = compose.onNodeWithTag("indicator-CHECK_ENGINE").captureToImage().asAndroidBitmap()
            val y = with(compose.density) { 10.dp.roundToPx() }.coerceIn(0, bitmap.height - 1)
            return bitmap.getPixel(bitmap.width / 2, y)
        }

        fun assertState(resource: Int) {
            compose.onNodeWithTag("indicator-CHECK_ENGINE")
                .assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, context.getString(resource)))
        }

        assertState(R.string.sensors_status_accessibility_on)
        val lightActive = indicatorBackgroundColor()
        compose.runOnIdle { active.value = false }
        compose.waitForIdle()
        assertState(R.string.sensors_status_accessibility_off)
        val lightInactive = indicatorBackgroundColor()
        compose.runOnIdle { available.value = false }
        compose.waitForIdle()
        assertState(R.string.sensors_status_accessibility_unavailable)
        val lightUnavailable = indicatorBackgroundColor()
        assertNotEquals("light active and inactive indicators need distinct colors", lightActive, lightInactive)
        assertNotEquals("light unavailable and inactive indicators need distinct colors", lightUnavailable, lightInactive)

        compose.runOnIdle {
            darkTheme.value = true
            available.value = true
            active.value = true
        }
        compose.waitForIdle()
        assertState(R.string.sensors_status_accessibility_on)
        val darkActive = indicatorBackgroundColor()
        compose.runOnIdle { active.value = false }
        compose.waitForIdle()
        assertState(R.string.sensors_status_accessibility_off)
        val darkInactive = indicatorBackgroundColor()
        compose.runOnIdle { available.value = false }
        compose.waitForIdle()
        assertState(R.string.sensors_status_accessibility_unavailable)
        val darkUnavailable = indicatorBackgroundColor()
        assertNotEquals("dark active and inactive indicators need distinct colors", darkActive, darkInactive)
        assertNotEquals("dark unavailable and inactive indicators need distinct colors", darkUnavailable, darkInactive)
        compose.onAllNodesWithText(context.getString(R.string.sensors_status_accessibility_on)).assertCountEquals(0)
        compose.onAllNodesWithText(context.getString(R.string.sensors_status_accessibility_off)).assertCountEquals(0)
        compose.onAllNodesWithText(context.getString(R.string.sensors_status_accessibility_unavailable)).assertCountEquals(0)
    }

    @Test fun darkThemeAndLargeFontKeepNumericReadoutsInsideTheCard() {
        val screenshotMode = mutableStateOf(false)
        compose.setContent {
            val fontDensity = LocalDensity.current.density
            SecuComposeTheme(darkTheme = screenshotMode.value) {
                CompositionLocalProvider(LocalDensity provides Density(fontDensity, 2f)) {
                    Box(Modifier.width(360.dp)) {
                        SensorsScreen(
                            gauges = listOf(
                                GaugeItem(GaugeState(1, GaugeType.RPM, 0, true), "1234"),
                                GaugeItem(GaugeState(2, GaugeType.VOLTAGE, 1, true), "12.4"),
                            ),
                            indicators = listOf(IndicatorItem(IndicatorState(2, IndicatorType.CHECK_ENGINE, 0), true)),
                            gaugeChoices = null,
                            indicatorChoices = null,
                            onAddGaugeRequest = {},
                            onAddIndicatorRequest = {},
                            onAddGauge = {},
                            onAddIndicator = {},
                            onGaugeChoicesConsumed = {},
                            onIndicatorChoicesConsumed = {},
                            onDeleteGauge = {},
                            onDeleteIndicator = {},
                            onUpdateGauge = {},
                            onReorderGauges = {},
                            onReorderIndicators = {},

                    presentationCatalog = presentationCatalog, renderer = renderer,
                )
                    }
                }
            }
        }

        val card = compose.onNodeWithTag("gauge-RPM").fetchSemanticsNode().boundsInRoot
        val value = compose.onNodeWithText("1234").fetchSemanticsNode().boundsInRoot
        org.junit.Assert.assertTrue("large type should remain within the gauge card", value.left >= card.left && value.right <= card.right)
        val secondGauge = compose.onNodeWithTag("gauge-VOLTAGE").fetchSemanticsNode().boundsInRoot
        org.junit.Assert.assertTrue("the width-derived two-column layout should reflow for enlarged numeric values", secondGauge.top > card.top)
        compose.onNodeWithTag("indicator-CHECK_ENGINE").performScrollTo().assertIsDisplayed()
        captureDesignScreenshot("design-sensors-light.png")
        compose.runOnIdle { screenshotMode.value = true }
        compose.waitForIdle()
        captureDesignScreenshot("design-sensors-dark.png")
    }

    @Test fun gaugeAndIndicatorColumnsAdaptToWindowWidthAndFontScale() {
        val width = mutableStateOf(320)
        val fontScale = mutableStateOf(1f)
        val gauges = GaugeType.entries.take(7).mapIndexed { index, type -> GaugeItem(GaugeState(index + 1, type, index, true), "12") }
        val indicators = IndicatorType.entries.take(7).mapIndexed { index, type -> IndicatorItem(IndicatorState(index + 1, type, index), false) }
        compose.setContent {
            val density = LocalDensity.current.density
            CompositionLocalProvider(LocalDensity provides Density(density, fontScale.value)) {
                SecuComposeTheme {
                    Box(Modifier.requiredWidth(width.value.dp).testTag("adaptive-host")) {
                        SensorsScreen(
                            gauges, indicators, null, null, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {},
                            gaugeStyle = SensorGaugeStyle.Current,

                    presentationCatalog = presentationCatalog, renderer = renderer,
                )
                    }
                }
            }
        }

        fun assertColumnCount() {
            compose.waitForIdle()
            val gaugeBounds = gauges.map { compose.onNodeWithTag("gauge-${it.state.gaugeType.name}").getUnclippedBoundsInRoot() }
            val indicatorBounds = indicators.map { compose.onNodeWithTag("indicator-${it.state.indicatorType.name}").getUnclippedBoundsInRoot() }
            val grid = compose.onNodeWithTag("gauges-grid").getUnclippedBoundsInRoot()
            val minimumColumnWidth = 150f * fontScale.value.coerceAtLeast(1f)
            val expected = ((grid.right - grid.left).value / minimumColumnWidth).toInt().coerceAtLeast(1)
            val gaugeRows = gaugeBounds.take(expected).map { it.top }.distinct().size
            val indicatorRows = indicatorBounds.take(expected).map { it.top }.distinct().size
            assertEquals("gauges should honor 150dp × font-scale cells: requested=${width.value}dp grid=${(grid.right - grid.left).value}dp fontScale=${fontScale.value} expectedColumns=$expected cardTops=${gaugeBounds.map { it.top.value }}", 1, gaugeRows)
            assertEquals("indicators should honor 150dp × font-scale cells: requested=${width.value}dp grid=${(grid.right - grid.left).value}dp fontScale=${fontScale.value} expectedColumns=$expected cardTops=${indicatorBounds.map { it.top.value }}", 1, indicatorRows)
            for ((kind, bounds) in listOf("gauge" to gaugeBounds, "indicator" to indicatorBounds)) {
                val rows = bounds.chunked(expected)
                rows.forEach { row ->
                    val cardWidth = (grid.right - grid.left).value / row.size - 16f
                    assertEquals("$kind row keeps the left gutter", grid.left.value + 8f, row.first().left.value, 1f)
                    assertEquals("$kind row keeps the right gutter", grid.right.value - 8f, row.last().right.value, 1f)
                    row.forEach { card ->
                        assertEquals("$kind cards share the row width", cardWidth, (card.right - card.left).value, 1f)
                        assertEquals("$kind cards align at the top of the row", row.first().top.value, card.top.value, 1f)
                    }
                    row.zipWithNext().forEach { (left, right) ->
                        assertEquals("$kind cards keep their normal gap", 16f, right.left.value - left.right.value, 1f)
                    }
                }
                rows.zipWithNext().forEach { (previous, next) ->
                    assertTrue("$kind rows follow configured order", next.first().top > previous.first().bottom)
                }
            }
        }

        listOf(320, 360, 280, 600, 900).forEach { availableWidth ->
            compose.runOnIdle { width.value = availableWidth; fontScale.value = 1f }
            assertColumnCount()
        }
        compose.runOnIdle { width.value = 600; fontScale.value = 1.5f }
        assertColumnCount()
    }

    @Test fun expandedPartialRowsRemainDragTargetsForBothGrids() {
        val gauges = listOf(
            GaugeItem(GaugeState(1, GaugeType.RPM, 0, true), "1200"),
            GaugeItem(GaugeState(2, GaugeType.VOLTAGE, 1, true), "12.4"),
            GaugeItem(GaugeState(3, GaugeType.MAP, 2, true), "42.0"),
        )
        val indicators = listOf(
            IndicatorItem(IndicatorState(1, IndicatorType.THROTTLE, 0), false),
            IndicatorItem(IndicatorState(2, IndicatorType.GAS_VALVE, 1), true),
            IndicatorItem(IndicatorState(3, IndicatorType.CHECK_ENGINE, 2), false),
        )
        var savedGauges: List<GaugeState>? = null
        var savedIndicators: List<IndicatorState>? = null
        compose.setContent {
            SecuComposeTheme {
                Box(Modifier.requiredWidth(400.dp).testTag("partial-grid-host")) {
                    SensorsScreen(
                        gauges, indicators, null, null, {}, {}, {}, {}, {}, {}, {}, {}, {},
                        { savedGauges = it }, { savedIndicators = it },

                    presentationCatalog = presentationCatalog, renderer = renderer,
                )
                }
            }
        }

        fun assertLastRowFillsGrid(gridTag: String, lastTag: String) {
            val grid = compose.onNodeWithTag(gridTag).getUnclippedBoundsInRoot()
            val last = compose.onNodeWithTag(lastTag).getUnclippedBoundsInRoot()
            assertEquals(grid.left.value + 8f, last.left.value, 1f)
            assertEquals(grid.right.value - 8f, last.right.value, 1f)
        }
        assertLastRowFillsGrid("gauges-grid", "gauge-MAP")
        assertLastRowFillsGrid("indicators-grid", "indicator-CHECK_ENGINE")

        fun dragTo(sourceTag: String, targetTag: String) {
            val source = compose.onNodeWithTag(sourceTag).fetchSemanticsNode().boundsInRoot
            val target = compose.onNodeWithTag(targetTag).fetchSemanticsNode().boundsInRoot
            compose.onNodeWithTag(sourceTag).performTouchInput {
                down(center)
                advanceEventTime(600)
                moveBy(Offset(target.center.x - source.center.x, target.center.y - source.center.y))
                up()
            }
            compose.waitForIdle()
        }
        dragTo("gauge-RPM", "gauge-MAP")
        assertEquals(listOf(GaugeType.VOLTAGE, GaugeType.MAP, GaugeType.RPM), savedGauges?.map { it.gaugeType })
        dragTo("indicator-THROTTLE", "indicator-CHECK_ENGINE")
        assertEquals(listOf(IndicatorType.GAS_VALVE, IndicatorType.CHECK_ENGINE, IndicatorType.THROTTLE), savedIndicators?.map { it.indicatorType })
    }

    @Test fun wrappedGaugeAndIndicatorRowsEqualizeNaturallyAndKeepRowGaps() {
        val ukrainianConfiguration = Configuration(context.resources.configuration).apply {
            setLocale(Locale.forLanguageTag("uk"))
        }
        val ukrainianContext = context.createConfigurationContext(ukrainianConfiguration)
        val selectedStyle = mutableStateOf(SensorGaugeStyle.Current)
        val width = mutableStateOf(392)
        val fontScale = mutableStateOf(1.3f)
        val gauges = mutableStateOf(listOf(
            GaugeItem(GaugeState(1, GaugeType.RPM, 0, false), "1200"),
            GaugeItem(GaugeState(2, GaugeType.MAP_TURBO, 1, false), "640"),
            GaugeItem(GaugeState(3, GaugeType.MAP, 2, true), "42"),
        ))
        val indicators = listOf(
            IndicatorItem(IndicatorState(1, IndicatorType.THROTTLE, 0), false),
            IndicatorItem(IndicatorState(2, IndicatorType.REV_LIM_FUEL_CUT, 1), true),
            IndicatorItem(IndicatorState(3, IndicatorType.GAS_VALVE, 2), false),
        )
        compose.setContent {
            val density = LocalDensity.current.density
            CompositionLocalProvider(
                LocalContext provides ukrainianContext,
                LocalConfiguration provides ukrainianConfiguration,
                LocalDensity provides Density(density, fontScale.value),
            ) {
                SecuComposeTheme {
                    Box(Modifier.requiredWidth(width.value.dp)) {
                        SensorsScreen(
                            gauges = gauges.value,
                            indicators = indicators,
                            gaugeChoices = null,
                            indicatorChoices = null,
                            onAddGaugeRequest = {},
                            onAddIndicatorRequest = {},
                            onAddGauge = {},
                            onAddIndicator = {},
                            onGaugeChoicesConsumed = {},
                            onIndicatorChoicesConsumed = {},
                            onDeleteGauge = {},
                            onDeleteIndicator = {},
                            onUpdateGauge = { updated -> gauges.value = gauges.value.map { if (it.state.gaugeType == updated.gaugeType) it.copy(state = updated) else it } },
                            onReorderGauges = {},
                            onReorderIndicators = {},
                            gaugeStyle = selectedStyle.value,

                    presentationCatalog = presentationCatalog, renderer = renderer,
                )
                    }
                }
            }
        }

        fun textLineCount(text: String): Int {
            var result: TextLayoutResult? = null
            compose.onNodeWithText(text, useUnmergedTree = true)
                .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { action ->
                    val layouts = mutableListOf<TextLayoutResult>()
                    action(layouts)
                    result = layouts.single()
                }
            return requireNotNull(result).lineCount
        }

        val shortGaugeTitle = ukrainianContext.getString(presentationCatalog.gauge(GaugeType.RPM).title)
        val longGaugeTitle = ukrainianContext.getString(presentationCatalog.gauge(GaugeType.MAP_TURBO).title)
        val longIndicatorTitle = ukrainianContext.getString(presentationCatalog.indicatorTitle(IndicatorType.REV_LIM_FUEL_CUT))
        assertEquals("the neighboring gauge title fits on one line", 1, textLineCount(shortGaugeTitle))
        assertTrue("gauge title should wrap in a narrow cell", textLineCount(longGaugeTitle) > 1)
        assertTrue("indicator title should wrap in a narrow cell", textLineCount(longIndicatorTitle) > 1)

        var largestDialRowHeight = 0f
        for (style in SensorGaugeStyle.entries) {
            compose.runOnIdle { selectedStyle.value = style }
            compose.waitForIdle()
            val firstGauge = compose.onNodeWithTag("gauge-RPM").getUnclippedBoundsInRoot()
            val wrappedGauge = compose.onNodeWithTag("gauge-MAP_TURBO").getUnclippedBoundsInRoot()
            val nextGaugeRow = compose.onNodeWithTag("gauge-MAP").getUnclippedBoundsInRoot()
            assertEquals("$style gauge row equalizes its card heights", (firstGauge.bottom - firstGauge.top).value, (wrappedGauge.bottom - wrappedGauge.top).value, 1f)
            val firstGaugeBody = compose.onNodeWithTag("gauge-body-RPM", useUnmergedTree = true).getUnclippedBoundsInRoot()
            val gaugeBody = compose.onNodeWithTag("gauge-body-MAP_TURBO", useUnmergedTree = true).getUnclippedBoundsInRoot()
            assertEquals("$style dials align at the bottom despite different title heights", gaugeBody.bottom.value, firstGaugeBody.bottom.value, 1f)
            assertTrue("gauge dial body remains natural inside its taller card", gaugeBody.bottom - gaugeBody.top < wrappedGauge.bottom - wrappedGauge.top)
            assertEquals("the gauge row gap stays tied to the outer gutters", 16f, nextGaugeRow.top.value - wrappedGauge.bottom.value, 1f)
            largestDialRowHeight = maxOf(largestDialRowHeight, (firstGauge.bottom - firstGauge.top).value)

            val firstIndicator = compose.onNodeWithTag("indicator-THROTTLE").getUnclippedBoundsInRoot()
            val wrappedIndicator = compose.onNodeWithTag("indicator-REV_LIM_FUEL_CUT").getUnclippedBoundsInRoot()
            val nextIndicatorRow = compose.onNodeWithTag("indicator-GAS_VALVE").getUnclippedBoundsInRoot()
            assertEquals("wrapped indicator row equalizes its card heights", (firstIndicator.bottom - firstIndicator.top).value, (wrappedIndicator.bottom - wrappedIndicator.top).value, 1f)
            val shortIndicatorTitle = compose.onNodeWithText(ukrainianContext.getString(presentationCatalog.indicatorTitle(IndicatorType.THROTTLE)), useUnmergedTree = true).getUnclippedBoundsInRoot()
            assertEquals("short indicator title stays vertically centered in its equalized card", (firstIndicator.top.value + firstIndicator.bottom.value) / 2f, (shortIndicatorTitle.top.value + shortIndicatorTitle.bottom.value) / 2f, 1f)
            assertEquals("the indicator row gap stays tied to the outer gutters", 16f, nextIndicatorRow.top.value - wrappedIndicator.bottom.value, 1f)
            assertEquals("partial indicator row keeps the left gutter", firstIndicator.left.value, nextIndicatorRow.left.value, 1f)
            assertEquals("partial indicator row expands to the right gutter", wrappedIndicator.right.value, nextIndicatorRow.right.value, 1f)
        }

        compose.runOnIdle { fontScale.value = 1f; width.value = 420 }
        compose.waitForIdle()
        val resizedGauge = compose.onNodeWithTag("gauge-RPM").getUnclippedBoundsInRoot()
        val resizedWrappedGauge = compose.onNodeWithTag("gauge-MAP_TURBO").getUnclippedBoundsInRoot()
        val resizedIndicator = compose.onNodeWithTag("indicator-THROTTLE").getUnclippedBoundsInRoot()
        val resizedWrappedIndicator = compose.onNodeWithTag("indicator-REV_LIM_FUEL_CUT").getUnclippedBoundsInRoot()
        assertEquals("font-scale/window reflow keeps gauge rows equal", (resizedGauge.bottom - resizedGauge.top).value, (resizedWrappedGauge.bottom - resizedWrappedGauge.top).value, 1f)
        assertEquals("font-scale/window reflow keeps indicator rows equal", (resizedIndicator.bottom - resizedIndicator.top).value, (resizedWrappedIndicator.bottom - resizedWrappedIndicator.top).value, 1f)

        compose.runOnIdle {
            fontScale.value = 1.3f
            width.value = 392
            gauges.value = gauges.value.map { item -> item.copy(state = item.state.copy(isNumericView = true)) }
        }
        compose.waitForIdle()
        val numericFirst = compose.onNodeWithTag("gauge-RPM").getUnclippedBoundsInRoot()
        val numericWrapped = compose.onNodeWithTag("gauge-MAP_TURBO").getUnclippedBoundsInRoot()
        assertEquals("all-numeric gauge cards remain equal", (numericFirst.bottom - numericFirst.top).value, (numericWrapped.bottom - numericWrapped.top).value, 1f)
        assertTrue("row height shrinks when its dials are all switched to numeric", numericFirst.bottom - numericFirst.top < largestDialRowHeight.dp)
    }

    @Test fun singleGaugeAndIndicatorFillTheirRows() {
        compose.setContent {
            val density = LocalDensity.current.density
            CompositionLocalProvider(LocalDensity provides Density(density, 1f)) {
                SecuComposeTheme {
                    Box(Modifier.requiredWidth(400.dp).testTag("single-card-host")) {
                        SensorsScreen(
                            listOf(GaugeItem(GaugeState(1, GaugeType.RPM, 0, true), "1200")),
                            listOf(IndicatorItem(IndicatorState(1, IndicatorType.THROTTLE, 0), true)),
                            null, null, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {},

                    presentationCatalog = presentationCatalog, renderer = renderer,
                )
                    }
                }
            }
        }

        val gaugeGrid = compose.onNodeWithTag("gauges-grid").getUnclippedBoundsInRoot()
        val indicatorGrid = compose.onNodeWithTag("indicators-grid").getUnclippedBoundsInRoot()
        val gauge = compose.onNodeWithTag("gauge-RPM").getUnclippedBoundsInRoot()
        val indicator = compose.onNodeWithTag("indicator-THROTTLE").getUnclippedBoundsInRoot()
        assertEquals(gaugeGrid.left.value + 8f, gauge.left.value, 1f)
        assertEquals(gaugeGrid.right.value - 8f, gauge.right.value, 1f)
        assertEquals(indicatorGrid.left.value + 8f, indicator.left.value, 1f)
        assertEquals(indicatorGrid.right.value - 8f, indicator.right.value, 1f)
    }

    @Test fun numericGaugeCanSwitchToDialAndDeleteFromCardMenu() {
        var switched: GaugeState? = null
        var deleted: GaugeType? = null
        compose.setContent { SecuComposeTheme {
            SensorsScreen(
                listOf(GaugeItem(GaugeState(1, GaugeType.RPM, 0, true), "2400")), emptyList(),
                null, null, {}, {}, {}, {}, {}, {}, { deleted = it }, {}, { switched = it }, {}, {},
                gaugeStyle = SensorGaugeStyle.Current,

                    presentationCatalog = presentationCatalog, renderer = renderer,
                )
        } }
        compose.onNodeWithTag("gauge-RPM").performClick()
        compose.onNodeWithText(context.getString(R.string.switch_view)).performClick()
        compose.runOnIdle { assertEquals(false, switched?.isNumericView) }
        compose.onNodeWithTag("gauge-RPM").performClick()
        compose.onNodeWithText(context.getString(R.string.delete)).performClick()
        compose.runOnIdle { assertEquals(GaugeType.RPM, deleted) }
    }

    @Test fun addMenuAndCardMenuCloseEachOther() {
        compose.setContent { SecuComposeTheme {
            SensorsScreen(
                gauges = listOf(GaugeItem(GaugeState(1, GaugeType.RPM, 0, true), "2400")),
                indicators = listOf(IndicatorItem(IndicatorState(0, IndicatorType.THROTTLE, 0), false)),
                gaugeChoices = null,
                indicatorChoices = null,
                onAddGaugeRequest = {},
                onAddIndicatorRequest = {},
                onAddGauge = {},
                onAddIndicator = {},
                onGaugeChoicesConsumed = {},
                onIndicatorChoicesConsumed = {},
                onDeleteGauge = {},
                onDeleteIndicator = {},
                onUpdateGauge = {},
                onReorderGauges = {},
                onReorderIndicators = {},
                presentationCatalog = presentationCatalog,
                renderer = renderer,
            )
        } }

        val addButton = compose.onNodeWithTag("sensors-add")
        val gaugeButton = compose.onNodeWithTag("sensors-add-gauge")
        val delete = compose.onNodeWithText(context.getString(R.string.delete))

        compose.onNodeWithTag("indicator-THROTTLE").performTouchInput { click() }
        delete.assertIsDisplayed()
        // Activate the FAB directly while the focusable card popup is still open.
        addButton.performSemanticsAction(SemanticsActions.OnClick) { it() }
        delete.assertDoesNotExist()
        gaugeButton.assertIsDisplayed()

        compose.onNodeWithTag("gauge-RPM").performTouchInput { click() }
        gaugeButton.assertDoesNotExist()
        delete.assertIsDisplayed()
    }

    @Test fun addButtonsRespondToTapsOutsideTheVisibleButton() = verifyAddButtons(Modifier)

    @Test fun shortGridKeepsAllAddButtonsReachable() = verifyAddButtons(Modifier.requiredHeight(144.dp))

    private fun verifyAddButtons(modifier: Modifier) {
        val requestedActions = mutableListOf<String>()
        compose.setContent { SecuComposeTheme { Box(modifier) {
            SensorsScreen(
                gauges = emptyList(),
                indicators = emptyList(),
                gaugeChoices = null,
                indicatorChoices = null,
                onAddGaugeRequest = { requestedActions += "gauge" },
                onAddIndicatorRequest = { requestedActions += "indicator" },
                onAddGauge = {},
                onAddIndicator = {},
                onGaugeChoicesConsumed = {},
                onIndicatorChoicesConsumed = {},
                onDeleteGauge = {},
                onDeleteIndicator = {},
                onUpdateGauge = {},
                onReorderGauges = {},
                onReorderIndicators = {},
                presentationCatalog = presentationCatalog,
                renderer = renderer,
                onAddChartRequest = { requestedActions += "chart" },
            )
        } } }

        val actions = listOf("gauge", "chart", "indicator")
        for (action in actions) {
            compose.onNodeWithTag("sensors-add").performTouchInput { click() }
            val button = compose.onNodeWithTag("sensors-add-$action")
            val bounds = button.fetchSemanticsNode().boundsInRoot
            val minimumSize = with(compose.density) { 48.dp.roundToPx() }
            assertTrue(bounds.width >= minimumSize && bounds.height >= minimumSize)
            val edge = with(compose.density) { 2.dp.toPx() }
            button.performTouchInput { click(Offset(edge, center.y)) }
            button.assertDoesNotExist()
        }
        compose.runOnIdle { assertEquals(actions, requestedActions) }
    }

    @Test fun switchingGaugeViewEqualizesAndShrinksMixedRowCards() {
        val gauges = mutableStateOf(
            listOf(
                GaugeItem(GaugeState(1, GaugeType.TPS_DOT, 0, true), "-500"),
                GaugeItem(GaugeState(2, GaugeType.VOLTAGE, 1, false), "12.4"),
                GaugeItem(GaugeState(3, GaugeType.MAP, 2, true), "90"),
            ),
        )
        compose.setContent {
            val fontDensity = LocalDensity.current.density
            SecuComposeTheme {
                CompositionLocalProvider(LocalDensity provides Density(fontDensity, 1f)) {
                    Box(Modifier.requiredWidth(600.dp)) {
                        SensorsScreen(
                            gauges.value, emptyList(), null, null,
                            {}, {}, {}, {}, {}, {}, {}, {},
                            { state -> gauges.value = gauges.value.map { if (it.state.gaugeType == state.gaugeType) it.copy(state = state) else it } },
                            {}, {},
                            gaugeStyle = SensorGaugeStyle.Current,

                    presentationCatalog = presentationCatalog, renderer = renderer,
                )
                    }
                }
            }
        }

        val names = listOf("TPS_DOT", "VOLTAGE", "MAP")
        val originalBounds = names.associateWith { compose.onNodeWithTag("gauge-$it").fetchSemanticsNode().boundsInRoot }
        assertEquals("configured cards should share the row", 1, originalBounds.values.map { it.top }.distinct().size)
        assertEquals("numeric content matches the tallest card in its row", originalBounds.getValue("VOLTAGE").height, originalBounds.getValue("TPS_DOT").height, 1f)
        compose.onNodeWithText("-500").assertIsDisplayed()
        compose.onNodeWithText(context.getString(presentationCatalog.gauge(GaugeType.TPS_DOT).units)).assertIsDisplayed()
        var numericValueLayout: TextLayoutResult? = null
        compose.onNodeWithTag("gauge-value-TPS_DOT", useUnmergedTree = true)
            .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { action ->
                val results = mutableListOf<TextLayoutResult>()
                action(results)
                numericValueLayout = results.single()
            }
        compose.runOnIdle { assertEquals("long numeric values must shrink to fit the card body", false, numericValueLayout?.hasVisualOverflow) }
        captureDesignScreenshot("design-sensors-mixed-row.png")
        compose.onNodeWithTag("gauge-TPS_DOT").performClick()
        compose.onNodeWithText(context.getString(R.string.switch_view)).performClick()
        compose.waitForIdle()

        val dialBounds = names.associateWith { compose.onNodeWithTag("gauge-$it").fetchSemanticsNode().boundsInRoot }
        names.forEach { name ->
            assertEquals("$name width changed when a neighbor switched", originalBounds.getValue(name).width, dialBounds.getValue(name).width, 1f)
        }
        assertEquals("mixed row cards should keep top alignment", 1, dialBounds.values.map { it.top }.distinct().size)
        assertEquals("classic dial and numeric neighbor share their row height", dialBounds.getValue("TPS_DOT").height, dialBounds.getValue("VOLTAGE").height, 1f)
        compose.onNodeWithTag("gauge-body-TPS_DOT", useUnmergedTree = true).assertIsDisplayed()
        val dialDescription = "${context.getString(presentationCatalog.gauge(GaugeType.TPS_DOT).title)}: -500 ${context.getString(presentationCatalog.gauge(GaugeType.TPS_DOT).units)}"
        compose.onNodeWithTag("dial-TPS_DOT", useUnmergedTree = true)
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.ContentDescription, listOf(dialDescription)))

        compose.onNodeWithTag("gauge-TPS_DOT").performClick()
        compose.onNodeWithText(context.getString(R.string.switch_view)).performClick()
        compose.waitForIdle()
        val restoredBounds = compose.onNodeWithTag("gauge-TPS_DOT").fetchSemanticsNode().boundsInRoot
        assertEquals(originalBounds.getValue("TPS_DOT").width, restoredBounds.width, 1f)
        assertEquals("switching back restores the original content height", originalBounds.getValue("TPS_DOT").height, restoredBounds.height, 1f)
        val restoredNamesBounds = names.associateWith { compose.onNodeWithTag("gauge-$it").fetchSemanticsNode().boundsInRoot }
        names.forEach { name ->
            assertEquals("$name dimensions changed after switching back", originalBounds.getValue(name).width, restoredNamesBounds.getValue(name).width, 1f)
            assertEquals("$name height changed after switching back", originalBounds.getValue(name).height, restoredNamesBounds.getValue(name).height, 1f)
        }

        compose.onNodeWithTag("gauge-VOLTAGE").performClick()
        compose.onNodeWithText(context.getString(R.string.switch_view)).performClick()
        compose.waitForIdle()
        val allNumericBounds = listOf("TPS_DOT", "VOLTAGE").map { compose.onNodeWithTag("gauge-$it").fetchSemanticsNode().boundsInRoot }
        assertEquals("all-numeric cards remain equal height", allNumericBounds[0].height, allNumericBounds[1].height, 1f)
        org.junit.Assert.assertTrue("the row shrinks after its dial is switched to numeric", allNumericBounds[0].height < dialBounds.getValue("TPS_DOT").height)
        compose.onNodeWithText("-500").assertIsDisplayed()
    }

    @Test fun gaugeCardResizesAcrossStylesAndKeepsTheDialInsideItsCard() {
        val style = mutableStateOf(SensorGaugeStyle.Current)
        val numeric = mutableStateOf(false)
        compose.setContent {
            val density = LocalDensity.current.density
            CompositionLocalProvider(LocalDensity provides Density(density, 1f)) {
                SecuComposeTheme {
                    Box(Modifier.requiredWidth(360.dp)) {
                        SensorsScreen(
                            gauges = listOf(GaugeItem(GaugeState(1, GaugeType.RPM, 0, numeric.value), "2840")),
                            indicators = emptyList(), gaugeChoices = null, indicatorChoices = null,
                            onAddGaugeRequest = {}, onAddIndicatorRequest = {}, onAddGauge = {}, onAddIndicator = {},
                            onGaugeChoicesConsumed = {}, onIndicatorChoicesConsumed = {}, onDeleteGauge = {}, onDeleteIndicator = {},
                            onUpdateGauge = {}, onReorderGauges = {}, onReorderIndicators = {}, gaugeStyle = style.value,
                            presentationCatalog = presentationCatalog, renderer = renderer,
                        )
                    }
                }
            }
        }
        fun cardBounds() = compose.onNodeWithTag("gauge-RPM").fetchSemanticsNode().boundsInRoot
        fun dialBounds() = compose.onNodeWithTag("dial-RPM", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        val classic = cardBounds()
        val classicDial = dialBounds()
        captureDesignScreenshot("dial-classic.png")
        assertEquals("the lone card fills the row", with(compose.density) { 344.dp.toPx() }, classic.width, 1.5f)
        assertEquals("the classic dial retains its compact width", with(compose.density) { 102.dp.toPx() }, classicDial.width, 1.5f)
        assertEquals("the classic dial is centered", classic.center.x, classicDial.center.x, 1.5f)

        compose.runOnIdle { style.value = SensorGaugeStyle.PreciseArc }
        compose.waitForIdle()
        val precise = cardBounds()
        val preciseDial = dialBounds()
        captureDesignScreenshot("dial-precise.png")
        org.junit.Assert.assertTrue("precise arc should omit the classic footer", precise.height < classic.height)
        val labelOverflow = with(compose.density) { 28.dp.toPx() }
        // Explicit cell and card insets round at separate density boundaries on the device.
        assertEquals("precise arc preserves the available label canvas width", classicDial.width, preciseDial.width - labelOverflow, 1.5f)
        org.junit.Assert.assertTrue("precise arc label canvas stays inside the card", preciseDial.left >= precise.left && preciseDial.right <= precise.right)
        assertEquals("the precise arc is centered", precise.center.x, preciseDial.center.x, 1.5f)
        org.junit.Assert.assertTrue("precise arc allocates only the outside-label inset below the full-size circle", preciseDial.height > classicDial.height)

        compose.runOnIdle { style.value = SensorGaugeStyle.ThinNeedle }
        compose.waitForIdle()
        val thin = cardBounds()
        val thinDial = dialBounds()
        captureDesignScreenshot("dial-thin.png")
        org.junit.Assert.assertTrue("thin needle keeps the full-size circle and visible footer", thin.height > classic.height)
        assertEquals("thin needle preserves the available label canvas width", classicDial.width, thinDial.width - labelOverflow, 1.5f)
        org.junit.Assert.assertTrue("thin needle label canvas stays inside the card", thinDial.left >= thin.left && thinDial.right <= thin.right)
        assertEquals("the thin needle dial is centered", thin.center.x, thinDial.center.x, 1.5f)
        assertEquals("thin needle allocates the same outside-label inset", preciseDial.height, thinDial.height, 1f)

        compose.runOnIdle { numeric.value = true }
        compose.waitForIdle()
        val numericCard = cardBounds()
        org.junit.Assert.assertTrue("numeric content does not retain a blank dial footer", numericCard.height < precise.height)

        compose.runOnIdle { numeric.value = false; style.value = SensorGaugeStyle.Current }
        compose.waitForIdle()
        assertEquals("returning to classic restores the original height", classic.height, cardBounds().height, 1f)
    }

    @Test fun compactRpmAndFractionalScalesKeepTheirFullReadoutsAcrossStyles() {
        val style = mutableStateOf(SensorGaugeStyle.Current)
        val gauges = listOf(
            GaugeItem(GaugeState(1, GaugeType.RPM, 0, false), "3250"),
            GaugeItem(GaugeState(2, GaugeType.TPS_DOT, 1, false), "-325"),
        )
        compose.setContent {
            val density = LocalDensity.current.density
            CompositionLocalProvider(LocalDensity provides Density(density, 1f)) {
                SecuComposeTheme {
                    Box(Modifier.requiredWidth(300.dp)) {
                        SensorsScreen(
                            gauges, emptyList(), null, null,
                            {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {},
                            gaugeStyle = style.value, presentationCatalog = presentationCatalog, renderer = renderer,
                        )
                    }
                }
            }
        }
        for (dialStyle in SensorGaugeStyle.entries) {
            compose.runOnIdle { style.value = dialStyle }
            compose.waitForIdle()
            assertDialDescription(GaugeType.RPM, "3250")
            assertDialDescription(GaugeType.TPS_DOT, "-325")
            for (type in listOf(GaugeType.RPM, GaugeType.TPS_DOT)) {
                val card = compose.onNodeWithTag("gauge-${type.name}").getUnclippedBoundsInRoot()
                val dial = compose.onNodeWithTag("dial-${type.name}", useUnmergedTree = true).getUnclippedBoundsInRoot()
                assertTrue("$dialStyle ${type.name} stays within its card", dial.left >= card.left && dial.right <= card.right && dial.bottom <= card.bottom)
            }
            captureDesignScreenshot("compact-scales-tps-${dialStyle.name}.png", "gauges-grid")
        }
    }

    @Test fun dialFitsInsideAutomaticGridCell() {
        compose.setContent {
            SecuComposeTheme {
                Box(Modifier.width(480.dp)) {
                    SensorsScreen(
                        listOf(GaugeItem(GaugeState(1, GaugeType.RPM, 0, false), "2400")),
                        emptyList(), null, null, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {},
                        gaugeStyle = SensorGaugeStyle.Current,

                    presentationCatalog = presentationCatalog, renderer = renderer,
                )
                }
            }
        }

        val card = compose.onNodeWithTag("gauge-RPM").fetchSemanticsNode().boundsInRoot
        val dial = compose.onNodeWithTag("dial-RPM", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        val body = compose.onNodeWithTag("gauge-body-RPM", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        org.junit.Assert.assertTrue("dial must be narrower than its card", dial.width < card.width)
        assertEquals("dial face should fill its shared square body", body.width, dial.width, 1f)
        assertEquals("dial face should fill its shared square body", body.height, dial.height, 1f)
        org.junit.Assert.assertTrue("dial must fit horizontally in its card", dial.left >= card.left && dial.right <= card.right)
        org.junit.Assert.assertTrue("dial must fit vertically in its card", dial.top >= card.top && dial.bottom <= card.bottom)
    }

    @Test fun composeDialKeepsValueAndNegativeRangeWithinCardsAcrossWindowWidths() {
        val width = mutableStateOf(240)
        val gauges = listOf(
            GaugeItem(GaugeState(1, GaugeType.RPM, 0, false), "1234"),
            GaugeItem(GaugeState(2, GaugeType.CURRENT_ANGLE, 1, false), "-7.5"),
            GaugeItem(GaugeState(3, GaugeType.VOLTAGE, 2, false), "12.4"),
        )
        compose.setContent {
            val density = LocalDensity.current.density
            CompositionLocalProvider(LocalDensity provides Density(density, 1f)) {
                SecuComposeTheme {
                    Box(Modifier.requiredWidth(width.value.dp).testTag("dial-width-host")) {
                        SensorsScreen(gauges, emptyList(), null, null, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, gaugeStyle = SensorGaugeStyle.Current, presentationCatalog = presentationCatalog, renderer = renderer)
                    }
                }
            }
        }
        listOf(240, 360, 480).forEach { availableWidth ->
            compose.runOnIdle { width.value = availableWidth }
            compose.waitForIdle()
            val cardBounds = listOf("RPM", "CURRENT_ANGLE", "VOLTAGE").map { compose.onNodeWithTag("gauge-$it").getUnclippedBoundsInRoot() }
            val grid = compose.onNodeWithTag("gauges-grid").getUnclippedBoundsInRoot()
            val expectedColumns = ((grid.right - grid.left).value / 150f).toInt().coerceAtLeast(1)
            val firstTop = cardBounds.first().top
            assertEquals("requested=${availableWidth}dp grid=${(grid.right - grid.left).value}dp expectedColumns=$expectedColumns cardTops=${cardBounds.map { it.top.value }}", 1, cardBounds.take(expectedColumns).map { it.top }.distinct().size)
            if (expectedColumns == 1) org.junit.Assert.assertTrue(cardBounds[1].top > firstTop)
            else assertEquals(firstTop.value, cardBounds[1].top.value, 1f)
            if (expectedColumns == 3) assertEquals(firstTop.value, cardBounds[2].top.value, 1f)
            for ((index, name) in listOf("RPM", "CURRENT_ANGLE", "VOLTAGE").withIndex()) {
                val card = cardBounds[index]
                val dial = compose.onNodeWithTag("dial-$name", useUnmergedTree = true).getUnclippedBoundsInRoot()
                org.junit.Assert.assertTrue("$name dial is clipped at $expectedColumns columns: card=$card dial=$dial", dial.left >= card.left && dial.right <= card.right && dial.top >= card.top && dial.bottom <= card.bottom)
            }
        }
        val angleDescription = "${context.getString(presentationCatalog.gauge(GaugeType.CURRENT_ANGLE).title)}: -7.5 ${context.getString(presentationCatalog.gauge(GaugeType.CURRENT_ANGLE).units)}"
        compose.onNodeWithTag("dial-CURRENT_ANGLE", useUnmergedTree = true).assert(SemanticsMatcher.expectValue(SemanticsProperties.ContentDescription, listOf(angleDescription)))
    }

    @Test fun preciseArcUsesReadableMinimumCellWidth() {
        val style = mutableStateOf(SensorGaugeStyle.PreciseArc)
        val gauges = listOf(
            GaugeItem(GaugeState(1, GaugeType.RPM, 0, false), "2840"),
            GaugeItem(GaugeState(2, GaugeType.TEMPERATURE, 1, false), "36.0"),
            GaugeItem(GaugeState(3, GaugeType.VOLTAGE, 2, false), "13.8"),
        )
        compose.setContent { SecuComposeTheme {
            Box(Modifier.width(300.dp)) {
                SensorsScreen(gauges, emptyList(), null, null, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, gaugeStyle = style.value, presentationCatalog = presentationCatalog, renderer = renderer)
            }
        } }

        val firstCard = compose.onNodeWithTag("gauge-RPM").fetchSemanticsNode().boundsInRoot
        val secondCard = compose.onNodeWithTag("gauge-TEMPERATURE").fetchSemanticsNode().boundsInRoot
        val thirdCard = compose.onNodeWithTag("gauge-VOLTAGE").fetchSemanticsNode().boundsInRoot
        val dialBody = compose.onNodeWithTag("gauge-body-RPM", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        org.junit.Assert.assertTrue("the available width should reflow the third card", thirdCard.top > firstCard.top)
        val minimumWidthPx = (150f - 16f) * context.resources.displayMetrics.density
        org.junit.Assert.assertTrue("reflowed precise-arc card should retain a useful width", firstCard.width >= minimumWidthPx)
        org.junit.Assert.assertTrue("precise-arc drawing bounds should remain non-empty", dialBody.width > 0f && dialBody.height > dialBody.width)
        val description = "${context.getString(presentationCatalog.gauge(GaugeType.RPM).title)}: 2840 ${context.getString(presentationCatalog.gauge(GaugeType.RPM).units)}"
        compose.onNodeWithTag("dial-RPM", useUnmergedTree = true)
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.ContentDescription, listOf(description)))
        compose.runOnIdle { style.value = SensorGaugeStyle.Current }
        compose.onNodeWithTag("gauge-RPM").assertIsDisplayed()
        org.junit.Assert.assertEquals(firstCard.width, compose.onNodeWithTag("gauge-RPM").fetchSemanticsNode().boundsInRoot.width, 1f)
    }

    @Test fun composeDialReportsLiveValueAndViewModeChanges() {
        val value = mutableStateOf("100")
        val numeric = mutableStateOf(false)
        compose.setContent { SecuComposeTheme {
            SensorsScreen(listOf(GaugeItem(GaugeState(1, GaugeType.RPM, 0, numeric.value), value.value)), emptyList(), null, null,
                {}, {}, {}, {}, {}, {}, {}, {}, { numeric.value = !numeric.value }, {}, {}, gaugeStyle = SensorGaugeStyle.Current, presentationCatalog = presentationCatalog, renderer = renderer)
        } }
        fun rpmDescription(value: String) = "${context.getString(presentationCatalog.gauge(GaugeType.RPM).title)}: $value ${context.getString(presentationCatalog.gauge(GaugeType.RPM).units)}"
        compose.onNodeWithTag("dial-RPM", useUnmergedTree = true).assert(SemanticsMatcher.expectValue(SemanticsProperties.ContentDescription, listOf(rpmDescription("100"))))
        compose.runOnIdle { value.value = "2750" }
        compose.onNodeWithTag("dial-RPM", useUnmergedTree = true).assert(SemanticsMatcher.expectValue(SemanticsProperties.ContentDescription, listOf(rpmDescription("2750"))))
        compose.onNodeWithTag("gauge-RPM").performClick()
        compose.onNodeWithText(context.getString(R.string.switch_view)).performClick()
        compose.onNodeWithText("2750").assertIsDisplayed()
        compose.onNodeWithTag("gauge-RPM").performClick()
        compose.onNodeWithText(context.getString(R.string.switch_view)).performClick()
        compose.onNodeWithTag("dial-RPM", useUnmergedTree = true).assertIsDisplayed()
    }

    @Test fun allGaugeDialStylesKeepTheLiveAccessibleValueAndShowUnavailableReadingsAsMissing() {
        val style = mutableStateOf(SensorGaugeStyle.Current)
        val reading = mutableStateOf("2840")
        compose.setContent {
            SecuComposeTheme {
                SensorsScreen(
                    gauges = listOf(GaugeItem(GaugeState(1, GaugeType.RPM, 0, false), reading.value)),
                    indicators = emptyList(),
                    gaugeChoices = null,
                    indicatorChoices = null,
                    onAddGaugeRequest = {}, onAddIndicatorRequest = {}, onAddGauge = {}, onAddIndicator = {},
                    onGaugeChoicesConsumed = {}, onIndicatorChoicesConsumed = {}, onDeleteGauge = {}, onDeleteIndicator = {},
                    onUpdateGauge = {}, onReorderGauges = {}, onReorderIndicators = {},
                    gaugeStyle = style.value,

                    presentationCatalog = presentationCatalog, renderer = renderer,
                )
            }
        }
        fun assertReadingDescription(value: String) {
            val description = "${context.getString(presentationCatalog.gauge(GaugeType.RPM).title)}: $value ${context.getString(presentationCatalog.gauge(GaugeType.RPM).units)}"
            compose.onNodeWithTag("dial-RPM", useUnmergedTree = true)
                .assert(SemanticsMatcher.expectValue(SemanticsProperties.ContentDescription, listOf(description)))
        }
        SensorGaugeStyle.entries.forEach { candidate ->
            compose.runOnIdle { style.value = candidate }
            compose.onNodeWithTag("dial-RPM", useUnmergedTree = true).assertIsDisplayed()
            for (sample in listOf("2840", "0", "8000", "not-a-number")) {
                compose.runOnIdle { reading.value = sample }
                assertReadingDescription(if (sample == "not-a-number") "—" else sample)
            }
        }
    }

    @Test fun dialProgressAnimatesForEachRendererAndUnavailableReadingsResetIt() {
        compose.mainClock.autoAdvance = false
        try {
            val style = mutableStateOf(SensorGaugeStyle.Current)
            val reading = mutableStateOf("1000")
            compose.setContent {
                SecuComposeTheme(darkTheme = false) {
                    Box(Modifier.width(360.dp)) {
                        SensorsScreen(
                            gauges = listOf(GaugeItem(GaugeState(1, GaugeType.RPM, 0, false), reading.value)),
                            indicators = emptyList(), gaugeChoices = null, indicatorChoices = null,
                            onAddGaugeRequest = {}, onAddIndicatorRequest = {}, onAddGauge = {}, onAddIndicator = {},
                            onGaugeChoicesConsumed = {}, onIndicatorChoicesConsumed = {}, onDeleteGauge = {}, onDeleteIndicator = {},
                            onUpdateGauge = {}, onReorderGauges = {}, onReorderIndicators = {}, gaugeStyle = style.value,

                    presentationCatalog = presentationCatalog, renderer = renderer,
                )
                    }
                }
            }
            compose.waitForIdle()
            fun primaryMask(): BooleanArray {
                val bitmap = compose.onNodeWithTag("dial-RPM", useUnmergedTree = true).captureToImage().asAndroidBitmap()
                val expected = 0xFF1769AA.toInt()
                return BooleanArray(bitmap.width * bitmap.height) { index ->
                    val pixel = bitmap.getPixel(index % bitmap.width, index / bitmap.width)
                    kotlin.math.abs(android.graphics.Color.red(pixel) - android.graphics.Color.red(expected)) <= 24 &&
                        kotlin.math.abs(android.graphics.Color.green(pixel) - android.graphics.Color.green(expected)) <= 24 &&
                        kotlin.math.abs(android.graphics.Color.blue(pixel) - android.graphics.Color.blue(expected)) <= 24
                }
            }

            listOf(SensorGaugeStyle.Current, SensorGaugeStyle.PreciseArc, SensorGaugeStyle.ThinNeedle).forEachIndexed { index, candidate ->
                if (index > 0) {
                    compose.runOnIdle { reading.value = "unavailable"; style.value = candidate }
                    compose.mainClock.advanceTimeBy(48)
                    compose.waitForIdle()
                    val unavailableDescription = "${context.getString(presentationCatalog.gauge(GaugeType.RPM).title)}: — ${context.getString(presentationCatalog.gauge(GaugeType.RPM).units)}"
                    compose.onNodeWithTag("dial-RPM", useUnmergedTree = true)
                        .assert(SemanticsMatcher.expectValue(SemanticsProperties.ContentDescription, listOf(unavailableDescription)))
                    assertEquals("$candidate hides progress while disconnected", 0, primaryMask().count { it })
                    compose.runOnIdle { reading.value = "1000" }
                    compose.mainClock.advanceTimeBy(48)
                    compose.waitForIdle()
                }
                val initialDescription = "${context.getString(presentationCatalog.gauge(GaugeType.RPM).title)}: 1000 ${context.getString(presentationCatalog.gauge(GaugeType.RPM).units)}"
                compose.onNodeWithTag("dial-RPM", useUnmergedTree = true)
                    .assert(SemanticsMatcher.expectValue(SemanticsProperties.ContentDescription, listOf(initialDescription)))
                val initial = primaryMask()
                compose.mainClock.advanceTimeBy(60)
                compose.waitForIdle()
                assertTrue("$candidate first reading should snap directly instead of sweeping from zero", initial.contentEquals(primaryMask()))

                compose.runOnIdle { reading.value = "8000" }
                compose.mainClock.advanceTimeBy(60)
                compose.waitForIdle()
                val inFlight = primaryMask()
                assertTrue("$candidate should move its colored indicator before settling", !initial.contentEquals(inFlight))

                compose.runOnIdle { reading.value = "4000" }
                compose.waitForIdle()
                assertTrue("$candidate should retarget from its current position", inFlight.contentEquals(primaryMask()))
                compose.mainClock.advanceTimeBy(60)
                compose.waitForIdle()
                val retargeted = primaryMask()
                assertTrue("$candidate should continue moving after a retarget", !inFlight.contentEquals(retargeted))
                compose.mainClock.advanceTimeBy(300)
                compose.waitForIdle()
                val settled = primaryMask()
                assertTrue("$candidate should settle near its target within 300 ms", !retargeted.contentEquals(settled))

                compose.runOnIdle { reading.value = "unavailable" }
                compose.mainClock.advanceTimeBy(48)
                compose.waitForIdle()
                val unavailableDescription = "${context.getString(presentationCatalog.gauge(GaugeType.RPM).title)}: — ${context.getString(presentationCatalog.gauge(GaugeType.RPM).units)}"
                compose.onNodeWithTag("dial-RPM", useUnmergedTree = true)
                    .assert(SemanticsMatcher.expectValue(SemanticsProperties.ContentDescription, listOf(unavailableDescription)))
                val unavailable = primaryMask()
                assertEquals("$candidate leaves no primary-colored pointer/progress when unavailable", 0, unavailable.count { it })
                assertTrue("$candidate removes its pointer/progress immediately", !settled.contentEquals(unavailable))
                compose.runOnIdle { reading.value = "4000" }
                compose.mainClock.advanceTimeBy(48)
                compose.waitForIdle()
                val reconnectedDescription = "${context.getString(presentationCatalog.gauge(GaugeType.RPM).title)}: 4000 ${context.getString(presentationCatalog.gauge(GaugeType.RPM).units)}"
                compose.onNodeWithTag("dial-RPM", useUnmergedTree = true)
                    .assert(SemanticsMatcher.expectValue(SemanticsProperties.ContentDescription, listOf(reconnectedDescription)))
                val reconnected = primaryMask()
                compose.mainClock.advanceTimeBy(60)
                compose.waitForIdle()
                assertTrue("$candidate reconnects directly at the current reading", reconnected.contentEquals(primaryMask()))
                assertTrue("$candidate settled and reconnect positions agree", settled.contentEquals(reconnected))
            }
        } finally {
            compose.mainClock.autoAdvance = true
        }
    }

    @Test fun tickLabelsUseWholeNumbersWhileReadoutsKeepTheirPrecision() {
        val originalLocale = Locale.getDefault()
        try {
            Locale.setDefault(Locale.US)
            assertEquals("148", tickFormattingScale.formatValue(147.6f))
            assertEquals("-7", tickFormattingScale.formatValue(-7.4f))
            assertEquals("147", tickFormattingScale.formatValue(147f))
            val add1Scale = GaugeScale(GaugeType.ADD1, presentationCatalog.gauge(GaugeType.ADD1))
            assertEquals("0", add1Scale.format(add1Scale.ticks[1]))
            assertEquals("1", add1Scale.format(add1Scale.ticks[2]))
            assertEquals("-7", tickFormattingScale.formatValue(-7.5f))
            Locale.setDefault(Locale.GERMANY)
            assertEquals("-7", tickFormattingScale.formatValue(-7.5f))
        } finally {
            Locale.setDefault(originalLocale)
        }
    }

    private fun assertDialDescription(type: GaugeType, value: String) {
        val description = "${context.getString(presentationCatalog.gauge(type).title)}: $value ${context.getString(presentationCatalog.gauge(type).units)}"
        compose.onNodeWithTag("dial-${type.name}", useUnmergedTree = true)
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.ContentDescription, listOf(description)))
    }

    private fun captureDesignScreenshot(fileName: String, nodeTag: String? = null) {
        if (InstrumentationRegistry.getArguments().getString("captureDesignScreenshots") != "true") return
        val bitmap = (if (nodeTag == null) compose.onRoot() else compose.onNodeWithTag(nodeTag)).captureToImage().asAndroidBitmap()
        File(context.cacheDir, fileName).outputStream().use { output ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, output)
        }
    }

    @Test fun narrowDialTickLabelsUseEvenSubsetIncludingEndpoints() {
        assertEquals(listOf(0, 5, 9, 14, 19), renderer.selectGaugeTickLabelIndices(20, 5))
        assertEquals(listOf(0, 4, 7, 10, 14), renderer.selectGaugeTickLabelIndices(15, 5))
        assertEquals((0 until 20).toList(), renderer.selectGaugeTickLabelIndices(20, 20))
        assertEquals(listOf(0, 19), renderer.selectGaugeTickLabelIndices(20, 2))
        assertEquals(emptyList<Int>(), renderer.selectGaugeTickLabelIndices(0, 5))
    }

    @Test fun backClosesAddMenuAndEmptyCategoriesExplainWhyNoOptionsRemain() {
        compose.setContent {
            var category by remember { mutableStateOf<String?>(null) }
            SensorsScreen(
                gauges = emptyList(),
                indicators = emptyList(),
                gaugeChoices = if (category == "gauge") ChoiceRequest(1, emptyList()) else null,
                chartChoices = if (category == "chart") ChoiceRequest(2, emptyList()) else null,
                indicatorChoices = if (category == "indicator") ChoiceRequest(3, emptyList()) else null,
                onAddGaugeRequest = { category = "gauge" },
                onAddChartRequest = { category = "chart" },
                onAddIndicatorRequest = { category = "indicator" },
                onGaugeChoicesConsumed = { category = null },
                onChartChoicesConsumed = { category = null },
                onIndicatorChoicesConsumed = { category = null },
                onAddGauge = {}, onAddIndicator = {}, onDeleteGauge = {}, onDeleteIndicator = {},
                onUpdateGauge = {}, onReorderGauges = {}, onReorderIndicators = {},
                presentationCatalog = presentationCatalog, renderer = renderer,
            )
        }
        val add = compose.onNodeWithTag("sensors-add")
        add.performClick()
        compose.onNodeWithTag("sensors-add-gauge").assertIsDisplayed()
        InstrumentationRegistry.getInstrumentation().sendKeyDownUpSync(android.view.KeyEvent.KEYCODE_BACK)
        compose.onNodeWithTag("sensors-add-gauge").assertDoesNotExist()
        for ((category, message) in listOf(
            "gauge" to R.string.all_gauges_added,
            "chart" to R.string.all_charts_added,
            "indicator" to R.string.all_indicators_added,
        )) {
            add.performClick()
            compose.onNodeWithTag("sensors-add-$category").performClick()
            compose.onNodeWithText(context.getString(message)).assertIsDisplayed()
            compose.onNodeWithText(context.getString(R.string.close)).performClick()
            compose.onNodeWithText(context.getString(message)).assertDoesNotExist()
        }
    }

    @Test fun addDialogsSelectGaugeAndIndicatorAndIndicatorDelete() {
        var addedGauge: GaugeType? = null
        var addedIndicator: IndicatorType? = null
        var deletedIndicator: IndicatorType? = null
        val gaugeOptions = GaugeType.entries.filterNot { it == GaugeType.VOLTAGE }.take(20) + GaugeType.VOLTAGE
        lateinit var indicatorChoices: androidx.compose.runtime.MutableState<ChoiceRequest<IndicatorType>?>
        compose.setContent { SecuComposeTheme {
            val gaugeChoices = remember { mutableStateOf<ChoiceRequest<GaugeType>?>(ChoiceRequest(1, gaugeOptions)) }
            indicatorChoices = remember { mutableStateOf<ChoiceRequest<IndicatorType>?>(null) }
            SensorsScreen(
                emptyList(), listOf(IndicatorItem(IndicatorState(0, IndicatorType.THROTTLE, 0), false)),
                gaugeChoices.value, indicatorChoices.value,
                {}, {}, { addedGauge = it }, { addedIndicator = it }, { gaugeChoices.value = null }, { indicatorChoices.value = null }, {}, { deletedIndicator = it }, {}, {}, {},

                    presentationCatalog = presentationCatalog, renderer = renderer,
                )
        } }
        compose.onNodeWithText(context.getString(presentationCatalog.gauge(GaugeType.VOLTAGE).title))
            .performScrollTo()
            .assertIsDisplayed()
            .performClick()
        compose.runOnIdle { assertEquals(GaugeType.VOLTAGE, addedGauge) }
        compose.runOnIdle { indicatorChoices.value = ChoiceRequest(2, listOf(IndicatorType.CHECK_ENGINE)) }
        compose.onNodeWithText(context.getString(presentationCatalog.indicatorTitle(IndicatorType.CHECK_ENGINE))).performClick()
        compose.runOnIdle { assertEquals(IndicatorType.CHECK_ENGINE, addedIndicator) }
        compose.onNodeWithTag("indicator-THROTTLE").performClick()
        compose.onNodeWithText(context.getString(R.string.delete)).performClick()
        compose.runOnIdle { assertEquals(IndicatorType.THROTTLE, deletedIndicator) }
    }

    @Test fun separateReorderCallbacksReceiveCopiedOrderedStatesOnDrop() {
        var savedGauges: List<GaugeState>? = null
        var savedIndicators: List<IndicatorState>? = null
        compose.setContent { SecuComposeTheme {
            Box(Modifier.requiredWidth(400.dp)) {
            SensorsScreen(
                listOf(GaugeItem(GaugeState(1, GaugeType.RPM, 0), "100"), GaugeItem(GaugeState(2, GaugeType.VOLTAGE, 1), "12.1")),
                listOf(IndicatorItem(IndicatorState(3, IndicatorType.THROTTLE, 0), false), IndicatorItem(IndicatorState(4, IndicatorType.GAS_VALVE, 1), true)),
                null, null, {}, {}, {}, {}, {}, {}, {}, {}, {}, { savedGauges = it }, { savedIndicators = it },

                    presentationCatalog = presentationCatalog, renderer = renderer,
                )
            }
        } }
        val gaugeSource = compose.onNodeWithTag("gauge-RPM").fetchSemanticsNode().boundsInRoot
        val gaugeTarget = compose.onNodeWithTag("gauge-VOLTAGE").fetchSemanticsNode().boundsInRoot
        compose.onNodeWithTag("gauge-RPM").performTouchInput {
            down(center); advanceEventTime(600)
            moveBy(Offset(gaugeTarget.left + gaugeTarget.width / 2f - gaugeSource.left - gaugeSource.width / 2f,
                gaugeTarget.top + gaugeTarget.height / 2f - gaugeSource.top - gaugeSource.height / 2f))
            up()
        }
        compose.runOnIdle {
            assertEquals(listOf(0, 1), savedGauges?.map { it.idx })
            assertEquals(listOf(GaugeType.VOLTAGE, GaugeType.RPM), savedGauges?.map { it.gaugeType })
            assertEquals(null, savedIndicators)
        }
        val indicatorSource = compose.onNodeWithTag("indicator-THROTTLE").fetchSemanticsNode().boundsInRoot
        val indicatorTarget = compose.onNodeWithTag("indicator-GAS_VALVE").fetchSemanticsNode().boundsInRoot
        compose.onNodeWithTag("indicator-THROTTLE").performTouchInput {
            down(center); advanceEventTime(600)
            moveBy(Offset(indicatorTarget.left + indicatorTarget.width / 2f - indicatorSource.left - indicatorSource.width / 2f,
                indicatorTarget.top + indicatorTarget.height / 2f - indicatorSource.top - indicatorSource.height / 2f))
            up()
        }
        compose.runOnIdle {
            assertEquals(listOf(0, 1), savedIndicators?.map { it.idx })
            assertEquals(listOf(IndicatorType.GAS_VALVE, IndicatorType.THROTTLE), savedIndicators?.map { it.indicatorType })
        }
    }

    @Test fun draggingGraphAcrossItsMatchingGaugeKeepsBothCardsAndPersistsMixedOrder() {
        var savedCards: List<GaugeState>? = null
        val rpm = GaugeType.RPM
        compose.setContent {
            SecuComposeTheme {
                Box(Modifier.requiredWidth(400.dp)) {
                    SensorsScreen(
                        gauges = listOf(
                            GaugeItem(GaugeState(1, rpm, 0, isNumericView = true), "1200"),
                            GaugeItem(GaugeState(2, rpm, 1, isChart = true), "1200"),
                        ),
                        indicators = emptyList(),
                        gaugeChoices = null,
                        indicatorChoices = null,
                        onAddGaugeRequest = {},
                        onAddIndicatorRequest = {},
                        onAddGauge = {},
                        onAddIndicator = {},
                        onGaugeChoicesConsumed = {},
                        onIndicatorChoicesConsumed = {},
                        onDeleteGauge = {},
                        onDeleteIndicator = {},
                        onUpdateGauge = {},
                        onReorderGauges = { savedCards = it },
                        onReorderIndicators = {},
                        presentationCatalog = presentationCatalog,
                        renderer = renderer,
                        chartSamples = mapOf(rpm to listOf(
                            org.secu3.android.domain.sensors.SensorChartSample(100L, 1_000f),
                            org.secu3.android.domain.sensors.SensorChartSample(200L, 1_200f),
                        )),
                    )
                }
            }
        }
        val gauge = compose.onNodeWithTag("gauge-${rpm.name}")
        val chart = compose.onNodeWithTag("sensor-chart-card-${rpm.name}")
        val source = chart.fetchSemanticsNode().boundsInRoot
        val target = gauge.fetchSemanticsNode().boundsInRoot
        chart.performTouchInput {
            down(center)
            advanceEventTime(600)
            moveBy(Offset(
                target.left + target.width / 2f - source.left - source.width / 2f,
                target.top + target.height / 2f - source.top - source.height / 2f,
            ))
            up()
        }
        compose.runOnIdle {
            assertEquals(listOf(true, false), savedCards?.map { it.isChart })
            assertEquals(listOf(0, 1), savedCards?.map { it.idx })
        }
        gauge.assertExists()
        chart.assertExists()
    }

    @Test fun draggingEitherGridDefersUpdatesToBothUntilDrop() {
        val reading = mutableStateOf("100")
        val active = mutableStateOf(false)
        compose.setContent {
            SecuComposeTheme {
                SensorsScreen(
                    listOf(GaugeItem(GaugeState(1, GaugeType.RPM, 0, true), reading.value)),
                    listOf(IndicatorItem(IndicatorState(2, IndicatorType.THROTTLE, 0), active.value)),
                    null, null, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {},
                    presentationCatalog = presentationCatalog, renderer = renderer,
                )
            }
        }
        val indicator = compose.onNodeWithTag("indicator-THROTTLE")
        compose.onNodeWithTag("gauge-RPM").performTouchInput {
            down(center); advanceEventTime(600); moveBy(Offset(2f, 0f))
        }
        compose.runOnIdle { active.value = true }
        indicator.assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, context.getString(R.string.sensors_status_accessibility_off)))
        compose.onNodeWithTag("gauge-RPM").performTouchInput { up() }
        compose.waitForIdle()
        indicator.assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, context.getString(R.string.sensors_status_accessibility_on)))

        indicator.performTouchInput { down(center); advanceEventTime(600); moveBy(Offset(2f, 0f)) }
        compose.runOnIdle { reading.value = "200" }
        compose.onNodeWithTag("gauge-RPM").assertTextContains("100")
        indicator.performTouchInput { up() }
        compose.waitForIdle()
        compose.onNodeWithTag("gauge-RPM").assertTextContains("200")
    }

    @Test fun activeGaugeFollowsFingerUntilDrop() {
        // Compact numeric cards keep both drag targets in the tablet viewport; dial sizing is tested separately.
        compose.setContent { SecuComposeTheme {
            Box(Modifier.width(280.dp)) {
                SensorsScreen(
                    listOf(
                        GaugeItem(GaugeState(1, GaugeType.RPM, 0, isNumericView = true), "100"),
                        GaugeItem(GaugeState(2, GaugeType.VOLTAGE, 1, isNumericView = true), "12"),
                    ), emptyList(),
                    null, null, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {},

                    presentationCatalog = presentationCatalog, renderer = renderer,
                )
            }
        } }
        val initialBounds = compose.onNodeWithTag("gauge-RPM").fetchSemanticsNode().boundsInRoot
        val neighborBounds = compose.onNodeWithTag("gauge-VOLTAGE").fetchSemanticsNode().boundsInRoot
        assertPlaced("RPM gauge", initialBounds)
        assertPlaced("Voltage gauge", neighborBounds)
        compose.onNodeWithTag("gauge-RPM").performTouchInput {
            down(center)
            advanceEventTime(600)
            moveBy(Offset(neighborBounds.center.x - initialBounds.center.x, neighborBounds.center.y - initialBounds.center.y))
        }
        compose.waitForIdle()
        val draggedBounds = compose.onNodeWithTag("gauge-RPM").fetchSemanticsNode().boundsInRoot
        val previewBounds = compose.onNodeWithTag("gauge-VOLTAGE").fetchSemanticsNode().boundsInRoot
        org.junit.Assert.assertTrue("active card should follow the finger", draggedBounds.top > initialBounds.top + 50f)
        org.junit.Assert.assertTrue("neighbor should preview into the vacated slot", previewBounds.top < neighborBounds.top - 50f)
        compose.onNodeWithTag("gauge-RPM").performTouchInput { up() }
        compose.waitForIdle()
        val droppedRpm = compose.onNodeWithTag("gauge-RPM").fetchSemanticsNode().boundsInRoot
        val droppedVoltage = compose.onNodeWithTag("gauge-VOLTAGE").fetchSemanticsNode().boundsInRoot
        org.junit.Assert.assertTrue("drop should commit the previewed slot order", droppedVoltage.top < droppedRpm.top)
    }

    @Test fun activeIndicatorPreviewsNeighborMovingToVacatedSlot() {
        compose.setContent { SecuComposeTheme {
            Box(Modifier.width(280.dp)) {
                SensorsScreen(
                    emptyList(), listOf(
                        IndicatorItem(IndicatorState(1, IndicatorType.THROTTLE, 0), false),
                        IndicatorItem(IndicatorState(2, IndicatorType.GAS_VALVE, 1), true),
                    ), null, null, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {},

                    presentationCatalog = presentationCatalog, renderer = renderer,
                )
            }
        } }
        val throttleStart = compose.onNodeWithTag("indicator-THROTTLE").fetchSemanticsNode().boundsInRoot
        val gasStart = compose.onNodeWithTag("indicator-GAS_VALVE").fetchSemanticsNode().boundsInRoot
        compose.onNodeWithTag("indicator-THROTTLE").performTouchInput {
            down(center)
            advanceEventTime(600)
            moveBy(Offset(gasStart.center.x - throttleStart.center.x, gasStart.center.y - throttleStart.center.y))
        }
        compose.waitForIdle()
        val throttleDragged = compose.onNodeWithTag("indicator-THROTTLE").fetchSemanticsNode().boundsInRoot
        val gasPreview = compose.onNodeWithTag("indicator-GAS_VALVE").fetchSemanticsNode().boundsInRoot
        org.junit.Assert.assertTrue(throttleDragged.top > throttleStart.top + 20f)
        org.junit.Assert.assertTrue("indicator neighbor should move into the open slot", gasPreview.top < gasStart.top - 20f)
        compose.onNodeWithTag("indicator-THROTTLE").performTouchInput { up() }
        compose.waitForIdle()
        org.junit.Assert.assertTrue(
            compose.onNodeWithTag("indicator-GAS_VALVE").fetchSemanticsNode().boundsInRoot.top <
                compose.onNodeWithTag("indicator-THROTTLE").fetchSemanticsNode().boundsInRoot.top,
        )
    }

    @Test fun previewMovesNeighborSmoothlyUnderControlledClock() {
        // Keep both drag targets in the tablet viewport for a reliable drag gesture.
        compose.mainClock.autoAdvance = false
        var savedOrder: List<GaugeState>? = null
        compose.setContent { SecuComposeTheme {
            Box(Modifier.requiredWidth(400.dp)) {
            SensorsScreen(
                listOf(
                    GaugeItem(GaugeState(1, GaugeType.RPM, 0, isNumericView = true), "100"),
                    GaugeItem(GaugeState(2, GaugeType.VOLTAGE, 1, isNumericView = true), "12"),
                ), emptyList(), null, null,
                {}, {}, {}, {}, {}, {}, {}, {}, {}, { savedOrder = it }, {},

                    presentationCatalog = presentationCatalog, renderer = renderer,
                )
            }
        } }
        compose.waitForIdle()
        val sourceBounds = compose.onNodeWithTag("gauge-RPM").fetchSemanticsNode().boundsInRoot
        val neighborStart = compose.onNodeWithTag("gauge-VOLTAGE").fetchSemanticsNode().boundsInRoot
        val horizontal = neighborStart.left != sourceBounds.left
        fun position(bounds: androidx.compose.ui.geometry.Rect) = if (horizontal) bounds.left else bounds.top
        val sourcePosition = position(sourceBounds)
        assertPlaced("RPM gauge", sourceBounds)
        assertPlaced("Voltage gauge", neighborStart)
        val delta = Offset(neighborStart.center.x - compose.onNodeWithTag("gauge-RPM").fetchSemanticsNode().boundsInRoot.center.x,
            neighborStart.center.y - compose.onNodeWithTag("gauge-RPM").fetchSemanticsNode().boundsInRoot.center.y)
        compose.onNodeWithTag("gauge-RPM").performTouchInput {
            down(center)
            advanceEventTime(600)
            moveBy(delta)
        }
        compose.waitForIdle()
        compose.mainClock.advanceTimeBy(100)
        compose.waitForIdle()
        val midpointPosition = position(compose.onNodeWithTag("gauge-VOLTAGE").fetchSemanticsNode().boundsInRoot)
        org.junit.Assert.assertTrue("neighbor should be between its start and destination mid-animation", midpointPosition < position(neighborStart) && midpointPosition > sourcePosition)

        compose.mainClock.advanceTimeBy(160)
        compose.waitForIdle()
        val destinationPosition = position(compose.onNodeWithTag("gauge-VOLTAGE").fetchSemanticsNode().boundsInRoot)
        assertEquals(sourcePosition, destinationPosition, 1f)

        compose.onNodeWithTag("gauge-RPM").performTouchInput { up() }
        compose.mainClock.advanceTimeBy(48)
        compose.waitForIdle()
        assertEquals("committing after preview settles should not move the neighbor", destinationPosition,
            position(compose.onNodeWithTag("gauge-VOLTAGE").fetchSemanticsNode().boundsInRoot), 1f)
        assertEquals(listOf(GaugeType.VOLTAGE, GaugeType.RPM), savedOrder?.map { it.gaugeType })
        compose.mainClock.autoAdvance = true
    }

    @Test fun earlyDropWaitsOnlyForRemainingPreviewAnimation() {
        // Keep both drag targets in the tablet viewport for a reliable drag gesture.
        compose.mainClock.autoAdvance = false
        var savedOrder: List<GaugeState>? = null
        compose.setContent { SecuComposeTheme {
            SensorsScreen(
                listOf(
                    GaugeItem(GaugeState(1, GaugeType.RPM, 0, isNumericView = true), "100"),
                    GaugeItem(GaugeState(2, GaugeType.VOLTAGE, 1, isNumericView = true), "12"),
                ), emptyList(), null, null,
                {}, {}, {}, {}, {}, {}, {}, {}, {}, { savedOrder = it }, {},

                    presentationCatalog = presentationCatalog, renderer = renderer,
                )
        } }
        compose.waitForIdle()
        val source = compose.onNodeWithTag("gauge-RPM").fetchSemanticsNode().boundsInRoot
        val target = compose.onNodeWithTag("gauge-VOLTAGE").fetchSemanticsNode().boundsInRoot
        assertPlaced("RPM gauge", source)
        assertPlaced("Voltage gauge", target)
        compose.onNodeWithTag("gauge-RPM").performTouchInput {
            down(center)
            advanceEventTime(600)
            moveBy(Offset(target.center.x - source.center.x, target.center.y - source.center.y))
        }
        compose.waitForIdle()
        compose.mainClock.advanceTimeBy(100)
        compose.waitForIdle()
        compose.onNodeWithTag("gauge-RPM").performTouchInput { up() }
        compose.mainClock.advanceTimeBy(100)
        compose.waitForIdle()
        assertEquals("drop must wait for the remaining preview animation", null, savedOrder)
        compose.mainClock.advanceTimeBy(150)
        compose.waitForIdle()
        assertEquals(listOf(GaugeType.VOLTAGE, GaugeType.RPM), savedOrder?.map { it.gaugeType })
        compose.mainClock.autoAdvance = true
    }

    private fun assertPlaced(label: String, bounds: androidx.compose.ui.geometry.Rect) {
        org.junit.Assert.assertTrue("$label must be placed before the drag; got $bounds", bounds.width > 0f && bounds.height > 0f)
    }

    @Test fun repeatedTargetEventsKeepPreviewStableAndReturningHomeCancelsReorder() {
        var savedOrder: List<GaugeState>? = null
        compose.setContent { SecuComposeTheme {
            SensorsScreen(
                listOf(
                    GaugeItem(GaugeState(1, GaugeType.RPM, 0), "100"),
                    GaugeItem(GaugeState(2, GaugeType.VOLTAGE, 1), "12"),
                ), emptyList(), null, null,
                {}, {}, {}, {}, {}, {}, {}, {}, {}, { savedOrder = it }, {},

                    presentationCatalog = presentationCatalog, renderer = renderer,
                )
        } }
        val source = compose.onNodeWithTag("gauge-RPM").fetchSemanticsNode().boundsInRoot
        val target = compose.onNodeWithTag("gauge-VOLTAGE").fetchSemanticsNode().boundsInRoot
        val delta = Offset(target.center.x - source.center.x, target.center.y - source.center.y)
        compose.onNodeWithTag("gauge-RPM").performTouchInput {
            down(center)
            advanceEventTime(600)
            moveBy(delta)
        }
        compose.waitForIdle()
        val firstPreview = compose.onNodeWithTag("gauge-VOLTAGE").fetchSemanticsNode().boundsInRoot.top

        compose.onNodeWithTag("gauge-RPM").performTouchInput {
            moveBy(Offset(1f, 0f))
            moveBy(Offset(-1f, 0f))
        }
        compose.waitForIdle()
        val repeatedPreview = compose.onNodeWithTag("gauge-VOLTAGE").fetchSemanticsNode().boundsInRoot.top
        assertEquals("repeated events over the same target must not oscillate", firstPreview, repeatedPreview, 1f)

        compose.onNodeWithTag("gauge-RPM").performTouchInput { moveBy(Offset(-delta.x, -delta.y)) }
        compose.waitForIdle()
        val homePreview = compose.onNodeWithTag("gauge-VOLTAGE").fetchSemanticsNode().boundsInRoot.top
        assertEquals("returning the finger to the source restores the base preview", target.top, homePreview, 1f)
        compose.onNodeWithTag("gauge-RPM").performTouchInput { up() }
        compose.waitForIdle()
        assertEquals(listOf(GaugeType.RPM, GaugeType.VOLTAGE), savedOrder?.map { it.gaugeType })
    }

    @Test fun packetAndMembershipUpdatesDoNotUndoPendingDropOrder() {
        val packetItems = mutableStateOf(listOf(
            GaugeItem(GaugeState(1, GaugeType.RPM, 0, true), "100"),
            GaugeItem(GaugeState(2, GaugeType.VOLTAGE, 1, true), "12"),
        ))
        compose.setContent {
            val density = LocalDensity.current.density
            CompositionLocalProvider(LocalDensity provides Density(density, 1f)) {
                SecuComposeTheme {
                    Box(Modifier.requiredWidth(400.dp)) {
                        SensorsScreen(
                            packetItems.value, emptyList(), null, null,
                            {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {},

                    presentationCatalog = presentationCatalog, renderer = renderer,
                )
                    }
                }
            }
        }
        val sourceBounds = compose.onNodeWithTag("gauge-RPM").fetchSemanticsNode().boundsInRoot
        val targetBounds = compose.onNodeWithTag("gauge-VOLTAGE").fetchSemanticsNode().boundsInRoot
        compose.onNodeWithTag("gauge-RPM").performTouchInput {
            down(center); advanceEventTime(600)
            moveBy(Offset(targetBounds.left + targetBounds.width / 2f - sourceBounds.left - sourceBounds.width / 2f,
                targetBounds.top + targetBounds.height / 2f - sourceBounds.top - sourceBounds.height / 2f))
            up()
        }
        val savedOrder = listOf(
            compose.onNodeWithTag("gauge-VOLTAGE").fetchSemanticsNode().boundsInRoot.left,
            compose.onNodeWithTag("gauge-RPM").fetchSemanticsNode().boundsInRoot.left,
        )
        org.junit.Assert.assertTrue(savedOrder[0] < savedOrder[1])

        // A packet with stale persisted order arrives after drag completion.
        compose.runOnIdle { packetItems.value = packetItems.value.map { it.copy(value = "updated") } }
        val staleOrder = listOf(
            compose.onNodeWithTag("gauge-VOLTAGE").fetchSemanticsNode().boundsInRoot.left,
            compose.onNodeWithTag("gauge-RPM").fetchSemanticsNode().boundsInRoot.left,
        )
        org.junit.Assert.assertTrue(staleOrder[0] < staleOrder[1])

        // A newly added gauge joins the pending order without moving its existing entries.
        compose.runOnIdle {
            packetItems.value = packetItems.value + GaugeItem(GaugeState(3, GaugeType.MAP, 2, true), "1.0")
        }
        val mapTop = compose.onNodeWithTag("gauge-MAP").fetchSemanticsNode().boundsInRoot.top
        val rpmTop = compose.onNodeWithTag("gauge-RPM").fetchSemanticsNode().boundsInRoot.top
        org.junit.Assert.assertTrue(mapTop > rpmTop)

        // A removed gauge is pruned from the pending order and the remaining database order is accepted.
        compose.runOnIdle { packetItems.value = listOf(packetItems.value[0], packetItems.value[2]) }
        compose.onNodeWithTag("gauge-RPM").assertIsDisplayed()
        compose.onNodeWithTag("gauge-MAP").assertIsDisplayed()
        compose.onAllNodesWithTag("gauge-VOLTAGE").assertCountEquals(0)
    }

    @Test fun cancellingDragAfterPacketUpdateKeepsPendingOrderAndReconciles() {
        val packetItems = mutableStateOf(listOf(
            GaugeItem(GaugeState(1, GaugeType.RPM, 0, true), "100"),
            GaugeItem(GaugeState(2, GaugeType.VOLTAGE, 1, true), "12"),
        ))
        compose.setContent { SecuComposeTheme {
            Box(Modifier.width(280.dp)) {
                SensorsScreen(
                    packetItems.value, emptyList(), null, null,
                    {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {},
                    onReorderingChanged = { active ->
                        if (active) packetItems.value = packetItems.value.map { it.copy(value = "4321") }
                    },

                    presentationCatalog = presentationCatalog, renderer = renderer,
                )
            }
        } }
        val source = compose.onNodeWithTag("gauge-RPM").fetchSemanticsNode().boundsInRoot
        val target = compose.onNodeWithTag("gauge-VOLTAGE").fetchSemanticsNode().boundsInRoot
        compose.onNodeWithTag("gauge-RPM").performTouchInput {
            down(center)
            advanceEventTime(600)
            moveBy(Offset(target.center.x - source.center.x, target.center.y - source.center.y))
            up()
        }
        compose.waitForIdle()
        val movedOrder = listOf(
            compose.onNodeWithTag("gauge-VOLTAGE").fetchSemanticsNode().boundsInRoot.top,
            compose.onNodeWithTag("gauge-RPM").fetchSemanticsNode().boundsInRoot.top,
        )
        org.junit.Assert.assertTrue(movedOrder[0] < movedOrder[1])

        val voltage = compose.onNodeWithTag("gauge-VOLTAGE").fetchSemanticsNode().boundsInRoot
        val rpm = compose.onNodeWithTag("gauge-RPM").fetchSemanticsNode().boundsInRoot
        compose.onNodeWithTag("gauge-VOLTAGE").performTouchInput {
            down(center)
            advanceEventTime(600)
            moveBy(Offset(rpm.center.x - voltage.center.x, rpm.center.y - voltage.center.y))
            cancel()
        }
        compose.waitForIdle()
        val orderAfterCancel = listOf(
            compose.onNodeWithTag("gauge-VOLTAGE").fetchSemanticsNode().boundsInRoot.top,
            compose.onNodeWithTag("gauge-RPM").fetchSemanticsNode().boundsInRoot.top,
        )
        org.junit.Assert.assertTrue("cancel must preserve the prior pending order", orderAfterCancel[0] < orderAfterCancel[1])
        val voltageAfterCancel = compose.onNodeWithTag("gauge-VOLTAGE").fetchSemanticsNode().boundsInRoot
        val rpmAfterCancel = compose.onNodeWithTag("gauge-RPM").fetchSemanticsNode().boundsInRoot
        assertEquals("cancel keeps the first row at its original top", voltage.top, voltageAfterCancel.top, 1f)
        assertEquals("cancel keeps the first card in its slot", voltage.left, voltageAfterCancel.left, 1f)
        assertEquals("cancel keeps the second card in its slot", rpm.left, rpmAfterCancel.left, 1f)
        val rowGapBeforeCancel = rpm.top - voltage.bottom
        val rowGapAfterCancel = rpmAfterCancel.top - voltageAfterCancel.bottom
        assertEquals("row gap matches the card gutters before cancel", with(compose.density) { 16.dp.toPx() }, rowGapBeforeCancel, 1f)
        assertEquals("cancel leaves no drag offset in the row gap", rowGapBeforeCancel, rowGapAfterCancel, 1f)
        // The longer packet readings may naturally change the first row's height at the narrower card width.
        compose.onNodeWithTag("gauge-RPM").assertTextContains("4321")
    }

    @Test fun reorderedGaugeAndIndicatorOrderSurvivesDatabaseReopen() = runBlocking {
        val name = "sensor-order-${System.nanoTime()}.db"
        val first = Room.databaseBuilder(context, AppDatabase::class.java, name).build()
        first.gaugeStateDao().insertAll(listOf(
            GaugeState(gaugeType = GaugeType.RPM, idx = 0),
            GaugeState(gaugeType = GaugeType.VOLTAGE, idx = 1),
            GaugeState(gaugeType = GaugeType.RPM, idx = 2, isChart = true),
        ))
        first.indicatorStateDao().insertAll(listOf(
            IndicatorState(indicatorType = IndicatorType.THROTTLE, idx = 0),
            IndicatorState(indicatorType = IndicatorType.GAS_VALVE, idx = 1),
        ))
        first.gaugeStateDao().updateAll(listOf(
            first.gaugeStateDao().getChartByGaugeType(GaugeType.RPM)!!.copy(idx = 0),
            first.gaugeStateDao().getByGaugeType(GaugeType.VOLTAGE)!!.copy(idx = 1),
            first.gaugeStateDao().getByGaugeType(GaugeType.RPM)!!.copy(idx = 2, isNumericView = true),
        ))
        first.indicatorStateDao().updateAll(listOf(
            first.indicatorStateDao().getByIndicatorType(IndicatorType.GAS_VALVE)!!.copy(idx = 0),
            first.indicatorStateDao().getByIndicatorType(IndicatorType.THROTTLE)!!.copy(idx = 1),
        ))
        first.close()

        val reopened = Room.databaseBuilder(context, AppDatabase::class.java, name).build()
        try {
            assertEquals(
                listOf(GaugeType.RPM to true, GaugeType.VOLTAGE to false, GaugeType.RPM to false),
                reopened.gaugeStateDao().getAllOrderByIdx().map { it.gaugeType to it.isChart },
            )
            assertEquals(2, reopened.gaugeStateDao().getByGaugeType(GaugeType.RPM)?.idx)
            assertEquals(0, reopened.gaugeStateDao().getChartByGaugeType(GaugeType.RPM)?.idx)
            assertEquals(true, reopened.gaugeStateDao().getByGaugeType(GaugeType.RPM)?.isNumericView)
            assertEquals(listOf(IndicatorType.GAS_VALVE, IndicatorType.THROTTLE), reopened.indicatorStateDao().getAllOrderByIdx().map { it.indicatorType })
        } finally {
            reopened.close()
            context.deleteDatabase(name)
        }
    }
}
