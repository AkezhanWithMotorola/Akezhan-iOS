package com.lormusic.app

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.Language
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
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

/** A line which is nothing but a link: a page Lorraine has read. */
private val SOURCE = Regex("\\[(.+?)]\\((https://[^\\s()]+)\\)")

@Composable
internal fun LorraineMarkdown(text: String, script: com.lormusic.app.ui.components.RisingScript? = null, copy: (String) -> Unit, save: (String, String) -> Unit) {
    val palette = MaterialTheme.colorScheme
    val blocks = text.split("```")
    var page by remember { mutableStateOf<String?>(null) }
    page?.let { com.lormusic.app.browser.PageDialog(it) { page = null } }
    var own by remember { mutableStateOf<String?>(null) }
    own?.let { LorrainePage(it) { own = null } }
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
                            // Only when it is all there: while she still writes, the page is cut off.
                            if (index < blocks.lastIndex && isPage(type, code)) TextButton({ own = code }) { Text(beta190Text("Открыть", "Open", "Відкрити", "Öffnen", "Otwórz")) }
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
                    } else if (SOURCE.matches(line.trim())) {
                        val (title, url) = SOURCE.matchEntire(line.trim())!!.destructured
                        val here = above
                        above += title.length
                        Surface({ page = url }, Modifier.rising(script, here), shape = RoundedCornerShape(12.dp), color = palette.surfaceContainerHigh) {
                            Row(Modifier.padding(horizontal = 12.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Filled.Language, null, Modifier.size(16.dp), tint = palette.primary)
                                Spacer(Modifier.width(8.dp))
                                Column {
                                    Text(title, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                                    Text(com.lormusic.app.browser.siteOf(url), style = MaterialTheme.typography.labelSmall, color = palette.onSurfaceVariant)
                                }
                            }
                        }
                        row++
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
