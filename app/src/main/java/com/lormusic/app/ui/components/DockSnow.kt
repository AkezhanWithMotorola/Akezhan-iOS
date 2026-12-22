package com.lormusic.app.ui.components

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.luminance
import com.lormusic.app.data.SnowField
import kotlinx.coroutines.delay

/** Fainter snow for surfaces with text. */
const val SNOW_BEHIND_TEXT = .45f

val LocalDockSnow = compositionLocalOf { false }

/**
 * Snow falling inside a glass dock element, behind its content so that text stays readable. The clip gives it a layer of its own, so a new snow frame
 * does not re-record the glass underneath. Stands still when system animations are off.
 */
@Composable
fun Modifier.dockSnow(shape: Shape, intensity: Float = 1f): Modifier {
    if (!LocalDockSnow.current) return this
    val seconds = remember { mutableFloatStateOf(0f) }
    LaunchedEffect(Unit) {
        if (coroutineContext[MotionDurationScale]?.scaleFactor == 0f) return@LaunchedEffect
        var start = -1L
        while (true) {
            withFrameNanos { now ->
                if (start < 0L) start = now
                seconds.floatValue = (now - start) / 1_000_000_000f
            }
            delay(30) // Slow snow looks the same at ~30 fps and is easier on the battery.
        }
    }
    val light = MaterialTheme.colorScheme.surface.luminance() > .5f
    val color = if (light) Color(0xFF6F9CCB) else Color.White
    return clip(shape).drawWithCache {
        val width = size.width / density
        val height = size.height / density
        val flakes = SnowField.create(width)
        onDrawBehind {
            val time = seconds.floatValue
            flakes.forEach { flake ->
                drawCircle(
                    color = color,
                    radius = flake.radius * density,
                    center = Offset(flake.x(time, width) * density, flake.y(time, height) * density),
                    alpha = flake.alpha * intensity,
                )
            }
        }
    }
}
