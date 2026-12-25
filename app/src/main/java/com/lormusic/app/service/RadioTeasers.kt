package com.lormusic.app.service

import android.content.Context
import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.sqrt
import kotlin.random.Random

/** A piece of a song which begins with a bar. Times in milliseconds. @property beat null when no steady one was found. @property good the higher, the more it is what people remember of the song. */
internal class Spot(val from: Double, val length: Double, val beat: Double?, val good: Double)

/** What a song is best known by. @property best the best places of it, the best one first. @property calm some bars where nobody sings, to speak over. */
internal class Spots(val best: List<Spot>, val calm: Spot?) {
    fun save() = org.json.JSONObject().put("best", org.json.JSONArray(best.map(::row))).put("calm", calm?.let(::row)).toString()
    private fun row(s: Spot) = org.json.JSONArray(listOf(s.from, s.length, s.beat ?: 0.0, s.good))
    companion object {
        fun load(text: String?): Spots? = runCatching {
            fun spot(a: org.json.JSONArray) = Spot(a.getDouble(0), a.getDouble(1), a.getDouble(2).takeIf { it > 0 }, a.getDouble(3))
            org.json.JSONObject(text!!).let { o -> Spots(o.getJSONArray("best").let { a -> List(a.length()) { spot(a.getJSONArray(it)) } }, o.optJSONArray("calm")?.let(::spot)) }
        }.getOrNull()
    }
}

/** How long a teaser may be, in milliseconds: whole bars between the two. */
private val TEASER = 4300.0..7600.0
/** Steps of the comparison of a song with itself. */
private const val STEP = 240.0
private const val BANDS = 24

/**
 * Finds the best moments of a song: loud, sung, with something which comes back again and again, as a chorus does, and a rise before it.
 * @param sheet as [melOf] writes it for [sound], and @param sounds what the ears say of it.
 */
internal fun spotsOf(sound: FloatArray, sheet: FloatArray, sounds: Sounds): Spots {
    val frames = sounds.beat.size; val length = frames * FRAME_MS
    val hop = WIDE / 50; val loud = FloatArray(frames) { f -> var s = 0f; for (i in f * hop until minOf(sound.size, (f + 1) * hop)) s += sound[i] * sound[i]; sqrt(s / hop) }
    val sums = DoubleArray(frames + 1); for (i in 0 until frames) sums[i + 1] = sums[i] + loud[i]
    fun level(a: Double, b: Double): Double { val x = (a / FRAME_MS).toInt().coerceIn(0, frames); val y = (b / FRAME_MS).toInt().coerceIn(x, frames); return if (y > x) (sums[y] - sums[x]) / (y - x) else 0.0 }
    fun sung(a: Double, b: Double): Double { val x = (a / VOICE_MS).toInt().coerceIn(0, sounds.voice.size - 1); val y = (b / VOICE_MS).toInt().coerceIn(x, sounds.voice.size - 1); var s = 0.0; for (i in x..y) s += sounds.voice[i]; return s / (y - x + 1) }
    val top = loud.sorted().let { it[(it.size * .9).toInt().coerceAtMost(it.size - 1)] }.toDouble().coerceAtLeast(1e-6)

    // The colour of every quarter of a second, without its loudness.
    val per = (STEP / FRAME_MS).toInt(); val steps = frames / per; val wide = sheet.size / frames / BANDS
    val color = Array(steps) { s ->
        val row = FloatArray(BANDS); for (f in s * per until (s + 1) * per) for (b in 0 until BANDS * wide) row[b / wide] += sheet[f * (sheet.size / frames) + b]
        val mean = row.average().toFloat(); for (i in row.indices) row[i] -= mean
        val size = sqrt(row.sumOf { (it * it).toDouble() }).toFloat().coerceAtLeast(1e-6f); for (i in row.indices) row[i] /= size; row
    }
    val usual = FloatArray(BANDS) { b -> var s = 0f; for (row in color) s += row[b]; s / steps.coerceAtLeast(1) }
    // What every moment has in common says nothing.
    for (row in color) { for (b in row.indices) row[b] -= usual[b]; val size = sqrt(row.sumOf { (it * it).toDouble() }).toFloat().coerceAtLeast(1e-6f); for (b in row.indices) row[b] /= size }
    fun returns(at: Double, span: Double): Double {
        val a = (at / STEP).toInt(); val n = (span / STEP).toInt(); if (a + n > steps) return 0.0
        val alike = ArrayList<Double>(); var i = 0
        while (i + n <= steps) { if (abs(i - a) > 40) { var s = 0f; for (k in 0 until n) for (b in 0 until BANDS) s += color[a + k][b] * color[i + k][b]; alike += s / n.toDouble() }; i++ }
        alike.sortDescending(); return if (alike.isEmpty()) 0.0 else alike.take(6).average()
    }

    val downs = peaksOf(sounds.down, -1f).filter { it in length * .10..length * .88 }
    val starts = downs.ifEmpty { generateSequence(length * .12) { it + 4000 }.takeWhile { it < length * .85 }.toList() }
    class Try(val from: Double, val length: Double, val beat: Double?)
    val tries = starts.mapNotNull { t ->
        val pulse = pulseOf(sounds, (t - 9000).coerceAtLeast(0.0), minOf(length, t + 13_000))
        if (pulse == null) Try(t, 6000.0, null) else {
            val bar = pulse.period * 4; val bars = (1..8).filter { it * bar in TEASER && it != 3 && it != 5 && it != 7 }.maxOrNull() ?: (1..8).firstOrNull { it * bar in TEASER } ?: return@mapNotNull null
            Try(t, bars * bar, pulse.period)
        }
    }.filter { it.from + it.length < length - 3000 }
    val scored = tries.map { t ->
        val level = level(t.from, t.from + t.length) / top; val rise = (level(t.from, t.from + t.length / 2) - level(t.from - 2500, t.from - 100)) / top
        val voice = sung(t.from, t.from + t.length)
        // In the middle of a word nobody wants to be thrown in: best is a short breath before the bar.
        val breath = 1 - sung(t.from - 320, t.from - 60)
        Spot(t.from, t.length, t.beat, 1.3 * level.coerceAtMost(1.2) + .9 * voice + 1.4 * returns(t.from, t.length) + .7 * rise.coerceIn(-.3, .6) + .25 * breath + (if (t.beat != null) .3 else 0.0))
    }.sortedByDescending { it.good }
    val best = ArrayList<Spot>()
    for (s in scored) { if (best.size == 4) break; if (best.none { abs(it.from - s.from) < 9000 }) best += s }

    // Four bars, or two, which play evenly without a voice.
    val calm = peaksOf(sounds.down, -1f).toList().mapNotNull { t ->
        val pulse = pulseOf(sounds, (t - 9000).coerceAtLeast(0.0), minOf(length, t + 13_000)) ?: return@mapNotNull null
        val bar = pulse.period * 4; val bars = if (bar < 2100) 4 else 2
        if (t + bars * bar > length - 500) return@mapNotNull null
        val voice = sung(t - 100, t + bars * bar); val level = level(t, t + bars * bar) / top
        val parts = (0 until bars).map { level(t + it * bar, t + (it + 1) * bar) / top }
        if (voice > .16 || level < .3) null else Spot(t, bars * bar, pulse.period, level.coerceAtMost(.9) - 2 * voice - 1.5 * (parts.max() - parts.min()))
    }.maxByOrNull { it.good }?.takeIf { it.good > .1 }
    return Spots(best, calm)
}

/** Finds and cuts the best moments of songs on the phone, and remembers where they are. */
@OptIn(UnstableApi::class)
internal class Teasers(private val context: Context) {
    private val known = context.getSharedPreferences("radio_spots", Context.MODE_PRIVATE)

    /** @param part whether a minute out of the middle of it must do, because it comes from the network or because somebody waits. */
    suspend fun find(item: MediaItem, length: Long, ears: () -> SoundModel?, part: Boolean): Spots? {
        val whole = "2:${item.mediaId}:$length"; val key = if (part) "$whole:part" else whole
        (Spots.load(known.getString(whole, null)) ?: Spots.load(known.getString(key, null)))?.let { return it }
        val from = if (part) (length * 3 / 10).coerceAtMost(90_000) else 0L
        val heard = hear(context, item, from) { rate -> Tape(rate, if (part) 75 else (length / 1000 + 5).toInt().coerceIn(30, 360), WIDE) } ?: return null
        val tape = heard.ear.sound
        if (tape.size < WIDE * 25) return null
        return withContext(Dispatchers.Default) {
            val sheet = melOf(tape); val sounds = ears()?.hear(tape, sheet) ?: return@withContext null
            val all = spotsOf(tape, sheet, sounds)
            fun late(s: Spot) = Spot(s.from + heard.begins, s.length, s.beat, s.good)
            Spots(all.best.map(::late), all.calm?.let(::late)).also { if (it.best.isNotEmpty()) known.edit().putString(key, it.save()).apply() }
        }
    }

    /** One of the best moments, by chance: the better it is, the likelier. */
    fun any(spots: Spots, random: Random): Spot? {
        val top = spots.best.firstOrNull()?.good ?: return null
        val weights = spots.best.map { kotlin.math.exp((it.good - top) * 2.5) }; var left = random.nextDouble() * weights.sum()
        for ((i, w) in weights.withIndex()) { left -= w; if (left <= 0) return spots.best[i] }
        return spots.best.first()
    }

    /** The sound from [from] on, [length] milliseconds of it, equally loud for every song. Null when it could not be loaded, or is shorter than [least]. */
    suspend fun cut(item: MediaItem, from: Double, length: Double, least: Double = length * .8): Sound? {
        val early = max(0.0, from - 150)
        val heard = hear(context, item, early.toLong()) { rate -> Record(rate, (length + from - early + 200) / 1000) } ?: return null
        val sound = withContext(Dispatchers.Default) { heard.ear.sound.part(from - heard.begins, from - heard.begins + length) }
        if (sound.ms < least) return null
        val gain = (.15 / sound.loudness().coerceAtLeast(1e-4)).toFloat().coerceAtMost(5f)
        return Sound(FloatArray(sound.size) { sound.left[it] * gain }, FloatArray(sound.size) { sound.right[it] * gain })
    }
}
