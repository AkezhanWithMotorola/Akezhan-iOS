package com.lormusic.app.ui.components

import android.view.HapticFeedbackConstants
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
    progress: Float,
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
    val isLegacy = LocalLegacyDesign.current
    val shape = if (isLegacy) RoundedCornerShape(26.dp) else CircleShape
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
            tints = listOf(HazeTint(baseSurface.copy(alpha = 0.42f)))
        }
    } else {
        Modifier.background(baseSurface.copy(alpha = 0.96f))
    }

    val isPureMy = LocalPureMaterialYou.current
    val glassMod = if (isPureMy) {
        Modifier
            .background(MaterialTheme.colorScheme.surfaceContainerHigh, shape)
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f), shape)
    } else if (useLiquidGlass && isLiquidGlassSupported()) {
        Modifier.liquidGlass(shape, hazeState = hazeState, enableBlur = enableBlur)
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
            .padding(start = 16.dp, end = 16.dp, top = 0.dp, bottom = if (isLegacy) 4.dp else 6.dp)
            .height(if (isLegacy) 64.dp else 54.dp)
            .graphicsLayer {
                translationX = (animatedDragX * 0.35f).coerceIn(-48f, 48f)
            }
            .shadow(
                elevation = 16.dp,
                shape = shape,
                ambientColor = Color.Black.copy(alpha = 0.55f),
                spotColor = Color.Black.copy(alpha = 0.55f)
            )
            .clip(shape)
            .background(baseSurface.copy(alpha = 0.92f), shape)
            .then(glassMod)
            .background(baseSurface.copy(alpha = if (isPureMy) 0f else 0.30f), shape)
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
                            view.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK)
                            onNext()
                        } else if (totalDrag > threshold) {
                            view.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK)
                            onPrevious()
                        }
                        rawDragX = 0f
                        totalDrag = 0f
                    }
                )
            }
            .clickable {
                view.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK)
                onOpen()
            }
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(horizontal = if (isLegacy) 10.dp else 9.dp, vertical = if (isLegacy) 8.dp else 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            SongArtwork(
                seed = song.coverColorSeed,
                albumArtUri = song.albumArtUri,
                songUri = song.uri,
                cornerRadius = if (isLegacy) 14.dp else 11.dp,
                showEqualizerOverlay = true,
                isPlaying = isPlaying,
                modifier = Modifier.size(if (isLegacy) 44.dp else 38.dp)
            )
            Spacer(Modifier.width(10.dp))
            Crossfade(
                targetState = song,
                modifier = Modifier.weight(1f),
                label = "miniPlayerSongText"
            ) { targetSong ->
                Column {
                    Text(
                        text = targetSong.title,
                        style = if (isLegacy) MaterialTheme.typography.titleMedium else MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        modifier = Modifier.basicMarquee(iterations = Int.MAX_VALUE)
                    )
                    Text(
                        text = targetSong.artist,
                        style = if (isLegacy) MaterialTheme.typography.bodyMedium else MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.68f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            if (isLegacy) {
                IconButton(
                    onClick = {
                        view.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK)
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
            }
            IconButton(
                onClick = {
                    view.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK)
                    onPrevious()
                },
                modifier = Modifier.size(if (isLegacy) 36.dp else 34.dp)
            ) {
                Icon(
                    imageVector = Icons.Filled.SkipPrevious,
                    contentDescription = strings.previousTrack,
                    tint = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.size(22.dp)
                )
            }
            Spacer(Modifier.width(2.dp))
            WavyPlayPauseButton(
                isPlaying = isPlaying,
                onClick = onTogglePlay,
                size = if (isLegacy) 42.dp else 36.dp,
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary
            )
            Spacer(Modifier.width(2.dp))
            IconButton(
                onClick = {
                    view.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK)
                    onNext()
                },
                modifier = Modifier.size(if (isLegacy) 36.dp else 34.dp)
            ) {
                Icon(
                    imageVector = Icons.Filled.SkipNext,
                    contentDescription = strings.nextTrack,
                    tint = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.size(22.dp)
                )
            }
        }
        if (isLegacy) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp)
                    .height(2.5.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f))
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(fraction = progress.coerceIn(0f, 1f))
                        .fillMaxHeight()
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primary)
                )
            }
            Spacer(Modifier.height(2.dp))
        }
        }
    }
}
