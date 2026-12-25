package com.lormusic.app.service

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.log2
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Lets a host speak in the key and on the beat of a song: what is said keeps its words and its own colour, but the height of the voice leans on the notes of the key, and every
 * part of it begins on a beat. The waves of the voice are taken apart one by one and laid down again nearer or farther from each other (TD-PSOLA).
 */
internal object VoiceTune {
    /** Milliseconds between two answers of [heights]. */
    const val EVERY = 5.0
    private const val NARROW = 8000
    /** How much of the way to the note a voice goes: less sounds like speech over music, more like a robot. */
    private const val LEAN = .9
    private const val REACH = 11

    /** How high [voice] is every [EVERY] ms, in half tones (69 is 440 Hz); NaN where nothing swings. */
    fun heights(voice: FloatArray, rate: Int): DoubleArray {
        val x = if (rate == NARROW) voice else Narrow(rate, (voice.size.toLong() * NARROW / rate).toInt(), NARROW).also { n -> voice.forEach(n::hear) }.let { it.sound.copyOf(it.size) }
        val step = (NARROW * EVERY / 1000).toInt(); val window = NARROW / 25; val count = (voice.size * 1000.0 / rate / EVERY).toInt() + 1
        val loud = sqrt(x.sumOf { (it * it).toDouble() } / x.size.coerceAtLeast(1))
        fun find(low: Double, high: Double): DoubleArray {
            val from = (NARROW / high).toInt().coerceAtLeast(8); val to = (NARROW / low).toInt(); val like = DoubleArray(to + 2)
            return DoubleArray(count) { n ->
                val a = n * step - window / 2 - to / 2
                fun at(i: Int) = if (i in x.indices) x[i].toDouble() else 0.0
                var own = 0.0; for (i in 0 until window) own += at(a + i) * at(a + i)
                if (own / window < loud * loud * .02) return@DoubleArray Double.NaN
                var other = 0.0; for (i in 0 until window) other += at(a + from - 1 + i).let { it * it }
                for (lag in from - 1..to + 1) {
                    var sum = 0.0; for (i in 0 until window) sum += at(a + i) * at(a + lag + i)
                    like[lag] = sum / sqrt(own * other + 1e-12)
                    other += at(a + lag + window).let { it * it } - at(a + lag).let { it * it }
                }
                val top = (from..to).maxOf { like[it] }
                if (top < .55) return@DoubleArray Double.NaN
                // Twice as long repeats just as well: the shortest good one is the right one.
                val lag = (from..to).first { like[it] >= top * .9 && like[it] >= like[it - 1] && like[it] >= like[it + 1] || like[it] == top }
                val l = like[lag - 1]; val m = like[lag]; val r = like[lag + 1]; val bend = l - 2 * m + r
                69 + 12 * log2(NARROW / (lag + if (abs(bend) < 1e-9) 0.0 else ((l - r) / 2 / bend).coerceIn(-.5, .5)) / 440.0)
            }
        }
        val rough = find(65.0, 420.0); val sure = rough.filter { !it.isNaN() }.sorted()
        if (sure.size < 6) return DoubleArray(count) { Double.NaN }
        val middle = 440 * 2.0.pow((sure[sure.size / 2] - 69) / 12)
        val fine = find((middle * .58).coerceAtLeast(60.0), (middle * 1.85).coerceAtMost(500.0))
        // A single jump is a mistake of the ear, not of the voice.
        return DoubleArray(count) { n -> if (fine[n].isNaN()) Double.NaN else (maxOf(0, n - 2)..minOf(count - 1, n + 2)).map { fine[it] }.filter { !it.isNaN() }.sorted().let { it[it.size / 2] } }
    }

    /** What it costs to stand on [note] while [key] sounds: nothing on the three notes of its chord, much beside its scale. */
    fun cost(note: Int, key: Key): Double {
        val at = ((note - key.tonic) % 12 + 12) % 12
        return if (key.minor) when (at) { 0, 3, 7 -> 0.0; 5, 10 -> .3; 2, 8 -> .8; else -> 4.0 } else when (at) { 0, 4, 7 -> 0.0; 2, 9 -> .3; 5, 11 -> .8; else -> 4.0 }
    }

    /**
     * The notes a voice of these [heights] goes along: near to what it does anyway, and not another one for every sound.
     * @param change how far the song has become the next one, 0 to 1, at each of the [heights]: so far count the notes of [to], and those of [from] for the rest.
     */
    fun notes(heights: DoubleArray, from: Key, to: Key, change: (Int) -> Double): IntArray {
        val known = heights.filter { !it.isNaN() }.sorted(); if (known.isEmpty()) return IntArray(heights.size)
        val low = known[known.size / 2].roundToInt() - REACH; val width = 2 * REACH + 1
        var sum = DoubleArray(width); val way = Array(heights.size) { ByteArray(width) }
        for (n in heights.indices) {
            val h = heights[n]; val w = change(n).coerceIn(0.0, 1.0)
            val best = sum.indices.minByOrNull { sum[it] }!!; val jump = sum[best] + if (h.isNaN()) .35 else 1.6
            sum = DoubleArray(width) { i ->
                val stay = sum[i]; way[n][i] = (if (stay <= jump) i else best).toByte()
                minOf(stay, jump) + if (h.isNaN()) 0.0 else .045 * ((h - low - i).pow(2) + (1 - w) * cost(low + i, from) + w * cost(low + i, to))
            }
        }
        val result = IntArray(heights.size); var i = sum.indices.minByOrNull { sum[it] }!!
        for (n in heights.indices.reversed()) { result[n] = low + i; i = way[n][i].toInt() }
        return result
    }

    /**
     * [voice] [speed] times as fast, and on the notes of [from], which become those of [to]. Without a key it keeps its own height.
     * @param change as in [notes], for a moment of the voice in milliseconds before it is stretched.
     */
    fun sung(voice: FloatArray, rate: Int, speed: Double, from: Key?, to: Key? = from, change: (Double) -> Double = { 0.0 }): FloatArray {
        if (voice.size < rate / 20) return voice
        val heights = heights(voice, rate); val a = from ?: to; val b = to ?: from
        val turn = DoubleArray(heights.size)
        if (a != null && b != null) {
            val notes = notes(heights, a, b) { change(it * EVERY) }; var last = 0.0
            for (n in heights.indices) { if (!heights[n].isNaN()) last = LEAN * (notes[n] - heights[n]).coerceIn(-5.0, 5.0); turn[n] = last }
            // From note to note it slides, as a voice does.
            var now = turn[0]; for (n in turn.indices) { now += (turn[n] - now) * .5; turn[n] = now }
            now = turn.last(); for (n in turn.indices.reversed()) { now += (turn[n] - now) * .5; turn[n] = now }
        }
        val marks = marks(voice, rate, heights); val out = FloatArray((voice.size / speed).toInt()); var at = 0.0; var k = 0
        while (at < out.size) {
            val here = at * speed
            while (k + 1 < marks.size && abs(marks[k + 1] - here) <= abs(marks[k] - here)) k++
            val before = if (k > 0) marks[k] - marks[k - 1] else marks[1] - marks[0]; val after = if (k + 1 < marks.size) marks[k + 1] - marks[k] else before
            val n = (here * 1000 / rate / EVERY).toInt().coerceIn(turn.indices); val swings = !heights[(marks[k] * 1000.0 / rate / EVERY).toInt().coerceIn(heights.indices)].isNaN()
            val gap = ((before + after) / 2.0).let { if (swings) it / 2.0.pow(turn[n] / 12) else it }
            // One wave with half of its neighbours on both sides, laid where the next one belongs.
            val gain = (gap / ((before + after) / 2.0)).toFloat(); val place = at.roundToInt()
            for (i in -before..after) {
                val source = marks[k] + i; val target = place + i
                if (source in voice.indices && target in out.indices) out[target] += voice[source] * gain * (.5 + .5 * cos(PI * i / (if (i < 0) before else after))).toFloat()
            }
            at += gap
        }
        return out
    }

    /** The top of every wave, and where nothing swings a mark every eight milliseconds. */
    private fun marks(voice: FloatArray, rate: Int, heights: DoubleArray): IntArray {
        // A voice pushes to one side more than to the other: the marks belong to that one.
        val side = if (voice.sumOf { (it * it * it).toDouble() } < 0) -1 else 1; val rest = rate / 125
        val result = ArrayList<Int>(); var at = 0; var swung = false
        while (at < voice.size) {
            val h = heights[(at * 1000.0 / rate / EVERY).toInt().coerceIn(heights.indices)]
            if (h.isNaN()) { result += at; at += rest; swung = false; continue }
            val wave = rate / (440 * 2.0.pow((h - 69) / 12)); val from = if (swung) at - (wave * .18).toInt() else at - (wave * .3).toInt(); val to = if (swung) at + (wave * .18).toInt() else at + (wave * .7).toInt()
            val top = (from.coerceAtLeast((result.lastOrNull() ?: -1) + rest / 4 + 1)..to.coerceAtMost(voice.size - 1)).maxByOrNull { voice[it] * side * (1 - .25f * abs(it - at) / wave.toFloat()) } ?: at
            result += top; at = top + wave.roundToInt(); swung = true
        }
        while (result.size < 2) result += (result.lastOrNull() ?: 0) + rest
        return result.toIntArray()
    }

    /** Where a part of what is said begins, before the [end] of the time there is (a negative number), and how fast it is said. */
    class Place(val at: Double, val speed: Double)

    /**
     * Lays [parts] of speech, so many milliseconds each, one after the other so that every one begins on one of [beats], the last one ends shortly before 0, and nobody has to hurry.
     * @param beats moments before 0, in milliseconds, in order.
     */
    fun lay(parts: List<Double>, beats: List<Double>): List<Place>? {
        if (parts.isEmpty()) return null
        // From the last part to the first one: the best way for the rest, when that begins on a beat.
        var next: Array<Pair<Double, List<Place>>?>? = null
        for ((n, length) in parts.withIndex().reversed()) {
            val now = arrayOfNulls<Pair<Double, List<Place>>>(beats.size)
            for (i in beats.indices) {
                fun rate(end: Double, rest: Pair<Double, List<Place>>?) {
                    val room = end - beats[i] - 70; if (room < length * .8) return
                    val speed = (length / room).coerceIn(.93, 1.16); if (length / room > 1.16) return
                    val idle = room - length / speed
                    val cost = 9 * abs(log2(speed)) + idle / (if (rest == null) 900 else 420) + (rest?.first ?: 0.0)
                    if (cost < (now[i]?.first ?: 1e9)) now[i] = cost to listOf(Place(beats[i], speed)) + rest?.second.orEmpty()
                }
                if (n == parts.lastIndex) rate(0.0, null) else for (j in i + 1 until beats.size) next!![j]?.let { rate(beats[j], it) }
            }
            next = now
        }
        return next!!.filterNotNull().minByOrNull { it.first }?.second
    }
}
