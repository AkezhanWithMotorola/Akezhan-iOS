package com.lormusic.app.service

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import java.nio.ByteBuffer
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * The effects of DDSP by Google Magenta (effects.py and core.py, Apache 2.0), for a stream of music instead of a finished piece:
 * [decay] is ExpDecayReverb, [filtered] FilteredNoiseReverb, [frequencyFilter] FIRFilter, [ModDelay] ModDelay.
 */
internal object Ddsp {
    /** exp_sigmoid: from the output of a network, or of a slider, to a loudness between nothing and [most]. */
    fun expSigmoid(x: Double, exponent: Double = 10.0, most: Double = 2.0) = most * (1 / (1 + exp(-x))).pow(ln(exponent)) + 1e-7

    /** Dying white noise, the sound of a room: gain * exp(-(2 + e^decay) * time) * noise. */
    fun decay(size: Int, gain: Double, decay: Double, noise: () -> Double): FloatArray {
        val loud = expSigmoid(gain); val rate = 2 + exp(decay)
        // The sound itself is not a part of the room.
        return FloatArray(size) { if (it == 0) { noise(); 0f } else (loud * exp(-rate * it / (size - 1)) * noise()).toFloat() }
    }

    /** Noise which every moment has other colours: [magnitudes] tells the loudness of every band in every frame. */
    fun filtered(size: Int, magnitudes: Array<DoubleArray>, noise: () -> Double): FloatArray {
        val hop = (size + magnitudes.size - 1) / magnitudes.size
        val out = FloatArray(size)
        for ((n, magnitude) in magnitudes.withIndex()) {
            val filter = frequencyFilter(magnitude)
            val piece = DoubleArray(minOf(hop, size - n * hop).coerceAtLeast(0)) { noise() }
            for (i in piece.indices) for (k in filter.indices) { val at = n * hop + i + k; if (at < size) out[at] += (piece[i] * filter[k]).toFloat() }
        }
        out[0] = 0f
        return out
    }

    /** frequency_impulse_response: a filter as long as two times the bands, with the middle of it as its delay. */
    fun frequencyFilter(magnitudes: DoubleArray): DoubleArray {
        val size = (magnitudes.size - 1) * 2
        return DoubleArray(size) { i ->
            val t = i - size / 2
            var sum = magnitudes[0] + magnitudes.last() * cos(PI * t)
            for (k in 1 until magnitudes.size - 1) sum += 2 * magnitudes[k] * cos(2 * PI * k * t / size)
            sum / size * (.5 - .5 * cos(2 * PI * i / size))
        }
    }
}

/** variable_length_delay: reads the sound of a moment ago, and the moment moves. The base of chorus, flanger and vibrato. */
internal class ModDelay(rate: Int, center: Double, depth: Double) {
    private val most = (rate / 1000.0 * (center + depth)).toInt().coerceAtLeast(2)
    private val half = depth / (center + depth)
    private val middle = center / (center + depth)
    private val line = FloatArray(most + 1)
    private var head = 0

    /** @param phase how long the delay is now, from 0 to 1. */
    fun next(x: Float, phase: Double): Float {
        line[head] = x
        val back = (phase * half + middle) * most
        val whole = back.toInt().coerceAtMost(most - 1); val part = (back - whole).toFloat().coerceIn(0f, 1f)
        val a = line[(head - whole + line.size) % line.size]; val b = line[(head - whole - 1 + 2 * line.size) % line.size]
        head = (head + 1) % line.size
        // Beyond the oldest one DDSP goes round to the newest; here it stays at the oldest.
        return a + (b - a) * part
    }
}

/** Convolves a stream with a long impulse response, a block of [size] at a time. The first [size] samples of the response are left out: by then the block is not full. */
internal class Convolver(response: FloatArray, private val size: Int = 1024) {
    private val fft = Fft(size * 2)
    private val parts = List(((response.size - 1) / size).coerceAtLeast(1)) { p ->
        val re = FloatArray(size * 2); val im = FloatArray(size * 2)
        val from = (p + 1) * size; if (from < response.size) response.copyInto(re, 0, from, minOf(response.size, from + size)); fft.go(re, im); re to im
    }
    private val past = Array(parts.size) { FloatArray(size * 2) to FloatArray(size * 2) }
    private var newest = 0
    private val input = FloatArray(size * 2)
    private val output = FloatArray(size)
    private var filled = 0

    fun next(x: Float): Float {
        val y = output[filled]
        input[size + filled] = x
        if (++filled == size) { filled = 0; block() }
        return y
    }

    private fun block() {
        newest = (newest + past.size - 1) % past.size
        val (re, im) = past[newest]
        input.copyInto(re); im.fill(0f); fft.go(re, im)
        input.copyInto(input, 0, size, size * 2)
        val a = FloatArray(size * 2); val b = FloatArray(size * 2)
        for ((p, part) in parts.withIndex()) {
            val (r, i) = past[(newest + p) % past.size]; val (c, d) = part
            for (k in 0..size) { a[k] += r[k] * c[k] - i[k] * d[k]; b[k] += r[k] * d[k] + i[k] * c[k] }
        }
        // The spectrum of real sound is its own mirror. Turned round, the way there is also the way back.
        for (k in 1 until size) { a[size * 2 - k] = a[k]; b[size * 2 - k] = -b[k] }
        for (k in b.indices) b[k] = -b[k]
        fft.go(a, b)
        for (k in 0 until size) output[k] = a[size + k] / (size * 2)
    }
}

/** A fast Fourier transform which remembers its turns: it runs hundreds of times a second. */
internal class Fft(private val size: Int) {
    private val c = FloatArray(size / 2) { cos(-2 * PI * it / size).toFloat() }
    private val s = FloatArray(size / 2) { sin(-2 * PI * it / size).toFloat() }
    private val swap = IntArray(size).also { swap -> var j = 0; for (i in 1 until size) { var bit = size shr 1; while (j and bit != 0) { j = j xor bit; bit = bit shr 1 }; j = j xor bit; swap[i] = j } }

    fun go(re: FloatArray, im: FloatArray) {
        for (i in 1 until size) { val j = swap[i]; if (i < j) { val r = re[i]; re[i] = re[j]; re[j] = r; val m = im[i]; im[i] = im[j]; im[j] = m } }
        var length = 2
        while (length <= size) {
            val half = length / 2; val step = size / length
            var from = 0
            while (from < size) {
                for (k in 0 until half) {
                    val a = from + k; val b = a + half; val cc = c[k * step]; val ss = s[k * step]
                    val r = re[b] * cc - im[b] * ss; val q = re[b] * ss + im[b] * cc
                    re[b] = re[a] - r; im[b] = im[a] - q; re[a] += r; im[a] += q
                }
                from += length
            }
            length *= 2
        }
    }
}

/** What the listener has chosen. [kind] is the place in [Effect.entries]; [amount] and [size] go from 0 to 1. */
internal data class EffectChoice(val effect: Effect = Effect.NONE, val amount: Float = .5f, val size: Float = .5f)

internal enum class Effect { NONE, ROOM, HALL, CHORUS, FLANGER, VIBRATO, UNDERWATER }

/** One effect at a time for the music which passes through. The choice may change while it plays. */
@OptIn(UnstableApi::class)
internal class EffectSound(private val chosen: () -> EffectChoice) : BaseAudioProcessor() {
    /** Everything for one channel of one choice. */
    private class Machine(private val choice: EffectChoice, private val rate: Int, private val channel: Int, reverb: FloatArray?) {
        private val room = reverb?.let { Convolver(it) }
        private val turns = when (choice.effect) { Effect.CHORUS -> .25 + choice.size * 1.2; Effect.FLANGER -> .08 + choice.size * .6; else -> 2.0 + choice.size * 5 }
        private val delay = when (choice.effect) {
            Effect.CHORUS -> ModDelay(rate, 18.0, 6.0); Effect.FLANGER -> ModDelay(rate, 2.6, 2.2); Effect.VIBRATO -> ModDelay(rate, 5.0, .3 + choice.amount * 2.2); else -> null
        }
        private val filter = if (choice.effect == Effect.UNDERWATER) Muffled(rate, choice) else null
        private var place = 0L
        /** Louder sums would be cut off. */
        private val dry = when (choice.effect) { Effect.CHORUS, Effect.FLANGER -> 1 / sqrt(1 + choice.amount * choice.amount); Effect.ROOM, Effect.HALL -> 1 - .25f * choice.amount; else -> 1f }

        fun next(x: Float): Float {
            // The channels turn a quarter apart: that makes it wide.
            val phase = .5 + .5 * sin(2 * PI * turns * place++ / rate + (if (choice.effect == Effect.VIBRATO) 0.0 else channel * PI / 2))
            return when (choice.effect) {
                Effect.NONE -> x
                Effect.ROOM, Effect.HALL -> dry * x + room!!.next(x)
                Effect.CHORUS, Effect.FLANGER -> dry * (x + choice.amount * delay!!.next(x, phase))
                Effect.VIBRATO -> delay!!.next(x, phase)
                Effect.UNDERWATER -> filter!!.next(x, phase)
            }
        }
    }

    /** FIRFilter whose magnitudes move: only the lows remain, and the border between them breathes. */
    private class Muffled(rate: Int, private val choice: EffectChoice) {
        private val bands = 65
        private val line = FloatArray((bands - 1) * 2); private var head = 0; private var left = 0
        private var now = DoubleArray(line.size); private var step = DoubleArray(line.size)
        private val nyquist = rate / 2.0
        fun next(x: Float, phase: Double): Float {
            if (left == 0) {
                left = HOP
                val border = 2600 * (1 - .8 * choice.amount) * (.75 + .5 * phase)
                val wanted = Ddsp.frequencyFilter(DoubleArray(bands) { k -> 1 / (1 + (nyquist * k / (bands - 1) / border).pow(4)) })
                if (now.all { it == 0.0 }) now = wanted else step = DoubleArray(now.size) { (wanted[it] - now[it]) / HOP }
            }
            left--
            line[head] = x
            var sum = 0.0; var at = head
            for (k in now.indices) { now[k] += step[k]; sum += line[at] * now[k]; if (--at < 0) at = line.size - 1 }
            head = (head + 1) % line.size
            return sum.toFloat()
        }
        private companion object { const val HOP = 512 }
    }

    private var rate = 44100
    private var channels = 2
    private var now = EffectChoice()
    private var machines = emptyArray<Machine>()
    private var before = emptyArray<Machine>()
    /** From the old choice to the new one in a twentieth of a second. */
    private var fade = 1f

    override fun onConfigure(format: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat =
        if (format.encoding == C.ENCODING_PCM_16BIT) format else AudioProcessor.AudioFormat.NOT_SET

    override fun onFlush() { rate = inputAudioFormat.sampleRate.coerceAtLeast(8000); channels = inputAudioFormat.channelCount.coerceAtLeast(1); before = emptyArray(); fade = 1f; now = chosen(); machines = build(now) }

    override fun onReset() { machines = emptyArray(); before = emptyArray(); now = EffectChoice() }

    private fun build(choice: EffectChoice): Array<Machine> = if (choice.effect == Effect.NONE) emptyArray() else
        Array(channels) { c -> Machine(choice, rate, c, responseOf(choice, rate, c)) }

    override fun queueInput(input: ByteBuffer) {
        if (!input.hasRemaining()) return
        val output = replaceOutputBuffer(input.remaining())
        val wanted = chosen()
        if (wanted != now && fade >= 1f) { before = machines; now = wanted; machines = build(now); fade = 0f }
        if (now.effect == Effect.NONE && fade >= 1f) { output.put(input); output.flip(); return }
        val step = 20f / rate
        while (input.remaining() >= 2 * channels) {
            for (c in 0 until channels) {
                val x = input.short.toFloat()
                var y = if (machines.isEmpty()) x else machines[c].next(x)
                if (fade < 1f) { val old = if (before.isEmpty()) x else before[c].next(x); y = old + (y - old) * fade }
                output.putShort(soft(y))
            }
            if (fade < 1f) { fade += step; if (fade >= 1f) before = emptyArray() }
        }
        output.flip()
    }

    internal companion object {
        /** Peaks above nine tenths are bent instead of cut. */
        fun soft(x: Float): Short { val a = abs(x); return (if (a < EDGE) x else Math.copySign(EDGE + (32767 - EDGE) * kotlin.math.tanh((a - EDGE) / (32767 - EDGE)), x)).toInt().toShort() }
        private const val EDGE = 29500f

        /** The rooms: every channel has its own noise, so the sound comes from all sides. The highs die sooner than the lows. */
        fun responseOf(choice: EffectChoice, rate: Int, channel: Int): FloatArray? {
            val random = java.util.Random(77L + channel); val noise = { random.nextDouble() * 2 - 1 }
            val response = when (choice.effect) {
                Effect.ROOM -> Ddsp.decay((rate * (.25 + choice.size * .75)).toInt(), 0.0, ln(4.9), noise)
                Effect.HALL -> { val seconds = 1.2 + choice.size * 2.8
                    Ddsp.filtered((rate * seconds).toInt(), Array(64) { n -> val t = n / 63.0
                        DoubleArray(17) { k -> val f = k / 16.0; exp(-6.9 * t * (1 + 2.5 * f)) * (if (k == 0) .1 else 1.0) * exp(-1.5 * f) * minOf(1.0, (n + 1) / 2.0) } }, noise) }
                else -> return null
            }
            // As much energy as the slider says, however long the room is.
            val energy = sqrt(response.sumOf { it.toDouble() * it }); val gain = (.55 * choice.amount / max(energy, 1e-9)).toFloat()
            for (i in response.indices) response[i] *= gain
            return response
        }
    }
}
