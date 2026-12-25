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

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import org.secu3.android.R
import org.secu3.android.domain.dashboard.TripSummary

@Composable
internal fun DashboardTripSummary(summary: TripSummary, onDismiss: () -> Unit) {
    val hint = stringResource(R.string.trip_summary_dismiss)
    BoxWithConstraints(
        Modifier.fillMaxSize().clickable(onClickLabel = hint, onClick = onDismiss)
            .windowInsetsPadding(WindowInsets.safeDrawing).padding(12.dp),
        contentAlignment = Alignment.Center,
    ) {
        val seconds = summary.durationMillis / 1000
        val trip = summary.trip
        val spacing = if (maxHeight < 400.dp) 8.dp else 16.dp
        val columns = when {
            maxWidth >= 600.dp -> 3
            maxWidth >= 400.dp -> 2
            else -> 1
        }
        Column(
            Modifier.widthIn(max = 960.dp).verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(spacing),
        ) {
            Text(stringResource(R.string.trip_summary_title), style = MaterialTheme.typography.headlineSmall)
            val readings = listOf(
                Reading(R.string.sensors_frag_distance_label, trip.distance?.let { "%.1f".format(it) }, R.string.units_km),
                Reading(R.string.trip_duration, "%02d:%02d:%02d".format(seconds / 3600, seconds / 60 % 60, seconds % 60)),
                Reading(R.string.trip_average_speed, summary.averageSpeed?.let { "%.1f".format(it) }, R.string.units_km_h),
                Reading(R.string.sensors_frag_consumed_fuel_label, trip.fuel?.let { "%.2f".format(it) }, R.string.units_liter),
                Reading(R.string.dashboard_caption_average, trip.average?.let { "%.2f".format(it) }, R.string.units_l_per_100km),
            )
            for (row in readings.chunked(columns)) {
                Row(
                    Modifier.fillMaxWidth().height(IntrinsicSize.Min),
                    horizontalArrangement = Arrangement.spacedBy(spacing),
                ) {
                    for (reading in row) {
                        SummaryReading(Modifier.weight(1f).fillMaxHeight(), reading)
                    }
                }
            }
            Text(stringResource(R.string.trip_waiting), style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
            Text(hint, style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.Center)
        }
    }
}

private data class Reading(val title: Int, val value: String?, val units: Int? = null)

@Composable
private fun SummaryReading(modifier: Modifier, reading: Reading) {
    ElevatedCard(modifier) {
        Column(Modifier.fillMaxWidth().padding(8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(stringResource(reading.title), style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
            val units = reading.units?.let { stringResource(it) }
            Text(
                text = buildAnnotatedString {
                    append(reading.value ?: "—")
                    if (units != null) {
                        withStyle(SpanStyle(fontSize = (24f / 44f).em)) { append(" $units") }
                    }
                },
                style = MaterialTheme.typography.displayMedium,
                autoSize = TextAutoSize.StepBased(minFontSize = 12.sp, maxFontSize = 44.sp, stepSize = 1.sp),
                lineHeight = 1.2.em,
                maxLines = 1,
            )
        }
    }
}
