package org.secu3.android.ui.dashboard

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.absolutePadding
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import org.secu3.android.R
import org.secu3.android.domain.dashboard.DashboardBounds

internal data class DashboardControlPosition(val right: Dp, val top: Dp) {
    val size: Dp get() = 40.dp

    fun bounds(width: Dp, height: Dp): DashboardBounds {
        val touchSize = 48.dp
        val touchPadding = (touchSize - size) / 2
        val w = (touchSize / width).coerceIn(0f, 1f)
        val h = (touchSize / height).coerceIn(0f, 1f)
        return DashboardBounds(
            ((width - size - right - touchPadding) / width).coerceIn(0f, 1f - w),
            ((top - touchPadding) / height).coerceIn(0f, 1f - h),
            w, h,
        )
    }
}

@Composable
internal fun dashboardControlPosition(): DashboardControlPosition {
    val density = LocalDensity.current
    val cutout = WindowInsets.displayCutout
    return with(density) {
        DashboardControlPosition(
            right = 12.dp + cutout.getRight(density, LayoutDirection.Ltr).toDp(),
            top = 12.dp + cutout.getTop(density).toDp(),
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun BoxScope.DashboardControls(
    onClick: () -> Unit,
    expanded: Boolean = false,
    @StringRes label: Int = R.string.dashboard_controls,
    actions: @Composable () -> Unit = {},
) {
    val position = dashboardControlPosition()
    BoxWithConstraints(Modifier.align(AbsoluteAlignment.TopRight)) {
        val actionHeight = (maxHeight - position.top - position.size - 12.dp).coerceAtLeast(0.dp)
        Column(
            Modifier.absolutePadding(top = position.top, right = position.right),
            horizontalAlignment = AbsoluteAlignment.Right,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            SmallFloatingActionButton(
                onClick = onClick,
                modifier = Modifier.size(position.size).testTag("dashboard-controls"),
            ) {
                Icon(Icons.Filled.Settings, stringResource(label), Modifier.size(20.dp))
            }
            if (expanded) {
                val actionList = Modifier.heightIn(max = actionHeight).verticalScroll(rememberScrollState())
                    .testTag("dashboard-control-actions")
                if (actionHeight < 210.dp) {
                    FlowRow(
                        modifier = actionList.widthIn(max = 360.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.End),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        maxItemsInEachRow = 2,
                    ) { actions() }
                } else {
                    Column(
                        actionList,
                        horizontalAlignment = AbsoluteAlignment.Right,
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) { actions() }
                }
            }
        }
    }
}

@Composable
internal fun DashboardControlAction(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        onClick = onClick,
        modifier = modifier.heightIn(min = 48.dp),
        enabled = enabled,
        shape = MaterialTheme.shapes.large,
        color = colors.secondaryContainer,
        contentColor = if (enabled) colors.onSecondaryContainer else colors.onSecondaryContainer.copy(alpha = .38f),
        shadowElevation = 2.dp,
    ) {
        Row(
            Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(20.dp))
            Text(label, style = MaterialTheme.typography.labelLarge)
        }
    }
}
