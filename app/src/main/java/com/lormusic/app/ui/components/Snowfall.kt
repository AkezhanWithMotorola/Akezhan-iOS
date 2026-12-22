package com.lormusic.app.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import com.lormusic.app.data.SnowDrift
import com.lormusic.app.data.SnowSimulation
import kotlinx.coroutines.delay

val LocalDockSnow = compositionLocalOf { false }

/** Connects dock elements with the overlay whose snow lands on them. Null where it does not snow. */
val LocalSnowfall = compositionLocalOf<SnowfallState?> { null }

@Stable
class SnowfallState {
    internal val simulation = SnowSimulation()
    /** Read while drawing only: a new frame redraws the snow without recomposing anything. */
    internal val frame = mutableIntStateOf(0)
    internal var overlay = Offset.Zero
    internal val owners = mutableMapOf<String, Any>()
}

/** Falling flakes. Has no pointer input, so touches reach the content below. */
@Composable
fun SnowfallOverlay(state: SnowfallState, modifier: Modifier = Modifier, running: Boolean = true) {
    LaunchedEffect(state, running) {
        if (!running) return@LaunchedEffect
        if (coroutineContext[MotionDurationScale]?.scaleFactor == 0f) {
            withFrameNanos { }
            state.owners.keys.forEach { state.simulation.drift(it).fill() }
            state.frame.intValue++
            return@LaunchedEffect
        }
        var last = -1L
        while (true) {
            withFrameNanos { now ->
                if (last >= 0L) state.simulation.step((now - last) / 1_000_000_000f)
                last = now
                state.frame.intValue++
            }
            delay(12) // Skips every other frame on fast displays; slow snow does not need them.
        }
    }
    val color = if (isLightSurface()) Color(0xFF8DB2DB) else Color.White
    Canvas(modifier.onGloballyPositioned { state.overlay = it.positionInRoot() }) {
        state.frame.intValue
        state.simulation.resize(size.width / density, size.height / density)
        state.simulation.flakes.forEach { flake ->
            // A landed flake flattens and fades while the drift below it grows by the same snow.
            val melt = flake.landing
            val rx = flake.radius * (1f + 1.6f * melt) * density
            val ry = flake.radius * (1f - .7f * melt) * density
            drawOval(
                color = color,
                topLeft = Offset(flake.x * density - rx, flake.y * density - ry),
                size = Size(rx * 2f, ry * 2f),
                alpha = flake.alpha * (1f - melt),
            )
        }
    }
}

/** Lets snow gather on top of a capsule-shaped element. [name] keeps the drift when the element is recreated. */
@Composable
fun Modifier.snowDrift(name: String): Modifier {
    val state = LocalSnowfall.current ?: return this
    val density = LocalDensity.current.density
    val owner = remember { Any() }
    DisposableEffect(state, name) {
        onDispose {
            if (state.owners[name] === owner) {
                state.owners.remove(name)
                state.simulation.remove(name)
            }
        }
    }
    val drift = remember(state, name) { state.simulation.drift(name) }
    val light = isLightSurface()
    val colors = if (light) listOf(Color(0xFFF4F9FF), Color(0xFFA9C7E8)) else listOf(Color.White, Color(0xFFCBDDF2))
    return onGloballyPositioned { coordinates: LayoutCoordinates ->
        val at = coordinates.positionInRoot() - state.overlay
        drift.resize(coordinates.size.width / density, coordinates.size.height / density)
        state.owners[name] = owner
        state.simulation.place(name, at.x / density, at.y / density)
    }.drawWithCache {
        val path = Path()
        val brush = Brush.verticalGradient(colors, startY = -SnowDrift.MAX_DEPTH * density, endY = 5f * density)
        onDrawWithContent {
            drawContent()
            state.frame.intValue
            path.trace(drift, density)
            drawPath(path, brush)
        }
    }
}

private fun Path.trace(drift: SnowDrift, density: Float) {
    rewind()
    if (drift.width <= 0f) return
    var open = false
    for (i in 0 until SnowDrift.COLUMNS) {
        val x = drift.columnX(i)
        val y = drift.edge(x) - drift.heights[i]
        if (!open) { moveTo(x * density, y * density); open = true } else lineTo(x * density, y * density)
    }
    // The underside hugs the rim, slightly overlapping it where the snow is deep.
    for (i in SnowDrift.COLUMNS - 1 downTo 0) {
        val x = drift.columnX(i)
        lineTo(x * density, (drift.edge(x) + drift.heights[i] * .22f) * density)
    }
    close()
}

@Composable
private fun isLightSurface() = MaterialTheme.colorScheme.surface.luminance() > .5f
