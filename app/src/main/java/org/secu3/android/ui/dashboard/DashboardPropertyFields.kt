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

import androidx.annotation.StringRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt
import org.secu3.android.R
import org.secu3.android.ui.compose.scrollFieldAboveKeyboard

@Composable
private fun PropertySlider(
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    label: String,
    tag: String,
    onSliding: (Boolean) -> Unit,
    onChange: (Float) -> Unit,
) {
    val focus = LocalFocusManager.current
    var sliding by remember { mutableStateOf(false) }
    fun finish() {
        if (sliding) {
            sliding = false
            onSliding(false)
        }
    }
    DisposableEffect(Unit) { onDispose { finish() } }
    val state = remember(range) { SliderState(value, 0, range) }
    state.value = value.coerceIn(range)
    Slider(
        state = state,
        enabled = range.endInclusive > range.start,
        onValueChange = {
            if (!sliding) {
                focus.clearFocus()
                sliding = true
                onSliding(true)
            }
            onChange(it)
        },
        onValueChangeFinished = ::finish,
        modifier = Modifier.testTag("dashboard-slider-$tag").semantics { contentDescription = label },
    )
}

@Composable
internal fun NumberField(
    @StringRes title: Int,
    tag: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onSliding: (Boolean) -> Unit,
    step: Float = 1f,
    integer: Boolean = false,
    onChange: (Float) -> Unit,
) {
    val label = stringResource(title)
    val focus = LocalFocusManager.current
    val formatted = if (integer) value.roundToInt().toString() else "%.1f".format(LocalLocale.current.platformLocale, value)
    var draft by remember { mutableStateOf<String?>(null) }
    val parsed = draft?.let { input ->
        if (integer) input.toIntOrNull()?.toFloat() else input.replace(',', '.').toFloatOrNull()
    }?.takeIf { it in range }
    val error = draft != null && parsed == null
    fun commit() {
        if (parsed != null) onChange(parsed)
        focus.clearFocus()
    }
    fun adjust(amount: Float) {
        focus.clearFocus()
        onChange((value + amount).coerceIn(range))
    }
    Column {
        Text(label, style = MaterialTheme.typography.labelLarge)
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { adjust(-step) }, enabled = value > range.start, modifier = Modifier.testTag("dashboard-minus-$tag")) {
                Icon(painterResource(R.drawable.ic_remove), stringResource(R.string.dashboard_editor_decrease, label))
            }
            OutlinedTextField(
                value = draft ?: formatted,
                onValueChange = { draft = it },
                isError = error, singleLine = true,
                modifier = Modifier.weight(1f).scrollFieldAboveKeyboard().testTag("dashboard-field-$tag")
                    .onFocusChanged { if (!it.isFocused) draft = null }
                    .semantics { contentDescription = label },
                keyboardOptions = KeyboardOptions(
                    keyboardType = if (integer) KeyboardType.Number else KeyboardType.Decimal, imeAction = ImeAction.Done,
                ),
                keyboardActions = KeyboardActions(onDone = { commit() }),
            )
            if (draft != null) {
                IconButton(onClick = ::commit, enabled = !error) {
                    Icon(painterResource(R.drawable.ic_done), stringResource(android.R.string.ok))
                }
            } else {
                IconButton(onClick = { adjust(step) }, enabled = value < range.endInclusive, modifier = Modifier.testTag("dashboard-plus-$tag")) {
                    Icon(painterResource(R.drawable.ic_add), stringResource(R.string.dashboard_editor_increase, label))
                }
            }
        }
        if (error) {
            Text(
                stringResource(R.string.dashboard_editor_range, range.start, range.endInclusive),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error,
            )
        }
        PropertySlider(value, range, label, tag, onSliding) {
            onChange(((it / step).roundToInt() * step).coerceIn(range))
        }
    }
}

@Composable
internal fun ColorField(
    label: String,
    color: Long?,
    tag: String,
    onSliding: (Boolean) -> Unit,
    defaultColor: Color = MaterialTheme.colorScheme.onSurface,
    showDefault: Boolean = false,
    onChange: (Long?) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val focus = LocalFocusManager.current
    var expanded by rememberSaveable { mutableStateOf(false) }
    val hex = color?.let { "%08X".format(it) }
    val argb = color ?: (defaultColor.toArgb().toLong() and 0xffffffffL)
    Surface(
        onClick = { focus.clearFocus(); expanded = !expanded }, modifier = Modifier.fillMaxWidth().testTag("dashboard-color-$tag"),
        color = colors.surfaceContainerHigh, shape = MaterialTheme.shapes.medium,
    ) {
        Row(
            Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Surface(
                Modifier.size(30.dp), shape = CircleShape, color = color?.let(::Color) ?: if (showDefault) defaultColor else Color.Transparent,
                border = BorderStroke(1.dp, colors.outline),
            ) {}
            Column(Modifier.weight(1f)) {
                Text(label, style = MaterialTheme.typography.labelMedium)
                Text(hex?.let { "#$it" } ?: stringResource(R.string.dashboard_editor_auto),
                    style = MaterialTheme.typography.bodyMedium)
            }
            Icon(painterResource(if (expanded) R.drawable.ic_expand_less else R.drawable.ic_expand_more), null)
        }
    }
    if (!expanded) return

    val swatches = remember {
        listOf(0xff15191e, 0xfffafafa, 0xff94a3b8, 0xffef5350, 0xffffa726, 0xffffd54f,
            0xff43a047, 0xff26a69a, 0xff26c6da, 0xff1976d2, 0xff7e57c2, 0xffec407a)
    }
    var draft by remember { mutableStateOf<String?>(null) }
    fun apply(next: Long?) {
        draft = null
        focus.clearFocus()
        onChange(next)
    }
    Column {
        swatches.chunked(4).forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                row.forEach { swatch ->
                    val name = "#%06X".format(swatch and 0xffffff)
                    val fill = Color(swatch)
                    Surface(
                        onClick = { apply(swatch) }, shape = CircleShape, color = fill,
                        border = BorderStroke(1.dp, colors.outlineVariant),
                        modifier = Modifier.padding(4.dp).size(40.dp).testTag("dashboard-swatch-$tag-$name")
                            .semantics { contentDescription = name },
                    ) {
                        if (color == swatch) Box(contentAlignment = Alignment.Center) {
                            Icon(painterResource(R.drawable.ic_done), null, tint = if (fill.luminance() > .4f) Color.Black else Color.White)
                        }
                    }
                }
            }
        }
    }
    val raw = draft?.removePrefix("#")
    val valid = raw != null && (raw.length == 6 || raw.length == 8) && raw.all { it in "0123456789ABCDEFabcdef" }
    fun commit() {
        if (valid) apply(raw.toLong(16) or if (raw.length == 6) 0xff000000 else 0L) else focus.clearFocus()
    }
    OutlinedTextField(
        value = draft ?: hex.orEmpty(), onValueChange = { draft = it },
        modifier = Modifier.fillMaxWidth().scrollFieldAboveKeyboard().testTag("dashboard-hex-$tag"),
        label = { Text("RRGGBB / AARRGGBB") }, singleLine = true,
        isError = draft != null && !valid,
        trailingIcon = {
            if (draft != null) IconButton(onClick = ::commit, enabled = valid) {
                Icon(painterResource(R.drawable.ic_done), stringResource(android.R.string.ok))
            }
        },
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = { commit() }),
    )
    if (draft != null && !valid) {
        Text(stringResource(R.string.dashboard_editor_hex_error), color = colors.error, style = MaterialTheme.typography.bodySmall)
    }
    TextButton(onClick = { apply(null) }, modifier = Modifier.testTag("dashboard-auto-$tag")) {
        Text(stringResource(R.string.dashboard_editor_auto))
    }
    Column {
        listOf(R.string.dashboard_editor_opacity, R.string.dashboard_editor_red, R.string.dashboard_editor_green,
            R.string.dashboard_editor_blue).forEachIndexed { index, title ->
            val shift = (3 - index) * 8
            val channel = (argb shr shift and 255).toFloat()
            val channelLabel = stringResource(title)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(channelLabel, style = MaterialTheme.typography.labelMedium)
                Text(if (index == 0) "${(channel * 100 / 255).roundToInt()}%" else channel.toInt().toString(),
                    style = MaterialTheme.typography.labelMedium)
            }
            PropertySlider(channel, 0f..255f, channelLabel, "$tag-$index", onSliding) {
                draft = null
                onChange((argb and (255L shl shift).inv()) or (it.roundToInt().toLong() shl shift))
            }
        }
    }
}
