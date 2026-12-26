package com.lormusic.app.service

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

class SoundModelTest {
    private val ears by lazy { SoundModel(File("src/main/assets/${SoundModel.FILE}").readBytes()) }

    /** The same as check() in tools/automix/ears.py. */
    private val tones = FloatArray(WIDE * 30) { t -> if (t % 11025 < 3000) (sin(t * .05 * (1 + t / 11025 % 4)) * .5).toFloat() else 0f }

    @Test fun `the app hears what was trained`() {
        val check = JSONObject(File("../tools/automix/check_ears.json").readText())
        val mel = melOf(tones); val rows = check.getJSONArray("mel")
        for (i in 0 until rows.length()) rows.getJSONArray(i).floats().forEachIndexed { k, v -> assertEquals("row $i bin $k", v, mel[(100 + i) * 128 + k], .01f) }
        val sounds = ears.hear(tones.copyOf(1499 * WIDE / 50))!!
        check.getJSONArray("beat").floats().forEachIndexed { i, v -> assertEquals("beat $i", v, sounds.beat[i], .15f) }
        check.getJSONArray("voice").floats().forEachIndexed { i, v -> assertEquals("voice $i", v, sounds.voice[i], .02f) }
        check.getJSONArray("style").floats().forEachIndexed { i, v -> assertEquals("style $i", v, sounds.style[i], .02f) }
        check.getJSONArray("mood").floats().forEachIndexed { i, v -> assertEquals("mood $i", v, sounds.mood[i], .02f) }
    }

    @Test fun `any rate becomes the one of the network`() {
        for (rate in listOf(16000, 22050, 32000, 44100, 48000, 96000)) {
            val narrow = Narrow(rate, WIDE)
            for (i in 0 until rate * 11 / 10) narrow.hear((sin(2 * PI * 1000 * i / rate) * .5).toFloat())
            assertEquals(WIDE, narrow.size)
            for (i in 500 until WIDE - 500) assertEquals("$rate at $i", sin(2 * PI * 1000 * i / WIDE) * .5, narrow.sound[i].toDouble(), .012)
        }
        // What is too high for the network does not come back as another tone.
        val high = Narrow(44100, WIDE); for (i in 0 until 48000) high.hear(sin(2 * PI * 15000 * i / 44100).toFloat())
        assertTrue((500 until WIDE - 500).all { abs(high.sound[it]) < .02 })
    }

    private fun drums(bpm: Double, first: Double, seconds: Int, drift: Double = 0.0): FloatArray {
        val sound = FloatArray(WIDE * seconds); val noise = java.util.Random(1); var t = first; var n = 0
        while (t < seconds * 1000) {
            val at = (t * WIDE / 1000).toInt(); val strong = n % 4 == 0
            for (i in 0 until 4000) if (at + i < sound.size) sound[at + i] += (sin(2 * PI * (if (strong) 55 else 75) * i / WIDE) * Math.exp(-i / 900.0) * (if (strong) .7 else .45)).toFloat()
            if (n % 2 == 1) for (i in 0 until 2500) if (at + i < sound.size) sound[at + i] += (noise.nextGaussian() * .15 * Math.exp(-i / 500.0)).toFloat()
            for (h in 0..1) { val hat = at + (h * 30000 / bpm * WIDE / 1000).toInt(); for (i in 0 until 600) if (hat + i < sound.size) sound[hat + i] += (noise.nextGaussian() * .07 * Math.exp(-i / 120.0)).toFloat() }
            t += 60_000 / bpm * (1 + drift * sin(n / 9.0)); n++
        }
        return sound
    }

    @Test fun `finds the beat of drums`() {
        for ((bpm, first) in listOf(124.0 to 300.0, 91.5 to 120.0, 150.0 to 40.0)) {
            val sounds = ears.hear(drums(bpm, first, 50))!!; val pulse = pulseOf(sounds, 0.0, 50_000.0)!!
            assertEquals(1.0, listOf(.5, 1.0, 2.0).minByOrNull { abs(it - bpm * pulse.period / 60_000) }!! / (bpm * pulse.period / 60_000), .002)
            val off = (pulse.bar - first) / (60_000 / bpm); assertEquals("$bpm: ${pulse.bar}", 0.0, off - Math.round(off), .08)
        }
        assertNull("nobody can lay drums over that", pulseOf(ears.hear(drums(120.0, 300.0, 50, .25))!!, 0.0, 50_000.0)?.takeIf { it.even > .95 })
    }

    @Test fun `silence says nothing`() {
        val sounds = ears.hear(FloatArray(WIDE * 40))!!
        assertNull(pulseOf(sounds, 0.0, 40_000.0)); assertNull(ears.hear(FloatArray(1000)))
    }

    @Test fun `can be closed while it hears`() {
        val busy = SoundModel(File("src/main/assets/${SoundModel.FILE}").readBytes()); val sound = drums(120.0, 0.0, 40)
        var said: Sounds? = null; val hearing = kotlin.concurrent.thread { said = busy.hear(sound) }
        Thread.sleep(300); busy.close(); hearing.join()
        assertNotNull(said); assertNull(busy.hear(sound))
    }
}
