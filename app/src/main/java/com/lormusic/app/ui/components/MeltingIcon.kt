package com.lormusic.app.ui.components

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.lormusic.app.data.LiquidGeometry
import kotlinx.coroutines.flow.collectLatest
import kotlin.math.acos
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/** Icon at the top of a scrolling page that melts into the front camera, like the avatar in Telegram. */
@Stable
class MeltState(
    internal val scroll: ScrollState,
    /** Bottom of the page header, root pixels. */
    private val headerBottom: FloatState,
) {
    /** Resting place of the icon in the page, measured as if nothing was scrolled. Root pixels. */
    internal var rest by mutableStateOf<Rect?>(null)

    /** Scroll distance of the whole transition. It ends before the text below the icon slides under the header. */
    internal val distance: Float get() {
        val at = rest ?: return 0f
        val way = minOf(at.center.y, (at.bottom - headerBottom.floatValue).coerceAtLeast(at.height * .8f))
        return if (scroll.maxValue in 1..<Int.MAX_VALUE) minOf(way, scroll.maxValue.toFloat()) else way
    }

    val progress: Float get() = distance.let { if (it <= 0f) 0f else (scroll.value / it).coerceIn(0f, 1f) }

    /** The page title steps aside while the icon passes over it. */
    val titleAlpha: Float get() = if (rest == null) 1f else
        maxOf(1f - LiquidGeometry.smooth(.12f, .34f, progress), LiquidGeometry.smooth(.8f, 1f, progress))
}

/** Never rests halfway: finishes the drop or gives the icon back. */
@Composable
fun SettleMelt(state: MeltState) = LaunchedEffect(state) {
    snapshotFlow { state.scroll.isScrollInProgress }.collectLatest { moving ->
        val at = state.progress
        if (!moving && at > 0f && at < 1f) state.scroll.animateScrollTo(if (at < .45f) 0 else state.distance.toInt() + 1)
    }
}

/** Reserves the icon's place in the page and stays tappable; [MeltingIcon] draws the icon itself. */
fun Modifier.meltAnchor(state: MeltState): Modifier = onGloballyPositioned {
    val at = it.positionInRoot()
    val size = it.size
    val top = at.y + state.scroll.value
    state.rest = Rect(at.x, top, at.x + size.width, top + size.height)
}.graphicsLayer { alpha = 0f }

private class IconShape(private val corner: Dp, private val roundness: Float) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline = Outline.Rounded(
        RoundRect(Rect(Offset.Zero, size), CornerRadius(lerp(with(density) { corner.toPx() }, size.minDimension / 2f, roundness))))
}

/** Draws [icon] on its way from the page into the camera. Put it above the header. Takes no input. */
@Composable
fun MeltingIcon(state: MeltState, size: Dp, corner: Dp, color: Color, icon: @Composable () -> Unit) {
    val view = LocalView.current
    var place by remember { mutableStateOf(Offset.Zero) }
    var width by remember { mutableFloatStateOf(0f) }
    fun frame(density: Density): LiquidGeometry.Melt? {
        val rest = state.rest ?: return null
        val at = rest.translate(-place)
        val hole = cameraHole(view, width, density)
        return LiquidGeometry.melt(state.progress, at.center.x, at.center.y, at.width, hole.center.x - place.x, hole.center.y - place.y, hole.width / 2f)
    }
    val neck = remember { Path() }
    Box(
        Modifier
            .fillMaxSize()
            .clearAndSetSemantics { }
            .onGloballyPositioned { place = it.positionInRoot(); width = it.size.width.toFloat() }
            .drawBehind {
                val at = frame(this) ?: return@drawBehind
                if (at.dropRadius <= 0f || at.size <= 1f) return@drawBehind
                val hole = Offset(at.centerX, cameraHole(view, width, this).center.y - place.y)
                val center = Offset(at.centerX, at.centerY)
                val end = androidx.compose.ui.graphics.lerp(color, Color.Black, at.darkness)
                drawCircle(Color.Black, at.dropRadius, hole)
                neck.connect(hole, at.dropRadius, center, at.size / 2f * .98f, at.neck)
                drawPath(neck, Brush.verticalGradient(listOf(Color.Black, end), hole.y, center.y.coerceAtLeast(hole.y + 1f)))
            }
    ) {
        Box(
            Modifier
                .size(size)
                .graphicsLayer {
                    val at = frame(this)
                    if (at == null || at.size < 1f) { alpha = 0f; return@graphicsLayer }
                    val scale = at.size / this.size.width
                    scaleX = scale
                    scaleY = scale
                    translationX = at.centerX - this.size.width / 2f
                    translationY = at.centerY - this.size.height / 2f
                    shape = IconShape(corner, at.roundness)
                    clip = true
                }
                .drawWithContent {
                    drawContent()
                    val dark = frame(this)?.darkness ?: 0f
                    if (dark > 0f) drawRect(Brush.verticalGradient(listOf(Color.Black, Color.Black.copy(alpha = dark))), alpha = dark)
                }
        ) { icon() }
    }
}

/** Punch hole near the middle of the top edge; without one the drop hangs from the edge itself. */
private fun cameraHole(view: android.view.View, width: Float, density: Density): Rect {
    val cutout = ViewCompat.getRootWindowInsets(view)?.displayCutout?.boundingRects
        ?.firstOrNull { it.top < view.rootView.height / 4 && it.exactCenterX() in width * .35f..width * .65f }
    if (cutout != null) {
        // Some phones report the whole strip above the camera, and a notch is much larger than a drop.
        val radius = minOf(minOf(cutout.width(), cutout.height()) / 2f, with(density) { 18.dp.toPx() })
        return Rect(Offset(cutout.exactCenterX(), cutout.bottom - radius), radius)
    }
    return with(density) { Rect(Offset(width / 2f, -6.dp.toPx()), 15.dp.toPx()) }
}

/** Liquid bridge between two circles: tangent points joined by curves that sag towards the middle. */
private fun Path.connect(a: Offset, ra: Float, b: Offset, rb: Float, strength: Float) {
    rewind()
    val distance = hypot(b.x - a.x, b.y - a.y)
    if (ra <= 0f || rb <= 0f || strength <= 0f || distance <= kotlin.math.abs(ra - rb) + .5f) return
    val direction = atan2(b.y - a.y, b.x - a.x)
    val open = acos(((ra - rb) / distance).coerceIn(-1f, 1f))
    // The bridge thins out with the gap between the circles.
    val gap = ((distance - ra - rb) / (ra + rb)).coerceAtLeast(0f)
    val spread = lerp(.16f, .62f, strength / (1f + gap))
    val angleA = open * spread * 1.25f
    val angleB = Math.PI.toFloat() - (Math.PI.toFloat() - open) * spread
    fun on(c: Offset, r: Float, angle: Float) = Offset(c.x + r * cos(angle), c.y + r * sin(angle))
    val a1 = on(a, ra, direction - angleA)
    val a2 = on(a, ra, direction + angleA)
    val b1 = on(b, rb, direction - angleB)
    val b2 = on(b, rb, direction + angleB)
    val pull = minOf(1f, distance / (ra + rb)) * .55f
    fun handle(p: Offset, angle: Float, r: Float) = Offset(p.x + r * pull * cos(angle), p.y + r * pull * sin(angle))
    val quarter = Math.PI.toFloat() / 2f
    moveTo(a1.x, a1.y)
    handle(a1, direction - angleA + quarter, ra).let { h1 -> handle(b1, direction - angleB - quarter, rb).let { h2 -> cubicTo(h1.x, h1.y, h2.x, h2.y, b1.x, b1.y) } }
    lineTo(b2.x, b2.y)
    handle(b2, direction + angleB + quarter, rb).let { h1 -> handle(a2, direction + angleA - quarter, ra).let { h2 -> cubicTo(h1.x, h1.y, h2.x, h2.y, a2.x, a2.y) } }
    close()
}
