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

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.ui.Alignment
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.sp
import org.secu3.android.models.DashboardGaugeStyle
import org.secu3.android.ui.sensors.models.GaugeScale
import org.secu3.android.ui.sensors.models.GaugeTick
import kotlin.math.sqrt

internal data class NewGaugeDialLabel(val tick: GaugeTick, val text: String, val centerX: Float, val centerY: Float, val width: Float, val height: Float) {
    val index: Int get() = tick.index
    val value: Float get() = tick.value
}
internal data class NewGaugeDialMeasure(
    val height: Dp,
    val centerY: Dp,
    val faceRadius: Dp,
    val labelTextSizePx: Float,
    val labels: List<NewGaugeDialLabel>,
) {
    // Two 5dp arcs, a 3dp gap and 8dp of text clearance.
    val readoutSize get() = (faceRadius - 18.5.dp).coerceAtLeast(0.dp) * sqrt(2f)
}

@Composable
internal fun rememberGaugeRanges(scale: GaugeScale): List<GaugeRange> {
    val context = LocalContext.current
    val resources = LocalResources.current
    val surface = MaterialTheme.colorScheme.surface
    return remember(scale, resources, context.theme, surface) {
        scale.sections.map { section ->
            val color = Color(resources.getColor(section.color, context.theme))
            val contrast = if (surface.luminance() > .5f && color.luminance() > .45f) {
                lerp(color, Color.Black, .35f)
            } else color
            GaugeRange(section.start, section.end, contrast)
        }
    }
}

@Composable
internal fun NewGaugeDial(
    scale: GaugeScale,
    renderer: GaugeDialRenderer,
    progress: () -> Float?,
    formattedValue: String,
    unit: String,
    style: DashboardGaugeStyle,
    dialMeasure: NewGaugeDialMeasure?,
    modifier: Modifier = Modifier,
) {
    val sections = rememberGaugeRanges(scale)
    val colors = MaterialTheme.colorScheme
    val tickLabels = remember(scale, androidx.compose.ui.platform.LocalConfiguration.current) { scale.ticks.map(scale::format) }
    Box(modifier, contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            with(renderer) {
                drawGauge(style, scale, colors, sections, progress(), colors.primary, tickLabels, dialMeasure)
            }
        }
        if (!style.hasFooter) {
            val bounds = if (dialMeasure != null) {
                val readoutSize = dialMeasure.readoutSize
                Modifier.size(readoutSize).align(Alignment.TopCenter).offset(y = dialMeasure.centerY - readoutSize / 2f)
            } else Modifier.fillMaxSize(.52f)
            GaugeReadout(
                formattedValue = formattedValue,
                unit = unit,
                color = colors.onSurface,
                unitColor = colors.onSurfaceVariant,
                modifier = bounds,
                maxFontSize = 28.sp,
            )
        }
    }
}

@Composable
private fun GaugeReadout(
    formattedValue: String,
    unit: String,
    color: Color,
    unitColor: Color,
    modifier: Modifier,
    maxFontSize: androidx.compose.ui.unit.TextUnit,
) {
    Column(
        modifier = modifier.clearAndSetSemantics {},
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(
            text = formattedValue,
            modifier = Modifier.weight(1f, fill = false).fillMaxWidth(),
            color = color,
            textAlign = TextAlign.Center,
            fontSize = maxFontSize,
            maxLines = 1,
            autoSize = TextAutoSize.StepBased(minFontSize = 12.sp, maxFontSize = maxFontSize, stepSize = 1.sp),
            style = MaterialTheme.typography.titleLarge.copy(
                fontWeight = FontWeight.SemiBold,
                fontFeatureSettings = "tnum",
                lineHeight = 1.1.em,
            ),
        )
        Text(
            text = unit,
            color = unitColor,
            style = MaterialTheme.typography.bodySmall,
            textAlign = TextAlign.Center,
            maxLines = 1,
            autoSize = TextAutoSize.StepBased(minFontSize = 11.sp, maxFontSize = 12.sp, stepSize = 1.sp),
        )
    }
}
