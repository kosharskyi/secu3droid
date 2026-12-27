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

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.unit.dp
import org.secu3.android.domain.dashboard.DashboardScaleRange
import org.secu3.android.domain.dashboard.DashboardSparkline
import org.secu3.android.domain.dashboard.SparklineScale
import org.secu3.android.domain.dashboard.SparklineStyle
import org.secu3.android.domain.sensors.SensorChartSample
import org.secu3.android.ui.sensors.models.GaugeScale
import org.secu3.android.ui.sensors.models.SensorPresentationCatalog
import kotlin.math.roundToInt

@Composable
internal fun DashboardSparklinePlot(
    spark: DashboardSparkline,
    scale: GaugeScale,
    catalog: SensorPresentationCatalog,
    trace: List<SensorChartSample>,
    preview: Boolean,
    color: Color,
    modifier: Modifier,
) {
    val samples = if (!preview) trace else remember(scale, spark.historySeconds) {
        val fractions = listOf(.25f, .32f, .28f, .55f, .58f, .49f, .71f, .68f, .77f, .53f, .42f)
        fractions.mapIndexed { i, fraction ->
            SensorChartSample(i * spark.historySeconds * 100L, scale.defaultMin + fraction * (scale.defaultMax - scale.defaultMin))
        }
    }
    if (samples.isEmpty()) return
    val values = remember(samples, scale, preview) {
        FloatArray(samples.size) { index ->
            val raw = samples[index].value
            if (preview || !raw.isFinite()) raw else catalog.displayValue(scale.type, raw, scale.injectionTimingMode)
        }
    }
    val bounds = remember(values, spark, scale) {
        val sensor = DashboardScaleRange(scale.defaultMin, scale.defaultMax)
        when (spark.scale) {
            SparklineScale.Auto -> spark.autoRange(values, sensor)
            SparklineScale.Sensor -> sensor
            SparklineScale.Custom -> requireNotNull(spark.range)
        }
    } ?: return
    val animated = !preview && spark.scale == SparklineScale.Auto
    val low = remember(animated) { Animatable(bounds.min) }
    val high = remember(animated) { Animatable(bounds.max) }
    if (animated) {
        LaunchedEffect(bounds.min) {
            if (bounds.min <= low.value) low.snapTo(bounds.min)
            else low.animateTo(bounds.min, tween(1000, easing = LinearEasing))
        }
        LaunchedEffect(bounds.max) {
            if (bounds.max >= high.value) high.snapTo(bounds.max)
            else high.animateTo(bounds.max, tween(1000, easing = LinearEasing))
        }
    }
    val plot = remember { SparklinePlot() }
    val ink = color.copy(alpha = color.alpha * spark.opacity / 100f)
    Canvas(modifier) {
        val min = if (animated) minOf(bounds.min, low.value) else bounds.min
        val max = if (animated) maxOf(bounds.max, high.value) else bounds.max
        with(plot) { draw(spark, samples, values, ink, min, max) }
    }
}

// A layer owns its reusable path. Never share this mutable geometry between instruments.
private class SparklinePlot {
    private val path = Path()

    fun DrawScope.draw(
        spark: DashboardSparkline,
        samples: List<SensorChartSample>,
        values: FloatArray,
        ink: Color,
        min: Float,
        max: Float,
    ) {
        if (size.minDimension <= 0f || max <= min) return
        val bars = spark.style == SparklineStyle.Histogram
        val stroke = spark.lineWidth.dp.toPx()
        val dot = maxOf(stroke, 2.5.dp.toPx())
        val pad = minOf(size.minDimension / 4, if (bars) 2.dp.toPx() else dot)
        val width = size.width - 2 * pad
        val height = size.height - 2 * pad
        val right = samples.last().elapsedMillis
        fun x(i: Int) = pad + width * (1f - (right - samples[i].elapsedMillis) / (spark.historySeconds * 1000f))
        fun y(v: Float) = pad + height * (1f - ((v - min) / (max - min)).coerceIn(0f, 1f))
        val zero = spark.showZeroLine && min <= 0f && max >= 0f
        val base = if (zero) y(0f) else pad + height
        // Derive columns from elapsed time. Rounding already projected x positions can merge
        // adjacent 100 ms readings on a wide plot.
        val intervals = if (bars) minOf(spark.historySeconds * 10, (width / 4.dp.toPx()).toInt())
            else width.toInt()
        val columns = intervals.coerceAtLeast(1)
        val bucket = width / columns
        fun column(index: Int) = ((right - samples[index].elapsedMillis) * columns / (spark.historySeconds * 1000f)).roundToInt()
        clipRect {
            if (zero) {
                val dash = 3.dp.toPx()
                drawLine(ink, Offset(pad, base), Offset(size.width - pad, base), 1.dp.toPx(),
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(dash, dash)))
            }
            var i = 0
            while (i < values.size) {
                if (!values[i].isFinite()) {
                    i++
                    continue
                }
                val start = i
                path.reset()
                path.moveTo(x(i), y(values[i]))
                while (i < values.size && values[i].isFinite()) {
                    val first = i
                    val bucketIndex = column(i)
                    var lo = i
                    var hi = i
                    i++
                    while (i < values.size && values[i].isFinite() && column(i) == bucketIndex) {
                        if (values[i] < values[lo]) lo = i
                        if (values[i] > values[hi]) hi = i
                        i++
                    }
                    if (bars) {
                        val center = size.width - pad - bucketIndex * bucket
                        val top = minOf(base, y(values[hi]))
                        val bottom = maxOf(base, y(values[lo]))
                        drawLine(ink, Offset(center, top), Offset(center, maxOf(top + 1f, bottom)), bucket * .72f)
                    } else {
                        // Keep both extrema in time order even when many packets share a pixel.
                        path.lineTo(x(first), y(values[first]))
                        if (i - first > 1) {
                            val earlier = minOf(hi, lo)
                            val later = maxOf(hi, lo)
                            path.lineTo(x(earlier), y(values[earlier]))
                            path.lineTo(x(later), y(values[later]))
                            path.lineTo(x(i - 1), y(values[i - 1]))
                        }
                    }
                }
                if (bars) continue
                drawPath(path, ink, style = Stroke(stroke, join = StrokeJoin.Round))
                if (spark.style == SparklineStyle.Gradient && i - start > 1) {
                    fillGradient(x(start), x(i - 1), base, ink)
                }
                if (spark.showLastPoint && i == values.size) drawCircle(ink, dot, Offset(x(i - 1), y(values[i - 1])))
            }
        }
    }

    private fun DrawScope.fillGradient(left: Float, right: Float, base: Float, ink: Color) {
        path.lineTo(right, base)
        path.lineTo(left, base)
        path.close()
        val fill = ink.copy(alpha = ink.alpha * .65f)
        val clear = ink.copy(alpha = 0f)
        val origin = (base / size.height).coerceIn(.001f, .999f)
        drawPath(path, Brush.verticalGradient(0f to fill, origin to clear, 1f to fill))
    }
}
