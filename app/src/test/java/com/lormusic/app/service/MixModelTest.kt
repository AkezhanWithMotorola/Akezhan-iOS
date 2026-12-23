package com.lormusic.app.service

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.util.Random
import kotlin.math.abs
import kotlin.math.exp

class MixModelTest {
    private val json = JSONObject(File("src/main/assets/${MixModel.FILE}").readText())
    private val model = MixModel(json)

    @Test fun `the app computes what was trained`() {
        val checks = json.getJSONArray("check")
        for (i in 0 until checks.length()) {
            val check = checks.getJSONObject(i); val x = check.getJSONArray("x")
            val opinion = model.judge(x.getDouble(0), x.getDouble(1), x.getDouble(2), x.getDouble(3))
            assertEquals(check.getDouble("fits"), opinion.fits, .002)
            for (j in 0..3) assertEquals(check.getJSONArray("length").getDouble(j), opinion.lengths[j], .002)
        }
    }

    /** Drums with every fourth hit deeper, some noise, and [quiet] milliseconds of silence before them. */
    private fun drums(bpm: Double, quiet: Double, seconds: Int, seed: Long = 1): List<FloatArray> {
        val random = Random(seed); val period = 60_000 / bpm; val size = seconds * 200
        fun hit(i: Int, every: Double): Double { val t = i * 5 - quiet; return if (t < 0) 0.0 else exp(-(t % every) / 60) }
        val bass = FloatArray(size) { (.004 + .3 * hit(it, period * 4) + .1 * hit(it, period) + random.nextDouble() * .01).toFloat() }
        val whole = FloatArray(size) { (.02 + .25 * hit(it, period) + .08 * hit(it, period / 2) + random.nextDouble() * .03).toFloat() }
        return listOf(whole, bass, FloatArray(size) { (.003 + .05 * hit(it, period / 2) + random.nextDouble() * .005).toFloat() })
    }

    @Test fun `the tempo is heard closely enough to match beats`() {
        for ((i, bpm) in listOf(84.0, 100.0, 123.7, 128.0, 140.3).withIndex()) {
            val tempo = findTempo(drums(bpm, 730.0, 40, i.toLong()), 5.0, 100_000.0)
            assertNotNull("$bpm", tempo); tempo!!
            assertEquals(bpm, tempo.bpm, bpm * .002)
            val away = (tempo.bar - 100_730.0) / (tempo.period * 4)
            assertTrue("$bpm bar $away", abs(away - Math.round(away)) * tempo.period * 4 < 15)
        }
    }

    @Test fun `noise has no tempo`() {
        for (seed in 0L..9L) { val r = Random(seed); val x = FloatArray(8000) { (.05 + .05 * r.nextGaussian()).toFloat().coerceAtLeast(0f) }; assertNull(findTempo(listOf(x, x, x), 5.0, 0.0)) }
        assertNull(findTempo(List(3) { FloatArray(8000) }, 5.0, 0.0))
    }

    private fun edge(bpm: Double, bar: Double, from: Long, until: Long) = TrackEdge(.1, .09, null, EdgeSound(Tempo(60_000 / bpm, bar), from, until))

    @Test fun `beats of both tracks fall together`() {
        val out = edge(124.0, 180_000.0, 160_000, 204_000); val next = edge(128.0, 900.0, 200, 30_000)
        val plan = planMix(210_000, 200_000, out to next, model)
        assertTrue(plan.matched)
        assertEquals(124.0 / 128, plan.speed.toDouble(), 1e-4)
        assertTrue(plan.start + plan.overlap <= 204_001)
        fun onBar(at: Long, tempo: Tempo) = (at - tempo.bar) / (tempo.period * 4)
        assertEquals(0.0, onBar(plan.start, out.sound!!.tempo!!).let { it - Math.round(it) }, .001)
        assertEquals(0.0, onBar(plan.cue, next.sound!!.tempo!!).let { it - Math.round(it) }, .001)
        val beats = plan.overlap / out.sound!!.tempo!!.period
        assertTrue("$beats", listOf(16, 32, 64).any { abs(beats - it) < .01 })
        assertEquals(0.0, mixDrift(plan.cue + (1000 * plan.speed).toLong(), plan.start + 1000, plan.start, plan), 1.0)
        assertEquals(50.0, mixDrift(plan.cue - 50, plan.start, plan.start, plan), .01)
    }

    @Test fun `far tempos and unknown tracks only fade`() {
        val out = edge(124.0, 180_000.0, 160_000, 204_000)
        val far = planMix(210_000, 200_000, out to edge(95.0, 900.0, 640, 30_000), model)
        assertFalse(far.matched); assertEquals(1f, far.speed); assertEquals(640L, far.cue)
        val unknown = planMix(210_000, 200_000, null, model)
        assertFalse(unknown.matched); assertEquals(0L, unknown.cue); assertEquals(210_000L - 180, unknown.start + unknown.overlap)
        assertFalse(planMix(210_000, 200_000, out to out, null).matched)
    }

    @Test fun `half tempo goes with double`() {
        val plan = planMix(210_000, 200_000, edge(140.0, 180_000.0, 160_000, 209_000) to edge(71.0, 900.0, 200, 30_000), model)
        assertTrue(plan.matched); assertEquals(70.0 / 71, plan.speed.toDouble(), 1e-4)
    }

    @Test fun `keys which clash sound together only briefly`() {
        val out = edge(128.0, 180_000.0, 140_000, 209_000); val next = edge(128.0, 900.0, 200, 30_000)
        val long = planMix(210_000, 200_000, out to next, model); val short = planMix(210_000, 200_000, out to next, model, clash = true)
        assertTrue("${long.overlap}", long.overlap >= 15_000); assertEquals(7500.0, short.overlap.toDouble(), 2.0)
    }

    @Test fun `faders end where the next track plays alone`() {
        assertEquals(setOf("blend", "takeover"), model.styles.map { it.name }.toSet())
        for (style in model.styles) {
            style.at(0.0).let { assertEquals(1.0, it.out, 0.0); assertEquals(1.0, it.outBass, 0.0); assertEquals(0.0, it.into, 0.0) }
            style.at(1.0).let { assertEquals(0.0, it.out, 0.0); assertEquals(1.0, it.into, 0.0); assertEquals(1.0, it.inBass, 0.0) }
            // Two basses together are mud.
            for (i in 0..1000) style.at(i / 1000.0).let { assertTrue("${style.name} $i", it.out * it.outBass + it.into * it.inBass < 1.35) }
        }
    }

    @Test fun `new parts of both tracks meet`() {
        val bar = 60_000 / 125.0 * 4
        fun part(first: Double, count: Int, vararg clear: Int) = Phrases(first, .9, DoubleArray(count) { if (it in clear) 1.5 else 0.0 })
        fun sound(first: Double, from: Long, until: Long, phrases: Phrases?) = EdgeSound(Tempo(60_000 / 125.0, first), from, until, phrases)
        val out = TrackEdge(.1, .09, null, sound(150_000.0, 150_000, 209_000, part(150_000.0, 30, 19)))
        for (loud in listOf(.09, .01)) {
            val quietly = TrackEdge(.1, loud, null, sound(300.0, 200, 60_000, part(300.0, 30, 12)))
            val plan = planMix(210_000, 200_000, out to quietly, model); val plain = planMix(210_000, 200_000, edge(125.0, 150_000.0, 150_000, 209_000) to edge(125.0, 300.0, 200, 60_000), model)
            assertTrue(plan.matched); assertEquals("a little earlier, where a part begins", 150_000 + 19 * bar, plan.start.toDouble(), 1.0)
            assertTrue("${plain.start}", plain.start > plan.start && plain.start - plan.start <= 10_000)
            // The bass of the next one comes with its new part, unless too much of the song would be lost.
            val at = (plan.cue + plan.style!!.swap * plan.overlap - 300) / bar
            if (plan.style!!.swap > 0) assertEquals(12.0, at, .5) else assertEquals(0.0, at, .5)
        }
    }

    @Test fun `silence has neither beats nor phrases`() {
        val silence = Ear(8000, 30, true); repeat(8000 * 30) { silence.hear(0.0) }
        val edge = edgeOf(silence, 0.0, false, model)!!
        assertNull(edge.sound!!.tempo); assertNull(edge.sound!!.phrases)
    }

    @Test fun `hears drums in bars`() {
        val rate = 11025; val ear = Ear(rate, 40, true); val random = Random(3); val beat = rate * 60 / 120
        // Two seconds of silence, then a kick on every beat, a clap on the second and the fourth, and a new chord with every bar.
        for (i in 0 until rate * 40) {
            val t = i - rate * 2
            if (t < 0) { ear.hear(0.0); continue }
            val n = t / beat; val inside = (t % beat).toDouble() / rate; val between = ((t + beat / 2) % beat).toDouble() / rate; val chord = listOf(220.0, 174.6, 261.6, 196.0)[n / 4 % 4]
            ear.hear(.5 * exp(-inside * 25) * kotlin.math.sin(2 * Math.PI * 55 * inside) + (if (n % 2 == 1) .2 * exp(-inside * 30) * random.nextGaussian() else 0.0) +
                .06 * exp(-between * 80) * random.nextGaussian() + .05 * (kotlin.math.sin(2 * Math.PI * chord * t / rate) + kotlin.math.sin(2 * Math.PI * chord * 1.5 * t / rate)))
        }
        val sound = edgeOf(ear, 10_000.0, false, model)!!.sound!!
        assertEquals(120.0, sound.tempo!!.bpm, .2); assertEquals(sound.phrases!!.first, sound.tempo!!.bar, 0.0)
        val away = (sound.tempo!!.bar - 12_000) / 2000; assertEquals("sure ${sound.phrases!!.sure}", 0.0, away - Math.round(away), .02)
    }

    @Test fun `grooves are turned to fall together`() {
        // Kick on the first and the third beat, snare on the second and the fourth, hats between them.
        val now = DoubleArray(48).apply { this[0] = .7; this[8] = .5; this[4] = .6; this[12] = .6; this[16] = .8; this[24] = .5; this[36] = .5; this[44] = .5; for (i in 34..46 step 4) this[i] = .3 }
        assertEquals(48, findTempo(drums(100.0, 0.0, 40), 5.0, 0.0)!!.groove!!.size)
        for (turn in listOf(0, 4, 6, 10)) {
            val shifted = DoubleArray(48) { now[it / 16 * 16 + (it % 16 - turn + 16) % 16] }
            assertEquals(turn, turnOf(now, shifted))
        }
        assertEquals(0, turnOf(null, now))
    }

    @Test fun `a loose beat only fades`() {
        val loose = TrackEdge(.1, .09, null, EdgeSound(Tempo(480.0, 900.0, 2.0), 200, 30_000))
        assertFalse(planMix(210_000, 200_000, edge(124.0, 180_000.0, 160_000, 204_000) to loose, model).matched)
    }
}
