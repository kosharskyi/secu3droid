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
package org.secu3.android.ui.appupdate

import android.os.SystemClock
import androidx.compose.animation.*
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalAccessibilityManager
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import org.secu3.android.R

@Composable
internal fun AppUpdateBanner(
    tag: String,
    visible: Boolean,
    onShown: (String) -> Unit,
    onDismiss: () -> Unit,
    onOpen: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var started by rememberSaveable(tag) { mutableLongStateOf(0L) }
    val transition = remember(tag) { MutableTransitionState(visible && started != 0L) }
    transition.targetState = visible
    val accessibility = LocalAccessibilityManager.current
    val dismiss by rememberUpdatedState(onDismiss)
    LaunchedEffect(tag, visible, transition.currentState) {
        if (!visible || !transition.currentState) return@LaunchedEffect
        if (started == 0L) {
            started = SystemClock.elapsedRealtime()
        }
        onShown(tag)
        val timeout = accessibility?.calculateRecommendedTimeoutMillis(
            10_000L, containsIcons = true, containsText = true, containsControls = true,
        ) ?: 10_000L
        delay(timeout - (SystemClock.elapsedRealtime() - started))
        dismiss()
    }
    AnimatedVisibility(
        visibleState = transition,
        modifier = modifier.padding(horizontal = 12.dp, vertical = 8.dp).widthIn(max = 480.dp),
        enter = slideInVertically(tween(300)) { -it } + fadeIn(tween(300)),
        exit = slideOutVertically(tween(200)) { -it } + fadeOut(tween(200)),
    ) {
        var offset by remember { mutableFloatStateOf(0f) }
        val threshold = with(LocalDensity.current) { 40.dp.toPx() }
        val colors = MaterialTheme.colorScheme
        Surface(
            onClick = onOpen,
            modifier = Modifier.fillMaxWidth().testTag("update-banner")
                .semantics { liveRegion = LiveRegionMode.Polite }
                .graphicsLayer { translationY = offset }
                .draggable(
                    state = rememberDraggableState { offset = (offset + it).coerceAtMost(0f) },
                    orientation = Orientation.Vertical,
                    onDragStopped = { if (offset <= -threshold) dismiss() else offset = 0f },
                ),
            color = colors.surfaceContainerHigh,
            shape = RoundedCornerShape(20.dp),
            shadowElevation = 6.dp,
        ) {
            Row(Modifier.padding(start = 16.dp, top = 8.dp, end = 8.dp, bottom = 4.dp)) {
                Surface(Modifier.padding(top = 8.dp), shape = RoundedCornerShape(12.dp), color = colors.primaryContainer) {
                    Icon(painterResource(R.drawable.ic_download), null, Modifier.padding(10.dp).size(24.dp), tint = colors.primary)
                }
                Column(Modifier.weight(1f).padding(start = 12.dp, top = 6.dp)) {
                    Text(stringResource(R.string.new_version_available), style = MaterialTheme.typography.titleMedium)
                    Text("Secu3droid $tag", style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    TextButton(onOpen, Modifier.align(Alignment.End).testTag("update-details")) {
                        Text(stringResource(R.string.app_update_details))
                        Icon(painterResource(R.drawable.ic_arrow_forward), null, Modifier.padding(start = 6.dp).size(16.dp))
                    }
                }
                IconButton(onDismiss, Modifier.testTag("update-dismiss")) {
                    Icon(painterResource(R.drawable.ic_close), stringResource(R.string.close))
                }
            }
        }
    }
}
