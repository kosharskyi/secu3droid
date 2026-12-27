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

import android.graphics.Paint as NativePaint
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt
import org.secu3.android.models.DashboardGaugeStyle
import org.secu3.android.models.sensors.GaugeType
import org.secu3.android.ui.sensors.models.GaugeScale

internal data class GaugePeak(val position: Float, val color: Color)

internal data class GaugeRange(val start: Float, val end: Float, val color: Color)

@Singleton
class GaugeDialRenderer @Inject constructor() {
    internal fun DrawScope.drawGauge(
        style: DashboardGaugeStyle,
        scale: GaugeScale,
        colors: androidx.compose.material3.ColorScheme,
        sections: List<GaugeRange>,
        progress: Float?,
        activeColor: Color,
        tickLabels: List<String>,
        dialMeasure: NewGaugeDialMeasure?,
        inlineUnits: Boolean = false,
        highlightLastSegment: Boolean = false,
        peaks: List<GaugePeak> = emptyList(),
    ) {
        if (size.minDimension <= 0f) return
        when (style) {
            DashboardGaugeStyle.Classic -> drawClassicGauge(scale, colors, activeColor, sections, tickLabels, progress, inlineUnits)
            DashboardGaugeStyle.PreciseArc, DashboardGaugeStyle.ThinNeedle -> {
                val measure = requireNotNull(dialMeasure)
                drawGaugeCanvas(
                    scale, colors, activeColor, sections, progress, style, measure.faceRadius.toPx(),
                    measure.centerY.toPx(), measure.labelTextSizePx, measure.labels, inlineUnits,
                )
            }
            DashboardGaugeStyle.FilledArc, DashboardGaugeStyle.TriangularNeedle, DashboardGaugeStyle.Sport -> drawDigitalGauge(
                style, scale, sections, progress, activeColor, colors.onSurfaceVariant,
                lerp(colors.surface, colors.onSurface, .16f), highlightLastSegment,
            )
        }
        if (progress == null || peaks.isEmpty()) return
        val radius = dialMeasure?.faceRadius?.toPx() ?: size.minDimension *
            (if (style == DashboardGaugeStyle.Classic) .46f else .445f)
        val cy = dialMeasure?.centerY?.toPx() ?: center.y
        val stroke = (radius * .035f).coerceAtLeast(2.dp.toPx()).coerceAtMost(radius * .10f)
        val outer = if (dialMeasure != null) radius else radius * 1.04f
        for (peak in peaks) {
            val angle = scale.angleAt(peak.position)
            val edge = Color.Black.copy(alpha = peak.color.alpha * .85f)
            drawGaugeTick(angle, edge, center.x, cy, outer, radius * .87f, stroke * 1.65f)
            drawGaugeTick(angle, peak.color, center.x, cy, outer, radius * .87f, stroke)
        }
    }

    private fun DrawScope.drawDigitalGauge(
        style: DashboardGaugeStyle,
        scale: GaugeScale,
        sections: List<GaugeRange>,
        progress: Float?,
        active: Color,
        ink: Color,
        track: Color,
        highlightLastSegment: Boolean,
    ) {
        val radius = size.minDimension * .445f
        val sport = style == DashboardGaugeStyle.Sport
        val pointer = style == DashboardGaugeStyle.TriangularNeedle
        val width = radius * when {
            sport -> .19f
            pointer -> .055f
            else -> .115f
        }
        val rect = Rect(center, radius)
        if (sport) {
            val segments = if (size.minDimension < 140.dp.toPx()) 30 else 50
            val step = scale.sweepFor(1f / segments)
            val stroke = Stroke(width)
            repeat(segments) { i ->
                val start = scale.angleAt(i.toFloat() / segments) + step * .1f
                val fraction = (i + .5f) / segments
                val zone = sections.firstOrNull { fraction >= it.start && fraction < it.end }?.color
                val fill = ((progress ?: 0f) * segments - i).coerceIn(0f, 1f)
                drawArc(zone?.let { lerp(track, it, .22f) } ?: track, start, step * .8f, false, rect.topLeft, rect.size, style = stroke)
                if (fill > 0f) {
                    val last = highlightLastSegment && (progress ?: 0f) * segments <= i + 1
                    drawArc(if (last) active else zone ?: active, start, step * .8f * fill, false, rect.topLeft, rect.size, style = stroke)
                }
            }
        } else {
            val stroke = Stroke(width, cap = StrokeCap.Round)
            drawArc(track, GaugeScale.START_ANGLE_DEGREES, GaugeScale.SWEEP_ANGLE_DEGREES, false, rect.topLeft, rect.size, style = stroke)
            if (!pointer && progress != null && progress > 0f) {
                drawArc(active, GaugeScale.START_ANGLE_DEGREES, scale.sweepFor(progress), false, rect.topLeft, rect.size, style = stroke)
            }
        }
        val outer = radius - width / 2f - radius * .045f
        repeat(11) { index ->
            val fraction = index / 10f
            val major = index % 5 == 0
            drawGaugeTick(
                scale.angleAt(fraction), if (major) ink else ink.copy(alpha = .62f),
                center.x, center.y, outer, outer - radius * (if (major) .12f else .065f),
                radius * (if (major) .028f else .018f),
            )
        }
        if (progress == null) return
        val angle = Math.toRadians(scale.angleAt(progress).toDouble())
        val direction = Offset(cos(angle).toFloat(), sin(angle).toFloat())
        val tip = center + direction * radius
        if (pointer) {
            val base = center + direction * (radius * .74f)
            val side = Offset(-direction.y, direction.x) * (radius * .105f)
            val path = Path().apply {
                moveTo(tip.x, tip.y)
                lineTo(base.x + side.x, base.y + side.y)
                lineTo(base.x - side.x, base.y - side.y)
                close()
            }
            drawPath(path, track, style = Stroke(radius * .035f))
            drawPath(path, active)
        } else if (!sport) {
            drawCircle(active, width * .64f, tip)
            drawCircle(track, width * .29f, tip)
        }
    }

    internal fun measureNewGaugeDial(
        scale: GaugeScale,
        width: Dp,
        density: Density,
        labelOverflow: Dp = 14.dp,
        labelScale: Float = 1f,
    ): NewGaugeDialMeasure {
        val labelPaint = NativePaint(NativePaint.ANTI_ALIAS_FLAG).apply {
            textSize = with(density) { 12.sp.toPx() }
        }
        val widthPx = with(density) { width.toPx() }
        val overflowPx = with(density) { labelOverflow.toPx() }
        val maxRadius = (widthPx / 2f - with(density) { 5.dp.toPx() }).coerceAtLeast(0f)
        // The label canvas has a 2dp edge inset; a tenth-dp allowance absorbs subpixel rounding at its width limit.
        val minRadius = minOf(maxRadius, with(density) { 18.5.dp.toPx() + 32.sp.toPx() / sqrt(2f) - 0.1.dp.toPx() })
        val halfStroke = with(density) { 2.5.dp.toPx() }
        val labelGap = with(density) { 3.dp.toPx() }
        val edgePadding = with(density) { 2.dp.toPx() }
        val placement = placeNewGaugeDialLabels(
            scale = scale,
            labelPaint = labelPaint,
            maxRadius = maxRadius,
            minRadius = minRadius,
            radiusStep = with(density) { 1.dp.toPx() },
            labelTextSizes = (12 downTo 10).map { with(density) { it.sp.toPx() * labelScale } },
            canvasWidth = widthPx + overflowPx * 2f,
            halfStroke = halfStroke,
            labelGap = labelGap,
            edgePadding = edgePadding,
        )
        val radius = placement?.first ?: maxRadius
        val labelTextSize = placement?.second ?: with(density) { 12.sp.toPx() }
        val labels = placement?.third.orEmpty()
        val top = minOf(
            -radius - halfStroke,
            labels.minOfOrNull { it.centerY - it.height / 2f } ?: 0f,
        )
        val bottom = maxOf(
            radius + halfStroke,
            labels.maxOfOrNull { it.centerY + it.height / 2f } ?: 0f,
        )
        val centerY = edgePadding - top
        val height = centerY + bottom + edgePadding
        return with(density) {
            NewGaugeDialMeasure(height.toDp(), centerY.toDp(), radius.toDp(), labelTextSize, labels)
        }
    }
    private fun placeNewGaugeDialLabels(
        scale: GaugeScale,
        labelPaint: NativePaint,
        maxRadius: Float,
        minRadius: Float,
        radiusStep: Float,
        labelTextSizes: List<Float>,
        canvasWidth: Float,
        halfStroke: Float,
        labelGap: Float,
        edgePadding: Float,
    ): Triple<Float, Float, List<NewGaugeDialLabel>>? {
        val ticks = scale.ticks
        if (ticks.isEmpty()) return null
        val availableHalfWidth = canvasWidth / 2f - edgePadding

        val texts = ticks.map(scale::format)

        fun place(indices: List<Int>, radius: Float, labelTextSize: Float): List<NewGaugeDialLabel>? {
            labelPaint.textSize = labelTextSize
            val metrics = labelPaint.fontMetrics
            val textHeight = metrics.descent - metrics.ascent
            val labelWidths = texts.map(labelPaint::measureText)
            val labels = indices.map { index ->
                val tick = ticks[index]
                val angle = Math.toRadians(tick.angleDegrees.toDouble())
                val radialHalfExtent = abs(cos(angle).toFloat()) * labelWidths[index] / 2f +
                    abs(sin(angle).toFloat()) * textHeight / 2f
                val labelRadius = radius + halfStroke + labelGap + radialHalfExtent
                NewGaugeDialLabel(
                    tick = tick,
                    text = texts[index],
                    centerX = cos(angle).toFloat() * labelRadius,
                    centerY = sin(angle).toFloat() * labelRadius,
                    width = labelWidths[index],
                    height = textHeight,
                )
            }
            if (labels.map { it.text }.distinct().size != labels.size) return null
            if (labels.any { abs(it.centerX) + it.width / 2f > availableHalfWidth }) return null
            for (first in labels.indices) for (second in first + 1 until labels.size) {
                val one = labels[first]
                val two = labels[second]
                val separatedHorizontally = abs(one.centerX - two.centerX) >= (one.width + two.width) / 2f + labelGap
                val separatedVertically = abs(one.centerY - two.centerY) >= (one.height + two.height) / 2f + labelGap
                if (!separatedHorizontally && !separatedVertically) return null
            }
            return labels
        }

        fun evenlySpacedIndices(count: Int): List<Int> = when {
            scale.type == GaugeType.RPM -> scale.majorLabelTicks.map { it.index }
            else -> selectGaugeTickLabelIndices(ticks.size, count)
        }

        val candidateCounts = if (scale.type == GaugeType.RPM) listOf(scale.majorLabelTicks.size) else {
            (ticks.size downTo 5).filter { it % 2 == 1 } + if (ticks.size in 2..4) listOf(ticks.size) else emptyList()
        }
        for (labelTextSize in labelTextSizes) {
            var radius = maxRadius
            while (true) {
                for (count in candidateCounts) {
                    place(evenlySpacedIndices(count), radius, labelTextSize)?.let {
                        return Triple(radius, labelTextSize, it)
                    }
                }
                if (radius <= minRadius) break
                radius = maxOf(minRadius, radius - radiusStep)
            }
        }
        return null
    }


    private fun DrawScope.drawGaugeCanvas(
        scale: GaugeScale,
        colors: androidx.compose.material3.ColorScheme,
        activeColor: Color,
        sections: List<GaugeRange>,
        normalized: Float?,
        style: DashboardGaugeStyle,
        faceRadius: Float,
        arcCenterY: Float,
        labelTextSize: Float,
        labels: List<NewGaugeDialLabel>,
        inlineUnits: Boolean,
    ) {
        if (faceRadius <= 0f) return
        val outerStrokeWidth = minOf(5.dp.toPx(), faceRadius * .14f)
        val blueStrokeWidth = outerStrokeWidth
        val centerX = size.width / 2f
        val radius = faceRadius
        val arcRect = Rect(centerX - radius, arcCenterY - radius, centerX + radius, arcCenterY + radius)

        drawArc(
            color = colors.surfaceVariant,
            startAngle = GaugeScale.START_ANGLE_DEGREES,
            sweepAngle = GaugeScale.SWEEP_ANGLE_DEGREES,
            useCenter = false,
            topLeft = arcRect.topLeft,
            size = arcRect.size,
            style = Stroke(width = outerStrokeWidth, cap = StrokeCap.Butt),
        )
        sections.forEach { section ->
            drawArc(
                color = section.color.copy(alpha = section.color.alpha * .84f),
                startAngle = scale.angleAt(section.start),
                sweepAngle = scale.sweepFor(section.end - section.start),
                useCenter = false,
                topLeft = arcRect.topLeft,
                size = arcRect.size,
                style = Stroke(width = outerStrokeWidth, cap = StrokeCap.Butt),
            )
        }

        if (style == DashboardGaugeStyle.PreciseArc) {
            normalized?.let { progress ->
                // Keep the arc bands visually grouped while leaving 8dp between the blue edge and readout bounds.
                val innerRadius = radius - (outerStrokeWidth + blueStrokeWidth) / 2f - 3.dp.toPx()
                val innerRect = Rect(centerX - innerRadius, arcCenterY - innerRadius, centerX + innerRadius, arcCenterY + innerRadius)
                if (innerRadius > 0f && progress > 0f) drawArc(
                    color = activeColor,
                    startAngle = GaugeScale.START_ANGLE_DEGREES,
                    sweepAngle = scale.sweepFor(progress),
                    useCenter = false,
                    topLeft = innerRect.topLeft,
                    size = innerRect.size,
                    style = Stroke(width = blueStrokeWidth, cap = StrokeCap.Round),
                )
            }
            drawGaugeTicks(scale, colors.onSurfaceVariant, centerX, arcCenterY, radius, labels, preciseArc = true)
            drawDialLabels(labels, colors.onSurfaceVariant, centerX, arcCenterY, labelTextSize)
        } else {
            drawGaugeTicks(scale, colors.onSurfaceVariant, centerX, arcCenterY, radius, labels, preciseArc = false)
            normalized?.let { progress ->
                val angle = Math.toRadians(scale.angleAt(progress).toDouble())
                val needleLength = minOf(radius * .8f, radius - 14.dp.toPx()).coerceAtLeast(0f)
                drawLine(
                    color = activeColor,
                    start = Offset(centerX, arcCenterY),
                    end = Offset(centerX + cos(angle).toFloat() * needleLength, arcCenterY + sin(angle).toFloat() * needleLength),
                    strokeWidth = (radius * .032f).coerceAtLeast(2.25.dp.toPx()).coerceAtMost(radius * .05f),
                    cap = StrokeCap.Round,
                )
                val hub = Offset(centerX, arcCenterY)
                drawCircle(activeColor, radius * .105f, hub)
                drawCircle(colors.surface, radius * .049f, hub)
            }
            drawDialLabels(labels, colors.onSurfaceVariant, centerX, arcCenterY, labelTextSize)
        }
        if (!inlineUnits && labels.isNotEmpty()) scale.multiplierLabel?.let { drawScaleMultiplier(it, colors.onSurfaceVariant, centerX, arcCenterY + radius * .84f, labelTextSize) }
    }

    private fun DrawScope.drawGaugeTicks(
        scale: GaugeScale,
        tickColor: Color,
        centerX: Float,
        centerY: Float,
        radius: Float,
        labels: List<NewGaugeDialLabel>,
        preciseArc: Boolean,
    ) {
        val unit = minOf(1.dp.toPx(), radius / 36f)
        scale.ticks.forEach { tick ->
            val major = labels.any { it.index == tick.index }
            val outer = if (preciseArc) radius + 1.75f * unit else radius - 4f * unit
            val length = if (preciseArc) (if (major) 3.5f else 2f) else (if (major) 6f else 3.5f)
            drawGaugeTick(tick.angleDegrees, tickColor, centerX, centerY, outer, outer - length * unit,
                unit * (if (major) 1.6f else 1f))
        }
    }

    private fun DrawScope.drawGaugeTick(
        angleDegrees: Float,
        color: Color,
        centerX: Float,
        centerY: Float,
        outerRadius: Float,
        innerRadius: Float,
        strokeWidth: Float,
    ) {
        val angle = Math.toRadians(angleDegrees.toDouble())
        drawLine(
            color,
            Offset(centerX + cos(angle).toFloat() * innerRadius, centerY + sin(angle).toFloat() * innerRadius),
            Offset(centerX + cos(angle).toFloat() * outerRadius, centerY + sin(angle).toFloat() * outerRadius),
            strokeWidth = strokeWidth,
        )
    }

    private fun DrawScope.drawDialLabels(
        labels: List<NewGaugeDialLabel>,
        textColor: Color,
        centerX: Float,
        centerY: Float,
        textSize: Float,
    ) {
        val labelPaint = NativePaint(NativePaint.ANTI_ALIAS_FLAG).apply { color = textColor.toArgb(); this.textSize = textSize }
        drawIntoCanvas { canvas ->
            labelPaint.textAlign = NativePaint.Align.CENTER
            val baselineOffset = (labelPaint.fontMetrics.ascent + labelPaint.fontMetrics.descent) / 2f
            labels.forEach { label ->
                canvas.nativeCanvas.drawText(label.text, centerX + label.centerX, centerY + label.centerY - baselineOffset, labelPaint)
            }
        }
    }

    private fun DrawScope.drawScaleMultiplier(
        label: String,
        textColor: Color,
        centerX: Float,
        centerY: Float,
        labelTextSize: Float,
    ) {
        val paint = NativePaint(NativePaint.ANTI_ALIAS_FLAG).apply {
            color = textColor.toArgb()
            textSize = labelTextSize * .92f
            textAlign = NativePaint.Align.CENTER
        }
        drawIntoCanvas { canvas ->
            val baselineOffset = (paint.fontMetrics.ascent + paint.fontMetrics.descent) / 2f
            canvas.nativeCanvas.drawText(label, centerX, centerY - baselineOffset, paint)
        }
    }

    private fun DrawScope.drawClassicGauge(
        scale: GaugeScale, colors: androidx.compose.material3.ColorScheme, activeColor: Color, sections: List<GaugeRange>,
        tickLabels: List<String>, normalized: Float?, inlineUnits: Boolean,
    ) {
        val cx = size.width / 2f
        val dialSize = size.width
        val cy = dialSize / 2f
        val stroke = dialSize * .052f
        val radius = dialSize * .46f
        val rect = androidx.compose.ui.geometry.Rect(cx - radius, cy - radius, cx + radius, cy + radius)
        drawArc(colors.surfaceVariant, GaugeScale.START_ANGLE_DEGREES, GaugeScale.SWEEP_ANGLE_DEGREES, false, rect.topLeft, rect.size, style = Stroke(stroke, cap = StrokeCap.Butt))
        sections.forEach { (start, end, color) ->
            drawArc(color, scale.angleAt(start), scale.sweepFor(end - start), false, rect.topLeft, rect.size, style = Stroke(stroke, cap = StrokeCap.Butt))
        }
        scale.ticks.forEach { tick ->
            val major = tick.index % 2 == 0 || tick == scale.ticks.last()
            drawGaugeTick(
                tick.angleDegrees, colors.onSurface, cx, cy, radius - stroke * .7f,
                radius - stroke * (if (major) 1.85f else 1.3f), dialSize * (if (major) .014f else .008f),
            )
        }
        if (normalized != null) {
            val angle = Math.toRadians(scale.angleAt(normalized).toDouble())
            val direction = Offset(cos(angle).toFloat(), sin(angle).toFloat())
            val tip = center + direction * (radius - stroke * .6f)
            val base = center - direction * (radius * .23f)
            val side = Offset(-direction.y, direction.x) * (radius * if (inlineUnits) .036f else .055f)
            val needle = Path().apply {
                moveTo(tip.x, tip.y)
                lineTo(base.x + side.x, base.y + side.y)
                lineTo(base.x - side.x, base.y - side.y)
                close()
            }
            drawPath(needle, activeColor)
            drawCircle(colors.onSurface, radius * .135f)
            drawCircle(colors.surface, radius * .085f)
            drawCircle(activeColor, radius * .05f)
        }
        if (dialSize < 76.dp.toPx()) return
        drawIntoCanvas { canvas ->
            val ticks = scale.ticks
            val readableTickSize = maxOf(12.sp.toPx(), minOf(22.sp.toPx(), dialSize * .062f))
            val tickPaint = NativePaint(NativePaint.ANTI_ALIAS_FLAG).apply { color = colors.onSurfaceVariant.toArgb(); textAlign = NativePaint.Align.CENTER; textSize = readableTickSize }
            val largestReadableTickWidth = scale.majorLabelTicks.maxOfOrNull { tick -> tickPaint.measureText(tickLabels[tick.index]) } ?: 0f
            val tickLabelRadius = radius - stroke * 2.15f - maxOf(largestReadableTickWidth, readableTickSize) / 2f
            if (tickLabelRadius < radius * .32f) return@drawIntoCanvas
            val labelCapacity = (2..ticks.size).lastOrNull { count ->
                val halfStepAngle = Math.toRadians((scale.sweepFor(1f) / (2f * (count - 1))).toDouble())
                tickLabelRadius * 2f * kotlin.math.sin(halfStepAngle).toFloat() >= largestReadableTickWidth + 18.dp.toPx()
            } ?: minOf(2, ticks.size)
            val selectedTickIndices = if (scale.type == GaugeType.RPM) {
                val majorCount = scale.majorLabelTicks.size
                val readableMajorCount = minOf(majorCount, maxOf(5, labelCapacity - (labelCapacity + 1) % 2))
                selectGaugeTickLabelIndices(majorCount, readableMajorCount)
                    .map { scale.majorLabelTicks[it].index }
            } else {
                selectGaugeTickLabelIndices(ticks.size, labelCapacity)
            }
            selectedTickIndices.sortedBy { if (it == 0 || it == ticks.lastIndex) 0 else 1 }
                .distinctBy { tickLabels[it] }.sorted().forEach { index ->
                val tick = ticks[index]
                val angle = Math.toRadians(tick.angleDegrees.toDouble())
                canvas.nativeCanvas.drawText(tickLabels[index], cx + kotlin.math.cos(angle).toFloat() * tickLabelRadius, cy + kotlin.math.sin(angle).toFloat() * tickLabelRadius + tickPaint.textSize * .35f, tickPaint)
            }
            if (!inlineUnits) scale.multiplierLabel?.let { label ->
                val multiplierPaint = NativePaint(NativePaint.ANTI_ALIAS_FLAG).apply {
                    color = colors.onSurfaceVariant.toArgb()
                    textAlign = NativePaint.Align.CENTER
                    textSize = readableTickSize * .88f
                }
                val baselineOffset = (multiplierPaint.fontMetrics.ascent + multiplierPaint.fontMetrics.descent) / 2f
                canvas.nativeCanvas.drawText(label, cx, cy + radius * .82f - baselineOffset, multiplierPaint)
            }
        }
    }

    internal fun selectGaugeTickLabelIndices(tickCount: Int, labelCount: Int): List<Int> {
        if (tickCount <= 0 || labelCount <= 0) return emptyList()
        if (tickCount <= labelCount) return (0 until tickCount).toList()
        if (labelCount == 1) return listOf(0)
        val lastTick = tickCount - 1
        return (0 until labelCount).map { labelIndex ->
            when {
                labelIndex > (labelCount - 1) / 2 -> lastTick -
                    ((labelCount - 1 - labelIndex) * lastTick.toFloat() / (labelCount - 1)).roundToInt()
                labelCount % 2 == 1 && labelIndex == labelCount / 2 -> lastTick / 2
                else -> (labelIndex * lastTick.toFloat() / (labelCount - 1)).roundToInt()
            }
        }.distinct()
    }


}
