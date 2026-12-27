package com.lormusic.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.lormusic.app.model.LocalStrings
import com.lormusic.app.model.Song

/** How the screens are laid out for the window as it is now: it changes when the device turns or the window is split. */
internal enum class ScreenShape(val sideBySide: Boolean, val low: Boolean, val queueBeside: Boolean) {
    /** A phone in the hand, and a tablet which stands. */
    TALL(false, false, false),
    /** A phone on its side: little height, the cover stands beside the controls. */
    LOW(true, true, false),
    /** A window of a tablet with room for the cover and the controls. */
    WIDE(true, false, false),
    /** A tablet on its side: the queue stands beside them all the time. */
    DESK(true, false, true);

    companion object {
        fun of(width: Int, height: Int) = when {
            width <= height * 11 / 10 -> TALL
            height < 480 -> LOW
            width >= 1000 -> DESK
            else -> WIDE
        }
    }
}

@Composable
internal fun screenShape(): ScreenShape = LocalConfiguration.current.let { ScreenShape.of(it.screenWidthDp, it.screenHeightDp) }

/** The queue as a part of the player. One tap changes the track, and the list follows the music. */
@Composable
internal fun QueuePanel(queue: List<Song>, current: Song, isPlaying: Boolean, play: (Int) -> Unit, remove: (Int) -> Unit, modifier: Modifier = Modifier, after: (@Composable () -> Unit)? = null) {
    val strings = LocalStrings.current
    val index = remember(queue, current.id) { queue.indexOfFirst { it.id == current.id } }
    // One track above the current one stays in sight: the way back.
    val list = rememberLazyListState((index - 1).coerceAtLeast(0))
    LaunchedEffect(index) { if (index >= 0 && !list.isScrollInProgress) list.animateScrollToItem((index - 1).coerceAtLeast(0)) }
    Column(modifier.clip(RoundedCornerShape(28.dp)).background(MaterialTheme.colorScheme.surface.copy(alpha = .34f)).padding(top = 16.dp)) {
        Text("${strings.queueTitle} (${queue.size})", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(horizontal = 20.dp).padding(bottom = 8.dp))
        LazyColumn(state = list, contentPadding = PaddingValues(start = 8.dp, end = 8.dp, bottom = 16.dp)) {
            itemsIndexed(queue, key = { i, song -> "${song.id}_$i" }) { i, song ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.weight(1f)) { SongRow(song, isCurrentSong = i == index, isPlaying = isPlaying, onClick = { play(i) }) }
                    IconButton({ remove(i) }) {
                        Icon(Icons.Filled.Close, strings.removeFromQueue, tint = MaterialTheme.colorScheme.onSurface.copy(alpha = .55f))
                    }
                }
            }
            after?.let { more -> item(key = "after") { more() } }
        }
    }
}
