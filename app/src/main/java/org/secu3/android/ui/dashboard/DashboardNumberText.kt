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

import android.content.res.Resources
import android.graphics.Canvas as AndroidCanvas
import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.constrainHeight
import androidx.compose.ui.unit.constrainWidth
import org.secu3.android.R
import org.secu3.android.domain.dashboard.DashboardNumberFont
import org.secu3.android.domain.dashboard.DashboardNumberPadding
import org.secu3.android.domain.dashboard.DashboardNumberStyle
import kotlin.math.ceil

@Composable
internal fun DashboardNumberText(
    formatted: String,
    style: DashboardNumberStyle,
    fontSize: TextUnit,
    color: Color,
    modifier: Modifier = Modifier,
    unit: String = "",
    description: String = formatted,
) {
    val resources = LocalResources.current
    val metrics = remember(resources, style, unit) { NumberMetrics(resources, style, unit) }
    val width = metrics.width(formatted)
    Canvas(modifier.semantics { contentDescription = description }.layout { measurable, constraints ->
        val scale = minOf(fontSize.toPx() / metrics.em, constraints.maxWidth / width, constraints.maxHeight / metrics.height)
        val w = constraints.constrainWidth(ceil(scale * width).toInt())
        val h = constraints.constrainHeight(ceil(scale * metrics.height).toInt())
        val child = measurable.measure(Constraints.fixed(w, h))
        layout(w, h) { child.place(0, 0) }
    }) {
        val scale = minOf(fontSize.toPx() / metrics.em, size.width / width, size.height / metrics.height)
        if (scale > 0f) {
            val canvas = drawContext.canvas.nativeCanvas
            canvas.save()
            canvas.translate((size.width - width * scale) / 2f, (size.height - metrics.height * scale) / 2f)
            canvas.scale(scale, scale)
            metrics.draw(canvas, formatted, color.toArgb())
            canvas.restore()
        }
    }
}

// Measure at one reference size. Shrink the whole run together, including the plain unit suffix.
private class NumberMetrics(
    resources: Resources,
    private val style: DashboardNumberStyle,
    unit: String,
) {
    val em = 100f
    private val segmented = style.font?.segmented == true
    private val fixed = style.font?.fixedWidth == true || style.tabularDigits == true
    private val plain = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply { textSize = em }
    private val digits = Paint(plain).apply {
        typeface = when (this@NumberMetrics.style.font) {
            DashboardNumberFont.Digital7 -> resources.getFont(R.font.dseg7)
            DashboardNumberFont.Digital14 -> resources.getFont(R.font.dseg14)
            DashboardNumberFont.Monospace -> resources.getFont(R.font.robotomono)
            DashboardNumberFont.Condensed -> resources.getFont(R.font.robotocondensed)
            DashboardNumberFont.Racing -> resources.getFont(R.font.orbitron)
            null -> if (unit.isEmpty()) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
        }
        if (fixed) fontFeatureSettings = "tnum"
    }
    private val widths = FloatArray(10) { digits.measureText(it.toString()) }
    private val cell = widths.max()
    private val gap = (style.letterSpacing ?: 0).toFloat()
    private val point = digits.measureText(".")
    private val sign = digits.measureText("-")
    private val suffix = if (unit.isEmpty()) "" else " $unit"
    private val unitWidth = plain.measureText(suffix)
    private val baseline = if (segmented) em else -plain.ascent()
    val height = baseline + if (segmented && unit.isEmpty()) 0f else plain.descent()
    private val ghost = if (style.font == DashboardNumberFont.Digital14) "~" else "8"

    private fun advance(c: Char): Float = when (c) {
        '-' -> sign
        '.' -> point
        else -> if (fixed) cell else widths[c - '0']
    }

    fun width(text: String): Float {
        if (text == "—") return plain.measureText(text) + unitWidth
        val blanks = style.leadingPositions(text)
        var width = blanks * (cell + gap)
        for (i in text.indices) {
            width += advance(text[i])
            if (i < text.lastIndex) width += spacing(text, i)
        }
        return width + unitWidth
    }

    // DSEG's dot has zero advance and sits exactly on the preceding digit's right edge.
    private fun spacing(text: String, i: Int) = when {
        segmented && text[i + 1] == '.' -> 0f
        segmented && text[i] == '.' -> gap.coerceAtLeast(0f)
        else -> gap
    }

    fun draw(canvas: AndroidCanvas, text: String, color: Int) {
        plain.color = color
        if (text == "—") {
            canvas.drawText(text + suffix, 0f, baseline, plain)
            return
        }
        val segments = segmented && style.padding == DashboardNumberPadding.Segments
        digits.color = color
        val alpha = digits.alpha
        var x = 0f
        val ghostAlpha = alpha * (style.ghostOpacity ?: 10) / 100
        val start = if (text.startsWith('-')) 1 else 0
        val blanks = style.leadingPositions(text)
        for (i in text.indices) {
            if (i == start) repeat(blanks) {
                if (segments) {
                    digits.alpha = ghostAlpha
                    canvas.drawText(ghost, x, baseline, digits)
                } else if (style.padding == DashboardNumberPadding.Zeros || style.padding == DashboardNumberPadding.DimZeros) {
                    digits.alpha = if (style.padding == DashboardNumberPadding.DimZeros) alpha / 4 else alpha
                    canvas.drawText("0", x + (cell - widths[0]) / 2, baseline, digits)
                }
                x += cell + gap
            }
            val c = text[i]
            val width = advance(c)
            if (segments && c != '.') {
                digits.alpha = ghostAlpha
                canvas.drawText(ghost, x, baseline, digits)
            }
            digits.alpha = alpha
            val inset = if (c in '0'..'9') (width - widths[c - '0']) / 2 else 0f
            canvas.drawText(text, i, i + 1, x + inset, baseline, digits)
            x += width
            if (i < text.lastIndex) x += spacing(text, i)
        }
        canvas.drawText(suffix, x, baseline, plain)
    }
}
