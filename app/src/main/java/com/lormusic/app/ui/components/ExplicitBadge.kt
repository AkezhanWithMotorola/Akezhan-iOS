package com.lormusic.app.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.lormusic.app.beta190Text
import com.lormusic.app.data.Explicit
import com.lormusic.app.model.Song

/** The mark [E] beside the name of a song. It makes room for itself and grows out of nothing, also when a song brings it along. @param ask whether to look for it when nobody has said anything yet. */
@Composable
internal fun ExplicitBadge(song: Song, size: Dp = 16.dp, color: Color = MaterialTheme.colorScheme.onSurface.copy(alpha = .62f), ask: Boolean = false) {
    val context = LocalContext.current
    remember { Explicit.open(context) }
    if (ask) LaunchedEffect(song.id) { kotlinx.coroutines.delay(1200); Explicit.learn(context, song) }
    val shown = remember(song.id) { MutableTransitionState(false) }
    val on = Explicit.of(song) == true
    LaunchedEffect(shown, on) { shown.targetState = on }
    AnimatedVisibility(shown,
        enter = expandHorizontally(spring(.9f, 300f), Alignment.Start) + fadeIn(tween(420, 90)) + scaleIn(spring(.55f, 260f), .3f),
        exit = shrinkHorizontally(spring(1f, 400f), Alignment.Start) + fadeOut(tween(160)) + scaleOut(tween(200), .5f)) {
        val what = beta190Text("Ненормативная лексика", "Explicit", "Ненормативна лексика", "Explizit", "Wulgarne treści")
        Canvas(Modifier.padding(start = 6.dp).size(size).graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }.semantics { contentDescription = what }) { mark(color) }
    }
}

/** The mark alone, for what is not a song of ours. */
@Composable
internal fun ExplicitMark(size: Dp, color: Color) = Canvas(Modifier.padding(start = 6.dp).size(size).graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }) { mark(color) }

private fun androidx.compose.ui.graphics.drawscope.DrawScope.mark(color: Color) {
    val s = size.minDimension
    drawRoundRect(color, cornerRadius = CornerRadius(s * .22f))
    // The letter is a hole: what lies behind shows through it.
    val w = s * .115f; val left = s * .345f; val right = s * .67f; val top = s * .235f; val bottom = s * .765f
    fun bar(x: Float, y: Float, wide: Float, high: Float) = drawRect(Color.Black, Offset(x, y), Size(wide, high), blendMode = BlendMode.DstOut)
    bar(left, top, w, bottom - top); bar(left, top, right - left, w); bar(left, (top + bottom - w) / 2, (right - left) * .9f, w); bar(left, bottom - w, right - left, w)
}
