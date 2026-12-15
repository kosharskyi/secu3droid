package org.secu3.android.ui.dashboard

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AlignHorizontalCenter
import androidx.compose.material.icons.filled.AlignHorizontalLeft
import androidx.compose.material.icons.filled.AlignHorizontalRight
import androidx.compose.material.icons.filled.AlignVerticalBottom
import androidx.compose.material.icons.filled.AlignVerticalCenter
import androidx.compose.material.icons.filled.AlignVerticalTop
import androidx.compose.material.icons.filled.AspectRatio
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Height
import androidx.compose.material.icons.filled.HorizontalDistribute
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.VerticalDistribute
import androidx.compose.material.icons.filled.WidthNormal
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PlainTooltip
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TooltipAnchorPosition
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.rememberTooltipState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.secu3.android.R
import org.secu3.android.domain.dashboard.DashboardArrangement
import org.secu3.android.domain.dashboard.DashboardBounds

@Composable
internal fun BoxScope.DashboardArrangePanel(
    bounds: DashboardBounds?,
    count: Int,
    inGroup: Boolean,
    available: Set<DashboardArrangement>,
    pending: DashboardArrangement?,
    onPreview: (DashboardArrangement?) -> Unit,
    onApply: () -> Unit,
    onClose: () -> Unit,
) {
    var left by rememberSaveable { mutableStateOf(bounds != null && bounds.x + bounds.width / 2 > .5f) }
    BoxWithConstraints(
        Modifier.align(if (left) AbsoluteAlignment.CenterLeft else AbsoluteAlignment.CenterRight)
            .windowInsetsPadding(WindowInsets.displayCutout).padding(horizontal = 8.dp, vertical = 4.dp),
    ) {
        val expanded = maxWidth >= 760.dp && maxHeight >= 440.dp
        val colors = MaterialTheme.colorScheme
        val type = MaterialTheme.typography
        Surface(
            modifier = Modifier.width(if (expanded) 368.dp else 232.dp).testTag("dashboard-arrange"),
            shape = MaterialTheme.shapes.large, shadowElevation = 6.dp,
        ) {
            Column {
                Row(Modifier.fillMaxWidth().padding(start = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        stringResource(R.string.dashboard_arrange), Modifier.weight(1f),
                        style = if (expanded) type.titleMedium else type.titleSmall,
                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                    IconButton(onClick = { left = !left }, modifier = Modifier.testTag("dashboard-arrange-side")) {
                        Icon(Icons.Filled.SwapHoriz, stringResource(R.string.dashboard_arrange_side))
                    }
                    IconButton(onClick = onClose, modifier = Modifier.testTag("dashboard-arrange-close")) {
                        Icon(Icons.Filled.Close, stringResource(R.string.close))
                    }
                }
                HorizontalDivider()
                Column(
                    Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()).padding(horizontal = 8.dp),
                ) {
                    @Composable
                    fun heading(title: Int) {
                        if (expanded) Text(
                            stringResource(title), Modifier.padding(start = 8.dp, top = 12.dp, bottom = 4.dp),
                            style = type.labelLarge, color = colors.primary,
                        )
                    }
                    @Composable
                    fun tools(vararg actions: DashboardArrangement) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            for (action in actions) {
                                Box(Modifier.weight(1f)) {
                                    ArrangementButton(action, expanded, pending == action, action in available) {
                                        onPreview(if (action == pending) null else action)
                                    }
                                }
                            }
                        }
                    }
                    heading(when {
                        count > 1 -> R.string.dashboard_arrange_selection
                        inGroup -> R.string.dashboard_arrange_group
                        else -> R.string.dashboard_arrange_canvas
                    })
                    tools(DashboardArrangement.Left, DashboardArrangement.CenterX, DashboardArrangement.Right)
                    tools(DashboardArrangement.Top, DashboardArrangement.CenterY, DashboardArrangement.Bottom)
                    if (count > 1) {
                        HorizontalDivider()
                        heading(R.string.dashboard_arrange_size)
                        tools(DashboardArrangement.MatchWidth, DashboardArrangement.MatchHeight, DashboardArrangement.MatchSize)
                    }
                    if (count > 2) {
                        HorizontalDivider()
                        heading(R.string.dashboard_arrange_spacing)
                        tools(DashboardArrangement.SpaceX, DashboardArrangement.SpaceY)
                    }
                }
                HorizontalDivider()
                Row(
                    Modifier.fillMaxWidth().padding(start = 14.dp, end = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        when {
                            pending == null -> stringResource(R.string.dashboard_layers_selected, count)
                            expanded -> stringResource(R.string.dashboard_arrange_preview)
                            else -> arrangementLabel(pending)
                        },
                        Modifier.weight(1f).padding(end = 4.dp), color = colors.primary, style = type.labelMedium,
                    )
                    Button(onClick = onApply, enabled = pending in available, modifier = Modifier.testTag("dashboard-arrange-apply")) {
                        Text(stringResource(R.string.apply))
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ArrangementButton(
    action: DashboardArrangement,
    expanded: Boolean,
    chosen: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val icon = when (action) {
        DashboardArrangement.Left -> Icons.Filled.AlignHorizontalLeft
        DashboardArrangement.CenterX -> Icons.Filled.AlignHorizontalCenter
        DashboardArrangement.Right -> Icons.Filled.AlignHorizontalRight
        DashboardArrangement.Top -> Icons.Filled.AlignVerticalTop
        DashboardArrangement.CenterY -> Icons.Filled.AlignVerticalCenter
        DashboardArrangement.Bottom -> Icons.Filled.AlignVerticalBottom
        DashboardArrangement.MatchWidth -> Icons.Filled.WidthNormal
        DashboardArrangement.MatchHeight -> Icons.Filled.Height
        DashboardArrangement.MatchSize -> Icons.Filled.AspectRatio
        DashboardArrangement.SpaceX -> Icons.Filled.HorizontalDistribute
        DashboardArrangement.SpaceY -> Icons.Filled.VerticalDistribute
    }
    val label = arrangementLabel(action)
    TooltipBox(
        positionProvider = TooltipDefaults.rememberTooltipPositionProvider(TooltipAnchorPosition.Above),
        tooltip = { PlainTooltip { Text(label) } }, state = rememberTooltipState(),
    ) {
        Surface(
            selected = chosen, onClick = onClick,
            enabled = enabled, shape = MaterialTheme.shapes.medium,
            color = if (chosen) colors.primaryContainer else colors.surface,
            contentColor = when {
                !enabled -> colors.onSurface.copy(alpha = .38f)
                chosen -> colors.onPrimaryContainer
                else -> colors.onSurface
            },
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                .testTag("dashboard-arrange-${action.name}"),
        ) {
            Column(
                Modifier.padding(vertical = if (expanded) 8.dp else 0.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Icon(icon, if (expanded) null else label)
                if (expanded) Text(label, style = MaterialTheme.typography.labelMedium, textAlign = TextAlign.Center)
            }
        }
    }
}

@Composable
private fun arrangementLabel(action: DashboardArrangement): String = stringResource(when (action) {
    DashboardArrangement.Left -> R.string.dashboard_arrange_left
    DashboardArrangement.CenterX -> R.string.dashboard_arrange_center_x
    DashboardArrangement.Right -> R.string.dashboard_arrange_right
    DashboardArrangement.Top -> R.string.dashboard_arrange_top
    DashboardArrangement.CenterY -> R.string.dashboard_arrange_center_y
    DashboardArrangement.Bottom -> R.string.dashboard_arrange_bottom
    DashboardArrangement.MatchWidth -> R.string.dashboard_editor_width
    DashboardArrangement.MatchHeight -> R.string.dashboard_editor_height
    DashboardArrangement.MatchSize -> R.string.dashboard_arrange_both
    DashboardArrangement.SpaceX -> R.string.dashboard_arrange_space_x
    DashboardArrangement.SpaceY -> R.string.dashboard_arrange_space_y
})
