/*
 *    SecuDroid  - An open source, free manager for SECU-3 engine control unit
 *    Copyright (C) 2026 Vitalii O. Kosharskyi. Ukraine, Kyiv
 *
 *    This program is free software: you can redistribute it and/or modify
 *    it under the terms of the GNU General Public License as published by
 *    the Free Software Foundation, either version 3 of the License, or
 *    (at your option) any later version.
 */
package org.secu3.android.ui.dashboard

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import org.secu3.android.R
import org.secu3.android.ui.compose.SecuTopAppBar
import org.secu3.android.ui.compose.SettingsActionRow
import org.secu3.android.ui.compose.SettingsSection

@Composable
internal fun DashboardSettingsScreen(
    darkTheme: Boolean?,
    onDarkThemeChange: (Boolean) -> Unit,
    onOpenEditor: () -> Unit,
    onNavigateUp: () -> Unit,
) {
    DashboardTheme(darkTheme = darkTheme) {
        val colors = MaterialTheme.colorScheme
        val dark = colors.background.luminance() < .5f
        Surface(Modifier.fillMaxSize(), color = colors.background) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                SecuTopAppBar(
                    title = stringResource(R.string.dashboard_settings_title),
                    onNavigateUp = onNavigateUp,
                )
                Column(
                    Modifier.weight(1f)
                        .windowInsetsPadding(
                            WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom),
                        )
                        .widthIn(max = 640.dp)
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(16.dp),
                ) {
                    SettingsSection {
                        SettingsActionRow(
                            title = stringResource(R.string.dashboard_editor_title),
                            onClick = onOpenEditor,
                            testTag = "dashboard-open-editor",
                        )
                        HorizontalDivider(color = colors.outlineVariant)
                        SettingsActionRow(
                            title = stringResource(
                                if (dark) R.string.dashboard_theme_switch_to_light
                                else R.string.dashboard_theme_switch_to_dark,
                            ),
                            onClick = { onDarkThemeChange(!dark) },
                            testTag = "dashboard-theme-toggle",
                            value = {
                                Icon(
                                    if (dark) Icons.Filled.LightMode else Icons.Filled.DarkMode,
                                    contentDescription = null,
                                    tint = colors.onSurfaceVariant,
                                )
                            },
                        )
                    }
                }
            }
        }
    }
}
