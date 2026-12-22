package com.lormusic.app.ui.components

import android.content.Context
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.sin

val LocalNewYearMode = compositionLocalOf { false }
val LocalSnowMode = compositionLocalOf { false }
val LocalLegacyDesign = compositionLocalOf { false }

private var newYearModeState: MutableState<Boolean>? = null
private var snowModeState: MutableState<Boolean>? = null
private var legacyDesignState: MutableState<Boolean>? = null
private var liquidGlassJoinedNavState: MutableState<Boolean>? = null

fun newYearModePreference(context: Context): MutableState<Boolean> =
    newYearModeState ?: mutableStateOf(
        context.getSharedPreferences("lormusic_extra_prefs", Context.MODE_PRIVATE)
            .getBoolean("new_year_mode", false)
    ).also { newYearModeState = it }

fun setNewYearMode(context: Context, enabled: Boolean) {
    newYearModePreference(context).value = enabled
    context.getSharedPreferences("lormusic_extra_prefs", Context.MODE_PRIVATE)
        .edit().putBoolean("new_year_mode", enabled).apply()
}

fun snowModePreference(context: Context): MutableState<Boolean> =
    snowModeState ?: mutableStateOf(
        context.getSharedPreferences("lormusic_extra_prefs", Context.MODE_PRIVATE)
            .getBoolean("snow_mode", false)
    ).also { snowModeState = it }

fun setSnowMode(context: Context, enabled: Boolean) {
    snowModePreference(context).value = enabled
    context.getSharedPreferences("lormusic_extra_prefs", Context.MODE_PRIVATE)
        .edit().putBoolean("snow_mode", enabled).apply()
}

fun legacyDesignPreference(context: Context): MutableState<Boolean> =
    legacyDesignState ?: mutableStateOf(
        context.getSharedPreferences("lormusic_extra_prefs", Context.MODE_PRIVATE)
            .getBoolean("legacy_design", false)
    ).also { legacyDesignState = it }

fun setLegacyDesign(context: Context, enabled: Boolean) {
    legacyDesignPreference(context).value = enabled
    context.getSharedPreferences("lormusic_extra_prefs", Context.MODE_PRIVATE)
        .edit().putBoolean("legacy_design", enabled).apply()
}

fun liquidGlassJoinedNavPreference(context: Context): MutableState<Boolean> =
    liquidGlassJoinedNavState ?: mutableStateOf(
        context.getSharedPreferences("lormusic_extra_prefs", Context.MODE_PRIVATE)
            .getBoolean("liquid_glass_joined_nav", false)
    ).also { liquidGlassJoinedNavState = it }

fun setLiquidGlassJoinedNav(context: Context, enabled: Boolean) {
    liquidGlassJoinedNavPreference(context).value = enabled
    context.getSharedPreferences("lormusic_extra_prefs", Context.MODE_PRIVATE)
        .edit().putBoolean("liquid_glass_joined_nav", enabled).apply()
}

@Composable
fun NewYearGarland(
    modifier: Modifier = Modifier,
    includeStatusBarPadding: Boolean = true,
    bulbCount: Int = 11
) {
    if (!LocalNewYearMode.current) return
    val transition = rememberInfiniteTransition(label = "newYearGarland")
    val phase by transition.animateFloat(
        initialValue = 0f,
        targetValue = (2.0 * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 3600, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "garlandPhase"
    )

    val bulbColors = listOf(
        Color(0xFFFFD54F), // warm gold
        Color(0xFFFF5252), // ruby red
        Color(0xFF40C4FF), // ice blue
        Color(0xFF69F0AE), // emerald green
        Color(0xFFEA80FC)  // festive violet
    )

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .then(if (includeStatusBarPadding) Modifier.statusBarsPadding() else Modifier)
            .height(28.dp)
    ) {
        val w = size.width
        val topY = 2.dp.toPx()
        val sag = 10.dp.toPx()
        val swags = 3
        val segW = w / swags

        // Draw draped dark-green wire
        val wirePath = Path().apply {
            moveTo(0f, topY)
            for (s in 0 until swags) {
                val x0 = s * segW
                val xMid = x0 + segW * 0.5f
                val x1 = (s + 1) * segW
                quadraticTo(xMid, topY + sag * 1.9f, x1, topY)
            }
        }
        drawPath(
            path = wirePath,
            color = Color(0xFF2E3B33).copy(alpha = 0.85f),
            style = Stroke(width = 1.6.dp.toPx(), cap = StrokeCap.Round)
        )

        // Compute bulb positions along the parabolic swags
        for (i in 0 until bulbCount) {
            val tGlobal = (i + 0.5f) / bulbCount
            val x = tGlobal * w
            val segPos = (tGlobal * swags) % 1f
            // Quadratic bezier Y for (0 -> topY, 0.5 -> topY + sag*1.9, 1 -> topY):
            // y(t) = topY + 2 * (1 - t) * t * (sag * 1.9)
            val wireY = topY + 2f * (1f - segPos) * segPos * (sag * 1.9f)
            val bulbY = wireY + 4.5.dp.toPx()

            val color = bulbColors[i % bulbColors.size]
            val pulse = 0.58f + 0.42f * sin(phase + i * 0.85f).coerceIn(-1f, 1f)
            val glowR = 11.dp.toPx() * (0.85f + 0.25f * pulse)

            // Soft festive glow
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        color.copy(alpha = 0.62f * pulse),
                        color.copy(alpha = 0.18f * pulse),
                        Color.Transparent
                    ),
                    center = Offset(x, bulbY),
                    radius = glowR
                ),
                radius = glowR,
                center = Offset(x, bulbY)
            )

            // Tiny socket cap
            drawLine(
                color = Color(0xFF3E4A42),
                start = Offset(x, wireY),
                end = Offset(x, wireY + 2.5.dp.toPx()),
                strokeWidth = 2.dp.toPx(),
                cap = StrokeCap.Round
            )

            // Glowing bulb body
            drawCircle(
                color = color.copy(alpha = (0.75f + 0.25f * pulse).coerceIn(0f, 1f)),
                radius = 3.2.dp.toPx(),
                center = Offset(x, bulbY)
            )
            // Bright core highlight
            drawCircle(
                color = Color.White.copy(alpha = 0.72f * pulse),
                radius = 1.2.dp.toPx(),
                center = Offset(x - 0.6.dp.toPx(), bulbY - 0.8.dp.toPx())
            )
        }
    }
}

private data class SnowflakeSeed(
    val xFrac: Float,
    val yOffset: Float,
    val speed: Float,
    val radiusDp: Float,
    val alpha: Float,
    val swayAmpDp: Float,
    val swayPhase: Float
)

@Composable
fun SnowfallOverlay(modifier: Modifier = Modifier) {
    if (!LocalSnowMode.current) return
    val flakes = androidx.compose.runtime.remember {
        val rng = java.util.Random(20261225L)
        List(46) {
            SnowflakeSeed(
                xFrac = rng.nextFloat(),
                yOffset = rng.nextFloat(),
                speed = 0.55f + rng.nextFloat() * 0.75f,
                radiusDp = 1.1f + rng.nextFloat() * 1.4f,
                alpha = 0.16f + rng.nextFloat() * 0.34f,
                swayAmpDp = 6f + rng.nextFloat() * 14f,
                swayPhase = rng.nextFloat() * (2.0 * PI).toFloat()
            )
        }
    }
    val transition = rememberInfiniteTransition(label = "snowfall")
    val progress by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 14000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "snowProgress"
    )
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        if (w <= 0f || h <= 0f) return@Canvas
        flakes.forEach { f ->
            val yFrac = (f.yOffset + progress * f.speed) % 1f
            val y = yFrac * h
            val sway = sin((progress * 2.0 * PI * 2.0 + f.swayPhase)).toFloat() * f.swayAmpDp.dp.toPx()
            val x = ((f.xFrac * w + sway) % w + w) % w
            drawCircle(
                color = Color.White.copy(alpha = f.alpha),
                radius = f.radiusDp.dp.toPx(),
                center = Offset(x, y)
            )
        }
    }
}

@Composable
fun NewBadge(modifier: Modifier = Modifier) {
    androidx.compose.material3.Surface(
        shape = androidx.compose.foundation.shape.RoundedCornerShape(7.dp),
        color = androidx.compose.material3.MaterialTheme.colorScheme.primary.copy(alpha = 0.16f),
        border = androidx.compose.foundation.BorderStroke(
            0.6.dp,
            androidx.compose.material3.MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)
        ),
        modifier = modifier
    ) {
        androidx.compose.material3.Text(
            text = "NEW",
            style = androidx.compose.material3.MaterialTheme.typography.labelSmall,
            fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
            color = androidx.compose.material3.MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp)
        )
    }
}
