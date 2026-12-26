package com.lormusic.app.ui.components

import android.provider.Settings
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lormusic.app.R
import kotlinx.coroutines.launch
import kotlin.math.hypot

/** Once in the life of the process: when Android has only thrown the activity away, the app comes back at once. */
private var greeted = false
internal val SPLASH_BACK = Color(0xFF070B18)

/**
 * The start of the app. Android shows the note first, still, and this draws the same note on the same spot: it swings like something on a hook, sends out two waves, the name comes, and then the app opens
 * from the note outwards. The app underneath is alive from the beginning, so nothing waits for this; a touch skips it.
 */
@Composable
internal fun SplashHost(content: @Composable () -> Unit) {
    val context = LocalContext.current
    var on by remember { mutableStateOf(!greeted && Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) > 0f) }
    remember { greeted = true }
    Box(Modifier.fillMaxSize()) {
        content()
        if (on) Splash { on = false }
    }
}

@Composable
private fun Splash(done: () -> Unit) {
    val time = remember { Animatable(0f) }; val open = remember { Animatable(0f) }; val scope = rememberCoroutineScope()
    val leave: suspend () -> Unit = { open.animateTo(1f, tween(520, easing = CubicBezierEasing(.55f, 0f, .2f, 1f))); done() }
    LaunchedEffect(Unit) { withFrameNanos { }; time.animateTo(1f, tween(SPLASH_MS, easing = LinearEasing)); leave() }
    SplashPicture({ time.value }, { open.value }, Modifier.pointerInput(Unit) { awaitEachGesture { awaitPointerEvent().changes.forEach { it.consume() }; if (open.value == 0f && !open.isRunning) scope.launch { leave() } } })
}

internal const val SPLASH_MS = 1050

/** @param time from 0 to 1, the welcome. @param open from 0 to 1, the app appears. */
@Composable
internal fun SplashPicture(time: () -> Float, open: () -> Float, modifier: Modifier = Modifier) {
    val swing = { swing(time()) }
    Box(modifier.fillMaxSize().clearAndSetSemantics { }.graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }, Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            drawRect(SPLASH_BACK); val far = hypot(size.width, size.height) / 2; val t = time()
            drawCircle(Brush.radialGradient(listOf(Color(0xFF1450C8).copy(alpha = .34f * ease(t / .5f)), Color.Transparent), center, far * .7f), far * .7f)
            for (i in 0..1) { val at = ((t - .18f - i * .16f) / .62f).coerceIn(0f, 1f); if (at > 0f && at < 1f) drawCircle(Color(0xFF6DBBFF), 46.dp.toPx() + (far * .8f - 46.dp.toPx()) * ease(at), center, (1 - at) * .42f, Stroke((1 + 5 * (1 - at)).dp.toPx())) }
            // The hole through which the app is seen; its edge is a last wave.
            val o = open(); if (o > 0f) { val r = far * 1.04f * o; drawCircle(Color(0xFF6DBBFF), r + 10.dp.toPx() * (1 - o), center, 1 - o); drawCircle(Color.Black, r, center, blendMode = BlendMode.Clear) }
        }
        Image(painterResource(R.drawable.splash_note), null, Modifier.size(288.dp).graphicsLayer {
            // It hangs from the bend of the hook.
            transformOrigin = TransformOrigin(.58f, .3f); rotationZ = swing(); val o = open(); scaleX = 1 + o * 1.6f; scaleY = scaleX; alpha = (1 - o * 2.2f).coerceIn(0f, 1f)
        })
        val letters = "AkeHook"
        Row(Modifier.offset(y = 104.dp).graphicsLayer { alpha = (1 - open() * 3f).coerceIn(0f, 1f) }) {
            letters.forEachIndexed { i, c -> Text(c.toString(), Modifier.graphicsLayer { val at = ease((time() - .3f - i * .035f) / .34f); alpha = at; translationY = (1 - at) * 22.dp.toPx() }, color = Color.White, fontSize = 30.sp, fontWeight = FontWeight.Bold) }
        }
    }
}

private fun ease(t: Float) = t.coerceIn(0f, 1f).let { 1 - (1 - it) * (1 - it) * (1 - it) }
/** Degrees: two swings which die away; it begins and ends at rest, for the picture of Android before it stands still. */
internal fun swing(t: Float) = (kotlin.math.sin(t * kotlin.math.PI * 4) * -13 * (1 - t) * (1 - t)).toFloat()
