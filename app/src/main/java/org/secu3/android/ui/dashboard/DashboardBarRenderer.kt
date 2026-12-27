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

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.unit.dp
import org.secu3.android.domain.dashboard.DashboardBarStyle
import org.secu3.android.domain.dashboard.DashboardElement
import org.secu3.android.ui.sensors.GaugePeak
import org.secu3.android.ui.sensors.GaugeRange
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class DashboardBarRenderer @Inject constructor() {
    internal fun DrawScope.drawBar(
        element: DashboardElement,
        progress: Float?,
        zero: Float?,
        accent: Color,
        track: Color,
        ticks: Color,
        ranges: List<GaugeRange> = emptyList(),
        active: Color = accent,
        zeroColor: Color = ticks,
        peaks: List<GaugePeak> = emptyList(),
    ) {
        val vertical = element.barVertical == true
        val length = if (vertical) size.height else size.width
        val breadth = if (vertical) size.width else size.height
        if (length <= 0f || breadth <= 0f) return
        val style = element.effectiveBarStyle
        val showTicks = element.barShowTicks != false
        val marker = element.barShowMarker != false &&
            (style == DashboardBarStyle.Solid || style == DashboardBarStyle.Segmented)
        val origin = zero?.takeIf {
            element.barFromZero == true && style != DashboardBarStyle.Marker && it > 0f && it < 1f
        }
        val legacy = style == DashboardBarStyle.Solid && showTicks && marker
        val before = if (marker) .25f else 0f
        val after = if (showTicks) .96f else before
        val thickness = element.barThickness ?: 32
        val maximum = breadth / (1f + before + after)
        val height = if (legacy) {
            // Preserve the original geometry at 32% without a jump on either side of the slider.
            val original = minOf(breadth * .32f, length * .08f)
            if (thickness <= 32) original * (thickness / 32f)
            else original + (maximum - original) * ((thickness - 32) / 68f)
        } else maximum * thickness / 100f
        val top = if (legacy) minOf(breadth / 2f - height * .7f, breadth - height * (1f + after))
            else (breadth - height * (1f + after - before)) / 2f
        val inset = if (style == DashboardBarStyle.Marker) minOf(height / 2f, length * .1f) else 0f
        val span = length - inset * 2f
        val mid = top + height / 2f
        val stroke = minOf(2.dp.toPx(), length * .02f)
        withTransform({
            if (vertical) {
                translate(0f, length)
                rotate(-90f, Offset.Zero)
            }
            if (element.barReversed == true) scale(-1f, 1f, Offset(length / 2f, 0f))
        }) {
            val start = origin ?: 0f
            val end = progress ?: start
            val low = minOf(start, end)
            val high = maxOf(start, end)
            when (style) {
                DashboardBarStyle.Solid -> {
                    val corner = CornerRadius(height * .24f)
                    drawRoundRect(track, Offset(0f, top), Size(length, height), corner)
                    if (low < high) {
                        val offset = Offset(low * length, top)
                        val fill = Size((high - low) * length, height)
                        if (ranges.isEmpty()) drawRoundRect(accent, offset, fill, corner)
                        for (range in ranges) {
                            clipRect(range.start * length, 0f, range.end * length, breadth) {
                                drawRoundRect(range.color, offset, fill, corner)
                            }
                        }
                    }
                }
                DashboardBarStyle.Segmented, DashboardBarStyle.Led -> {
                    val count = element.barSegments ?: 20
                    val step = length / count
                    val gap = minOf(step * .18f, 4.dp.toPx())
                    val width = step - gap
                    val radius = minOf(width, height) / 2f
                    val corner = CornerRadius(radius * .32f)
                    for (i in 0 until count) {
                        val left = i.toFloat() / count
                        val right = (i + 1f) / count
                        val leading = if (end > start) right >= end else left <= end
                        val color = when {
                            low == high || left >= high || right <= low -> track
                            leading -> active
                            else -> ranges.firstOrNull { (left + right) / 2f < it.end }?.color ?: accent
                        }
                        val x = (i + .5f) * step
                        if (style == DashboardBarStyle.Led) drawCircle(color, radius, Offset(x, mid))
                        else drawRoundRect(color, Offset(x - width / 2f, top), Size(width, height), corner)
                    }
                }
                DashboardBarStyle.Marker -> {
                    val radius = inset
                    val line = minOf(2.dp.toPx(), height * .25f)
                    if (ranges.isEmpty()) drawLine(ticks, Offset(radius, mid), Offset(length - radius, mid), line)
                    for (range in ranges) {
                        drawLine(range.color, Offset(radius + span * range.start, mid), Offset(radius + span * range.end, mid), line)
                    }
                    if (progress != null) {
                        val x = radius + span * progress
                        drawPath(Path().apply {
                            moveTo(x, mid - radius)
                            lineTo(x + radius, mid)
                            lineTo(x, mid + radius)
                            lineTo(x - radius, mid)
                            close()
                        }, active)
                    }
                }
            }
            if (marker && progress != null) {
                val x = (length * progress).coerceIn(stroke / 2f, length - stroke / 2f)
                drawLine(active, Offset(x, top - height * .25f), Offset(x, top + height * 1.25f), stroke)
            }
            if (origin != null) {
                val x = length * origin
                drawLine(zeroColor, Offset(x, top), Offset(x, top + height), stroke)
            }
            for (peak in peaks) {
                val color = peak.color.copy(alpha = peak.color.alpha * track.alpha)
                val edge = Color.Black.copy(alpha = color.alpha * .85f)
                val x = inset + span * peak.position
                if (style == DashboardBarStyle.Led) {
                    val r = minOf(6.dp.toPx(), breadth * .18f, length * .045f)
                    val centerX = x.coerceIn(r * 1.25f, length - r * 1.25f)
                    val ledRadius = minOf(height, length / (element.barSegments ?: 20)) / 2f
                    val tip = maxOf(mid - ledRadius, r * 2f)
                    val triangle = Path().apply {
                        moveTo(centerX, tip)
                        lineTo(centerX - r, tip - r * 1.6f)
                        lineTo(centerX + r, tip - r * 1.6f)
                        close()
                    }
                    drawPath(triangle, edge, style = androidx.compose.ui.graphics.drawscope.Stroke(r * .35f))
                    drawPath(triangle, color)
                } else {
                    val width = minOf(3.dp.toPx(), length * .04f)
                    val px = x.coerceIn(width, length - width)
                    val half = minOf(maxOf(height * .65f, 5.dp.toPx()), mid, breadth - mid)
                    val from = Offset(px, mid - half)
                    val to = Offset(px, mid + half)
                    drawLine(edge, from, to, width * 1.75f)
                    drawLine(color, from, to, width)
                }
            }
            if (showTicks) {
                val y = top + height * 1.42f
                repeat(11) { i ->
                    val x = inset + span * i / 10f
                    val tick = height * (if (i % 5 == 0) .54f else .28f)
                    drawLine(ticks, Offset(x, y), Offset(x, y + tick), 1.dp.toPx())
                }
            }
        }
    }
}
