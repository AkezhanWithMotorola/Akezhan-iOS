package com.lormusic.app.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import kotlinx.coroutines.launch
import java.text.BreakIterator

private val Rising = CubicBezierEasing(.2f, .8f, .2f, 1f)
private const val RISE = 420f

/** Draws the letters inside [path] lower and paler the further [part] is from 1. */
private fun ContentDrawScope.rising(path: Path, part: Float) {
    if (part <= 0f) return
    val at = Rising.transform(part.coerceAtMost(1f))
    val box = path.getBounds()
    if (box.isEmpty) return
    translate(top = box.height.coerceAtMost(60f * density) * .75f * (1f - at)) {
        drawIntoCanvas { canvas ->
            canvas.saveLayer(Rect(box.left, box.top, box.right, box.bottom), Paint().apply { alpha = at })
            clipPath(path) { this@rising.drawContent() }
            canvas.restore()
        }
    }
}

/** Ends of the pieces of [text] which rise one after another: letters, or groups of them in a long text. */
internal fun risingPieces(text: String, most: Int = 180): IntArray {
    val letters = BreakIterator.getCharacterInstance().apply { setText(text) }
    val ends = generateSequence { letters.next().takeIf { it != BreakIterator.DONE } }.toList()
    val group = (ends.size + most - 1) / most
    return if (group <= 1) ends.toIntArray() else ends.filterIndexed { i, _ -> i % group == group - 1 || i == ends.lastIndex }.toIntArray()
}

/** One clock for a whole answer: its paragraphs follow each other. [now] is in milliseconds. */
@Stable
class RisingScript(length: Int, private val now: () -> Float) {
    private val step = minOf(16f, 2600f / length.coerceAtLeast(1))
    val duration = step * length + RISE
    val time get() = now()
    fun start(letter: Int) = letter * step
    fun part(letter: Int) = ((time - start(letter)) / RISE).coerceIn(0f, 1f)
}

/** Text whose letters come up from below. [first] is its place in the whole [script]. */
@Composable
fun ScriptText(text: AnnotatedString, script: RisingScript?, first: Int = 0, modifier: Modifier = Modifier, style: TextStyle = TextStyle.Default,
    color: Color = Color.Unspecified, fontWeight: FontWeight? = null, textAlign: TextAlign? = null) {
    if (script == null) return Text(text, modifier, style = style, color = color, fontWeight = fontWeight, textAlign = textAlign)
    var layout by remember { mutableStateOf<TextLayoutResult?>(null) }
    val ends = remember(text) { risingPieces(text.text) }
    Text(text, modifier.drawWithContent {
        if (ends.isEmpty() || script.part(first + text.length) >= 1f) return@drawWithContent drawContent()
        val lines = layout?.takeIf { it.layoutInput.text.text == text.text } ?: return@drawWithContent
        var from = 0
        var settled = 0
        for (end in ends) {
            val part = script.part(first + from)
            if (part <= 0f) break
            if (part >= 1f) settled = end else rising(lines.getPathForRange(from, end), part)
            from = end
        }
        if (settled > 0) clipPath(lines.getPathForRange(0, settled)) { this@drawWithContent.drawContent() }
    }, style = style, color = color, fontWeight = fontWeight, textAlign = textAlign, onTextLayout = { layout = it })
}

/** A block which is not plain text, such as a table, comes up as a whole. */
fun Modifier.rising(script: RisingScript?, letter: Int): Modifier = if (script == null) this else graphicsLayer {
    val at = Rising.transform(script.part(letter))
    alpha = at
    translationY = 24f * density * (1f - at)
}

/** Text with a clock of its own; it plays again when the text changes. */
@Composable
fun RisingText(text: String, modifier: Modifier = Modifier, style: TextStyle = TextStyle.Default, color: Color = Color.Unspecified,
    fontWeight: FontWeight? = null, textAlign: TextAlign? = null, wait: Int = 0) {
    val clock = remember(text) { Animatable(0f) }
    val script = remember(text) { RisingScript(text.length) { clock.value } }
    LaunchedEffect(text) { clock.animateTo(script.duration, tween(script.duration.toInt(), wait, LinearEasing)) }
    ScriptText(AnnotatedString(text), script, 0, modifier, style, color, fontWeight, textAlign)
}

/** Where [new] differs from [old]: the inserted letters, and how many old ones they replaced. */
internal class TextEdit(val from: Int, val added: Int, val removed: Int)
internal fun editOf(old: String, new: String): TextEdit {
    val shared = minOf(old.length, new.length)
    var head = 0
    while (head < shared && old[head] == new[head]) head++
    var tail = 0
    while (tail < shared - head && old[old.length - 1 - tail] == new[new.length - 1 - tail]) tail++
    return TextEdit(head, new.length - head - tail, old.length - head - tail)
}

/** Letters of a field which are still on their way up. */
@Stable
internal class TypedLetters {
    internal class Letter(val from: Int, val to: Int, val rise: Animatable<Float, *>)
    var letters by mutableStateOf(listOf<Letter>()); private set
    var layout: TextLayoutResult? = null
    private var text: String? = null

    /** Returns the letters to animate. The text which a field opens with is simply there. */
    fun changed(new: String): List<Letter> {
        val old = text
        text = new
        if (old == null || old == new) return emptyList()
        val edit = editOf(old, new)
        val shift = edit.added - edit.removed
        val kept = letters.mapNotNull {
            when {
                it.to <= edit.from -> it
                it.from >= edit.from + edit.removed -> Letter(it.from + shift, it.to + shift, it.rise)
                else -> null
            }
        }
        // A pasted text or a whole suggested word comes in a few pieces, not letter by letter.
        val ends = if (edit.added == 0) IntArray(0) else risingPieces(new.substring(edit.from, edit.from + edit.added), 16)
        val born = ends.mapIndexed { i, end -> Letter(edit.from + if (i == 0) 0 else ends[i - 1], edit.from + end, Animatable(0f)) }
        letters = kept + born
        return born
    }

    fun gone(letter: Letter) { letters = letters.filter { it.rise !== letter.rise } }

    fun draw(scope: ContentDrawScope) = with(scope) {
        val lines = layout
        // The field scrolls a longer text by an amount it does not tell; there the letters just appear.
        val fits = lines != null && lines.size.height <= size.height + 1f && lines.size.width <= size.width + 1f
        val moving = if (!fits || lines.layoutInput.text.text != text) emptyList() else letters.filter { it.to <= lines.layoutInput.text.length }
        if (moving.isEmpty()) return drawContent()
        val holes = Path().apply { moving.forEach { addPath(lines!!.getPathForRange(it.from, it.to)) } }
        clipPath(holes, ClipOp.Difference) { this@with.drawContent() }
        moving.forEach { rising(lines!!.getPathForRange(it.from, it.to), it.rise.value) }
    }
}

@Composable
internal fun rememberTypedLetters(text: String): TypedLetters {
    val typed = remember { TypedLetters() }
    val scope = rememberCoroutineScope()
    // During composition, so that no frame shows a new letter already in its place.
    remember(text) {
        typed.changed(text).forEachIndexed { i, letter ->
            scope.launch {
                letter.rise.animateTo(1f, tween(280, i * 18, LinearEasing))
                typed.gone(letter)
            }
        }
    }
    return typed
}
