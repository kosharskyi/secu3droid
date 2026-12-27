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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import org.secu3.android.R
import org.secu3.android.domain.licenses.ThirdPartyLicenses
import org.secu3.android.ui.compose.SecuTopAppBar
import org.secu3.android.ui.compose.SettingsActionRow
import org.secu3.android.ui.compose.SettingsSection

@Composable
internal fun ThirdPartyLicensesScreen(
    licenses: ThirdPartyLicenses,
    onNavigateUp: () -> Unit,
    onOpenComponent: (String) -> Unit,
) {
    val catalog by produceState<List<ThirdPartyLicenses.Component>?>(null, licenses) { value = licenses.catalog() }
    Scaffold(topBar = {
        SecuTopAppBar(stringResource(R.string.about_licenses), onNavigateUp = onNavigateUp, titleMaxLines = 2)
    }) { padding ->
        Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
            val entries = catalog
            when {
                entries == null -> CircularProgressIndicator()
                entries.isEmpty() -> Text(stringResource(R.string.about_license_error))
                else -> Column(
                    Modifier.widthIn(max = 640.dp).fillMaxSize().testTag("license-list")
                        .verticalScroll(rememberScrollState()).padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(20.dp),
                ) {
                    Text(stringResource(R.string.about_licenses_intro), style = MaterialTheme.typography.bodyLarge)
                    LicenseSection(R.string.about_fonts, entries.filter { it.isFont }, onOpenComponent)
                    LicenseSection(R.string.about_libraries, entries.filterNot { it.isFont }, onOpenComponent)
                }
            }
        }
    }
}

@Composable
private fun LicenseSection(
    title: Int,
    components: List<ThirdPartyLicenses.Component>,
    onOpenComponent: (String) -> Unit,
) {
    SettingsSection(title = stringResource(title)) {
        components.forEachIndexed { index, component ->
            if (index > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            SettingsActionRow(
                title = component.name,
                summary = component.license,
                testTag = "license-${component.id}",
                onClick = { onOpenComponent(component.id) },
            )
        }
    }
}
