package com.lormusic.app.ui.components

import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.ResolvedTextDirection
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import com.lormusic.app.model.LyricLine
import com.lormusic.app.model.LyricSpan
import com.lormusic.app.ui.screens.rememberSongClock

/** The line which is sung now, for the bar under the player. */
@Stable
internal class LineNow(val lines: List<LyricLine>, private val clock: () -> Long) {
    val timed = lines.any { it.timeStampMs > 0L }
    /** Null when there are no lyrics; before the first line somebody plays. */
    val line by derivedStateOf {
        if (!timed) lines.firstOrNull { !it.isTranslation }
        else lines.lastOrNull { !it.isTranslation && it.timeStampMs <= clock() + EARLY } ?: LyricLine(content = "...", isInstrumental = true)
    }
    val now get() = clock()

    /** The line which has these words: while two of them change places the old one is still seen. */
    fun of(time: Long, content: String) = lines.firstOrNull { it.timeStampMs == time && it.content == content && !it.isTranslation } ?: LyricLine(time, content)
    fun words(line: LyricLine): List<LyricSpan> {
        if (!timed) return emptyList()
        val next = lines.firstOrNull { !it.isTranslation && it.timeStampMs > line.timeStampMs }?.timeStampMs ?: (line.timeStampMs + 6000)
        return wordsOf(line, next)
    }

    private companion object { const val EARLY = 180L }
}

@Composable
internal fun rememberLineNow(lines: List<LyricLine>, position: () -> Long, speed: Float, running: Boolean): LineNow {
    val clock = rememberSongClock(lines, position)
    val now = remember(clock) { LineNow(lines) { clock.now } }
    LaunchedEffect(clock, running, speed) {
        if (!running || !now.timed) { snapshotFlow { position() }.collect { clock.tell(it); clock.rest() } }
        var last = withFrameNanos { it }
        while (true) { withFrameNanos { clock.move((it - last) / 1e6, speed); last = it }; com.lormusic.app.Strength.breathe() }
    }
    return now
}

/** One or two centred rows whose words fill with light as they are sung, as on the page of the lyrics. Lyrics without times are simply written there. */
@Composable
internal fun SungInBar(line: LyricLine, now: LineNow, style: TextStyle, color: Color, modifier: Modifier = Modifier) {
    val words = remember(line, now) { now.words(line) }
    val measurer = rememberTextMeasurer(cacheSize = 2); val density = LocalDensity.current
    BoxWithConstraints(modifier) {
        val wide = constraints.maxWidth
        // A long line gets smaller letters and a second row, both as high as one row of large ones: the page over the bar must not jump.
        val laid = remember(line.content, style, wide) {
            val middle = style.copy(textAlign = TextAlign.Center); val room = Constraints.fixedWidth(wide)
            fun lay(size: Float, rows: Int) = measurer.measure(line.content, middle.copy(fontSize = style.fontSize * size, lineHeight = style.fontSize * size * 1.18f), TextOverflow.Ellipsis, maxLines = rows, constraints = room)
            lay(1f, 1).takeUnless { it.hasVisualOverflow } ?: lay(.92f, 1).takeUnless { it.hasVisualOverflow } ?: lay(.84f, 2)
        }
        Spacer(Modifier.fillMaxWidth().height(with(density) { laid.size.height.toDp() }).semantics { contentDescription = line.content }.drawBehind {
            if (words.isEmpty()) { drawText(laid, color); return@drawBehind }
            val lit = litLetters(words, now.now); val pale = color.copy(alpha = color.alpha * .42f)
            for (row in 0 until laid.lineCount) {
                val top = laid.getLineTop(row); val low = laid.getLineBottom(row); val from = laid.getLineStart(row); val to = laid.getLineEnd(row, true)
                val brush = when {
                    lit <= from || to <= from -> SolidColor(pale)
                    lit >= to -> SolidColor(color)
                    else -> {
                        val edge = laid.layoutInput.style.fontSize.toPx() * .5f; val x = placeOf(laid, lit)
                        if (laid.getBidiRunDirection(from) == ResolvedTextDirection.Rtl) Brush.horizontalGradient(listOf(pale, color), x - edge, x + edge)
                        else Brush.horizontalGradient(listOf(color, pale), x - edge, x + edge)
                    }
                }
                clipRect(0f, top, size.width, low) { drawText(laid, brush, Offset.Zero, alpha = 1f) }
            }
        })
    }
}

/** How many letters of a line have been sung at [now]; a word which is being sung counts in part. */
internal fun litLetters(words: List<LyricSpan>, now: Long): Float {
    val word = words.lastOrNull { it.timeMs <= now } ?: return 0f
    val length = ((word.endTimeMs ?: (word.timeMs + 300)) - word.timeMs).coerceAtLeast(1)
    return word.start + (word.end - word.start) * ((now - word.timeMs) / length.toFloat()).coerceIn(0f, 1f)
}

private fun placeOf(laid: TextLayoutResult, letter: Float): Float {
    val box = laid.getBoundingBox(letter.toInt().coerceIn(0, laid.layoutInput.text.length - 1))
    return box.left + box.width * (letter - letter.toInt())
}
