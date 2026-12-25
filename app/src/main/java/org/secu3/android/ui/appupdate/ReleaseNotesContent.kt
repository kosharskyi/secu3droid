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

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.*
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import org.commonmark.node.*
import org.commonmark.node.Text as MarkdownText
import org.commonmark.parser.Parser
import org.secu3.android.R

@Composable
internal fun ReleaseNotesContent(body: String, onLink: (String) -> Unit) {
    val colors = MaterialTheme.colorScheme
    val typography = MaterialTheme.typography
    val linkHandler = rememberUpdatedState(onLink)
    val notes = remember(body, colors, typography) {
        runCatching {
            val document = Parser.builder().build().parse(body)
            generateSequence(document.firstChild) { it.next }.map { block ->
                block to buildAnnotatedString {
                    fun render(node: Node, depth: Int = 0) {
                        require(depth < 64)
                        fun children() {
                            var number = (node as? OrderedList)?.markerStartNumber ?: 1
                            var child = node.firstChild
                            while (child != null) {
                                if (child is Block && child.previous != null) append("\n")
                                if (child is ListItem) append(if (node is OrderedList) "${number++}. " else "•  ")
                                render(child, depth + 1)
                                child = child.next
                            }
                        }
                        when (node) {
                            is MarkdownText -> append(node.literal)
                            is SoftLineBreak, is HardLineBreak -> append("\n")
                            is Heading -> withStyle(when (node.level) {
                                1 -> typography.titleLarge
                                2 -> typography.titleMedium
                                else -> typography.titleSmall
                            }.toSpanStyle()) { children() }
                            is StrongEmphasis -> withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { children() }
                            is Emphasis -> withStyle(SpanStyle(fontStyle = FontStyle.Italic)) { children() }
                            is Code -> withStyle(SpanStyle(fontFamily = FontFamily.Monospace, background = colors.surfaceVariant)) { append(node.literal) }
                            is FencedCodeBlock -> append(node.literal.trimEnd())
                            is IndentedCodeBlock -> append(node.literal.trimEnd())
                            is BlockQuote -> withStyle(SpanStyle(color = colors.onSurfaceVariant, fontStyle = FontStyle.Italic)) {
                                append("┃  ")
                                children()
                            }
                            is Link -> {
                                val url = node.destination
                                if (url.startsWith("https://") || url.startsWith("http://")) {
                                    val style = SpanStyle(color = colors.primary, textDecoration = TextDecoration.Underline)
                                    withLink(LinkAnnotation.Clickable(url, TextLinkStyles(style)) { linkHandler.value(url) }) { children() }
                                } else children()
                            }
                            is HtmlBlock -> append(node.literal)
                            is HtmlInline -> append(node.literal)
                            else -> children()
                        }
                    }
                    render(block)
                }
            }.toList()
        }.getOrNull()
    }
    when {
        body.isBlank() -> Text(stringResource(R.string.app_update_empty))
        notes.isNullOrEmpty() -> Text(body)
        else -> notes.forEach { (block, text) ->
            val spacing = Modifier.padding(bottom = 12.dp)
            when (block) {
                is ThematicBreak -> HorizontalDivider(spacing)
                is FencedCodeBlock, is IndentedCodeBlock -> Text(text,
                    spacing.fillMaxWidth().background(colors.surfaceContainer, MaterialTheme.shapes.small).padding(12.dp),
                    fontFamily = FontFamily.Monospace)
                else -> Text(text, spacing)
            }
        }
    }
}
