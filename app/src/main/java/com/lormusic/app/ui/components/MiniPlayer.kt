package com.lormusic.app.ui.components

import kotlin.math.roundToInt
import androidx.compose.ui.layout.layout
import com.lormusic.app.Haptic
import com.lormusic.app.haptic
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.lormusic.app.model.Song
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.HazeTint
import dev.chrisbanes.haze.hazeEffect

@Composable
fun MiniPlayer(
    song: Song,
    isPlaying: Boolean,
    isFavorite: Boolean,
    progress: () -> Float,
    hazeState: HazeState,
    enableBlur: Boolean = true,
    useLiquidGlass: Boolean = false,
    enableSwipe: Boolean = true,
    onTogglePlay: () -> Unit,
    onPrevious: () -> Unit = {},
    onNext: () -> Unit,
    onToggleFavorite: () -> Unit,
    onOpen: () -> Unit
) {
    val view = LocalView.current
    val strings = com.lormusic.app.model.LocalStrings.current
    val isPureMy = LocalPureMaterialYou.current
    val glass = useLiquidGlass && !isPureMy && isLiquidGlassSupported()
    val shape = RoundedCornerShape(if (glass) 32.dp else 26.dp)
    val baseSurface = MaterialTheme.colorScheme.surface

    var rawDragX by remember { mutableFloatStateOf(0f) }
    val animatedDragX by animateFloatAsState(
        targetValue = rawDragX,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium
        ),
        label = "miniPlayerSwipeOffset"
    )

    val blurModifier = if (enableBlur) {
        Modifier.hazeEffect(state = hazeState) {
            blurEnabled = true
            backgroundColor = baseSurface
            blurRadius = 46.dp
            if (com.lormusic.app.Strength.weak) inputScale = dev.chrisbanes.haze.HazeInputScale.Fixed(.4f)
            tints = listOf(HazeTint(baseSurface.copy(alpha = 0.42f)))
        }
    } else {
        Modifier.background(baseSurface.copy(alpha = 0.96f))
    }

    val glassMod = if (isPureMy) {
        Modifier
            .background(MaterialTheme.colorScheme.surfaceContainerHigh, shape)
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f), shape)
    } else if (glass) {
        Modifier.liquidGlass(shape, hazeState = hazeState, enableBlur = enableBlur, dock = true)
    } else {
        blurModifier.border(
            width = 1.dp,
            brush = Brush.verticalGradient(
                listOf(
                    Color.White.copy(alpha = 0.20f),
                    Color.White.copy(alpha = 0.04f)
                )
            ),
            shape = shape
        )
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 16.dp, top = if (glass) 8.dp else 0.dp, bottom = if (glass) 0.dp else 4.dp)
            .height(64.dp)
            .miniPlayerBar()
            .graphicsLayer {
                translationX = (animatedDragX * 0.35f).coerceIn(-48f, 48f)
            }
            .then(if (glass) Modifier.snowDrift("player") else Modifier)
            .shadow(
                elevation = 16.dp,
                shape = shape,
                ambientColor = Color.Black.copy(alpha = 0.55f),
                spotColor = Color.Black.copy(alpha = 0.55f)
            )
            .clip(shape)
            .then(if (glass) Modifier else Modifier.background(baseSurface.copy(alpha = 0.92f), shape))
            .then(glassMod)
            .then(if (glass) Modifier else Modifier.background(baseSurface.copy(alpha = if (isPureMy) 0f else 0.30f), shape))
            .pointerInput(enableSwipe) {
                if (!enableSwipe) return@pointerInput
                var totalDrag = 0f
                detectHorizontalDragGestures(
                    onDragStart = {
                        totalDrag = 0f
                    },
                    onHorizontalDrag = { change, dragAmount ->
                        change.consume()
                        totalDrag += dragAmount
                        rawDragX = totalDrag
                    },
                    onDragCancel = {
                        rawDragX = 0f
                        totalDrag = 0f
                    },
                    onDragEnd = {
                        val threshold = 85f

                        if (totalDrag < -threshold) {
                            view.haptic(Haptic.SNAP)
                            onNext()
                        } else if (totalDrag > threshold) {
                            view.haptic(Haptic.SNAP)
                            onPrevious()
                        }
                        rawDragX = 0f
                        totalDrag = 0f
                    }
                )
            }
            .clickable {
                view.haptic(Haptic.TAP)
                onOpen()
            }
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 10.dp, vertical = 8.dp)
                    .fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                SongArtwork(
                    seed = song.coverColorSeed,
                    albumArtUri = song.albumArtUri,
                    songUri = song.uri,
                    cornerRadius = 14.dp,
                    showEqualizerOverlay = true,
                    isPlaying = isPlaying,
                    modifier = Modifier.size(44.dp).miniPlayerCover()
                )
                Spacer(Modifier.width(10.dp))
                Crossfade(
                    targetState = song,
                    modifier = Modifier.weight(1f),
                    label = "miniPlayerSongText"
                ) { targetSong ->
                    Column {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = targetSong.title,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                modifier = Modifier.weight(1f, fill = false).basicMarquee(iterations = Int.MAX_VALUE)
                            )
                            ExplicitBadge(targetSong, 14.dp, ask = true)
                        }
                        Text(
                            text = targetSong.artist,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.68f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                IconButton(
                    onClick = {
                        view.haptic(if (isFavorite) Haptic.OFF else Haptic.SUCCESS)
                        onToggleFavorite()
                    },
                    modifier = Modifier.size(36.dp)
                ) {
                    Icon(
                        imageVector = if (isFavorite) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
                        contentDescription = strings.favorites,
                        tint = if (isFavorite) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.72f),
                        modifier = Modifier.size(20.dp)
                    )
                }
                IconButton(
                    onClick = {
                        view.haptic(Haptic.SNAP)
                        onPrevious()
                    },
                    modifier = Modifier.size(36.dp)
                ) {
                    com.lormusic.app.ui.components.SkipIcon(
                        next = false,
                        label = strings.previousTrack,
                        tint = MaterialTheme.colorScheme.onSurface
                    )
                }
                Spacer(Modifier.width(2.dp))
                WavyPlayPauseButton(
                    isPlaying = isPlaying,
                    onClick = onTogglePlay,
                    size = 42.dp,
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary
                )
                Spacer(Modifier.width(2.dp))
                IconButton(
                    onClick = {
                        view.haptic(Haptic.SNAP)
                        onNext()
                    },
                    modifier = Modifier.size(36.dp)
                ) {
                    com.lormusic.app.ui.components.SkipIcon(
                        next = true,
                        label = strings.nextTrack,
                        tint = MaterialTheme.colorScheme.onSurface
                    )
                }
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = if (glass) 28.dp else 14.dp)
                    .height(2.5.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f))
            ) {
                Box(
                    modifier = Modifier
                        .layout { measurable, room ->
                            // Read while measuring: ten times a second only this line moves, not the whole bar.
                            val wide = (room.maxWidth * progress().coerceIn(0f, 1f)).roundToInt()
                            val line = measurable.measure(room.copy(minWidth = wide, maxWidth = wide)); layout(line.width, line.height) { line.place(0, 0) }
                        }
                        .fillMaxHeight()
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primary)
                )
            }
            Spacer(Modifier.height(2.dp))
        }
    }
}
