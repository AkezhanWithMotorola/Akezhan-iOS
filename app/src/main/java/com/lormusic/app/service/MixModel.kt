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

/** Where the music of one end of a track lies. Times are in milliseconds of the track. */
internal data class EdgeSound(val tempo: Tempo?, val from: Long, val until: Long)

/** @property bar the time of a strong beat; the others stand every [period] from it. */
internal data class Tempo(val period: Double, val bar: Double) { val bpm get() = 60_000 / period }

/** Finds the pulse of [energy] (one loudness for every [hop] milliseconds), or null when there is no steady one. */
internal fun findTempo(energy: FloatArray, bass: FloatArray, hop: Double, begins: Double): Tempo? {
    val size = energy.size
    if (size * hop < 8000) return null
    fun onsets(x: FloatArray): DoubleArray {
        val loud = DoubleArray(size) { ln(1 + 300.0 * x[it]) }
        // A hit is louder than the twenty milliseconds before it.
        val back = (20 / hop).toInt().coerceAtLeast(1)
        return DoubleArray(size) { if (it < back) 0.0 else (loud[it] - loud[it - back]).coerceAtLeast(0.0) }
    }
    val hits = onsets(energy)
    val mean = hits.average()
    if (mean < 1e-3) return null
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
    fun on(x: DoubleArray, first: Double, every: Double): Double {
        var sum = 0.0; var n = 0; var at = first
        while (at < size - 1) { val i = at.toInt(); sum += maxOf(x[i], x[i + 1], if (i > 0) x[i - 1] else 0.0); n++; at += every }
        return if (n == 0) 0.0 else sum / n
    }
    val offsets = DoubleArray(period.toInt()) { on(hits, it.toDouble(), period) }
    val offset = offsets.indices.maxByOrNull { offsets[it] }!!.toDouble()
    // In noise every offset is about as good as the best one; a real pulse stands far above the others.
    if (offsets.max() < 1.7 * offsets.average()) return null
    val low = onsets(bass)
    val bar = (0..3).maxByOrNull { on(low, offset + it * period, period * 4) }!!
    return Tempo(period * hop, begins + (offset + bar * period) * hop)
}

/**
 * What will happen at the end of a track.
 * @property start where the next track comes in, a place of the ending one. @property cue where the next one begins to play.
 * @property speed of the next track while both sound. @property matched whether their beats fall together.
 */
internal data class MixPlan(val start: Long, val cue: Long, val overlap: Long, val speed: Float, val matched: Boolean)

internal fun planMix(duration: Long, nextDuration: Long, ends: Pair<TrackEdge?, TrackEdge?>?, model: MixModel?): MixPlan {
    val out = ends?.first?.sound
    val next = ends?.second?.sound
    // The silence at the end of a file and at the beginning of the next one is not a part of the music.
    val end = minOf(out?.until ?: duration, duration - 180).coerceAtLeast(duration - 30_000)
    val fade = planOverlap(duration, ends)
    val simple = MixPlan((end - fade).coerceAtLeast(0), next?.from ?: 0, fade, 1f, false)
    val a = out?.tempo ?: return simple
    val b = next?.tempo ?: return simple
    if (model == null) return simple
    val ratio = MixModel.log2(b.bpm / a.bpm)
    val speed = 2.0.pow(round(ratio) - ratio)
    // Further than that a voice begins to sound wrong.
    if (abs(speed - 1) > .06) return simple
    val opinion = model.judge(a.bpm, b.bpm, duration / 1000.0, (if (nextDuration > 0) nextDuration else 210_000) / 1000.0)
    if (opinion.fits < .5) return simple
    // A set in a club takes its time; here people came for the songs, so half of it, in whole phrases.
    var beats = 2.0.pow(round(MixModel.log2(opinion.beats / 2))).coerceIn(8.0, 32.0)
    while (beats > 8 && beats * a.period > minOf(20_000L, duration / 6)) beats /= 2
    val overlap = beats * a.period
    val bars = kotlin.math.floor((end - overlap - a.bar) / (a.period * 4))
    val start = a.bar + bars * a.period * 4
    if (start < duration / 2) return simple
    val ahead = kotlin.math.ceil((next.from - b.bar - b.period * .2) / (b.period * 4))
    return MixPlan(round(start).toLong(), round(b.bar + ahead * b.period * 4).toLong().coerceAtLeast(0), round(overlap).toLong(), speed.toFloat(), true)
}

/** By how many milliseconds of its own the next track is behind the beat of the ending one; negative when it is ahead. */
internal fun mixDrift(nextPosition: Long, position: Long, start: Long, mix: MixPlan): Double =
    (position - start) * mix.speed.toDouble() - (nextPosition - mix.cue)
