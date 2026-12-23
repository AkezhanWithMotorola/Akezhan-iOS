package com.lormusic.app.service

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import java.nio.ByteBuffer
import kotlin.math.PI
import kotlin.math.exp

/** Takes the bass out of a track while [amount] is above 0. Two basses at once are mud: a DJ always leaves only one. */
@OptIn(UnstableApi::class)
internal class BassCut : BaseAudioProcessor() {
    @Volatile var amount = 0f
    private var now = 0f
    private var low = FloatArray(2)
    private var step = .02f

    override fun onConfigure(format: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        if (format.encoding != C.ENCODING_PCM_16BIT) return AudioProcessor.AudioFormat.NOT_SET
        return format
    }

    override fun onFlush() {
        val channels = inputAudioFormat.channelCount.coerceAtLeast(1)
        low = FloatArray(channels)
        step = 1f - exp(-2.0 * PI * 170 / inputAudioFormat.sampleRate.coerceAtLeast(8000)).toFloat()
        now = amount
    }

    override fun queueInput(input: ByteBuffer) {
        // Asked with nothing to give, the player hands over the very buffer which it would get back, and that is an error.
        if (!input.hasRemaining()) return
        val output = replaceOutputBuffer(input.remaining())
        if (amount == 0f && now < .001f) { now = 0f; low.fill(0f); output.put(input); output.flip(); return }
        while (input.remaining() >= low.size * 2) {
            // Slowly, or the change itself would be heard.
            now += (amount - now) * .0004f
            for (c in low.indices) {
                val x = input.short.toFloat()
                low[c] += (x - low[c]) * step
                output.putShort((x - low[c] * now).toInt().coerceIn(-32768, 32767).toShort())
            }
        }
        output.flip()
    }
}
