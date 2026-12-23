package com.lormusic.app.service

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor.AudioFormat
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
}
