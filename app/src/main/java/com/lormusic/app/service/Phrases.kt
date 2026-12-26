package com.lormusic.app.service

import org.json.JSONObject
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.round
import kotlin.math.sqrt

/**
 * The beats of a piece of music, one after another.
 * @property first the time of the first one, in milliseconds of the track. @property looks [LOOKS] numbers for each of them.
 */
internal class Beats(val first: Double, val period: Double, val looks: Array<DoubleArray>)

internal const val LOOKS = 11
private const val WINDOW = 4096

/** How each beat sounds: loudness of the three bands, hits on it and half a beat later, and how much the notes changed. */
internal fun beatsOf(bands: List<FloatArray>, sound: FloatArray, rate: Double, tempo: Tempo, begins: Double): Beats? {
    val hop = 5.0
    val size = bands[0].size
    val every = tempo.period / hop
    val first = ((tempo.bar - begins) / hop).let { it - kotlin.math.floor(it / every) * every }
    val count = ((size - 4 - first) / every).toInt()
    if (count < 16) return null
    val loud = bands.map { x -> DoubleArray(count) { i ->
        val from = (first + i * every).toInt(); val to = minOf(size, (first + (i + 1) * every).toInt())
        var sum = 0.0; for (j in from until to) sum += x[j]; ln(sum / (to - from) + 1e-3)
    } }
    val hits = bands.map { onsetsOf(it, hop) }
    fun hit(x: DoubleArray, mean: Double, at: Double): Double {
        var top = 0.0; for (j in (at - 3).toInt().coerceAtLeast(0)..minOf(size - 1, (at + 4).toInt())) top = max(top, x[j]); return minOf(top / mean, 24.0) / 8
    }
    val notes = Array(count) { i -> notesAt(sound, ((first + (i + .5) * every) * hop * rate / 1000).toInt(), rate) }
    fun apart(a: DoubleArray, b: DoubleArray): Double {
        var ab = 0.0; var aa = 0.0; var bb = 0.0
        for (i in 0..11) { ab += a[i] * b[i]; aa += a[i] * a[i]; bb += b[i] * b[i] }
        return if (aa * bb < 1e-12) 0.0 else 1 - ab / sqrt(aa * bb)
    }
    fun around(from: Int, to: Int) = DoubleArray(12) { n -> var s = 0.0; for (i in max(0, from) until minOf(count, to)) s += notes[i][n]; s }
    val middles = loud.map { it.average() }; val means = hits.map { it.average() + 1e-6 }
    return Beats(begins + first * hop, tempo.period, Array(count) { i ->
        val at = first + i * every
        DoubleArray(LOOKS) { k -> when (k) {
            0, 1, 2 -> loud[k][i] - middles[k]
            3, 4, 5 -> hit(hits[k - 3], means[k - 3], at)
            6, 7, 8 -> hit(hits[k - 6], means[k - 6], at + every / 2)
            9 -> if (i == 0) 0.0 else apart(notes[i], notes[i - 1]) * 3
            else -> if (i < 2) 0.0 else apart(around(i - 4, i), around(i, i + 4)) * 3
        } }
    })
}

private fun notesAt(sound: FloatArray, middle: Int, rate: Double): DoubleArray {
    val re = DoubleArray(WINDOW); val im = DoubleArray(WINDOW)
    for (i in 0 until WINDOW) { val at = middle - WINDOW / 2 + i; if (at in sound.indices) re[i] = sound[at] * (.5 - .5 * cos(2 * PI * i / WINDOW)) }
    transform(re, im)
    val notes = DoubleArray(12)
    for (i in (60 * WINDOW / rate).toInt()..minOf((1500 * WINDOW / rate).toInt(), WINDOW / 2 - 1)) {
        val pitch = 12 * MixModel.log2(i * rate / WINDOW / 440) + 69
        notes[Math.floorMod(round(pitch).toInt(), 12)] += sqrt(sqrt(re[i] * re[i] + im[i] * im[i]))
    }
    // The even part is noise and drums.
    val least = notes.min(); for (i in 0..11) notes[i] -= least
    return notes
}

/**
 * Bars and phrases of a track, or of a part of it.
 * @property first the time of the first bar, in milliseconds of the track.
 * @property sure how certain the first beat of the bars is, 0 to 1.
 * @property news how much every bar sounds like the beginning of a new part; about 0 for most of them, 1 and more for a clear one.
 * @property onBeat how certain it is that the beats are not taken for what is between them.
 */
internal class Phrases(val first: Double, val sure: Double, val news: DoubleArray, val onBeat: Double = 1.0)

/** Where bars and phrases begin. Learned from Beat This! and CUE-DETR; see tools/automix/phrases.py. */
internal class PhraseModel(json: JSONObject) {
    private class Net(json: JSONObject) {
        private val size = json.getJSONArray("b1").length()
        private val w1 = json.getJSONArray("w1").floats(); private val b1 = json.getJSONArray("b1").floats()
        private val w2 = json.getJSONArray("w2").floats(); private val b2 = json.getDouble("b2")

        operator fun invoke(x: DoubleArray): Double {
            var result = b2
            for (h in 0 until size) { var sum = b1[h].toDouble(); for (i in x.indices) sum += w1[h * x.size + i] * x[i]; if (sum > 0) result += w2[h] * sum }
            return result
        }
    }
    private val bars = Net(json.getJSONObject("bars")); private val scale = json.getJSONObject("bars").getDouble("scale")
    private val news = Net(json.getJSONObject("news"))
    private val mean = json.getJSONObject("news").getJSONArray("mean").floats(); private val spread = json.getJSONObject("news").getJSONArray("spread").floats()

    /** Which of the eight half beats of a bar is its first one: a chance for each. The first four stand on [beats], the others on [between]. */
    fun first(beats: Beats, between: Beats): DoubleArray {
        val scores = DoubleArray(8)
        for ((grid, looks) in listOf(beats.looks, between.looks).withIndex()) {
            val counts = IntArray(4)
            for (i in looks.indices) {
                // The beat itself, two before it and four after it.
                val x = DoubleArray(7 * LOOKS) { looks[(i - 2 + it / LOOKS).coerceIn(looks.indices)][it % LOOKS] }
                scores[grid * 4 + i % 4] += bars(x); counts[i % 4]++
            }
            for (k in 0..3) scores[grid * 4 + k] = scores[grid * 4 + k] / counts[k] * scale
        }
        val top = scores.max(); val parts = scores.map { kotlin.math.exp(it - top) }
        return DoubleArray(8) { parts[it] / parts.sum() }
    }

    fun plain(looks: Array<DoubleArray>, from: Int): DoubleArray {
        val x = changes(looks, from)
        return DoubleArray(x.size) { bar -> if (bar == 0) 0.0 else news(DoubleArray(x[bar].size) { (x[bar][it] - mean[it]) / spread[it] }) }
    }

    /** How new every bar sounds, when the bars begin at beat number [from]. */
    fun news(looks: Array<DoubleArray>, from: Int): DoubleArray {
        val plain = plain(looks, from)
        // Music goes in eights: a place is as good as the ones eight bars before and after it.
        return DoubleArray(plain.size) { bar ->
            val same = plain.indices.filter { it > 0 && it % 8 == bar % 8 }
            plain[bar] + if (same.isEmpty()) 0.0 else same.sumOf { plain[it] } / same.size
        }
    }
}

/** Finds the first beat of the bars by [model] and says how new each bar is. Null when there is too little music. */
internal fun PhraseModel.hear(ear: Ear, tempo: Tempo, begins: Double): Pair<Tempo, Phrases>? {
    val beats = ear.beats(tempo, begins) ?: return null
    val between = ear.beats(Tempo(tempo.period, tempo.bar + tempo.period / 2), begins) ?: return null
    val chances = first(beats, between)
    val best = chances.indices.maxByOrNull { chances[it] }!!
    val grid = if (best < 4) beats else between
    val first = grid.first + best % 4 * tempo.period
    val groove = grooveOf(ear.bands.map { it.copyOf(ear.count) }, (first - begins) / 5, tempo.period / 5, 5.0)
    return Tempo(tempo.period, first, tempo.strength, groove) to Phrases(first, chances[best], news(grid.looks, best % 4), chances.slice(if (best < 4) 0..3 else 4..7).sum())
}

/** The same when the beats are known already. @param sure how certain the first beat of the bars of [tempo] is; when it is not, [this] is asked about it. */
internal fun PhraseModel.hear(ear: Ear, tempo: Tempo, begins: Double, sure: Double): Pair<Tempo, Phrases>? {
    val beats = ear.beats(tempo, begins) ?: return null
    val given = Math.floorMod(round((tempo.bar - beats.first) / tempo.period).toInt(), 4)
    val best = if (sure >= .45) given else {
        val chances = first(beats, ear.beats(Tempo(tempo.period, tempo.bar + tempo.period / 2), begins) ?: return null)
        (0..3).maxByOrNull { chances[it] / (0..3).sumOf { k -> chances[k] } + if (it == given) sure else 0.0 }!!
    }
    val first = beats.first + best * tempo.period
    val groove = grooveOf(ear.bands.map { it.copyOf(ear.count) }, (first - begins) / 5, tempo.period / 5, 5.0)
    return Tempo(tempo.period, first, tempo.strength, groove) to Phrases(first, sure, news(beats.looks, best), .95)
}

/** What is different at the beginning of every bar: 1, 4 and 8 bars after it against those before it. The same as in phrases.py. */
internal fun changes(looks: Array<DoubleArray>, from: Int): Array<DoubleArray> {
    val count = (looks.size - from) / 4
    val bars = Array(count) { bar -> DoubleArray(8) { k ->
        val at = from + bar * 4
        if (k < 6) (0..3).sumOf { looks[at + it][k] } / 4 else looks[at][k + 3]
    } }
    fun mean(k: Int, a: Int, b: Int): Double { var sum = 0.0; val low = a.coerceIn(0, count); val high = b.coerceIn(0, count); for (i in low until high) sum += bars[i][k]; return if (high > low) sum / (high - low) else 0.0 }
    return Array(count) { i ->
        val x = DoubleArray(35); var at = 0
        for (w in intArrayOf(1, 4, 8)) for (k in 0..5) x[at++] = if (i > 0) mean(k, i, i + w) - mean(k, i - w, i) else 0.0
        for (k in 0..5) x[at++] = if (i > 4) mean(k, i - 1, i) - mean(k, i - 5, i - 1) else 0.0
        for (k in 0..5) x[at++] = kotlin.math.abs(x[6 + k])
        x[at++] = bars[i][6]; x[at++] = bars[i][7]
        for (k in 0..2) x[at++] = mean(k, i, i + 4)
        x
    }
}

/** How alike two styles are, from -1 to 1. */
internal fun alike(a: FloatArray, b: FloatArray) = a.indices.sumOf { (a[it] * b[it]).toDouble() }
