package com.lormusic.app.service

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import androidx.media3.common.util.Util
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.ForwardingAudioSink
import java.nio.ByteBuffer
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.tan

/**
 * Where the knobs of one track stand.
 * @property level its volume. @property bass how much of the bass is left. @property sweep how far the filter has eaten into it from below, 0 to 1.
 * @property echo how much of it goes into the echo.
 */
internal class Knobs(val level: Double, val bass: Double = 1.0, val sweep: Double = 0.0, val echo: Double = 0.0)

/**
 * The knobs of one track during a transition. Times are places of the recording, in milliseconds, so that every move falls on its beat
 * however far ahead the player decodes. @property ends whether the track is silent after it.
 */
internal class MixScript(val from: Double, val length: Double, val echoMs: Double, val ends: Boolean, val at: (Double) -> Knobs)

/** What a DJ does to one track: volume, a filter which takes away the bass and more, and an echo. */
@OptIn(UnstableApi::class)
internal class MixSound : BaseAudioProcessor() {
    /** Null while the track just plays. */
    @Volatile var script: MixScript? = null
    /** How much later than the player says the recording is, in milliseconds: it does not count what it cuts off at the beginning. */
    @Volatile var shift = 0L
    @Volatile private var arrived = Double.NaN
    private var place = 0.0

    private var rate = 44100
    private var channels = 2
    private var level = 1f
    private var send = 0f
    private var cut = LOWEST
    private var one = FloatArray(4)
    private var two = FloatArray(4)
    private var line = FloatArray(0)
    private var thin = FloatArray(2)
    private var head = 0
    private var rings = 0

    /** The next piece of sound ends at [time] of the recording. */
    fun arrives(time: Double) { arrived = time }

    override fun onConfigure(format: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat =
        if (format.encoding == C.ENCODING_PCM_16BIT) format else AudioProcessor.AudioFormat.NOT_SET

    override fun onFlush() {
        rate = inputAudioFormat.sampleRate.coerceAtLeast(8000); channels = inputAudioFormat.channelCount.coerceAtLeast(1)
        one = FloatArray(channels * 2); two = FloatArray(channels * 2); thin = FloatArray(channels)
        line = FloatArray(0); head = 0; rings = 0; send = 0f
        // Nothing has been heard yet, so nothing needs to move slowly.
        level = Float.NaN
    }

    override fun queueInput(input: ByteBuffer) {
        // Asked with nothing to give, the player hands over the very buffer which it would get back, and that is an error.
        if (!input.hasRemaining()) return
        val output = replaceOutputBuffer(input.remaining())
        val frames = input.remaining() / 2 / channels
        val end = arrived
        if (!end.isNaN()) { place = end - frames * 1000.0 / rate; arrived = Double.NaN }
        var left = frames
        while (left > 0) {
            val count = minOf(BLOCK, left)
            block(input, output, count)
            place += count * 1000.0 / rate
            left -= count
        }
        output.flip()
    }

    private fun block(input: ByteBuffer, output: ByteBuffer, count: Int) {
        val now = script
        val t = if (now == null) 0.0 else (place - now.from) / now.length
        val knobs = when { now == null || now.ends && t < 0 || !now.ends && t >= 1 -> OPEN; now.ends && t >= 1 -> SHUT; else -> now.at(t.coerceIn(0.0, 1.0)) }
        val wanted = max(LOWEST * exp((1 - knobs.bass) * ln(BASS / LOWEST)), LOWEST * exp(knobs.sweep * ln(HIGHEST / LOWEST)))
        val first = level.isNaN()
        if (first) { level = knobs.level.toFloat(); cut = wanted }
        // Slowly enough not to click, fast enough to fall on the beat.
        cut *= exp((ln(wanted) - ln(cut)) * .2)
        if (abs(cut - wanted) < .05) cut = wanted
        val from = level; val fromSend = send
        level += (knobs.level.toFloat() - level) * .2f; if (abs(level - knobs.level) < .0005) level = knobs.level.toFloat()
        send += (knobs.echo.toFloat() - send) * .2f; if (send < .0005f && knobs.echo == 0.0) send = 0f
        if (now == null) rings = 0
        if (now != null && send > 0f) {
            val size = (now.echoMs.coerceIn(80.0, 1500.0) * rate / 1000).toInt() * channels
            if (line.size != size) { line = FloatArray(size); head = 0; thin.fill(0f) }
            rings = rate * 12
        }
        val filters = cut > LOWEST + .01
        if (!filters) { one.fill(0f); two.fill(0f) }
        if (!filters && from == 1f && level == 1f && rings == 0) {
            val limit = input.limit(); input.limit(input.position() + count * channels * 2); output.put(input); input.limit(limit)
            return
        }
        val g = tan(PI * cut / rate)
        val g1 = 1 / (1 + g * (g + K1)); val g2 = 1 / (1 + g * (g + K2))
        // After its end the track has to be silent, echo included.
        val tail = if (now == null) 0f else ((1 - t) / .04).coerceIn(0.0, 1.0).toFloat()
        for (i in 0 until count) {
            val share = (i + 1f) / count
            val volume = from + (level - from) * share; val into = fromSend + (send - fromSend) * share
            for (c in 0 until channels) {
                var x = input.short.toFloat()
                if (filters) x = high(high(x, one, c, g, g1, K1), two, c, g, g2, K2)
                var y = x * volume
                if (rings > 0) {
                    val back = line[head]
                    // Every repeat is thinner than the one before.
                    thin[c] += (back - thin[c]) * .035f
                    line[head] = x * into + (back - thin[c]) * .58f
                    if (++head == line.size) head = 0
                    y += back * tail
                }
                output.putShort(y.toInt().coerceIn(-32768, 32767).toShort())
            }
        }
        if (rings > 0) rings = (rings - count).coerceAtLeast(0)
    }

    private fun high(x: Float, state: FloatArray, c: Int, g: Double, a1: Double, k: Double): Float {
        val s1 = state[c * 2]; val s2 = state[c * 2 + 1]
        val v3 = x - s2
        val v1 = a1 * s1 + g * a1 * v3
        val v2 = s2 + g * v1
        state[c * 2] = (2 * v1 - s1).toFloat(); state[c * 2 + 1] = (2 * v2 - s2).toFloat()
        return (x - k * v1 - v2).toFloat()
    }

    private companion object {
        const val BLOCK = 64
        const val LOWEST = 20.0
        const val BASS = 190.0
        const val HIGHEST = 2400.0
        // Two filters which together fall by 24 decibels an octave without a hump.
        const val K1 = 1.8478
        const val K2 = .7654
        val OPEN = Knobs(1.0)
        val SHUT = Knobs(0.0)
    }
}

/** Tells [sound] which place of the recording every piece of sound comes from. */
@UnstableApi
internal class TimedSink(sink: AudioSink, private val sound: MixSound) : ForwardingAudioSink(sink) {
    private var offset = 0L
    private var frame = 4
    private var rate = 44100
    private var delay = 0
    private var padding = 0
    private var fed = false
    private var last = Long.MIN_VALUE

    override fun setOutputStreamOffsetUs(outputStreamOffsetUs: Long) { offset = outputStreamOffsetUs; super.setOutputStreamOffsetUs(outputStreamOffsetUs) }

    override fun configure(inputFormat: Format, specifiedBufferSize: Int, outputChannels: IntArray?) {
        super.configure(inputFormat, specifiedBufferSize, outputChannels)
        rate = inputFormat.sampleRate.coerceAtLeast(1)
        frame = if (Util.isEncodingLinearPcm(inputFormat.pcmEncoding)) Util.getPcmFrameSize(inputFormat.pcmEncoding, inputFormat.channelCount) else 0
        delay = inputFormat.encoderDelay.coerceAtLeast(0); padding = inputFormat.encoderPadding.coerceAtLeast(0)
        sound.shift = delay * 1000L / rate
        fed = false
    }

    override fun handleBuffer(buffer: ByteBuffer, presentationTimeUs: Long, encodedAccessUnitCount: Int): Boolean {
        if (presentationTimeUs != last && frame > 0) {
            last = presentationTimeUs; fed = true
            // The player keeps the last samples back until it knows that they are not the padding of the file.
            sound.arrives((presentationTimeUs - offset) / 1000.0 + (buffer.remaining() / frame - padding) * 1000.0 / rate)
        }
        return super.handleBuffer(buffer, presentationTimeUs, encodedAccessUnitCount)
    }

    override fun flush() {
        // Only the beginning of what was just opened is cut, not the place after a jump.
        if (fed) { sound.shift = 0; fed = false }
        last = Long.MIN_VALUE
        super.flush()
    }
}
