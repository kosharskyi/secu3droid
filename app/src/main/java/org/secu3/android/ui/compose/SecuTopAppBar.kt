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
package org.secu3.android.ui.compose

import androidx.annotation.StringRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.PlainTooltip
import androidx.compose.material3.TooltipAnchorPosition
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.rememberTooltipState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.secu3.android.R
import org.secu3.android.connection.Connected
import org.secu3.android.connection.ConnectionState
import org.secu3.android.connection.Connecting
import org.secu3.android.connection.Reconnecting
import org.secu3.android.connection.Disconnected
import org.secu3.android.connection.UsbAwaitingEcu
import org.secu3.android.connection.UsbReconnecting
import org.secu3.android.connection.UsbReconnectingAwaitingEcu

/** Compact, fixed-width toolbar status with the full state label exposed to accessibility services. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ConnectionStatusIndicator(
    connectionState: ConnectionState?,
    modifier: Modifier = Modifier,
    contentDescriptionOverride: String? = null,
    onClick: (() -> Unit)? = null,
    testTag: String? = null,
) {
    @StringRes val labelId = when (connectionState) {
        Connected -> R.string.home_connection_connected
        Connecting, Reconnecting -> R.string.home_connection_connecting
        UsbAwaitingEcu, UsbReconnecting, UsbReconnectingAwaitingEcu -> R.string.home_connection_connecting
        Disconnected -> R.string.home_connection_disconnected
        else -> R.string.connection_status_unknown
    }
    val palette = LocalSecuPalette.current
    val indicatorColor = when (connectionState) {
        Connected -> palette.success
        Connecting, Reconnecting -> palette.warning
        UsbAwaitingEcu, UsbReconnecting, UsbReconnectingAwaitingEcu -> palette.warning
        Disconnected -> MaterialTheme.colorScheme.error
        else -> MaterialTheme.colorScheme.secondary
    }
    val label = contentDescriptionOverride ?: stringResource(labelId)
    TooltipBox(
        positionProvider = TooltipDefaults.rememberTooltipPositionProvider(TooltipAnchorPosition.Above),
        tooltip = { PlainTooltip { Text(label) } },
        state = rememberTooltipState(),
        modifier = modifier,
    ) {
        Box(
            modifier = Modifier
                .size(48.dp)
                .then(if (testTag != null) Modifier.testTag(testTag) else Modifier)
                .then(
                    if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick)
                    else Modifier,
                )
                .semantics { contentDescription = label },
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_car),
                contentDescription = null,
                tint = indicatorColor,
                modifier = Modifier.size(28.dp),
            )
        }
    }
}

/** Shared toolbar for Compose destinations; navigation remains the caller's responsibility. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SecuTopAppBar(
    title: String,
    connectionState: ConnectionState? = null,
    onNavigateUp: (() -> Unit)? = null,
    showStatus: Boolean = connectionState != null,
    actions: @Composable () -> Unit = {},
    navigationIconModifier: Modifier = Modifier,
    statusBeforeActions: Boolean = true,
    titleMaxLines: Int = 1,
) {
    TopAppBar(
        title = { Text(title, maxLines = titleMaxLines, overflow = TextOverflow.Ellipsis) },
        navigationIcon = {
            if (onNavigateUp != null) {
                IconButton(onClick = onNavigateUp, modifier = navigationIconModifier) {
                    Icon(
                        painterResource(R.drawable.ic_toolbar_arrow_back),
                        contentDescription = stringResource(R.string.back),
                    )
                }
            }
        },
        actions = {
            if (statusBeforeActions && showStatus) {
                ConnectionStatusIndicator(
                    connectionState,
                    Modifier.padding(end = 12.dp),
                    testTag = "connection-status-indicator",
                )
            }
            actions()
            if (!statusBeforeActions && showStatus) {
                ConnectionStatusIndicator(
                    connectionState,
                    Modifier.padding(end = 4.dp),
                    testTag = "connection-status-indicator",
                )
            }
        },
        colors = TopAppBarDefaults.topAppBarColors(
            containerColor = MaterialTheme.colorScheme.surface,
        ),
    )
}
