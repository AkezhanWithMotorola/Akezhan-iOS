package com.lormusic.app.ui.components

import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import com.akezhan.swift.SwiftArray
import com.akezhan.ui.SungBar
import com.lormusic.app.model.LyricLine

/** The line which is sung now, for the bar under the player. It is found and drawn in Swift: src/main/swiftui/Lyrics.swift. */
@Stable
internal class LineNow(lines: List<LyricLine>, position: Long) {
    internal val words = com.akezhan.ui.LineNow.make(SwiftArray.from(lines), position)
    var line by mutableStateOf(words.line); private set
    internal var frame by mutableIntStateOf(0); private set
    fun seen() { frame++; val now = words.line; if (now !== line) line = now }
    fun of(time: Long, content: String): LyricLine = words.of(time, content)
}

@Composable
internal fun rememberLineNow(lines: List<LyricLine>, position: () -> Long, speed: Float, running: Boolean): LineNow {
    val ask by rememberUpdatedState(position)
    val now = remember(lines) { LineNow(lines, androidx.compose.runtime.snapshots.Snapshot.withoutReadObservation(position)) }; val clock = now.words.clock
    LaunchedEffect(now) { snapshotFlow { ask() }.collect(clock::tell) }
    LaunchedEffect(now, running, speed) {
        if (!running || !now.words.isTimed) { snapshotFlow { ask() }.collect { clock.tell(it); clock.rest(); now.seen() } }
        var last = withFrameNanos { it }
        while (true) { withFrameNanos { clock.move((it - last) / 1e6, speed.toDouble()); last = it; now.seen() }; com.lormusic.app.Strength.breathe() }
    }
    return now
}

/** One or two centred rows whose words fill with light as they are sung, as on the page of the lyrics. */
@Composable
internal fun SungInBar(line: LyricLine, now: LineNow, style: TextStyle, color: Color, modifier: Modifier = Modifier) {
    val letters = lettersOf(style, style.fontWeight ?: androidx.compose.ui.text.font.FontWeight.Normal); val density = LocalDensity.current; val argb = color.toArgb().toLong() and 0xFFFFFFFF
    BoxWithConstraints(modifier) {
        val bar = remember(line, now, letters, style.fontSize, density, constraints.maxWidth, argb) { SungBar.make(line, now.words.words(line), letters, with(density) { style.fontSize.toPx() }.toDouble(), constraints.maxWidth.toLong(), argb) }
        Spacer(Modifier.fillMaxWidth().height(with(density) { bar.tall.toFloat().toDp() }).semantics { contentDescription = line.content }.drawBehind { now.frame; drawIntoCanvas { bar.draw(it.nativeCanvas, now.words.clock.now) } })
    }
}
