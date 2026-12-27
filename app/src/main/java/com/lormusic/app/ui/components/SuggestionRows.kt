package com.lormusic.app.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AllInclusive
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PlaylistAdd
import androidx.compose.material.icons.filled.Refresh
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

/** The rows «Для тебя» with the reason for each: covers side by side, one tap plays the row from there. */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
internal fun SuggestionShelves(shelves: List<Shelf>, filling: Boolean, current: Song?, play: (List<Song>, Int, String) -> Unit, more: (Song) -> Unit, refresh: () -> Unit, modifier: Modifier = Modifier) {
    if (shelves.isEmpty() && !filling) return
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        if (shelves.isEmpty()) Row(Modifier.padding(horizontal = 6.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            ExpressiveLoadingIndicator(size = 24.dp)
            Text(beta190Text("Подбираю музыку под твой вкус", "Looking for music you may like", "Добираю музику під твій смак", "Suche Musik nach deinem Geschmack", "Dobieram muzykę do twojego gustu"), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface.copy(alpha = .65f))
        }
        for ((number, shelf) in shelves.withIndex()) Column {
            val title = when (shelf.kind) {
                Shelf.Kind.YOURS -> beta190Text("Для тебя", "For you", "Для тебе", "Für dich", "Dla ciebie")
                Shelf.Kind.NEW -> beta190Text("Новые имена", "New names", "Нові імена", "Neue Namen", "Nowe imiona")
                Shelf.Kind.LIKE -> beta190Text("Потому что ты слушаешь «${shelf.about}»", "Because you play “${shelf.about}”", "Бо ти слухаєш «${shelf.about}»", "Weil du „${shelf.about}“ hörst", "Bo słuchasz „${shelf.about}”")
            }
            Row(Modifier.padding(start = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(title, Modifier.weight(1f), style = if (number == 0) MaterialTheme.typography.titleLarge else MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (number == 0) IconButton(refresh, enabled = !filling) {
                    if (filling) ExpressiveLoadingIndicator(size = 20.dp) else Icon(Icons.Filled.Refresh, beta190Text("Подобрать заново", "Choose again", "Підібрати знову", "Neu auswählen", "Dobierz ponownie"), tint = MaterialTheme.colorScheme.onSurface.copy(alpha = .6f))
                }
                IconButton({ play(shelf.songs, 0, title) }) { Icon(Icons.Filled.PlayArrow, beta190Text("Играть всё", "Play all", "Грати все", "Alles abspielen", "Odtwórz wszystko"), tint = MaterialTheme.colorScheme.primary) }
            }
            LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp), contentPadding = PaddingValues(horizontal = 6.dp)) {
                itemsIndexed(shelf.songs, key = { i, s -> "${s.id}_$i" }) { i, song ->
                    Column(Modifier.width(132.dp).clip(RoundedCornerShape(16.dp)).combinedClickable(onLongClick = { more(song) }) { play(shelf.songs, i, title) }) {
                        SongArtwork(song.coverColorSeed, Modifier.size(132.dp), song.albumArtUri, song.uri, cornerRadius = 14.dp)
                        Row(Modifier.padding(top = 6.dp, start = 2.dp, end = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(song.title, Modifier.weight(1f, false), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, color = if (current?.id == song.id) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface)
                            ExplicitBadge(song, 13.dp, MaterialTheme.colorScheme.onSurface.copy(alpha = .55f))
                        }
                        Text(song.artist, Modifier.padding(start = 2.dp, end = 2.dp, bottom = 4.dp), style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis, color = MaterialTheme.colorScheme.onSurface.copy(alpha = .6f))
                    }
                }
            }
        }
    }
}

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
