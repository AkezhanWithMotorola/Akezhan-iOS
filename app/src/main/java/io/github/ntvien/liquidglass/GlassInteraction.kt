/*
 * Press / drag effect for glass (the glass swells, tilts toward the finger and glints at the touch point).
 * Ported from Kyant0/AndroidLiquidGlass (catalog: InteractiveHighlight.kt, DragGestureInspector.kt, LiquidButton.kt),
 * Copyright Kyant, Apache License 2.0. https://github.com/Kyant0/AndroidLiquidGlass
 * Modified for liquid-glass: spring parameters exposed, wrapped into a reusable GlassInteraction.
 */
package io.github.ntvien.liquidglass

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.Stable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.findRootCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.toSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.fastCoerceIn
import androidx.compose.ui.util.fastFirstOrNull
import io.github.ntvien.liquidglass.internal.backdrop.RuntimeShader
import io.github.ntvien.liquidglass.internal.backdrop.asComposeShader
import io.github.ntvien.liquidglass.internal.backdrop.isRuntimeShaderSupported
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.tanh

/** Spectrum around the rim; ends with the first color so that the sweep has no seam. */
internal val RainbowRim = listOf(
    Color(0xFF5AC8FA), Color(0xFF7D7AFF), Color(0xFFFF6BD6), Color(0xFFFF8A65),
    Color(0xFFFFE066), Color(0xFF6BF0A0), Color(0xFF5AC8FA),
)

/**
 * Press state of a glass element: it swells when pressed, tilts toward the finger while dragged and glints at the
 * touch point. It never consumes touches, so `clickable` on the same element still receives the tap.
 *
 * Create it with [rememberGlassInteraction] and pass it to [liquidGlass]. [LiquidSurface] does this for you when it
 * has an `onClick`. All values are read in the draw/layer phase: pressing does not recompose.
 */
@Stable
public class GlassInteraction internal constructor(
    private val scope: CoroutineScope,
    dampingRatio: Float,
    stiffness: Float,
    private val stretchCards: Boolean,
) {
    private val pressSpec = spring(dampingRatio, stiffness, 0.001f)
    private val press = Animatable(0f, 0.001f)
    private var position by mutableStateOf(Offset.Zero)
    private var start = Offset.Zero

    /** 0 = released, 1 = fully pressed. */
    public val pressProgress: Float get() = press.value

    /** Finger offset from where the press started. */
    public val dragOffset: Offset get() = position - start

    private val shader = if (isRuntimeShaderSupported()) {
        RuntimeShader(
            """
layout(color) uniform half4 color;
uniform float radius;
uniform float2 position;
half4 main(float2 coord) {
    float dist = distance(coord, position);
    float intensity = 1.0 - smoothstep(radius * 0.5, radius, dist);
    return color * intensity;
}"""
        )
    } else {
        null
    }

    /** Bounded stretch with a spring return, including gestures that end during a scroll. */
    internal fun stretchLayer(shape: Shape): (GraphicsLayerScope.() -> Unit)? {
        if (shape !is RoundedCornerShape) return null
        return stretch@{
            if (!size.isSpecified || size.minDimension <= 1f ||
                !stretchCards && !isCircularGlassBounds(
                    size.width, size.height,
                    shape.topStart.toPx(size, this), shape.topEnd.toPx(size, this),
                    shape.bottomEnd.toPx(size, this), shape.bottomStart.toPx(size, this),
                )
            ) return@stretch
            val stretch = stretch(size, this)
            translationX = stretch.shift.x
            translationY = stretch.shift.y
            scaleX = stretch.scaleX
            scaleY = stretch.scaleY
        }
    }

    private var place = Rect.Zero
    private var window = Size.Zero

    /** Remembers where the element is, so that its stretch can stay clear of the window edges. */
    internal val placeModifier: Modifier = Modifier.onGloballyPositioned {
        place = Rect(it.positionInRoot(), it.size.toSize())
        window = it.findRootCoordinates().size.toSize()
    }

    /** Glass that would touch the edge of the window is pushed back from it. Gaps are what is left on both sides. */
    private fun Density.awayFromEdge(before: Float, after: Float, progress: Float): Float {
        if (window.minDimension <= 0f) return 0f
        val margin = 10.dp.toPx()
        // An element that rests closer than that, or partly off screen, has nowhere to go.
        if (before < -margin || after < -margin) return 0f
        return ((margin - before).coerceAtLeast(0f) - (margin - after).coerceAtLeast(0f)) * progress
    }

    internal class Stretch(val shift: Offset, val scaleX: Float, val scaleY: Float)

    /** Current deformation of an element of this size; whatever sits on the glass applies the same one. */
    internal fun stretch(size: Size, density: Density): Stretch = with(density) {
        val progress = press.value.coerceIn(0f, 1f)
        if (progress == 0f || size.minDimension <= 1f) return Stretch(Offset.Zero, 1f, 1f)
        val drag = dragOffset / size.minDimension
        val x = tanh(drag.x * 2f)
        val y = tanh(drag.y * 2f)
        val shift = 7.dp.toPx() * progress
        val swell = 6.dp.toPx() * progress
        val pull = 8.dp.toPx() * progress
        val growX = swell + pull * abs(x)
        val growY = swell + pull * abs(y)
        Stretch(
            Offset(
                shift * x + awayFromEdge(place.left + shift * x - growX / 2f, window.width - place.right - shift * x - growX / 2f, progress),
                shift * y + awayFromEdge(place.top + shift * y - growY / 2f, window.height - place.bottom - shift * y - growY / 2f, progress),
            ),
            1f + growX / size.width,
            1f + growY / size.height,
        )
    }

    /** The rim splits light into a rainbow while the glass is pressed. */
    internal fun rainbowModifier(shape: Shape): Modifier = Modifier.drawWithCache {
        val outline = shape.createOutline(size, layoutDirection, this)
        val brush = Brush.sweepGradient(RainbowRim)
        val wide = Stroke(5.dp.toPx())
        val thin = Stroke(2.dp.toPx())
        onDrawWithContent {
            drawContent()
            val progress = press.value.coerceIn(0f, 1f)
            if (progress > 0f) {
                drawOutline(outline, brush, alpha = .22f * progress, style = wide)
                drawOutline(outline, brush, alpha = .75f * progress, style = thin)
            }
        }
    }

    /** Glint at the touch point. */
    internal val highlightModifier: Modifier = Modifier.drawWithContent {
        val progress = press.value.coerceIn(0f, 1f)
        if (progress > 0f && size.minDimension > 0f) {
            if (shader != null) {
                drawRect(Color.White.copy(alpha = 0.025f * progress), blendMode = BlendMode.Plus)
                val p = position
                shader.setColorUniform("color", Color.White.copy(alpha = 0.095f * progress))
                shader.setFloatUniform("radius", size.minDimension * 1.5f)
                shader.setFloatUniform("position", p.x.fastCoerceIn(0f, size.width), p.y.fastCoerceIn(0f, size.height))
                drawRect(ShaderBrush(shader.asComposeShader()), blendMode = BlendMode.Plus)
            } else {
                drawRect(Color.White.copy(alpha = 0.09f * progress), blendMode = BlendMode.Plus)
            }
        }
        drawContent()
    }

    internal val gestureModifier: Modifier = Modifier.pointerInput(this) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            start = down.position
            position = start
            scope.launch { press.animateTo(1f, pressSpec) }
            try {
                // Wait for the same down event to finish before checking for consumed moves.
                awaitPointerEvent(PointerEventPass.Final)
                trackDrag(down.id) { change -> position = change.position }
            } finally {
                // Release on cancellation as well as finger-up, without re-centering the lens abruptly.
                scope.launch { press.animateTo(0f, pressSpec) }
            }
        }
    }
}

/**
 * Remembers a [GlassInteraction] for a pressable glass element.
 *
 * @param dampingRatio spring damping of the press; lower bounces more.
 * @param stiffness spring stiffness of the press.
 */
@Composable
public fun rememberGlassInteraction(
    dampingRatio: Float = 0.5f,
    stiffness: Float = 300f,
    stretchCards: Boolean = false,
): GlassInteraction {
    val scope = rememberCoroutineScope()
    return remember(scope, dampingRatio, stiffness, stretchCards) {
        GlassInteraction(scope, dampingRatio, stiffness, stretchCards)
    }
}

/** Observe final events without consuming clicks or competing with a scrollable parent. */
private suspend fun AwaitPointerEventScope.trackDrag(
    pointerId: PointerId,
    onDrag: (PointerInputChange) -> Unit,
): PointerInputChange? {
    var pointer = pointerId
    while (true) {
        val event = awaitPointerEvent(PointerEventPass.Final)
        val change = event.changes.fastFirstOrNull { it.id == pointer } ?: return null
        if (change.changedToUpIgnoreConsumed()) {
            val other = event.changes.fastFirstOrNull { it.pressed } ?: return change
            pointer = other.id
            continue
        }
        if (change.isConsumed) return null
        if (change.previousPosition != change.position) onDrag(change)
    }
}
