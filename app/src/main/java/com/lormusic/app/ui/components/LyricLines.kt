package com.lormusic.app.ui.components

import android.graphics.Typeface
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.rememberScrollableState
import androidx.compose.foundation.gestures.scrollable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFontFamilyResolver
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.TextUnit
import com.akezhan.swift.SwiftArray
import com.akezhan.ui.LyricFace
import com.akezhan.ui.RunningWords
import com.lormusic.app.model.LyricLine
import kotlinx.coroutines.channels.Channel

/** The look of the lines: white on the colours of the cover. */
@Immutable
internal class LyricLook(val size: TextUnit, val small: TextUnit, val anchor: Float)

/** The letters of a style as the phone itself knows them. */
@Composable
internal fun lettersOf(style: TextStyle, weight: FontWeight = FontWeight.Bold): Typeface = LocalFontFamilyResolver.current.resolve(style.fontFamily, weight).value as Typeface

/**
 * Lyrics which run with the song. All of it is drawn and moved in Swift (src/main/swiftui/Lyrics.swift); here it is only given a place on the screen, the time of the frames and the finger.
 * @param position the place in the song as the player last reported it.
 */
@Composable
internal fun RunningLyrics(lines: List<LyricLine>, position: () -> Long, playing: Boolean, speed: Float, look: LyricLook, onSeek: (Long) -> Unit, onTouch: () -> Unit, modifier: Modifier = Modifier, mist: Boolean = true, length: Long = 0) {
    val density = LocalDensity.current; val letters = lettersOf(androidx.compose.material3.MaterialTheme.typography.headlineMedium)
    val ask by rememberUpdatedState(position)
    val words = remember(lines, look, density, letters, mist) {
        with(density) { RunningWords.make(SwiftArray.from(lines), length, LyricFace.make(letters, look.size.toPx().toDouble(), look.small.toPx().toDouble(), look.anchor.toDouble(), density.density.toDouble(), mist), androidx.compose.runtime.snapshots.Snapshot.withoutReadObservation(position)) }
    }
    val wake = remember(words) { Channel<Unit>(Channel.CONFLATED) }
    var frame by remember(words) { mutableIntStateOf(0) }
    LaunchedEffect(words, playing, speed) { words.turn(playing, speed.toDouble()); wake.trySend(Unit) }
    LaunchedEffect(words) { snapshotFlow { ask() }.collect { words.tell(it); wake.trySend(Unit) } }
    // Nothing is drawn while nothing moves.
    LaunchedEffect(words) { while (true) { var more = false; withFrameNanos { more = words.frame(it / 1e9); frame++ }; if (!more) wake.receive() } }
    val finger = rememberScrollableState { by -> words.scroll(by.toDouble()).toFloat().also { wake.trySend(Unit) } }
    Box(
        modifier.clipToBounds()
            .pointerInput(words) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial); onTouch(); words.hold(true)
                    do { val event = awaitPointerEvent(PointerEventPass.Initial) } while (event.changes.any { it.pressed })
                    words.hold(false); wake.trySend(Unit)
                }
            }
            .scrollable(finger, Orientation.Vertical)
            .layout { m, c -> val p = m.measure(c); words.fit(p.width.toDouble(), p.height.toDouble()); layout(p.width, p.height) { p.place(0, 0) } }
    ) {
        Spacer(Modifier.fillMaxSize().graphicsLayer { }.drawBehind { frame; drawIntoCanvas { words.draw(it.nativeCanvas) } })
        // Where a line can be touched, and what is read aloud of it.
        val seen by remember(words) { derivedStateOf { frame; words.highest.toInt()..words.lowest.toInt() } }
        for (i in seen) if (i in lines.indices) key(i) {
            val line = lines[i]
            Spacer(Modifier.layout { m, c -> frame; val p = m.measure(c.copy(minHeight = 0, maxHeight = androidx.compose.ui.unit.Constraints.Infinity)); layout(p.width, 0) { p.place(0, words.top(i.toLong()).toInt()) } }
                .fillMaxWidth().layout { m, c -> val h = words.tall(i.toLong()).toInt(); val p = m.measure(c.copy(minHeight = h, maxHeight = h)); layout(p.width, h) { p.place(0, 0) } }
                .clickable(remember { MutableInteractionSource() }, null) { words.choose(); wake.trySend(Unit); onSeek(line.timeStampMs) }.semantics { if (!line.isInstrumental) contentDescription = line.content })
        }
    }
}
