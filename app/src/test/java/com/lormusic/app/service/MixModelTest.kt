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
    private fun drums(bpm: Double, quiet: Double, seconds: Int, seed: Long = 1): Pair<FloatArray, FloatArray> {
        val random = Random(seed); val period = 60_000 / bpm; val size = seconds * 200
        fun hit(i: Int, every: Double): Double { val t = i * 5 - quiet; return if (t < 0) 0.0 else exp(-(t % every) / 60) }
        val bass = FloatArray(size) { (.004 + .3 * hit(it, period * 4) + .1 * hit(it, period) + random.nextDouble() * .01).toFloat() }
        return FloatArray(size) { (.02 + .25 * hit(it, period) + .08 * hit(it, period / 2) + random.nextDouble() * .03).toFloat() } to bass
    }

    @Test fun `the tempo is heard closely enough to match beats`() {
        for ((i, bpm) in listOf(84.0, 100.0, 123.7, 128.0, 140.3).withIndex()) {
            val (energy, bass) = drums(bpm, 730.0, 40, i.toLong())
            val tempo = findTempo(energy, bass, 5.0, 100_000.0)
            assertNotNull("$bpm", tempo); tempo!!
            assertEquals(bpm, tempo.bpm, bpm * .002)
            val away = (tempo.bar - 100_730.0) / (tempo.period * 4)
            assertTrue("$bpm bar $away", abs(away - Math.round(away)) * tempo.period * 4 < 15)
        }
    }

    @Test fun `noise has no tempo`() {
        for (seed in 0L..9L) { val r = Random(seed); val x = FloatArray(8000) { (.05 + .05 * r.nextGaussian()).toFloat().coerceAtLeast(0f) }; assertNull(findTempo(x, x, 5.0, 0.0)) }
        assertNull(findTempo(FloatArray(8000), FloatArray(8000), 5.0, 0.0))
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
        assertTrue("$beats", listOf(8, 16, 32).any { abs(beats - it) < .01 })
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
}
