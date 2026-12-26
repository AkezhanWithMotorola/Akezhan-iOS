package com.lormusic.app.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Canvas as Paper
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection

/** The colours of the cover for a song without one. @property deep lies behind, @property bright are the waves. */
internal class CoverTones(val deep: Color, val bright: Color)

private val TONES = listOf(
    CoverTones(Color(0xFF381A17), Color(0xFFF2C993)), CoverTones(Color(0xFF09152C), Color(0xFF78ACF9)), CoverTones(Color(0xFF202027), Color(0xFFFFD857)),
    CoverTones(Color(0xFF2C1248), Color(0xFFB59BF1)), CoverTones(Color(0xFF4C001C), Color(0xFFF76C7A)), CoverTones(Color(0xFF00392F), Color(0xFF8CE0C3)),
)

internal val TONE_COUNT = TONES.size
internal fun coverTones(seed: Int) = TONES[Math.floorMod(seed, TONES.size)]

/**
 * The cover of a song which has none. It is a small stage of five layers, one behind the other: the glow, the far wave, the ring with its bubbles, the near wave and the note.
 * When the phone leans, each slides as far as it is away, and what is in front casts its shadow the other way.
 */
@Composable
fun DefaultSongCover(seed: Int, modifier: Modifier = Modifier, showNote: Boolean = true) {
    val tones = coverTones(seed); val tilt = LocalTilt.current
    // The lean is read while drawing: nothing is composed anew.
    Canvas(modifier) { stage(tones, tilt?.value ?: Offset.Zero, showNote) }
}

/** The same as a picture, for places where nothing is drawn by the app: the notification, the lock screen. */
internal fun defaultCoverPicture(seed: Int, side: Int, note: Boolean = true): ImageBitmap = ImageBitmap(side, side).also { picture ->
    CanvasDrawScope().draw(Density(1f), LayoutDirection.Ltr, Paper(picture), Size(side.toFloat(), side.toFloat())) { stage(coverTones(seed), Offset.Zero, note) }
}

/** How far the layers slide, in hundredths of the cover, from the back to the front. The last one is the largest there is room for. */
internal val DEPTHS = floatArrayOf(-7f, -3.5f, 2.5f, 5.5f, 9f)

private fun DrawScope.stage(tones: CoverTones, lean: Offset, note: Boolean) = scale(size.width / 100f, size.height / 100f, Offset.Zero) {
    fun layer(n: Int, draw: DrawScope.() -> Unit) = translate(lean.x * DEPTHS[n], lean.y * DEPTHS[n], draw)
    val shade = lerp(tones.deep, Color.Black, .55f)
    drawRect(tones.deep, size = Size(100f, 100f))
    layer(0) {
        drawCircle(Brush.radialGradient(listOf(lerp(tones.deep, tones.bright, .46f), Color.Transparent), Offset(62f, 40f), 58f), 58f, Offset(62f, 40f))
        drawCircle(Brush.radialGradient(listOf(shade.copy(alpha = .8f), Color.Transparent), Offset(8f, 96f), 60f), 60f, Offset(8f, 96f))
    }
    layer(1) {
        shadow(TOP, shade, lean, 1.4f)
        drawPath(TOP, Brush.linearGradient(listOf(lerp(tones.bright, tones.deep, .16f), lerp(tones.bright, tones.deep, .5f)), Offset(4f, 0f), Offset(44f, 44f)))
    }
    layer(2) {
        drawCircle(tones.bright.copy(alpha = .26f), 33f, Offset(51f, 52f), style = Stroke(.9f))
        drawCircle(tones.bright.copy(alpha = .1f), 39.5f, Offset(51f, 52f), style = Stroke(.6f))
        for ((at, r) in BUBBLES) { drawCircle(tones.bright.copy(alpha = .85f), r, at); drawCircle(Color.White.copy(alpha = .5f), r * .34f, at - Offset(r * .3f, r * .32f)) }
    }
    layer(3) {
        shadow(BOTTOM, shade, lean, 2f)
        drawPath(BOTTOM, Brush.linearGradient(listOf(lerp(tones.bright, Color.White, .2f), tones.bright, lerp(tones.bright, tones.deep, .22f)), Offset(64f, 58f), Offset(86f, 104f)))
    }
    if (note) layer(4) {
        shadow(NOTE, shade, lean, 2.6f)
        drawPath(NOTE, Brush.linearGradient(listOf(Color.White, lerp(Color.White, tones.bright, .3f)), Offset(44f, 30f), Offset(58f, 78f)))
    }
}

/** A soft shadow without a filter: a few copies, each fainter. */
private fun DrawScope.shadow(path: Path, color: Color, lean: Offset, far: Float) {
    for (i in 1..4) translate(-lean.x * far * i * .7f, far * i * .42f - lean.y * far * i * .7f) { drawPath(path, color, alpha = .17f - .03f * i) }
}

private val BUBBLES = listOf(Offset(81f, 38f) to 3.1f, Offset(23.5f, 69f) to 2.3f, Offset(74f, 22.5f) to 1.5f, Offset(19f, 55.5f) to 1.2f)

// The waves go on outside of the cover, so that no edge is seen when they slide.
private val TOP = Path().apply {
    moveTo(-14f, -14f); lineTo(70f, -14f); lineTo(66f, 0f); cubicTo(61f, 17f, 53f, 22f, 36f, 23f); cubicTo(17f, 25f, 12f, 39f, 0f, 49f); lineTo(-14f, 58f); close()
}
private val BOTTOM = Path().apply {
    moveTo(22f, 114f); lineTo(29f, 100f); cubicTo(36f, 85f, 45f, 82f, 63f, 81f); cubicTo(84f, 79f, 83f, 62f, 100f, 57f); lineTo(114f, 51f); lineTo(114f, 114f); close()
}
private val NOTE = Path().apply {
    moveTo(50f, 37f); cubicTo(50f, 31f, 54f, 29f, 59f, 29f); lineTo(63f, 29f); cubicTo(74f, 29f, 74f, 40f, 64f, 40f); lineTo(59f, 40f); cubicTo(57f, 40f, 56f, 41f, 56f, 44f)
    lineTo(56f, 64f); cubicTo(56f, 75f, 44f, 80f, 36f, 74f); cubicTo(27f, 68f, 30f, 56f, 40f, 54f); cubicTo(44f, 53f, 47f, 54f, 50f, 56f); close()
}
