package com.lormusic.app.service

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessingPipeline
import androidx.media3.common.audio.AudioProcessor.AudioFormat
import com.google.common.collect.ImmutableList
import org.junit.Assert.*
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.sin
import kotlin.math.sqrt

class MixSoundTest {
    private fun sound(knobs: Knobs?) = MixSound().apply { script = knobs?.let { MixScript(0.0, 1e9, 400.0, true) { _ -> it } } }

    private fun wave(hertz: Double, seconds: Double) = ByteBuffer.allocateDirect((44100 * seconds).toInt() * 4).order(ByteOrder.nativeOrder()).apply {
        repeat((44100 * seconds).toInt()) { val v = (sin(2 * PI * hertz * it / 44100) * 20000).toInt().toShort(); putShort(v); putShort(v) }; flip() }

    private fun MixSound.run(input: ByteBuffer): ShortArray { queueInput(input); assertEquals(0, input.remaining()); val out = output.asShortBuffer(); return ShortArray(out.remaining()).also { out.get(it) } }
    private fun loud(x: ShortArray, from: Int = 0, to: Int = x.size) = sqrt((from until to).sumOf { x[it].toDouble() * x[it] } / (to - from)) / (20000 / sqrt(2.0))

    private fun through(hertz: Double, knobs: Knobs?): Double {
        val filter = sound(knobs).apply { configure(AudioFormat(44100, 2, C.ENCODING_PCM_16BIT)); flush() }
        return loud(filter.run(wave(hertz, 1.0)))
    }

    @Test fun `only the bass goes`() {
        assertEquals(1.0, through(60.0, null), .001)
        assertEquals(1.0, through(60.0, Knobs(1.0)), .01)
        assertTrue(through(60.0, Knobs(1.0, bass = 0.0)) < .05)
        assertTrue(through(2000.0, Knobs(1.0, bass = 0.0)) > .97)
        assertTrue(through(300.0, Knobs(1.0, sweep = .9)) < .05)
        assertEquals(.5, through(1000.0, Knobs(.5)), .01)
    }

    @Test fun `knobs move at places of the recording and not when they are asked`() {
        val filter = MixSound().apply { script = MixScript(10_500.0, 1000.0, 400.0, true) { Knobs(if (it < .5) 1.0 else 0.0) }; configure(AudioFormat(44100, 2, C.ENCODING_PCM_16BIT)); flush() }
        filter.arrives(12_000.0)
        val out = filter.run(wave(500.0, 2.0)); val at = { ms: Int -> ms * 441 / 10 * 2 }
        assertEquals(1.0, loud(out, at(0), at(990)), .01); assertEquals(0.0, loud(out, at(1060), at(2000)), .001)
    }

    @Test fun `the echo goes on when the track is gone and ends with the transition`() {
        val filter = MixSound().apply { script = MixScript(0.0, 4000.0, 400.0, true) { Knobs(if (it < .25) 1.0 else 0.0, echo = if (it < .25) .7 else 0.0) }; configure(AudioFormat(44100, 2, C.ENCODING_PCM_16BIT)); flush() }
        val out = filter.run(wave(500.0, 5.0)); val at = { ms: Int -> ms * 441 / 10 * 2 }
        val first = loud(out, at(1050), at(1350)); val later = loud(out, at(2250), at(2550))
        assertTrue("$first", first > .3); assertTrue("$later", later < first * .6 && later > .02); assertEquals(0.0, loud(out, at(4000), at(5000)), 0.0)
    }

    /** The player also asks when it has nothing to give yet: at the start, after a seek and at the end of a track. */
    private fun play(knobs: Knobs?, format: AudioFormat, seeks: Int = 3) {
        val filter = sound(knobs)
        val pipeline = AudioProcessingPipeline(ImmutableList.of(filter))
        val nothing = ByteBuffer.allocateDirect(0).order(ByteOrder.nativeOrder())
        repeat(seeks) {
            pipeline.configure(format); pipeline.flush()
            if (!pipeline.isOperational) return
            val frame = 2 * format.channelCount
            var out = 0
            pipeline.queueInput(nothing); out += pipeline.output.remaining()
            repeat(5) { n ->
                val input = ByteBuffer.allocateDirect(frame * (100 + n)).order(ByteOrder.nativeOrder())
                while (input.hasRemaining()) input.putShort(1000)
                input.flip()
                while (input.hasRemaining()) { pipeline.queueInput(input); val b = pipeline.output; out += b.remaining(); b.position(b.limit()) }
                pipeline.queueInput(nothing)
            }
            pipeline.queueEndOfStream()
            var turns = 0
            while (!pipeline.isEnded && turns++ < 20) { val b = pipeline.output; out += b.remaining(); b.position(b.limit()) }
            assertTrue("ends", pipeline.isEnded)
            assertEquals(frame * 510, out)
        }
    }

    @Test fun `plays through the pipeline of the player`() {
        for (knobs in listOf(null, Knobs(.8, 0.0, .5, .5))) for (channels in listOf(1, 2, 6)) play(knobs, AudioFormat(48000, channels, C.ENCODING_PCM_16BIT))
    }
}
