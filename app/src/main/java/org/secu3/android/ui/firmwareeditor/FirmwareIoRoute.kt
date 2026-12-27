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
package org.secu3.android.ui.firmwareeditor

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.secu3.android.R
import org.secu3.android.domain.firmware.FirmwareIoCatalog
import org.secu3.android.ui.compose.ChoiceDialog
import org.secu3.android.ui.compose.SecuTopAppBar

@Composable
internal fun FirmwareIoRoute(vm: FirmwareEditorViewModel, onBack: () -> Unit) {
    val revision by vm.document.collectAsStateWithLifecycle()
    val step by vm.step.collectAsStateWithLifecycle()
    val document = revision
    val io = document?.ioRemapping
    if (io == null) {
        LifecycleResumeEffect(Unit) { onBack(); onPauseOrDispose {} }
        return
    }
    val ready = step === EditorStep.Ready
    BackHandler(enabled = !ready) {}
    var showGuide by rememberSaveable(document) { mutableStateOf(false) }
    var choosing by rememberSaveable(document) { mutableStateOf<Int?>(null) }
    val pins = io.catalog.pins
    val (inputs, outputs) = remember(pins) { pins.partition { it.isInput } }
    Scaffold(topBar = {
        SecuTopAppBar(
            title = stringResource(R.string.editor_io_remapping), titleMaxLines = 2,
            onNavigateUp = onBack.takeIf { ready },
            actions = {
                IconButton(onClick = { showGuide = true }) {
                    Icon(painterResource(R.drawable.ic_info), stringResource(R.string.io_help_guide))
                }
            },
        )
    }) { padding ->
        Box(
            Modifier.fillMaxSize().padding(padding).windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal)),
            contentAlignment = Alignment.TopCenter,
        ) {
            LazyVerticalGrid(
                columns = GridCells.Adaptive(340.dp * LocalDensity.current.fontScale.coerceAtLeast(1f)),
                modifier = Modifier.widthIn(max = 1080.dp).fillMaxSize().testTag("io-pins"),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    Column {
                        val platform = if (io.isSecu3T) "SECU-3T" else "SECU-3i"
                        Text(
                            "$platform  ·  I/O ${document.image.details.ioVersion}",
                            style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        if (document.modified) Text(
                            stringResource(R.string.dashboard_editor_unsaved_title),
                            style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary,
                        )
                        if (io.unknownPlugIds.isNotEmpty()) Text(
                            stringResource(R.string.editor_io_unknown, io.unknownPlugIds.joinToString()),
                            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error,
                        )
                    }
                }
                for ((title, group) in listOf(R.string.editor_io_outputs to outputs, R.string.editor_io_inputs to inputs)) {
                    item(span = { GridItemSpan(maxLineSpan) }) {
                        Text(
                            stringResource(title), Modifier.padding(top = 8.dp).semantics { heading() },
                            style = MaterialTheme.typography.titleMedium,
                        )
                    }
                    items(group, key = { it.slot.id }) { pin ->
                        IoPin(
                            pin, io.isSecu3T, ready, onChoose = { choosing = pin.slot.id },
                            onInvert = { vm.setIoInverted(document, pin.slot.id, it) },
                        )
                    }
                }
            }
        }
    }
    if (showGuide) FirmwareIoGuide { showGuide = false }
    val pin = choosing?.let { pins.getOrNull(it) }
    if (pin != null) {
        val dismiss = { choosing = null }
        ChoiceDialog<FirmwareIoCatalog.Choice?>(
            title = { Text(pin.name) },
            selected = pin.choices.find { it.plugId == pin.slot.plugId },
            choices = pin.choices,
            label = { it?.label ?: stringResource(R.string.editor_io_default) },
            onSelect = { choice ->
                dismiss()
                vm.selectIo(document, pin.slot.id, checkNotNull(choice).plugId)
            },
            onDismiss = dismiss,
            confirmButton = { TextButton(onClick = dismiss) { Text(stringResource(android.R.string.cancel)) } },
        )
    }
}

@Composable
private fun IoPin(pin: FirmwareIoCatalog.Pin, secu3T: Boolean, ready: Boolean, onChoose: () -> Unit, onInvert: (Boolean) -> Unit) {
    val plug = pin.slot.plugId
    val assignment = when {
        plug == null -> stringResource(R.string.editor_io_free)
        pin.slot.isDefault -> stringResource(R.string.editor_io_default)
        else -> pin.choices.find { it.plugId == plug }?.label ?: stringResource(R.string.editor_io_function, plug)
    }
    OutlinedCard {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Row(
                Modifier.weight(1f).testTag("io-pin-${pin.slot.id}")
                    .clickable(enabled = ready && pin.enabled, role = Role.Button, onClick = onChoose)
                    .alpha(if (pin.enabled) 1f else 0.38f).padding(start = 16.dp, end = 4.dp, top = 12.dp, bottom = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(pin.name, style = MaterialTheme.typography.titleMedium)
                    Text(ioPinDescription(pin.name, secu3T), style = MaterialTheme.typography.bodySmall)
                    Text(
                        assignment, style = MaterialTheme.typography.bodyMedium,
                        color = if (pin.slot.isDefault || plug == null) MaterialTheme.colorScheme.onSurfaceVariant
                            else MaterialTheme.colorScheme.primary,
                    )
                }
                Icon(painterResource(R.drawable.ic_dropdown), null)
            }
            val invert = stringResource(R.string.editor_io_invert)
            Column(
                Modifier.widthIn(min = 72.dp, max = 108.dp).testTag("io-invert-${pin.slot.id}")
                    .semantics { contentDescription = "$invert ${pin.name}" }
                    .toggleable(
                        value = pin.slot.inverted, enabled = ready && pin.inversionEnabled,
                        role = Role.Checkbox, onValueChange = onInvert,
                    ).padding(horizontal = 8.dp, vertical = 10.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Checkbox(checked = pin.slot.inverted, enabled = pin.inversionEnabled, onCheckedChange = null)
                Text(invert, Modifier.alpha(if (pin.inversionEnabled) 1f else 0.38f), style = MaterialTheme.typography.labelSmall)
            }
        }
        ioPinHint(pin.name, secu3T)?.let { hint ->
            Text(
                hint, Modifier.padding(start = 16.dp, end = 16.dp, bottom = 12.dp),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
