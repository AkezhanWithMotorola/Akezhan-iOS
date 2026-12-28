package com.lormusic.app.swiftui

import android.content.Context
import android.media.AudioManager
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.akezhan.screens.AkeHookApp
import com.akezhan.screens.Line
import com.akezhan.screens.Music
import com.akezhan.screens.Shelf
import com.akezhan.screens.Track
import com.akezhan.swift.SwiftArray
import com.lormusic.app.beta190Text
import com.lormusic.app.model.AppLanguage
import com.lormusic.app.model.RepeatMode
import com.lormusic.app.model.Song
import com.lormusic.app.ui.components.FullWindowDialog
import com.lormusic.app.ui.components.LocalDialogBottomInset
import com.lormusic.app.ui.components.LocalDialogTopInset
import com.lormusic.app.ui.components.coverFor
import com.lormusic.app.ui.theme.CoverColors
import com.lormusic.app.viewmodel.PlayerViewModel

/** The player of the app as the screens in Swift know it. Whatever they read here is snapshot state, so they follow it. */
internal class SwiftMusic(private val player: PlayerViewModel, context: Context, private val words: State<(Array<String>) -> String>) : Music {
    private val audio = context.getSystemService(AudioManager::class.java)
    private val known = HashMap<String, Song>(); private val made = HashMap<Song, Track>()
    var colours by mutableStateOf(0x6E6E78 to 0x2A2A32)
    private var typed by mutableStateOf(""); private var loud by mutableDoubleStateOf(level()); private var goes by mutableStateOf(com.lormusic.app.service.Suggestions.goesOn(context)); private var chosenSleep by mutableIntStateOf(0)

    fun song(id: String): Song? = known[id]
    private fun track(s: Song): Track = synchronized(made) { known[s.id] = s; made.getOrPut(s) { Track.makeIdTitleArtistAlbumSeconds(s.id, s.title, s.artist, s.album, s.durationMs / 1000.0) } }
    private fun tracks(all: List<Song>): SwiftArray<Track> { val seen = HashSet<String>(); return SwiftArray.from(all.filter { seen.add(it.id) }.map(::track)) }
    private fun <T> kept(f: () -> T) = derivedStateOf(f)
    private val songs = kept { val hidden = player.hiddenSongIds.value; tracks((player.allSongs.value + player.savedYtSongs.value + player.savedScSongs.value).filter { it.id !in hidden }) }
    private val loved = kept { val all = player.unifiedFavoriteIds.value + player.localFavoriteIds.value + player.ytFavoriteIds.value + player.scFavoriteIds.value; tracks((player.allSongs.value + player.savedYtSongs.value + player.savedScSongs.value).filter { it.id in all }) }
    private val recent = kept { val pool = (player.allSongs.value + player.savedYtSongs.value + player.savedScSongs.value + player.ytRecommendations.value).associateBy { it.id }; tracks(player.recentlyPlayedIds.value.mapNotNull { pool[it] }.take(24)) }
    private val shelves = kept { SwiftArray.from(player.ytRadioMixes.value.mapIndexed { i, (t, s) -> Shelf.makeIdTitleTracks("$i $t", t, tracks(s)) }) }
    private val queue = kept { tracks(player.queue.value) }
    private val lines = kept { SwiftArray.from(player.currentLyrics.value.filter { !it.isTranslation && it.timeStampMs > 0 }.mapIndexed { i, l -> Line.makeIdStartText(i.toLong(), l.timeStampMs / 1000.0, l.content) }) }
    private val found = kept { tracks(player.ytSearchResults.value) }

    override fun getSongs() = songs.value
    override fun getLoved() = loved.value
    override fun getRecent() = recent.value
    override fun getShelves() = shelves.value
    override fun getQueue() = queue.value
    override fun getLines() = lines.value
    override fun getFound() = found.value
    override fun getNow() = player.currentSong.value?.let(::track)
    override fun getIsPlaying() = player.isPlaying.value
    override fun getPosition() = player.positionMs.value / 1000.0
    override fun getLength() = player.durationMs.value / 1000.0
    override fun getLight() = colours.first.toLong()
    override fun getDeep() = colours.second.toLong()
    override fun getFormats(): SwiftArray<String> = SwiftArray.from(player.currentSong.value?.let(com.lormusic.app.data.AudioFormats::of).orEmpty())

    private fun level() = audio.getStreamVolume(AudioManager.STREAM_MUSIC).toDouble() / audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
    fun hear() { val v = level(); if (kotlin.math.abs(v - loud) > .6 / audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)) loud = v }
    override fun getVolume() = loud
    override fun setVolume(v: Double) { loud = v; val step = Math.round(v * audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)).toInt(); if (step != audio.getStreamVolume(AudioManager.STREAM_MUSIC)) runCatching { audio.setStreamVolume(AudioManager.STREAM_MUSIC, step, 0) } }
    override fun getSpeed() = Math.round(player.playbackSpeed.value * 100) / 100.0
    override fun setSpeed(v: Double) = player.setPlaybackSpeed(v.toFloat())
    override fun getShuffles() = player.shuffleOn.value
    override fun setShuffles(v: Boolean) { if (v != player.shuffleOn.value) player.toggleShuffle() }
    override fun getGoesOn() = goes
    override fun setGoesOn(v: Boolean) { goes = v; player.setGoesOn(v) }
    override fun getSnows() = player.dockSnow.value
    override fun setSnows(v: Boolean) = player.setDockSnow(v)
    override fun getSleep() = if (player.sleepTimerRemainingSec.value == null) 0L else chosenSleep.toLong()
    override fun setSleep(v: Long) { chosenSleep = v.toInt(); player.setSleepTimer(v.toInt().takeIf { it > 0 }) }
    override fun getRepeats() = when (player.repeatMode.value) { RepeatMode.OFF -> 0L; RepeatMode.ONE -> 1L; else -> 2L }

    override fun getQuery() = typed
    override fun setQuery(q: String) { typed = q; player.searchYtMusic(q) }
    override fun getIsSearching() = player.isSearchingYt.value

    override fun playFrom(track: Track, list: SwiftArray<Track>) { val all = list.toList().mapNotNull { known[it.id] }; val at = all.indexOfFirst { it.id == track.id }; if (at >= 0) player.setQueueAndPlay(all, at) }
    override fun toggle() = player.togglePlayPause()
    override fun next() = player.skipNext()
    override fun back() = player.skipPrevious()
    override fun seekTo(s: Double) = player.seekTo((s * 1000).toLong())
    override fun turnRepeat() = player.cycleRepeatMode()
    override fun likes(t: Track) = player.isFavorite(t.id)
    override fun like(t: Track) { known[t.id]?.let(player::toggleFavorite) }
    override fun playNext(t: Track) { known[t.id]?.let(player::playNextInQueue) }
    override fun leaveQueueAt(i: Long) = player.removeQueueItemAt(i.toInt())
    override fun say(ru: String, en: String, uk: String, de: String, pl: String) = words.value(arrayOf(ru, en, uk, de, pl))
}

/** The app as written in Swift, over the whole window. */
@Composable
internal fun SwiftDialog(player: PlayerViewModel, close: () -> Unit) = FullWindowDialog(onDismissRequest = close, whole = true) { SwiftApp(player, LocalDialogTopInset.current, LocalDialogBottomInset.current, close) }

@Composable
internal fun SwiftApp(player: PlayerViewModel, top: androidx.compose.ui.unit.Dp, bottom: androidx.compose.ui.unit.Dp, close: () -> Unit) {
    val context = LocalContext.current; val strings = com.lormusic.app.model.LocalStrings.current
    val words = rememberUpdatedState { w: Array<String> -> com.lormusic.app.beta190Say(strings, w[0], w[1], w[2], w[3], w[4]) }
    val music = remember { connect(context); SwiftMusic(player, context, words) }
    val now = player.currentSong.value
    LaunchedEffect(now?.id, now?.albumArtUri) { if (now != null) { val c = CoverColors.of(context, now); music.colours = (c.toArgb() and 0xFFFFFF) to (androidx.compose.ui.graphics.lerp(c, Color.Black, .55f).toArgb() and 0xFFFFFF) } }
    LaunchedEffect(now?.id) { if (now != null) com.lormusic.app.data.AudioFormats.learn(context, now) }
    LaunchedEffect(Unit) { while (true) { music.hear(); kotlinx.coroutines.delay(700) } }
    val app = remember(music) { AkeHookApp.makeMusic(music) }
    val scope = rememberCoroutineScope()
    SwiftUi(app, MaterialTheme.colorScheme.background.luminance() < .5f, Modifier.fillMaxSize(), top, bottom, close, word = { phoneWord(strings, it) }) { name, px, ready -> music.song(name)?.let { coverFor(context, scope, it, px, ready) } }
}

private fun phoneWord(strings: com.lormusic.app.model.AppStrings, name: String) = when (name) {
    "back" -> com.lormusic.app.beta190Say(strings, "Назад", "Back", "Назад", "Zurück", "Wstecz")
    "cancel" -> com.lormusic.app.beta190Say(strings, "Отмена", "Cancel", "Скасувати", "Abbrechen", "Anuluj")
    "delete" -> com.lormusic.app.beta190Say(strings, "Удалить", "Delete", "Видалити", "Löschen", "Usuń")
    "copy" -> com.lormusic.app.beta190Say(strings, "Скопировать", "Copy", "Копіювати", "Kopieren", "Kopiuj")
    "cut" -> com.lormusic.app.beta190Say(strings, "Вырезать", "Cut", "Вирізати", "Ausschneiden", "Wytnij")
    else -> com.lormusic.app.beta190Say(strings, "Вставить", "Paste", "Вставити", "Einsetzen", "Wklej")
}

/** The way there, on the page of settings. */
@Composable
internal fun SwiftCard(open: () -> Unit) = Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(Brush.linearGradient(listOf(Color(0xFFFF9A2E), Color(0xFFF05138), Color(0xFFD9235B)))).clickable(onClick = open).padding(horizontal = 18.dp, vertical = 14.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
    Column(Modifier.weight(1f)) {
        Text(beta190Text("Интерфейс iOS", "iOS interface", "Інтерфейс iOS", "iOS-Oberfläche", "Interfejs iOS"), color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
        Text(beta190Text("Рисует сам Swift, переведённый в Java", "Drawn by Swift itself, translated to Java", "Малює сам Swift, перекладений на Java", "Von Swift selbst gezeichnet, in Java übersetzt", "Rysuje sam Swift, przetłumaczony na Javę"), color = Color.White.copy(alpha = .8f), fontSize = 14.sp)
    }
    Icon(androidx.compose.material.icons.Icons.Rounded.Code, null, Modifier.size(34.dp), tint = Color.White)
}
