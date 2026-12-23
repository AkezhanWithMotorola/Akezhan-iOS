package com.lormusic.app.ui.components

import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

private val GLOW = listOf(Color(0xFF5AC8FA), Color(0xFF5E5CE6), Color(0xFFBF5AF2), Color(0xFFFF375F), Color(0xFFFF9F0A), Color(0xFF64D2FF))

/** Six dots in a ring that take turns to swell, and a label with light running over it. */
@Composable
fun LorraineThinking(label: String, modifier: Modifier = Modifier) {
    val time = rememberInfiniteTransition(label = "thinking")
    val turn = time.animateFloat(0f, 1f, infiniteRepeatable(tween(1600, easing = LinearEasing)), label = "turn")
    val color = MaterialTheme.colorScheme.onSurface
    Row(modifier.padding(horizontal = 14.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Canvas(Modifier.size(20.dp)) {
            val ring = size.minDimension * .34f
            rotate(turn.value * 60f) {
                repeat(6) { i ->
                    val angle = i / 6f * 2f * PI.toFloat()
                    val swell = .5f + .5f * sin((turn.value + i / 6f) * 2f * PI.toFloat())
                    drawCircle(androidx.compose.ui.graphics.lerp(color, GLOW[i], .75f), size.minDimension * (.075f + .065f * swell),
                        center + Offset(cos(angle), sin(angle)) * ring, alpha = .5f + .5f * swell)
                }
            }
        }
        Text(label, Modifier
            .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
            .drawWithContent {
                drawContent()
                val at = (turn.value * 1.8f - .4f) * size.width
                drawRect(Brush.horizontalGradient(listOf(Color.Black.copy(alpha = .45f), Color.Black, Color.Black.copy(alpha = .45f)),
                    at - size.width * .35f, at + size.width * .35f), blendMode = BlendMode.DstIn)
            }, style = MaterialTheme.typography.bodyMedium, color = color)
    }
}

/** Colored light which rises from the bottom edge and fades, each time [trigger] changes. Takes no touches. */
@Composable
fun LorraineGlow(trigger: Int, modifier: Modifier = Modifier) {
    val light = remember { Animatable(0f) }
    LaunchedEffect(trigger) {
        if (trigger == 0) return@LaunchedEffect
        light.snapTo(0f)
        light.animateTo(1f, tween(420, easing = FastOutSlowInEasing))
        light.animateTo(0f, tween(1500, easing = LinearOutSlowInEasing))
    }
    Canvas(modifier.fillMaxSize()) {
        val seen = light.value
        if (seen <= 0f) return@Canvas
        val radius = size.width * .42f
        GLOW.take(5).forEachIndexed { i, color ->
            val at = Offset(size.width * (i + .5f) / 5f, size.height)
            scale(1f, .55f + .35f * seen, at) {
                drawRect(Brush.radialGradient(listOf(color.copy(alpha = .42f * seen), Color.Transparent), at, radius),
                    Offset(at.x - radius, at.y - radius), Size(radius * 2f, radius))
            }
        }
    }
}
