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

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import org.secu3.android.BuildConfig
import org.secu3.android.R
import org.secu3.android.ui.compose.SecuTopAppBar

@Composable
internal fun AppUpdateScreen(
    state: AppUpdateState,
    onBack: () -> Unit,
    onDownload: () -> Unit,
    onLink: (String) -> Unit,
) {
    val scroll = rememberScrollState()
    Scaffold(topBar = { SecuTopAppBar(stringResource(R.string.app_update_title), onNavigateUp = onBack) }) { padding ->
        BoxWithConstraints(Modifier.padding(padding).fillMaxSize(), contentAlignment = Alignment.Center) {
            val release = state.release
            if (release == null) {
                if (state.loading) CircularProgressIndicator() else Text(stringResource(R.string.app_update_unavailable))
                return@BoxWithConstraints
            }
            val compact = maxHeight < 360.dp
            val wide = maxWidth >= 840.dp && maxHeight >= 420.dp && LocalDensity.current.fontScale <= 1.4f
            val locale = LocalConfiguration.current.locales[0]
            val date = remember(release.publishedAt, locale) {
                runCatching {
                    OffsetDateTime.parse(release.publishedAt).atZoneSameInstant(ZoneId.systemDefault())
                        .format(DateTimeFormatter.ofLocalizedDate(FormatStyle.LONG).withLocale(locale))
                }.getOrNull()
            }
            val summary = @Composable {
                Column(
                    Modifier.fillMaxWidth().padding(vertical = if (compact) 8.dp else 16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    if (!compact) {
                        Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.primaryContainer) {
                            Icon(painterResource(R.drawable.ic_download), null, Modifier.padding(16.dp).size(32.dp))
                        }
                        Spacer(Modifier.height(16.dp))
                    }
                    Text(release.displayName, textAlign = TextAlign.Center, style = MaterialTheme.typography.headlineSmall)
                    if (!release.displayName.contains(release.tagName.removePrefix("v"))) Text(release.tagName)
                    if (date != null) Text(date, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(stringResource(R.string.app_update_installed, BuildConfig.VERSION_NAME),
                        Modifier.padding(top = if (compact) 4.dp else 12.dp), style = MaterialTheme.typography.bodyMedium)
                }
            }
            val download = @Composable {
                Column(Modifier.fillMaxWidth().padding(vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    if (!state.hasApk) Text(stringResource(R.string.app_update_missing))
                    Button(onDownload, Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("update-download"),
                        enabled = state.hasApk && !state.busy) {
                        Icon(painterResource(R.drawable.ic_download), null)
                        Text(stringResource(R.string.download), Modifier.padding(start = 8.dp))
                    }
                }
            }
            val github = @Composable {
                release.htmlUrl?.takeIf { it.isNotBlank() }?.let { url ->
                    TextButton({ onLink(url) }, Modifier.testTag("update-github")) {
                        Text(stringResource(R.string.app_update_github) + " ↗")
                    }
                }
            }
            val notes = @Composable {
                Text(stringResource(R.string.what_s_new), Modifier.padding(vertical = if (compact) 8.dp else 16.dp), style = MaterialTheme.typography.titleLarge)
                ReleaseNotesContent(release.body.orEmpty(), onLink)
            }
            if (wide) {
                Row(Modifier.widthIn(max = 1120.dp).fillMaxSize().padding(horizontal = 24.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                    Column(Modifier.width(300.dp).verticalScroll(rememberScrollState()), horizontalAlignment = Alignment.CenterHorizontally) {
                        summary()
                        download()
                        github()
                    }
                    VerticalDivider()
                    Column(Modifier.weight(1f).verticalScroll(scroll)) { notes() }
                }
            } else {
                Column(Modifier.widthIn(max = 680.dp).fillMaxSize().padding(horizontal = 20.dp)) {
                    Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(scroll)) {
                        summary()
                        HorizontalDivider()
                        notes()
                        github()
                    }
                    download()
                }
            }
        }
    }
}
