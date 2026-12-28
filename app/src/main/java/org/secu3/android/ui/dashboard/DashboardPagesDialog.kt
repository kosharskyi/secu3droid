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

import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.zIndex
import kotlin.math.roundToInt
import org.secu3.android.R
import org.secu3.android.domain.dashboard.DashboardDesignPreview
import org.secu3.android.domain.dashboard.DashboardPages

@Composable
internal fun DashboardPagesDialog(
    state: DashboardSettingsState,
    draft: DashboardPages,
    change: (DashboardPages) -> Unit,
    dismiss: () -> Unit,
    save: () -> Unit,
) {
    Dialog(onDismissRequest = dismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.padding(12.dp).widthIn(max = 920.dp).fillMaxWidth().testTag("pages-dialog"),
            shape = MaterialTheme.shapes.extraLarge) {
            Column(Modifier.padding(horizontal = 20.dp, vertical = 8.dp)) {
                Text(stringResource(R.string.dashboard_pages), Modifier.padding(vertical = 8.dp),
                    style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                BoxWithConstraints(Modifier.weight(1f, fill = false)) {
                    if (maxWidth / LocalDensity.current.fontScale >= 640.dp) {
                        Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                            Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
                                PageOptions(draft, change)
                            }
                            Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
                                PageOrder(state.gallery.orEmpty(), draft, change)
                            }
                        }
                    } else {
                        Column(Modifier.verticalScroll(rememberScrollState())) {
                            PageOptions(draft, change)
                            PageOrder(state.gallery.orEmpty(), draft, change)
                        }
                    }
                }
                if (state.saveFailed) Text(stringResource(R.string.preferences_storage_error), color = MaterialTheme.colorScheme.error)
                Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = dismiss, enabled = !state.saving) { Text(stringResource(android.R.string.cancel)) }
                    Button(onClick = save, enabled = !state.saving, modifier = Modifier.testTag("pages-save")) {
                        Text(stringResource(R.string.save))
                    }
                }
            }
        }
    }
}

@Composable
private fun PageOptions(draft: DashboardPages, change: (DashboardPages) -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).testTag("pages-enabled")
        .toggleable(draft.enabled, role = Role.Switch) { change(draft.copy(enabled = it)) },
        verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(R.string.dashboard_pages_enabled), Modifier.weight(1f))
        Switch(draft.enabled, onCheckedChange = null)
    }
    Choice(stringResource(R.string.dashboard_pages_gesture), listOf(false, true), draft.twoFingers, {
        stringResource(if (it) R.string.dashboard_pages_two else R.string.dashboard_pages_one)
    }) { change(draft.copy(twoFingers = it)) }
    Spacer(Modifier.height(8.dp))
    Choice(stringResource(R.string.dashboard_pages_threshold), listOf(20, 30, 40), draft.thresholdPercent, {
        stringResource(when (it) {
            20 -> R.string.dashboard_pages_light
            40 -> R.string.dashboard_pages_firm
            else -> R.string.dashboard_pages_normal
        })
    }) { change(draft.copy(thresholdPercent = it)) }
    BooleanField(stringResource(R.string.dashboard_pages_vibration), draft.hapticFeedback) { change(draft.copy(hapticFeedback = it)) }
    BooleanField(stringResource(R.string.dashboard_pages_indicator), draft.showIndicator) { change(draft.copy(showIndicator = it)) }
    BooleanField(stringResource(R.string.dashboard_pages_cyclic), draft.cyclic) { change(draft.copy(cyclic = it)) }
}

@Composable
private fun PageOrder(gallery: List<DashboardDesignPreview>, draft: DashboardPages, change: (DashboardPages) -> Unit) {
    val ids = draft.designIds
    val ordered = remember(gallery, ids) {
        val designs = gallery.associateBy { it.design.id }
        ids.mapNotNull(designs::get) + gallery.filter { it.design.id !in ids }
    }
    val height = 60.dp * LocalDensity.current.fontScale.coerceAtLeast(1f)
    val px = with(LocalDensity.current) { height.toPx() }
    val up = stringResource(R.string.dashboard_pages_up)
    val down = stringResource(R.string.dashboard_pages_down)
    var dragged by remember(ids) { mutableStateOf<String?>(null) }
    var shift by remember { mutableFloatStateOf(0f) }
    val currentChange by rememberUpdatedState(change)
    val currentDraft by rememberUpdatedState(draft)
    Text(stringResource(R.string.dashboard_pages_order), Modifier.padding(vertical = 12.dp),
        style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
    if (ids.size < 2) Text(stringResource(R.string.dashboard_pages_hint), style = MaterialTheme.typography.bodyMedium)
    ordered.forEachIndexed { index, item ->
        val id = item.design.id
        val selected = id in ids
        val moving = dragged == id
        val start = ids.indexOf(dragged)
        val destination = start + (shift / px).roundToInt()
        val slot = when {
            moving -> destination
            index > start && index <= destination -> index - 1
            index < start && index >= destination -> index + 1
            else -> index
        }
        fun move(to: Int): Boolean {
            if (index !in ids.indices || to !in ids.indices || index == to) return false
            val order = ids.toMutableList()
            order.add(to, order.removeAt(index))
            currentChange(currentDraft.copy(designIds = order))
            return true
        }
        key(id) {
            Box(Modifier.fillMaxWidth().height(height).zIndex(if (moving) 1f else 0f)) {
                Surface(Modifier.fillMaxSize().graphicsLayer { translationY = if (moving) shift else (slot - index) * px },
                    color = if (moving) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surface,
                    shape = MaterialTheme.shapes.medium) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (selected && ids.size > 1) {
                            Icon(painterResource(R.drawable.ic_drag_handle), stringResource(R.string.dashboard_layers_drag),
                                Modifier.size(48.dp).testTag("pages-drag-$id")
                                    .pointerInput(ids, px) {
                                        detectVerticalDragGestures(
                                            onDragStart = { shift = 0f; dragged = id },
                                            onDragCancel = { dragged = null; shift = 0f },
                                            onDragEnd = {
                                                move(index + (shift / px).roundToInt())
                                                dragged = null
                                                shift = 0f
                                            },
                                        ) { pointer, dy ->
                                            pointer.consume()
                                            shift = (shift + dy).coerceIn(-index * px, (ids.lastIndex - index) * px)
                                        }
                                    }.padding(12.dp))
                        } else Spacer(Modifier.width(48.dp))
                        Row(Modifier.weight(1f).fillMaxHeight().testTag("pages-item-$id")
                            .semantics {
                                customActions = buildList {
                                    if (selected && index > 0) add(CustomAccessibilityAction(up) { move(index - 1) })
                                    if (selected && index < ids.lastIndex) add(CustomAccessibilityAction(down) { move(index + 1) })
                                }
                            }.toggleable(selected, enabled = item.layout != null, role = Role.Checkbox) {
                                change(draft.copy(designIds = if (it) ids + id else ids - id))
                            }, verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(selected, onCheckedChange = null, enabled = item.layout != null)
                            Column(Modifier.padding(horizontal = 10.dp).weight(1f)) {
                                Text(dashboardDesignName(item.design), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                if (item.active || item.layout == null) Text(
                                    stringResource(if (item.layout == null) R.string.dashboard_editor_load_error else R.string.dashboard_active_design),
                                    style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis,
                                    color = if (item.layout == null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                                )
                            }
                            if (selected) Text((slot + 1).toString(), Modifier.padding(end = 8.dp))
                        }
                    }
                }
                if (dragged != null && !moving && index == destination) {
                    HorizontalDivider(Modifier.align(if (shift > 0) Alignment.BottomCenter else Alignment.TopCenter),
                        thickness = 3.dp, color = MaterialTheme.colorScheme.primary)
                }
            }
        }
    }
}
