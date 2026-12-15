package org.secu3.android.ui.dashboard

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.absolutePadding
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PlainTooltip
import androidx.compose.material3.SmallFloatingActionButton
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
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

@Composable
internal fun BoxScope.DashboardControls(
    onClick: () -> Unit,
    @StringRes label: Int = R.string.dashboard_controls,
    icon: ImageVector = Icons.Filled.Settings,
) {
    val position = dashboardControlPosition()
    SmallFloatingActionButton(
        onClick = onClick,
        modifier = Modifier.align(AbsoluteAlignment.TopRight)
            .absolutePadding(top = position.top, right = position.right)
            .size(position.size).testTag("dashboard-controls"),
    ) {
        Icon(icon, stringResource(label), Modifier.size(20.dp))
    }
}

@Composable
internal fun BoxScope.DashboardEditorToolbar(
    state: DashboardEditorState,
    onExit: () -> Unit,
    onUndo: () -> Unit,
    onRedo: () -> Unit,
    onAdd: () -> Unit,
    onLayers: () -> Unit,
    onPreview: () -> Unit,
    onSave: () -> Unit,
    onCollapse: () -> Unit,
    moreMenu: @Composable (dismiss: () -> Unit) -> Unit,
) {
    val ready = !state.saving && !state.importing
    var showMore by rememberSaveable { mutableStateOf(false) }
    BoxWithConstraints(
        Modifier.align(AbsoluteAlignment.TopRight).windowInsetsPadding(WindowInsets.displayCutout)
            .padding(horizontal = 8.dp).widthIn(min = 304.dp, max = 800.dp).fillMaxWidth(.8f),
    ) {
        val compact = maxWidth < 528.dp
        val narrow = maxWidth < 380.dp
        Surface(
            modifier = Modifier.padding(top = if (maxHeight < 350.dp) 12.dp else 24.dp)
                .testTag("dashboard-editor-toolbar"),
            shape = MaterialTheme.shapes.extraLarge,
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            shadowElevation = 4.dp,
        ) {
            Row(
                Modifier.padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                EditorAction(Icons.AutoMirrored.Filled.ArrowBack, R.string.dashboard_editor_exit, "exit", ready, onExit)
                Column(Modifier.weight(1f).padding(horizontal = 4.dp)) {
                    Text(
                        state.designName ?: stringResource(R.string.dashboard_default_design),
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        stringResource(when {
                            state.saving -> R.string.dashboard_editor_saving
                            state.dirty -> R.string.dashboard_editor_modified
                            else -> R.string.dashboard_editor_demo
                        }),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                }
                if (!compact) {
                    EditorAction(Icons.AutoMirrored.Filled.Undo, R.string.dashboard_editor_undo, "undo", ready && state.canUndo, onUndo)
                    EditorAction(Icons.AutoMirrored.Filled.Redo, R.string.dashboard_editor_redo, "redo", ready && state.canRedo, onRedo)
                }
                if (!narrow) EditorAction(Icons.Filled.Add, R.string.dashboard_editor_add, "add", ready, onAdd)
                if (!compact) EditorAction(Icons.Filled.Layers, R.string.dashboard_editor_layers, "layers", ready, onLayers)
                if (!narrow) EditorAction(Icons.Filled.Visibility, R.string.dashboard_editor_preview, "preview", ready, onPreview)
                Box {
                    EditorAction(Icons.Filled.MoreVert, R.string.dashboard_editor_more, "more", ready, { showMore = true })
                    DropdownMenu(expanded = showMore, onDismissRequest = { showMore = false }) {
                        @Composable
                        fun Action(@StringRes label: Int, tag: String, enabled: Boolean = true, action: () -> Unit) {
                            DropdownMenuItem(
                                text = { Text(stringResource(label)) },
                                onClick = { showMore = false; action() },
                                enabled = enabled,
                                modifier = Modifier.testTag("dashboard-editor-$tag"),
                            )
                        }
                        if (compact) {
                            Action(R.string.dashboard_editor_undo, "undo", state.canUndo, onUndo)
                            Action(R.string.dashboard_editor_redo, "redo", state.canRedo, onRedo)
                            if (narrow) {
                                Action(R.string.dashboard_editor_add, "add", action = onAdd)
                                Action(R.string.dashboard_editor_preview, "preview", action = onPreview)
                            }
                            Action(R.string.dashboard_editor_layers, "layers", action = onLayers)
                            HorizontalDivider()
                        }
                        moreMenu { showMore = false }
                    }
                }
                EditorAction(Icons.Filled.Check, R.string.save, "save", ready, onSave, primary = true)
                EditorAction(Icons.Filled.ExpandLess, R.string.dashboard_editor_collapse, "collapse", ready, onCollapse)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun EditorAction(
    icon: ImageVector,
    @StringRes label: Int,
    tag: String,
    enabled: Boolean,
    onClick: () -> Unit,
    primary: Boolean = false,
) {
    val description = stringResource(label)
    TooltipBox(
        positionProvider = TooltipDefaults.rememberTooltipPositionProvider(TooltipAnchorPosition.Below),
        tooltip = { PlainTooltip { Text(description) } },
        state = rememberTooltipState(),
    ) {
        val modifier = Modifier.testTag("dashboard-editor-$tag")
        if (primary) {
            FilledIconButton(onClick = onClick, enabled = enabled, modifier = modifier) { Icon(icon, description) }
        } else {
            IconButton(onClick = onClick, enabled = enabled, modifier = modifier) { Icon(icon, description) }
        }
    }
}
