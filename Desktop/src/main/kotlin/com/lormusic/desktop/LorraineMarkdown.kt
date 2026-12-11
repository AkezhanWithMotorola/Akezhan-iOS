package com.lormusic.desktop

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp

@Composable
internal fun LorraineMarkdown(text: String, copy: (String) -> Unit, save: (String, String) -> Unit) {
    val palette = MaterialTheme.colorScheme
    val blocks = text.split("```")
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        blocks.forEachIndexed { index, block ->
            if (index % 2 == 1) {
                val type = block.substringBefore('\n', "").trim()
                val code = block.substringAfter('\n', block).trimEnd()
                Surface(shape = RoundedCornerShape(12.dp), color = palette.surfaceContainerHigh) {
                    Column(Modifier.padding(8.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(type.ifBlank { "Text" }, Modifier.weight(1f))
                            IconButton({ copy(code) }) { Icon(Icons.Filled.ContentCopy, t("Копировать")) }
                            IconButton({ save(type, code) }) { Icon(Icons.Filled.FileDownload, t("Скачать файл")) }
                        }
                        HorizontalDivider()
                        Text(code, Modifier.horizontalScroll(rememberScrollState()).padding(8.dp), fontFamily = FontFamily.Monospace)
                    }
                }
            } else {
                val lines = block.trim().lines()
                var row = 0
                while (row < lines.size) {
                    val line = lines[row]
                    if (line.contains('|') && lines.getOrNull(row + 1)?.matches(Regex("[|:\\s-]+")) == true) {
                        val table = listOf(line) + lines.drop(row + 2).takeWhile { it.contains('|') }
                        Surface(shape = RoundedCornerShape(10.dp), color = palette.surfaceContainer) {
                            Column(Modifier.horizontalScroll(rememberScrollState()).padding(6.dp)) {
                                table.forEachIndexed { i, cells ->
                                    Row {
                                        cells.trim().trim('|').split('|').forEach {
                                            Text(markdownInline(it.trim()), Modifier.width(126.dp).padding(6.dp),
                                                fontWeight = if (i == 0) FontWeight.Bold else FontWeight.Normal)
                                        }
                                    }
                                    if (i < table.lastIndex) HorizontalDivider()
                                }
                            }
                        }
                        row += table.size + 1
                    } else {
                        if (line.isNotBlank()) {
                            val heading = line.startsWith("#")
                            val body = line.replace(Regex("^#{1,6} "), "").replace(Regex("^[-*] "), "• ")
                            Text(markdownInline(body),
                                style = if (heading) MaterialTheme.typography.titleMedium else MaterialTheme.typography.bodyMedium)
                        }
                        row++
                    }
                }
            }
        }
    }
}


private val inlineMarkdown = Regex("`([^`]+)`|\\*\\*(.+?)\\*\\*|\\*([^*]+)\\*|\\[([^]]+)]\\(([^)]+)\\)")

private fun markdownInline(text: String) = buildAnnotatedString {
    var offset = 0
    for (token in inlineMarkdown.findAll(text)) {
        append(text.substring(offset, token.range.first))
        val style = when {
            token.groups[1] != null -> SpanStyle(fontFamily = FontFamily.Monospace)
            token.groups[2] != null -> SpanStyle(fontWeight = FontWeight.Bold)
            token.groups[3] != null -> SpanStyle(fontStyle = androidx.compose.ui.text.font.FontStyle.Italic)
            else -> SpanStyle(textDecoration = androidx.compose.ui.text.style.TextDecoration.Underline)
        }
        withStyle(style) { append(token.groupValues.drop(1).first { it.isNotEmpty() }) }
        offset = token.range.last + 1
    }
    append(text.substring(offset))
}
