package com.lormusic.app.ui.components

import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lormusic.app.data.LiquidGeometry.smooth
import com.lormusic.app.model.LocalStrings
import com.lormusic.app.model.Playlist
import com.lormusic.app.model.Song
import io.github.ntvien.liquidglass.component.LiquidMenuButton
import io.github.ntvien.liquidglass.component.LiquidMenuItem

/** Height of the cover to its width in the design: 2063 by 1284. */
private const val COVER_RATIO = 1284f / 2063f

data class AlbumAction(val label: String, val icon: ImageVector, val destructive: Boolean = false, val run: () -> Unit)

/** How much of the page name the header has to show, because the big one has left the screen. */
fun albumTitleShown(list: LazyListState): Float {
    val hero = list.layoutInfo.visibleItemsInfo.firstOrNull { it.index == 0 } ?: return if (list.firstVisibleItemIndex > 0) 1f else 0f
    return smooth(.66f, .74f, -hero.offset / hero.size.toFloat().coerceAtLeast(1f))
}

/** Full-screen cover that dissolves into the page, with the name, the facts and the two buttons over it. */
@Composable
fun AlbumHero(
    playlist: Playlist,
    list: LazyListState,
    shuffleOn: Boolean,
    moving: Boolean,
    buttonGlass: @Composable (CornerBasedShape) -> Modifier,
    onPlay: () -> Unit,
    onShuffle: () -> Unit,
) {
    val strings = LocalStrings.current
    val page = MaterialTheme.colorScheme.background
    val ink = MaterialTheme.colorScheme.onBackground
    val songs = playlist.songs
    val first = songs.firstOrNull()
    // The cover breathes slowly while it can be seen.
    val time = rememberInfiniteTransition(label = "cover").animateFloat(0f, if (moving) 1f else 0f,
        infiniteRepeatable(tween(16_000, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "coverDrift")
    fun scrolled() = if (list.firstVisibleItemIndex == 0) list.firstVisibleItemScrollOffset.toFloat() else 0f

    BoxWithConstraints(Modifier.fillMaxWidth()) {
        // On a wide window the design's proportion would be taller than the screen itself.
        val height = minOf(maxWidth / COVER_RATIO, maxOf(LocalWindowHeight() * .82f, 420.dp))
        val narrow = maxWidth * 1.18f <= height
        Box(Modifier.fillMaxWidth().height(height)) {
            Box(Modifier.matchParentSize().clipToBounds()) {
                // Artwork is square: its own blurred continuation fills the rest of the tall cover.
                if (narrow) SongArtwork(playlist.coverColorSeed, Modifier.matchParentSize().graphicsLayer { scaleX = 1.2f; scaleY = 1.2f }.blur(44.dp),
                    first?.albumArtUri, first?.uri, cornerRadius = 0.dp, showCenterIcon = false)
                SongArtwork(
                    playlist.coverColorSeed,
                    Modifier
                        .fillMaxWidth()
                        .then(if (narrow) Modifier.aspectRatio(1f / 1.12f) else Modifier.fillMaxHeight())
                        .graphicsLayer {
                            compositingStrategy = CompositingStrategy.Offscreen
                            translationY = scrolled() * .4f
                        }
                        .drawWithContent {
                            drawContent()
                            if (narrow) drawRect(Brush.verticalGradient(.72f to Color.Black, 1f to Color.Transparent), blendMode = BlendMode.DstIn)
                        }
                        .graphicsLayer {
                            val size = 1.02f + .07f * time.value
                            scaleX = size
                            scaleY = size
                            translationY = -time.value * 10.dp.toPx()
                        },
                    first?.albumArtUri, first?.uri, cornerRadius = 0.dp, large = true
                )
                Box(Modifier.matchParentSize().drawBehind {
                    drawRect(Brush.verticalGradient(.0f to page.copy(alpha = .5f), .17f to page.copy(alpha = 0f)))
                    drawRect(Brush.verticalGradient(.5f to page.copy(alpha = 0f), .686f to page.copy(alpha = .55f), .825f to page, 1f to page))
                })
            }
            Column(
                Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(playlist.name, color = ink, fontSize = 26.7.sp, lineHeight = 32.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center,
                    maxLines = 2, overflow = TextOverflow.Ellipsis)
                val artists = remember(songs) { songs.map { it.artist.trim() }.filter { it.isNotEmpty() }.distinct() }
                if (artists.isNotEmpty()) {
                    Spacer(Modifier.height(2.dp))
                    Text(artists.take(3).joinToString(", ") + if (artists.size > 3) "…" else "", color = ink, fontSize = 24.7.sp.times(if (artists.size > 1) .76f else 1f),
                        lineHeight = 30.sp, textAlign = TextAlign.Center, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Spacer(Modifier.height(9.dp))
                val length = com.lormusic.app.beta190Text("%d ч %d мин|%d мин", "%d h %d min|%d min", "%d год %d хв|%d хв", "%d Std. %d Min.|%d Min.", "%d godz. %d min|%d min")
                val facts = remember(songs, strings) { albumFacts(songs, strings.tracksCountFormat, length) }
                Text(facts.joinToString("  ·  "), color = ink.copy(alpha = .7f), fontSize = 15.8.sp, fontWeight = FontWeight.Medium,
                    textAlign = TextAlign.Center, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.height(17.dp))
                Row(Modifier.fillMaxWidth().widthIn(max = 520.dp), horizontalArrangement = Arrangement.spacedBy(16.7.dp)) {
                    HeroButton(strings.playAction, Icons.Filled.PlayArrow, songs.isNotEmpty(), false, buttonGlass, onPlay)
                    HeroButton(strings.shuffle, Icons.Filled.Shuffle, songs.isNotEmpty(), shuffleOn, buttonGlass, onShuffle)
                }
            }
        }
    }
}

@Composable
private fun LocalWindowHeight() = with(androidx.compose.ui.platform.LocalDensity.current) {
    androidx.compose.ui.platform.LocalWindowInfo.current.containerSize.height.toDp()
}

/** "Rock · 2015 · 12 tracks · 48 min"; the genre and the year only when every track agrees on them. */
internal fun albumFacts(songs: List<Song>, tracks: String, length: String): List<String> = buildList {
    songs.map { it.genre.trim() }.distinct().singleOrNull()?.takeIf { it.isNotEmpty() }?.let(::add)
    songs.map { it.year.trim().take(4) }.distinct().singleOrNull()?.takeIf { it.isNotEmpty() }?.let(::add)
    add(tracks.format(songs.size))
    val minutes = songs.sumOf { it.durationMs.coerceAtLeast(0L) } / 60_000
    val (hours, short) = length.split('|')
    if (minutes > 0) add(if (minutes >= 60) hours.format(minutes / 60, minutes % 60) else short.format(minutes))
}

@Composable
private fun RowScope.HeroButton(label: String, icon: ImageVector, enabled: Boolean, active: Boolean,
    glass: @Composable (CornerBasedShape) -> Modifier, onClick: () -> Unit) {
    val shape = RoundedCornerShape(28.dp)
    val ink = if (active) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface
    Row(
        Modifier
            .weight(1f)
            .height(56.dp)
            .clip(shape)
            .then(if (active) Modifier.background(MaterialTheme.colorScheme.primary, shape) else glass(shape))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 12.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, Modifier.size(24.dp), tint = ink)
        Spacer(Modifier.width(6.dp))
        Text(label, color = ink, fontSize = 19.sp, fontWeight = FontWeight.Bold, maxLines = 1, modifier = Modifier.basicMarquee())
    }
}

/** A numbered track. Its artist is shown only where the tracks have different ones. */
@Composable
fun AlbumTrackRow(
    number: Int,
    song: Song,
    showArtist: Boolean,
    current: Boolean,
    playing: Boolean,
    actions: List<AlbumAction>,
    onClick: () -> Unit,
    badge: (@Composable () -> Unit)? = null,
) {
    val ink = MaterialTheme.colorScheme.onSurface
    val line = ink.copy(alpha = .16f)
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .drawBehind {
                drawRect(line, topLeft = androidx.compose.ui.geometry.Offset(48.dp.toPx(), size.height - 1f),
                    size = androidx.compose.ui.geometry.Size(size.width - 76.dp.toPx(), 1f))
            }
            .heightIn(min = 55.7.dp)
            .padding(start = 20.dp, end = 12.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.width(28.dp)) {
            if (current && playing) AnimatedEqualizerBars(Modifier.size(18.dp), MaterialTheme.colorScheme.primary)
            else Text("$number", color = if (current) MaterialTheme.colorScheme.primary else ink.copy(alpha = .5f),
                fontSize = if (number > 99) 14.sp else 19.sp, maxLines = 1)
        }
        Column(Modifier.weight(1f)) {
            Text(song.title, color = if (current) MaterialTheme.colorScheme.primary else ink, fontSize = 19.sp, letterSpacing = .01.sp,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (showArtist) Text(song.artist, color = ink.copy(alpha = .6f), fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        badge?.let { Spacer(Modifier.width(8.dp)); it() }
        AlbumMenu(actions, Modifier.size(44.dp))
    }
}

/** Three dots with a menu: the glass one when glass is on, the plain one otherwise. */
@Composable
fun AlbumMenu(actions: List<AlbumAction>, modifier: Modifier = Modifier) {
    val label = LocalStrings.current.actions
    val dots = @Composable { Icon(Icons.Filled.MoreHoriz, label, tint = MaterialTheme.colorScheme.onSurface) }
    if (LocalLiquidGlassEnabled.current && !LocalPureMaterialYou.current && isLiquidGlassSupported()) {
        LiquidMenuButton(
            items = actions.map { LiquidMenuItem(it.label, it.icon, it.destructive, onClick = it.run) },
            contentDescription = label, modifier = modifier, drawTriggerGlass = false,
        ) { Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { dots() } }
        return
    }
    var open by remember { mutableStateOf(false) }
    Box(modifier.clip(CircleShape).clickable { open = true }, contentAlignment = Alignment.Center) {
        dots()
        DropdownMenu(open, { open = false }, shape = RoundedCornerShape(20.dp)) {
            for (action in actions) DropdownMenuItem(
                text = { Text(action.label, color = if (action.destructive) MaterialTheme.colorScheme.error else Color.Unspecified) },
                leadingIcon = { Icon(action.icon, null) },
                onClick = { open = false; action.run() },
            )
        }
    }
}
