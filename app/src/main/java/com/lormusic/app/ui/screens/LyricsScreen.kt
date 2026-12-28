package com.lormusic.app.ui.screens

import com.lormusic.app.ui.components.SmoothOutlinedTextField
import androidx.compose.material3.Slider

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import com.lormusic.app.Haptic
import com.lormusic.app.haptic
import androidx.collection.LruCache
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.unit.toSize
import com.lormusic.app.ui.components.beneath
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import com.lormusic.app.ui.components.LiveSpectrum
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import com.lormusic.app.ui.components.parallax
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lormusic.app.data.SoundCloudRepository
import com.lormusic.app.data.YouTubeMusicRepository
import com.lormusic.app.model.AppStrings
import com.lormusic.app.model.LyricLine
import com.lormusic.app.model.PlaybackContext
import com.lormusic.app.model.PlaybackContextType
import com.lormusic.app.model.Playlist
import com.lormusic.app.model.RepeatMode
import com.lormusic.app.model.Song
import com.lormusic.app.model.LocalStrings
import com.lormusic.app.ui.components.*
import com.lormusic.app.ui.components.backdrop.backdrops.layerBackdrop
import com.lormusic.app.ui.components.backdrop.backdrops.rememberLayerBackdrop
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.hazeSource
import com.kyant.backdrop.backdrops.layerBackdrop as playerLayerBackdrop

import io.github.ntvien.liquidglass.liquidGlass as modernLiquidGlass

import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material.icons.rounded.FastRewind
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow

private enum class LyricsDisplayMode {
    SYNCED,
    PLAIN
}

/** The place in the song between two reports of the player, which come ten times a second: it runs on evenly and is only pulled towards what is reported. */
@Stable
internal class SongClock(first: Long) {
    var now by mutableLongStateOf(first); private set
    private var exact = first.toDouble()
    private var told = first
    private var since = 0.0

    fun tell(position: Long) { if (position != told) { told = position; since = 0.0 } }
    fun move(milliseconds: Double, speed: Float) {
        since += milliseconds
        // The player has stopped to load: nobody sings meanwhile.
        if (since > 600) return
        val real = told + since * speed; exact += milliseconds * speed
        val off = real - exact
        exact = if (off > 350 || off < -350) real else exact + off * (milliseconds / 260).coerceAtMost(1.0)
        now = exact.toLong()
    }
    fun rest() { exact = told.toDouble(); since = 0.0; now = told }
}

/** A clock which hears of every new place without waking the page up. */
@Composable
internal fun rememberSongClock(song: Any?, position: () -> Long): SongClock {
    val ask by rememberUpdatedState(position)
    val clock = remember(song) { SongClock(androidx.compose.runtime.snapshots.Snapshot.withoutReadObservation(position)) }
    LaunchedEffect(clock) { androidx.compose.runtime.snapshotFlow { ask() }.collect(clock::tell) }
    return clock
}

/**
 * The lyrics on the whole screen, over the living colours of the cover. In the hand the song stands above them; on a wide screen the cover and the controls stand beside them.
 */
@Composable
internal fun LyricsScreen(
    song: Song,
    isPlaying: Boolean,
    position: () -> Long,
    durationMs: Long,
    speed: Float,
    sourceLyrics: List<LyricLine>,
    isLoading: Boolean,
    accentColor: Color,
    enableBlur: Boolean = true,
    useLiquidGlass: Boolean = false,
    onTogglePlay: () -> Unit,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onSeekToLine: (Long) -> Unit,
    onRefresh: () -> Unit,
    onShown: () -> Unit = {},
    onTranslate: (() -> Unit)? = null,
    onBackToCover: () -> Unit,
    cover: @Composable (Modifier) -> Unit,
) {
    LaunchedEffect(song.id, sourceLyrics, com.lormusic.app.data.LyricWords.state) { onShown() }
    val lyrics = remember(sourceLyrics, durationMs) {
        if (sourceLyrics.none { it.timeStampMs > 0L }) return@remember sourceLyrics
        buildList {
            sourceLyrics.forEachIndexed { index, line ->
                add(line)
                if (!line.isInstrumental && !line.isTranslation) {
                    val next = ((index + 1) until sourceLyrics.size)
                        .firstOrNull { !sourceLyrics[it].isTranslation }?.let(sourceLyrics::get)
                    val boundary = next?.timeStampMs ?: durationMs
                    val finalCue = line.timedSpans.lastOrNull()
                    // LRC timestamps only mark the start of a line. Estimate its sung
                    // duration conservatively so ordinary spacing does not add dots.
                    val end = finalCue?.endTimeMs?.takeIf { it > line.timeStampMs }
                        ?: finalCue?.let { it.timeMs + 600L }
                        ?: next?.let {
                            val words = line.content.split(Regex("\\s+")).count(String::isNotBlank)
                            line.timeStampMs + (words * 420L + 700L).coerceIn(2400L, 8500L)
                        }
                    val minimumGap = if (finalCue == null) 3200L else 1600L
                    if (end != null && next?.isInstrumental != true && boundary - end >= minimumGap &&
                        (next != null || finalCue != null)) {
                        add(LyricLine(timeStampMs = end, isInstrumental = true))
                    }
                }
            }
        }.sortedBy { it.timeStampMs }
    }
    var displayMode by remember { mutableStateOf(LyricsDisplayMode.SYNCED) }
    val strings = LocalStrings.current
    val context = LocalContext.current
    val view = LocalView.current
    val lyricsHazeState = remember { HazeState() }
    val lyricsModernBackdrop = com.kyant.backdrop.backdrops.rememberLayerBackdrop()
    val lyricsGlassBackdrops = remember(lyricsModernBackdrop) {
        val source = com.lormusic.app.ui.components.NtBackdropAdapter(lyricsModernBackdrop)
        io.github.ntvien.liquidglass.GlassBackdrops(source, source, samplesContent = true)
    }
    val lyricsBackdrop = rememberLayerBackdrop(onDraw = {
        drawRect(Color.Black)
        drawContent()
    })
    val timed = remember(lyrics) { lyrics.any { it.timeStampMs > 0L } }
    val synced = timed && displayMode == LyricsDisplayMode.SYNCED

    val clock = rememberSongClock(song.id, position)
    LaunchedEffect(clock, isPlaying, synced, speed) {
        if (!isPlaying || !synced) { clock.rest(); return@LaunchedEffect }
        var last = withFrameNanos { it }
        while (true) withFrameNanos { clock.move((it - last) / 1e6, speed); last = it }
    }
    LaunchedEffect(clock, isPlaying) { if (!isPlaying) androidx.compose.runtime.snapshotFlow { position() }.collect { clock.tell(it); clock.rest() } }
    // A line comes to its place a moment before it is sung.
    val active by remember(lyrics, timed, clock) { derivedStateOf { if (!timed) -1 else lyrics.indexOfLast { !it.isTranslation && it.timeStampMs <= clock.now + 220L } } }

    // The buttons leave when nobody needs them, and come back with a touch.
    var touches by remember { mutableIntStateOf(0) }
    var chrome by remember { mutableStateOf(true) }
    var showSourceMenu by remember { mutableStateOf(false) }
    LaunchedEffect(touches, isPlaying, synced, showSourceMenu, isLoading) { chrome = true; if (isPlaying && synced && !showSourceMenu && !isLoading) { kotlinx.coroutines.delay(4500); chrome = false } }
    val shownChrome by animateFloatAsState(if (chrome) 1f else 0f, tween(if (chrome) 220 else 520), label = "lyricsChrome")

    val light = MaterialTheme.colorScheme
    // The cover makes the colours here, so the letters are white in every theme.
    val scheme = remember(light, accentColor) { darkColorScheme(primary = accentColor, onPrimary = getContrastingContentColor(accentColor), background = Color(0xFF0C0C0F), surface = Color(0xFF1B1B20), surfaceVariant = Color(0xFF34343B), onSurface = Color.White, onBackground = Color.White, onSurfaceVariant = Color.White.copy(alpha = .8f), secondaryContainer = Color.White.copy(alpha = .2f), onSecondaryContainer = Color.White) }
    val shape = com.lormusic.app.ui.components.screenShape()
    MaterialTheme(colorScheme = scheme, typography = MaterialTheme.typography, shapes = MaterialTheme.shapes) {
        CompositionLocalProvider(LocalContentColor provides Color.White) {
            Box(Modifier.fillMaxSize().background(Color.Black)) {
                Box(
                    Modifier.fillMaxSize().hazeSource(state = lyricsHazeState).then(
                        if (useLiquidGlass && isLiquidGlassSupported()) Modifier.layerBackdrop(lyricsBackdrop).playerLayerBackdrop(lyricsModernBackdrop) else Modifier
                    )
                ) {
                    com.lormusic.app.ui.components.LivingArtwork(song, isPlaying, Modifier.matchParentSize())
                    @Composable
                    fun Words(modifier: Modifier) {
                        val look = remember(shape) { when {
                            shape.low -> com.lormusic.app.ui.components.LyricLook(25.sp, 16.sp, .2f)
                            shape.sideBySide -> com.lormusic.app.ui.components.LyricLook(37.sp, 22.sp, .22f)
                            else -> com.lormusic.app.ui.components.LyricLook(33.sp, 19.sp, .16f)
                        } }
                        when {
                            isLoading -> Column(modifier, verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                                ExpressiveLoadingIndicator(size = 58.dp, color = Color.White)
                                Spacer(Modifier.height(14.dp))
                                Text(strings.searchingLyrics, style = MaterialTheme.typography.bodyMedium, color = Color.White.copy(alpha = .7f))
                            }
                            lyrics.isEmpty() -> Column(modifier.padding(24.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                                Icon(Icons.Filled.Lyrics, null, tint = Color.White.copy(alpha = .45f), modifier = Modifier.size(48.dp))
                                Spacer(Modifier.height(12.dp))
                                Text(strings.lyricsNotFound, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center, color = Color.White.copy(alpha = .8f))
                                Spacer(Modifier.height(14.dp))
                                FilledTonalButton(onClick = onRefresh) { Icon(Icons.Filled.Refresh, contentDescription = null); Spacer(Modifier.width(6.dp)); Text(strings.retrySearch) }
                            }
                            synced -> com.lormusic.app.ui.components.RunningLyrics(lyrics, active, { clock.now }, isPlaying, look, onSeekToLine, { touches++ }, modifier, mist = enableBlur, length = durationMs)
                            else -> {
                                val plain = remember(lyrics) { lyrics.filter { !it.isInstrumental } }
                                LazyColumn(modifier.pointerInput(Unit) { detectTapGestures { touches++ } }, contentPadding = PaddingValues(start = 26.dp, end = 26.dp, top = 28.dp, bottom = 150.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                    items(plain) { line ->
                                        Text(line.content, style = MaterialTheme.typography.headlineSmall, fontSize = if (line.isTranslation) look.small else 24.sp, lineHeight = if (line.isTranslation) 25.sp else 31.sp, fontWeight = FontWeight.Bold, color = Color.White.copy(alpha = if (line.isTranslation) .6f else .92f),
                                            textAlign = if (line.second) TextAlign.End else TextAlign.Start, modifier = Modifier.fillMaxWidth())
                                    }
                                }
                            }
                        }
                    }

                    if (shape.sideBySide) Row(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().displayCutoutPadding()) {
                        Beside(song, isPlaying, position, durationMs, shape.low, onTogglePlay, onPrevious, onNext, onSeekToLine, onBackToCover, cover, Modifier.weight(if (shape.low) .38f else .42f).fillMaxHeight())
                        Words(Modifier.weight(if (shape.low) .62f else .58f).fillMaxHeight())
                    } else Column(Modifier.fillMaxSize().statusBarsPadding()) {
                        Above(song, isPlaying, position, durationMs, onTogglePlay, onPrevious, onNext, onSeekToLine, onBackToCover, cover)
                        Words(Modifier.weight(1f).fillMaxWidth())
                    }
                }

                if (showSourceMenu) Box(Modifier.fillMaxSize().pointerInput(Unit) { detectTapGestures { showSourceMenu = false } })
                if (shownChrome > .01f && !isLoading) CompositionLocalProvider(
                    io.github.ntvien.liquidglass.LocalGlassBackdrops provides lyricsGlassBackdrops,
                    com.lormusic.app.ui.components.LocalModernBackdrop provides lyricsModernBackdrop,
                    LocalAppBackdrop provides lyricsBackdrop,
                    LocalLiquidGlassEnabled provides useLiquidGlass
                ) {
                    Column(
                        Modifier.align(Alignment.BottomEnd).fillMaxWidth(if (shape.low) .62f else if (shape.sideBySide) .58f else 1f).navigationBarsPadding()
                            .graphicsLayer { alpha = shownChrome; translationY = (1f - shownChrome) * 24.dp.toPx() }.padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp), horizontalAlignment = Alignment.End
                    ) {
                        LyricsSource(song, showSourceMenu, { showSourceMenu = it }, onRefresh, lyricsHazeState, enableBlur, useLiquidGlass)
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    val isPlainMode = displayMode == LyricsDisplayMode.PLAIN
                            Box(
                                modifier = Modifier
                                    .size(46.dp)
                                    .lyricsGlassBubble(
                                        shape = CircleShape,
                                        hazeState = lyricsHazeState,
                                        enableBlur = enableBlur,
                                        isLiquidGlass = useLiquidGlass
                                    )
                                    .clickable {
                                        view.haptic(Haptic.TAP)
                                        if (isPlainMode) {
                                            val plainText = lyrics
                                                .filter { !it.isInstrumental && !it.isTranslation && it.content.isNotBlank() }
                                                .joinToString("\n") { it.content }
                                            if (plainText.isNotBlank()) {
                                                val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                                clipboard?.setPrimaryClip(ClipData.newPlainText("${song.artist} - ${song.title}", plainText))
                                                com.lormusic.app.Toasts.done(context, strings.lyricsCopied)
                                            }
                                        } else {
                                            onRefresh()
                                        }
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = if (isPlainMode) Icons.Filled.ContentCopy else Icons.Filled.Refresh,
                                    contentDescription = if (isPlainMode) strings.copyLyrics else strings.refreshLyrics,
                                    tint = MaterialTheme.colorScheme.onSurface
                                )
                            }
        
                            if (onTranslate != null) {
                                val hasTranslations = lyrics.any { it.isTranslation }
                                Box(
                                    modifier = Modifier
                                        .size(46.dp)
                                        .lyricsGlassBubble(
                                            shape = CircleShape,
                                            hazeState = lyricsHazeState,
                                            enableBlur = enableBlur,
                                            isLiquidGlass = useLiquidGlass
                                        )
                                        .clickable { onTranslate() },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Translate,
                                        contentDescription = strings.translateLyrics,
                                        tint = if (hasTranslations) accentColor else MaterialTheme.colorScheme.onSurface
                                    )
                                }
                            }
        
                            val syncedSelected = displayMode == LyricsDisplayMode.SYNCED
                            val animatedBias by animateFloatAsState(
                                targetValue = if (syncedSelected) -1f else 1f,
                                animationSpec = spring(dampingRatio = 0.8f, stiffness = Spring.StiffnessMediumLow),
                                label = "lyricsPillBias"
                            )
        
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(46.dp)
                                    .lyricsGlassBubble(
                                        shape = CircleShape,
                                        hazeState = lyricsHazeState,
                                        enableBlur = enableBlur,
                                        isLiquidGlass = useLiquidGlass
                                    )
                                    .padding(3.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth(0.5f)
                                        .fillMaxHeight()
                                        .align(BiasAlignment(animatedBias, 0f))
                                        .clip(CircleShape)
                                        .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.85f))
                                )
        
                                Row(
                                    modifier = Modifier.fillMaxSize(),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .fillMaxHeight()
                                            .clip(CircleShape)
                                            .clickable { displayMode = LyricsDisplayMode.SYNCED },
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = strings.syncedLyrics, maxLines = 1, softWrap = false,
                                            style = MaterialTheme.typography.labelLarge,
                                            fontWeight = FontWeight.Bold,
                                            color = if (syncedSelected) MaterialTheme.colorScheme.surface
                                            else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.75f)
                                        )
                                    }
        
                                    Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .fillMaxHeight()
                                            .clip(CircleShape)
                                            .clickable { displayMode = LyricsDisplayMode.PLAIN },
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = strings.plainLyrics, maxLines = 1, softWrap = false,
                                            style = MaterialTheme.typography.labelLarge,
                                            fontWeight = FontWeight.Bold,
                                            color = if (!syncedSelected) MaterialTheme.colorScheme.surface
                                            else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.75f)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Where the lyrics come from, and the choice of another place. */
@Composable
private fun LyricsSource(song: Song, showSourceMenu: Boolean, show: (Boolean) -> Unit, onRefresh: () -> Unit, lyricsHazeState: HazeState, enableBlur: Boolean, useLiquidGlass: Boolean) {
    val strings = LocalStrings.current
    val context = LocalContext.current
    val view = LocalView.current
    val currentLyricsSource by com.lormusic.app.data.LyricsRepository.preferredSource
    val resolvedSource by com.lormusic.app.data.LyricsRepository.resolvedSource
    val availableSources by com.lormusic.app.data.LyricsRepository.availableSources

    LaunchedEffect(song.id) {
        com.lormusic.app.data.LyricsRepository.probeAvailableSources(context, song)
    }

    val activeDisplaySource = resolvedSource
        ?: currentLyricsSource.takeIf { it != com.lormusic.app.data.LyricsSource.AUTO }
    val sourcePrefix = when (strings) {
        com.lormusic.app.model.StringsRu, com.lormusic.app.model.StringsRandom -> "Источник"
        com.lormusic.app.model.StringsKk -> "Дереккөз"
        com.lormusic.app.model.StringsUk -> "Джерело"
        com.lormusic.app.model.StringsDe -> "Quelle"
        com.lormusic.app.model.StringsPl -> "Źródło"
        else -> "Source"
    }


    if (availableSources.isEmpty() && activeDisplaySource == null) return
    val menuItems = availableSources.ifEmpty { listOfNotNull(activeDisplaySource) }
    Column(horizontalAlignment = Alignment.End) {
        AnimatedVisibility(
            visible = showSourceMenu,
            enter = fadeIn(tween(150)) + scaleIn(initialScale = 0.92f, animationSpec = tween(150)),
            exit = fadeOut(tween(120)) + scaleOut(targetScale = 0.92f, animationSpec = tween(120))
        ) {
            Column(
                modifier = Modifier
                    .padding(bottom = 6.dp)
                    .widthIn(min = 165.dp, max = 210.dp)
                    .lyricsGlassBubble(
                        shape = RoundedCornerShape(20.dp),
                        hazeState = lyricsHazeState,
                        enableBlur = enableBlur,
                        isLiquidGlass = useLiquidGlass
                    )
                    .padding(vertical = 6.dp)
            ) {
                menuItems.forEach { src ->
                    val isCurrent = src == activeDisplaySource
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                show(false)
                                com.lormusic.app.data.LyricsRepository.preferredSource.value = src
                                onRefresh()
                            }
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = src.label,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Normal,
                            color = if (isCurrent) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.82f),
                            modifier = Modifier.weight(1f)
                        )
                        if (isCurrent) {
                            Icon(
                                imageVector = Icons.Filled.Check,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }
            }
        }
        Row(
            modifier = Modifier
                .height(34.dp)
                .lyricsGlassBubble(
                    shape = CircleShape,
                    hazeState = lyricsHazeState,
                    enableBlur = enableBlur,
                    isLiquidGlass = useLiquidGlass
                )
                .clickable {
                    view.haptic(Haptic.TAP)
                    show(!showSourceMenu)
                }
                .padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = "$sourcePrefix: ",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f)
            )
            Text(
                text = (activeDisplaySource?.label ?: menuItems.first().label) + when (song.id) {
                    com.lormusic.app.data.LyricWords.working -> com.lormusic.app.beta190Text(" · ИИ слушает…", " · AI is listening…", " · ШІ слухає…", " · KI hört zu…", " · AI słucha…")
                    in com.lormusic.app.data.LyricWords.done -> com.lormusic.app.beta190Text(" · ИИ", " · AI", " · ШІ", " · KI", " · AI")
                    else -> ""
                },
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )
            Icon(
                imageVector = Icons.Filled.KeyboardArrowDown,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.8f),
                modifier = Modifier.size(16.dp)
            )
        }
    }
}

/** The song over its lyrics, small. */
@Composable
private fun Above(song: Song, isPlaying: Boolean, position: () -> Long, durationMs: Long, onTogglePlay: () -> Unit, onPrevious: () -> Unit, onNext: () -> Unit, onSeek: (Long) -> Unit, onBack: () -> Unit, cover: @Composable (Modifier) -> Unit) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 26.dp)) {
        Handle(onBack, Modifier.align(Alignment.CenterHorizontally))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Row(Modifier.weight(1f).clip(RoundedCornerShape(14.dp)).clickable(onClick = onBack), verticalAlignment = Alignment.CenterVertically) {
                cover(Modifier.size(60.dp).clip(RoundedCornerShape(10.dp)))
                Spacer(Modifier.width(14.dp))
                Titles(song, false, Modifier.weight(1f))
            }
            Controls(isPlaying, 27.dp, 34.dp, onTogglePlay, onPrevious, onNext)
        }
        SeekLine(position, durationMs, onSeek, Modifier.fillMaxWidth().padding(top = 4.dp))
    }
}

/** The cover and the controls beside the lyrics. */
@Composable
private fun Beside(song: Song, isPlaying: Boolean, position: () -> Long, durationMs: Long, low: Boolean, onTogglePlay: () -> Unit, onPrevious: () -> Unit, onNext: () -> Unit, onSeek: (Long) -> Unit, onBack: () -> Unit, cover: @Composable (Modifier) -> Unit, modifier: Modifier) {
    val swell by animateFloatAsState(if (isPlaying) 1f else .9f, spring(.62f, 180f), label = "lyricsCover")
    Column(modifier.padding(start = if (low) 26.dp else 44.dp, end = if (low) 10.dp else 24.dp, bottom = 14.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Handle(onBack)
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
            val side = minOf(maxWidth, maxHeight)
            cover(Modifier.size(side).graphicsLayer { scaleX = swell; scaleY = swell }.clip(RoundedCornerShape(if (low) 12.dp else 16.dp)).clickable(onClick = onBack))
        }
        Spacer(Modifier.height(if (low) 8.dp else 20.dp))
        Titles(song, !low, Modifier.fillMaxWidth())
        SeekLine(position, durationMs, onSeek, Modifier.fillMaxWidth().padding(top = 6.dp), times = !low)
        Controls(isPlaying, if (low) 30.dp else 40.dp, if (low) 38.dp else 54.dp, onTogglePlay, onPrevious, onNext, if (low) 14.dp else 34.dp)
    }
}

@Composable
private fun Handle(onBack: () -> Unit, modifier: Modifier = Modifier) =
    Box(modifier.clickable(remember { androidx.compose.foundation.interaction.MutableInteractionSource() }, null, onClick = onBack).padding(horizontal = 40.dp, vertical = 10.dp).size(38.dp, 5.dp).clip(CircleShape).background(Color.White.copy(alpha = .42f)))

@Composable
private fun Titles(song: Song, large: Boolean, modifier: Modifier) = Column(modifier) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(song.title, style = if (large) MaterialTheme.typography.titleLarge else MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = Color.White, maxLines = 1, modifier = Modifier.weight(1f, fill = false).basicMarquee(iterations = Int.MAX_VALUE))
        ExplicitBadge(song, if (large) 18.dp else 15.dp, Color.White.copy(alpha = .6f), ask = true)
    }
    Text(song.artist, style = if (large) MaterialTheme.typography.titleMedium else MaterialTheme.typography.bodyMedium, color = Color.White.copy(alpha = .62f), maxLines = 1, overflow = TextOverflow.Ellipsis)
}

@Composable
private fun Controls(isPlaying: Boolean, small: androidx.compose.ui.unit.Dp, large: androidx.compose.ui.unit.Dp, onTogglePlay: () -> Unit, onPrevious: () -> Unit, onNext: () -> Unit, apart: androidx.compose.ui.unit.Dp = 0.dp) {
    val strings = LocalStrings.current
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(apart)) {
        IconButton(onPrevious, Modifier.size(small + 14.dp)) { Icon(Icons.Rounded.FastRewind, strings.previousTrack, tint = Color.White, modifier = Modifier.size(small)) }
        IconButton(onTogglePlay, Modifier.size(large + 12.dp)) {
            AnimatedContent(isPlaying, transitionSpec = { (scaleIn(spring(.6f, 500f), .5f) + fadeIn(tween(120))).togetherWith(scaleOut(tween(120), .5f) + fadeOut(tween(100))) }, label = "lyricsPlay") { on ->
                Icon(if (on) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, com.lormusic.app.beta190Text("Воспроизведение или пауза", "Play or pause", "Відтворення або пауза", "Wiedergabe oder Pause", "Odtwarzanie lub pauza"), tint = Color.White, modifier = Modifier.size(large))
            }
        }
        IconButton(onNext, Modifier.size(small + 14.dp)) { Icon(Icons.Rounded.FastForward, strings.nextTrack, tint = Color.White, modifier = Modifier.size(small)) }
    }
}

/** A thin line which grows under the finger. */
@Composable
private fun SeekLine(position: () -> Long, durationMs: Long, onSeek: (Long) -> Unit, modifier: Modifier, times: Boolean = false) {
    var held by remember { mutableStateOf<Float?>(null) }
    val thick by animateFloatAsState(if (held != null) 1f else 0f, spring(.8f, 500f), label = "seekLine")
    val length = durationMs.coerceAtLeast(1)
    val seek by rememberUpdatedState(onSeek); val whole by rememberUpdatedState(length)
    Column(modifier) {
        androidx.compose.foundation.Canvas(Modifier.fillMaxWidth().height(24.dp).pointerInput(Unit) {
            detectTapGestures { seek((it.x / size.width * whole).toLong().coerceIn(0, whole)) }
        }.pointerInput(Unit) {
            detectHorizontalDragGestures({ held = (it.x / size.width).coerceIn(0f, 1f) }, { held?.let { p -> seek((p * whole).toLong()) }; held = null }, { held = null }) { change, by -> change.consume(); held = ((held ?: 0f) + by / size.width).coerceIn(0f, 1f) }
        }) {
            val high = (4 + 5 * thick).dp.toPx(); val at = held ?: (position() / length.toFloat()).coerceIn(0f, 1f); val top = (size.height - high) / 2; val round = androidx.compose.ui.geometry.CornerRadius(high / 2)
            clipPath(androidx.compose.ui.graphics.Path().apply { addRoundRect(androidx.compose.ui.geometry.RoundRect(0f, top, size.width, top + high, round)) }) {
                drawRect(Color.White.copy(alpha = .22f)); drawRect(Color.White.copy(alpha = .7f + .3f * thick), size = androidx.compose.ui.geometry.Size(size.width * at, size.height))
            }
        }
        if (times) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            // Whole seconds: the numbers do not have to be written anew ten times in each of them.
            val second by remember(length, position) { derivedStateOf { (held?.let { (it * length).toLong() } ?: position()) / 1000 } }
            val at = second * 1000
            fun written(ms: Long) = "%d:%02d".format(ms / 60000, ms / 1000 % 60)
            Text(written(at), style = MaterialTheme.typography.labelMedium, color = Color.White.copy(alpha = .55f)); Text("-" + written((length - at).coerceAtLeast(0)), style = MaterialTheme.typography.labelMedium, color = Color.White.copy(alpha = .55f))
        }
    }
}
