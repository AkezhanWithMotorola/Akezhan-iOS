package com.lormusic.app.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.findRootCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import com.lormusic.app.data.LiquidGeometry.flight
import com.lormusic.app.data.LiquidGeometry.smooth
import com.lormusic.app.model.Song
import kotlin.math.roundToInt

/** How far the player follows the back gesture before the finger is lifted. */
private const val GESTURE_TRAVEL = .3f

/** Transition between the mini player and the full one: 0 is the mini player, 1 the full one. */
@Stable
class PlayerWindowState(open: Boolean) {
    internal val progress = Animatable(if (open) 1f else 0f)
    internal var present by mutableStateOf(open)
    val visible get() = present
    internal var bar by mutableStateOf<LayoutCoordinates?>(null, neverEqualPolicy())
    internal var small by mutableStateOf<LayoutCoordinates?>(null, neverEqualPolicy())
    internal var large by mutableStateOf<LayoutCoordinates?>(null, neverEqualPolicy())
    /** The cover is away: the lyrics opened out of it. */
    internal var coverLent by mutableStateOf(false)
    /** Where the cover is now, in root pixels. */
    internal fun coverBounds(): Rect? = large?.takeIf { it.isAttached }?.let { it.findRootCoordinates().localBoundingBoxOf(it, clipBounds = false) }
    val settled by derivedStateOf { present && progress.value >= 1f && !progress.isRunning }
}

@Composable
fun rememberPlayerWindowState(open: Boolean): PlayerWindowState = remember { PlayerWindowState(open) }

val LocalPlayerWindow = staticCompositionLocalOf<PlayerWindowState?> { null }

/** What lies under the full player keeps its place and its state, but is not painted while nobody can see it: its glass and its lists cost as much as the player itself. */
fun Modifier.underPlayer(state: PlayerWindowState): Modifier = drawWithContent { if (!state.settled) drawContent() }

/** Marks the mini player: the full player shrinks into it. */
@Composable
fun Modifier.miniPlayerBar(): Modifier {
    val state = LocalPlayerWindow.current ?: return this
    return onGloballyPositioned { state.bar = it }
}

/** Marks the artwork of the mini player: the cover lands here. It is hidden while the cover is somewhere else. */
@Composable
fun Modifier.miniPlayerCover(): Modifier {
    val state = LocalPlayerWindow.current ?: return this
    return onGloballyPositioned { state.small = it }.graphicsLayer { alpha = 1f - smooth(.02f, .07f, state.progress.value) }
}

/** Marks the cover of the full player. While the window moves, its place is taken by the flying one. */
@Composable
fun Modifier.playerCover(): Modifier {
    val state = LocalPlayerWindow.current ?: return this
    return onGloballyPositioned { state.large = it }
        .graphicsLayer { alpha = if (state.coverLent) 0f else if (state.settled || state.large?.isAttached != true) 1f else 0f }
}

private fun LayoutCoordinates?.within(host: LayoutCoordinates?): Rect? =
    if (this == null || host == null || !isAttached || !host.isAttached) null else host.localBoundingBoxOf(this, clipBounds = false)

private fun between(a: Rect, b: Rect, t: Float) =
    Rect(lerp(a.left, b.left, t), lerp(a.top, b.top, t), lerp(a.right, b.right, t), lerp(a.bottom, b.bottom, t))

/** The full player. It opens out of the mini player and folds back into it while the cover flies between the two. */
@Composable
fun PlayerWindow(state: PlayerWindowState, open: Boolean, song: Song?, onBack: () -> Unit, content: @Composable () -> Unit) {
    val progress = state.progress
    LaunchedEffect(open) {
        if (open) {
            state.present = true
            withFrameNanos { }
            progress.animateTo(1f, spring(.92f, 230f, .0005f))
        } else if (state.present) {
            progress.animateTo(0f, spring(Spring.DampingRatioNoBouncy, 210f, .001f))
            state.present = false
        }
    }
    if (!open && !state.present) return
    GestureBack(open, { progress.snapTo(1f - GESTURE_TRAVEL * it) }, { progress.animateTo(1f, spring(.9f, 400f)) }, onBack)

    var host by remember { mutableStateOf<LayoutCoordinates?>(null, neverEqualPolicy()) }
    var page by remember { mutableStateOf<LayoutCoordinates?>(null, neverEqualPolicy()) }
    fun slab(size: Size, density: Density): Rect = with(density) {
        val bar = state.bar.within(host)
            ?: Rect(16.dp.toPx(), size.height - 90.dp.toPx(), size.width - 16.dp.toPx(), size.height - 26.dp.toPx())
        between(bar, Rect(0f, 0f, size.width, size.height), progress.value.coerceIn(0f, 1f))
    }
    val outline = remember {
        object : Shape {
            override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
                val corner = with(density) { lerp(32.dp.toPx(), 44.dp.toPx(), progress.value.coerceIn(0f, 1f)) }
                return Outline.Rounded(RoundRect(slab(size, density), CornerRadius(corner)))
            }
        }
    }
    Box(
        Modifier
            .fillMaxSize()
            .onGloballyPositioned { host = it }
            .drawBehind { if (!state.settled) drawRect(Color.Black, alpha = .4f * progress.value.coerceIn(0f, 1f)) }
            .then(if (open) Modifier else Modifier.pointerInput(Unit) {
                awaitEachGesture { awaitPointerEvent(PointerEventPass.Initial).changes.forEach { it.consume() } }
            })
    ) {
        Box(Modifier.fillMaxSize().jellyWarp({ state.settled }, { progress.value }, { size -> slab(size, this) }, { state.bar.within(host) })) {
        Box(
            Modifier.fillMaxSize().graphicsLayer {
                if (state.settled) return@graphicsLayer
                // Read here: the outline itself does not observe the animation.
                val now = progress.value
                shape = object : Shape by outline {}
                clip = true
            }.dissolve { if (state.settled) 1f else smooth(.04f, .5f, progress.value) }
        ) {
            Box(
                Modifier
                    .fillMaxSize()
                    .graphicsLayer { if (!state.settled) translationY = slab(size, this).top * .55f }
                    .onGloballyPositioned { page = it }
            ) { content() }
        }
        if (!state.settled && song != null && state.large?.isAttached == true) {
            val corner = remember {
                object : Shape {
                    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density) =
                        Outline.Rounded(RoundRect(Rect(0f, 0f, size.width, size.height), CornerRadius(size.minDimension *
                            lerp(.3f, .085f, progress.value.coerceIn(0f, 1f)))))
                }
            }
            Box(
                Modifier
                    .layout { measurable, constraints ->
                        val large = state.large.within(page) ?: Rect.Zero
                        val small = state.small.within(host)
                            ?: Rect(large.center.x, constraints.maxHeight.toFloat(), large.center.x, constraints.maxHeight.toFloat()).inflate(22.dp.toPx())
                        val at = flight(small, large, progress.value)
                        val side = at.width.roundToInt().coerceAtLeast(1)
                        val child = measurable.measure(Constraints.fixed(side, side))
                        layout(constraints.maxWidth, constraints.maxHeight) {
                            child.placeWithLayer(at.left.roundToInt(), at.top.roundToInt()) { alpha = smooth(0f, .03f, progress.value) }
                        }
                    }
                    .shadow(18.dp, corner)
            ) {
                SongArtwork(song.coverColorSeed, Modifier.fillMaxSize(), song.albumArtUri, song.uri, cornerRadius = 0.dp, large = true)
            }
        }
        }
    }
}
