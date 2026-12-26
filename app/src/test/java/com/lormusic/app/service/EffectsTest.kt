package com.lormusic.app.service

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import kotlin.math.sqrt

class EffectsTest {
    private val root = File("..").takeIf { File(it, "tools").exists() } ?: File(".")
    /** Made with DDSP itself: tools/sound/check_ddsp.py. */
    private val ddsp by lazy { JSONObject(File(root, "tools/sound/check_ddsp.json").readText()) }
    private fun JSONArray.numbers() = DoubleArray(length()) { getDouble(it) }
    private fun numbers(name: String) = ddsp.getJSONArray(name).numbers()

    @Test fun `loudness and rooms are those of ddsp`() {
        val pairs = ddsp.getJSONArray("sigmoid")
        for (i in 0 until pairs.length()) { val (x, y) = pairs.getJSONArray(i).numbers(); assertEquals(y, Ddsp.expSigmoid(x), 1e-6) }
        val noise = numbers("noise"); var at = 0
        val room = Ddsp.decay(noise.size, .3, 1.1) { noise[at++] }
        assertArrayEquals(numbers("ir"), DoubleArray(60) { room[it].toDouble() }, 1e-5)
        // The convolution in blocks leaves out what is earlier than its first block.
        val machine = Convolver(room, 256); val x = numbers("x")
        val wet = DoubleArray(x.size) { machine.next(x[it].toFloat()).toDouble() }
        assertArrayEquals(numbers("late"), numbers("late").indices.map { wet[it * 97] }.toDoubleArray(), 2e-4)
    }

    @Test fun `the filter and the moving delay are those of ddsp`() {
        val filter = Ddsp.frequencyFilter(numbers("magnitudes")); val wanted = numbers("filter")
        assertEquals(wanted.size, filter.size); assertArrayEquals(wanted, filter, 1e-5)
        val x = numbers("x"); val delay = ModDelay(16000, 15.0, 10.0)
        fun phase(i: Int) = .5 + .5 * sin(2 * PI * 1.3 * i / 16000)
        val y = DoubleArray(x.size) { delay.next(x[it].toFloat(), phase(it)).toDouble() }
        // Between the oldest sample and the newest DDSP goes round; that is the one place where this one does not follow it.
        val same = (0 until 62).filter { (phase(it * 97) * .4 + .6) * 400 <= 399 }
        assertTrue(same.size > 50)
        for (i in same) assertEquals("$i", numbers("delay")[i], y[i * 97], 2e-3)
    }

    private fun play(p: AudioProcessor, x: ShortArray, rate: Int = 44100, piece: Int = 1024, between: (Int) -> Unit = {}): ShortArray {
        p.configure(AudioProcessor.AudioFormat(rate, 2, C.ENCODING_PCM_16BIT)); p.flush()
        val out = ArrayList<Short>(x.size); var at = 0
        fun take() { val b = p.output.order(ByteOrder.nativeOrder()).asShortBuffer(); while (b.hasRemaining()) out += b.get() }
        while (at < x.size) {
            val n = minOf(piece * 2, x.size - at); val b = ByteBuffer.allocateDirect(n * 2).order(ByteOrder.nativeOrder()); for (i in 0 until n) b.putShort(x[at + i]); b.flip()
            p.queueInput(b); assertTrue(!b.hasRemaining()); take(); at += n; between(at / 2)
        }
        p.queueEndOfStream(); while (!p.isEnded) take()
        return out.toShortArray()
    }
    private fun song(n: Int) = ShortArray(n * 2) { i -> val t = i / 2 / 44100.0; (9000 * sin(2 * PI * 220 * t) + 6000 * sin(2 * PI * (1000 + i % 2 * 300) * t)).toInt().toShort() }
    private fun loud(x: ShortArray) = sqrt(x.sumOf { it.toDouble() * it } / x.size)

    @Test fun `every effect plays, as loud as the song, and does not crackle`() {
        val x = song(44100)
        for (effect in Effect.entries) for (amount in listOf(0f, .5f, 1f)) {
            val y = play(EffectSound { EffectChoice(effect, amount, .5f) }, x)
            assertEquals(x.size, y.size)
            if (effect == Effect.NONE) assertArrayEquals(x, y)
            else { val ratio = loud(y) / loud(x); assertTrue("$effect $amount $ratio", ratio in .4..1.5) }
            val jump = (2 until y.size).maxOf { abs(y[it] - y[it - 2]) }; assertTrue("$effect $amount jumps by $jump", jump < 9000)
        }
    }

    @Test fun `changing the effect while it plays is not heard as a click`() {
        val x = song(44100); var choice = EffectChoice()
        val y = play(EffectSound { choice }, x) { at -> choice = if (at < 15000) EffectChoice() else if (at < 30000) EffectChoice(Effect.HALL, 1f, .2f) else EffectChoice(Effect.VIBRATO, .5f, .5f) }
        assertEquals(x.size, y.size)
        assertTrue((2 until y.size).maxOf { abs(y[it] - y[it - 2]) } < 9000)
        for (i in 0 until 14000 * 2) assertEquals(x[i], y[i])
    }

    /** Made by tools/sound/highs.py check. */
    @Test fun `the highs come back as they do in python`() {
        val model = HighsModel(JSONObject(File(root, "app/src/main/assets/${HighsModel.FILE}").readText())); val e = JSONObject(File(root, "tools/sound/check_highs.json").readText())
        val l = e.getJSONArray("left").numbers(); val r = e.getJSONArray("right").numbers()
        val x = ShortArray(l.size * 2) { (if (it % 2 == 0) l[it / 2] else r[it / 2]).toInt().toShort() }
        for (piece in listOf(1024, 777)) {
            val y = play(HighsSound({ model }) { true }, x, piece = piece); assertEquals(x.size, y.size)
            var wrong = 0.0; var whole = 0.0
            for (c in 0..1) { val a = e.getJSONArray("added").getJSONArray(c).numbers(); for (i in a.indices) { val d = y[i * 53 * 2 + c] - x[i * 53 * 2 + c] - a[i]; wrong += d * d; whole += a[i] * a[i] } }
            println("highs: added ${sqrt(whole)}, wrong ${sqrt(wrong)}"); assertTrue(whole > 0 && wrong < whole * .01 + l.size / 53 * 2 * .5)
        }
    }

    @Test fun `switched off it changes nothing, and nothing is lost`() {
        // As loud as it gets: nothing may be bent when nothing is added.
        val x = song(30000).also { for (i in it.indices step 7) it[i] = if (i % 2 == 0) 32767 else -32768 }
        for (n in listOf(10, 1000, 1024, 5000, 30000)) { val part = x.copyOf(n * 2); assertArrayEquals(part, play(HighsSound({ null }) { true }, part)); assertArrayEquals(part, play(HighsSound({ null }) { false }, part, piece = 333)) }
    }

    @Test fun `it is much faster than the music`() {
        val model = HighsModel(JSONObject(File(root, "app/src/main/assets/${HighsModel.FILE}").readText())); val x = song(44100 * 10)
        play(HighsSound({ model }) { true }, x.copyOf(88200)); val t = System.nanoTime(); play(HighsSound({ model }) { true }, x); val highs = (System.nanoTime() - t) / 1e10
        val u = System.nanoTime(); play(EffectSound { EffectChoice(Effect.HALL, 1f, 1f) }, x); val hall = (System.nanoTime() - u) / 1e10
        val w = System.nanoTime(); play(EffectSound { EffectChoice(Effect.UNDERWATER, 1f, 1f) }, x); val water = (System.nanoTime() - w) / 1e10
        println("share of real time: highs $highs, hall $hall, water $water"); assertTrue(highs < .3 && hall < .3 && water < .3)
    }

    @Test fun `in the chain of the player nothing is lost, also after a jump`() {
        val model = HighsModel(JSONObject(File(root, "app/src/main/assets/${HighsModel.FILE}").readText()))
        val chain = androidx.media3.common.audio.AudioProcessingPipeline(com.google.common.collect.ImmutableList.of(HighsSound({ model }) { true }, EffectSound { EffectChoice(Effect.CHORUS) }))
        chain.configure(AudioProcessor.AudioFormat(48000, 2, C.ENCODING_PCM_16BIT)); chain.flush()
        fun go(frames: Int, end: Boolean): Int {
            var out = 0; val x = song(frames); val b = ByteBuffer.allocateDirect(x.size * 2).order(ByteOrder.nativeOrder()); b.asShortBuffer().put(x)
            while (b.hasRemaining()) { chain.queueInput(b); val o = chain.output; out += o.remaining() / 4; o.position(o.limit()) }
            if (end) { chain.queueEndOfStream(); while (!chain.isEnded) { val o = chain.output; out += o.remaining() / 4; o.position(o.limit()) } }
            return out
        }
        assertTrue(go(20000, false) in 18000..20000)
        chain.flush(); assertEquals(33333, go(33333, true))
    }

    /** The player empties the chain before every change of speed, and tells each part again and again that the one before it is done. */
    @Test(timeout = 20_000) fun `the chain runs dry again and again, as at a change of speed`() {
        for (on in listOf(false, true)) {
            val chain = androidx.media3.common.audio.AudioProcessingPipeline(com.google.common.collect.ImmutableList.of(MixSound(), HighsSound({ null }) { on }, EffectSound { EffectChoice() }))
            chain.configure(AudioProcessor.AudioFormat(44100, 2, C.ENCODING_PCM_16BIT)); chain.flush()
            for (frames in intArrayOf(30000, 1152, 44100, 10, 5000)) {
                var out = 0; val x = song(frames); val b = ByteBuffer.allocateDirect(x.size * 2).order(ByteOrder.nativeOrder()); b.asShortBuffer().put(x)
                while (b.hasRemaining()) { chain.queueInput(b); val o = chain.output; out += o.remaining() / 4; o.position(o.limit()) }
                var turns = 0
                while (!chain.isEnded) { chain.queueEndOfStream(); val o = chain.output; out += o.remaining() / 4; o.position(o.limit()); assertTrue("stuck", turns++ < 50) }
                assertEquals(frames, out); chain.flush()
            }
        }
    }
}
