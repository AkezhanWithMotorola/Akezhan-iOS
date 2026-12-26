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
        assertTrue("the song still plays", plan.start + plan.overlap <= 204_001 - 15_000); assertTrue("not too early", plan.start > 210_000 * .5)
        fun onBar(at: Long, tempo: Tempo) = (at - tempo.bar) / (tempo.period * 4)
        assertEquals(0.0, onBar(plan.start, out.sound!!.tempo!!).let { it - Math.round(it) }, .001)
        assertEquals(0.0, onBar(plan.cue, next.sound!!.tempo!!).let { it - Math.round(it) }, .001)
        val beats = plan.overlap / out.sound!!.tempo!!.period
        assertTrue("$beats", listOf(16, 32, 64).any { abs(beats - it) < .01 })
        assertEquals(0.0, mixDrift(plan.cue + (1000 * plan.speed).toLong(), plan.start + 1000, plan.start, plan), 1.0)
        assertEquals(50.0, mixDrift(plan.cue - 50, plan.start, plan.start, plan), .01)
    }

    @Test fun `far tempos and unknown tracks meet at a drop`() {
        val out = edge(124.0, 180_000.0, 160_000, 204_000); val bar = 60_000 / 124.0 * 4
        val far = planMix(210_000, 200_000, out to edge(95.0, 900.0, 640, 30_000), model)
        assertFalse(far.matched); assertEquals("drop", far.style!!.name); assertEquals(1f, far.speed); assertEquals(900L, far.cue)
        val at = (far.start + far.enter - 180_000) / bar; assertEquals("on the first beat", 0.0, at - Math.round(at), .01)
        assertTrue(far.start + far.enter <= 204_000 - 15_000)
        val unknown = planMix(210_000, 200_000, null, model)
        assertEquals("drop", unknown.style!!.name); assertEquals(0L, unknown.cue); assertTrue(unknown.start + unknown.enter <= 210_000 - 15_000)
        planMix(210_000, 200_000, out to out, null).let { assertNull(it.style); assertFalse(it.matched) }
    }

    @Test fun `the listener moved the slider past the place`() {
        val out = edge(124.0, 150_000.0, 140_000, 209_000); val next = edge(128.0, 900.0, 200, 30_000)
        val late = planMix(210_000, 200_000, out to next, model, after = 185_000)
        assertNotNull(late.style); assertTrue("${late.start}", late.start >= 185_000 && late.start + late.overlap <= 210_000)
        val last = planMix(210_000, 200_000, out to next, model, after = 206_000)
        assertNull(last.style); assertTrue(last.start + last.overlap <= 209_001)
    }

    @Test fun `a song is left while it plays at full strength`() {
        // It fades out during its last forty seconds.
        val loud = FloatArray(440) { if (it < 280) .1f else .1f * (440 - it) / 160 }
        val fading = TrackEdge(.1, .01, null, EdgeSound(Tempo(500.0, 150_000.0), 100_000, 209_000, strong = 170_000, loud = loud, begins = 100_000.0, level = .1))
        val next = edge(121.0, 900.0, 200, 30_000)
        for (n in listOf(next, edge(95.0, 900.0, 200, 30_000))) { val plan = planMix(210_000, 200_000, fading to n, model); assertTrue(plan.start + (if (plan.matched) plan.overlap else plan.enter) <= 170_050) }
    }

    @Test fun `beats which may be half a beat off are not laid over each other`() {
        fun half(onBeat: Double) = TrackEdge(.1, .09, null, EdgeSound(Tempo(500.0, 150_000.0), 100_000, 209_000, Phrases(150_000.0, .4, DoubleArray(20), onBeat)))
        assertTrue(planMix(210_000, 200_000, half(.95) to edge(120.0, 900.0, 200, 30_000), model).matched)
        assertFalse(planMix(210_000, 200_000, half(.5) to edge(120.0, 900.0, 200, 30_000), model).matched)
    }

    @Test fun `half tempo goes with double`() {
        val plan = planMix(210_000, 200_000, edge(140.0, 180_000.0, 160_000, 209_000) to edge(71.0, 900.0, 200, 30_000), model)
        assertTrue(plan.matched); assertEquals(70.0 / 71, plan.speed.toDouble(), 1e-4)
    }

    @Test fun `keys which clash are not heard together`() {
        val out = edge(128.0, 180_000.0, 140_000, 209_000); val next = edge(128.0, 900.0, 200, 30_000)
        assertTrue(planMix(210_000, 200_000, out to next, model).matched)
        assertEquals("drop", planMix(210_000, 200_000, out to next, model, clash = true).style!!.name)
    }

    @Test fun `ten seconds before the end there is still a mix`() {
        // The slider was moved to 2:06 of 2:17.
        val out = edge(154.0, 100_000.0, 30_000, 136_800)
        val near = planMix(137_000, 240_000, out to edge(150.0, 900.0, 200, 30_000), model, after = 129_500)
        assertEquals("takeover", near.style!!.name); assertTrue("${near.start}", near.start >= 129_500 && near.start + near.overlap <= 137_000)
        val far = planMix(137_000, 240_000, out to edge(120.0, 900.0, 200, 30_000), model, after = 129_500)
        assertEquals("drop", far.style!!.name); assertTrue("${far.start}", far.start >= 129_500 && far.start + far.overlap <= 137_000)
        assertEquals("drop", planMix(137_000, 240_000, null, model, after = 129_500).style!!.name)
    }

    @Test fun `a quiet beginning is left out`() {
        // Sixteen seconds of a soft introduction, then the drums and the bass.
        val loud = FloatArray(240) { if (it < 64) .02f else .1f }
        val next = TrackEdge(.1, .02, null, EdgeSound(Tempo(500.0, 0.0), 0, 60_000, loud = loud, level = .1))
        val plan = planMix(210_000, 200_000, edge(120.0, 180_000.0, 140_000, 209_000) to next, model)
        assertEquals("takeover", plan.style!!.name); assertTrue("${plan.cue}", plan.cue in 16_000..24_000)
    }

    @Test fun `knobs end where the next track plays alone`() {
        assertEquals(setOf("blend", "takeover", "drop"), model.styles.map { it.name }.toSet())
        for (style in model.styles) {
            style.at(0.0).let { (out, next) -> assertEquals(1.0, out.level, 1e-9); assertEquals(1.0, out.bass, 1e-9); assertEquals(0.0, out.sweep, 1e-9); assertEquals(0.0, out.echo, 1e-9); assertEquals(0.0, next.level, 1e-9) }
            style.at(1.0).let { (out, next) -> assertEquals(0.0, out.level, 0.0); assertEquals(1.0, next.level, 0.0); assertEquals(1.0, next.bass, 0.0); assertEquals(0.0, next.sweep, 1e-9) }
            // Two basses together are mud.
            for (i in 0..1000) style.at(i / 1000.0).let { (out, next) -> assertTrue("${style.name} $i", out.level * out.bass + next.level * next.bass < 1.35) }
        }
        // Whoever plays, there is never a hole: at least one of the tracks is loud.
        for (style in model.styles) for (i in 0..1000) style.at(i / 1000.0).let { (out, next) -> assertTrue("${style.name} $i", maxOf(out.level, next.level) > .6) }
    }

    @Test fun `new parts of both tracks meet`() {
        val bar = 60_000 / 125.0 * 4
        fun part(first: Double, count: Int, vararg clear: Int) = Phrases(first, .9, DoubleArray(count) { if (it in clear) 1.5 else 0.0 })
        fun sound(first: Double, from: Long, until: Long, phrases: Phrases?, loud: FloatArray? = null) = EdgeSound(Tempo(60_000 / 125.0, first), from, until, phrases, loud = loud, level = .1)
        val out = TrackEdge(.1, .09, null, sound(130_000.0, 130_000, 209_000, part(130_000.0, 40, 19)))
        // The next one opens after a quiet beginning.
        val quietly = TrackEdge(.1, .01, null, sound(300.0, 200, 60_000, part(300.0, 30, 12), FloatArray(240) { if (it * 250 < 300 + 12 * bar) .03f else .1f }))
        val plan = planMix(210_000, 200_000, out to quietly, model)
        assertEquals("takeover", plan.style!!.name); assertEquals("where a part begins", 130_000 + 19 * bar, plan.start.toDouble(), 1.0)
        assertEquals("it takes over with its new part", 12.0, (plan.cue - 300) / bar, .05)
        // One which stays quiet for long is brought in slowly.
        val long = TrackEdge(.1, .01, null, sound(300.0, 200, 60_000, part(300.0, 30, 12), FloatArray(240) { if (it * 250 < 45_000) .03f else .1f }))
        assertEquals("blend", planMix(210_000, 200_000, out to long, model).style!!.name)
        // Another one is loud at once and takes over.
        assertEquals("takeover", planMix(210_000, 200_000, out to TrackEdge(.1, .09, null, sound(300.0, 200, 60_000, part(300.0, 30))), model).style!!.name)
    }

    @Test fun `hears where a song dies away`() {
        val rate = 8000; val ear = Ear(rate, 110, true); val beat = rate / 2
        for (i in 0 until rate * 110) { val t = i.toDouble() / rate; val fade = if (t < 70) 1.0 else maxOf(0.0, 1 - (t - 70) / 35); val inside = (i % beat).toDouble() / rate
            ear.hear(fade * (.4 * exp(-inside * 20) * kotlin.math.sin(2 * Math.PI * 60 * inside) + .05 * kotlin.math.sin(2 * Math.PI * 440 * t))) }
        val sound = edgeOf(ear, 100_000.0, true, model)!!.sound!!
        assertTrue("${sound.strong}", sound.strong in 170_000..184_000); assertTrue("${sound.until}", sound.until > 195_000); assertEquals(120.0, sound.tempo!!.bpm, .3)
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

    @Test fun `a loose beat is not matched`() {
        val loose = TrackEdge(.1, .09, null, EdgeSound(Tempo(480.0, 900.0, 1.8), 200, 30_000))
        assertFalse(planMix(210_000, 200_000, edge(124.0, 180_000.0, 160_000, 204_000) to loose, model).matched)
    }
}
