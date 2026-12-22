package com.lormusic.app.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp

/** Outline between the button and the full window. */
internal fun expandedBounds(origin: Rect, size: Size, progress: Float): Rect = Rect(
    lerp(origin.left, 0f, progress),
    lerp(origin.top, 0f, progress),
    lerp(origin.right, size.width, progress),
    lerp(origin.bottom, size.height, progress),
)

private class ExpandingShape(private val origin: Rect, private val progress: Float, private val corner: Float) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline =
        Outline.Rounded(RoundRect(expandedBounds(origin, size, progress), CornerRadius(corner)))
}

/**
 * Full-screen window which grows out of the button at [origin] (root pixels) and shrinks back into it before it
 * leaves the composition. Without an origin it grows from the middle of the screen.
 */
@Composable
fun ExpandingWindow(visible: Boolean, origin: Rect?, content: @Composable () -> Unit) {
    // Restored after rotation or process death: already open, nothing to play.
    val progress = remember { Animatable(if (visible) 1f else 0f) }
    var present by remember { mutableStateOf(visible) }
    LaunchedEffect(visible) {
        if (visible) {
            present = true
            progress.animateTo(1f, spring(.88f, 260f, .001f))
        } else if (present) {
            progress.animateTo(0f, spring(Spring.DampingRatioNoBouncy, 420f, .001f))
            present = false
        }
    }
    if (!visible && !present) return
    Box(
        Modifier
            .fillMaxSize()
            .drawBehind { drawRect(Color.Black, alpha = .35f * progress.value.coerceIn(0f, 1f)) }
            .graphicsLayer {
                val at = progress.value.coerceAtLeast(0f)
                if (at >= 1f && !progress.isRunning) return@graphicsLayer
                val from = origin ?: Rect(size.width * .45f, size.height * .47f, size.width * .55f, size.height * .53f)
                shape = ExpandingShape(from, at, lerp(22.dp.toPx(), 34.dp.toPx(), at.coerceAtMost(1f)))
                clip = true
                // The button itself shows through at the very start.
                alpha = (at / .12f).coerceIn(0f, 1f)
            }
    ) {
        Box(
            Modifier
                .fillMaxSize()
                .graphicsLayer {
                    val at = progress.value.coerceIn(0f, 1f)
                    val from = origin?.center
                    transformOrigin = if (from == null || size.width <= 0f || size.height <= 0f) TransformOrigin.Center
                        else TransformOrigin(from.x / size.width, from.y / size.height)
                    scaleX = lerp(.72f, 1f, at)
                    scaleY = scaleX
                }
        ) { content() }
    }
}
