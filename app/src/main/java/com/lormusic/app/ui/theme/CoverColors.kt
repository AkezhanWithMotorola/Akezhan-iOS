package com.lormusic.app.ui.theme

import android.content.Context
import android.graphics.Bitmap
import android.util.LruCache
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import com.lormusic.app.model.Song
import com.lormusic.app.ui.components.artworkKey
import com.lormusic.app.ui.components.coverTones
import com.lormusic.app.ui.components.loadSongBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/** The colours which the app takes from the cover of the song that plays. */
internal object CoverColors {
    private const val SETTINGS = "cover_colors"
    private val found = LruCache<String, Color>(200)
    private var read = false

    /** Whether the whole app wears the colour of the cover, and that colour. */
    var on by mutableStateOf(true); private set
    var seed by mutableStateOf<Color?>(null); private set

    fun open(context: Context) { if (read) return; read = true; on = context.getSharedPreferences(SETTINGS, Context.MODE_PRIVATE).getBoolean("on", true) }
    fun turn(context: Context, on: Boolean) { this.on = on; context.getSharedPreferences(SETTINGS, Context.MODE_PRIVATE).edit().putBoolean("on", on).apply() }

    /** The colour of [song], out of its cover or out of the one drawn for it. */
    suspend fun of(context: Context, song: Song): Color {
        val key = artworkKey(song); found.get(key)?.let { return it }
        val picture = loadSongBitmap(context, key, song.albumArtUri, song.uri)?.asAndroidBitmap() ?: return coverTones(song.coverColorSeed).bright
        return withContext(Dispatchers.Default) { main(picture) }.also { found.put(key, it) }
    }

    suspend fun follow(context: Context, song: Song?) { if (song != null) of(context, song).let { if (it != seed) seed = it } }

    private fun main(picture: Bitmap): Color {
        val n = 48; val readable = if (picture.config == Bitmap.Config.HARDWARE) picture.copy(Bitmap.Config.ARGB_8888, false) else picture
        val pixels = IntArray(n * n); Bitmap.createScaledBitmap(readable, n, n, true).getPixels(pixels, 0, n, 0, 0, n, n)
        return Color(mainColor(pixels))
    }
}

/**
 * The colour somebody would name when asked for that of the picture: not the mean, which is mud, but the hue which takes most of the room, each point counting by how much colour it has.
 * A picture without colour gives its grey.
 */
internal fun mainColor(pixels: IntArray): Int {
    val weight = DoubleArray(36); val sum = Array(36) { DoubleArray(3) }; var grey = 0.0
    for (p in pixels) {
        val r = p shr 16 and 255; val g = p shr 8 and 255; val b = p and 255; val high = max(r, max(g, b)); val low = min(r, min(g, b)); grey += .3 * r + .59 * g + .11 * b
        if (high < 28 || high - low < 14) continue
        val d = (high - low).toDouble(); val hue = when (high) { r -> ((g - b) / d + 6) % 6; g -> (b - r) / d + 2; else -> (r - g) / d + 4 }
        // Pale and dark points say little, and skin and wood (dull orange) less than a true colour.
        val w = (d / high) * sqrt(high / 255.0) * d / 255; val bin = (hue * 6).toInt() % 36
        weight[bin] += w; sum[bin][0] += r * w; sum[bin][1] += g * w; sum[bin][2] += b * w
    }
    // Neighbours belong together: a hue seldom keeps to one of 36 boxes.
    val best = weight.indices.maxBy { weight[it] * 1.0 + .7 * (weight[(it + 35) % 36] + weight[(it + 1) % 36]) }; val around = listOf((best + 35) % 36, best, (best + 1) % 36); val all = around.sumOf { weight[it] }
    if (all < pixels.size * .004) return (grey / pixels.size).toInt().coerceIn(96, 214).let { (0xFF shl 24) or (it shl 16) or (it shl 8) or min(255, it + 4) }
    val c = IntArray(3) { i -> (around.sumOf { sum[it][i] } / all).toInt() }
    // Strong and light enough to be seen on a dark page.
    val high = c.max().coerceAtLeast(1); val lift = max(1.0, 178.0 / high); return (0xFF shl 24) or ((c[0] * lift).toInt().coerceAtMost(255) shl 16) or ((c[1] * lift).toInt().coerceAtMost(255) shl 8) or (c[2] * lift).toInt().coerceAtMost(255)
}
