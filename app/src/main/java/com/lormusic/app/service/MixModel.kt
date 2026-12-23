package com.lormusic.app.service

import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.round

/**
 * mixingbyakezhan: a small network which learned from 25 thousand transitions of real DJ sets. It runs on the phone.
 * How it is trained: tools/automix in the repository.
 */
internal class MixModel(json: JSONObject) {
    private class Layer(val weights: Array<DoubleArray>, val bias: DoubleArray) {
        operator fun invoke(x: DoubleArray) = DoubleArray(bias.size) { i -> var sum = bias[i]; for (j in x.indices) sum += weights[i][j] * x[j]; sum }
    }
    private val layers = json.getJSONArray("layers").let { all -> List(all.length()) { i ->
        val layer = all.getJSONObject(i)
        Layer(layer.getJSONArray("w").let { w -> Array(w.length()) { w.getJSONArray(it).numbers() } }, layer.getJSONArray("b").numbers())
    } }
    private val lengths = json.getJSONArray("lengths").numbers()
    val key = KeyModel(json.getJSONObject("key"))
    val phrases = PhraseModel(json.getJSONObject("phrases"))
    val style = StyleModel(json.getJSONObject("style"))
    val styles = json.getJSONArray("styles").let { all -> List(all.length()) { MixStyle(all.getJSONObject(it)) } }

    /** @property fits how much the pair looks like neighbours in a DJ set, 0 to 1. @property beats how long a DJ would overlap them. */
    class Opinion(val fits: Double, val lengths: DoubleArray, val beats: Double)

    /** Tempos in beats per minute, lengths in seconds. */
    fun judge(tempo: Double, nextTempo: Double, length: Double, nextLength: Double): Opinion {
        var h = inputs(tempo, nextTempo, length, nextLength)
        for (i in 0..2) h = layers[i](h).also { for (j in it.indices) it[j] = it[j].coerceAtLeast(0.0) }
        val raw = layers[4](h)
        val top = raw.max()
        val parts = raw.map { exp(it - top) }
        val shares = DoubleArray(raw.size) { parts[it] / parts.sum() }
        return Opinion(1 / (1 + exp(-layers[3](h)[0])), shares, exp(shares.indices.sumOf { shares[it] * ln(lengths[it]) }))
    }

    private fun inputs(a: Double, b: Double, length: Double, next: Double): DoubleArray {
        val ratio = log2(b / a)
        val off = ratio - round(ratio)
        return doubleArrayOf((log2(a) - 6.9) * 3, (log2(b) - 6.9) * 3, (abs(off) * 30).coerceIn(0.0, 6.0), (off * 30).coerceIn(-6.0, 6.0),
            abs(round(ratio)), log2(length.coerceIn(30.0, 1200.0) / 240), log2(next.coerceIn(30.0, 1200.0) / 240))
    }

    companion object {
        const val FILE = "automix/mixingbyakezhan.json"
        private fun JSONArray.numbers() = DoubleArray(length()) { getDouble(it) }
        fun log2(x: Double) = ln(x) / ln(2.0)
    }
}

/** How a DJ moved the faders during a transition: points of time and position, both 0 to 1. */
internal class MixStyle(json: JSONObject) {
    private class Curve(points: JSONArray) {
        private val at = List(points.length()) { points.getJSONArray(it).let { p -> p.getDouble(0) to p.getDouble(1) } }
        operator fun invoke(time: Double): Double {
            val next = at.indexOfFirst { it.first > time }
            if (next < 0) return at.last().second
            if (next == 0) return at.first().second
            val (a, b) = at[next - 1] to at[next]
            return b.second + (a.second - b.second) * (b.first - time) / (b.first - a.first)
        }
    }
    val name: String = json.getString("name")
    private val curves = listOf("out", "outBass", "in", "inBass").map { Curve(json.getJSONArray(it)) }

    /** @property out volume of the ending track. @property outBass how much of its bass is left. The same for the next one. */
    class Faders(val out: Double, val outBass: Double, val into: Double, val inBass: Double)

    /** When the next track gets its bass. */
    val swap = (0..100).firstOrNull { curves[3](it / 100.0) >= .5 }?.div(100.0) ?: 0.0

    fun at(time: Double) = Faders(curves[0](time), curves[1](time), curves[2](time), curves[3](time))
}

/** Where the music of one end of a track lies. Times are in milliseconds of the track. */
internal data class EdgeSound(val tempo: Tempo?, val from: Long, val until: Long, val phrases: Phrases? = null)

/**
 * @property bar the time of a strong beat; the others stand every [period] from it.
 * @property strength how far the beats stand above what is between them. People who play together drift; a machine does not.
 * @property groove how strong the hits are at the sixteen steps of a bar: of the whole, the bass and the treble.
 */
internal class Tempo(val period: Double, val bar: Double, val strength: Double = 9.0, val groove: DoubleArray? = null) { val bpm get() = 60_000 / period }

/** How much louder than twenty milliseconds before it every moment of [x] is. */
internal fun onsetsOf(x: FloatArray, hop: Double): DoubleArray {
    val loud = DoubleArray(x.size) { ln(1 + 300.0 * x[it]) }
    val back = (20 / hop).toInt().coerceAtLeast(1)
    return DoubleArray(x.size) { if (it < back) 0.0 else (loud[it] - loud[it - back]).coerceAtLeast(0.0) }
}

/** Finds the pulse in [bands] (loudness of the whole, the bass and the treble for every [hop] milliseconds), or null when there is no steady one. */
internal fun findTempo(bands: List<FloatArray>, hop: Double, begins: Double): Tempo? {
    val size = bands[0].size
    if (size * hop < 8000) return null
    fun onsets(x: FloatArray) = onsetsOf(x, hop)
    // Hats are heard in the treble even when a wall of sound hides them in the whole.
    val hits = DoubleArray(size)
    for (band in bands) { val part = onsets(band); val mean = part.average(); if (mean > 1e-3) for (i in 0 until size) hits[i] += part[i] / mean }
    val mean = hits.average()
    if (mean < .5) return null
    val flat = DoubleArray(size) { hits[it] - mean }
    var best = 0.0
    var lag = 0
    for (l in (300 / hop).toInt()..(1000 / hop).toInt()) {
        // Hits a beat, two and four beats apart; people hear a pulse of about two a second.
        var sum = 0.0
        for (k in intArrayOf(1, 2, 4)) { var s = 0.0; for (i in l * k until size) s += flat[i] * flat[i - l * k]; sum += s / (size - l * k) }
        val score = sum * exp(-.5 * (MixModel.log2(l * hop / 500) / .9).pow(2))
        if (score > best) { best = score; lag = l }
    }
    if (lag == 0) return null
    fun strength(period: Double): Double {
        var total = 0.0
        for (k in intArrayOf(1, 2)) {
            var re = 0.0; var im = 0.0
            val turn = 2 * Math.PI * k / period
            for (i in 0 until size) { re += flat[i] * kotlin.math.cos(turn * i); im += flat[i] * kotlin.math.sin(turn * i) }
            total += kotlin.math.sqrt(re * re + im * im)
        }
        return total
    }
    var period = lag.toDouble()
    for (step in doubleArrayOf(.005, .001, .0002)) period = (-6..6).map { period * (1 + it * step) }.maxByOrNull { strength(it) }!!
    fun on(x: DoubleArray, first: Double, every: Double) = strike(x, first, every)
    val offsets = DoubleArray(period.toInt()) { on(hits, it.toDouble(), period) }
    // In noise every offset is about as good as the best one; a real pulse stands far above the others.
    if (offsets.max() < 1.7 * offsets.average()) return null
    // Hats often stand between the beats, the kick stands on them.
    val low = onsets(bands[1])
    val kick = low.average().coerceAtLeast(1e-9)
    val offset = offsets.indices.maxByOrNull { offsets[it] + 2 * on(low, it.toDouble(), period) / kick }!!.toDouble()
    val bar = (0..3).maxByOrNull { on(low, offset + it * period, period * 4) }!!
    val first = offset + bar * period
    return Tempo(period * hop, begins + first * hop, offsets.max() / offsets.average(), grooveOf(bands, first, period, hop))
}

/** How strong the hits of [x] are at [first] and every [every] places after it. */
private fun strike(x: DoubleArray, first: Double, every: Double): Double {
    var sum = 0.0; var n = 0; var at = first
    while (at < x.size - 1) { val i = at.toInt(); sum += maxOf(x[i], x[i + 1], if (i > 0) x[i - 1] else 0.0); n++; at += every }
    return if (n == 0) 0.0 else sum / n
}

/** The hits at the sixteen steps of a bar which begins at [first]. */
internal fun grooveOf(bands: List<FloatArray>, first: Double, period: Double, hop: Double): DoubleArray {
    val groove = DoubleArray(48)
    for (band in 0..2) {
        val part = onsetsOf(bands[band], hop)
        val steps = DoubleArray(16) { strike(part, (first + it * period / 4) % (period * 4), period * 4) }
        val middle = steps.average(); val size = kotlin.math.sqrt(steps.sumOf { (it - middle) * (it - middle) }) + 1e-9
        for (i in 0..15) groove[band * 16 + i] = (steps[i] - middle) / size
    }
    return groove
}

/** By how many sixteenths [next] is to be turned so that its hits fall on those of [now]. Its own first beat is kept unless another one is clearly better. */
internal fun turnOf(now: DoubleArray?, next: DoubleArray?): Int {
    if (now == null || next == null) return 0
    fun agree(turn: Int) = (0..47).sumOf { now[it] * next[it / 16 * 16 + (it + turn) % 16] }
    val best = (0..14 step 2).maxByOrNull { agree(it) }!!
    return if (agree(best) > agree(0) + .25) best else 0
}

/**
 * What will happen at the end of a track.
 * @property start where the next track comes in, a place of the ending one. @property cue where the next one begins to play.
 * @property speed of the next track while both sound. @property style how the faders move when the beats of both fall together, null for a plain fade.
 */
internal data class MixPlan(val start: Long, val cue: Long, val overlap: Long, val speed: Float, val style: MixStyle?) { val matched get() = style != null }

/** @param clash whether the keys are known not to sound well together. */
internal fun planMix(duration: Long, nextDuration: Long, ends: Pair<TrackEdge?, TrackEdge?>?, model: MixModel?, clash: Boolean = false): MixPlan {
    val out = ends?.first?.sound
    val next = ends?.second?.sound
    // The silence at the end of a file and at the beginning of the next one is not a part of the music.
    val end = minOf(out?.until ?: duration, duration - 180).coerceAtLeast(duration - 30_000)
    val fade = planOverlap(duration, ends)
    val simple = MixPlan((end - fade).coerceAtLeast(0), next?.from ?: 0, fade, 1f, null)
    val a = out?.tempo ?: return simple
    val b = next?.tempo ?: return simple
    if (model == null) return simple
    val ratio = MixModel.log2(b.bpm / a.bpm)
    val speed = 2.0.pow(round(ratio) - ratio)
    // Further than that a voice begins to sound wrong.
    if (abs(speed - 1) > .06) return simple
    // A loose beat cannot be matched for long: it would fall apart within a few bars.
    if (minOf(a.strength, b.strength) < 2.5) return simple
    val opinion = model.judge(a.bpm, b.bpm, duration / 1000.0, (if (nextDuration > 0) nextDuration else 210_000) / 1000.0)
    if (opinion.fits < .5) return simple
    // Whole phrases: 4, 8 or 16 bars, like AutoMix on a phone.
    var beats = 2.0.pow(round(MixModel.log2(opinion.beats))).coerceIn(16.0, if (clash) 16.0 else 64.0)
    while (beats > 8 && beats * a.period > minOf(36_000L, duration / 5)) beats /= 2
    val overlap = beats * a.period
    // A track which begins at full strength takes over at once; a quiet beginning is brought in slowly.
    val strong = !clash && ends.second!!.run { edgeRms > rms * .7 }
    val style = model.styles.firstOrNull { it.name == if (strong) "takeover" else "blend" } ?: model.styles.first()
    val bar = a.period * 4
    val latest = a.bar + kotlin.math.floor((end - overlap - a.bar) / bar) * bar
    // Better a little earlier than in the middle of a phrase. More than a few bars of a song are not to be lost for that.
    val start = (0..minOf(8, (10_000 / bar).toInt())).map { latest - it * bar }.filter { it >= duration / 2 }
        .maxByOrNull { news(out.phrases, it, bar) - (latest - it) / bar * .06 } ?: return simple
    // At half or double tempo the bars differ in length, and there is nothing to compare. Bars which are surely known need no turning.
    val known = listOf(out, next).all { (it.phrases?.sure ?: 0.0) >= .7 }
    val first = b.bar + (if (round(ratio) == 0.0 && !known) turnOf(a.groove, b.groove) else 0) * b.period / 4
    val nextBar = b.period * 4
    val ahead = kotlin.math.ceil((next.from - first - b.period * .2) / nextBar)
    // The next track gets its bass where a new part of it begins.
    val swap = round(style.swap * overlap * speed / nextBar) * nextBar
    val cue = (0..8).map { first + (ahead + it) * nextBar }.maxByOrNull { news(next.phrases, it + swap, nextBar) + (if (swap > 0) .3 * news(next.phrases, it, nextBar) else 0.0) - (it - first - ahead * nextBar) / nextBar * .06 }!!
    return MixPlan(round(start).toLong(), round(cue).toLong().coerceAtLeast(0), round(overlap).toLong(), speed.toFloat(), style)
}

/** How new the music sounds at [time]; 0 when nothing is known. */
private fun news(phrases: Phrases?, time: Double, bar: Double): Double {
    val place = (time - (phrases ?: return 0.0).first) / bar
    // Where the count was turned by some beats, the phrases do not apply.
    if (abs(place - round(place)) > .1) return 0.0
    return phrases.news.getOrElse(round(place).toInt()) { 0.0 }
}

/** By how many milliseconds of its own the next track is behind the beat of the ending one; negative when it is ahead. */
internal fun mixDrift(nextPosition: Long, position: Long, start: Long, mix: MixPlan): Double =
    (position - start) * mix.speed.toDouble() - (nextPosition - mix.cue)
