package com.lormusic.app.ui.components

import android.os.SystemClock
import com.lormusic.app.Haptic
import com.lormusic.app.haptic
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import com.lormusic.app.data.queueNeighbours
import com.lormusic.app.data.swipeBlur
import com.lormusic.app.data.swipeTarget
import com.lormusic.app.model.RepeatMode
import com.lormusic.app.model.Song
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs

/** How long the player may take to follow a swipe before the cover goes back, ms. */
private const val CATCH_UP = 1500L

/** Position of the covers in the player. [offset] is where the centre cover stands, in pages. */
@Stable
class CoverCarouselState(song: Song) {
    /** The cover in the centre. It changes on release, a little before the player reports the new track. */
    internal var centre by mutableStateOf(song)
    internal val offset = Animatable(0f)
    /** 1 when the last change went to the next track, -1 when to the previous one. */
    var direction by mutableIntStateOf(1)
        internal set
    /** The cover on its way out. */
    internal var leaving by mutableStateOf<Song?>(null)
    /** When a finger changed the track; long ago once the player has followed. */
    internal var swipedAt = -CATCH_UP
    val blur get() = swipeBlur(offset.value)

    internal suspend fun settle(velocity: Float = 0f) = offset.animateTo(0f, spring(.82f, 210f, .0005f), velocity)
}

@Composable
fun rememberCoverCarouselState(song: Song): CoverCarouselState = remember { CoverCarouselState(song) }

/** Everything under this modifier loses focus while the covers are on the move. */
fun Modifier.carouselBlur(state: CoverCarouselState): Modifier =
    if (android.os.Build.VERSION.SDK_INT < 31) this else graphicsLayer {
        val radius = state.blur * 9.dp.toPx()
        renderEffect = if (radius > .5f) BlurEffect(radius, radius, TileMode.Clamp) else null
    }

/**
 * Covers of the previous, current and next track side by side. They follow the finger, the one leaving the centre
 * shrinks, the one arriving grows; the track changes on release.
 */
@Composable
fun CoverCarousel(
    state: CoverCarouselState,
    song: Song,
    queue: List<Song>,
    repeatMode: RepeatMode,
    enabled: Boolean,
    scale: () -> Float,
    onNext: () -> Unit,
    onPrevious: () -> Unit,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    playing: Boolean = false,
) {
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    val next by rememberUpdatedState(onNext)
    val previous by rememberUpdatedState(onPrevious)
    val neighbours = remember(queue, state.centre, repeatMode) { queueNeighbours(queue, state.centre, repeatMode) }
    val around by rememberUpdatedState(neighbours)

    LaunchedEffect(song.id, state.centre.id) {
        if (state.centre.id == song.id) {
            state.centre = song
            state.swipedAt = -CATCH_UP
            return@LaunchedEffect
        }
        // Either the track changed without a swipe, or the player has not caught up with the swipe yet.
        val waited = SystemClock.uptimeMillis() - state.swipedAt
        if (waited < CATCH_UP) delay(CATCH_UP - waited)
        state.swipedAt = -CATCH_UP
        val from = queue.indexOfFirst { it.id == state.centre.id }
        val to = queue.indexOfFirst { it.id == song.id }
        val step = when {
            around.second?.id == song.id -> 1
            around.first?.id == song.id -> -1
            else -> if (to >= from) 1 else -1
        }
        state.direction = step
        state.leaving = state.centre
        state.centre = song
        scope.launch {
            state.offset.snapTo(state.offset.value + step)
            state.settle()
            state.leaving = null
        }
    }

    BoxWithConstraints(modifier, contentAlignment = Alignment.Center) {
        val side = minOf(maxWidth, maxHeight * .96f)
        val full = maxWidth
        val pitch = with(LocalDensity.current) { maxOf(side * .925f + 28.dp, (full + 44.dp) / 2 + side * .425f + 8.dp).toPx() }
        Box(
            Modifier.fillMaxSize().pointerInput(enabled, pitch) {
                if (!enabled) return@pointerInput
                val tracker = VelocityTracker()
                detectHorizontalDragGestures(
                    onDragStart = { tracker.resetTracking() },
                    onHorizontalDrag = { change, amount ->
                        change.consume()
                        tracker.addPosition(change.uptimeMillis, change.position)
                        val now = state.offset.value
                        val wall = now < 0f && around.second == null || now > 0f && around.first == null
                        scope.launch { state.offset.snapTo((state.offset.value + amount / pitch * if (wall) .3f else 1f).coerceIn(-1f, 1f)) }
                    },
                    onDragCancel = { scope.launch { state.settle() } },
                    onDragEnd = {
                        val speed = tracker.calculateVelocity().x / pitch
                        val step = swipeTarget(state.offset.value, speed)
                        val target = if (step > 0) around.second else if (step < 0) around.first else null
                        scope.launch {
                            if (target != null) {
                                view.haptic(Haptic.SNAP)
                                state.direction = step
                                state.swipedAt = SystemClock.uptimeMillis()
                                state.leaving = state.centre
                                state.offset.snapTo(state.offset.value + step)
                                state.centre = target
                                if (step > 0) next() else previous()
                            }
                            state.settle(speed)
                            state.leaving = null
                        }
                    },
                )
            },
            contentAlignment = Alignment.Center,
        ) {
            // The cover that has just left keeps its place even when the queue no longer has it there.
            val left = if (state.direction > 0) state.leaving ?: neighbours.first else neighbours.first
            val right = if (state.direction < 0) state.leaving ?: neighbours.second else neighbours.second
            for ((place, cover) in listOf(-1 to left, 1 to right, 0 to state.centre)) {
                if (cover == null) continue
                key(place) {
                    Box(
                        Modifier
                            .size(side)
                            .graphicsLayer {
                                val at = state.offset.value + place
                                translationX = at * pitch
                                val size = lerp(1f, .85f, abs(at).coerceAtMost(1f)) * if (place == 0) scale() else 1f
                                scaleX = size
                                scaleY = size
                                alpha = if (abs(at) >= 1f) 0f else 1f
                            }
                            .then(if (place == 0) Modifier.playerCover() else Modifier)
                            .parallax(9.dp, lean = 5f)
                            .clip(RoundedCornerShape(30.dp))
                            .then(if (place == 0) Modifier.clickable(onClick = onClick) else Modifier)
                    ) {
                        SongArtwork(cover.coverColorSeed, Modifier.fillMaxSize(), cover.albumArtUri, cover.uri, cornerRadius = 30.dp, large = place == 0)
                        if (place == 0) AnimatedCover(cover, playing, Modifier.fillMaxSize())
                    }
                }
            }
        }
    }
}

/** The artwork behind the player. A new one appears over the old one only when it is loaded, so nothing flashes between them. */
@Composable
fun FadingArtwork(song: Song, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    var under by remember { mutableStateOf<ImageBitmap?>(null) }
    var over by remember { mutableStateOf(ArtworkCache.getBitmap(artworkKey(song))) }
    var ready by remember { mutableStateOf(over != null) }
    val seen = remember { Animatable(1f) }
    LaunchedEffect(artworkKey(song)) {
        val picture = loadSongBitmap(context, artworkKey(song), song.albumArtUri, song.uri)
        if (picture != over && over != null && picture != null) {
            under = over
            seen.snapTo(0f)
        }
        over = picture
        ready = true
        seen.animateTo(1f, tween(620))
        under = null
    }
    if (over == null && ready) SongArtwork(song.coverColorSeed, modifier, cornerRadius = 0.dp, showCenterIcon = false)
    else Canvas(modifier) {
        val side = maxOf(size.width, size.height)
        val place = IntOffset(((size.width - side) / 2f).toInt(), ((size.height - side) / 2f).toInt())
        for ((picture, alpha) in listOf(under to 1f, over to seen.value)) picture?.let {
            drawImage(it, dstOffset = place, dstSize = IntSize(side.toInt(), side.toInt()), alpha = alpha)
        }
    }
}
