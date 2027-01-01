package com.lormusic.app.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AllInclusive
import androidx.compose.material.icons.filled.PlaylistAdd
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.lormusic.app.beta190Text
import com.lormusic.app.model.Song
import com.lormusic.app.service.Shelf
import com.lormusic.app.service.Suggestions

/** Under the queue: what fits after the song which plays now, and whether the music goes on by itself. */
@Composable
internal fun AfterThisSong(song: Song, queue: List<Song>, goesOn: (Boolean) -> Unit, next: (Song) -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    var on by remember { mutableStateOf(Suggestions.goesOn(context)) }
    val there = remember(queue) { queue.mapTo(HashSet()) { it.id } }
    val fitting = if (Suggestions.asked == song.id) Suggestions.after.filter { it.id !in there } else emptyList()
    Column(modifier.fillMaxWidth().padding(top = 14.dp)) {
        Row(Modifier.padding(start = 8.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(beta190Text("Дальше по вкусу", "What fits next", "Далі за смаком", "Was dazu passt", "Co pasuje dalej"), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Text(if (on) beta190Text("Когда очередь кончится, музыка продолжится сама", "When the queue is over the music goes on", "Коли черга скінчиться, музика продовжиться", "Nach der Warteschlange geht es weiter", "Po kolejce muzyka gra dalej")
                    else beta190Text("После очереди будет тишина", "Silence after the queue", "Після черги буде тиша", "Nach der Warteschlange ist Stille", "Po kolejce będzie cisza"), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurface.copy(alpha = .6f))
            }
            FilledTonalIconToggleButton(on, { on = it; goesOn(it) }) { Icon(Icons.Filled.AllInclusive, beta190Text("Продолжать похожими", "Go on with similar songs", "Продовжувати схожими", "Mit Ähnlichem fortsetzen", "Graj dalej podobne")) }
        }
        if (Suggestions.looking && Suggestions.asked == song.id) Box(Modifier.fillMaxWidth().padding(16.dp), Alignment.Center) { ExpressiveLoadingIndicator(size = 26.dp) }
        for (one in fitting.take(8)) key(one.id) {
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).clickable { next(one) }.padding(horizontal = 8.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                SongArtwork(one.coverColorSeed, Modifier.size(46.dp), one.albumArtUri, one.uri, cornerRadius = 10.dp)
                Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                    Text(one.title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(one.artist, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis, color = MaterialTheme.colorScheme.onSurface.copy(alpha = .6f))
                }
                Icon(Icons.Filled.PlaylistAdd, beta190Text("Сыграть следующим", "Play next", "Зіграти наступним", "Als Nächstes spielen", "Odtwórz następny"), tint = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(8.dp))
            }
        }
    }
}

/** Why the songs of this row are there. */
@Composable
internal fun Shelf.title(): String = when (kind) {
    Shelf.Kind.YOURS -> beta190Text("Для тебя", "For you", "Для тебе", "Für dich", "Dla ciebie")
    Shelf.Kind.NEW -> beta190Text("Новые имена", "New names", "Нові імена", "Neue Namen", "Nowe imiona")
    Shelf.Kind.LIKE -> beta190Text("Потому что ты слушаешь «$about»", "Because you play “$about”", "Бо ти слухаєш «$about»", "Weil du „$about“ hörst", "Bo słuchasz „$about”")
}
