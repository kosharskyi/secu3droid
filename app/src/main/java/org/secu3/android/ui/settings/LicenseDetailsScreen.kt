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
package org.secu3.android.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import org.secu3.android.R
import org.secu3.android.domain.licenses.ThirdPartyLicenses
import org.secu3.android.ui.compose.SecuTopAppBar
import org.secu3.android.ui.compose.SettingsActionRow
import org.secu3.android.ui.compose.SettingsSection

@Composable
internal fun LicenseDetailsScreen(
    licenses: ThirdPartyLicenses,
    componentId: String,
    onNavigateUp: () -> Unit,
    onOpenLink: (String) -> Unit,
) {
    var selected by remember(componentId) { mutableStateOf<ThirdPartyLicenses.Component?>(null) }
    var documents by remember(componentId) { mutableStateOf<List<ThirdPartyLicenses.Document>?>(null) }
    LaunchedEffect(componentId) {
        val component = licenses.catalog().find { it.id == componentId }
        selected = component
        documents = component?.let { licenses.documents(it) }.orEmpty()
    }
    var showModules by rememberSaveable(componentId) { mutableStateOf(false) }
    val component = selected
    Scaffold(topBar = {
        SecuTopAppBar(component?.name ?: stringResource(R.string.about_licenses),
            onNavigateUp = onNavigateUp, titleMaxLines = 2)
    }) { padding ->
        Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
            val loaded = documents
            when {
                loaded == null -> CircularProgressIndicator()
                component == null -> Text(stringResource(R.string.about_component_missing))
                else -> LazyColumn(
                    Modifier.widthIn(max = 640.dp).fillMaxSize().testTag("license-reader"),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    item {
                        SettingsSection {
                            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(component.name, style = MaterialTheme.typography.titleLarge)
                                component.displayVersion?.let {
                                    Text(stringResource(R.string.about_version, it))
                                }
                                component.author?.let {
                                    Text(stringResource(R.string.about_author), Modifier.padding(top = 8.dp),
                                        style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                                    Text(it)
                                }
                            }
                            component.modules?.let { modules ->
                                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                                SettingsActionRow(
                                    title = stringResource(R.string.about_modules),
                                    onClick = { showModules = !showModules },
                                    value = {
                                        Icon(painterResource(if (showModules) R.drawable.ic_expand_less else R.drawable.ic_expand_more),
                                            contentDescription = null)
                                    },
                                )
                                if (showModules) {
                                    SelectionContainer {
                                        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                            for (module in modules) {
                                                Column {
                                                    Text(module.substringBeforeLast(':'), style = MaterialTheme.typography.bodyMedium)
                                                    Text(stringResource(R.string.about_version, module.substringAfterLast(':')),
                                                        style = MaterialTheme.typography.bodySmall,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                            component.url?.let { url ->
                                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                                SettingsActionRow(
                                    title = stringResource(R.string.about_project_page),
                                    onClick = { onOpenLink(url) },
                                    value = { Icon(painterResource(R.drawable.ic_open_in_new), contentDescription = null) },
                                )
                            }
                        }
                    }
                    for ((title, paragraphs) in loaded) {
                        item {
                            Text(title, Modifier.padding(top = 8.dp), style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.primary)
                        }
                        if (paragraphs == null) {
                            item { Text(stringResource(R.string.about_license_error), color = MaterialTheme.colorScheme.error) }
                        } else {
                            items(paragraphs) { text ->
                                SelectionContainer { Text(text, style = MaterialTheme.typography.bodyMedium) }
                            }
                        }
                    }
                }
            }
        }
    }
}
