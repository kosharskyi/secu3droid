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
package org.secu3.android.ui.sensors.chart

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.secu3.android.R
import org.secu3.android.domain.sensors.SensorChartSample
import org.secu3.android.domain.sensors.SensorChartSession
import org.secu3.android.models.InjectionTimingMode
import org.secu3.android.models.sensors.GaugeType
import org.secu3.android.ui.sensors.models.GaugeItem
import org.secu3.android.ui.sensors.models.SensorPresentationCatalog
import kotlin.math.pow
import java.text.NumberFormat

@Composable
internal fun SensorChartCard(
    item: GaugeItem,
    samples: List<SensorChartSample>,
    available: Boolean,
    timingMode: InjectionTimingMode,
    presentationCatalog: SensorPresentationCatalog,
    modifier: Modifier = Modifier,
    onMenu: () -> Unit,
    endMillis: Long? = null,
) {
    val type = item.state.gaugeType
    val gauge = presentationCatalog.gauge(type)
    val title = item.state.customName ?: stringResource(gauge.title)
    val unit = stringResource(gauge.units).trim()
    val displaySamples = remember(available, samples, type, timingMode, presentationCatalog) {
        if (!available) emptyList()
        else samples.mapNotNull { sample ->
            val value = presentationCatalog.displayValue(type, sample.value, timingMode)
            when {
                !value.isFinite() -> null
                value == sample.value -> sample
                else -> sample.copy(value = value)
            }
        }
    }
    val current = if (endMillis != null && available) item.value.ifBlank { "—" }
    else displaySamples.lastOrNull()?.let { presentationCatalog.formatValue(type, it.value) } ?: "—"
    val colors = MaterialTheme.colorScheme
    Card(
        modifier = modifier.fillMaxWidth().testTag("sensor-chart-card-${type.name}"),
        colors = CardDefaults.cardColors(containerColor = colors.surface),
        shape = RoundedCornerShape(20.dp),
        border = BorderStroke(1.dp, colors.outlineVariant),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        onClick = onMenu,
    ) {
        Column(
            Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(title, modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center, style = MaterialTheme.typography.titleMedium)
            Text(
                "$current $unit".trimEnd(),
                modifier = Modifier.fillMaxWidth().testTag("sensor-chart-latest-${type.name}"),
                color = colors.primary,
                textAlign = TextAlign.Center,
                style = MaterialTheme.typography.titleLarge.copy(fontFeatureSettings = "tnum", fontWeight = FontWeight.SemiBold),
                maxLines = 1,
            )
            if (displaySamples.isEmpty()) {
                Text(
                    stringResource(if (available && endMillis == null) R.string.sensor_chart_waiting else R.string.dashboard_status_no_data),
                    modifier = Modifier.fillMaxWidth(),
                    color = colors.onSurfaceVariant,
                    style = MaterialTheme.typography.labelSmall,
                    textAlign = TextAlign.Center,
                )
            } else {
                val minimum = displaySamples.minOf { it.value }
                val maximum = displaySamples.maxOf { it.value }
                val span = maximum - minimum
                val headroom = if (span > 0f) span * 0.08f else maxOf(kotlin.math.abs(maximum) * 0.05f, 10f.pow(-presentationCatalog.decimals(type)))
                val low = minimum - headroom
                val high = maximum + headroom
                val locale = LocalLocale.current.platformLocale
                val formatter = remember(locale, type) {
                    NumberFormat.getNumberInstance(locale).apply {
                        isGroupingUsed = false
                        maximumFractionDigits = presentationCatalog.decimals(type).coerceAtMost(6)
                    }
                }
                val description = stringResource(R.string.sensor_chart_description, title)
                Row(Modifier.height(112.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Column(Modifier.fillMaxHeight(), verticalArrangement = Arrangement.SpaceBetween) {
                        listOf(high, (high + low) / 2f, low).forEach { value ->
                            Text(formatter.format(value), color = colors.onSurfaceVariant, style = MaterialTheme.typography.labelSmall, maxLines = 1)
                        }
                    }
                    Canvas(
                        Modifier.weight(1f).fillMaxHeight().testTag("sensor-chart-plot-${type.name}")
                            .semantics { contentDescription = description },
                    ) {
                        val left = 2.dp.toPx()
                        val right = size.width - left
                        val top = 6.dp.toPx()
                        val bottom = size.height - 6.dp.toPx()
                        if (right <= left || bottom <= top) return@Canvas
                        for (step in 0..2) {
                            val y = top + (bottom - top) * step / 2f
                            drawLine(colors.outlineVariant, Offset(left, y), Offset(right, y), 1.dp.toPx())
                        }
                        val startTime = (endMillis ?: displaySamples.last().elapsedMillis) - SensorChartSession.WINDOW_MILLIS
                        val path = Path()
                        var latest = Offset.Zero
                        displaySamples.forEachIndexed { index, sample ->
                            val time = ((sample.elapsedMillis - startTime).toDouble() / SensorChartSession.WINDOW_MILLIS)
                                .toFloat().coerceIn(0f, 1f)
                            val value = ((sample.value - low) / (high - low)).coerceIn(0f, 1f)
                            latest = Offset(left + time * (right - left), bottom - value * (bottom - top))
                            if (index == 0) path.moveTo(latest.x, latest.y) else path.lineTo(latest.x, latest.y)
                        }
                        drawPath(path, colors.primary, style = Stroke(width = 2.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
                        drawCircle(colors.primary, radius = 3.dp.toPx(), center = latest)
                    }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(stringResource(R.string.sensor_chart_time_start), color = colors.onSurfaceVariant, style = MaterialTheme.typography.labelSmall)
                    Text(stringResource(R.string.sensor_chart_time_end), color = colors.onSurfaceVariant, style = MaterialTheme.typography.labelSmall)
                }
            }
        }
    }
}
