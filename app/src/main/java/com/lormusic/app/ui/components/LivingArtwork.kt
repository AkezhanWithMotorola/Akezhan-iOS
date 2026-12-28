package com.lormusic.app.ui.components

import android.graphics.Bitmap
import androidx.annotation.OptIn
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.media3.common.util.UnstableApi
import com.lormusic.app.model.Song
import com.lormusic.app.service.AudioLevels
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * Feels the beat of what is playing right now: [beat] jumps to 1 with every kick or snare and is nearly gone before the next one, however fast they come. A steady hum is no beat, so only
 * what rises counts; and what is loud for a quiet song counts as much as a kick in a loud one.
 */
internal class Pulse {
    /** One part of the sound, which hits when it rises from where it has sunk to. */
    private class Drum(private val least: Float) {
        private var low = 0f; private var top = 0f; private var slow = 0f; private var strongest = least; private var ready = true

        /** @return how hard it hits just now, or 0. */
        fun hit(level: Float, seconds: Float): Float {
            val sudden = level - slow; slow += (level - slow) * (1f - exp(-14f * seconds))
            strongest = max(least, strongest * exp(-.22f * seconds))
            if (!ready) {
                top = max(top, level); strongest = max(strongest, top - low)
                // It sinks only a little between two fast hits.
                if (top - level > .22f * strongest) { ready = true; low = level }
                return 0f
            }
            low = min(level, low + (level - low) * (1f - exp(-1.2f * seconds)))
            val rise = level - low
            if (rise < .42f * strongest || sudden < .2f * strongest) return 0f
            ready = false; top = level; strongest = max(strongest, rise)
            return (rise / strongest).coerceIn(.6f, 1f)
        }
    }

    var beat = 0f; private set
    /** How loud it is at all, slowly. */
    var energy = 0f; private set
    private val kick = Drum(.12f); private val snare = Drum(.18f)
    private var goal = 0f; private var since = 9f; private var apart = .5f

    fun feel(bands: FloatArray, seconds: Float) {
        if (seconds <= 0f) return
        var bass = 0f; for (i in 0 until LOW) bass += bands[i]; bass /= LOW
        var middle = 0f; for (i in MIDDLE) middle += bands[i]; middle /= MIDDLE.count()
        var all = 0f; for (b in bands) all += b; all /= bands.size
        since += seconds
        val hit = max(kick.hit(bass, seconds), .75f * snare.hit(middle, seconds))
        // Nine in a second is the most: more is a trill, not a beat.
        if (hit > 0f && since > .1f) { apart += (since.coerceIn(.1f, .7f) - apart) * .5f; since = 0f; goal = hit }
        if (goal > 0f) { beat += (goal - beat) * (1f - exp(-60f * seconds)); if (beat > .85f * goal) goal = 0f }
        // It has to be dark again when the next one comes.
        else beat *= exp(-(1.9f / apart).coerceIn(4.2f, 13f) * seconds)
        energy += (all - energy) * (1f - exp(-1.6f * seconds))
    }

    private companion object { /** The bands up to about 170 Hz. */ const val LOW = 6; /** About 400 Hz to 3 kHz. */ val MIDDLE = 9..17 }
}

/** A cover as a background: small, soft and strong in colour, and once more with edges that fade away. @property dim how much black it needs so that white letters can be read on it. */
internal class SoftArtwork(val whole: ImageBitmap, val spot: ImageBitmap, val dim: Float)

private val soft = android.util.LruCache<String, SoftArtwork>(6)

internal fun soften(source: Bitmap): SoftArtwork {
    val n = SIDE
    val small = Bitmap.createScaledBitmap(source.let { if (it.config == Bitmap.Config.HARDWARE) it.copy(Bitmap.Config.ARGB_8888, false) else it }, n, n, true)
    val pixels = IntArray(n * n); small.getPixels(pixels, 0, n, 0, 0, n, n)
    val rgb = Array(3) { c -> FloatArray(n * n) { (pixels[it] shr (16 - 8 * c) and 255) / 255f } }
    // Three boxes one after the other are nearly a bell.
    val room = FloatArray(n * n)
    for (plane in rgb) for (radius in intArrayOf(9, 8, 8)) { box(plane, room, n, radius, 1, n); box(room, plane, n, radius, n, 1) }
    var light = 0f
    for (i in 0 until n * n) {
        val grey = .3f * rgb[0][i] + .59f * rgb[1][i] + .11f * rgb[2][i]
        for (plane in rgb) plane[i] = (grey + (plane[i] - grey) * 1.7f).coerceIn(0f, 1f)
        light += .3f * rgb[0][i] + .59f * rgb[1][i] + .11f * rgb[2][i]
    }
    light /= n * n
    fun picture(alpha: (Int) -> Float): ImageBitmap {
        for (i in 0 until n * n) {
            fun c(p: Int) = (rgb[p][i] * 255f + .5f).toInt()
            pixels[i] = ((alpha(i) * 255f).toInt() shl 24) or (c(0) shl 16) or (c(1) shl 8) or c(2)
        }
        return Bitmap.createBitmap(pixels, n, n, Bitmap.Config.ARGB_8888).asImageBitmap()
    }
    return SoftArtwork(picture { 1f }, picture { i ->
        val x = (i % n + .5f) / n * 2 - 1; val y = (i / n + .5f) / n * 2 - 1
        val r = (1f - kotlin.math.sqrt(x * x + y * y)).coerceIn(0f, 1f); r * r * (3 - 2 * r)
    }, if (light <= .3f) .1f else (1f - .3f / light + .1f).coerceIn(.1f, .72f))
}

/** Means of 2[radius]+1 values along one direction; what lies over the edge is like the edge. */
private fun box(from: FloatArray, to: FloatArray, n: Int, radius: Int, step: Int, across: Int) {
    for (line in 0 until n) {
        val start = line * across; var sum = 0f
        for (k in -radius..radius) sum += from[start + k.coerceIn(0, n - 1) * step]
        for (k in 0 until n) {
            to[start + k * step] = sum / (2 * radius + 1)
            sum += from[start + min(k + radius + 1, n - 1) * step] - from[start + max(k - radius, 0) * step]
        }
    }
}

private const val SIDE = 96

/**
 * The background of the lyrics: the colours of the cover drift through each other, and with every beat of the music they swell and light up. A paused song keeps them still.
 */
@OptIn(UnstableApi::class)
@Composable
internal fun LivingArtwork(song: Song, playing: Boolean, modifier: Modifier = Modifier, dark: Boolean = true) {
    val context = LocalContext.current
    val key = artworkKey(song)
    var under by remember { mutableStateOf<SoftArtwork?>(null) }
    var over by remember { mutableStateOf(soft.get(key)) }
    val seen = remember { Animatable(1f) }
    LaunchedEffect(key) {
        val next = soft.get(key) ?: withContext(Dispatchers.Default) {
            val picture = loadSongBitmap(context, key, song.albumArtUri, song.uri)?.asAndroidBitmap() ?: plain(song.coverColorSeed)
            runCatching { soften(picture) }.getOrNull()
        }?.also { soft.put(key, it) } ?: return@LaunchedEffect
        if (next !== over) { under = over; seen.snapTo(if (over == null) .999f else 0f); over = next; seen.animateTo(1f, tween(900)); under = null }
    }
    val pulse = remember { Pulse() }
    var time by remember { mutableFloatStateOf((song.id.hashCode() and 1023) / 10f) }
    LaunchedEffect(playing) {
        var last = withFrameNanos { it }
        // After a pause the last beat still fades away.
        var rest = if (playing) Float.MAX_VALUE else 1.2f
        while (rest > 0f) { withFrameNanos { now ->
            val seconds = ((now - last) / 1e9f).coerceIn(0f, .1f); last = now
            pulse.feel(AudioLevels.now(), seconds)
            time += seconds * (.55f + 1.1f * pulse.energy + .9f * pulse.beat) * min(1f, rest / 1.2f)
            if (!playing) rest -= seconds
        }; com.lormusic.app.Strength.breathe() }
    }
    Canvas(modifier) {
        drawRect(Color.Black)
        val t = time; val beat = pulse.beat
        under?.let { field(it, t, beat, 1f, dark) }
        over?.let { field(it, t, beat, seen.value, dark) }
    }
}

/** For a song without a cover: the one which is drawn for it, without the white note. */
private fun plain(seed: Int): Bitmap = defaultCoverPicture(seed, SIDE, note = false).asAndroidBitmap()

private fun DrawScope.field(art: SoftArtwork, t: Float, beat: Float, alpha: Float, dark: Boolean) {
    val far = max(size.width, size.height); val near = min(size.width, size.height); val middle = Offset(size.width / 2, size.height / 2)
    fun lay(picture: ImageBitmap, at: Offset, side: Float, turn: Float, strength: Float) = withTransform({ rotate(turn, at) }) {
        val s = side.toInt()
        drawImage(picture, dstOffset = IntOffset((at.x - side / 2).toInt(), (at.y - side / 2).toInt()), dstSize = IntSize(s, s), alpha = strength * alpha, filterQuality = FilterQuality.Medium)
    }
    val a = (t * 2 * PI / 60).toFloat()
    lay(art.whole, middle, far * (1.75f + .05f * beat), t * 2.4f, 1f)
    for ((i, spot) in SPOTS.withIndex()) {
        val at = middle + Offset(cos(a * spot.speed + spot.phase) * size.width * spot.x, sin(a * spot.speed * 1.3f + spot.phase) * size.height * spot.y)
        // They do not all swell alike, or it would be a zoom.
        lay(art.spot, at, (near * .55f + far * .45f) * (spot.size + (.12f + .06f * i) * beat), t * spot.turn, .92f)
    }
    if (dark) drawRect(Color.Black, alpha = (art.dim * (1f - .28f * beat)).coerceIn(0f, 1f) * alpha)
    // The light of the beat itself comes from the colours of the cover.
    if (beat > .01f) lay(art.spot, middle + Offset(cos(a) * size.width * .2f, sin(a * 1.7f) * size.height * .22f), far * (1.1f + .25f * beat), -t * 3f, .3f * beat)
}

private class Spot(val x: Float, val y: Float, val size: Float, val speed: Float, val phase: Float, val turn: Float)
private val SPOTS = listOf(Spot(.36f, .3f, 1.15f, 2.1f, .4f, -5f), Spot(.4f, .36f, 1f, -1.6f, 2.6f, 7f), Spot(.3f, .4f, .85f, 2.7f, 4.4f, -9f))
