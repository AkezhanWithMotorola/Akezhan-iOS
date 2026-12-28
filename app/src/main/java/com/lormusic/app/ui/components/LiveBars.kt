package com.lormusic.app.ui.components

import androidx.annotation.OptIn
import androidx.compose.foundation.Canvas
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.media3.common.util.UnstableApi
import com.lormusic.app.service.AudioLevels
import kotlin.math.exp

/** Gathers the bands of the sound into [count] bars. */
internal fun gather(bands: FloatArray, count: Int): FloatArray = FloatArray(count) { bar ->
    val from = bar * bands.size / count
    val to = maxOf(from + 1, (bar + 1) * bands.size / count)
    var sum = 0f
    for (i in from until minOf(to, bands.size)) sum += bands[i]
    sum / (to - from)
}

/** Heights which jump up with a beat and sink back slowly, like the needles of a meter. */
@Stable
internal class LiveLevels(count: Int) {
    private val heights = FloatArray(count)
    private var frame by mutableIntStateOf(0)
    /** Reading it in a draw block redraws only that block. */
    val values: FloatArray get() { frame; return heights }
    val loudness: Float get() = values.average().toFloat()

    fun move(target: FloatArray, seconds: Float) {
        for (i in heights.indices) {
            val speed = if (target[i] > heights[i]) 38f else 9f
            heights[i] += (target[i] - heights[i]) * (1f - exp(-speed * seconds))
        }
        frame++
    }
    val still get() = heights.all { it < .004f }
}

/** Follows the music while [active], then settles and rests: a paused player costs nothing. */
@OptIn(UnstableApi::class)
@Composable
internal fun rememberLiveLevels(count: Int, active: Boolean): LiveLevels {
    val levels = remember(count) { LiveLevels(count) }
    LaunchedEffect(levels, active) {
        var last = withFrameNanos { it }
        val silence = FloatArray(count)
        while (active || !levels.still) { withFrameNanos { now ->
            levels.move(if (active) gather(AudioLevels.now(), count) else silence, ((now - last) / 1e9f).coerceIn(0f, .1f))
            last = now
        }; com.lormusic.app.Strength.breathe() }
    }
    return levels
}

/** Small bars over a cover or a number of a track. They dance to what is really playing. */
@Composable
fun AnimatedEqualizerBars(modifier: Modifier = Modifier, color: Color = MaterialTheme.colorScheme.primary, barCount: Int = 4) {
    val levels = rememberLiveLevels(barCount, true)
    Canvas(modifier) {
        val gap = minOf(3.dp.toPx(), size.width / (barCount * 3f))
        val width = (size.width - gap * (barCount - 1)) / barCount
        levels.values.forEachIndexed { i, level ->
            val height = (size.height * (.16f + .84f * level)).coerceAtLeast(width)
            drawRoundRect(color, Offset(i * (width + gap), size.height - height), Size(width, height), CornerRadius(width / 2f))
        }
    }
}

/** A row of capsules along the whole bar: bass in the middle, treble at both ends. */
@Composable
internal fun LiveSpectrum(active: Boolean, color: Color, modifier: Modifier = Modifier) {
    val levels = rememberLiveLevels(BARS, active)
    Canvas(modifier) {
        val count = BARS * 2 - 1
        val step = size.width / count
        val width = minOf(step * .55f, 4.dp.toPx())
        val values = levels.values
        repeat(count) { i ->
            val far = kotlin.math.abs(i - (BARS - 1))
            val height = (size.height * values[far]).coerceAtLeast(width)
            drawRoundRect(color, Offset(step * (i + .5f) - width / 2f, (size.height - height) / 2f), Size(width, height), CornerRadius(width / 2f),
                alpha = 1f - .55f * far / BARS)
        }
    }
}
private const val BARS = 18
