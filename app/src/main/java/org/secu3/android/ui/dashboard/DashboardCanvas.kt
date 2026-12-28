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

import android.graphics.BitmapFactory
import androidx.compose.foundation.Canvas
import androidx.compose.ui.graphics.lerp
import org.secu3.android.domain.dashboard.LimitEffect
import org.secu3.android.domain.dashboard.DashboardLimit
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.withFrameNanos
import kotlinx.coroutines.delay
import org.secu3.android.domain.dashboard.DashboardPeak
import org.secu3.android.domain.dashboard.DashboardPeakHold
import org.secu3.android.domain.dashboard.DashboardPeakMode
import org.secu3.android.domain.dashboard.DashboardPeaks
import org.secu3.android.ui.sensors.GaugePeak
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.ui.unit.em
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.unit.IntSize
import kotlin.math.roundToInt
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.secu3.android.R
import org.secu3.android.connection.Connecting
import org.secu3.android.connection.ConnectionAttempt
import org.secu3.android.connection.Reconnecting
import org.secu3.android.connection.UsbAwaitingEcu
import org.secu3.android.connection.UsbReconnecting
import org.secu3.android.connection.UsbReconnectingAwaitingEcu
import org.secu3.android.domain.dashboard.DashboardAlignment
import org.secu3.android.domain.dashboard.DashboardBounds
import org.secu3.android.domain.dashboard.SparklinePlacement
import org.secu3.android.domain.dashboard.DashboardCondition
import org.secu3.android.domain.dashboard.DashboardElement
import org.secu3.android.domain.dashboard.DashboardIcon
import org.secu3.android.domain.dashboard.DashboardKind
import org.secu3.android.domain.dashboard.DashboardLayout
import org.secu3.android.domain.dashboard.DashboardLayoutRepository
import org.secu3.android.domain.dashboard.DashboardLimits
import org.secu3.android.domain.dashboard.DashboardSignal
import org.secu3.android.domain.dashboard.DashboardSource
import org.secu3.android.domain.dashboard.DashboardTelemetry
import org.secu3.android.domain.sensors.SensorChartSession
import org.secu3.android.models.InjectionTimingMode
import org.secu3.android.models.DashboardGaugeStyle
import org.secu3.android.models.sensors.GaugeType
import org.secu3.android.models.sensors.IndicatorType
import org.secu3.android.ui.compose.LocalSecuPalette
import org.secu3.android.ui.compose.rememberAnimatedGaugeProgress
import org.secu3.android.ui.sensors.GaugeDialRenderer
import org.secu3.android.ui.sensors.GaugeRange
import org.secu3.android.ui.sensors.rememberGaugeRanges
import org.secu3.android.ui.sensors.models.GaugeScale
import org.secu3.android.ui.sensors.models.SensorPresentationCatalog
import java.io.File
import kotlin.math.abs

@Composable
internal fun DashboardCanvas(
    layout: DashboardLayout,
    presentationCatalog: SensorPresentationCatalog,
    gaugeDialRenderer: GaugeDialRenderer,
    barRenderer: DashboardBarRenderer,
    modifier: Modifier = Modifier,
    preview: DashboardCondition? = null,
    selection: Set<String> = emptySet(),
    onSelect: ((String?) -> Unit)? = null,
    onTransformStart: (() -> Unit)? = null,
    onTransform: ((String, DashboardBounds) -> Unit)? = null,
    onTransformEnd: (() -> Unit)? = null,
    telemetry: DashboardTelemetry = DashboardTelemetry(),
    timingMode: InjectionTimingMode = InjectionTimingMode.Default,
    snap: Boolean = false,
    guides: Boolean = false,
    onEditElement: ((String) -> Unit)? = null,
    protectedControl: DashboardControlPosition? = null,
    showBounds: Boolean = false,
    animateAlerts: Boolean = true,
    selectionOverlay: (@Composable BoxScope.(DashboardBounds?) -> Unit)? = null,
) {
    val peakClock = if (telemetry.peaks.isEmpty()) null else rememberPeakClock(telemetry.peaks)
    val currentSelection by rememberUpdatedState(selection)
    val select by rememberUpdatedState(onSelect)
    val editElement by rememberUpdatedState(onEditElement)
    val snapGestures by rememberUpdatedState(snap)
    val guideGestures by rememberUpdatedState(guides)
    val startTransform by rememberUpdatedState(onTransformStart)
    val transform by rememberUpdatedState(onTransform)
    val endTransform by rememberUpdatedState(onTransformEnd)
    val hidden = layout.elements.filterNot { it.isVisible(preview ?: telemetry.condition(it)) }.mapTo(mutableSetOf()) { it.id }
    val alertClock = if (animateAlerts && preview == null && telemetry.alerts.isNotEmpty()) {
        rememberAlertClock(layout, hidden, telemetry.alerts)
    } else null
    val layers = remember(layout, hidden) { DashboardLayers(layout, hidden) }
    val currentLayers by rememberUpdatedState(layers)
    var alignment by remember { mutableStateOf<DashboardLayers.Alignment?>(null) }
    var measurements by remember { mutableStateOf<DashboardBounds?>(null) }
    val colors = MaterialTheme.colorScheme

    BoxWithConstraints(modifier, contentAlignment = Alignment.Center) {
        val width = maxWidth
        val height = maxHeight
        val fontScale = minOf(width, height * DashboardLayout.ASPECT_RATIO).value / DashboardLayout.REFERENCE_WIDTH
        val controls = protectedControl?.bounds(width, height)
        val reserved by rememberUpdatedState(controls)
        val gestures = if (onSelect == null) Modifier else Modifier.pointerInput(Unit) {
            awaitEachGesture {
                val down = awaitFirstDown()
                val activeLayers = currentLayers
                val position = Offset(down.position.x / size.width, down.position.y / size.height)
                if (reserved?.let { activeLayers.contains(it, position) } == true) {
                    return@awaitEachGesture
                }
                val slop = 24.dp.toPx()
                val hit = activeLayers.hit(position, currentSelection, slop / size.width, slop / size.height)
                val guideTolerance = 8.dp.toPx()
                var target: DashboardLayers.Hit? = null
                var longPress = false
                var zoom = 1f
                var pinching = false
                var delta = Offset.Zero
                var event = currentEvent
                try {
                    while (event.changes.any { it.pressed }) {
                        val next = if (hit != null && editElement != null && target == null) {
                            val elapsed = event.changes.first().uptimeMillis - down.uptimeMillis
                            val remaining = viewConfiguration.longPressTimeoutMillis - elapsed
                            withTimeoutOrNull(remaining.coerceAtLeast(1L)) { awaitPointerEvent() }
                        } else awaitPointerEvent()
                        if (next == null) {
                            longPress = true
                            break
                        }
                        event = next
                        if (event.changes.any { it.isConsumed }) break
                        if (hit == null) continue
                        if (event.changes.count { it.pressed } > 1) {
                            pinching = true
                            zoom *= event.calculateZoom()
                        } else if (!pinching) {
                            val pointer = event.changes.firstOrNull { it.id == down.id } ?: break
                            delta = pointer.position - down.position
                        }
                        if (target == null && (delta.getDistance() > viewConfiguration.touchSlop || pinching)) {
                            if (transform == null) return@awaitEachGesture
                            target = activeLayers.transformTarget(hit)
                            select?.invoke(target.element.id)
                            startTransform?.invoke()
                        }
                        target?.let { moving ->
                            val normalized = Offset(
                                delta.x / size.width / moving.parent.width,
                                delta.y / size.height / moving.parent.height,
                            )
                            val candidate = moving.transformed(normalized, zoom, pinching, snapGestures)
                            val area = reserved
                            val match = if (guideGestures && !pinching) {
                                val proposed = moving.transformed(normalized, zoom, pinching, snap = false)
                                val tolerance = Offset(
                                    guideTolerance / size.width / moving.parent.width,
                                    guideTolerance / size.height / moving.parent.height,
                                )
                                activeLayers.align(moving, proposed, candidate, tolerance)?.takeUnless {
                                    area != null && activeLayers.contains(area, it.bounds.inside(moving.parent))
                                }
                            } else null
                            alignment = match
                            val applied = match?.bounds ?: candidate
                            if (area == null || !activeLayers.contains(area, applied.inside(moving.parent))) {
                                measurements = applied
                                transform?.invoke(moving.element.id, applied)
                            }
                            event.changes.forEach { it.consume() }
                        }
                    }
                    if (target == null && (longPress || event.changes.none { it.pressed }) &&
                        event.changes.none { it.isConsumed }
                    ) {
                        val pressDuration = event.changes.first().uptimeMillis - down.uptimeMillis
                        val edit = longPress || pressDuration >= viewConfiguration.longPressTimeoutMillis
                        val element = hit?.element
                        val id = if (!edit && transform != null && element?.kind == DashboardKind.Group &&
                            element.id == currentSelection.singleOrNull() && element.packVisibleChildren != true
                        ) {
                            activeLayers.childAt(element, position)?.id ?: element.id
                        } else element?.id
                        select?.invoke(id)
                        if (id != null && edit) {
                            event.changes.forEach { it.consume() }
                            editElement?.invoke(id)
                        }
                    }
                } finally {
                    alignment = null
                    measurements = null
                    if (target != null) endTransform?.invoke()
                }
            }
        }

        Box(
            Modifier.size(width, height).clipToBounds().background(colors.surfaceContainerLowest)
                .then(gestures).testTag("dashboard-canvas"),
            contentAlignment = AbsoluteAlignment.TopLeft,
        ) {
            if (snap) Canvas(Modifier.fillMaxSize()) {
                val grid = colors.outline.copy(alpha = .16f)
                val frame = layers.coordinateFrame(selection.singleOrNull())
                val left = frame.x * size.width
                val top = frame.y * size.height
                val right = left + frame.width * size.width
                val bottom = top + frame.height * size.height
                for (line in 1 until DashboardLayout.GRID_STEPS) {
                    val fraction = line.toFloat() / DashboardLayout.GRID_STEPS
                    val x = left + (right - left) * fraction
                    val y = top + (bottom - top) * fraction
                    drawLine(grid, Offset(x, top), Offset(x, bottom))
                    drawLine(grid, Offset(left, y), Offset(right, y))
                }
            }
            for (element in layers.children[null].orEmpty()) {
                key(element.id) {
                    DashboardLayer(
                        element, layers.children[element.id].orEmpty(), width, height, fontScale,
                        presentationCatalog, gaugeDialRenderer, barRenderer, telemetry, peakClock, alertClock, timingMode, preview, null,
                    )
                }
            }
            if (onSelect != null || selectionOverlay != null) {
                Canvas(Modifier.fillMaxSize()) {
                    val dash = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 3.dp.toPx()))
                    for (element in layout.elements) {
                        val chosen = element.id in selection
                        val matched = element.id == alignment?.x?.siblingId || element.id == alignment?.y?.siblingId
                        if (!chosen && !matched && !showBounds && element.id !in hidden) continue
                        val bound = layers.absolute(element) ?: continue
                        val origin = Offset(bound.x * size.width, bound.y * size.height)
                        val extent = Size(bound.width * size.width, bound.height * size.height)
                        val color = when {
                            chosen -> colors.primary
                            matched -> colors.tertiary
                            else -> colors.outline.copy(alpha = .42f)
                        }
                        drawRect(color, origin, extent, style = Stroke(
                            width = if (chosen || matched) 2.dp.toPx() else 1.dp.toPx(),
                            pathEffect = if (chosen || matched) null else dash,
                        ))
                        if (chosen && selection.size == 1 && onTransform != null && !layers.isPackedChild(element)) {
                            val radius = minOf(5.dp.toPx(), extent.minDimension / 4f)
                            fun handle(center: Offset) {
                                drawCircle(colors.surface, radius + 1.dp.toPx(), center)
                                drawCircle(color, radius, center)
                            }
                            handle(origin)
                            handle(origin + Offset(extent.width, 0f))
                            handle(origin + Offset(0f, extent.height))
                            handle(origin + Offset(extent.width, extent.height))
                        }
                    }
                }
                alignment?.let { match ->
                    Canvas(Modifier.fillMaxSize().testTag("dashboard-alignment-guides")) {
                        val frame = match.frame
                        val stroke = 1.dp.toPx()
                        val guideColor = colors.primary.copy(alpha = .85f)
                        match.x?.guide?.let { x ->
                            val coordinate = (frame.x + x * frame.width) * size.width
                            drawLine(
                                guideColor,
                                Offset(coordinate, frame.y * size.height),
                                Offset(coordinate, (frame.y + frame.height) * size.height),
                                stroke,
                            )
                        }
                        match.y?.guide?.let { y ->
                            val coordinate = (frame.y + y * frame.height) * size.height
                            drawLine(
                                guideColor,
                                Offset(frame.x * size.width, coordinate),
                                Offset((frame.x + frame.width) * size.width, coordinate),
                                stroke,
                            )
                        }
                    }
                }
            }
            if (onEditElement != null && measurements == null) {
                layers.selected(selection)?.let { element ->
                    val bound = layers.absolute(element) ?: return@let
                    val button = 48.dp
                    val right = width * (bound.x + bound.width)
                    val left = width * bound.x
                    val x: Dp
                    val y: Dp
                    if (layers.isPackedChild(element)) {
                        val frame = layers.coordinateFrame(element.id)
                        val bottom = height * (frame.y + frame.height)
                        x = left.coerceAtMost((width - button).coerceAtLeast(0.dp))
                        y = if (bottom + button <= height) bottom else (height * frame.y - button).coerceAtLeast(0.dp)
                    } else {
                        val gap = 8.dp
                        x = if (right + gap + button <= width) right + gap else (left - gap - button).coerceAtLeast(0.dp)
                        y = (height * bound.y).coerceAtMost((height - button).coerceAtLeast(0.dp))
                    }
                    FilledTonalIconButton(
                        onClick = { onEditElement(element.id) },
                        modifier = Modifier.absoluteOffset(x, y).size(button).testTag("dashboard-edit-element"),
                    ) {
                        Icon(painterResource(R.drawable.ic_tune), stringResource(R.string.dashboard_element_actions))
                    }
                }
            }
            measurements?.let { b ->
                val absolute = b.inside(layers.coordinateFrame(selection.singleOrNull()))
                val above = absolute.y + absolute.height / 2 > .5f
                val side = if (selectionOverlay == null) 0f else if (absolute.x + absolute.width / 2 > .5f) 1f else -1f
                Text(
                    stringResource(R.string.dashboard_transform_info, b.x * 100, b.y * 100, b.width * 100, b.height * 100),
                    style = MaterialTheme.typography.labelMedium, color = colors.inverseOnSurface,
                    modifier = Modifier.align(BiasAlignment(side, if (above) -1f else 1f))
                        .padding(top = if (selectionOverlay == null) 84.dp else 12.dp, bottom = 12.dp, start = 12.dp, end = 12.dp)
                        .background(colors.inverseSurface, MaterialTheme.shapes.medium)
                        .padding(horizontal = 12.dp, vertical = 6.dp).testTag("dashboard-transform-info"),
                )
            }
        }
        selectionOverlay?.invoke(this, layers.selected(selection)?.let(layers::absolute))
    }
}

private class DashboardLayers(layout: DashboardLayout, private val hidden: Set<String>) {
    private val byId = layout.elements.associateBy { it.id }
    val children = layout.elements.groupBy { it.parentId }.mapValues { (id, layers) ->
        val group = byId[id]
        if (group?.packVisibleChildren == true) {
            group.arrangeChildren(layers.filter { it.id !in hidden })
        } else layers
    }
    private val onCanvas = children.values.flatten().associateBy { it.id }
    private val canvas = DashboardBounds(0f, 0f, 1f, 1f)
    private val anchors = listOf(0f, .5f, 1f)

    fun coordinateFrame(id: String?) = byId[byId[id]?.parentId]?.contentBounds() ?: canvas

    fun absolute(element: DashboardElement) = onCanvas[element.id]?.bounds?.inside(coordinateFrame(element.id))

    fun isPackedChild(element: DashboardElement): Boolean = byId[element.parentId]?.packVisibleChildren == true

    fun align(moving: Hit, proposed: DashboardBounds, grid: DashboardBounds, tolerance: Offset): Alignment? {
        val id = moving.element.id
        val parentId = moving.element.parentId
        if (id in hidden || (parentId != null && parentId in hidden)) return null
        var bestX: AxisMatch? = null
        var bestY: AxisMatch? = null
        fun consider(reference: DashboardBounds, siblingId: String?) {
            if (moving.isMove || moving.horizontal != null) {
                bestX = closestMatch(proposed.x, proposed.width, reference.x, reference.width,
                    tolerance.x, moving.horizontal, siblingId, bestX)
            }
            if (moving.isMove || moving.vertical != null) {
                bestY = closestMatch(proposed.y, proposed.height, reference.y, reference.height,
                    tolerance.y, moving.vertical, siblingId, bestY)
            }
        }
        for (sibling in children[parentId].orEmpty()) {
            if (sibling.id != id && sibling.id !in hidden) consider(sibling.bounds, sibling.id)
        }
        consider(canvas, null)
        if (bestX == null && bestY == null) return null
        return Alignment(
            DashboardBounds(
                bestX?.origin ?: grid.x, bestY?.origin ?: grid.y,
                bestX?.length ?: grid.width, bestY?.length ?: grid.height,
            ),
            moving.parent, bestX, bestY,
        )
    }

    private fun closestMatch(
        origin: Float,
        length: Float,
        referenceOrigin: Float,
        referenceLength: Float,
        tolerance: Float,
        edge: FrameEdge?,
        siblingId: String?,
        previous: AxisMatch?,
    ): AxisMatch? {
        var closest = previous
        for (anchor in anchors) {
            val guide = referenceOrigin + anchor * referenceLength
            val distance = abs(guide - (origin + when (edge) {
                FrameEdge.Start -> 0f
                FrameEdge.End -> length
                null -> anchor * length
            }))
            if (distance > tolerance || distance >= (closest?.distance ?: Float.POSITIVE_INFINITY)) continue
            val start = when (edge) {
                FrameEdge.Start -> guide
                FrameEdge.End -> origin
                null -> guide - anchor * length
            }
            val size = when (edge) {
                FrameEdge.Start -> origin + length - guide
                FrameEdge.End -> guide - origin
                null -> length
            }
            if (start < 0f || start + size > 1.000001f || size < minOf(length, DashboardBounds.MIN_SIZE)) continue
            closest = AxisMatch(start, size, guide, distance, siblingId)
        }
        return closest
    }

    data class AxisMatch(val origin: Float, val length: Float, val guide: Float, val distance: Float, val siblingId: String?)

    data class Alignment(val bounds: DashboardBounds, val frame: DashboardBounds, val x: AxisMatch?, val y: AxisMatch?)

    fun hit(position: Offset, selection: Set<String>, slopX: Float, slopY: Float): Hit? {
        val selected = selected(selection)
        val selectedBounds = selected?.let(::absolute)
        if (selectedBounds != null && !isPackedChild(selected)) {
            val xSlop = minOf(slopX, selectedBounds.width / 4f)
            val ySlop = minOf(slopY, selectedBounds.height / 4f)
            val right = selectedBounds.x + selectedBounds.width
            val bottom = selectedBounds.y + selectedBounds.height
            if (position.x in (selectedBounds.x - xSlop)..(right + xSlop) &&
                position.y in (selectedBounds.y - ySlop)..(bottom + ySlop)
            ) {
                val horizontal = FrameEdge.at(position.x, selectedBounds.x, right, xSlop)
                val vertical = FrameEdge.at(position.y, selectedBounds.y, bottom, ySlop)
                if (horizontal != null || vertical != null) {
                    return Hit(selected, coordinateFrame(selected.id), horizontal, vertical)
                }
            }
        }
        val target = when {
            selectedBounds != null && !isPackedChild(selected) &&
                contains(selectedBounds, position) && selected.parentId != null -> selected
            else -> {
                val root = children[null].orEmpty().lastOrNull { contains(it.bounds, position) }
                if (root?.packVisibleChildren == true) {
                    childAt(root, position) ?: root
                } else root
            }
        } ?: return null
        return Hit(target, coordinateFrame(target.id))
    }

    fun childAt(group: DashboardElement, position: Offset): DashboardElement? {
        val frame = group.contentBounds()
        return children[group.id].orEmpty().lastOrNull {
            it.id !in hidden && contains(it.bounds.inside(frame), position)
        }
    }

    fun transformTarget(hit: Hit): Hit {
        val group = byId[hit.element.parentId]?.takeIf { it.packVisibleChildren == true } ?: return hit
        return Hit(group, coordinateFrame(group.id))
    }

    fun selected(selection: Set<String>) = byId[selection.singleOrNull()]

    fun contains(bounds: DashboardBounds, offset: Offset) =
        offset.x in bounds.x..(bounds.x + bounds.width) && offset.y in bounds.y..(bounds.y + bounds.height)

    fun contains(bounds: DashboardBounds, element: DashboardBounds) =
        contains(bounds, Offset(element.x, element.y)) &&
            contains(bounds, Offset(element.x + element.width, element.y + element.height))

    data class Hit(
        val element: DashboardElement,
        val parent: DashboardBounds,
        val horizontal: FrameEdge? = null,
        val vertical: FrameEdge? = null,
    ) {
        val isMove: Boolean get() = horizontal == null && vertical == null

        fun transformed(delta: Offset, zoom: Float, pinching: Boolean, snap: Boolean): DashboardBounds {
            val bounds = element.bounds
            if (pinching) {
                val minSize = DashboardBounds.MIN_SIZE
                val minZoom = minOf(1f, maxOf(minSize / bounds.width, minSize / bounds.height))
                val maxZoom = maxOf(1f, minOf(1f / bounds.width, 1f / bounds.height))
                val factor = zoom.coerceIn(minZoom, maxZoom)
                val width = bounds.width * factor
                val height = bounds.height * factor
                return DashboardBounds(
                    bounds.x + delta.x + (bounds.width - width) / 2f,
                    bounds.y + delta.y + (bounds.height - height) / 2f,
                    width, height,
                ).constrained(snap)
            }
            if (isMove) {
                return bounds.copy(x = bounds.x + delta.x, y = bounds.y + delta.y).constrained(snap)
            }
            val (left, width) = horizontal?.drag(bounds.x, bounds.width, delta.x, snap) ?: (bounds.x to bounds.width)
            val (top, height) = vertical?.drag(bounds.y, bounds.height, delta.y, snap) ?: (bounds.y to bounds.height)
            return DashboardBounds(left, top, width, height)
        }
    }

    enum class FrameEdge {
        Start, End;

        fun drag(origin: Float, length: Float, delta: Float, snap: Boolean): Pair<Float, Float> {
            if (delta == 0f) return origin to length
            val end = origin + length
            val minSize = minOf(DashboardBounds.MIN_SIZE, length)
            return when (this) {
                Start -> {
                    val start = DashboardBounds.snapCoordinate(origin + delta, snap)
                        .coerceIn(0f, (end - minSize).coerceAtLeast(0f))
                    start to (end - start)
                }
                End -> {
                    val movedEnd = DashboardBounds.snapCoordinate(end + delta, snap)
                        .coerceIn((origin + minSize).coerceAtMost(1f), 1f)
                    origin to (movedEnd - origin)
                }
            }
        }

        companion object {
            fun at(point: Float, start: Float, end: Float, slop: Float): FrameEdge? = when {
                abs(point - start) <= slop -> Start
                abs(point - end) <= slop -> End
                else -> null
            }
        }
    }
}

@Composable
private fun dashboardReading(
    element: DashboardElement,
    catalog: SensorPresentationCatalog,
    telemetry: DashboardTelemetry,
    timingMode: InjectionTimingMode,
    preview: DashboardCondition?,
): Float? {
    val source = element.source ?: return null
    val gauge = source.gauge
    val raw = if (preview == null) {
        telemetry.value(source)
    } else if (preview == DashboardCondition.Unavailable) {
        null
    } else {
        val presentation = catalog.gauge(source)
        when (gauge) {
            GaugeType.DISTANCE -> if (source.trip) 125f else 38472f
            GaugeType.CONSUMED_FUEL -> if (source.trip) 9.25f else 2847f
            GaugeType.FUEL_CONSUMPTION -> if (source.trip) 7.4f else 6.2f
            GaugeType.VOLTAGE -> 14.1f
            GaugeType.TEMPERATURE -> 89f
            GaugeType.OTS -> 96f
            else -> presentation.minValue + (presentation.maxValue - presentation.minValue) * .42f
        }
    }
    return raw?.let { catalog.displayValue(gauge, it, timingMode) }?.takeIf(Float::isFinite)
}

@Composable
private fun rememberAlertClock(
    layout: DashboardLayout,
    hidden: Set<String>,
    alerts: Map<String, DashboardLimit>,
): State<Long>? {
    val effect = remember(layout, hidden, alerts) {
        var mode = LimitEffect.Steady
        for (layer in layout.elements) {
            val match = alerts[layer.id] ?: continue
            if (layer.id in hidden || layer.parentId in hidden) continue
            val feedback = layer.limits?.advanced?.feedback(match.band) ?: continue
            if (feedback.effect == LimitEffect.Steady) continue
            mode = feedback.effect
            if (mode == LimitEffect.Pulse) break
        }
        mode
    }
    if (effect == LimitEffect.Steady) return null
    return produceState(0L, effect) {
        // A blinking page only needs two ticks per second. Pulse frames use the same time base.
        while (true) {
            val now = System.nanoTime() / 1_000_000
            value = now
            if (effect == LimitEffect.Blink) delay(500 - now % 500) else withFrameNanos { }
        }
    }
}

// All markers on a dashboard share a single clock. Only draw callbacks read its frame updates.
@Composable
private fun rememberPeakClock(peaks: Map<String, DashboardPeaks>): State<Long> {
    return produceState(System.nanoTime() / 1_000_000L, peaks) {
        val deadlines = peaks.values.flatMap { listOfNotNull(it.minimum?.releaseAt, it.maximum?.releaseAt) }.sorted()
        while (true) {
            val now = System.nanoTime() / 1_000_000L
            value = now
            val next = deadlines.firstOrNull { it + DashboardPeak.RETURN_MS > now } ?: break
            if (next > now) delay(next - now) else withFrameNanos { }
        }
    }
}

@Composable
private fun peakMarkers(
    hold: DashboardPeakHold,
    scale: GaugeScale,
    value: Float,
    peaks: DashboardPeaks?,
    clock: State<Long>?,
    preview: Boolean,
): () -> List<GaugePeak> {
    val current = requireNotNull(scale.normalized(value))
    return {
        buildList {
            fun addMark(peak: DashboardPeak?, sample: Float, color: Long) {
                val position = if (preview) sample else scale.normalized(peak?.value) ?: return
                if (position == current) return
                val elapsed = if (preview || peak?.releaseAt == null || clock == null) 0L else clock.value - peak.releaseAt
                val fraction = elapsed.coerceAtLeast(0L).toFloat() / DashboardPeak.RETURN_MS
                if (fraction < 1f) add(GaugePeak(position + (current - position) * fraction, Color(color)))
            }
            if (hold.mode != DashboardPeakMode.Maximum) {
                addMark(peaks?.minimum, current * .32f, hold.minimumColor ?: DashboardPeakHold.MIN_COLOR)
            }
            if (hold.mode != DashboardPeakMode.Minimum) {
                addMark(peaks?.maximum, 1f - (1f - current) * .32f, hold.maximumColor ?: DashboardPeakHold.MAX_COLOR)
            }
        }
    }
}

@Composable
private fun DashboardLayer(
    element: DashboardElement,
    children: List<DashboardElement>,
    parentWidth: Dp,
    parentHeight: Dp,
    fontScale: Float,
    catalog: SensorPresentationCatalog,
    renderer: GaugeDialRenderer,
    barRenderer: DashboardBarRenderer,
    telemetry: DashboardTelemetry,
    peakClock: State<Long>?,
    alertClock: State<Long>?,
    timingMode: InjectionTimingMode,
    preview: DashboardCondition?,
    inherited: Color?,
    iconAlert: Color? = null,
    cardBackground: Boolean = false,
    hasIcon: Boolean = false,
) {
    val hasCondition = element.hasCondition
    val condition = preview ?: telemetry.condition(element)
    val rule = element.appearance(condition)
    if (!element.isVisible(condition)) return

    val override = rule.color?.takeIf { hasCondition }?.let(::Color)
    val card = children.singleOrNull { it.numeric }?.takeIf { it.limits != null && it.isVisible(preview ?: telemetry.condition(it)) }
    val target = card ?: element
    val actual = if (target.numeric) dashboardReading(target, catalog, telemetry, timingMode, preview) else null
    val limits = target.limits
    val match = if (preview == null && limits?.advanced != null) telemetry.alerts[target.id] else limits?.match(actual)
    val value = if (preview == null && target.window != null) {
        telemetry.value(target)?.let { catalog.displayValue(requireNotNull(target.gauge), it, timingMode) }
    } else actual
    val alert = match?.let { dashboardLimitColor(it.band, it.color) }
    val severity = if (element.numeric && match != null) limitLabel(match.band) else null
    val effect = match?.let { limits?.advanced?.feedback(it.band)?.effect }
    val strength = when {
        alertClock == null -> 1f
        effect == LimitEffect.Blink -> if (alertClock.value % 1000 < 500) 1f else 0f
        effect == LimitEffect.Pulse -> (.5 + .5 * kotlin.math.cos(alertClock.value % 1500 * Math.PI / 750)).toFloat()
        else -> 1f
    }
    val foreground = override ?: iconAlert ?: element.foreground?.let(::Color) ?: inherited
    val color = foreground ?: MaterialTheme.colorScheme.onSurface
    val normalReading = if (element.kind == DashboardKind.Bar || element.kind == DashboardKind.Graph) {
        element.readingColor?.let(::Color) ?: inherited ?: MaterialTheme.colorScheme.onSurface
    } else color
    val highlight = alert?.takeIf { limits != null && (limits.highlightValue || (!hasIcon && !limits.highlightBackground)) }
        ?.let { if (strength == 1f) it else lerp(normalReading, it, strength) }
    val bound = element.bounds
    val w = parentWidth * bound.width
    val h = parentHeight * bound.height
    val alignmentBias = when (element.alignment) {
        DashboardAlignment.Start -> -1f
        DashboardAlignment.Center -> 0f
        DashboardAlignment.End -> 1f
    }
    val align = BiasAlignment.Horizontal(alignmentBias)
    val itemAlignment = BiasAlignment(alignmentBias, 0f)
    val shape = RoundedCornerShape((element.corner * fontScale).dp)
    val stateBackground = rule.background.takeIf { hasCondition && element.kind == DashboardKind.Indicator }
    val surface = (stateBackground ?: element.background)?.let(::Color) ?: if (element.themeSurface == true) {
        MaterialTheme.colorScheme.surfaceContainer
    } else Color.Transparent
    val background = if (alert != null && limits?.highlightBackground == true && !cardBackground) {
        alert.copy(alpha = alert.alpha * .24f * strength).compositeOver(surface)
    } else surface
    Box(
        Modifier.absoluteOffset(parentWidth * bound.x, parentHeight * bound.y).size(w, h)
            .clip(shape).background(background).testTag("dashboard-element-${element.id}")
            .then(if (severity != null) Modifier.semantics { stateDescription = severity } else Modifier),
        contentAlignment = itemAlignment,
    ) {
        val content = element.contentBounds()
        val insetX = parentWidth * (content.x - bound.x)
        val insetY = parentHeight * (content.y - bound.y)
        Box(Modifier.fillMaxSize().padding(horizontal = insetX, vertical = insetY),
            contentAlignment = if (element.kind == DashboardKind.Group) AbsoluteAlignment.TopLeft else itemAlignment) {
            if (element.kind == DashboardKind.Group) {
                val tintIcon = alert?.takeIf { limits?.highlightIcon == true }
                val hasCardIcon = card != null && children.any { it.canHighlightIcon }
                for (child in children) key(child.id) {
                    DashboardLayer(
                        child, emptyList(), parentWidth * content.width, parentHeight * content.height, fontScale, catalog,
                        renderer, barRenderer, telemetry, peakClock, alertClock, timingMode, preview, foreground,
                        iconAlert = tintIcon?.takeIf { child.canHighlightIcon }?.let {
                            if (strength == 1f) it else lerp(child.foreground?.let(::Color) ?: color, it, strength)
                        },
                        cardBackground = child == card && child.background == null && child.themeSurface != true,
                        hasIcon = hasCardIcon && child == card,
                    )
                }
            } else {
                val kind = element.kind
                val source = element.source
                val gauge = source?.gauge
                val presentation = source?.let(catalog::gauge)
                val needsScale = element.hasScale || element.sparkline != null
                val scale = remember(needsScale, gauge, presentation, timingMode, element.scaleRange) {
                    if (needsScale && gauge != null && presentation != null) {
                        GaugeScale(gauge, presentation, timingMode, element.scaleRange)
                    } else null
                }
                val markers = if (element.peakHold != null && scale != null && value != null) {
                    peakMarkers(element.peakHold, scale, value, telemetry.peaks[element.id], peakClock, preview != null)
                } else null
                val formatted = if (value != null && gauge != null) catalog.formatValue(gauge, element.rounded(value), element.decimalPlaces) else "—"
                val label = presentation?.let { stringResource(it.title) }.orEmpty()
                val unit = presentation?.let { stringResource(it.units) }.orEmpty()
                val fontSize = (element.fontSize * fontScale).sp
                when (kind) {
                    DashboardKind.Dial -> if (scale != null) DashboardDial(
                        element, scale, renderer, foreground, value, formatted, label, unit, fontScale, align, override ?: highlight, actual, markers, match,
                    )
                    DashboardKind.Bar, DashboardKind.Graph -> {
                        val trace = telemetry.trace(element)
                        val description = "$label $formatted $unit".trim()
                        val modifier = if (element.showReading) Modifier else Modifier.semantics { contentDescription = description }
                        Column(modifier.fillMaxSize(), verticalArrangement = Arrangement.Center, horizontalAlignment = align) {
                            if (scale != null) {
                                val scaleColor = element.instrumentColors?.scale?.takeIf { override == null }?.let(::Color)
                                val accent = scaleColor ?: foreground ?: MaterialTheme.colorScheme.primary
                                val opacity = scaleColor?.alpha ?: 1f
                                val track = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = opacity)
                                val tickColor = (scaleColor ?: color).copy(alpha = .65f * opacity)
                                val zeroColor = MaterialTheme.colorScheme.onSurface.copy(alpha = opacity)
                                val zones = limits?.takeIf { kind == DashboardKind.Bar && element.barColorZones == true && override == null }
                                val ranges = if (zones != null) rememberLimitRanges(scale, zones, accent, opacity) else emptyList()
                                val active = if (zones != null && alert != null) alert.copy(alpha = alert.alpha * opacity) else accent
                                Canvas(Modifier.weight(1f).fillMaxWidth()) {
                                    if (kind == DashboardKind.Graph) {
                                        val right = trace.lastOrNull()?.elapsedMillis ?: 0L
                                        drawLine(track, Offset(0f, size.height / 2f), Offset(size.width, size.height / 2f))
                                        val path = Path()
                                        if (preview != null && preview != DashboardCondition.Unavailable) {
                                            fun sampleY(fraction: Float): Float {
                                                val sample = scale.defaultMin + (scale.defaultMax - scale.defaultMin) * fraction
                                                return size.height * (1f - requireNotNull(scale.normalized(sample)))
                                            }
                                            path.moveTo(0f, sampleY(.26f))
                                            path.lineTo(size.width * .25f, sampleY(.42f))
                                            path.lineTo(size.width * .5f, sampleY(.35f))
                                            path.lineTo(size.width * .75f, sampleY(.61f))
                                            path.lineTo(size.width, sampleY(.42f))
                                        }
                                        var segment = false
                                        for (sample in trace) {
                                            val sampleValue = catalog.displayValue(scale.type, sample.value, timingMode)
                                            val fraction = sampleValue.takeIf(Float::isFinite)?.let(scale::normalized)
                                            if (fraction == null) {
                                                segment = false
                                                continue
                                            }
                                            val x = size.width * (1f - (right - sample.elapsedMillis).toFloat() / SensorChartSession.WINDOW_MILLIS)
                                            val y = size.height * (1f - fraction)
                                            if (segment) path.lineTo(x, y) else path.moveTo(x, y)
                                            segment = true
                                        }
                                        drawPath(path, accent, style = Stroke(width = 2.dp.toPx()))
                                    } else {
                                        with(barRenderer) {
                                            drawBar(element, scale.normalized(value), scale.normalized(0f),
                                                accent, track, tickColor, ranges, active, zeroColor, markers?.invoke().orEmpty())
                                        }
                                    }
                                }
                            }
                            if (element.showReading) {
                                val readingColor = override ?: highlight ?: element.readingColor?.let(::Color)
                                    ?: inherited ?: MaterialTheme.colorScheme.onSurface
                                if (element.numberStyle != null) {
                                    DashboardNumberText(formatted, element.numberStyle, fontSize, readingColor,
                                        unit = unit, description = description)
                                } else Text(
                                    "$formatted $unit".trim(),
                                    modifier = Modifier.semantics { contentDescription = description },
                                    color = readingColor, fontSize = fontSize, lineHeight = fontSize,
                                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                    DashboardKind.Icon -> DashboardIconImage(element, color, itemAlignment)
                    DashboardKind.Indicator -> {
                        val connecting = preview == null && when (telemetry.connection) {
                            Connecting, Reconnecting, UsbAwaitingEcu, UsbReconnecting, UsbReconnectingAwaitingEcu,
                            is ConnectionAttempt -> true
                            else -> false
                        }
                        val text = element.text.ifBlank { dashboardSignalLabel(element, catalog, condition, connecting) }
                        val indicatorColor = override ?: dashboardIndicatorColor(element, condition, connecting, foreground)
                        if (text.isEmpty()) {
                            Canvas(Modifier.fillMaxSize()) { drawCircle(indicatorColor, minOf(size.width, size.height) * .33f) }
                        } else {
                            Text(
                                text, color = indicatorColor, fontSize = fontSize, lineHeight = fontSize,
                                maxLines = if (element.themeSurface == true) 2 else 1, overflow = TextOverflow.Ellipsis,
                                textAlign = TextAlign.Center,
                                fontWeight = if (element.themeSurface == true) FontWeight.Medium else FontWeight.Normal,
                            )
                        }
                    }
                    DashboardKind.Value, DashboardKind.Text, DashboardKind.Caption, DashboardKind.Unit -> {
                        val text = when (kind) {
                            DashboardKind.Value -> formatted
                            DashboardKind.Caption -> element.text.ifBlank {
                                if (element.shortCaption == true) shortDashboardCaption(source, label) else label
                            }
                            DashboardKind.Unit -> element.text.ifBlank { unit }
                            else -> element.text
                        }
                        val styledCaption = kind == DashboardKind.Caption && element.shortCaption == true
                        val spark = element.sparkline
                        val bottom = if (spark?.placement == SparklinePlacement.Bottom) spark.heightPercent / 100f else 0f
                        if (spark != null && scale != null && preview != DashboardCondition.Unavailable) {
                            key(source, element.averageMillis, scale) {
                                DashboardSparklinePlot(
                                    spark, scale, catalog, telemetry.trace(element), preview != null,
                                    spark.color?.let(::Color) ?: alert ?: color,
                                    Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                                        .fillMaxHeight(if (bottom > 0f) bottom else 1f),
                                )
                            }
                        }
                        val reading = if (bottom == 0f) Modifier else Modifier.align(Alignment.TopCenter)
                            .fillMaxWidth().fillMaxHeight(1f - bottom).wrapContentSize(itemAlignment)
                        if (kind == DashboardKind.Value && element.numberStyle != null) {
                            DashboardNumberText(formatted, element.numberStyle, fontSize, override ?: highlight ?: color,
                                reading, description = "$label $formatted $unit".trim())
                        } else Text(
                            text,
                            autoSize = if (bottom > 0f) TextAutoSize.StepBased(
                                minFontSize = minOf(5f, fontSize.value).sp, maxFontSize = fontSize,
                            ) else null,
                            modifier = if (kind == DashboardKind.Value) reading.semantics {
                                contentDescription = "$label $formatted $unit".trim()
                            } else Modifier,
                            color = if (styledCaption) foreground ?: MaterialTheme.colorScheme.onSurfaceVariant
                                else override ?: highlight ?: color,
                            fontSize = fontSize, lineHeight = if (bottom > 0f) 1.em else fontSize,
                            maxLines = if (kind == DashboardKind.Text) Int.MAX_VALUE else 1,
                            overflow = TextOverflow.Ellipsis,
                            fontWeight = when {
                                kind == DashboardKind.Value -> FontWeight.Bold
                                styledCaption -> FontWeight.SemiBold
                                else -> FontWeight.Normal
                            },
                        )
                    }
                    DashboardKind.Group -> Unit
                }
            }
        }
    }
}

@Composable
private fun dashboardIndicatorColor(
    element: DashboardElement,
    condition: DashboardCondition,
    connecting: Boolean,
    foreground: Color?,
): Color {
    val universalOutput = when (element.indicator) {
        IndicatorType.UNIV_OUT1, IndicatorType.UNIV_OUT2, IndicatorType.UNIV_OUT3,
        IndicatorType.UNIV_OUT4, IndicatorType.UNIV_OUT5, IndicatorType.UNIV_OUT6 -> true
        else -> false
    }
    if (foreground != null && (!universalOutput || condition == DashboardCondition.Active)) return foreground
    val colors = MaterialTheme.colorScheme
    if (condition == DashboardCondition.Unavailable) return colors.outline
    val palette = LocalSecuPalette.current
    if (condition == DashboardCondition.Inactive) {
        return when {
            element.themeSurface != true || element.systemSignal != DashboardSignal.Connection -> colors.onSurfaceVariant
            connecting -> palette.warning
            else -> colors.error
        }
    }
    if (universalOutput) return palette.success
    if (element.themeSurface != true) return colors.primary
    return when (element.systemSignal) {
        DashboardSignal.Overheat, DashboardSignal.CriticalVoltage, DashboardSignal.CriticalOilTemperature,
        DashboardSignal.OilPressure, DashboardSignal.Knock -> colors.error
        DashboardSignal.HotCoolant, DashboardSignal.LowVoltage, DashboardSignal.HotOil, DashboardSignal.FuelReserve -> palette.warning
        DashboardSignal.SpeedThreshold -> colors.primary
        DashboardSignal.Connection -> palette.success
        null -> when (element.indicator) {
            IndicatorType.CHECK_ENGINE, IndicatorType.SYSTEM_LOCKED, IndicatorType.REV_LIM_FUEL_CUT -> colors.error
            IndicatorType.COOLING_FAN, IndicatorType.THROTTLE -> palette.warning
            IndicatorType.GAS_VALVE -> palette.success
            else -> colors.primary
        }
    }
}

@Composable
private fun shortDashboardCaption(source: DashboardSource?, full: String): String {
    val resId = when (source?.gauge) {
        GaugeType.OTS -> R.string.dashboard_caption_oil_temp
        GaugeType.IAT -> R.string.dashboard_caption_iat
        GaugeType.INJ_PW -> R.string.dashboard_caption_injection
        GaugeType.CURRENT_ANGLE -> R.string.dashboard_caption_angle
        GaugeType.WBO_AFR -> R.string.units_afr
        GaugeType.FUEL_CONSUMPTION -> if (source.trip) R.string.dashboard_caption_average else R.string.dashboard_caption_instant
        GaugeType.DISTANCE -> if (source.trip) R.string.trip_distance else R.string.dashboard_caption_odometer
        GaugeType.TEMPERATURE -> R.string.dashboard_caption_coolant
        GaugeType.VOLTAGE -> R.string.dashboard_caption_voltage
        GaugeType.SYNTHETIC_LOAD -> R.string.dashboard_caption_load
        GaugeType.IAC_VALVE -> R.string.dashboard_caption_tps
        GaugeType.FUEL_LEVEL -> R.string.dashboard_caption_fuel
        else -> return full
    }
    return stringResource(resId)
}

@Composable
private fun rememberLimitRanges(scale: GaugeScale, limits: DashboardLimits, normal: Color, opacity: Float = 1f): List<GaugeRange> {
    val warning = LocalSecuPalette.current.warning
    val critical = MaterialTheme.colorScheme.error
    return remember(scale, limits, normal, warning, critical, opacity) {
        val boundaries = buildList {
            add(scale.minValue)
            for (rule in limits.rules) {
                if (rule.threshold > scale.minValue && rule.threshold < scale.maxValue) add(rule.threshold)
            }
            add(scale.maxValue)
        }
        boundaries.zipWithNext { start, end ->
            val rule = limits.match(start)
            val color = when {
                rule == null -> normal
                rule.color != null -> Color(rule.color)
                rule.band.critical -> critical
                else -> warning
            }
            GaugeRange(requireNotNull(scale.normalized(start)), requireNotNull(scale.normalized(end)),
                if (rule == null) color else color.copy(alpha = color.alpha * opacity))
        }
    }
}

@Composable
internal fun DashboardDial(
    element: DashboardElement,
    scale: GaugeScale,
    renderer: GaugeDialRenderer,
    foreground: Color?,
    value: Float?,
    formatted: String,
    title: String,
    units: String,
    fontScale: Float,
    textAlignment: Alignment.Horizontal,
    highlight: Color? = null,
    actual: Float? = value,
    markers: (() -> List<GaugePeak>)? = null,
    match: DashboardLimit? = element.limits?.match(actual),
) {
    val colors = MaterialTheme.colorScheme
    val density = LocalDensity.current
    val tickLabels = remember(scale, androidx.compose.ui.platform.LocalConfiguration.current) { scale.ticks.map(scale::format) }
    val progress = scale.normalized(value)
    val animated = rememberAnimatedGaugeProgress(progress ?: 0f)
    val limits = element.limits
    val ranges: List<GaugeRange>
    val active: Color
    if (limits != null) {
        val normal = foreground ?: LocalSecuPalette.current.success
        ranges = rememberLimitRanges(scale, limits, normal)
        active = match?.let { dashboardLimitColor(it.band, it.color) } ?: normal
    } else {
        val sections = rememberGaugeRanges(scale)
        ranges = if (element.gaugeStyle == DashboardGaugeStyle.Sport && foreground != null) emptyList() else sections
        active = when (element.gaugeStyle) {
            DashboardGaugeStyle.Classic, DashboardGaugeStyle.ThinNeedle, DashboardGaugeStyle.PreciseArc -> colors.primary
            else -> foreground ?: scale.sectionFor(actual)?.let { sections[scale.sections.indexOf(it)].color } ?: colors.primary
        }
    }
    val outsideLabels = element.gaugeStyle.hasOuterLabels
    val readoutColor = highlight ?: foreground ?: colors.onSurface
    val analog = element.gaugeStyle.hasFooter
    Column(
        Modifier.fillMaxSize().semantics {
            contentDescription = title
            if (analog) stateDescription = "$formatted $units".trim()
        },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        if (element.showDialTitle != false) {
            Text(
                title, modifier = Modifier.align(textAlignment), color = foreground ?: colors.onSurfaceVariant,
                fontSize = (element.labelFontSize * fontScale).sp, lineHeight = (element.labelFontSize * fontScale).sp,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
            val edge = minOf(maxWidth, maxHeight)
            val diameter = if (outsideLabels) (edge - 28.dp).coerceAtLeast(1.dp) else edge
            val measure = remember(scale, diameter, density, outsideLabels) {
                if (outsideLabels) renderer.measureNewGaugeDial(scale, diameter, density, labelScale = (edge.value / 200f).coerceIn(1f, 2f)) else null
            }
            val dialHeight = measure?.height ?: diameter
            Canvas(Modifier.size(if (outsideLabels) diameter + 28.dp else diameter, dialHeight)) {
                with(renderer) {
                    drawGauge(
                        element.gaugeStyle, scale, colors, ranges, animated().takeIf { progress != null },
                        active, tickLabels, measure, inlineUnits = analog, highlightLastSegment = limits != null,
                        peaks = markers?.invoke().orEmpty(),
                    )
                }
            }
            val shift = measure?.let { it.centerY - dialHeight / 2f } ?: 0.dp
            if (analog) {
                val radius = measure?.faceRadius ?: (edge * .46f)
                val caption = scale.multiplierLabel?.let { stringResource(R.string.dashboard_rpm_caption, it) } ?: units
                val unitSize = (element.unitFontSize * fontScale).coerceAtLeast(1f).sp
                Box(
                    Modifier.size(radius * 1.12f, radius * .26f).absoluteOffset(y = shift + radius * .82f),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        caption, modifier = Modifier.clearAndSetSemantics {}, color = readoutColor,
                        fontSize = unitSize, lineHeight = 1.em, maxLines = 1,
                        autoSize = TextAutoSize.StepBased(minFontSize = minOf(5f, unitSize.value).sp, maxFontSize = unitSize),
                    )
                }
            } else {
                val safeSize = measure?.readoutSize ?: (edge * .52f)
                Box(Modifier.size(safeSize).absoluteOffset(y = shift), contentAlignment = Alignment.Center) {
                    DashboardDialText(element, formatted, units, fontScale, readoutColor)
                }
            }
        }
    }
}

@Composable
private fun DashboardDialText(element: DashboardElement, formatted: String, units: String, fontScale: Float, color: Color) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        val valueSize = (element.fontSize * fontScale).coerceAtLeast(1f).sp
        val unitSize = (element.unitFontSize * fontScale).coerceAtLeast(1f).sp
        if (element.numberStyle != null) {
            DashboardNumberText(formatted, element.numberStyle, valueSize, color, Modifier.weight(1f, fill = false))
        } else Text(formatted, color = color, fontSize = valueSize,
            modifier = Modifier.weight(1f, fill = false),
            autoSize = TextAutoSize.StepBased(minFontSize = minOf(10f, valueSize.value).sp, maxFontSize = valueSize),
            style = MaterialTheme.typography.titleLarge.copy(fontFeatureSettings = "tnum"), lineHeight = 1.em,
            maxLines = 1, fontWeight = FontWeight.Bold, overflow = TextOverflow.Ellipsis)
        Text(units, color = color, fontSize = unitSize,
            autoSize = TextAutoSize.StepBased(minFontSize = minOf(8f, unitSize.value).sp, maxFontSize = unitSize),
            lineHeight = 1.em,
            maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
internal fun dashboardIconResources(icon: DashboardIcon) = when (icon) {
    DashboardIcon.CheckEngine -> R.drawable.ic_check_engine to R.string.dashboard_warning_check_engine
    DashboardIcon.Fan -> R.drawable.ic_fan to R.string.dashboard_indicator_fan
    DashboardIcon.Fuel -> R.drawable.ic_fuel to R.string.sensors_frag_fuel_level_label
    DashboardIcon.Oil -> R.drawable.ic_oil to R.string.dashboard_warning_oil_pressure
    DashboardIcon.FuelLevel -> R.drawable.ic_fuel_outline to R.string.dashboard_icon_fuel_outline
    DashboardIcon.OilPressure -> R.drawable.ic_oil_outline to R.string.sensors_frag_oil_pressure_label
    DashboardIcon.Lock -> R.drawable.ic_immobilizer to R.string.dashboard_warning_immobilizer
    DashboardIcon.Coolant -> R.drawable.ic_coolant to R.string.sensors_frag_coolant_temperature_label
    DashboardIcon.Voltage -> R.drawable.ic_battery to R.string.sensors_frag_voltage_label
    DashboardIcon.OilTemperature -> R.drawable.ic_oil_temp to R.string.sensors_frag_oil_temperature_sensor_label
    DashboardIcon.AirTemperature -> R.drawable.ic_air_temp to R.string.sensors_frag_intake_air_temp_label
    DashboardIcon.Pressure -> R.drawable.ic_pressure to R.string.sensors_frag_absolute_pressure_label
    DashboardIcon.Rpm -> R.drawable.ic_rpm to R.string.sensors_frag_rpm_label
    DashboardIcon.Speed -> R.drawable.ic_gauge to R.string.sensors_frag_vehicle_speed_label
    DashboardIcon.Distance -> R.drawable.ic_road to R.string.dashboard_odometer
    DashboardIcon.Trip -> R.drawable.ic_trip to R.string.trip_distance
    DashboardIcon.Consumption -> R.drawable.ic_consumption to R.string.sensors_frag_fuel_consumption_label
    DashboardIcon.ConsumedFuel -> R.drawable.ic_canister to R.string.sensors_frag_consumed_fuel_label
    DashboardIcon.Gas -> R.drawable.ic_lpg to R.string.dashboard_icon_gas
    DashboardIcon.Throttle -> R.drawable.ic_throttle to R.string.sensors_frag_throttle_gate_label
    DashboardIcon.Injector -> R.drawable.ic_injector to R.string.dashboard_icon_injector
    DashboardIcon.Ignition -> R.drawable.ic_ignition to R.string.dashboard_icon_ignition
    DashboardIcon.Knock -> R.drawable.ic_knock to R.string.dashboard_warning_knock
    DashboardIcon.Connection -> R.drawable.ic_ecu to R.string.dashboard_icon_ecu
}

internal val LocalDashboardPreviewIcons = staticCompositionLocalOf<Map<String, ImageBitmap>?> { null }

@Composable
internal fun DashboardIconImage(element: DashboardElement, color: Color, alignment: Alignment) {
    val custom = element.customIcon
    val tint = if (element.tintIcon) ColorFilter.tint(color) else null
    val (icon, label) = dashboardIconResources(element.icon)
    val contentDescription = element.text.ifBlank {
        stringResource(when {
            custom != null -> R.string.dashboard_custom_icon
            element.systemSignal == DashboardSignal.FuelReserve -> R.string.dashboard_warning_fuel_reserve
            element.icon == DashboardIcon.FuelLevel -> R.string.sensors_frag_fuel_level_label
            else -> label
        })
    }
    val painter = if (custom != null) {
        val directory = LocalContext.current.filesDir
        val preview = LocalDashboardPreviewIcons.current
        val bitmap = if (preview != null) preview[custom] else produceState<ImageBitmap?>(null, custom, directory) {
            value = withContext(Dispatchers.IO) {
                val file = File(File(directory, DashboardLayoutRepository.ICON_DIRECTORY), "$custom.png")
                BitmapFactory.decodeFile(file.path)?.asImageBitmap()
            }
        }.value
        if (bitmap == null) return
        remember(bitmap) { BitmapPainter(bitmap) }
    } else {
        painterResource(icon)
    }
    val degrees = element.iconRotation ?: 0
    if (degrees == 0) {
        Image(painter, contentDescription, Modifier.fillMaxSize(), colorFilter = tint, contentScale = ContentScale.Fit, alignment = alignment)
        return
    }
    Canvas(Modifier.fillMaxSize(), contentDescription = contentDescription) {
        val source = painter.intrinsicSize
        val rotated = if (degrees == 180) source else Size(source.height, source.width)
        val fit = minOf(size.width / rotated.width, size.height / rotated.height)
        val bounds = IntSize((rotated.width * fit).roundToInt(), (rotated.height * fit).roundToInt())
        val origin = alignment.align(bounds, IntSize(size.width.toInt(), size.height.toInt()), layoutDirection)
        val target = source * fit
        withTransform({
            translate(origin.x + bounds.width / 2f, origin.y + bounds.height / 2f)
            rotate(degrees.toFloat(), Offset.Zero)
            translate(-target.width / 2f, -target.height / 2f)
        }) {
            with(painter) { draw(target, colorFilter = tint) }
        }
    }
}

@Composable
private fun dashboardSignalLabel(
    element: DashboardElement,
    catalog: SensorPresentationCatalog,
    condition: DashboardCondition,
    connecting: Boolean,
): String {
    element.errorBit?.let { return dashboardErrorLabel(it) }
    return when (element.systemSignal) {
        DashboardSignal.Connection -> stringResource(when {
            connecting -> R.string.dashboard_status_connecting
            condition == DashboardCondition.Active -> R.string.dashboard_status_online
            condition == DashboardCondition.Inactive -> R.string.dashboard_status_offline
            else -> R.string.dashboard_status_no_data
        })
        DashboardSignal.OilPressure -> stringResource(R.string.dashboard_warning_oil_pressure)
        DashboardSignal.HotCoolant -> stringResource(R.string.dashboard_warning_hot)
        DashboardSignal.Overheat -> stringResource(R.string.dashboard_warning_overheat)
        DashboardSignal.LowVoltage -> stringResource(R.string.dashboard_warning_low_voltage)
        DashboardSignal.CriticalVoltage -> stringResource(R.string.dashboard_warning_critical_voltage)
        DashboardSignal.HotOil -> stringResource(R.string.dashboard_warning_oil_hot)
        DashboardSignal.CriticalOilTemperature -> stringResource(R.string.dashboard_warning_oil_temp)
        DashboardSignal.SpeedThreshold -> stringResource(R.string.dashboard_speed_threshold)
        DashboardSignal.FuelReserve -> stringResource(R.string.dashboard_warning_fuel_reserve)
        DashboardSignal.Knock -> stringResource(R.string.dashboard_warning_knock)
        null -> element.indicator?.let { stringResource(catalog.indicatorTitle(it)) }.orEmpty()
    }
}
