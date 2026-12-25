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

import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import kotlinx.coroutines.flow.first
import org.secu3.android.R
import org.secu3.android.domain.dashboard.DashboardBounds
import org.secu3.android.domain.dashboard.DashboardCondition
import org.secu3.android.domain.dashboard.DashboardElement
import org.secu3.android.domain.dashboard.DashboardKind
import org.secu3.android.domain.dashboard.DashboardLayout
import org.secu3.android.ui.sensors.models.SensorPresentationCatalog

@Composable
internal fun BoxScope.DashboardLayersPanel(
    layout: DashboardLayout,
    selection: Set<String>,
    bounds: DashboardBounds?,
    preview: DashboardCondition,
    catalog: SensorPresentationCatalog,
    multi: Boolean,
    onSelect: (String?, Boolean) -> Unit,
    onStartMulti: () -> Unit,
    onClear: () -> Unit,
    onClose: () -> Unit,
    onEdit: (String) -> Unit,
    onMove: (String, String) -> Unit,
    onArrange: () -> Unit,
    onGroup: () -> Unit,
    onUngroup: () -> Unit,
    onDuplicate: () -> Unit,
    onDelete: () -> Unit,
) {
    var left by rememberSaveable { mutableStateOf(bounds != null && bounds.x + bounds.width / 2 > .5f) }
    var expanded by rememberSaveable { mutableStateOf(listOf<String>()) }
    val selected = layout.elements.filter { it.id in selection }
    val children = remember(layout) {
        val byParent = layout.elements.groupBy { it.parentId }
        val packed = layout.elements.filter { it.packVisibleChildren == true }.map { it.id }.toSet()
        byParent.mapValues { (parent, items) -> if (parent in packed) items else items.asReversed() }
    }
    LaunchedEffect(selection) {
        expanded = (expanded + selected.mapNotNull { it.parentId }).distinct()
    }
    val rows = remember(children, expanded) {
        children[null].orEmpty().flatMap { root ->
            if (root.id in expanded) listOf(root) + children[root.id].orEmpty() else listOf(root)
        }
    }
    BoxWithConstraints(
        Modifier.align(if (left) AbsoluteAlignment.TopLeft else AbsoluteAlignment.TopRight)
            .windowInsetsPadding(WindowInsets.displayCutout).padding(8.dp),
    ) {
        val width = (maxWidth * .45f).coerceIn(264.dp, 392.dp).coerceAtMost(maxWidth)
        val compact = width < 340.dp
        Surface(
            modifier = Modifier.width(width).fillMaxHeight().testTag("dashboard-layers"),
            shape = MaterialTheme.shapes.large,
            shadowElevation = 6.dp,
        ) {
            Column {
                Row(Modifier.fillMaxWidth().padding(start = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        if (multi && compact && selected.isNotEmpty()) selection.size.toString()
                        else if (multi) stringResource(R.string.dashboard_layers_selected, selection.size)
                        else stringResource(R.string.dashboard_editor_layers),
                        Modifier.weight(1f), style = MaterialTheme.typography.titleMedium,
                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                    if (selected.isNotEmpty()) {
                        IconButton(
                            onClick = onArrange, enabled = layout.canArrange(selection),
                            modifier = Modifier.testTag("dashboard-layers-arrange"),
                        ) {
                            Icon(painterResource(R.drawable.ic_arrange), stringResource(R.string.dashboard_arrange))
                        }
                    }
                    IconButton(
                        onClick = if (multi) onClear else onStartMulti, enabled = rows.isNotEmpty(),
                        modifier = Modifier.testTag("dashboard-layers-select"),
                    ) {
                        if (multi) Icon(painterResource(R.drawable.ic_deselect), stringResource(R.string.dashboard_layers_clear))
                        else Icon(painterResource(R.drawable.ic_checklist), stringResource(R.string.dashboard_layers_select))
                    }
                    IconButton(onClick = { left = !left }, modifier = Modifier.testTag("dashboard-layers-side")) {
                        Icon(painterResource(R.drawable.ic_swap_horiz), stringResource(R.string.dashboard_layers_side))
                    }
                    IconButton(onClick = onClose, modifier = Modifier.testTag("dashboard-layers-close")) {
                        Icon(painterResource(R.drawable.ic_close), stringResource(R.string.close))
                    }
                }
                HorizontalDivider()
                Box(Modifier.weight(1f)) {
                    if (rows.isEmpty()) {
                        Text(stringResource(R.string.dashboard_layers_empty), Modifier.padding(16.dp),
                            style = MaterialTheme.typography.bodyMedium)
                    } else {
                        LayerList(
                            rows, children, expanded, selection, preview, catalog, multi, compact,
                            onExpand = { id -> expanded = if (id in expanded) expanded - id else expanded + id },
                            onSelect = onSelect, onStartMulti = onStartMulti, onEdit = onEdit, onMove = onMove,
                        )
                    }
                }
                if (multi || selected.isNotEmpty()) {
                    HorizontalDivider()
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 4.dp),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (!multi) {
                            val item = selected.single()
                            val siblings = children.getValue(item.parentId)
                            val index = siblings.indexOf(item)
                            IconButton(
                                onClick = { onMove(item.id, siblings[index - 1].id) }, enabled = index > 0,
                                modifier = Modifier.testTag("dashboard-layer-earlier"),
                            ) { Icon(painterResource(R.drawable.ic_arrow_upward), stringResource(R.string.dashboard_layers_up)) }
                            IconButton(
                                onClick = { onMove(item.id, siblings[index + 1].id) }, enabled = index < siblings.lastIndex,
                                modifier = Modifier.testTag("dashboard-layer-later"),
                            ) { Icon(painterResource(R.drawable.ic_arrow_downward), stringResource(R.string.dashboard_layers_down)) }
                            if (compact) {
                                IconButton(onClick = { onEdit(item.id) },
                                    modifier = Modifier.testTag("dashboard-layer-edit-${item.id}")) {
                                    Icon(painterResource(R.drawable.ic_tune), stringResource(R.string.dashboard_editor_edit))
                                }
                            }
                        } else if (selected.any { it.kind == DashboardKind.Group }) {
                            TextButton(onClick = onUngroup, modifier = Modifier.weight(1f).testTag("dashboard-layers-ungroup")) {
                                Icon(painterResource(R.drawable.ic_ungroup), null, Modifier.size(18.dp))
                                Spacer(Modifier.width(4.dp))
                                Text(stringResource(R.string.dashboard_editor_ungroup))
                            }
                        } else {
                            TextButton(
                                onClick = onGroup,
                                enabled = selected.size > 1 && selected.all { it.parentId == null },
                                modifier = Modifier.weight(1f).testTag("dashboard-layers-group"),
                            ) {
                                Icon(painterResource(R.drawable.ic_group), null, Modifier.size(18.dp))
                                Spacer(Modifier.width(4.dp))
                                Text(stringResource(R.string.dashboard_editor_group))
                            }
                        }
                        IconButton(onClick = onDuplicate, enabled = selected.isNotEmpty(),
                            modifier = Modifier.testTag("dashboard-layers-duplicate")) {
                            Icon(painterResource(R.drawable.ic_copy), stringResource(R.string.dashboard_editor_duplicate))
                        }
                        IconButton(onClick = onDelete, enabled = selected.isNotEmpty(),
                            modifier = Modifier.testTag("dashboard-layers-delete")) {
                            Icon(painterResource(R.drawable.ic_delete), stringResource(R.string.delete), tint = MaterialTheme.colorScheme.error)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LayerList(
    rows: List<DashboardElement>,
    children: Map<String?, List<DashboardElement>>,
    expanded: List<String>,
    selection: Set<String>,
    preview: DashboardCondition,
    catalog: SensorPresentationCatalog,
    multi: Boolean,
    compact: Boolean,
    onExpand: (String) -> Unit,
    onSelect: (String?, Boolean) -> Unit,
    onStartMulti: () -> Unit,
    onEdit: (String) -> Unit,
    onMove: (String, String) -> Unit,
) {
    val scroll = rememberScrollState()
    val height = 56.dp
    val px = with(LocalDensity.current) { height.roundToPx() }
    val selectedIndex = rows.indexOfFirst { it.id == selection.singleOrNull() }
    LaunchedEffect(selectedIndex, selection, px) {
        if (selectedIndex < 0) return@LaunchedEffect
        val viewport = snapshotFlow { scroll.viewportSize }.first { it > 0 }
        val top = selectedIndex * px
        if (top < scroll.value) scroll.scrollTo(top)
        else if (top + px > scroll.value + viewport) scroll.scrollTo(top + px - viewport)
    }

    var dragged by remember(rows, multi, px) { mutableStateOf<DashboardElement?>(null) }
    var pointerY by remember { mutableFloatStateOf(0f) }
    fun destination(source: DashboardElement): DashboardElement {
        val index = ((pointerY + scroll.value) / px).toInt().coerceIn(rows.indices)
        val hovered = rows[index]
        if (source.parentId == hovered.parentId) return hovered
        if (source.parentId == null) return rows.first { it.id == hovered.parentId }
        val siblings = children.getValue(source.parentId)
        return if (index < rows.indexOf(source)) siblings.first() else siblings.last()
    }
    LaunchedEffect(dragged) {
        val source = dragged ?: return@LaunchedEffect
        val siblings = children.getValue(source.parentId)
        val first = rows.indexOf(siblings.first()) * px
        val end = (rows.indexOf(siblings.last()) + 1) * px
        while (true) {
            withFrameNanos { }
            val edge = minOf(px * .6f, scroll.viewportSize / 4f)
            val distance = when {
                pointerY < edge -> (pointerY - edge).coerceAtLeast(-edge)
                pointerY > scroll.viewportSize - edge -> (pointerY - scroll.viewportSize + edge).coerceAtMost(edge)
                else -> 0f
            }
            if (distance < 0 && scroll.value > first || distance > 0 && scroll.value + scroll.viewportSize < end) {
                scroll.scrollBy(distance * .24f)
            }
        }
    }

    val target = dragged?.let { destination(it) }
    val before = rows.indexOf(target) < rows.indexOf(dragged)
    val marker = if (!before && target != null && target.id in expanded) {
        children[target.id]?.lastOrNull() ?: target
    } else target
    val colors = MaterialTheme.colorScheme
    val hiddenParents = remember(children, preview) {
        children[null].orEmpty().filterNot { it.isVisible(preview) }.mapTo(mutableSetOf()) { it.id }
    }
    Column(Modifier.fillMaxSize().verticalScroll(scroll).testTag("dashboard-layer-list")) {
        rows.forEachIndexed { index, element ->
            key(element.id) {
                val chosen = element.id in selection
                val moving = dragged == element
                val group = element.kind == DashboardKind.Group
                val parts = children[element.id].orEmpty()
                val visible = element.isVisible(preview) && element.parentId !in hiddenParents
                val tint = when {
                    chosen -> colors.primary
                    !visible -> colors.outline
                    else -> colors.onSurfaceVariant
                }
                val siblings = children.getValue(element.parentId)
                val background = when {
                    moving -> colors.primaryContainer
                    chosen -> colors.secondaryContainer
                    else -> colors.surface
                }
                Box(
                    Modifier.fillMaxWidth().height(height).zIndex(if (moving) 1f else 0f)
                        .graphicsLayer {
                            translationY = if (moving) pointerY + scroll.value - (index + .5f) * px else 0f
                        }.padding(horizontal = 6.dp, vertical = 2.dp)
                        .clip(MaterialTheme.shapes.medium).background(background),
                ) {
                    Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
                        if (element.parentId != null) {
                            Box(Modifier.padding(start = 16.dp, end = 3.dp).width(1.dp).fillMaxHeight()
                                .background(colors.outlineVariant))
                        }
                        if (group && parts.isNotEmpty()) {
                            val open = element.id in expanded
                            IconButton(onClick = { onExpand(element.id) },
                                modifier = Modifier.testTag("dashboard-layer-expand-${element.id}")) {
                                Icon(
                                    painterResource(if (open) R.drawable.ic_expand_more else R.drawable.ic_chevron_forward),
                                    stringResource(if (open) R.string.dashboard_layers_collapse else R.string.dashboard_layers_expand),
                                )
                            }
                        }
                        Row(
                            Modifier.weight(1f).fillMaxHeight().testTag("dashboard-layer-${element.id}")
                                .semantics { selected = chosen }
                                .combinedClickable(
                                    onClick = { onSelect(element.id, multi) },
                                    onLongClick = {
                                        if (!multi) onStartMulti()
                                        onSelect(element.id, multi)
                                    },
                                ),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            if (multi) {
                                Checkbox(checked = chosen, onCheckedChange = null, modifier = Modifier.padding(horizontal = 10.dp))
                            } else if (element.kind == DashboardKind.Icon && element.customIcon == null) {
                                Box(Modifier.padding(horizontal = 10.dp).size(22.dp).clearAndSetSemantics {}) {
                                    DashboardIconImage(element, tint, Alignment.Center)
                                }
                            } else if (!group || parts.isEmpty()) {
                                Icon(painterResource(layerIcon(element.kind)), null, Modifier.padding(horizontal = 10.dp).size(22.dp), tint = tint)
                            }
                            Text(
                                layerLabel(element, parts, catalog), Modifier.weight(1f), color = tint,
                                style = if (group) MaterialTheme.typography.titleSmall else MaterialTheme.typography.bodyMedium,
                                maxLines = 2, overflow = TextOverflow.Ellipsis,
                            )
                            if (parts.isNotEmpty()) {
                                Text(
                                    parts.size.toString(),
                                    Modifier.padding(horizontal = 4.dp).background(colors.surfaceContainerHighest, MaterialTheme.shapes.small)
                                        .padding(horizontal = 7.dp, vertical = 2.dp),
                                    style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant,
                                )
                            }
                            if (!visible) {
                                Icon(painterResource(R.drawable.ic_visibility_off), stringResource(R.string.dashboard_editor_hidden),
                                    Modifier.padding(horizontal = 4.dp).size(18.dp).testTag("dashboard-layer-hidden-${element.id}"),
                                    tint = colors.outline)
                            }
                        }
                        if (!multi && !compact) {
                            IconButton(onClick = { onEdit(element.id) },
                                modifier = Modifier.testTag("dashboard-layer-edit-${element.id}")) {
                                Icon(painterResource(R.drawable.ic_tune), stringResource(R.string.dashboard_editor_edit), tint = tint)
                            }
                        }
                        if (!multi && siblings.size > 1) {
                            Box(
                                Modifier.size(48.dp).testTag("dashboard-layer-drag-${element.id}")
                                    .pointerInput(rows, px) {
                                        detectVerticalDragGestures(
                                            onDragStart = {
                                                pointerY = (index + .5f) * px - scroll.value
                                                dragged = element
                                            },
                                            onDragEnd = {
                                                val drop = destination(element)
                                                dragged = null
                                                if (drop != element) onMove(element.id, drop.id)
                                            },
                                            onDragCancel = { dragged = null },
                                        ) { change, amount ->
                                            change.consume()
                                            pointerY += amount
                                        }
                                    },
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(painterResource(R.drawable.ic_drag_handle), stringResource(R.string.dashboard_layers_drag), tint = colors.outline)
                            }
                        }
                    }
                    if (target != dragged && marker == element) {
                        HorizontalDivider(
                            Modifier.align(if (before) Alignment.TopCenter else Alignment.BottomCenter),
                            thickness = 3.dp, color = colors.primary,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun layerLabel(
    element: DashboardElement,
    parts: List<DashboardElement>,
    catalog: SensorPresentationCatalog,
): String {
    if (parts.isEmpty()) return elementLabel(element, catalog)
    val gauge = parts.mapNotNull { it.source }.distinct().singleOrNull()
    return when {
        element.text.isNotBlank() -> element.text
        gauge != null -> stringResource(catalog.gauge(gauge).title)
        parts.all { it.hasCondition } -> stringResource(R.string.dashboard_catalog_warnings)
        else -> stringResource(R.string.dashboard_editor_group_name)
    }
}

@Composable
@DrawableRes
private fun layerIcon(kind: DashboardKind): Int = when (kind) {
    DashboardKind.Group -> R.drawable.ic_folder
    DashboardKind.Dial -> R.drawable.ic_gauge
    DashboardKind.Bar -> R.drawable.ic_linear_scale
    DashboardKind.Graph -> R.drawable.ic_chart
    DashboardKind.Value -> R.drawable.ic_numbers
    DashboardKind.Text -> R.drawable.ic_text
    DashboardKind.Caption -> R.drawable.ic_title
    DashboardKind.Unit -> R.drawable.ic_ruler
    DashboardKind.Indicator -> R.drawable.ic_indicator
    DashboardKind.Icon -> R.drawable.ic_image
}
