package com.lormusic.app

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
import com.lormusic.app.ui.components.ScriptText
import com.lormusic.app.ui.components.rising

@Composable
internal fun LorraineMarkdown(text: String, script: com.lormusic.app.ui.components.RisingScript? = null, copy: (String) -> Unit, save: (String, String) -> Unit) {
    val palette = MaterialTheme.colorScheme
    val blocks = text.split("```")
    // How many letters stand above: every part rises after the previous one.
    var above = 0
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        blocks.forEachIndexed { index, block ->
            if (index % 2 == 1) {
                val type = block.substringBefore('\n', "").trim()
                val code = block.substringAfter('\n', block).trimEnd()
                val here = above
                above += code.length
                Surface(Modifier.rising(script, here), shape = RoundedCornerShape(12.dp), color = palette.surfaceContainerHigh) {
                    Column(Modifier.padding(8.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(type.ifBlank { "Text" }, Modifier.weight(1f))
                            IconButton({ copy(code) }) { Icon(Icons.Filled.ContentCopy, beta190Text("Копировать", "Copy", "Копіювати", "Kopieren", "Kopiuj")) }
                            IconButton({ save(type, code) }) { Icon(Icons.Filled.FileDownload, beta190Text("Скачать файл", "Download file", "Завантажити файл", "Datei herunterladen", "Pobierz plik")) }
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
                        val here = above
                        above += table.sumOf { it.length }
                        Surface(Modifier.rising(script, here), shape = RoundedCornerShape(10.dp), color = palette.surfaceContainer) {
                            Column(Modifier.horizontalScroll(rememberScrollState()).padding(6.dp)) {
                                table.forEachIndexed { i, cells ->
                                    Row {
                                        cells.trim().trim('|').split('|').forEach {
                                            Text(it.trim(), Modifier.width(116.dp).padding(6.dp),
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
                            val rich = buildAnnotatedString {
                                line.trimStart('#').trimStart().replace(Regex("^[-*] "), "• ")
                                    .split("**").forEachIndexed { i, part ->
                                        withStyle(SpanStyle(fontWeight = if (i % 2 == 1) FontWeight.Bold else null)) { append(part) }
                                    }
                            }
                            val here = above
                            above += rich.length
                            ScriptText(rich, script, here, style = if (heading) MaterialTheme.typography.titleMedium else MaterialTheme.typography.bodyMedium)
                        }
                        row++
                    }
                }
            }
        }
    }
}
