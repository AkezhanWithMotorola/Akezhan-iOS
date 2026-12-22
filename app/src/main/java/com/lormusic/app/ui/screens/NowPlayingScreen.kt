package com.lormusic.app.ui.screens

import com.lormusic.app.ui.components.BlurredAlertDialog as AlertDialog
import androidx.compose.material3.Slider

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.view.HapticFeedbackConstants
import android.widget.Toast
import com.lormusic.app.ui.components.PreviewBackHandler as BackHandler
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
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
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

private enum class LyricsDisplayMode {
    SYNCED,
    PLAIN
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NowPlayingScreen(
    song: Song,
    isPlaying: Boolean,
    isFavorite: Boolean,
    positionMs: Long,
    durationMs: Long,
    shuffleOn: Boolean,
    repeatMode: RepeatMode,
    playbackSpeed: Float = 1.0f,
    sleepTimerRemainingSec: Int?,
    queue: List<Song>,
    lyrics: List<LyricLine>,
    isLoadingLyrics: Boolean,
    useSquigglySlider: Boolean,
    useAlbumArtGradient: Boolean = false,
    useDynamicPlayerColors: Boolean = true,
    enableSwipe: Boolean = true,
    enableBlur: Boolean = true,
    useLiquidGlass: Boolean = false,
    betaDynamicPlaybackContext: Boolean = true,
    playbackContext: PlaybackContext? = null,
    playlists: List<Playlist> = emptyList(),
    isDownloading: Boolean = false,
    downloadProgressFraction: Float = 0f,
    onDownloadTrack: (() -> Unit)? = null,
    onTogglePlay: () -> Unit,
    onNext: () -> Unit,
    onPrevious: () -> Unit,
    onSeek: (Long) -> Unit,
    onToggleShuffle: () -> Unit,
    onCycleRepeat: () -> Unit,
    onToggleFavorite: () -> Unit,
    onCycleSpeed: () -> Unit = {},
    onAddToPlaylist: (String, Song) -> Unit = { _, _ -> },
    onRemoveFromPlaylist: (String, String) -> Unit = { _, _ -> },
    onCreatePlaylist: (String) -> Unit = {},
    onSelectSleepTimer: (Int?) -> Unit,
    onPlayFromQueue: (Int) -> Unit,
    onRemoveFromQueue: (Int) -> Unit,
    onRefreshLyrics: () -> Unit,
    onOpenSongActions: () -> Unit,
    onOpenTagEditor: () -> Unit,
    onOpenArtistProfile: ((String) -> Unit)? = null,
    onTranslateLyrics: (() -> Unit)? = null,
    onSelectAudioDevice: ((android.media.AudioDeviceInfo?) -> Unit)? = null,
    onClose: () -> Unit
) {
    val view = LocalView.current
    val context = LocalContext.current
    val strings = LocalStrings.current
    val ytShareUrl = remember(song) { YouTubeMusicRepository.getShareUrl(song) }
    val scShareUrl = remember(song) { SoundCloudRepository.getShareUrl(song) }
    val shareUrl = ytShareUrl ?: scShareUrl
    var showLyrics by remember { mutableStateOf(false) }

    BackHandler {
        if (showLyrics) {
            showLyrics = false
        } else {
            onClose()
        }
    }

    var isDraggingSlider by remember { mutableStateOf(false) }
    var sliderDragValue by remember { mutableFloatStateOf(0f) }
    var showQueueSheet by remember { mutableStateOf(false) }
    var showSleepDialog by remember { mutableStateOf(false) }
    var showAddToPlaylistSheet by remember { mutableStateOf(false) }
    var showAudioOutputSheet by remember { mutableStateOf(false) }

    val accentColor = MaterialTheme.colorScheme.primary

    val effectiveDuration = (if (durationMs > 0) durationMs else song.durationMs).coerceAtLeast(1000L)
    val currentSliderValue = if (isDraggingSlider) {
        sliderDragValue
    } else {
        positionMs.toFloat().coerceIn(0f, effectiveDuration.toFloat())
    }

    val coverScale by animateFloatAsState(
        targetValue = if (isPlaying) 1.0f else 0.93f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessLow),
        label = "coverScale"
    )

    val activeLyricLine = remember(lyrics, positionMs) {
        if (lyrics.isEmpty()) null
        else {
            val hasSynced = lyrics.any { it.timeStampMs > 0L }
            if (!hasSynced) {
                lyrics.firstOrNull { !it.isTranslation }
            } else {
                lyrics.lastOrNull { !it.isTranslation && it.timeStampMs <= positionMs + 180L }
                    ?: LyricLine(timeStampMs = 0L, content = "...", isInstrumental = true)
            }
        }
    }

    val artworkColors = rememberAlbumArtGradient(song, useAlbumArtGradient || useDynamicPlayerColors, accentColor)
    val cachedDominant = remember(song.id, song.albumArtUri, artworkColors) {
        coverAccentCache.get(song.id) ?: artworkColors.firstOrNull()?.copy(alpha = 1.0f) ?: accentColor
    }
    val effectiveAccentColor = if (useDynamicPlayerColors) ensureReadableAccent(cachedDominant) else accentColor
    val playButtonContentColor = if (useDynamicPlayerColors) getContrastingContentColor(effectiveAccentColor) else MaterialTheme.colorScheme.onPrimary

    val playerChromeHaze = remember { HazeState() }
    val playerChromeBackdrop = androidx.compose.runtime.key(showLyrics) {
        com.kyant.backdrop.backdrops.rememberLayerBackdrop()
    }
    val playerGlassSource = remember(playerChromeBackdrop) {
        com.lormusic.app.ui.components.NtBackdropAdapter(playerChromeBackdrop)
    }
    val playerGlassBackdrops = remember(playerGlassSource) {
        io.github.ntvien.liquidglass.GlassBackdrops(playerGlassSource, playerGlassSource, samplesContent = true)
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .then(
                if (showSleepDialog && enableBlur && android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S) {
                    Modifier.blur(24.dp)
                } else {
                    Modifier
                }
            )
    ) {

        Box(
            Modifier.matchParentSize()
                .then(if (useLiquidGlass && isLiquidGlassSupported()) {
                    Modifier.playerLayerBackdrop(playerChromeBackdrop)
                } else Modifier.hazeSource(playerChromeHaze))
                .background(MaterialTheme.colorScheme.background)
        ) {
            if (blurredCover && android.os.Build.VERSION.SDK_INT >= 31) {
                SongArtwork(song.coverColorSeed, Modifier.matchParentSize().blur(70.dp), song.albumArtUri,
                    song.uri, cornerRadius = 0.dp, showCenterIcon = false)
                Box(Modifier.matchParentSize().background(MaterialTheme.colorScheme.background.copy(alpha = .48f)))
            }

        }

        AnimatedContent(
            targetState = showLyrics,
            transitionSpec = {
                (fadeIn(tween(260)) + scaleIn(initialScale = 0.96f, animationSpec = tween(260)))
                    .togetherWith(fadeOut(tween(200)) + scaleOut(targetScale = 0.96f, animationSpec = tween(200)))
            },
            modifier = Modifier.fillMaxSize(),
            label = "nowPlayingModeTransition"
        ) { isFullScreenLyrics ->
            if (isFullScreenLyrics) {
                FullScreenLyricsLayout(
                    song = song,
                    isPlaying = isPlaying,
                    positionMs = positionMs,
                    durationMs = effectiveDuration,
                    sourceLyrics = lyrics,
                    isLoading = isLoadingLyrics,
                    accentColor = accentColor,
                    enableBlur = enableBlur,
                    useLiquidGlass = useLiquidGlass,
                    onTogglePlay = {
                        view.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK)
                        onTogglePlay()
                    },
                    onPrevious = {
                        view.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK)
                        onPrevious()
                    },
                    onNext = {
                        view.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK)
                        onNext()
                    },
                    onSeekToLine = { timestampMs ->
                        view.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK)
                        onSeek(timestampMs)
                    },
                    onRefresh = onRefreshLyrics,
                    onTranslate = onTranslateLyrics,
                    onBackToCover = {
                        view.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK)
                        showLyrics = false
                    }
                )
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .statusBarsPadding()
                        .navigationBarsPadding()
                        .padding(horizontal = 22.dp, vertical = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {

                    Box(
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        PlayerHeaderBubble(
                            onClick = onClose,
                            modifier = Modifier.align(Alignment.CenterStart),
                            backdrops = playerGlassBackdrops,
                            hazeState = playerChromeHaze,
                            useLiquidGlass = useLiquidGlass,
                        ) {
                            Icon(Icons.Filled.KeyboardArrowDown, contentDescription = strings.collapse)
                        }
                        if (betaDynamicPlaybackContext) {
                            val contextLabels = remember(song, playbackContext, strings) {
                                getDynamicPlaybackContextLabels(song, playbackContext, strings)
                            }
                            Column(
                                modifier = Modifier
                                    .align(Alignment.Center)
                                    .padding(horizontal = 56.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Text(
                                    text = contextLabels.first.uppercase(),
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.85f),
                                    letterSpacing = 1.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = contextLabels.second,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    textAlign = TextAlign.Center,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        } else {
                            Text(
                                text = strings.nowPlayingTitle,
                                style = MaterialTheme.typography.headlineSmall,
                                fontWeight = FontWeight.ExtraBold,
                                color = MaterialTheme.colorScheme.onSurface,
                                textAlign = TextAlign.Center,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier
                                    .align(Alignment.Center)
                                    .padding(horizontal = 56.dp)
                            )
                        }
                        PlayerHeaderBubble(
                            onClick = onOpenSongActions,
                            modifier = Modifier.align(Alignment.CenterEnd),
                            backdrops = playerGlassBackdrops,
                            hazeState = playerChromeHaze,
                            useLiquidGlass = useLiquidGlass,
                        ) {
                            Icon(Icons.Filled.Menu, contentDescription = strings.songActions)
                        }
                    }

                    AnimatedVisibility(
                        visible = isDownloading,
                        enter = expandVertically() + fadeIn(),
                        exit = shrinkVertically() + fadeOut()
                    ) {
                        Surface(
                            shape = RoundedCornerShape(22.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            tonalElevation = 6.dp,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 4.dp)
                        ) {
                            Column(
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Download,
                                        contentDescription = null,
                                        tint = effectiveAccentColor,
                                        modifier = Modifier.size(20.dp)
                                    )
                                    Text(
                                        text = "${strings.downloadingSong}: ${song.title}",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                    if (downloadProgressFraction > 0f) {
                                        Text(
                                            text = "${(downloadProgressFraction * 100).toInt()}%",
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.Bold,
                                            color = effectiveAccentColor
                                        )
                                    }
                                }
                                Spacer(Modifier.height(8.dp))
                                WavyLinearProgressIndicator(
                                    progress = if (downloadProgressFraction > 0f) downloadProgressFraction else null,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(18.dp),
                                    activeColor = effectiveAccentColor
                                )
                            }
                        }
                    }

                    Spacer(Modifier.height(6.dp))

                    var coverDragX by remember { mutableFloatStateOf(0f) }
                    var swipeDirection by remember { mutableIntStateOf(1) }
                    val animatedCoverDragX by animateFloatAsState(
                        targetValue = coverDragX,
                        animationSpec = spring(
                            dampingRatio = Spring.DampingRatioLowBouncy,
                            stiffness = Spring.StiffnessMediumLow
                        ),
                        label = "nowPlayingCoverSwipe"
                    )

                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .pointerInput(enableSwipe) {
                                if (!enableSwipe) return@pointerInput
                                var totalDrag = 0f
                                detectHorizontalDragGestures(
                                    onDragStart = { totalDrag = 0f },
                                    onHorizontalDrag = { change, dragAmount ->
                                        change.consume()
                                        totalDrag += dragAmount
                                        coverDragX = totalDrag
                                    },
                                    onDragCancel = {
                                        coverDragX = 0f
                                        totalDrag = 0f
                                    },
                                    onDragEnd = {
                                        val threshold = 85f
                                        if (totalDrag < -threshold) {
                                            swipeDirection = 1
                                            view.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK)
                                            onNext()
                                        } else if (totalDrag > threshold) {
                                            swipeDirection = -1
                                            view.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK)
                                            onPrevious()
                                        }
                                        coverDragX = 0f
                                        totalDrag = 0f
                                    }
                                )
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        AnimatedContent(
                            targetState = song,
                            transitionSpec = {
                                val dir = swipeDirection
                                (slideInHorizontally(
                                    animationSpec = spring(
                                        dampingRatio = Spring.DampingRatioLowBouncy,
                                        stiffness = Spring.StiffnessMediumLow
                                    )
                                ) { width -> (width * 0.42f * dir).toInt() } +
                                    fadeIn(tween(220)) +
                                    scaleIn(initialScale = 0.88f, animationSpec = tween(240)))
                                    .togetherWith(
                                        slideOutHorizontally(
                                            animationSpec = tween(220, easing = FastOutSlowInEasing)
                                        ) { width -> (-width * 0.42f * dir).toInt() } +
                                            fadeOut(tween(180)) +
                                            scaleOut(targetScale = 0.86f, animationSpec = tween(200))
                                    )
                            },
                            label = "nowPlayingCoverTransition",
                            modifier = Modifier.fillMaxSize(),
                            contentAlignment = Alignment.Center
                        ) { targetSong ->
                            Box(
                                modifier = Modifier
                                    .fillMaxHeight(0.92f)
                                    .aspectRatio(1f)
                                    .graphicsLayer {
                                        val drag = animatedCoverDragX
                                        translationX = (drag * 0.68f).coerceIn(-220f, 220f)
                                        rotationZ = (drag * 0.032f).coerceIn(-9f, 9f)
                                        val dragScale = 1f - (kotlin.math.abs(drag) / 1500f).coerceIn(0f, 0.08f)
                                        scaleX = dragScale
                                        scaleY = dragScale
                                        alpha = 1f - (kotlin.math.abs(drag) / 950f).coerceIn(0f, 0.25f)
                                    }
                                    .scale(coverScale)
                                    .clip(RoundedCornerShape(30.dp))
                                    .clickable {
                                        view.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK)
                                        showLyrics = true
                                    }
                            ) {
                                SongArtwork(
                                    seed = targetSong.coverColorSeed,
                                    albumArtUri = targetSong.albumArtUri,
                                    songUri = targetSong.uri,
                                    cornerRadius = 30.dp,
                                    modifier = Modifier.fillMaxSize()
                                )
                            }
                        }
                    }

                    Spacer(Modifier.height(6.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            AnimatedContent(
                                targetState = song,
                                transitionSpec = {
                                    (fadeIn(tween(240)) + slideInVertically { it / 3 })
                                        .togetherWith(fadeOut(tween(180)) + slideOutVertically { -it / 3 })
                                },
                                label = "songTitleAnim"
                            ) { targetSong ->
                                Text(
                                    text = targetSong.title,
                                    style = MaterialTheme.typography.headlineSmall,
                                    fontWeight = FontWeight.ExtraBold,
                                    maxLines = 1,
                                    modifier = Modifier.basicMarquee(iterations = Int.MAX_VALUE)
                                )
                            }
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = song.artist,
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.72f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable {
                                        view.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK)
                                        onOpenArtistProfile?.invoke(song.artist)
                                    }
                                    .padding(vertical = 2.dp)
                            )
                        }

                        val isSavedAnywhere = isFavorite || playlists.any { pl -> pl.songs.any { it.id == song.id } }
                        IconButton(
                            onClick = {
                                view.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK)
                                showAddToPlaylistSheet = true
                            }
                        ) {
                            Icon(
                                imageVector = if (isSavedAnywhere) Icons.Filled.CheckCircle else Icons.Filled.AddCircleOutline,
                                contentDescription = strings.addToPlaylist,
                                tint = if (isSavedAnywhere) Color(0xFF4CAF50) else MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.size(32.dp)
                            )
                        }
                    }

                    Spacer(Modifier.height(4.dp))

                    if (com.lormusic.app.service.autoMixActive) {
                        Text("AutoMix", style = MaterialTheme.typography.labelSmall, color = effectiveAccentColor)
                    }
                    if (useSquigglySlider || classicSlider) {
                        SquigglySlider(
                            value = currentSliderValue,
                            valueRange = 0f..effectiveDuration.toFloat(),
                            isPlaying = isPlaying,
                            activeColor = effectiveAccentColor,
                            inactiveColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.24f),
                            thumbColor = effectiveAccentColor,
                            classic = classicSlider,
                            onValueChange = {
                                isDraggingSlider = true
                                sliderDragValue = it
                            },
                            onValueChangeFinished = {
                                onSeek(sliderDragValue.toLong())
                                isDraggingSlider = false
                            }
                        )
                    } else {
                        Slider(
                            value = currentSliderValue,
                            onValueChange = {
                                isDraggingSlider = true
                                sliderDragValue = it
                            },
                            onValueChangeFinished = {
                                onSeek(sliderDragValue.toLong())
                                isDraggingSlider = false
                            },
                            valueRange = 0f..effectiveDuration.toFloat()
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = formatDurationShort(currentSliderValue.toLong()),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.72f)
                        )
                        Text(
                            text = formatDurationShort(effectiveDuration),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.72f)
                        )
                    }

                    Spacer(Modifier.height(6.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(
                            onClick = {
                                view.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK)
                                onToggleShuffle()
                            }
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Shuffle,
                                contentDescription = strings.shuffle,
                                tint = if (shuffleOn) effectiveAccentColor else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f)
                            )
                        }
                        IconButton(
                            onClick = {
                                view.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK)
                                onPrevious()
                            },
                            modifier = Modifier.size(48.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.SkipPrevious,
                                contentDescription = strings.previousTrack,
                                modifier = Modifier.size(34.dp)
                            )
                        }

                        WavyPlayPauseButton(
                            isPlaying = isPlaying,
                            onClick = onTogglePlay,
                            size = 76.dp,
                            containerColor = effectiveAccentColor,
                            contentColor = playButtonContentColor
                        )

                        IconButton(
                            onClick = {
                                view.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK)
                                onNext()
                            },
                            modifier = Modifier.size(48.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.SkipNext,
                                contentDescription = strings.nextTrack,
                                modifier = Modifier.size(34.dp)
                            )
                        }
                        IconButton(
                            onClick = {
                                view.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK)
                                onCycleRepeat()
                            }
                        ) {
                            Icon(
                                imageVector = when (repeatMode) {
                                    RepeatMode.ONE -> Icons.Filled.RepeatOne
                                    else -> Icons.Filled.Repeat
                                },
                                contentDescription = strings.repeatMode,
                                tint = if (repeatMode != RepeatMode.OFF) {
                                    effectiveAccentColor
                                } else {
                                    MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f)
                                }
                            )
                        }
                    }

                    Spacer(Modifier.height(6.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(28.dp, Alignment.CenterHorizontally),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(
                            onClick = {
                                view.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK)
                                showSleepDialog = true
                            }
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Bedtime,
                                contentDescription = strings.sleepTimerDialogTitle,
                                tint = if (sleepTimerRemainingSec != null) effectiveAccentColor else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.65f)
                            )
                        }

                        val isOnlineTrack = song.isRemoteYt || song.isRemoteSc || song.id.startsWith("sc_") || song.uri.startsWith("http") || song.uri.startsWith("yt://") || song.uri.startsWith("sc://")
                        if (isOnlineTrack) {
                            if (onDownloadTrack != null) {
                                IconButton(
                                    onClick = {
                                        view.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK)
                                        onDownloadTrack()
                                    }
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Download,
                                        contentDescription = strings.download,
                                        tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.75f)
                                    )
                                }
                            }
                        } else {
                            IconButton(
                                onClick = {
                                    view.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK)
                                    onOpenTagEditor()
                                }
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Edit,
                                    contentDescription = strings.editTags,
                                    tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.75f)
                                )
                            }
                        }

                        if (shareUrl != null) {
                            IconButton(
                                onClick = {
                                    view.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK)
                                    if (scShareUrl != null) {
                                        SoundCloudRepository.shareSongLink(context, song)
                                    } else {
                                        YouTubeMusicRepository.shareSongLink(context, song)
                                    }
                                }
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Share,
                                    contentDescription = strings.share,
                                    tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.75f)
                                )
                            }
                        }

                        IconButton(
                            onClick = {
                                view.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK)
                                showQueueSheet = true
                            }
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.QueueMusic,
                                contentDescription = strings.queueTitle,
                                tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.75f)
                            )
                        }
                    }

                    Spacer(Modifier.height(6.dp))

                    val audioDevice = com.lormusic.app.data.rememberAudioOutputDevice(context)
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center,
                        modifier = Modifier
                            .clip(RoundedCornerShape(16.dp))
                            .clickable {
                                view.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK)
                                showAudioOutputSheet = true
                            }
                            .padding(horizontal = 14.dp, vertical = 2.dp)
                    ) {
                        Icon(
                            imageVector = audioDevice.icon,
                            contentDescription = null,
                            tint = effectiveAccentColor,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = audioDevice.name,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = effectiveAccentColor,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    Spacer(Modifier.height(4.dp))

                    LiveBottomLyricBanner(
                        activeLine = activeLyricLine,
                        isLoadingLyrics = isLoadingLyrics,
                        isPlaying = isPlaying,
                        accentColor = effectiveAccentColor,
                        onClick = {
                            view.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK)
                            showLyrics = true
                        }
                    )
                }
            }
        }
    }

    if (showAudioOutputSheet) {
        com.lormusic.app.data.AudioOutputPickerSheet(
            onDismissRequest = { showAudioOutputSheet = false },
            onSelectDevice = { device ->
                onSelectAudioDevice?.invoke(device)
            }
        )
    }

    if (showQueueSheet) {
        ModalBottomSheet(
            onDismissRequest = { showQueueSheet = false },
            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(bottom = 16.dp)
            ) {
                Text(
                    text = "${strings.queueTitle} (${queue.size})",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp)
                )
                LazyColumn(
                    modifier = Modifier.heightIn(max = 420.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)
                ) {
                    itemsIndexed(queue, key = { idx, s -> "${s.id}_$idx" }) { index, qSong ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(modifier = Modifier.weight(1f)) {
                                SongRow(
                                    song = qSong,
                                    isCurrentSong = qSong.id == song.id,
                                    isPlaying = isPlaying,
                                    onClick = {
                                        onPlayFromQueue(index)
                                        showQueueSheet = false
                                    }
                                )
                            }
                            IconButton(onClick = { onRemoveFromQueue(index) }) {
                                Icon(
                                    imageVector = Icons.Filled.Close,
                                    contentDescription = strings.removeFromQueue,
                                    tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f)
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showSleepDialog) {
        com.lormusic.app.ui.components.SleepTimerAutoUpdaterDialog(
            currentRemainingSec = sleepTimerRemainingSec,
            enableBlur = enableBlur,
            onSelectMinutes = onSelectSleepTimer,
            onDismiss = { showSleepDialog = false }
        )
    }

    if (showAddToPlaylistSheet) {
        AddToPlaylistOrFavoritesSheet(
            song = song,
            isFavorite = isFavorite,
            playlists = playlists,
            onToggleFavorite = onToggleFavorite,
            onAddToPlaylist = onAddToPlaylist,
            onRemoveFromPlaylist = onRemoveFromPlaylist,
            onCreatePlaylist = onCreatePlaylist,
            onDismiss = { showAddToPlaylistSheet = false }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AddToPlaylistOrFavoritesSheet(
    song: Song,
    isFavorite: Boolean,
    playlists: List<Playlist>,
    onToggleFavorite: () -> Unit,
    onAddToPlaylist: (String, Song) -> Unit,
    onRemoveFromPlaylist: (String, String) -> Unit,
    onCreatePlaylist: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val strings = LocalStrings.current
    var showCreateDialog by remember { mutableStateOf(false) }
    var newPlaylistName by remember { mutableStateOf("") }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(bottom = 16.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                SongArtwork(
                    seed = song.coverColorSeed,
                    albumArtUri = song.albumArtUri,
                    songUri = song.uri,
                    cornerRadius = 14.dp,
                    modifier = Modifier.size(52.dp)
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = song.title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        modifier = Modifier.basicMarquee(iterations = Int.MAX_VALUE)
                    )
                    Text(
                        text = song.artist,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.65f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            HorizontalDivider(modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp))

            ListItem(
                headlineContent = { Text(strings.favorites) },
                supportingContent = {
                    Text(if (isFavorite) strings.inFavorites else strings.addToFavorites)
                },
                leadingContent = {
                    Icon(
                        imageVector = if (isFavorite) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
                        contentDescription = null,
                        tint = if (isFavorite) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
                    )
                },
                trailingContent = {
                    if (isFavorite) {
                        Icon(
                            imageVector = Icons.Filled.CheckCircle,
                            contentDescription = null,
                            tint = Color(0xFF4CAF50)
                        )
                    }
                },
                modifier = Modifier.clickable {
                    onToggleFavorite()
                }
            )

            val unifiedPl = playlists.find { it.id == "sys_unified_favorites" }
            val isInUnified = unifiedPl?.songs?.any { it.id == song.id } == true
            ListItem(
                headlineContent = {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(strings.unifiedFavorites)
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f)
                        ) {
                            Text(
                                text = strings.unifiedPlaylist,
                                style = MaterialTheme.typography.labelSmall,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        }
                    }
                },
                supportingContent = {
                    Text(if (isInUnified) strings.inFavorites else strings.addToPlaylist)
                },
                leadingContent = {
                    Icon(
                        imageVector = Icons.Filled.AutoAwesome,
                        contentDescription = null,
                        tint = if (isInUnified) Color(0xFF4CAF50) else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
                    )
                },
                trailingContent = {
                    if (isInUnified) {
                        Icon(
                            imageVector = Icons.Filled.CheckCircle,
                            contentDescription = null,
                            tint = Color(0xFF4CAF50)
                        )
                    }
                },
                modifier = Modifier.clickable {
                    if (isInUnified) {
                        onRemoveFromPlaylist("sys_unified_favorites", song.id)
                    } else {
                        onAddToPlaylist("sys_unified_favorites", song)
                    }
                }
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = strings.navPlaylists,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold
                )
                TextButton(
                    onClick = { showCreateDialog = true },
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.Add,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(strings.newPlaylist)
                }
            }

            val userPlaylists = remember(playlists) { playlists.filter { !it.isSystem } }
            if (userPlaylists.isEmpty()) {
                Text(
                    text = strings.emptyPlaylistHint,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f),
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp)
                )
            } else {
                LazyColumn(modifier = Modifier.heightIn(max = 260.dp)) {
                    items(userPlaylists, key = { it.id }) { pl ->
                        val containsSong = pl.songs.any { it.id == song.id }
                        ListItem(
                            headlineContent = { Text(pl.name) },
                            supportingContent = { Text("${pl.songs.size} ${strings.tracksCount}") },
                            leadingContent = {
                                SongArtwork(
                                    seed = pl.coverColorSeed,
                                    cornerRadius = 10.dp,
                                    modifier = Modifier.size(40.dp)
                                )
                            },
                            trailingContent = {
                                Icon(
                                    imageVector = if (containsSong) Icons.Filled.CheckCircle else Icons.Filled.AddCircleOutline,
                                    contentDescription = null,
                                    tint = if (containsSong) Color(0xFF4CAF50) else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f)
                                )
                            },
                            modifier = Modifier.clickable {
                                if (containsSong) {
                                    onRemoveFromPlaylist(pl.id, song.id)
                                } else {
                                    onAddToPlaylist(pl.id, song)
                                }
                            }
                        )
                    }
                }
            }
        }
    }

    if (showCreateDialog) {
        AlertDialog(
            onDismissRequest = {
                showCreateDialog = false
                newPlaylistName = ""
            },
            title = { Text(strings.newPlaylistDialogTitle) },
            text = {
                OutlinedTextField(
                    value = newPlaylistName,
                    onValueChange = { newPlaylistName = it },
                    label = { Text(strings.playlistNameLabel) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val name = newPlaylistName.trim()
                        if (name.isNotBlank()) {
                            onCreatePlaylist(name)
                        }
                        showCreateDialog = false
                        newPlaylistName = ""
                    }
                ) {
                    Text(strings.save)
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        showCreateDialog = false
                        newPlaylistName = ""
                    }
                ) {
                    Text(strings.cancel)
                }
            }
        )
    }
}

@Composable
private fun LiveBottomLyricBanner(
    activeLine: LyricLine?,
    isLoadingLyrics: Boolean,
    isPlaying: Boolean,
    accentColor: Color,
    onClick: () -> Unit
) {
    val strings = LocalStrings.current
    Surface(
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.48f),
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .clip(RoundedCornerShape(22.dp))
            .clickable { onClick() }
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Icon(
                imageVector = Icons.Filled.Lyrics,
                contentDescription = null,
                tint = accentColor,
                modifier = Modifier.size(18.dp)
            )
            Spacer(Modifier.width(10.dp))

            AnimatedContent(
                targetState = Triple(isLoadingLyrics, activeLine?.timeStampMs, activeLine?.content),
                transitionSpec = {
                    (fadeIn(tween(220)) + slideInVertically { it / 2 })
                        .togetherWith(fadeOut(tween(160)) + slideOutVertically { -it / 2 })
                },
                modifier = Modifier.weight(1f),
                label = "bottomLiveLyricAnim"
            ) { (loading, _, content) ->
                when {
                    loading -> {
                        Text(
                            text = strings.loadingLyrics,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.65f),
                            textAlign = TextAlign.Center,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }

                    activeLine == null -> {
                        Text(
                            text = strings.lyricsNotFound,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
                            textAlign = TextAlign.Center,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }

                    activeLine.isInstrumental || content.isNullOrBlank() -> {
                        Box(
                            modifier = Modifier.fillMaxWidth(),
                            contentAlignment = Alignment.Center
                        ) {
                            InstrumentalDotsIndicatorCompact(
                                isPlaying = isPlaying,
                                accentColor = accentColor
                            )
                        }
                    }

                    else -> {
                        Text(
                            text = content,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = accentColor,
                            textAlign = TextAlign.Center,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun InstrumentalDotsIndicatorCompact(
    isPlaying: Boolean,
    accentColor: Color
) {
    val transition = rememberInfiniteTransition(label = "compactDots")
    Row(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        for (i in 0 until 3) {
            val bounce by transition.animateFloat(
                initialValue = -3f,
                targetValue = 3f,
                animationSpec = infiniteRepeatable(
                    animation = tween(480, easing = FastOutSlowInEasing),
                    repeatMode = androidx.compose.animation.core.RepeatMode.Reverse,
                    initialStartOffset = StartOffset(i * 140)
                ),
                label = "compactDot_$i"
            )
            Box(
                modifier = Modifier
                    .size(if (i == 2) 7.dp else 9.dp)
                    .offset(y = if (isPlaying) bounce.dp else 0.dp)
                    .clip(CircleShape)
                    .background(accentColor)
            )
        }
    }
}

@Composable
private fun FullScreenLyricsLayout(
    song: Song,
    isPlaying: Boolean,
    positionMs: Long,
    durationMs: Long,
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
    onTranslate: (() -> Unit)? = null,
    onBackToCover: () -> Unit
) {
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
    val listState = rememberLazyListState()
    val lyricsHazeState = remember { HazeState() }
    val lyricsBgColor = MaterialTheme.colorScheme.background
    val lyricsModernBackdrop = com.kyant.backdrop.backdrops.rememberLayerBackdrop()
    val lyricsGlassBackdrops = remember(lyricsModernBackdrop) {
        val source = com.lormusic.app.ui.components.NtBackdropAdapter(lyricsModernBackdrop)
        io.github.ntvien.liquidglass.GlassBackdrops(source, source, samplesContent = true)
    }
    val lyricsBackdrop = rememberLayerBackdrop(onDraw = {
        drawRect(lyricsBgColor)
        drawContent()
    })

    val hasSyncedTimestamps = remember(lyrics) {
        lyrics.any { it.timeStampMs > 0L }
    }

    var karaokePosition by remember(positionMs) { mutableLongStateOf(positionMs) }
    LaunchedEffect(positionMs, isPlaying) {
        if (isPlaying && hasSyncedTimestamps) {
            val start = withFrameNanos { it }
            while (true) {
                val elapsed = withFrameNanos { (it - start) / 1_000_000 }
                karaokePosition = positionMs + elapsed.coerceAtMost(100L)
            }
        }
    }
    val activeIndex = remember(lyrics, positionMs, hasSyncedTimestamps) {
        if (lyrics.isEmpty() || !hasSyncedTimestamps) -1
        else {
            lyrics.indexOfLast { !it.isTranslation && it.timeStampMs <= positionMs }
        }
    }

    LaunchedEffect(activeIndex, displayMode) {
        if (displayMode == LyricsDisplayMode.SYNCED && activeIndex >= 0 && lyrics.isNotEmpty()) {
            runCatching {
                listState.animateScrollToItem(
                    index = (activeIndex - 1).coerceAtLeast(0)
                )
            }
        }
    }

    val progress = (positionMs.toFloat() / durationMs.coerceAtLeast(1L).toFloat()).coerceIn(0f, 1f)
    val cardBgColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.38f)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 12.dp, vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .padding(top = 4.dp, bottom = 10.dp)
                .width(40.dp)
                .height(4.5.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.45f))
                .clickable { onBackToCover() }
        )

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(22.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f))
                .clickable { onBackToCover() }
                .padding(horizontal = 14.dp, vertical = 10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                SongArtwork(
                    seed = song.coverColorSeed,
                    albumArtUri = song.albumArtUri,
                    songUri = song.uri,
                    cornerRadius = 12.dp,
                    modifier = Modifier.size(50.dp)
                )
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = song.title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        modifier = Modifier.basicMarquee(iterations = Int.MAX_VALUE)
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = song.artist,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.65f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                IconButton(onClick = onPrevious) {
                    Icon(
                        imageVector = Icons.Filled.SkipPrevious,
                        contentDescription = strings.previousTrack,
                        tint = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.size(28.dp)
                    )
                }
                WavyPlayPauseButton(
                    isPlaying = isPlaying,
                    onClick = onTogglePlay,
                    size = 44.dp
                )
                IconButton(onClick = onNext) {
                    Icon(
                        imageVector = Icons.Filled.SkipNext,
                        contentDescription = strings.nextTrack,
                        tint = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.size(28.dp)
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(3.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.14f))
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(progress)
                        .fillMaxHeight()
                        .clip(CircleShape)
                        .background(accentColor)
                )
            }
        }

        Spacer(Modifier.height(10.dp))

        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .clip(RoundedCornerShape(28.dp))
                .background(cardBgColor)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.background.copy(alpha = 0.55f))
                    .hazeSource(state = lyricsHazeState)
                    .then(
                        if (useLiquidGlass && isLiquidGlassSupported()) {
                            Modifier.layerBackdrop(lyricsBackdrop).playerLayerBackdrop(lyricsModernBackdrop)
                        } else {
                            Modifier
                        }
                    )
            ) {
                when {
                    isLoading -> {
                        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                ExpressiveLoadingIndicator(size = 58.dp, color = accentColor)
                                Spacer(Modifier.height(14.dp))
                                Text(
                                    text = strings.searchingLyrics,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f)
                                )
                            }
                        }
                    }

                    lyrics.isEmpty() -> {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(24.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Icon(
                                    imageVector = Icons.Filled.Lyrics,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.4f),
                                    modifier = Modifier.size(48.dp)
                                )
                                Spacer(Modifier.height(12.dp))
                                Text(
                                    text = strings.lyricsNotFound,
                                    style = MaterialTheme.typography.titleMedium,
                                    textAlign = TextAlign.Center,
                                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.75f)
                                )
                                Spacer(Modifier.height(14.dp))
                                FilledTonalButton(onClick = onRefresh) {
                                    Icon(Icons.Filled.Refresh, contentDescription = null)
                                    Spacer(Modifier.width(6.dp))
                                    Text(strings.retrySearch)
                                }
                            }
                        }
                    }

                    else -> {
                        val visibleLines = remember(lyrics, displayMode) {
                            if (displayMode == LyricsDisplayMode.PLAIN) {
                                lyrics.filter { !it.isInstrumental }
                            } else {
                                lyrics
                            }
                        }

                        LazyColumn(
                            state = listState,
                            contentPadding = PaddingValues(
                                start = 20.dp,
                                end = 20.dp,
                                top = 36.dp,
                                bottom = 104.dp
                            ),
                            verticalArrangement = Arrangement.spacedBy(20.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier.fillMaxSize()
                        ) {
                            val firstLineTimeMs = visibleLines.firstOrNull()?.timeStampMs ?: 0L
                            val showIntroDots = displayMode == LyricsDisplayMode.SYNCED &&
                                hasSyncedTimestamps &&
                                visibleLines.firstOrNull()?.isInstrumental != true &&
                                firstLineTimeMs >= 1500L &&
                                activeIndex < 0

                            if (showIntroDots) {
                                item(key = "intro_dots") {
                                    InstrumentalDotsIndicator(
                                        isActive = true,
                                        isPlaying = isPlaying,
                                        accentColor = accentColor,
                                        inactiveColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.22f),
                                        onClick = { onSeekToLine(0L) }
                                    )
                                }
                            }

                            itemsIndexed(visibleLines) { index, line ->
                                val isActive = displayMode == LyricsDisplayMode.SYNCED &&
                                    activeIndex >= 0 && (
                                        index == activeIndex ||
                                            (line.isTranslation && index - 1 == activeIndex)
                                    )

                                val targetColor = when {
                                    displayMode == LyricsDisplayMode.PLAIN -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.88f)
                                    isActive -> accentColor
                                    else -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.30f)
                                }
                                val textColor by animateColorAsState(
                                    targetValue = targetColor,
                                    animationSpec = tween(240),
                                    label = "lyricColor"
                                )
                                val lineScale by animateFloatAsState(
                                    targetValue = if (isActive) 1.04f else 0.96f,
                                    animationSpec = tween(240),
                                    label = "lyricScale"
                                )

                                if (line.isInstrumental) {
                                    InstrumentalDotsIndicator(
                                        isActive = isActive,
                                        isPlaying = isPlaying,
                                        accentColor = accentColor,
                                        inactiveColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.30f),
                                        onClick = { onSeekToLine(line.timeStampMs) }
                                    )
                                } else {
                                    Text(
                                        text = androidx.compose.ui.text.buildAnnotatedString {
                                            append(line.content)
                                            if (isActive && !line.isTranslation && length > 0) {
                                                val nextLineTime = visibleLines.drop(index + 1).firstOrNull {
                                                    !it.isTranslation && it.timeStampMs > line.timeStampMs
                                                }?.timeStampMs ?: (line.timeStampMs + 3500L)
                                                val timings = line.timedSpans.ifEmpty {
                                                    Regex("\\S+").findAll(line.content).map { word ->
                                                        com.lormusic.app.model.LyricSpan(word.range.first, word.range.last + 1,
                                                            line.timeStampMs + (nextLineTime - line.timeStampMs) * word.range.first / length)
                                                    }.toList()
                                                }
                                                addStyle(androidx.compose.ui.text.SpanStyle(color = textColor.copy(alpha = .45f)), 0, length)
                                                timings.forEachIndexed { spanIndex, span ->
                                                    if (span.start < span.end && span.end <= length) {
                                                        val nextTime = span.endTimeMs ?: timings.getOrNull(spanIndex + 1)?.timeMs ?: nextLineTime
                                                        val spanLength = (nextTime - span.timeMs).coerceAtLeast(1L)
                                                        val progress = ((karaokePosition - span.timeMs) / spanLength.toFloat()).coerceIn(0f, 1f)
                                                        val width = span.end - span.start
                                                        val lit = (width * progress).toInt()
                                                        if (lit > 0) addStyle(androidx.compose.ui.text.SpanStyle(color = textColor), span.start, span.start + lit)
                                                        if (lit < width) {
                                                            val fade = (.45f + .55f * (width * progress - lit))
                                                            addStyle(androidx.compose.ui.text.SpanStyle(color = textColor.copy(alpha = fade)),
                                                                span.start + lit, span.start + lit + 1)
                                                        }
                                                    }
                                                }
                                            }
                                        },
                                        fontSize = if (line.isTranslation) 18.sp else 25.sp,
                                        lineHeight = if (line.isTranslation) 24.sp else 33.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        textAlign = TextAlign.Center,
                                        color = textColor,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .scale(lineScale)
                                            .clip(RoundedCornerShape(16.dp))
                                            .clickable { onSeekToLine(line.timeStampMs) }
                                            .padding(horizontal = 8.dp, vertical = 4.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            CompositionLocalProvider(
                io.github.ntvien.liquidglass.LocalGlassBackdrops provides lyricsGlassBackdrops,
                com.lormusic.app.ui.components.LocalModernBackdrop provides lyricsModernBackdrop,
                LocalAppBackdrop provides lyricsBackdrop,
                LocalLiquidGlassEnabled provides useLiquidGlass
            ) {
                var showSourceMenu by remember { mutableStateOf(false) }
                val currentLyricsSource by com.lormusic.app.data.LyricsRepository.preferredSource
                val resolvedSource by com.lormusic.app.data.LyricsRepository.resolvedSource
                val availableSources by com.lormusic.app.data.LyricsRepository.availableSources

                LaunchedEffect(song.id) {
                    com.lormusic.app.data.LyricsRepository.probeAvailableSources(song)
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

                if (showSourceMenu) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .clickable(
                                interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                                indication = null
                            ) { showSourceMenu = false }
                    )
                }

                if (availableSources.isNotEmpty() || activeDisplaySource != null) {
                    val menuItems = if (availableSources.isNotEmpty()) availableSources
                    else listOfNotNull(activeDisplaySource)
                    Column(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(top = 12.dp, end = 12.dp),
                        horizontalAlignment = Alignment.End
                    ) {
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
                                    view.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK)
                                    showSourceMenu = !showSourceMenu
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
                                text = activeDisplaySource?.label ?: menuItems.first().label,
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
                        AnimatedVisibility(
                            visible = showSourceMenu,
                            enter = fadeIn(tween(150)) + scaleIn(initialScale = 0.92f, animationSpec = tween(150)),
                            exit = fadeOut(tween(120)) + scaleOut(targetScale = 0.92f, animationSpec = tween(120))
                        ) {
                            Column(
                                modifier = Modifier
                                    .padding(top = 6.dp)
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
                                                showSourceMenu = false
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
                    }
                }

                Row(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    val isPlainMode = displayMode == LyricsDisplayMode.PLAIN
                    val hasTranslations = lyrics.any { it.isTranslation }
                    Row(
                        modifier = Modifier
                            .height(46.dp)
                            .lyricsGlassBubble(
                                shape = CircleShape,
                                hazeState = lyricsHazeState,
                                enableBlur = enableBlur,
                                isLiquidGlass = useLiquidGlass
                            ),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(46.dp)
                                .clickable {
                                    view.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK)
                                    if (isPlainMode) {
                                        val plainText = lyrics
                                            .filter { !it.isInstrumental && !it.isTranslation && it.content.isNotBlank() }
                                            .joinToString("\n") { it.content }
                                        if (plainText.isNotBlank()) {
                                            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                            clipboard?.setPrimaryClip(ClipData.newPlainText("${song.artist} - ${song.title}", plainText))
                                            Toast.makeText(context, strings.lyricsCopied, Toast.LENGTH_SHORT).show()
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
                            Box(
                                modifier = Modifier
                                    .width(1.dp)
                                    .height(22.dp)
                                    .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.18f))
                            )
                            Box(
                                modifier = Modifier
                                    .size(46.dp)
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
                                    text = strings.syncedLyrics,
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
                                    text = strings.plainLyrics,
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

@Composable
private fun InstrumentalDotsIndicator(
    isActive: Boolean,
    isPlaying: Boolean,
    accentColor: Color,
    inactiveColor: Color,
    onClick: () -> Unit
) {
    val transition = rememberInfiniteTransition(label = "instrumentalDots")
    val animateNow = isActive && isPlaying

    val dotColor by animateColorAsState(
        targetValue = if (isActive) accentColor else inactiveColor,
        animationSpec = tween(250),
        label = "dotColor"
    )

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable { onClick() }
            .padding(vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically
    ) {
        val baseSizes = listOf(16.dp, 16.dp, 10.dp)
        for (i in 0 until 3) {
            val bounceOffset by transition.animateFloat(
                initialValue = -6f,
                targetValue = 6f,
                animationSpec = infiniteRepeatable(
                    animation = tween(
                        durationMillis = 520,
                        easing = FastOutSlowInEasing
                    ),
                    repeatMode = androidx.compose.animation.core.RepeatMode.Reverse,
                    initialStartOffset = StartOffset(i * 150)
                ),
                label = "dotBounce_$i"
            )
            val pulseAlpha by transition.animateFloat(
                initialValue = if (i == 2) 0.45f else 0.75f,
                targetValue = 1.0f,
                animationSpec = infiniteRepeatable(
                    animation = tween(durationMillis = 520, easing = FastOutSlowInEasing),
                    repeatMode = androidx.compose.animation.core.RepeatMode.Reverse,
                    initialStartOffset = StartOffset(i * 150)
                ),
                label = "dotAlpha_$i"
            )
            val effectiveOffsetY = if (animateNow) bounceOffset.dp else 0.dp
            val effectiveAlpha = if (isActive) pulseAlpha else (if (i == 2) 0.14f else 0.24f)

            Box(
                modifier = Modifier
                    .size(baseSizes[i])
                    .offset(y = effectiveOffsetY)
                    .clip(CircleShape)
                    .background(dotColor.copy(alpha = effectiveAlpha))
            )
        }
    }
}

@Composable
private fun rememberAlbumArtGradient(
    song: Song,
    enabled: Boolean,
    fallbackColor: Color
): List<Color> {
    val context = LocalContext.current
    val surfaceColor = MaterialTheme.colorScheme.background
    return produceState(
        initialValue = listOf(surfaceColor, surfaceColor),
        key1 = song.id,
        key2 = song.albumArtUri,
        key3 = enabled
    ) {
        if (!enabled) {
            value = listOf(surfaceColor, surfaceColor)
            return@produceState
        }
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            val extracted = extractSongGradientColors(context, song, fallbackColor)
            value = listOf(
                extracted.first,
                extracted.second,
                extracted.second.copy(alpha = 0.22f),
                surfaceColor
            )
        }
    }.value
}

private val coverGradientsCache = LruCache<String, Pair<Color, Color>>(100)
val coverAccentCache = LruCache<String, Color>(100)

fun getContrastingContentColor(backgroundColor: Color): Color {
    val luminance = 0.299f * backgroundColor.red + 0.587f * backgroundColor.green + 0.114f * backgroundColor.blue
    return if (luminance > 0.52f) Color.Black else Color.White
}

fun ensureReadableAccent(color: Color, minLuminance: Float = 0.52f): Color {
    val lum = 0.299f * color.red + 0.587f * color.green + 0.114f * color.blue
    if (lum >= minLuminance) return color
    val factor = ((minLuminance - lum) / (1f - lum.coerceAtMost(0.9f))).coerceIn(0f, 0.85f)
    return Color(
        red = (color.red + (1f - color.red) * factor).coerceIn(0f, 1f),
        green = (color.green + (1f - color.green) * factor).coerceIn(0f, 1f),
        blue = (color.blue + (1f - color.blue) * factor).coerceIn(0f, 1f),
        alpha = 1.0f
    )
}

private suspend fun extractSongGradientColors(
    context: android.content.Context,
    song: Song,
    fallback: Color
): Pair<Color, Color> {
    val cacheKey = song.albumArtUri?.takeIf { it.isNotBlank() } ?: song.id
    coverGradientsCache.get(cacheKey)?.let { coverAccentCache.put(song.id,it.first.copy(alpha=1f));return it }

    run {
        try {
            // Use the same URI/path/embedded-art loader as the visible cover.
            val bmp = com.lormusic.app.ui.components.loadSongBitmap(context,"gradient_${song.uri}_${song.albumArtUri}",song.albumArtUri,song.uri)?.asAndroidBitmap()

            if (bmp != null) {
                val p1 = bmp.getPixel(bmp.width / 4, bmp.height / 4)
                val p2 = bmp.getPixel((bmp.width * 3) / 4, (bmp.height * 3) / 4)
                val color1 = Color(p1)
                val color2 = Color(p2)
                val pair = Pair(
                    color1.copy(alpha = 0.55f),
                    color2.copy(alpha = 0.40f)
                )
                coverGradientsCache.put(cacheKey, pair)
                coverAccentCache.put(song.id, color1.copy(alpha = 1.0f))
                return pair
            }
        } catch (cancel: kotlinx.coroutines.CancellationException) { throw cancel
        } catch (_: Exception) {
        }
    }
    val hash = Math.floorMod((song.title + song.artist).hashCode(),360)
    val hue1 = (hash % 360).toFloat()
    val hue2 = ((hash + 130) % 360).toFloat()
    val c1 = Color.hsv(hue1, 0.70f, 0.50f)
    val c2 = Color.hsv(hue2, 0.60f, 0.40f)
    val pair = Pair(
        c1.copy(alpha = 0.50f),
        c2.copy(alpha = 0.40f)
    )
    coverGradientsCache.put(cacheKey, pair)
    coverAccentCache.put(song.id, c1.copy(alpha = 1.0f))
    return pair
}

private fun getDynamicPlaybackContextLabels(
    song: Song,
    playbackContext: PlaybackContext?,
    strings: AppStrings
): Pair<String, String> {
    val type = playbackContext?.type
    val title = playbackContext?.title?.trim()

    return when {
        type == PlaybackContextType.MY_WAVE -> {
            strings.fromMyWave to (title?.takeIf { it.isNotBlank() } ?: song.artist)
        }
        type == PlaybackContextType.RADIO -> {
            strings.fromRadio to (title?.takeIf { it.isNotBlank() } ?: strings.radioMixesTitle)
        }
        type == PlaybackContextType.PLAYLIST -> {
            strings.fromPlaylist to (title?.takeIf { it.isNotBlank() } ?: (song.folderName ?: "LorMusic"))
        }
        type == PlaybackContextType.FAVORITES -> {
            strings.fromFavorites to (title?.takeIf { it.isNotBlank() } ?: song.artist)
        }
        type == PlaybackContextType.ALBUM -> {
            val albumName = title?.takeIf { it.isNotBlank() } ?: song.album.takeIf {
                it.isNotBlank() && !it.equals("LorMusic", ignoreCase = true) && !it.equals("SoundCloud", ignoreCase = true)
            } ?: song.title
            strings.fromAlbum to albumName
        }
        type == PlaybackContextType.SINGLE -> {
            strings.singleTrack to (title?.takeIf { it.isNotBlank() } ?: song.title)
        }
        else -> {
            val album = song.album.trim()
            val songTitle = song.title.trim()
            val isKnownAlbum = album.isNotBlank() &&
                !album.equals("LorMusic", ignoreCase = true) &&
                !album.equals("SoundCloud", ignoreCase = true) &&
                !album.equals("YouTube Music", ignoreCase = true) &&
                !album.equals("Unknown Album", ignoreCase = true) &&
                !album.equals("<unknown>", ignoreCase = true) &&
                !album.equals(songTitle, ignoreCase = true) &&
                !album.contains("Single", ignoreCase = true) &&
                !album.contains("EP", ignoreCase = true) &&
                !songTitle.contains(" - Single", ignoreCase = true) &&
                !songTitle.contains(" (Single)", ignoreCase = true) &&
                !song.isRemoteSc

            if (isKnownAlbum) {
                strings.fromAlbum to album
            } else {
                strings.singleTrack to songTitle
            }
        }
    }
}


@Composable
private fun PlayerHeaderBubble(
    onClick: () -> Unit,
    modifier: Modifier,
    backdrops: io.github.ntvien.liquidglass.GlassBackdrops,
    hazeState: HazeState,
    useLiquidGlass: Boolean,
    content: @Composable () -> Unit,
) {
    CompositionLocalProvider(io.github.ntvien.liquidglass.LocalGlassBackdrops provides backdrops) {
        Box(
            modifier.size(48.dp)
                .liquidGlassBubble(CircleShape, hazeState, enableBlur = true, isLiquidGlass = useLiquidGlass)
                .clickable(role = androidx.compose.ui.semantics.Role.Button, onClick = onClick),
            contentAlignment = Alignment.Center,
        ) { content() }
    }
}

@Composable
private fun Modifier.lyricsGlassBubble(
    shape: androidx.compose.foundation.shape.CornerBasedShape,
    hazeState: HazeState,
    enableBlur: Boolean,
    isLiquidGlass: Boolean
): Modifier {
    if (!isLiquidGlass || !isLiquidGlassSupported() || com.lormusic.app.ui.components.LocalPureMaterialYou.current) {
        return liquidGlassBubble(shape, hazeState, enableBlur, isLiquidGlass)
    }
    val surface = MaterialTheme.colorScheme.surface
    val style = com.lormusic.app.ui.components.headerGlassStyle(enableBlur)
    return modernLiquidGlass(
        style = style.copy(blur = 44.dp, surface = surface.copy(alpha = .78f), fallbackSurface = surface.copy(alpha = .96f)),
        shape = shape,
        interaction = io.github.ntvien.liquidglass.rememberGlassInteraction()
    )
}
