package com.lormusic.app.service

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import org.json.JSONArray
import org.json.JSONObject
import java.nio.ByteBuffer
import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.round
import kotlin.math.sqrt
import kotlin.math.tanh

/** Tells by the squeezed song how loud its highs were before MP3 or AAC took them away. Taught by tools/sound/highs.py, which does the same in numpy. */
internal class HighsModel(json: JSONObject) {
    private class Table(rows: JSONArray, bias: JSONArray) {
        val wide = rows.getJSONArray(0).length()
        val w = FloatArray(rows.length() * wide) { rows.getJSONArray(it / wide).getDouble(it % wide).toFloat() }
        val b = FloatArray(bias.length()) { bias.getDouble(it).toFloat() }
        fun into(out: FloatArray, x: FloatArray) { for (r in b.indices) { var sum = b[r]; val from = r * wide; for (i in 0 until wide) sum += w[from + i] * x[i]; out[r] = sum } }
    }
    private val enter = Table(json.getJSONArray("enter"), json.getJSONArray("enterBias"))
    private val input = Table(json.getJSONArray("input"), json.getJSONArray("inputBias"))
    private val state = Table(json.getJSONArray("state"), json.getJSONArray("stateBias"))
    private val tell = Table(json.getJSONArray("tell"), json.getJSONArray("tellBias"))

    /** One listener: it remembers what it has heard of one song. */
    inner class Listening {
        private val size = enter.b.size
        private val y = FloatArray(size); private val a = FloatArray(size * 3); private val b = FloatArray(size * 3); private val h = FloatArray(size)
        private val both = FloatArray(size * 2); private val out = FloatArray(tell.b.size)

        /** @return how many decibels every high band lacks. */
        fun next(x: FloatArray): FloatArray {
            enter.into(y, x); for (i in y.indices) if (y[i] < 0) y[i] = 0f
            input.into(a, y); state.into(b, h)
            for (i in 0 until size) {
                val r = sigmoid(a[i] + b[i]); val z = sigmoid(a[size + i] + b[size + i]); val n = tanh(a[2 * size + i] + r * b[2 * size + i])
                h[i] = (1 - z) * n + z * h[i]
            }
            y.copyInto(both); h.copyInto(both, size); tell.into(out, both)
            for (i in out.indices) { val v = 5 * out[i]; out[i] = (if (v > 30) v else ln(1 + exp(v))) * 4 }
            return out
        }
        private fun sigmoid(v: Float) = 1 / (1 + exp(-v))
    }

    companion object { const val FILE = "sound/highs.json" }
}

/**
 * Gives songs their highs back while they play. Nothing of the song itself is changed: what lies some kilohertz lower is copied up, as loud as [HighsModel]
 * says that it was. A song which lacks nothing stays as it is.
 */
@OptIn(UnstableApi::class)
internal class HighsSound(private val model: () -> HighsModel?, private val on: () -> Boolean) : BaseAudioProcessor() {
    private var worker: Worker? = null
    private var channels = 2
    private var tail: ByteBuffer? = null
    /** The player says again and again that nothing more will come, until this is empty. */
    private var over = false

    override fun onConfigure(format: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat =
        if (format.encoding == C.ENCODING_PCM_16BIT && format.channelCount in 1..2 && format.sampleRate in 44100..48000) format else AudioProcessor.AudioFormat.NOT_SET

    override fun onFlush() { channels = inputAudioFormat.channelCount.coerceAtLeast(1); worker = Worker(inputAudioFormat.sampleRate, channels, model, on); tail = null; over = false }
    override fun onReset() { worker = null; tail = null; over = false }

    override fun queueInput(input: ByteBuffer) {
        if (!input.hasRemaining()) return
        val worker = worker!!; val frames = input.remaining() / 2 / channels
        // The sound itself is not late: what is held back here comes with the next piece, and the rest at the end.
        val output = replaceOutputBuffer(worker.ready(frames) * 2 * channels)
        repeat(frames) { worker.next(if (channels == 2) input.short.toFloat() to2 input.short.toFloat() else input.short.toFloat() to2 0f, output) }
        output.flip()
    }

    override fun onQueueEndOfStream() {
        if (over) return
        over = true
        tail = worker?.takeIf { it.held > 0 }?.let { w -> ByteBuffer.allocate(w.held * 2 * channels).order(java.nio.ByteOrder.nativeOrder()).also { w.finish(it); it.flip() } }
    }

    override fun getOutput(): ByteBuffer {
        val rest = tail
        if (rest != null && super.isEnded()) { tail = null; replaceOutputBuffer(rest.remaining()).put(rest).flip() }
        return super.getOutput()
    }

    override fun isEnded() = super.isEnded() && tail == null

    private infix fun Float.to2(other: Float) = (toRawBits().toLong() shl 32) or (other.toRawBits().toLong() and 0xffffffffL)

    /** The work for one song from one place on. */
    internal class Worker(rate: Int, private val channels: Int, private val model: () -> HighsModel?, private val on: () -> Boolean) {
        private val edges = IntArray(EDGES.size) { round(EDGES[it] * SIZE / rate).toInt() }
        private val window = FloatArray(SIZE) { (.5 - .5 * cos(2 * PI * it / SIZE)).toFloat() }
        private val back = (HOP / window.sumOf { (it * it).toDouble() }).toFloat()
        private val fft = Fft(SIZE)
        /** The sound which is not given away yet, both channels, and what is added to it. */
        private val sound = Array(2) { FloatArray(HELD) }
        private val added = Array(2) { FloatArray(HELD) }
        private var came = 0L
        private var gave = 0L
        private var frame = 0L
        /** The spectra of the last frames: the network needs to hear a little ahead. */
        private class Heard { val re = FloatArray(SIZE); val im = FloatArray(SIZE); val power = FloatArray(BANDS) }
        private val heard = Array(AHEAD + 1) { Heard() }
        private var listening: HighsModel.Listening? = null
        private var known = 0
        private val slow = FloatArray(BANDS)
        private val usual = FloatArray(HIGH)
        private val seen = FloatArray(BANDS * 2)
        private val re = FloatArray(SIZE); private val im = FloatArray(SIZE)
        /** Samples which came and are not given away yet. */
        var held = 0; private set

        /** How many samples come out when [frames] go in. */
        fun ready(frames: Int): Int = (finished(came + frames) - gave).coerceAtLeast(0).toInt()
        /** Up to where the sound is done once [until] samples have come. */
        private fun finished(until: Long): Long = if (until < SIZE) 0 else ((until - SIZE) / HOP - AHEAD + 1).coerceAtLeast(0) * HOP

        fun next(sample: Long, output: ByteBuffer) {
            val at = (came++ % HELD).toInt()
            sound[0][at] = Float.fromBits((sample ushr 32).toInt()); sound[1][at] = Float.fromBits(sample.toInt())
            held++
            if (came >= SIZE && (came - SIZE) % HOP == 0L) { analyse(); give(finished(came), output) }
        }

        fun finish(output: ByteBuffer) = give(came, output)

        private fun give(until: Long, output: ByteBuffer) {
            while (gave < until) {
                val at = (gave++ % HELD).toInt()
                for (c in 0 until channels) { val more = added[c][at]; output.putShort(if (more == 0f) sound[c][at].toInt().toShort() else EffectSound.soft(sound[c][at] + more)) }
                added[0][at] = 0f; added[1][at] = 0f; held--
            }
        }

        private fun analyse() {
            val number = frame++
            val network = if (on()) model() else null
            if (network == null) { listening = null; known = 0; return }
            val listener = listening ?: network.Listening().also { listening = it; known = 0; slow.fill(0f); usual.fill(0f) }
            val now = heard[(number % heard.size).toInt()]
            val from = came - SIZE
            // Left as the real and right as the imaginary part: one transform for both.
            for (i in 0 until SIZE) { val at = ((from + i) % HELD).toInt(); now.re[i] = sound[0][at] / 32768f * window[i]; now.im[i] = (if (channels == 2) sound[1][at] else sound[0][at]) / 32768f * window[i] }
            fft.go(now.re, now.im)
            known++
            var level = 0f
            for (b in 0 until BANDS) {
                val a = edges[b]; val e = max(a + 1, edges[b + 1]); var sum = 0f
                // The sum of the powers of both channels is that of the two mirrored places of the common spectrum.
                for (k in a until e) { val m = (SIZE - k) % SIZE; sum += (now.re[k] * now.re[k] + now.im[k] * now.im[k] + now.re[m] * now.re[m] + now.im[m] * now.im[m]) / 4 }
                now.power[b] = sum / (e - a)
                val loud = 10 * log10(now.power[b] + 1e-9f)
                slow[b] += (loud - slow[b]) * max(1f / known, 1f / MEMORY)
                seen[b] = loud
                if (b < LOW) level += slow[b] / LOW
            }
            for (b in 0 until BANDS) { seen[BANDS + b] = (slow[b] - level).coerceIn(-80f, 40f) / 20; seen[b] = (seen[b] - level).coerceIn(-80f, 40f) / 20 }
            val lack = listener.next(seen)
            if (known > AHEAD) mend(heard[((number - AHEAD) % heard.size).toInt()], lack, from - AHEAD * HOP)
        }

        private fun mend(then: Heard, lack: FloatArray, from: Long) {
            val keep = max(1f / (known - AHEAD), 1f / MEMORY)
            for (b in 0 until HIGH) usual[b] += (lack[b] - usual[b]) * keep
            // Above this place the codec has left nothing.
            val dead = usual.indexOfFirst { it > 8 }; val top = if (dead >= 0) edges[LOW + dead] else edges.last()
            var any = false
            fun loud(b: Int) = 10 * log10(then.power[LOW + b] + 1e-9f) + lack[b]
            re.fill(0f); im.fill(0f)
            for (b in 0 until HIGH) {
                if (lack[b] < LEAST) continue
                // Half way to the neighbours: a single band may be mistaken, and too loud is worse than too quiet.
                val more = loud(b) / 2 + (loud(max(b - 1, 0)) + loud(minOf(b + 1, HIGH - 1))) / 4 - (loud(b) - lack[b])
                if (more < 1) continue
                val a = edges[LOW + b]; val e = edges[LOW + b + 1]; var have = 0f
                fun source(j: Int) = j - SHIFT * max(1, ceil((j - top + 1) / SHIFT.toDouble()).toInt())
                for (j in a until e) { val k = source(j); val m = SIZE - k; have += (then.re[k] * then.re[k] + then.im[k] * then.im[k] + then.re[m] * then.re[m] + then.im[m] * then.im[m]) / 4 }
                have = have / (e - a) + 1e-12f
                val gain = minOf(sqrt(then.power[LOW + b] * (10f.pow(more / 10) - 1) / have), MOST)
                for (j in a until e) { val k = source(j); re[j] = then.re[k] * gain; im[j] = then.im[k] * gain; re[SIZE - j] = then.re[SIZE - k] * gain; im[SIZE - j] = then.im[SIZE - k] * gain }
                any = true
            }
            if (!any) return
            // Backwards: the conjugate, there, and the conjugate again.
            for (i in 0 until SIZE) im[i] = -im[i]
            fft.go(re, im)
            for (i in 0 until SIZE) { val at = ((from + i) % HELD).toInt(); if (from + i < gave) continue; val w = window[i] * back / SIZE * 32768f; added[0][at] += re[i] * w; added[1][at] -= im[i] * w }
        }
    }

    internal companion object {
        const val SIZE = 1024
        const val HOP = 256
        const val AHEAD = 3
        /** Bins, about 4 kHz. A multiple of SIZE / HOP: only then the copy is in step with itself. */
        const val SHIFT = 92
        const val LOW = 12
        const val HIGH = 32
        const val BANDS = LOW + HIGH
        const val LEAST = 3f
        /** No copy is louder than this part of what it is copied from. */
        const val MOST = .7f
        const val MEMORY = 350f
        private const val HELD = SIZE * 4
        val EDGES = doubleArrayOf(0.0, 150.0, 300.0, 500.0, 750.0, 1000.0, 1300.0, 1700.0, 2100.0, 2500.0, 3000.0, 3500.0) + DoubleArray(HIGH + 1) { 4000.0 + it * 500 }
    }
}
