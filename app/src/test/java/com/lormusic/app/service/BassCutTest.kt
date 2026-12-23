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

class BassCutTest {
    private fun through(hertz: Double, cut: Float): Double {
        val filter = BassCut().apply { amount = cut; configure(AudioFormat(44100, 2, C.ENCODING_PCM_16BIT)); flush() }
        val input = ByteBuffer.allocateDirect(44100 * 4).order(ByteOrder.nativeOrder())
        repeat(44100) { val v = (sin(2 * PI * hertz * it / 44100) * 20000).toInt().toShort(); input.putShort(v); input.putShort(v) }
        input.flip(); filter.queueInput(input)
        assertEquals(0, input.remaining())
        val out = filter.output.asShortBuffer(); assertEquals(88200, out.remaining())
        var sum = 0.0; repeat(88200) { val v = out.get().toDouble(); sum += v * v }
        return sqrt(sum / 88200) / (20000 / sqrt(2.0))
    }

    @Test fun `only the bass goes`() {
        assertEquals(1.0, through(60.0, 0f), .001)
        assertTrue(through(60.0, 1f) < .4)
        assertTrue(through(2000.0, 1f) > .97)
    }

    /** The player also asks when it has nothing to give yet: at the start, after a seek and at the end of a track. */
    private fun play(amount: Float, format: AudioFormat, seeks: Int = 3) {
        val filter = BassCut().apply { this.amount = amount }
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
        for (amount in listOf(0f, 1f)) for (channels in listOf(1, 2, 6)) play(amount, AudioFormat(48000, channels, C.ENCODING_PCM_16BIT))
    }
}
