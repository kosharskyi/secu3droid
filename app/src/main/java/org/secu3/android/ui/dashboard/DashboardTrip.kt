package org.secu3.android.ui.dashboard

import android.view.KeyEvent
import android.widget.Toast
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import org.secu3.android.R
import org.secu3.android.domain.dashboard.TripState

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
internal fun TripSettingsAction(viewModel: DashboardViewModel) {
    TripMessages(viewModel)
    var open by rememberSaveable { mutableStateOf(false) }
    IconButton(onClick = { open = true }, modifier = Modifier.testTag("dashboard-trip")) {
        Icon(painterResource(R.drawable.ic_gauge), stringResource(R.string.trip_title))
    }
    if (!open) return
    val trip by viewModel.trip.collectAsStateWithLifecycle(TripState(), minActiveState = Lifecycle.State.RESUMED)
    var confirm by rememberSaveable { mutableStateOf(false) }
    var factor by rememberSaveable(trip.correction) { mutableStateOf(trip.correction.toString()) }
    var key by rememberSaveable(trip.resetKey) { mutableStateOf(trip.resetKey) }
    var listening by remember { mutableStateOf(false) }
    val valid = viewModel.validCorrection(factor)
    if (confirm) {
        TripResetDialog(trip, viewModel::resetTrip) { confirm = false }
        return
    }
    Dialog(
        onDismissRequest = { open = false },
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        val focus = remember { FocusRequester() }
        LaunchedEffect(listening) { if (listening) focus.requestFocus() }
        val typing = WindowInsets.ime.getBottom(LocalDensity.current) > 0
        Surface(
            shape = MaterialTheme.shapes.extraLarge,
            modifier = Modifier.imePadding().systemBarsPadding().padding(4.dp).widthIn(max = 480.dp).fillMaxWidth()
                .onPreviewKeyEvent {
                    val event = it.nativeKeyEvent
                    val code = event.keyCode
                    if (!listening || code == KeyEvent.KEYCODE_UNKNOWN || KeyEvent.isModifierKey(code) ||
                        event.isSystem && code != KeyEvent.KEYCODE_VOLUME_UP && code != KeyEvent.KEYCODE_VOLUME_DOWN &&
                        code !in KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE..KeyEvent.KEYCODE_MEDIA_FAST_FORWARD
                    ) return@onPreviewKeyEvent false
                    if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) {
                        key = code
                        listening = false
                    }
                    true
                }.focusRequester(focus).focusable(),
        ) {
            Column(Modifier.padding(horizontal = 20.dp, vertical = if (typing) 0.dp else 12.dp)) {
                Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(R.string.trip_title), style = MaterialTheme.typography.headlineSmall)
                    val catalog = viewModel.presentationCatalog
                    for ((source, presentation) in catalog.tripGauges) {
                        val value = trip.value(source.gauge)
                        val text = if (value == null) "—" else
                            catalog.formatValue(source.gauge, value) + " " + stringResource(presentation.units)
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(stringResource(presentation.title), Modifier.weight(1f))
                            Text(text, style = MaterialTheme.typography.titleMedium)
                        }
                    }
                    val hint = when {
                        trip.storageError -> R.string.trip_failed
                        trip.odometer == null -> R.string.trip_waiting
                        trip.needsReset -> R.string.trip_start
                        else -> null
                    }
                    if (hint != null) Text(stringResource(hint), style = MaterialTheme.typography.bodySmall)
                    OutlinedButton(onClick = { confirm = true }, enabled = trip.odometer != null) {
                        Text(stringResource(R.string.trip_reset))
                    }
                    HorizontalDivider()
                    OutlinedTextField(
                        value = factor, onValueChange = { factor = it }, singleLine = true,
                        modifier = Modifier.fillMaxWidth(), isError = !valid,
                        label = { Text(stringResource(R.string.trip_factor)) },
                        supportingText = { Text(stringResource(R.string.trip_hint)) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Done),
                    )
                    TextButton(onClick = { listening = !listening }) {
                        Text(stringResource(if (listening) R.string.trip_listen else R.string.trip_assign))
                    }
                    key?.let {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(KeyEvent.keyCodeToString(it).removePrefix("KEYCODE_"), Modifier.weight(1f))
                            TextButton(onClick = { key = null; listening = false }) { Text(stringResource(R.string.trip_clear)) }
                        }
                    }
                    Text(stringResource(R.string.trip_hold), style = MaterialTheme.typography.bodySmall)
                }
                if (!typing) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = { open = false }) { Text(stringResource(android.R.string.cancel)) }
                    Button(enabled = valid && !trip.storageError && !listening, onClick = {
                        viewModel.configureTrip(factor, key)
                        open = false
                    }) { Text(stringResource(R.string.save)) }
                }
            }
        }
    }
}
