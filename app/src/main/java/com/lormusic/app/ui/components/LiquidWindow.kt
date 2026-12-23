package com.lormusic.app.ui.components

import androidx.activity.compose.BackHandler
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.CornerSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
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
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import com.lormusic.app.data.Box4
import com.lormusic.app.data.LiquidGeometry
import com.lormusic.app.data.LiquidGeometry.smooth
import io.github.ntvien.liquidglass.RainbowRim
import kotlinx.coroutines.CancellationException
import com.lormusic.app.haptic
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import kotlin.math.PI
import kotlin.math.roundToInt
import kotlin.math.sin
import io.github.ntvien.liquidglass.liquidGlass as sceneLiquidGlass

/** How far the window follows the back gesture before the finger is lifted. */
private const val GESTURE_TRAVEL = .16f

/** Transition of one [LiquidWindow]. Keep it next to the state which opens the window. */
@Stable
class LiquidWindowState(open: Boolean) {
    internal val progress = Animatable(if (open) 1f else 0f)
    internal var present by mutableStateOf(open)
    /** The window covers everything and does not move: the page below may leave the composition. */
    val settled by derivedStateOf { present && progress.value >= 1f && !progress.isRunning }
    val visible get() = present
}

@Composable
fun rememberLiquidWindowState(open: Boolean): LiquidWindowState = remember { LiquidWindowState(open) }

private class SlabShape(private val box: Box4, private val corner: Float) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline =
        Outline.Rounded(RoundRect(Rect(box.left, box.top, box.right, box.bottom), CornerRadius(corner)))
}

/**
 * Full-screen window that grows out of the element at [origin] (root pixels). The element turns into a slab of
 * liquid glass, stretches over the page with a rainbow rim and becomes the window; closing plays it backwards. The
 * back gesture drags the same transition, so letting go continues from where the finger left it.
 *
 * @param cover what the element looked like; it dissolves into the glass.
 * @param shrink the page itself shrinks to the width of the slab, like an app returning to its icon. Such a window
 * has no glass: its slab is the page.
 */
@Composable
fun LiquidWindow(
    state: LiquidWindowState,
    open: Boolean,
    origin: Rect?,
    onBack: () -> Unit,
    originCorner: Dp = 22.dp,
    shrink: Boolean = false,
    cover: (@Composable () -> Unit)? = null,
    content: @Composable () -> Unit,
) {
    val progress = state.progress
    LaunchedEffect(open) {
        if (open) {
            state.present = true
            if (progress.value < 1f) progress.animateTo(1f, spring(.9f, 190f, .0005f))
        } else if (state.present) {
            progress.animateTo(0f, spring(Spring.DampingRatioNoBouncy, 300f, .002f))
            state.present = false
        }
    }
    if (!open && !state.present) return
    GestureBack(open, { progress.snapTo(1f - GESTURE_TRAVEL * it) }, { progress.animateTo(1f, spring(.9f, 400f)) }, onBack)

    var place by remember { mutableStateOf(Offset.Zero) }
    fun box(size: Size, density: Density): Box4 {
        val from = origin?.translate(-place) ?: Rect(size.width * .3f, size.height * .4f, size.width * .7f, size.height * .6f)
        return LiquidGeometry.morph(Box4(from.left, from.top, from.right, from.bottom), size.width, size.height,
            progress.value.coerceIn(0f, 1f), with(density) { 14.dp.toPx() })
    }
    fun corner(density: Density) = with(density) { lerp(originCorner.toPx(), 40.dp.toPx(), smooth(0f, .4f, progress.value)) }

    val glass = !shrink && LocalLiquidGlassEnabled.current && !LocalPureMaterialYou.current && isLiquidGlassSupported()
    val background = MaterialTheme.colorScheme.background
    Box(
        Modifier
            .fillMaxSize()
            .onGloballyPositioned { place = it.positionInRoot() }
            .drawBehind { if (!state.settled) drawRect(Color.Black, alpha = .34f * progress.value.coerceIn(0f, 1f)) }
            // While it moves the window belongs to nobody: no taps on the page below or on half-open content.
            .then(if (open) Modifier else Modifier.pointerInput(Unit) {
                awaitEachGesture { awaitPointerEvent(PointerEventPass.Initial).changes.forEach { it.consume() } }
            })
    ) {
        // The glass and the page bend alike, each in a layer of its own: glass which joins a layer that already
        // exists stays invisible in it. The shade behind them does not bend.
        @Composable
        fun Modifier.bent() = jellyWarp({ state.settled }, { progress.value },
            { size -> box(size, this).let { Rect(it.left, it.top, it.right, it.bottom) } }, { origin?.translate(-place) })
        if (!state.settled) Box(Modifier.fillMaxSize().bent()) {
            val shape = remember {
                RoundedCornerShape(object : CornerSize {
                    override fun toPx(shapeSize: Size, density: Density) = corner(density).coerceAtMost(shapeSize.minDimension / 2f)
                })
            }
            Box(
                Modifier
                    .layout { measurable, constraints ->
                        val full = Size(constraints.maxWidth.toFloat(), constraints.maxHeight.toFloat())
                        val at = box(full, this)
                        val child = measurable.measure(Constraints.fixed(at.width.roundToInt().coerceAtLeast(1), at.height.roundToInt().coerceAtLeast(1)))
                        layout(constraints.maxWidth, constraints.maxHeight) { child.place(at.left.roundToInt(), at.top.roundToInt()) }
                    }
                    .then(if (glass) Modifier.sceneLiquidGlass(
                        headerGlassStyle(true, dock = true).copy(blur = 18.dp, lensHeight = 30.dp, lensAmount = 80.dp), shape)
                        // The element may be see-through, so a slab without glass appears under it little by little.
                        else Modifier.clip(shape).drawBehind { drawRect(background, alpha = if (shrink) smooth(0f, .2f, progress.value) else 1f) })
                    .drawWithContent {
                        drawContent()
                        val shine = sin(PI.toFloat() * progress.value.coerceIn(0f, 1f))
                        if (glass && shine > 0f) {
                            val radius = CornerRadius(shape.topStart.toPx(size, this))
                            val brush = Brush.sweepGradient(RainbowRim)
                            for ((width, alpha) in RIM) drawRoundRect(brush, cornerRadius = radius, alpha = alpha * shine, style = Stroke(width.dp.toPx()))
                        }
                    }
            ) {
                cover?.let {
                    Box(Modifier.fillMaxSize().clip(shape).dissolve { 1f - smooth(0f, .38f, progress.value) }) { it() }
                }
            }
        }
        Box(
            Modifier
                .fillMaxSize()
                .bent()
                .graphicsLayer {
                    if (state.settled) return@graphicsLayer
                    shape = SlabShape(box(size, this), corner(this))
                    clip = true
                }
                .dissolve { if (state.settled) 1f else if (shrink) smooth(.1f, .45f, progress.value) else smooth(.3f, .74f, progress.value) }
        ) {
            Box(
                Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        if (state.settled) return@graphicsLayer
                        if (shrink) {
                            val at = box(size, this)
                            transformOrigin = TransformOrigin(0f, 0f)
                            translationX = at.left
                            translationY = at.top
                            scaleX = at.width / size.width.coerceAtLeast(1f)
                            scaleY = scaleX
                            return@graphicsLayer
                        }
                        val center = origin?.translate(-place)?.center
                        transformOrigin = if (center == null || size.minDimension <= 0f) TransformOrigin.Center
                            else TransformOrigin(center.x / size.width, center.y / size.height)
                        scaleX = lerp(.8f, 1f, progress.value.coerceIn(0f, 1f))
                        scaleY = scaleX
                    }
            ) { content() }
        }
    }
}

private val RIM = listOf(10f to .10f, 5f to .22f, 2f to .8f)

/** Back handling whose gesture drives the caller's own animation; it never plays one itself. */
@Composable
internal fun GestureBack(enabled: Boolean, onProgress: suspend (Float) -> Unit, onCancel: suspend () -> Unit, onBack: () -> Unit) {
    val context = LocalContext.current
    val predictive = remember(context) { predictiveBackPreference(context) }
    val commit by rememberUpdatedState(onBack)
    val view = androidx.compose.ui.platform.LocalView.current
    BackHandler(enabled && !predictive.value) { commit() }
    PredictiveBackHandler(enabled && predictive.value) { events ->
        try {
            events.collect { onProgress(it.progress.coerceIn(0f, 1f)) }
        } catch (cancelled: CancellationException) {
            withContext(NonCancellable) { onCancel() }
            throw cancelled
        }
        view.haptic(com.lormusic.app.Haptic.SNAP)
        commit()
    }
}

/** A page under a [LiquidWindow]: it keeps its state but is neither drawn nor touched while the window covers it. */
fun Modifier.beneath(window: LiquidWindowState): Modifier = layout { measurable, constraints ->
    val page = measurable.measure(constraints)
    layout(page.width, page.height) { if (!window.settled) page.place(0, 0) }
}
