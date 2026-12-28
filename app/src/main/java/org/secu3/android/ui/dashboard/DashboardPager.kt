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

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import java.io.IOException
import kotlin.math.abs
import kotlin.math.sign
import kotlinx.coroutines.delay
import org.secu3.android.R
import org.secu3.android.domain.dashboard.DashboardDeck

private class DashboardSwipe(val deck: DashboardDeck, val width: Float, val dp: Float) {
    var translation by mutableFloatStateOf(0f)
    var target by mutableStateOf<String?>(null)
    var armed by mutableStateOf(false)
    var settling by mutableStateOf(false)
    var failed by mutableStateOf(false)
    var dragging by mutableStateOf(false)
    private var vibrated = false
    private val threshold = maxOf(width * deck.pages.thresholdPercent / 100f, 64 * dp)

    fun move(first: Offset, second: Offset, vibrate: () -> Unit): Boolean {
        val dx = (first.x + second.x) / 2f
        val distance = abs(dx)
        if (!dragging && maxOf(first.getDistance(), second.getDistance()) < 32 * dp) return true
        if (abs(first.y) * 2 > maxOf(abs(first.x), 16 * dp) ||
            abs(second.y) * 2 > maxOf(abs(second.x), 16 * dp) || first.x * second.x < 0f) return false
        if (!dragging && distance < 32 * dp) return true
        if (!dragging) failed = false
        dragging = true
        val neighbor = deck.pages.neighbor(deck.activeId, dx < 0)
        if (target != neighbor || translation.sign != dx.sign) armed = false
        target = neighbor
        val limit = if (armed) threshold - width * .05f else threshold
        armed = neighbor != null && distance >= limit && minOf(abs(first.x), abs(second.x)) >= threshold * .7f
        if (armed && !vibrated && deck.pages.hapticFeedback) {
            vibrated = true
            vibrate()
        }
        translation = if (neighbor == null) (dx * .16f).coerceIn(-24 * dp, 24 * dp)
            else dx.sign * (distance * .65f + (distance - threshold).coerceAtLeast(0f) * .35f).coerceAtMost(width)
        return true
    }

    fun release(valid: Boolean) {
        if (!dragging) return
        if (!valid) armed = false
        settling = true
    }

    suspend fun settle(select: suspend (String, String) -> Unit) {
        val destination = target
        if (armed && destination != null) {
            animate(translation, width * translation.sign, animationSpec = tween(250, easing = FastOutSlowInEasing)) { x, _ ->
                translation = x
            }
            try {
                select(deck.activeId, destination)
                // Keep the destination in place until the catalog publishes the committed ID.
                return
            } catch (_: IOException) {
                failed = true
                armed = false
            }
        }
        animate(translation, 0f, animationSpec = tween(180)) { x, _ -> translation = x }
        target = null
        dragging = false
        vibrated = false
        settling = false
    }
}

@Composable
internal fun DashboardPager(
    deck: DashboardDeck,
    enabled: Boolean,
    onSelect: suspend (String, String) -> Unit,
    content: @Composable (String) -> Unit,
) {
    val lifecycle by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    val pages = deck.pages
    if (!enabled || !pages.available || lifecycle != Lifecycle.State.RESUMED) {
        content(deck.activeId)
        return
    }
    val haptics = LocalHapticFeedback.current
    val system = WindowInsets.systemGestures
    val layoutDirection = LocalLayoutDirection.current
    BoxWithConstraints(Modifier.fillMaxSize().clipToBounds()) {
        val width = constraints.maxWidth
        val height = constraints.maxHeight
        val density = LocalDensity.current
        val swipe = remember(deck, width, height, density) { DashboardSwipe(deck, width.toFloat(), density.density) }
        var show by remember { mutableStateOf(false) }
        LaunchedEffect(swipe, swipe.settling) {
            if (swipe.settling) swipe.settle(onSelect)
        }
        LaunchedEffect(swipe, swipe.dragging) {
            if (swipe.dragging) show = true
            else if (show) {
                delay(2000)
                show = false
                swipe.failed = false
            }
        }
        Box(Modifier.fillMaxSize().testTag("dashboard-pager").pointerInput(swipe) {
            awaitEachGesture {
                val down = awaitFirstDown()
                if (swipe.settling) return@awaitEachGesture
                val left = system.getLeft(this, layoutDirection)
                val right = width - system.getRight(this, layoutDirection)
                val top = system.getTop(this)
                val bottom = height - system.getBottom(this)
                fun allowed(p: Offset) = p.x >= left && p.x < right && p.y >= top && p.y < bottom
                if (!allowed(down.position)) return@awaitEachGesture
                var start = down.position
                var other = if (pages.twoFingers) null else down
                var valid = false
                try {
                    while (true) {
                        val changes = awaitPointerEvent().changes
                        if (changes.size > (if (pages.twoFingers) 2 else 1) || changes.any { it.isConsumed }) break
                        val one = changes.firstOrNull { it.id == down.id } ?: break
                        if (other == null) {
                            if (!one.pressed || one.uptimeMillis - down.uptimeMillis > 300 ||
                                (one.position - down.position).getDistance() >= 32.dp.toPx()) break
                            val two = changes.firstOrNull { it.id != down.id } ?: continue
                            if (!two.pressed || !allowed(two.position)) break
                            start = one.position
                            other = two
                        }
                        val two = changes.firstOrNull { it.id == other.id } ?: break
                        val a = one.position - start
                        val b = two.position - other.position
                        // Relative displacement detects both pinching and rotation, independent of translation.
                        if ((a - b).getDistance() > maxOf(24.dp.toPx(), (other.position - start).getDistance() * .35f)) break
                        if (!swipe.move(a, b) { haptics.performHapticFeedback(HapticFeedbackType.LongPress) }) break
                        if (swipe.dragging) changes.forEach { it.consume() }
                        if (!one.pressed || !two.pressed) {
                            valid = true
                            break
                        }
                    }
                } finally {
                    swipe.release(valid)
                }
            }
        }) {
            val neighbor = swipe.target
            for (id in listOfNotNull(deck.activeId, neighbor)) key(id) {
                Box(Modifier.fillMaxSize().graphicsLayer {
                    val x = swipe.translation
                    translationX = if (id == deck.activeId) x else x - x.sign * width
                    clip = true
                }) { content(id) }
            }
        }
        if ((show && pages.showIndicator) || swipe.failed) {
            val id = if (swipe.armed) swipe.target ?: deck.activeId else deck.activeId
            val index = pages.designIds.indexOf(id)
            Surface(
                Modifier.align(Alignment.BottomCenter).windowInsetsPadding(WindowInsets.safeDrawing)
                    .padding(16.dp).widthIn(max = 320.dp).testTag("dashboard-page-indicator"),
                shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = .94f),
            ) {
                Column(Modifier.padding(horizontal = 20.dp, vertical = 10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(if (swipe.failed) stringResource(R.string.preferences_storage_error)
                        else deck.names[id] ?: stringResource(R.string.dashboard_default_design),
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (index >= 0 && !swipe.failed) {
                        if (pages.designIds.size > 7) Text("${index + 1} / ${pages.designIds.size}")
                        else Row(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                            repeat(pages.designIds.size) {
                                Box(Modifier.size(8.dp).background(if (it == index) MaterialTheme.colorScheme.primary
                                    else MaterialTheme.colorScheme.outlineVariant, CircleShape))
                            }
                        }
                    }
                }
            }
        }
    }
}
