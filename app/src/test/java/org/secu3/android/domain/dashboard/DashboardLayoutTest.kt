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

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.secu3.android.models.DashboardGaugeStyle
import org.secu3.android.models.sensors.GaugeType
import org.secu3.android.models.sensors.IndicatorType

class DashboardLayoutTest {
    @Test
    fun leadingPositionsExcludeTheSignFractionAndMissingReadings() {
        val style = DashboardNumberStyle(minimumDigits = 4)
        for ((value, expected) in mapOf("—" to 0, "0" to 3, "-5.20" to 3, "85.60" to 2,
            "850" to 1, "3850" to 0, "12345" to 0)) {
            assertEquals(value, expected, style.leadingPositions(value))
            assertEquals(0, DashboardNumberStyle().leadingPositions(value))
        }
    }

    @Test
    fun orientationStaysWithTheLayerWhenDuplicatingAndRebinding() {
        val bounds = DashboardBounds(.1f, .1f, .2f, .3f)
        val bar = DashboardElement("bar", DashboardKind.Bar, bounds, gauge = GaugeType.RPM,
            barVertical = true, barReversed = true, barStyle = DashboardBarStyle.Led, barSegments = 37,
            barThickness = 85, barShowTicks = false, barShowMarker = false, barShowValue = false,
            barFromZero = true, barColorZones = true, numberStyle = DashboardNumberStyle(DashboardNumberFont.Racing))
        val icon = DashboardElement("icon", DashboardKind.Icon, bounds, iconRotation = 270)
        val changed = DashboardLayout(listOf(bar, icon)).change(bar.copy(gauge = GaugeType.FUEL_LEVEL))
        assertEquals(bar.copy(gauge = GaugeType.FUEL_LEVEL), changed.elements.first())
        val (layout, ids) = changed.duplicate(setOf(bar.id, icon.id))
        val copies = layout.elements.filter { it.id in ids }
        assertEquals(changed.elements.first(), copies.first().copy(id = bar.id, bounds = bounds))
        assertEquals(270, copies.last().iconRotation)
    }

    @Test
    fun duplicatingAnIndicatorPreservesHiddenTransparentAndAutomaticBackgrounds() {
        val lamp = DashboardElement(
            "lamp", DashboardKind.Indicator, DashboardBounds(.1f, .1f, .2f, .1f),
            indicator = IndicatorType.UNIV_OUT2,
            active = DashboardAppearance(color = 0xffffffff, background = 0x80ef5350),
            inactive = DashboardAppearance(visible = false, background = 0L),
        )
        val (layout, selected) = DashboardLayout(listOf(lamp)).duplicate(setOf(lamp.id))
        val duplicate = layout.elements.single { it.id in selected }
        assertNotEquals(lamp.id, duplicate.id)
        for (condition in DashboardCondition.entries) {
            assertEquals(lamp.appearance(condition), duplicate.appearance(condition))
        }
    }

    @Test
    fun roundingUsesDecimalStepsAndTiesAwayFromZero() {
        val item = DashboardElement("rpm", DashboardKind.Value, DashboardBounds(0f, 0f, .5f, .5f), gauge = GaugeType.RPM)
        assertEquals(825f, item.rounded(825f))
        assertEquals(850f, item.copy(roundingStep = 50f).rounded(825f))
        assertEquals(-15f, item.copy(roundingStep = 5f).rounded(-12.5f))
        assertEquals(14.4f, item.copy(roundingStep = .1f).rounded(14.35f))
        assertEquals(0f, item.copy(roundingStep = .1f).rounded(-.01f))
        assertEquals(.015f, item.copy(roundingStep = .005f).rounded(.0125f))
    }

    @Test
    fun processingFollowsCopiesButResetsOnTripSourceChange() {
        val item = DashboardElement("fuel", DashboardKind.Dial, DashboardBounds(0f, 0f, .5f, .5f),
            gauge = GaugeType.FUEL_CONSUMPTION, averageMillis = 500, roundingStep = .1f)
        val layout = DashboardLayout(listOf(item)).duplicate(setOf(item.id)).first
        assertTrue(layout.elements.all { it.averageMillis == 500 && it.roundingStep == .1f })
        val changed = layout.change(item.copy(trip = true)).elements.single { it.id == item.id }
        assertEquals(0, changed.averageMillis)
        assertEquals(null, changed.roundingStep)
    }

    @Test
    fun scaleRangeFollowsAnInstrumentUntilItsSourceChanges() {
        val range = DashboardScaleRange(-1.5f, 45f)
        assertTrue(range.isValid())
        for (max in listOf(-2f, -1.5f, Float.NaN, Float.POSITIVE_INFINITY)) {
            assertFalse(range.copy(max = max).isValid())
        }
        for (kind in listOf(DashboardKind.Dial, DashboardKind.Bar, DashboardKind.Graph)) {
            val item = DashboardElement("a", kind, DashboardBounds(0f, 0f, .5f, .5f), gauge = GaugeType.CONSUMED_FUEL)
            val layout = DashboardLayout(listOf(item, item.copy(id = "b"))).change(item.copy(scaleRange = range))
            val edited = layout.elements.first()
            assertEquals(range, edited.scaleRange)
            assertEquals(null, layout.elements.last().scaleRange)
            assertEquals(null, layout.change(edited.copy(trip = true)).elements.first().scaleRange)
            assertEquals(null, layout.change(edited.copy(gauge = GaugeType.VOLTAGE)).elements.first().scaleRange)
        }
    }

    @Test
    fun templatesKeepAllWarningsAndHaveNonOverlappingEditableLayers() {
        assertEquals(DashboardLayout.factory(), DashboardTemplate.Classic.layout())
        assertEquals(DashboardLayout(), DashboardTemplate.Empty.layout())
        for (template in DashboardTemplate.entries.filterNot { it == DashboardTemplate.Empty }) {
            val elements = template.layout().elements
            assertTrue(elements.containsAll(DashboardLayout.warningLayers()))
            assertEquals(elements.size, elements.distinctBy { it.id }.size)
            for (item in elements) {
                assertTrue("$template / ${item.id}", item.bounds.isValid())
                if (item.parentId != null) assertTrue(elements.any { it.id == item.parentId && it.kind == DashboardKind.Group })
            }
            for (siblings in elements.groupBy { it.parentId }.values) {
                siblings.forEachIndexed { index, item ->
                    val a = item.bounds
                    for (other in siblings.drop(index + 1)) {
                        val b = other.bounds
                        assertTrue("$template / ${item.id} overlaps ${other.id}",
                            a.x + a.width <= b.x + .0001f || b.x + b.width <= a.x + .0001f ||
                                a.y + a.height <= b.y + .0001f || b.y + b.height <= a.y + .0001f)
                    }
                }
            }
        }
    }

    @Test
    fun travelSeparatesTripValuesFromTotalDistanceAndInstantConsumption() {
        val travel = DashboardTemplate.Travel.layout()
        val values = travel.elements.filter { it.kind == DashboardKind.Value }.mapNotNull { it.source }.toSet()
        assertEquals(setOf(
            DashboardSource(GaugeType.VEHICLE_SPEED), DashboardSource(GaugeType.DISTANCE),
            DashboardSource(GaugeType.FUEL_CONSUMPTION), DashboardSource(GaugeType.DISTANCE, trip = true),
            DashboardSource(GaugeType.FUEL_CONSUMPTION, trip = true), DashboardSource(GaugeType.CONSUMED_FUEL, trip = true),
        ), values)
        for (group in travel.elements.filter { it.kind == DashboardKind.Group && it.packVisibleChildren != true }) {
            val parts = travel.elements.filter { it.parentId == group.id }
            assertEquals(1, parts.filterNot { it.kind == DashboardKind.Icon }.map { it.source }.distinct().size)
        }
    }

    @Test
    fun tripSourceIsPreservedForAllInstrumentKindsAndReadoutChildren() {
        val kinds = listOf(DashboardKind.Value, DashboardKind.Dial, DashboardKind.Bar,
            DashboardKind.Graph, DashboardKind.Caption, DashboardKind.Unit)
        for (gauge in listOf(GaugeType.DISTANCE, GaugeType.CONSUMED_FUEL, GaugeType.FUEL_CONSUMPTION)) {
            val source = DashboardSource(gauge, trip = true)
            for (kind in kinds) {
                val added = DashboardLayout().add(kind, null, source).first.elements.single()
                assertEquals(source, added.source)
            }
            val readout = DashboardLayout().addReadout(source).first
            assertEquals(listOf(source, source, source), readout.elements.mapNotNull { it.source })
        }
    }

    @Test
    fun singleAlignmentUsesFreeParentContentAndDoesNotResizeSmallLayers() {
        val group = DashboardElement("g", DashboardKind.Group, DashboardBounds(.1f, .2f, .7f, .6f), padding = 12f)
        val b = DashboardBounds(.2f, .3f, .01f, .1f)
        val child = DashboardElement("c", DashboardKind.Text, b, parentId = group.id)
        val layout = DashboardLayout(listOf(group, child))
        val cases = mapOf(
            DashboardArrangement.Left to b.copy(x = 0f), DashboardArrangement.CenterX to b.copy(x = .495f),
            DashboardArrangement.Right to b.copy(x = .99f), DashboardArrangement.Top to b.copy(y = 0f),
            DashboardArrangement.CenterY to b.copy(y = .45f), DashboardArrangement.Bottom to b.copy(y = .9f),
        )
        for ((action, expected) in cases) {
            val result = layout.arrange(setOf(child.id), action)
            assertEquals(group, result.elements.first())
            assertBounds(expected, result.elements.last().bounds)
            assertEquals(result, result.arrange(setOf(child.id), action))
        }
        val moved = layout.arrange(setOf(group.id), DashboardArrangement.Left)
        assertEquals(0f, moved.elements.first().bounds.x)
        assertEquals(child, moved.elements.last())
    }

    @Test
    fun alignmentUsesSelectionEnvelopeAndSizingClampsCentersInsideParent() {
        val a = DashboardElement("a", DashboardKind.Text, DashboardBounds(.01f, .1f, .2f, .35f))
        val b = a.copy(id = "b", bounds = DashboardBounds(.5f, .8f, .4f, .1f))
        val original = DashboardLayout(listOf(a, b))
        val ids = setOf("b", "a")
        val centered = original.arrange(ids, DashboardArrangement.CenterX).arrange(ids, DashboardArrangement.CenterY)
        assertBounds(a.bounds.copy(x = .355f, y = .325f), centered.elements.first().bounds)
        assertBounds(b.bounds.copy(x = .255f, y = .45f), centered.elements.last().bounds)
        val edges = original.arrange(ids, DashboardArrangement.Right).arrange(ids, DashboardArrangement.Bottom)
        assertBounds(a.bounds.copy(x = .7f, y = .55f), edges.elements.first().bounds)
        assertEquals(b, edges.elements.last())
        val width = original.arrange(ids, DashboardArrangement.MatchWidth)
        assertBounds(a.bounds.copy(x = 0f, width = .4f), width.elements.first().bounds)
        assertEquals(b, width.elements.last())
        val size = width.arrange(ids, DashboardArrangement.MatchHeight)
        assertBounds(b.bounds.copy(y = .65f, height = .35f), size.elements.last().bounds)
        assertEquals(size, original.arrange(ids, DashboardArrangement.MatchSize))
    }

    @Test
    fun distributingUnequalLayersKeepsEndsAndDocumentOrderOnBothAxes() {
        val a = DashboardElement("a", DashboardKind.Text, DashboardBounds(.1f, .1f, .2f, .1f))
        val b = a.copy(id = "b", bounds = DashboardBounds(.2f, .16f, .1f, .3f))
        val c = a.copy(id = "c", bounds = DashboardBounds(.7f, .8f, .15f, .2f))
        val original = DashboardLayout(listOf(c, a, b))
        val ids = setOf("a", "b", "c")
        val result = original.arrange(ids, DashboardArrangement.SpaceX).arrange(ids, DashboardArrangement.SpaceY)
        assertEquals(listOf(c, a), result.elements.take(2))
        assertBounds(b.bounds.copy(x = .45f, y = .35f), result.elements.last().bounds)
        assertEquals(result, result.arrange(ids, DashboardArrangement.SpaceX))
        assertEquals(original, original.arrange(setOf("a", "b"), DashboardArrangement.SpaceX))
        val crowded = original.change(b.copy(bounds = b.bounds.copy(width = .6f)))
        assertEquals(crowded, crowded.arrange(ids, DashboardArrangement.SpaceX))
    }

    @Test
    fun arrangementRejectsPackedChildrenMixedFramesAndMissingLayers() {
        val layout = DashboardLayout.factory()
        for (ids in listOf(emptySet(), setOf("oil"), setOf("left", "missing"), setOf("fuel", "fuel-icon"),
            setOf("fuel-icon", "voltage-icon"), setOf("connection", "oil"))) {
            assertFalse(layout.canArrange(ids))
            for (action in DashboardArrangement.entries) assertEquals(layout, layout.arrange(ids, action))
        }
        assertTrue(layout.canArrange(setOf("warnings", "left")))
        assertTrue(layout.canArrange(setOf("fuel-value", "fuel-unit")))
        assertEquals(layout, layout.arrange(setOf("fuel", "voltage", "coolant"), DashboardArrangement.SpaceX))
    }

    @Test
    fun movingLayerUsesOnlySiblingSlotsAndPreservesGroupGeometry() {
        val original = DashboardLayout.factory()
        val moved = original.moveLayer("fuel", "warnings")
        assertEquals(listOf("left", "right", "fuel", "warnings", "coolant", "voltage"),
            moved.elements.filter { it.parentId == null }.map { it.id })
        assertEquals(original.elements.associateBy { it.id }, moved.elements.associateBy { it.id })
        for ((index, child) in original.elements.withIndex()) {
            if (child.parentId != null) assertEquals(child, moved.elements[index])
        }
        assertEquals(original, moved.moveLayer("fuel", "voltage"))
        assertEquals(original, original.moveLayer("fuel", "fuel"))
        assertEquals(original, original.moveLayer("oil", "fuel"))
        assertEquals(original, original.moveLayer("oil", "coolant-unit"))
        assertEquals(original, original.moveLayer("left", "missing"))
        assertEquals(original, original.moveLayer("missing", "left"))
    }

    @Test
    fun movingPackedChildReordersHiddenSiblingsWithoutChangingTheirBounds() {
        val original = DashboardLayout.factory()
        val moved = original.moveLayer("lock", "check-engine")
        val siblings = moved.elements.filter { it.parentId == "warnings" }
        assertEquals(listOf("connection", "lock", "check-engine", "oil"), siblings.take(4).map { it.id })
        assertEquals(original.elements.associateBy { it.id }, moved.elements.associateBy { it.id })
        assertEquals(original, moved.moveLayer("lock", "oil"))
    }

    @Test
    fun addingWithSourcePreservesGroupAndSelectsOnlyTheNewLayer() {
        val start = DashboardLayout.factory()
        val (updated, selected) = start.add(DashboardKind.Bar, "fuel-value", source = DashboardSource(GaugeType.MAP))
        val bar = updated.elements.last()
        assertEquals("fuel", bar.parentId)
        assertEquals(GaugeType.MAP, bar.gauge)
        assertEquals(setOf(bar.id), selected)
        assertEquals(start.elements, updated.elements.dropLast(1))
        val (indicators, _) = updated.add(DashboardKind.Indicator, "warnings", systemSignal = DashboardSignal.Overheat)
        val warning = indicators.elements.last()
        assertEquals("warnings", warning.parentId)
        assertEquals(DashboardSignal.Overheat, warning.systemSignal)
        assertEquals(null, warning.indicator)
        val (icons, _) = indicators.add(DashboardKind.Icon, null, indicator = IndicatorType.COOLING_FAN)
        assertEquals(IndicatorType.COOLING_FAN, icons.elements.last().indicator)
        assertEquals(null, icons.elements.last().systemSignal)
    }

    @Test
    fun readoutBindsAllThreeChildrenToTheChosenGauge() {
        val (layout, selected) = DashboardLayout().addReadout(DashboardSource(GaugeType.TEMPERATURE))
        val group = layout.elements.single { it.kind == DashboardKind.Group }
        assertEquals(setOf(group.id), selected)
        val parts = layout.elements.filter { it.parentId == group.id }
        assertEquals(listOf(DashboardKind.Caption, DashboardKind.Value, DashboardKind.Unit), parts.map { it.kind })
        assertTrue(parts.all { it.gauge == GaugeType.TEMPERATURE })
    }

    @Test
    fun limitsMatchOnlyAvailableReadingsAndPreferCriticalBands() {
        val limits = DashboardLimits(listOf(
            DashboardLimit(DashboardBand.CriticalLow, -10f),
            DashboardLimit(DashboardBand.Low, 1f),
            DashboardLimit(DashboardBand.High, 80f),
            DashboardLimit(DashboardBand.CriticalHigh, 95f, 0xffee3322),
        ))
        assertTrue(limits.isValid())
        assertEquals(DashboardBand.CriticalLow, limits.match(-11f)?.band)
        assertEquals(DashboardBand.Low, limits.match(-10f)?.band)
        assertEquals(DashboardBand.Low, limits.match(0f)?.band)
        assertEquals(DashboardBand.High, limits.match(80f)?.band)
        assertEquals(0xffee3322, limits.match(95f)?.color)
        for (reading in listOf(1f, null, Float.NaN, Float.POSITIVE_INFINITY)) assertEquals(null, limits.match(reading))
        assertFalse(limits.copy(rules = limits.rules.reversed()).isValid())
        assertFalse(limits.copy(rules = limits.rules + limits.rules.last()).isValid())
        assertFalse(limits.copy(highlightValue = false, highlightIcon = false).isValid())
        assertFalse(DashboardLimits(listOf(DashboardLimit(DashboardBand.Low, Float.NaN))).isValid())
        assertEquals(null, DashboardLimits.voltage.match(12.3f))
        assertEquals(DashboardBand.Low, DashboardLimits.voltage.match(11.8f)?.band)
        assertEquals(DashboardBand.CriticalHigh, DashboardLimits.coolant.match(105f)?.band)
        assertEquals(DashboardBand.High, DashboardLimits.oil.match(115f)?.band)
    }

    @Test
    fun limitsBelongToOneReadingAndClearWhenItsSourceChanges() {
        val original = DashboardLayout.factory()
        val reading = original.elements.single { it.id == "coolant-value" }
        assertEquals(DashboardLimits.coolant, reading.limits)
        val changed = original.change(reading.copy(gauge = GaugeType.DISTANCE))
        assertEquals(null, changed.elements.single { it.id == reading.id }.limits)
        val trip = changed.change(reading.copy(gauge = GaugeType.DISTANCE, trip = true))
        assertEquals(null, trip.elements.single { it.id == reading.id }.limits)
        assertEquals(listOf(DashboardIcon.Coolant, DashboardIcon.Voltage, DashboardIcon.FuelLevel),
            original.elements.filter { it.canHighlightIcon }.map { it.icon })
    }

    @Test
    fun factoryUsesDefaultDialsAndStyle() {
        val layout = DashboardLayout.factory()
        val dials = layout.elements.filter { it.kind == DashboardKind.Dial }
        assertEquals(listOf(GaugeType.RPM, GaugeType.VEHICLE_SPEED), dials.map { it.gauge })
        assertTrue(dials.all { it.gaugeStyle == DashboardGaugeStyle.FilledArc })
        assertTrue(layout.elements.any { it.gauge == GaugeType.TEMPERATURE })
    }

    @Test
    fun factorySpreadsDriverReadoutsEvenlyAcrossTheBottom() {
        val elements = DashboardLayout.factory().elements
        assertTrue(elements.filter { it.kind == DashboardKind.Dial }.all { it.showDialTitle == false })
        val cards = elements.filter { it.kind == DashboardKind.Group && it.packVisibleChildren != true }
        assertEquals(listOf("coolant", "voltage", "fuel"), cards.map { it.id })
        val first = cards.first().bounds
        val last = cards.last().bounds
        assertEquals(first.x, 1f - last.x - last.width, .0001f)
        val gap = cards[1].bounds.x - first.x - first.width
        for ((left, right) in cards.zipWithNext()) {
            assertEquals(left.bounds.width, right.bounds.width, .0001f)
            assertEquals(gap, right.bounds.x - left.bounds.x - left.bounds.width, .0001f)
        }
        assertEquals(
            listOf(GaugeType.TEMPERATURE, GaugeType.VOLTAGE, GaugeType.FUEL_LEVEL),
            cards.map { card -> elements.single { it.parentId == card.id && it.kind == DashboardKind.Value }.gauge },
        )
        val fuelIcon = elements.single { it.kind == DashboardKind.Icon && it.icon == DashboardIcon.FuelLevel }
        assertEquals("fuel", fuelIcon.parentId)
        assertTrue(elements.all { it.bounds.isValid() })
    }

    @Test
    fun factoryWarningGroupKeepsOnlyConnectionAndEcuSignalsInOneRow() {
        val elements = DashboardLayout.factory().elements
        val group = elements.single { it.packVisibleChildren == true }
        val warnings = elements.filter { it.parentId == group.id }
        assertEquals(
            listOf(IndicatorType.CHECK_ENGINE, IndicatorType.SYSTEM_LOCKED, IndicatorType.GAS_VALVE),
            warnings.mapNotNull { it.indicator },
        )
        assertEquals(
            listOf(DashboardSignal.Connection, DashboardSignal.OilPressure),
            warnings.mapNotNull { it.systemSignal },
        )
        assertEquals(5, warnings.size)
        val allActive = group.arrangeChildren(warnings)
        assertTrue(allActive.all { it.bounds.y == 0f && it.bounds.isValid() })
    }

    @Test
    fun packedGroupUsesSiblingOrderAndUngroupsIntoThePreviewPositions() {
        val factory = DashboardLayout.factory()
        val changed = factory.layer(setOf("lock"), forward = false)
        val group = changed.elements.single { it.packVisibleChildren == true }
        val children = changed.elements.filter { it.parentId == group.id }
        assertEquals(listOf("connection", "check-engine", "lock", "oil"), children.take(4).map { it.id })
        val activeChildren = group.arrangeChildren(children.filter { it.isVisible(DashboardCondition.Active) })
        val lock = activeChildren.single { it.id == "lock" }
        val (ungrouped, _) = changed.ungroup(setOf(group.id), DashboardCondition.Active)
        val detached = ungrouped.elements.single { it.id == "lock" }
        assertEquals(null, detached.parentId)
        assertBounds(lock.bounds.inside(group.contentBounds()), detached.bounds)
    }

    @Test
    fun extraPackedRowsFitInsideTheirGroupWithoutChangingStoredStyles() {
        val group = DashboardElement(
            "group", DashboardKind.Group, DashboardBounds(0f, 0f, .8f, .15f), packVisibleChildren = true,
        )
        val children = List(5) { index ->
            DashboardElement("$index", DashboardKind.Indicator, DashboardBounds(0f, 0f, .45f, .60f), parentId = group.id)
        }

        val arranged = group.arrangeChildren(children)
        assertEquals(3, arranged.map { it.bounds.y }.distinct().size)
        assertTrue(arranged.all { it.bounds.isValid() })
        assertEquals(1f, arranged.last().bounds.y + arranged.last().bounds.height, .0001f)
        assertTrue(arranged.first().fontSize < children.first().fontSize)
        assertEquals(24f, children.first().fontSize)
    }

    @Test
    fun groupKeepsPositionsAndUngroupUsesDisplayedBoundsWithPadding() {
        val caption = DashboardElement("caption", DashboardKind.Text, DashboardBounds(.1f, .2f, .2f, .3f))
        val number = DashboardElement("number", DashboardKind.Value, DashboardBounds(.3f, .4f, .3f, .2f), fontSize = 36f)
        val original = DashboardLayout(listOf(caption, number))
        val (grouped, selected) = original.group(setOf(caption.id, number.id))
        val group = grouped.elements.first { it.id in selected }
        val child = grouped.elements.first { it.id == number.id }
        assertEquals(group.id, child.parentId)
        assertBounds(number.bounds, child.bounds.inside(group.contentBounds()))
        val moved = group.copy(bounds = DashboardBounds(.2f, .1f, .7f, .7f), padding = 20f)
        val (ungrouped, restoredSelection) = grouped.change(moved).ungroup(selected)
        assertEquals(setOf(caption.id, number.id), restoredSelection)
        val detached = ungrouped.elements.first { it.id == number.id }
        assertBounds(child.bounds.inside(moved.contentBounds()), detached.bounds)
        assertEquals(36f, detached.fontSize)
    }

    @Test
    fun duplicatingAGroupCopiesItsLayersWithNewIds() {
        val original = DashboardLayout.factory()
        val (layout, selected) = original.duplicate(setOf("coolant", "coolant-unit"))
        val group = layout.elements.single { it.id in selected && it.kind == DashboardKind.Group }
        val copiedChildren = layout.elements.filter { it.parentId == group.id }
        val originalChildren = original.elements.filter { it.parentId == "coolant" }
        assertEquals(originalChildren.map { it.kind }, copiedChildren.map { it.kind })
        assertEquals(originalChildren.map { it.bounds }, copiedChildren.map { it.bounds })
        assertTrue(copiedChildren.zip(originalChildren).all { (copy, source) -> copy.id != source.id })
        assertNotEquals(original.elements.single { it.id == "coolant" }.bounds, group.bounds)
        assertFalse(layout.delete(setOf(group.id)).elements.any { it.parentId == group.id })
    }

    @Test
    fun resizingConstrictsTheBoundsAndDoesNotChangeFontSizes() {
        val layout = DashboardLayout.factory()
        val dial = layout.elements.first()
        val resized = layout.change(
            dial.copy(bounds = DashboardBounds(.99f, .96f, .29f, .29f)), snap = true,
        ).elements.first()
        assertTrue(resized.bounds.isValid())
        assertEquals(.29f, resized.bounds.width, .001f)
        assertEquals(dial.fontSize, resized.fontSize)
        assertEquals(dial.unitFontSize, resized.unitFontSize)
    }

    private fun assertBounds(expected: DashboardBounds, actual: DashboardBounds) {
        assertEquals(expected.x, actual.x, .0001f)
        assertEquals(expected.y, actual.y, .0001f)
        assertEquals(expected.width, actual.width, .0001f)
        assertEquals(expected.height, actual.height, .0001f)
    }

    @Test
    fun errorBindingsAreExclusiveAndOnlyInitializeVisibilityOnFirstAssignment() {
        val layout = DashboardLayout().add(DashboardKind.Icon, null, errorBit = 0).first
        val icon = layout.elements.single()
        assertFalse(icon.canHighlightIcon)
        assertTrue(icon.isVisible(DashboardCondition.Active))
        assertFalse(icon.isVisible(DashboardCondition.Inactive))
        assertFalse(icon.isVisible(DashboardCondition.Unavailable))
        val copy = layout.duplicate(setOf(icon.id)).first.elements.last()
        assertEquals(0, copy.errorBit)
        val value = DashboardLayout().add(DashboardKind.Value, null).first.elements.single()
        val bound = value.withCondition(errorBit = 11).copy(inactive = DashboardAppearance(color = 0xffabcdef))
        val signal = bound.withCondition(systemSignal = DashboardSignal.Connection)
        assertEquals(null, signal.errorBit)
        val lamp = signal.withCondition(indicator = IndicatorType.CHECK_ENGINE)
        assertEquals(null, lamp.systemSignal)
        val changed = lamp.withCondition(errorBit = 25)
        assertEquals(bound.copy(errorBit = 25), changed)
        val cleared = changed.withCondition()
        assertFalse(cleared.hasCondition)
        assertEquals(value.source, cleared.source)
        assertTrue(cleared.isVisible(DashboardCondition.Unavailable))
    }
}
