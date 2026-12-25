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

import android.view.KeyEvent
import android.widget.Toast
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavBackStackEntry
import kotlinx.coroutines.launch
import org.secu3.android.R
import org.secu3.android.domain.dashboard.TripState
import org.secu3.android.models.sensors.GaugeType
import org.secu3.android.ui.MainActivity
import org.secu3.android.ui.compose.FuelCalibrationDialog
import org.secu3.android.ui.compose.SecuTabRow
import org.secu3.android.ui.compose.SecuTopAppBar
import org.secu3.android.ui.sensors.models.SensorPresentationCatalog

internal class TripResetKey {
    private var downTime: Long? = null
    private var device = 0

    fun cancel() { downTime = null }

    fun handle(event: KeyEvent, key: Int, onReset: () -> Unit): Boolean {
        if (event.keyCode != key) return false
        when (event.action) {
            KeyEvent.ACTION_DOWN -> if (event.repeatCount == 0) {
                device = event.deviceId
                downTime = event.downTime
            }
            KeyEvent.ACTION_UP -> if (device == event.deviceId && downTime == event.downTime) {
                downTime = null
                if (!event.isCanceled && event.eventTime - event.downTime >= 2000) onReset()
            }
        }
        return true
    }
}

@Composable
internal fun Modifier.tripResetKey(key: Int?, onReset: () -> Unit): Modifier {
    if (key == null) return this
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val focus = remember { FocusRequester() }
    val handler = remember(key) { TripResetKey() }
    LifecycleResumeEffect(key) {
        focus.requestFocus()
        onPauseOrDispose { handler.cancel() }
    }
    return onPreviewKeyEvent {
        lifecycle.currentState == Lifecycle.State.RESUMED && handler.handle(it.nativeKeyEvent, key, onReset)
    }.focusRequester(focus).focusable()
}

@Composable
internal fun TripMessages(viewModel: DashboardViewModel) {
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    LaunchedEffect(owner, viewModel) {
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            viewModel.tripMessages.collect { Toast.makeText(context, it, Toast.LENGTH_SHORT).show() }
        }
    }
}

@Composable
internal fun TripResetDialog(trip: TripState, onReset: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.trip_reset)) },
        text = { Text(stringResource(if (trip.odometer == null) R.string.trip_waiting else R.string.trip_confirm)) },
        confirmButton = {
            Button(onClick = { onReset(); onDismiss() }, enabled = trip.odometer != null) {
                Text(stringResource(R.string.trip_reset))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(android.R.string.cancel)) } },
    )
}

@Composable
internal fun DashboardTripRoute(
    dashboardEntry: NavBackStackEntry,
    activity: MainActivity,
    darkTheme: Boolean?,
    onNavigateUp: () -> Unit,
) {
    val dashboard: DashboardViewModel = viewModel(
        viewModelStoreOwner = dashboardEntry,
        factory = activity.defaultViewModelProviderFactory,
        extras = dashboardEntry.defaultViewModelCreationExtras,
    )
    TripMessages(dashboard)
    val trip by dashboard.trip.collectAsStateWithLifecycle(
        TripState(storageError = true), minActiveState = Lifecycle.State.RESUMED,
    )
    var calibrating by rememberSaveable { mutableStateOf(false) }
    var confirm by rememberSaveable { mutableStateOf(false) }
    DashboardTheme(darkTheme) {
        DashboardTripScreen(
            trip, dashboard.presentationCatalog, onNavigateUp,
            onReset = { confirm = true },
            onCalibrate = { calibrating = true },
            onSave = dashboard::setTripResetKey,
        )
        if (calibrating) {
            FuelCalibrationDialog(
                dashboard.tripComputer, trip.correction.takeUnless { trip.storageError }, trip.fuel,
                manageKeyboard = true,
            ) {
                calibrating = false
            }
        }
        if (confirm) TripResetDialog(trip, dashboard::resetTrip) { confirm = false }
    }
}

@Composable
internal fun DashboardTripScreen(
    trip: TripState,
    catalog: SensorPresentationCatalog,
    onNavigateUp: () -> Unit,
    onReset: () -> Unit,
    onCalibrate: () -> Unit,
    onSave: (Int?) -> Unit,
) {
    val pager = rememberPagerState { 2 }
    val scope = rememberCoroutineScope()
    var draft by rememberSaveable { mutableStateOf<Int?>(null) }
    var edited by rememberSaveable { mutableStateOf(false) }
    val key = if (edited) draft else trip.resetKey
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column {
            SecuTopAppBar(title = stringResource(R.string.trip_title), onNavigateUp = onNavigateUp)
            SecuTabRow(
                titles = listOf(stringResource(R.string.trip_tab), stringResource(R.string.title_activity_settings)),
                selectedIndex = pager.currentPage,
                selectionPosition = { pager.currentPage + pager.currentPageOffsetFraction },
                onSelected = { scope.launch { pager.animateScrollToPage(it) } },
                scrollable = false,
                testTag = "trip-tabs",
            )
            HorizontalPager(
                state = pager,
                modifier = Modifier.windowInsetsPadding(
                    WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom),
                ),
                verticalAlignment = Alignment.Top,
            ) { page ->
                BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
                    val wide = maxWidth >= 640.dp * LocalDensity.current.fontScale.coerceAtLeast(1f)
                    val padding = if (wide && maxHeight >= 320.dp) 24.dp else 16.dp
                    val short = maxHeight < 200.dp
                    Column(
                        Modifier.widthIn(max = if (wide) 1080.dp else 520.dp).fillMaxWidth()
                            .verticalScroll(rememberScrollState())
                            .padding(horizontal = padding, vertical = if (short) 8.dp else padding),
                        verticalArrangement = Arrangement.spacedBy(if (short) 8.dp else 16.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        if (page == 0) {
                            TripReadings(trip, catalog, wide, onReset)
                        } else {
                            TripSettings(
                                trip, wide, key, pager.currentPage == page, onCalibrate,
                                onKeyChange = { draft = it; edited = true },
                                onSave = { onSave(key) },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TripReadings(trip: TripState, catalog: SensorPresentationCatalog, wide: Boolean, onReset: () -> Unit) {
    FlowRow(
        Modifier.fillMaxWidth(),
        maxItemsInEachRow = if (wide) 3 else 1,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        for ((source, presentation) in catalog.tripGauges) {
            val value = trip.value(source.gauge)
            ElevatedCard(Modifier.weight(1f)) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    val title = if (source.gauge == GaugeType.FUEL_CONSUMPTION) {
                        R.string.dashboard_caption_average
                    } else {
                        catalog.gauge(source.gauge).title
                    }
                    Text(stringResource(title), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    val reading = if (value == null) "—" else
                        catalog.formatValue(source.gauge, value) + " " + stringResource(presentation.units)
                    Text(reading, style = MaterialTheme.typography.headlineMedium)
                }
            }
        }
    }
    val hint = when {
        trip.storageError -> R.string.trip_failed
        trip.odometer == null -> R.string.trip_waiting
        trip.needsReset -> R.string.trip_start
        else -> null
    }
    if (hint != null) Text(stringResource(hint))
    OutlinedButton(onClick = onReset, enabled = trip.odometer != null, modifier = Modifier.heightIn(min = 48.dp)) {
        Icon(painterResource(R.drawable.ic_reset), null, Modifier.size(20.dp))
        Spacer(Modifier.width(8.dp))
        Text(stringResource(R.string.trip_reset))
    }
}

@Composable
private fun TripSettings(
    trip: TripState,
    wide: Boolean,
    key: Int?,
    active: Boolean,
    onCalibrate: () -> Unit,
    onKeyChange: (Int?) -> Unit,
    onSave: () -> Unit,
) {
    var listening by remember(active) { mutableStateOf(false) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(listening) { if (listening) focus.requestFocus() }
    FlowRow(
        Modifier.fillMaxWidth()
            .onPreviewKeyEvent {
                val event = it.nativeKeyEvent
                val code = event.keyCode
                if (!listening || code == KeyEvent.KEYCODE_UNKNOWN || KeyEvent.isModifierKey(code) ||
                    event.isSystem && code != KeyEvent.KEYCODE_VOLUME_UP && code != KeyEvent.KEYCODE_VOLUME_DOWN &&
                    code !in KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE..KeyEvent.KEYCODE_MEDIA_FAST_FORWARD
                ) return@onPreviewKeyEvent false
                if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) {
                    onKeyChange(code)
                    listening = false
                }
                true
            }.focusRequester(focus).focusable(),
        maxItemsInEachRow = if (wide) 2 else 1,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        if (trip.storageError) {
            Text(stringResource(R.string.trip_failed), Modifier.weight(1f))
        } else {
            ElevatedCard(Modifier.weight(1f)) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    Text(stringResource(R.string.fuel_calibration_current, trip.correction), style = MaterialTheme.typography.titleMedium)
                    OutlinedButton(onClick = onCalibrate, enabled = !listening, modifier = Modifier.testTag("trip-calibration")) {
                        Text(stringResource(R.string.fuel_calibration_action))
                    }
                }
            }
        }
        ElevatedCard(Modifier.weight(1f)) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedButton(onClick = { listening = !listening }) {
                    Text(stringResource(if (listening) R.string.trip_listen else R.string.trip_assign))
                }
                if (key != null) {
                    Text(KeyEvent.keyCodeToString(key).removePrefix("KEYCODE_"), style = MaterialTheme.typography.titleMedium)
                    TextButton(onClick = { onKeyChange(null); listening = false }) { Text(stringResource(R.string.trip_clear)) }
                }
                Text(stringResource(R.string.trip_hold), style = MaterialTheme.typography.bodyMedium)
                Button(onClick = onSave, enabled = !trip.storageError && !listening && key != trip.resetKey) {
                    Text(stringResource(R.string.save))
                }
            }
        }
    }
}
