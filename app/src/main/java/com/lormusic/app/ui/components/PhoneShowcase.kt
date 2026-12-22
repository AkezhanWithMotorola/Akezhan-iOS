package com.lormusic.app.ui.components

import android.os.SystemClock
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.lormusic.app.beta190Text
import com.lormusic.app.data.LiquidGeometry.smooth
import kotlin.math.cos
import kotlin.math.sin

/**
 * The run of the showcase in seconds: the phone spins in, shows [slides] pictures, spins out. [exitAt] is moved
 * earlier when the viewer skips the rest.
 */
class ShowcaseTimeline(private val slides: Int) {
    @Volatile var exitAt = ENTER + slides * SLIDE
        private set

    fun skip(now: Float) { exitAt = minOf(exitAt, maxOf(now, ENTER * .6f)) }
    fun over(time: Float) = time >= exitAt + EXIT
    fun slide(time: Float) = ((minOf(time, exitAt - .001f) - ENTER) / SLIDE).toInt().coerceIn(0, slides - 1)
    /** Seconds since the current picture appeared; negative while the phone is still arriving. */
    fun within(time: Float) = minOf(time, exitAt) - ENTER - slide(time) * SLIDE

    fun pose(time: Float): PhonePose {
        val come = (time / ENTER).coerceIn(0f, 1f).let { 1f - (1f - it) * (1f - it) * (1f - it) }
        val gone = ((time - exitAt) / EXIT).coerceIn(0f, 1f).let { it * it * it }
        // While it stands it sways a little, so that the edge and the light on it stay alive.
        val sway = smooth(.6f, 1f, come) * (1f - gone)
        return PhonePose(
            turn = -540f * (1f - come) + 540f * gone + 13f * sway * sin(time * .9f),
            tilt = 14f * (1f - come) + 5f * sway * cos(time * .7f) - 16f * gone,
            roll = -16f * (1f - come) + 16f * gone,
            scale = smooth(0f, .85f, come) * (1f - smooth(.15f, 1f, gone)),
            screen = smooth(.75f, 1f, come) * (1f - smooth(0f, .35f, gone)),
        )
    }

    companion object {
        const val ENTER = 1.9f
        const val SLIDE = 3.4f
        const val EXIT = 1.3f
    }
}

/** Once per installation; the tour can be opened again from the settings. */
internal fun showcaseSeen(context: android.content.Context) = context.getSharedPreferences("showcase", 0).getBoolean("tour_1", false)
internal fun markShowcaseSeen(context: android.content.Context) =
    context.getSharedPreferences("showcase", 0).edit().putBoolean("tour_1", true).apply()

/** Window over the app in which a 3D phone presents what is new, and then leaves by itself. */
@Composable
fun PhoneShowcase(onFinish: () -> Unit) {
    val finish by rememberUpdatedState(onFinish)
    val timeline = remember { ShowcaseTimeline(SHOWCASE_SCENES) }
    var time by remember { mutableFloatStateOf(0f) }
    var flat by remember { mutableStateOf(false) }
    val clock = remember { ShowcaseClock() }
    LaunchedEffect(Unit) {
        val start = withFrameMillis { it }
        while (!timeline.over(time)) time = withFrameMillis { clock.at(it - start) }
        finish()
    }
    val skip = { timeline.skip(time) }
    androidx.activity.compose.BackHandler(onBack = skip)

    val titles = showcaseTitles()
    val scrim = smooth(0f, .5f, time) * (1f - smooth(timeline.exitAt + ShowcaseTimeline.EXIT * .45f, timeline.exitAt + ShowcaseTimeline.EXIT, time))
    val words = smooth(ShowcaseTimeline.ENTER * .8f, ShowcaseTimeline.ENTER, time) * (1f - smooth(timeline.exitAt, timeline.exitAt + .3f, time))
    Box(
        Modifier
            .fillMaxSize()
            .graphicsLayer { alpha = scrim }
            .background(Brush.verticalGradient(listOf(Color(0xF2101426), Color(0xF20A0A12), Color(0xF21B1030))))
            .clickable(remember { MutableInteractionSource() }, null) { }
    ) {
        Column(Modifier.fillMaxSize().systemBarsPadding(), horizontalAlignment = Alignment.CenterHorizontally) {
            TextButton(skip, Modifier.align(Alignment.End).padding(8.dp).graphicsLayer { alpha = words }) {
                Text(beta190Text("Пропустить", "Skip", "Пропустити", "Überspringen", "Pomiń"), color = Color.White.copy(alpha = .8f))
            }
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                if (flat) FlatPhone(timeline, time)
                else AndroidView(
                    factory = { context ->
                        val painter = ShowcasePainter()
                        PhoneView(context, clock::now, timeline::pose, { at, into -> painter.paint(into, timeline.slide(at), timeline.within(at)) }) { flat = true }
                    },
                    modifier = Modifier.fillMaxSize()
                )
            }
            AnimatedContent(
                timeline.slide(time),
                Modifier.fillMaxWidth().padding(horizontal = 28.dp).heightIn(min = 104.dp).graphicsLayer { alpha = words },
                transitionSpec = { fadeIn(tween(360, 120)) togetherWith fadeOut(tween(200)) }, label = "showcaseText"
            ) { index ->
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(titles[index].first, color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
                    Spacer(Modifier.height(6.dp))
                    Text(titles[index].second, color = Color.White.copy(alpha = .7f), fontSize = 16.sp, textAlign = TextAlign.Center)
                }
            }
            Row(Modifier.padding(bottom = 20.dp, top = 8.dp).graphicsLayer { alpha = words }, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                repeat(SHOWCASE_SCENES) {
                    Box(Modifier.size(if (it == timeline.slide(time)) 20.dp else 7.dp, 7.dp).background(Color.White.copy(alpha = if (it == timeline.slide(time)) .95f else .3f), CircleShape))
                }
            }
        }
    }
}

/** Seconds of the showcase for the drawing thread; stands still while the window does not get frames. */
private class ShowcaseClock {
    @Volatile private var seconds = 0f
    @Volatile private var stamp = 0L
    private var last = 0L

    fun at(frame: Long): Float {
        seconds += (frame - last).coerceIn(0L, 100L) / 1000f
        last = frame
        stamp = SystemClock.uptimeMillis()
        return seconds
    }

    fun now() = seconds + if (stamp == 0L) 0f else (SystemClock.uptimeMillis() - stamp).coerceIn(0L, 20L) / 1000f
}

/** Stand-in for the 3D phone where OpenGL ES 3 is missing: a flat one with the same moves. */
@Composable
private fun FlatPhone(timeline: ShowcaseTimeline, time: Float) {
    val painter = remember { ShowcasePainter() }
    val pose = timeline.pose(time)
    val front = cos(Math.toRadians(pose.turn.toDouble())) > 0
    val shape = RoundedCornerShape(38.dp)
    Box(
        Modifier
            .fillMaxHeight(.92f)
            .aspectRatio(.488f)
            .graphicsLayer {
                rotationY = pose.turn
                rotationX = -pose.tilt
                rotationZ = -pose.roll
                scaleX = pose.scale
                scaleY = pose.scale
                cameraDistance = 18f
            }
            .background(if (front) Color.Black else Color(0xFF6F9A9B), shape)
            .border(2.dp, Color(0xFF86B4B5), shape)
            .padding(8.dp)
            .clip(RoundedCornerShape(31.dp))
    ) {
        if (front) Canvas(Modifier.fillMaxSize().graphicsLayer { alpha = pose.screen }) {
            scale(size.width / PHONE_SCREEN_WIDTH, size.height / PHONE_SCREEN_HEIGHT, Offset.Zero) {
                drawIntoCanvas { painter.paint(it.nativeCanvas, timeline.slide(time), timeline.within(time)) }
            }
        }
    }
}

@Composable
private fun showcaseTitles(): List<Pair<String, String>> = listOf(
    beta190Text("Листай обложки", "Swipe the covers", "Гортай обкладинки", "Cover durchblättern", "Przesuwaj okładki") to
        beta190Text("Соседний трек уже виден рядом", "The next track is right beside this one", "Сусідній трек уже видно поруч",
            "Der nächste Titel ist schon zu sehen", "Następny utwór widać tuż obok"),
    beta190Text("Обложка на весь экран", "Full-screen artwork", "Обкладинка на весь екран", "Cover im Vollbild", "Okładka na cały ekran") to
        beta190Text("Новая страница альбома и плейлиста", "A new album and playlist page", "Нова сторінка альбому та плейлиста",
            "Neue Seite für Alben und Playlists", "Nowa strona albumu i playlisty"),
    beta190Text("Назад — и в мини-плеер", "Back to the mini player", "Назад — і в міні-плеєр", "Zurück zum Mini-Player", "Wstecz do miniodtwarzacza") to
        beta190Text("Обложка сама долетит до места", "The cover flies there by itself", "Обкладинка сама долетить на місце",
            "Das Cover fliegt von selbst dorthin", "Okładka sama tam doleci"),
    beta190Text("Жидкое стекло", "Liquid glass", "Рідке скло", "Flüssiges Glas", "Płynne szkło") to
        beta190Text("Окна вытекают из кнопок, а на док падает снег", "Windows flow out of buttons, snow falls on the dock",
            "Вікна витікають із кнопок, а на док падає сніг", "Fenster fließen aus Knöpfen, Schnee fällt aufs Dock", "Okna wypływają z przycisków, a na dok pada śnieg"),
)
