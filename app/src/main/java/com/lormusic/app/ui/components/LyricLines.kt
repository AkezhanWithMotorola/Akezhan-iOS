package com.lormusic.app.ui.components

import android.os.Build
import androidx.compose.animation.core.*
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.ResolvedTextDirection
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.*
import com.lormusic.app.model.LyricLine
import com.lormusic.app.model.LyricSpan
import kotlinx.coroutines.flow.first
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/** When every word of a line is sung. Without times of the words they are guessed from their length. @param next when the next line begins. */
internal fun wordsOf(line: LyricLine, next: Long): List<LyricSpan> {
    val length = line.content.length
    if (line.timedSpans.isNotEmpty()) return line.timedSpans.mapIndexedNotNull { i, s ->
        if (s.start >= s.end || s.end > length) null else s.copy(endTimeMs = max(s.timeMs + 1, s.endTimeMs ?: line.timedSpans.getOrNull(i + 1)?.timeMs ?: next))
    }
    // Nobody sings the words of a short line slowly because the next one comes late.
    val sung = min(next - line.timeStampMs, line.content.split(' ').count(String::isNotBlank) * 420L + 700L).coerceAtLeast(1)
    return Regex("\\S+").findAll(line.content).map { w -> LyricSpan(w.range.first, w.range.last + 1, line.timeStampMs + sung * w.range.first / length, line.timeStampMs + sung * (w.range.last + 1) / length) }.toList()
}

/** When the last word of [line] is over, the choir's too; 0 when nobody has written it down. */
internal fun over(line: LyricLine) = max(line.timedSpans.lastOrNull()?.endTimeMs ?: 0L, line.behind?.timedSpans?.lastOrNull()?.endTimeMs ?: 0L)

/** Whether a word is held so long that it shines. */
internal fun held(word: LyricSpan) = (word.endTimeMs ?: word.timeMs) - word.timeMs >= 900 && word.end - word.start in 1..9

/**
 * The lines of a song move one after the other, as if they hung on springs: the list jumps to its new place at once, every line is held where it was, and is let go a moment later than
 * the one above it.
 */
@Stable
internal class LineSprings(private val count: Int) {
    private val place = FloatArray(count); private val speed = FloatArray(count); private val rest = FloatArray(count); private val until = FloatArray(count)
    private var clock = 0f
    private var frame by mutableIntStateOf(0)

    fun at(line: Int): Float { frame; return if (line in 0 until count) place[line] else 0f }

    /** The list has moved up by [distance]; [first] is the line that shall go first. */
    fun jump(distance: Float, first: Int) {
        for (i in 0 until count) { place[i] += distance; rest[i] = place[i]; until[i] = clock + ((i - first).coerceIn(-1, 9) + 1) * GAP }
        frame++
    }

    fun forget() { place.fill(0f); speed.fill(0f); rest.fill(0f); frame++ }

    /** @return whether something still moves. */
    fun move(seconds: Float): Boolean {
        var moving = false; var left = seconds.coerceIn(0f, .1f)
        while (left > 0f) {
            val step = min(left, 1 / 240f); left -= step; clock += step
            for (i in 0 until count) {
                val goal = if (clock < until[i]) rest[i] else 0f
                if (place[i] == goal && speed[i] == 0f) { if (goal != 0f) moving = true; continue }
                speed[i] += (STIFF * (goal - place[i]) - DAMP * speed[i]) * step; place[i] += speed[i] * step
                if (abs(place[i] - goal) < .3f && abs(speed[i]) < 4f) { place[i] = goal; speed[i] = 0f; if (goal != 0f) moving = true } else moving = true
            }
        }
        frame++
        return moving
    }

    private companion object { const val GAP = .038f; const val STIFF = 95f; const val DAMP = 16.5f }
}

/** The look of the lines: white on the colours of the cover. */
@Immutable
internal class LyricLook(val size: TextUnit, val small: TextUnit, val anchor: Float)

private const val DIM = .34f

/**
 * Lyrics which run with the song: the line which is sung is bright and sharp, its words fill with light from left to right, and everything around it lies in the mist.
 * @param clock the place in the song at this moment; it is read while drawing. @param room what lies over the lower edge.
 */
@Composable
internal fun RunningLyrics(lines: List<LyricLine>, active: Int, clock: () -> Long, playing: Boolean, look: LyricLook, onSeek: (Long) -> Unit, onTouch: () -> Unit, modifier: Modifier = Modifier, mist: Boolean = true, room: Dp = 0.dp, state: LazyListState = androidx.compose.foundation.lazy.rememberLazyListState(), length: Long = 0) {
    val springs = remember(lines) { LineSprings(lines.size) }
    val density = LocalDensity.current
    // Whoever scrolls wants to read: the mist lifts, and for a while nothing pulls the lines away.
    var reading by remember { mutableStateOf(false) }
    var touched by remember { mutableIntStateOf(0) }
    var down by remember { mutableStateOf(false) }
    LaunchedEffect(touched, down) { if (reading && !down) { snapshotFlow { state.isScrollInProgress }.first { !it }; kotlinx.coroutines.delay(2600); reading = false } }
    BoxWithConstraints(modifier.clipToBounds()) {
        val high = constraints.maxHeight
        val anchor = high * look.anchor
        // Lines which leave are still seen while they do, so the list is longer than the window.
        val spare = with(density) { 220.dp.roundToPx() }
        var placed by remember(lines) { mutableStateOf(false) }
        // Two may sing at once: the line which began earlier stays bright until it is over, and the list waits for it.
        val overs = remember(lines) { lines.mapIndexed { i, l -> over(l).takeIf { e -> !l.isInstrumental && lines.drop(i + 1).firstOrNull { !it.isTranslation }?.let { e - it.timeStampMs > 350 } == true } ?: 0L } }
        val still by remember(lines, active) { derivedStateOf { val at = clock(); (active - 3 until active).filter { it >= 0 && overs[it] > at } } }
        val goal = (still.firstOrNull() ?: active).coerceAtLeast(0)
        LaunchedEffect(lines, goal, reading, high) {
            if (lines.isEmpty() || reading) return@LaunchedEffect
            val offset = -anchor.toInt()
            val item = state.layoutInfo.visibleItemsInfo.firstOrNull { it.index == goal }
            if (!placed || item == null) { state.scrollToItem(goal, offset); springs.forget(); placed = true; return@LaunchedEffect }
            // The dots of a rest close when it is over, and what is under them comes up by itself.
            val closing = state.layoutInfo.visibleItemsInfo.filter { it.index < goal && lines[it.index].isInstrumental }.sumOf { it.size }
            val distance = item.offset - closing - anchor
            if (abs(distance) < 1f) return@LaunchedEffect
            val moved = state.dispatchRawDelta(distance)
            springs.jump(moved, goal - 1)
            var last = withFrameNanos { it }
            while (true) { val more = withFrameNanos { now -> springs.move((now - last) / 1e9f).also { last = now } }; if (!more) break }
        }
        LazyColumn(
            state = state,
            contentPadding = PaddingValues(top = with(density) { spare.toDp() }, bottom = with(density) { (high - anchor + spare).toDp() - 60.dp }),
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                .drawWithContent {
                    drawContent()
                    val top = min(size.height * .13f, 90.dp.toPx()); val low = min(size.height * .3f, 170.dp.toPx()) + room.toPx() * .6f
                    drawRect(Brush.verticalGradient(0f to Color.Transparent, top / size.height to Color.Black, 1f - low / size.height to Color.Black, 1f - low * .25f / size.height to Color.Transparent, 1f to Color.Transparent), blendMode = BlendMode.DstIn)
                }
                .pointerInput(Unit) {
                    awaitEachGesture {
                        awaitFirstDown(requireUnconsumed = false, pass = androidx.compose.ui.input.pointer.PointerEventPass.Initial); onTouch(); down = true
                        val slop = viewConfiguration.touchSlop; var way = 0f
                        do {
                            val event = awaitPointerEvent(androidx.compose.ui.input.pointer.PointerEventPass.Initial)
                            way += event.changes.sumOf { (it.position.y - it.previousPosition.y).toDouble() }.toFloat()
                            if (abs(way) > slop && !reading) { reading = true; springs.forget() }
                        } while (event.changes.any { it.pressed })
                        down = false; touched++
                    }
                }
                .layout { measurable, constraints ->
                    val tall = measurable.measure(constraints.copy(minHeight = constraints.maxHeight + 2 * spare, maxHeight = constraints.maxHeight + 2 * spare))
                    layout(tall.width, constraints.maxHeight) { tall.place(0, -spare) }
                },
        ) {
            itemsIndexed(lines) { index, line ->
                val now = index == active || index in still || line.isTranslation && (index - 1 == active || index - 1 in still)
                // Two lines above are as far away as three below.
                val far = if (reading) 0f else if (now) 0f else if (index > active) (index - active).toFloat() else (active - index) * 1.4f
                val fog by animateFloatAsState(if (mist && Build.VERSION.SDK_INT >= 31 && !reading) (far * 1.15f).coerceAtMost(5f) else 0f, tween(420), label = "mist")
                // The letters get paler, not the layer: a layer which turns transparent is missing for one frame.
                val pale by animateFloatAsState(if (reading) 1f else 1f - (far - 1).coerceIn(0f, 5f) * .075f, tween(420), label = "pale")
                val light by animateFloatAsState(if (now) 1f else 0f, tween(if (now) 260 else 480), label = "light")
                val size by animateFloatAsState(if (now) 1f else .965f, spring(.8f, 160f), label = "size")
                val right = line.second
                Box(
                    Modifier.fillMaxWidth()
                        .graphicsLayer {
                            translationY = springs.at(index)
                            scaleX = size; scaleY = size
                            transformOrigin = TransformOrigin(if (right) 1f - 26.dp.toPx() / this.size.width.coerceAtLeast(1f) else 26.dp.toPx() / this.size.width.coerceAtLeast(1f), .5f)
                            // One and the same layer all the time: when it changes its kind the line is missing for one frame.
                            compositingStrategy = CompositingStrategy.Offscreen
                            val soft = fog.dp.toPx()
                            renderEffect = if (soft >= .6f) androidx.compose.ui.graphics.BlurEffect(soft, soft, androidx.compose.ui.graphics.TileMode.Decal) else null
                        }.padding(horizontal = 26.dp),
                    contentAlignment = if (right) Alignment.TopEnd else Alignment.TopStart,
                ) {
                    val next = remember(lines) { (index + 1 until lines.size).firstOrNull { !lines[it].isTranslation && lines[it].timeStampMs > line.timeStampMs }?.let { lines[it].timeStampMs } ?: length.takeIf { it > line.timeStampMs } ?: (line.timeStampMs + 3500L) }
                    if (line.isInstrumental) RestDots(line.timeStampMs, next, now, clock) { onSeek(line.timeStampMs) }
                    else Column(Modifier.padding(vertical = if (line.isTranslation) 2.dp else 12.dp).padding(start = if (right) 44.dp else 0.dp, end = if (right) 0.dp else 28.dp)
                        .clickable(remember { MutableInteractionSource() }, null) { reading = false; onSeek(line.timeStampMs) }, horizontalAlignment = if (right) Alignment.End else Alignment.Start) {
                        SungLine(line, remember(line, next) { if (line.isTranslation) emptyList() else wordsOf(line, next) }, if (line.isTranslation) look.small else look.size, right, { light }, { pale }, clock)
                        line.behind?.let { choir ->
                            Spacer(Modifier.height(5.dp))
                            // It steps forward when its line is sung.
                            val near by animateFloatAsState(if (now) 1f else 0f, spring(.72f, 190f), label = "choir")
                            Box(Modifier.graphicsLayer { transformOrigin = TransformOrigin(if (right) 1f else 0f, 0f); scaleX = .86f + .14f * near; scaleY = scaleX; translationY = (near - 1f) * 7.dp.toPx() }) {
                                SungLine(choir, remember(choir, next) { wordsOf(choir, next) }, look.small, right, { light * .8f }, { pale * (.55f + .45f * near) }, clock)
                            }
                        }
                    }
                }
            }
        }
    }
}

/** One line. Each word lifts a little while it is sung, and one which is held long grows and shines, letter by letter. @property light 0 for a line which waits or is over, 1 for the one which is sung. */
@Composable
private fun SungLine(line: LyricLine, words: List<LyricSpan>, size: TextUnit, right: Boolean, light: () -> Float, pale: () -> Float, clock: () -> Long) {
    val measurer = rememberTextMeasurer(cacheSize = 4)
    val direction = LocalLayoutDirection.current
    val style = androidx.compose.material3.MaterialTheme.typography.headlineMedium.copy(fontSize = size, lineHeight = size * 1.2f, fontWeight = FontWeight.Bold, letterSpacing = (-.012).em, color = Color.White, textAlign = if (right) TextAlign.End else TextAlign.Start)
    BoxWithConstraints {
        val wide = constraints.maxWidth
        val laid = remember(line.content, style, wide, direction) { measurer.measure(line.content, style, constraints = Constraints(maxWidth = wide), layoutDirection = direction) }
        // What shines is laid out alone: its light must not cut its neighbours.
        val shining = remember(words, style) { words.filter(::held).associateWith { measurer.measure(line.content.substring(it.start, it.end), style.copy(textAlign = TextAlign.Start), softWrap = false, maxLines = 1, layoutDirection = direction) } }
        val density = LocalDensity.current
        Spacer(Modifier.size(with(density) { DpSize(laid.size.width.toDp(), laid.size.height.toDp()) }).semantics { contentDescription = line.content }.drawBehind {
            val lit = light(); val dim = DIM * pale()
            if (words.isEmpty()) { drawText(laid, alpha = dim + (.78f - dim) * lit); return@drawBehind }
            if (lit <= .01f) { drawText(laid, alpha = dim); return@drawBehind }
            val now = clock()
            for (word in words) sing(laid, shining, word, now, lit, dim)
        })
    }
}

/** How far a word is lifted at [t], 0 to 1 while it is sung and more after it. */
private fun lift(t: Float) = if (t <= 0f) 0f else FastOutSlowInEasing.transform(min(1f, t))

private fun DrawScope.sing(laid: TextLayoutResult, shining: Map<LyricSpan, TextLayoutResult>, word: LyricSpan, now: Long, lit: Float, dim: Float) {
    val em = laid.layoutInput.style.fontSize.toPx()
    val begin = word.timeMs; val end = word.endTimeMs ?: begin + 300
    val length = (end - begin).coerceAtLeast(1)
    val done = ((now - begin) / length.toFloat()).coerceIn(0f, 1f)
    val shines = held(word)
    // A word may be broken over two lines when it is a very long one.
    var from = word.start
    while (from < word.end) {
        val row = laid.getLineForOffset(from); var to = from
        while (to < word.end && laid.getLineForOffset(to) == row) to++
        val left = laid.getBoundingBox(from); val rightmost = laid.getBoundingBox(to - 1)
        val box = Rect(min(left.left, rightmost.left), laid.getLineTop(row), max(left.right, rightmost.right), laid.getLineBottom(row))
        val backwards = laid.getBidiRunDirection(from) == ResolvedTextDirection.Rtl
        // The share of the word which stands in this row.
        val a = (from - word.start) / (word.end - word.start).toFloat(); val b = (to - word.start) / (word.end - word.start).toFloat()
        val here = ((done - a) / (b - a)).coerceIn(0f, 1f)
        val edge = min(em * .7f, box.width.coerceAtLeast(1f)); val span = box.width + edge
        val bright = Color.White.copy(alpha = dim + (1f - dim) * lit); val dark = Color.White.copy(alpha = dim + .1f * lit)
        val x = if (backwards) box.right - span * here else box.left + span * here
        val brush = when {
            done <= 0f -> SolidColor(dark)
            done >= 1f -> SolidColor(bright)
            backwards -> Brush.horizontalGradient(listOf(dark, bright), x, x + edge)
            else -> Brush.horizontalGradient(listOf(bright, dark), x - edge, x)
        }
        // Between two rows nothing may reach over: it would show the edge of the other row a second time.
        val over = if (row == 0) em * .25f else 0f; val under = if (row == laid.lineCount - 1) em * .25f else 0f
        val rise = em * .055f * lit
        // The strength is said each time: otherwise the letters keep that of whatever was written last, and the first word of a line stays pale.
        fun paint(brush: Brush, up: Float, area: Rect, grow: Float = 1f, shadow: Shadow? = null) = withTransform({ translate(0f, -up); if (grow != 1f) scale(grow, grow, Offset(area.center.x, area.bottom - em * .25f)) }) {
            clipRect(area.left, area.top - over, area.right, area.bottom + under) { drawText(laid, brush = brush, alpha = 1f, shadow = shadow) }
        }
        if (!shines || to - from > 24) paint(brush, lift((now - begin) / max(length, 350L).toFloat()) * rise, box)
        else {
            val letters = to - from
            // The light of a held word glows and goes out before the next one comes.
            val glow = (sin(((now - begin) / (length + 250f)).coerceIn(0f, 1f) * Math.PI).toFloat()).let { it * it } * lit
            if (glow > .02f) withTransform({ translate(0f, -rise) }) {
                val shade = Shadow(Color.White.copy(alpha = (glow * .75f).coerceIn(0f, .99f)), blurRadius = em * .42f)
                shining[word]?.let { drawText(it, Color.White.copy(alpha = .02f), Offset(box.left, box.top), shadow = shade) }
            }
            for (k in 0 until letters) {
                val letter = laid.getBoundingBox(from + k)
                if (letter.width <= 0f) continue
                val t = (now - begin - length * .55f * k / letters) / (length * .45f)
                val swell = if (t <= 0f || t >= 1.6f) 0f else sin((t / 1.6f) * Math.PI).toFloat()
                paint(brush, lift(t) * rise + swell * em * .035f * lit, Rect(letter.left, box.top, letter.right, box.bottom), 1f + .07f * swell * lit)
            }
        }
        from = to
    }
}

/** Three dots for a rest: they breathe, fill one after the other, and close when somebody sings again. */
@Composable
internal fun RestDots(from: Long, until: Long, active: Boolean, clock: () -> Long, onClick: () -> Unit) {
    val open by animateFloatAsState(if (active) 1f else 0f, spring(.85f, 240f), label = "dots")
    if (open <= .004f) { Spacer(Modifier.height(1.dp)); return }
    Spacer(Modifier.layout { m, c -> val p = m.measure(c.copy(minHeight = 0)); layout(p.width, (p.height * open.coerceIn(0f, 1f)).toInt()) { p.place(0, 0) } }
        .clickable(remember { MutableInteractionSource() }, null, onClick = onClick).padding(vertical = 18.dp).size(74.dp, 26.dp).drawBehind {
            val now = clock(); val whole = (until - from).coerceAtLeast(1)
            val done = ((now - from) / (whole - 500f).coerceAtLeast(400f)).coerceIn(0f, 1f)
            val left = until - now
            // They breathe, take one deep breath before the end, and are gone.
            val breath = 1f + .07f * sin((now - from) / 640f) + if (left in 0..700) .28f * sin((700 - left) / 700f * Math.PI.toFloat()) else 0f
            val scale = (breath * open).coerceIn(0f, 1.4f)
            val r = 5.5.dp.toPx(); val gap = 19.dp.toPx(); val middle = Offset(gap + r * 1.4f, size.height / 2)
            for (i in 0..2) drawCircle(Color.White, r * scale, middle + Offset((i - 1) * gap * scale, 0f), alpha = (.28f + .72f * (done * 3 - i).coerceIn(0f, 1f)) * open.coerceIn(0f, 1f))
        })
}
