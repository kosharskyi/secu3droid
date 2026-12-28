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

import androidx.annotation.Keep
import org.secu3.android.models.DashboardGaugeStyle
import org.secu3.android.models.sensors.GaugeType
import org.secu3.android.models.sensors.IndicatorType
import java.math.RoundingMode
import java.util.UUID
import kotlin.math.abs
import kotlin.math.round

@Keep
data class DashboardBounds(val x: Float, val y: Float, val width: Float, val height: Float) {
    fun inside(parent: DashboardBounds) = DashboardBounds(
        parent.x + x * parent.width, parent.y + y * parent.height,
        width * parent.width, height * parent.height,
    )

    fun relativeTo(parent: DashboardBounds) = DashboardBounds(
        (x - parent.x) / parent.width, (y - parent.y) / parent.height,
        width / parent.width, height / parent.height,
    )

    internal fun constrained(snap: Boolean): DashboardBounds {
        val w = width.coerceIn(MIN_SIZE, 1f)
        val h = height.coerceIn(MIN_SIZE, 1f)
        return DashboardBounds(snapCoordinate(x, snap).coerceIn(0f, 1f - w), snapCoordinate(y, snap).coerceIn(0f, 1f - h), w, h)
    }

    internal fun isValid(): Boolean =
        x >= 0f && y >= 0f && width > 0f && height > 0f && x + width <= 1.0001f && y + height <= 1.0001f

    companion object {
        internal const val MIN_SIZE = .015f

        internal fun snapCoordinate(value: Float, snap: Boolean): Float {
            val steps = DashboardLayout.GRID_STEPS
            return if (snap) round(value * steps) / steps else value
        }
    }
}

@Keep enum class SparklineStyle { Line, Gradient, Histogram }
@Keep enum class SparklinePlacement { Background, Bottom }
@Keep enum class SparklineScale { Auto, Sensor, Custom }

@Keep
data class DashboardSparkline(
    val style: SparklineStyle = SparklineStyle.Gradient,
    val placement: SparklinePlacement = SparklinePlacement.Background,
    val historySeconds: Int = 30,
    val scale: SparklineScale = SparklineScale.Auto,
    val range: DashboardScaleRange? = null,
    val heightPercent: Int = 30,
    val color: Long? = null,
    val lineWidth: Float = 1.5f,
    val opacity: Int = 35,
    val showLastPoint: Boolean = true,
    val showZeroLine: Boolean = false,
) {
    internal fun autoRange(values: FloatArray, sensor: DashboardScaleRange): DashboardScaleRange? {
        var low = Float.POSITIVE_INFINITY
        var high = Float.NEGATIVE_INFINITY
        for (value in values) if (value.isFinite()) {
            low = minOf(low, value)
            high = maxOf(high, value)
        }
        if (low > high) return null
        if (showZeroLine) {
            low = minOf(0f, low)
            high = maxOf(0f, high)
        }
        val half = maxOf((high - low) * .6f, (sensor.max - sensor.min) * .005f)
        val center = low + (high - low) / 2
        return DashboardScaleRange(center - half, center + half)
    }

    companion object {
        val PERIODS = listOf(10, 15, 30, 60)
    }
}

@Keep
enum class DashboardNumberFont {
    Digital7, Digital14, Monospace, Condensed, Racing;

    val segmented get() = this == Digital7 || this == Digital14
    val fixedWidth get() = segmented || this == Monospace
}

@Keep enum class DashboardNumberPadding { Zeros, DimZeros, Segments }

@Keep
data class DashboardNumberStyle(
    val font: DashboardNumberFont? = null,
    val tabularDigits: Boolean? = null,
    val minimumDigits: Int? = null,
    val padding: DashboardNumberPadding? = null,
    val letterSpacing: Int? = null,
    val ghostOpacity: Int? = null,
) {
    fun leadingPositions(formatted: String): Int {
        if (minimumDigits == null || formatted == "—") return 0
        val end = formatted.indexOf('.').takeIf { it >= 0 } ?: formatted.length
        return (minimumDigits - end + if (formatted.startsWith('-')) 1 else 0).coerceAtLeast(0)
    }
}

@Keep enum class DashboardPeakMode { Maximum, Minimum, Both }

@Keep
data class DashboardPeakHold(
    val mode: DashboardPeakMode,
    val holdSeconds: Int? = 3,
    val useAverage: Boolean = false,
    val maximumColor: Long? = null,
    val minimumColor: Long? = null,
) {
    companion object {
        const val MIN_COLOR = 0xff29b6f6L
        const val MAX_COLOR = 0xffff9800L
        val DURATIONS = listOf(1, 3, 5, 10, null)
    }
}

@Keep enum class DashboardBarStyle { Solid, Segmented, Led, Marker }
@Keep enum class DashboardKind { Dial, Bar, Graph, Value, Text, Caption, Unit, Indicator, Icon, Group }

@Keep
data class DashboardSource(val gauge: GaugeType, val trip: Boolean = false)

@Keep enum class DashboardSignal { OilPressure, Connection, HotCoolant, Overheat, LowVoltage, CriticalVoltage, HotOil, CriticalOilTemperature, Knock, FuelReserve, SpeedThreshold }
@Keep enum class DashboardIcon {
    CheckEngine, Fan, Fuel, Oil, Lock, Coolant, Voltage, OilTemperature, AirTemperature, Pressure,
    Rpm, Speed, Distance, Trip, Consumption, ConsumedFuel, Gas, Throttle, Injector, Ignition, Knock, Connection, FuelLevel, OilPressure,
}
@Keep enum class DashboardAlignment { Start, Center, End }
enum class DashboardCondition { Active, Inactive, Unavailable }
enum class DashboardArrangement {
    Left, CenterX, Right, Top, CenterY, Bottom, MatchWidth, MatchHeight, MatchSize, SpaceX, SpaceY,
}

@Keep
data class DashboardAppearance(
    val visible: Boolean = true,
    val color: Long? = null,
    val background: Long? = null,
)

@Keep
data class DashboardScaleRange(val min: Float, val max: Float) {
    fun isValid(): Boolean = min < max && (max - min).isFinite()
}

@Keep
data class DashboardInstrumentColors(val scale: Long? = null, val value: Long? = null)

@Keep
data class DashboardElement(
    val id: String,
    val kind: DashboardKind,
    val bounds: DashboardBounds,
    val parentId: String? = null,
    val gauge: GaugeType? = null,
    val indicator: IndicatorType? = null,
    val systemSignal: DashboardSignal? = null,
    val errorBit: Int? = null,
    val text: String = "",
    val gaugeStyle: DashboardGaugeStyle = DashboardGaugeStyle.Default,
    val icon: DashboardIcon = DashboardIcon.CheckEngine,
    val customIcon: String? = null,
    val tintIcon: Boolean = true,
    val foreground: Long? = null,
    val background: Long? = null,
    val corner: Float = 0f,
    val padding: Float = 0f,
    val fontSize: Float = 24f,
    val labelFontSize: Float = 16f,
    val unitFontSize: Float = 14f,
    val alignment: DashboardAlignment = DashboardAlignment.Center,
    val active: DashboardAppearance = DashboardAppearance(),
    val inactive: DashboardAppearance = DashboardAppearance(),
    val unavailable: DashboardAppearance = DashboardAppearance(),
    val showDialTitle: Boolean? = null,
    val themeSurface: Boolean? = null,
    val shortCaption: Boolean? = null,
    val packVisibleChildren: Boolean? = null,
    val trip: Boolean = false,
    val limits: DashboardLimits? = null,
    val fuelReserveLitres: Float? = null,
    val speedThresholdKmh: Int? = null,
    val decimalPlaces: Int? = null,
    val averageMillis: Int? = 0,
    val roundingStep: Float? = null,
    val scaleRange: DashboardScaleRange? = null,
    val instrumentColors: DashboardInstrumentColors? = null,
    val barStyle: DashboardBarStyle? = null,
    val barSegments: Int? = null,
    val barThickness: Int? = null,
    val barShowTicks: Boolean? = null,
    val barShowMarker: Boolean? = null,
    val barShowValue: Boolean? = null,
    val barFromZero: Boolean? = null,
    val barColorZones: Boolean? = null,
    val barVertical: Boolean? = null,
    val barReversed: Boolean? = null,
    val iconRotation: Int? = null,
    val peakHold: DashboardPeakHold? = null,
    val sparkline: DashboardSparkline? = null,
    val numberStyle: DashboardNumberStyle? = null,
) {
    internal val traceWindow: DashboardWindow?
        get() = window ?: if (sparkline != null) source?.let { DashboardWindow(it, 0) } else null

    internal val window: DashboardWindow?
        get() {
            val millis = averageMillis ?: return null
            if (!numeric || millis == 0) return null
            return source?.let { DashboardWindow(it, millis) }
        }

    fun rounded(value: Float): Float {
        val step = roundingStep?.toBigDecimal() ?: return value
        return value.toBigDecimal().divide(step, 0, RoundingMode.HALF_UP).multiply(step).toFloat()
    }

    val effectiveBarStyle: DashboardBarStyle get() = barStyle ?: DashboardBarStyle.Solid
    val showReading: Boolean get() = kind != DashboardKind.Bar || barShowValue != false

    val readingColor: Long? get() = if (instrumentColors == null) foreground else instrumentColors.value

    val speedThreshold: Int get() = speedThresholdKmh ?: 5
    val reserveThreshold: Float get() = fuelReserveLitres ?: 5f

    val source: DashboardSource? get() = gauge?.let { DashboardSource(it, trip) }

    val hasScale: Boolean get() = kind == DashboardKind.Dial || kind == DashboardKind.Bar || kind == DashboardKind.Graph

    val numeric: Boolean get() = kind == DashboardKind.Value || hasScale

    val hasCondition: Boolean get() = indicator != null || systemSignal != null || errorBit != null

    val canHighlightIcon: Boolean get() = kind == DashboardKind.Icon && tintIcon && !hasCondition

    fun withCondition(
        indicator: IndicatorType? = null,
        systemSignal: DashboardSignal? = null,
        errorBit: Int? = null,
    ): DashboardElement {
        require(listOfNotNull(indicator, systemSignal, errorBit).size <= 1)
        val firstError = errorBit != null && !hasCondition
        return copy(
            indicator = indicator, systemSignal = systemSignal, errorBit = errorBit,
            active = if (firstError) active.copy(visible = true) else active,
            inactive = if (firstError) inactive.copy(visible = false) else inactive,
            unavailable = if (firstError) unavailable.copy(visible = false) else unavailable,
        )
    }

    fun contentBounds(): DashboardBounds {
        val horizontal = (padding / DashboardLayout.REFERENCE_WIDTH).coerceAtMost(bounds.width * .48f)
        val vertical = (padding * DashboardLayout.ASPECT_RATIO / DashboardLayout.REFERENCE_WIDTH)
            .coerceAtMost(bounds.height * .48f)
        return DashboardBounds(
            bounds.x + horizontal, bounds.y + vertical,
            bounds.width - horizontal * 2f, bounds.height - vertical * 2f,
        )
    }

    fun appearance(condition: DashboardCondition): DashboardAppearance = when (condition) {
        DashboardCondition.Active -> active
        DashboardCondition.Inactive -> inactive
        DashboardCondition.Unavailable -> unavailable
    }

    fun isVisible(condition: DashboardCondition): Boolean =
        !hasCondition || appearance(condition).visible

    internal fun arrangeChildren(visibleChildren: List<DashboardElement>): List<DashboardElement> {
        if (packVisibleChildren != true) return visibleChildren

        var x = 0f
        var y = 0f
        var rowHeight = 0f
        val arranged = visibleChildren.map { child ->
            val bounds = child.bounds
            if (x > 0f && x + bounds.width > 1.0001f) {
                x = 0f
                y += rowHeight + .02f
                rowHeight = 0f
            }
            val placed = child.copy(bounds = bounds.copy(x = x, y = y))
            x += bounds.width + .01f
            rowHeight = maxOf(rowHeight, bounds.height)
            placed
        }
        val height = y + rowHeight
        if (height <= 1f) return arranged
        val scale = 1f / height
        return arranged.map { child ->
            child.copy(
                bounds = child.bounds.copy(y = child.bounds.y * scale, height = child.bounds.height * scale),
                fontSize = child.fontSize * scale,
                labelFontSize = child.labelFontSize * scale,
                unitFontSize = child.unitFontSize * scale,
                padding = child.padding * scale,
                corner = child.corner * scale,
            )
        }
    }

    companion object {
        val AVERAGE_MILLIS = listOf(0, 300, 500, 1000, 2000, 3000, 5000, 10000, 30000, 60000)
        val ICON_ROTATIONS = listOf(0, 90, 180, 270)
        val ROUNDING_STEPS = listOf(.001f, .005f, .01f, .05f, .1f, .5f, 1f, 5f, 10f, 25f, 50f, 100f)
        val DECIMAL_PLACES = 0..3
        val SPEED_THRESHOLD_RANGE = 1..250
        val FUEL_RESERVE_RANGE = 0f..100f

        fun create(kind: DashboardKind, bounds: DashboardBounds, parentId: String? = null) = DashboardElement(
            id = UUID.randomUUID().toString(),
            kind = kind,
            bounds = bounds,
            parentId = parentId,
        )
    }
}

@Keep
data class DashboardLayout(
    val elements: List<DashboardElement> = emptyList(),
    val fuelAverageSeconds: Int = 0,
) {
    fun add(
        kind: DashboardKind,
        selectedId: String?,
        source: DashboardSource? = null,
        indicator: IndicatorType? = null,
        systemSignal: DashboardSignal? = null,
        errorBit: Int? = null,
    ): Pair<DashboardLayout, Set<String>> {
        val parent = elements.firstOrNull { it.id == selectedId }?.let {
            if (it.kind == DashboardKind.Group) it.id else it.parentId
        }
        val bounds = when (kind) {
            DashboardKind.Dial -> DashboardBounds(.28f, .18f, .44f, .64f)
            DashboardKind.Graph -> DashboardBounds(.25f, .25f, .50f, .50f)
            DashboardKind.Icon, DashboardKind.Indicator -> DashboardBounds(.43f, .40f, .14f, .20f)
            else -> DashboardBounds(.3f, .40f, .4f, .20f)
        }
        val element = DashboardElement.create(kind, bounds, parent.takeUnless { kind == DashboardKind.Group }).copy(
            trip = source?.trip == true,
            gauge = when (kind) {
                DashboardKind.Dial, DashboardKind.Bar, DashboardKind.Graph, DashboardKind.Value,
                DashboardKind.Caption, DashboardKind.Unit -> source?.gauge ?: GaugeType.RPM
                else -> null
            },
        ).withCondition(indicator, systemSignal, errorBit)
        val layer = if (systemSignal == DashboardSignal.FuelReserve && kind == DashboardKind.Icon) {
            element.copy(
                icon = DashboardIcon.FuelLevel,
                active = DashboardAppearance(color = 0xffffd600),
                inactive = DashboardAppearance(color = 0xff808080),
                unavailable = DashboardAppearance(visible = false),
            )
        } else element
        return copy(elements = elements + layer) to setOf(layer.id)
    }

    fun addReadout(source: DashboardSource): Pair<DashboardLayout, Set<String>> {
        val group = DashboardElement.create(DashboardKind.Group, DashboardBounds(.27f, .39f, .46f, .22f))
            .copy(background = 0x226687a0, corner = 8f)
        val caption = DashboardElement.create(DashboardKind.Caption, DashboardBounds(.03f, .04f, .94f, .36f), group.id)
            .copy(gauge = source.gauge, trip = source.trip, fontSize = 16f)
        val value = DashboardElement.create(DashboardKind.Value, DashboardBounds(.06f, .40f, .65f, .55f), group.id)
            .copy(gauge = source.gauge, trip = source.trip, fontSize = 30f)
        val unit = DashboardElement.create(DashboardKind.Unit, DashboardBounds(.71f, .40f, .25f, .55f), group.id)
            .copy(gauge = source.gauge, trip = source.trip, fontSize = 16f)
        return copy(elements = elements + listOf(group, caption, value, unit)) to setOf(group.id)
    }

    fun change(element: DashboardElement, snap: Boolean = false): DashboardLayout {
        if (listOf(element.bounds.x, element.bounds.y, element.bounds.width, element.bounds.height).any { !it.isFinite() }) {
            return this
        }
        return copy(elements = elements.map {
            if (it.id == element.id) element.copy(
                bounds = if (element.bounds == it.bounds) it.bounds else element.bounds.constrained(snap),
                fontSize = element.fontSize.takeIf(Float::isFinite)?.coerceIn(4f, 200f) ?: it.fontSize,
                labelFontSize = element.labelFontSize.takeIf(Float::isFinite)?.coerceIn(4f, 200f) ?: it.labelFontSize,
                unitFontSize = element.unitFontSize.takeIf(Float::isFinite)?.coerceIn(4f, 200f) ?: it.unitFontSize,
                corner = element.corner.takeIf(Float::isFinite)?.coerceIn(0f, 100f) ?: it.corner,
                padding = element.padding.takeIf(Float::isFinite)?.coerceIn(0f, 100f) ?: it.padding,
                text = element.text.take(300),
                averageMillis = if (element.numeric && element.source == it.source) element.averageMillis else 0,
                roundingStep = if (element.numeric && element.source == it.source) element.roundingStep else null,
                scaleRange = if (element.hasScale && element.source == it.source) element.scaleRange else null,
                sparkline = element.sparkline?.let { spark ->
                    if (element.source != it.source && spark.scale == SparklineScale.Custom) {
                        spark.copy(scale = SparklineScale.Sensor, range = null)
                    } else spark
                },
                limits = if (element.numeric && element.source == it.source) element.limits else null,
            ) else it
        })
    }

    private fun arrangeableParts(selected: Set<String>): List<DashboardElement> {
        val parts = elements.filter { it.id in selected }
        if (parts.isEmpty() || parts.size != selected.size) return emptyList()
        val parent = parts.first().parentId
        if (parts.any { it.parentId != parent }) return emptyList()
        if (parent != null && elements.none { it.id == parent && it.packVisibleChildren != true }) return emptyList()
        return parts
    }

    fun canArrange(selected: Set<String>) = arrangeableParts(selected).isNotEmpty()

    fun arrange(selected: Set<String>, action: DashboardArrangement): DashboardLayout {
        val parts = arrangeableParts(selected)
        if (parts.isEmpty()) return this
        val single = parts.size == 1
        val left = if (single) 0f else parts.minOf { it.bounds.x }
        val top = if (single) 0f else parts.minOf { it.bounds.y }
        val right = if (single) 1f else parts.maxOf { it.bounds.x + it.bounds.width }
        val bottom = if (single) 1f else parts.maxOf { it.bounds.y + it.bounds.height }

        fun update(transform: (DashboardBounds) -> DashboardBounds) = copy(elements = elements.map { element ->
            if (element.id !in selected) return@map element
            val b = element.bounds
            val updated = transform(b)
            val x = updated.x.coerceIn(0f, (1f - updated.width).coerceAtLeast(0f))
            val y = updated.y.coerceIn(0f, (1f - updated.height).coerceAtLeast(0f))
            element.copy(bounds = updated.copy(
                x = if (abs(x - b.x) < POSITION_EPSILON) b.x else x,
                y = if (abs(y - b.y) < POSITION_EPSILON) b.y else y,
            ))
        })

        return when (action) {
            DashboardArrangement.Left -> update { it.copy(x = left) }
            DashboardArrangement.CenterX -> update { it.copy(x = (left + right - it.width) / 2) }
            DashboardArrangement.Right -> update { it.copy(x = right - it.width) }
            DashboardArrangement.Top -> update { it.copy(y = top) }
            DashboardArrangement.CenterY -> update { it.copy(y = (top + bottom - it.height) / 2) }
            DashboardArrangement.Bottom -> update { it.copy(y = bottom - it.height) }
            DashboardArrangement.MatchWidth, DashboardArrangement.MatchHeight, DashboardArrangement.MatchSize -> {
                val widest = parts.maxOf { it.bounds.width }
                val tallest = parts.maxOf { it.bounds.height }
                update { b ->
                    val w = if (action == DashboardArrangement.MatchHeight) b.width else widest
                    val h = if (action == DashboardArrangement.MatchWidth) b.height else tallest
                    b.copy(x = b.x + (b.width - w) / 2, y = b.y + (b.height - h) / 2, width = w, height = h)
                }
            }
            DashboardArrangement.SpaceX -> distribute(parts, horizontal = true)
            DashboardArrangement.SpaceY -> distribute(parts, horizontal = false)
        }
    }

    private fun distribute(parts: List<DashboardElement>, horizontal: Boolean): DashboardLayout {
        if (parts.size < 3) return this
        fun start(b: DashboardBounds) = if (horizontal) b.x else b.y
        fun size(b: DashboardBounds) = if (horizontal) b.width else b.height
        val sorted = parts.sortedBy { start(it.bounds) }
        val first = sorted.first().bounds
        val last = sorted.last().bounds
        val middle = sorted.subList(1, sorted.lastIndex)
        val free = start(last) - start(first) - size(first) - middle.sumOf { size(it.bounds).toDouble() }
        if (free < -POSITION_EPSILON) return this
        val gap = free.coerceAtLeast(0.0) / sorted.lastIndex
        var next = start(first) + size(first) + gap
        val positions = middle.associate { element ->
            val position = next.toFloat()
            next += size(element.bounds) + gap
            element.id to position
        }
        return copy(elements = elements.map { element ->
            val position = positions[element.id] ?: return@map element
            val b = element.bounds
            if (abs(position - start(b)) < POSITION_EPSILON) element
            else element.copy(bounds = if (horizontal) b.copy(x = position) else b.copy(y = position))
        })
    }

    fun group(selected: Set<String>): Pair<DashboardLayout, Set<String>> {
        val parts = elements.filter { it.id in selected }
        if (parts.size < 2 || parts.any { it.parentId != null || it.kind == DashboardKind.Group }) return this to selected
        val left = parts.minOf { it.bounds.x }
        val top = parts.minOf { it.bounds.y }
        val groupBounds = DashboardBounds(
            left, top, parts.maxOf { it.bounds.x + it.bounds.width } - left,
            parts.maxOf { it.bounds.y + it.bounds.height } - top,
        )
        val group = DashboardElement.create(DashboardKind.Group, groupBounds)
        val updated = elements.flatMap { element ->
            if (element.id !in selected) listOf(element)
            else if (element.id == parts.last().id) {
                listOf(group) + parts.map { it.copy(parentId = group.id, bounds = it.bounds.relativeTo(groupBounds)) }
            } else emptyList()
        }
        return copy(elements = updated) to setOf(group.id)
    }

    fun ungroup(
        selected: Set<String>,
        preview: DashboardCondition = DashboardCondition.Active,
    ): Pair<DashboardLayout, Set<String>> {
        val groups = elements.filter { it.id in selected && it.kind == DashboardKind.Group }.associateBy { it.id }
        val detached = elements.filter { it.parentId in groups }.groupBy { it.parentId }
        val updated = elements.flatMap { element ->
            when {
                element.parentId in groups -> emptyList()
                element.id in groups -> {
                    val children = detached[element.id].orEmpty()
                    val flowBounds = if (element.packVisibleChildren == true) {
                        element.arrangeChildren(children.filter { it.isVisible(preview) }).associate { it.id to it.bounds }
                    } else emptyMap()
                    children.map { child ->
                        val bounds = flowBounds[child.id] ?: child.bounds
                        child.copy(parentId = null, bounds = bounds.inside(element.contentBounds()))
                    }
                }
                else -> listOf(element)
            }
        }
        return copy(elements = updated) to ((selected - groups.keys) + detached.values.flatten().map { it.id })
    }

    fun duplicate(selected: Set<String>): Pair<DashboardLayout, Set<String>> {
        val originals = elements.filter { it.id in selected || it.parentId in selected }
        val ids = originals.associate { it.id to UUID.randomUUID().toString() }
        val copies = originals.map { element ->
            val parent = ids[element.parentId]
            element.copy(
                id = ids.getValue(element.id),
                parentId = parent ?: element.parentId,
                bounds = if (parent != null) element.bounds else element.bounds
                    .copy(x = element.bounds.x + 0.025f, y = element.bounds.y + 0.025f).constrained(snap = false),
            )
        }
        return copy(elements = elements + copies) to selected.mapNotNull(ids::get).toSet()
    }

    fun delete(selected: Set<String>) = copy(elements = elements.filterNot { it.id in selected || it.parentId in selected })

    fun moveLayer(id: String, targetId: String): DashboardLayout {
        val source = elements.find { it.id == id } ?: return this
        val slots = elements.indices.filter { elements[it].parentId == source.parentId }
        val from = slots.indexOfFirst { elements[it].id == id }
        val to = slots.indexOfFirst { elements[it].id == targetId }
        if (to < 0 || from == to) return this
        val updated = elements.toMutableList()
        val step = if (to > from) 1 else -1
        var index = from
        while (index != to) {
            updated[slots[index]] = elements[slots[index + step]]
            index += step
        }
        updated[slots[to]] = source
        return copy(elements = updated)
    }

    fun layer(selected: Set<String>, forward: Boolean): DashboardLayout {
        val updated = elements.toMutableList()
        val indices = if (forward) updated.indices.reversed() else updated.indices
        for (index in indices) {
            val element = updated[index]
            if (element.id !in selected) continue
            val siblings = if (forward) (index + 1)..updated.lastIndex else (index - 1) downTo 0
            val neighbor = siblings.firstOrNull { updated[it].parentId == element.parentId } ?: continue
            if (updated[neighbor].id in selected) continue
            updated[index] = updated[neighbor]
            updated[neighbor] = element
        }
        return copy(elements = updated)
    }

    companion object {
        val FUEL_AVERAGE_SECONDS = listOf(0, 5, 10, 30, 60)
        const val ASPECT_RATIO = 16f / 9f
        const val REFERENCE_WIDTH = 640f
        const val GRID_STEPS = 20
        private const val POSITION_EPSILON = .000001f

        fun factory(): DashboardLayout {
            val sideMargin = .035f
            val cardGap = .014f
            val readouts = listOf("coolant" to GaugeType.TEMPERATURE, "voltage" to GaugeType.VOLTAGE, "fuel" to GaugeType.FUEL_LEVEL)
            val cardWidth = (1f - 2 * sideMargin - (readouts.size - 1) * cardGap) / readouts.size
            fun dial(id: String, x: Float, gauge: GaugeType) = DashboardElement(
                id, DashboardKind.Dial, DashboardBounds(x, .225f, .447f, .593f),
                gauge = gauge, limits = DashboardLimits.defaults(gauge),
                fontSize = 47f, unitFontSize = 15f, showDialTitle = false,
            )

            return DashboardLayout(
                listOf(
                    dial("left", .043f, GaugeType.RPM),
                    dial("right", .510f, GaugeType.VEHICLE_SPEED),
                ) + warningLayers() + readouts.flatMapIndexed { index, (id, gauge) ->
                    iconCard(id, gauge, DashboardBounds(sideMargin + index * (cardWidth + cardGap), .83f, cardWidth, .135f))
                },
            )
        }

        internal fun iconCard(id: String, gauge: GaugeType, bounds: DashboardBounds): List<DashboardElement> {
            val icon = when (gauge) {
                GaugeType.TEMPERATURE -> DashboardIcon.Coolant
                GaugeType.VOLTAGE -> DashboardIcon.Voltage
                GaugeType.FUEL_LEVEL -> DashboardIcon.FuelLevel
                GaugeType.OTS -> DashboardIcon.OilTemperature
                GaugeType.IAT -> DashboardIcon.AirTemperature
                GaugeType.OIL_PRESSURE -> DashboardIcon.OilPressure
                else -> error("Missing dashboard icon for $gauge")
            }
            val narrow = bounds.width < .25f
            val unitStart = if (gauge == GaugeType.OIL_PRESSURE) .65f else .76f
            return listOf(
                DashboardElement(id, DashboardKind.Group, bounds, corner = 13f, themeSurface = true),
                DashboardElement("$id-icon", DashboardKind.Icon, DashboardBounds(.055f, .16f, .19f, .68f),
                    parentId = id, icon = icon),
                DashboardElement("$id-value", DashboardKind.Value, DashboardBounds(.255f, .06f, unitStart - .265f, .88f),
                    parentId = id, gauge = gauge, fontSize = if (narrow) 20f else 27f,
                    limits = DashboardLimits.defaults(gauge)),
                DashboardElement("$id-unit", DashboardKind.Unit, DashboardBounds(unitStart, .06f, .96f - unitStart, .88f),
                    parentId = id, gauge = gauge, fontSize = if (narrow) 12f else 15f),
            )
        }

        internal fun warningLayers(): List<DashboardElement> {
            val amber = 0xffffb347
            val red = 0xffed6660
            val hidden = DashboardAppearance(visible = false)
            val warnings = DashboardElement(
                "warnings", DashboardKind.Group, DashboardBounds(.035f, .071f, .85f, .153f),
                packVisibleChildren = true,
            )

            fun lamp(
                id: String,
                index: Int,
                icon: DashboardIcon,
                color: Long,
                indicator: IndicatorType? = null,
                signal: DashboardSignal? = null,
            ) = DashboardElement(
                id, DashboardKind.Icon,
                DashboardBounds(.18f + index * .052f, .071f, .042f, .075f).relativeTo(warnings.bounds),
                parentId = warnings.id, indicator = indicator, systemSignal = signal, icon = icon,
                padding = 4f, corner = 7f, themeSurface = true,
                active = DashboardAppearance(color = color), inactive = hidden, unavailable = hidden,
            )

            fun status(
                id: String,
                bounds: DashboardBounds,
                indicator: IndicatorType? = null,
                signal: DashboardSignal? = null,
            ) = DashboardElement(
                id, DashboardKind.Indicator, bounds.relativeTo(warnings.bounds),
                parentId = warnings.id, indicator = indicator, systemSignal = signal,
                fontSize = 11f, corner = 7f, themeSurface = true, padding = 1.5f,
                inactive = if (signal == DashboardSignal.Connection) DashboardAppearance() else hidden,
                unavailable = if (signal == DashboardSignal.Connection) DashboardAppearance() else hidden,
            )

            return listOf(
                warnings,
                status("connection", DashboardBounds(.035f, .071f, .135f, .075f), signal = DashboardSignal.Connection),
                lamp("check-engine", 0, DashboardIcon.CheckEngine, amber, IndicatorType.CHECK_ENGINE),
                lamp("oil", 1, DashboardIcon.Oil, red, signal = DashboardSignal.OilPressure),
                lamp("lock", 2, DashboardIcon.Lock, red, IndicatorType.SYSTEM_LOCKED),
                status("gas-valve", DashboardBounds(.346f, .071f, .133f, .075f), IndicatorType.GAS_VALVE),
            )
        }
    }
}
