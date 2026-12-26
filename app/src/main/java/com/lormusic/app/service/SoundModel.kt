package com.lormusic.app.service

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import java.nio.FloatBuffer
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.round
import kotlin.math.sin

/** What [SoundModel] hears at. */
internal const val WIDE = 22050
private const val HOP = 441
private const val SIZE = 1024
private const val MELS = 128
/** Milliseconds between two values of [Sounds.beat], and between two of [Sounds.voice]. */
internal const val FRAME_MS = 20.0
internal const val VOICE_MS = 160.0
/** As much as Beat This! was made for, and how much of it at both ends is not to be relied on. */
private const val WINDOW = 1500
private const val BORDER = 6

/**
 * What the network says of a piece of music.
 * @property beat how likely a beat is in every [FRAME_MS], as logits, and @property down the first beat of a bar.
 * @property voice how likely someone sings in every [VOICE_MS], 0 to 1.
 * @property style numbers which are alike for songs which sound alike. @property mood energy, happiness and how well one can dance to it, about 0 to 1.
 */
internal class Sounds(val beat: FloatArray, val down: FloatArray, val voice: FloatArray, val style: FloatArray, val mood: FloatArray)

/**
 * The ears of mixingbyakezhan, one network: beats and bars are Beat This! (small), and next to it a part which learned from HT-Demucs and Silero
 * where someone sings, from MERT v2 what sounds alike, and from Qwen2-Audio the mood. See tools/automix/ears.py.
 */
internal class SoundModel(bytes: ByteArray) : AutoCloseable {
    private val environment = OrtEnvironment.getEnvironment()
    private val session: OrtSession = OrtSession.SessionOptions().use { it.setIntraOpNumThreads(2); environment.createSession(bytes, it) }

    /** @param sound at [WIDE] samples a second. */
    fun hear(sound: FloatArray): Sounds? = if (closed) null else hear(sound, melOf(sound))
    /** @param sheet what [melOf] makes of it. */
    @Synchronized fun hear(sound: FloatArray, sheet: FloatArray): Sounds? {
        if (closed || sound.isEmpty()) return null
        val frames = sheet.size / MELS
        if (frames < 100) return null
        val beat = FloatArray(frames) { -9f }; val down = FloatArray(frames) { -9f }; val voice = FloatArray((frames / 8).coerceAtLeast(1))
        var style: FloatArray? = null; var mood: FloatArray? = null; var weight = 0f
        // Windows begin at a whole step of the voice, up to seven frames earlier.
        val step = WINDOW - 2 * BORDER - 8
        var from = 0
        while (from < frames) {
            // The last window begins earlier rather than being short.
            val left = minOf(from - BORDER, frames - WINDOW).coerceAtLeast(0) / 8 * 8
            val part = FloatArray(WINDOW * MELS)
            sheet.copyInto(part, 0, left * MELS, minOf(sheet.size, (left + WINDOW) * MELS))
            val share = minOf(WINDOW, frames - left) / WINDOW.toFloat()
            OnnxTensor.createTensor(environment, FloatBuffer.wrap(part), longArrayOf(1, WINDOW.toLong(), MELS.toLong())).use { input ->
                session.run(mapOf("input_spectrogram" to input)).use { said ->
                    fun row(name: String) = (said.get(name).get() as OnnxTensor).floatBuffer.let { b -> FloatArray(b.remaining()) { b.get() } }
                    val b = row("beat"); val d = row("downbeat"); val v = row("voice")
                    for (i in from until minOf(from + step, frames, left + WINDOW)) { beat[i] = b[i - left]; down[i] = d[i - left] }
                    for (i in from / 8 until minOf(voice.size, (left + WINDOW) / 8)) voice[i] = v[i - left / 8]
                    val s = row("style"); val m = row("mood")
                    style = FloatArray(s.size) { (style?.get(it) ?: 0f) + s[it] * share }; mood = FloatArray(m.size) { (mood?.get(it) ?: 0f) + m[it] * share }
                    weight += share
                }
            }
            if (left + WINDOW >= frames) break
            from += step
        }
        val size = kotlin.math.sqrt(style!!.sumOf { (it * it).toDouble() }).toFloat() + 1e-9f
        return Sounds(beat, down, voice, FloatArray(style!!.size) { style!![it] / size }, FloatArray(mood!!.size) { mood!![it] / weight })
    }

    private var closed = false

    /** Waits until nothing is being heard: closing a network while it works brings the app down. */
    @Synchronized override fun close() { if (!closed) { closed = true; session.close() } }

    companion object { const val FILE = "automix/mixingbyakezhan.onnx" }
}

/** Brings sound of any [rate] to [to] samples a second, a little at a time. */
internal class Narrow(rate: Int, private val most: Int, to: Int = WIDE) {
    val sound = FloatArray(most); var size = 0; private set
    private val step = rate.toDouble() / to
    private val half = (16 * max(1.0, step)).toInt()
    private val last = FloatArray(Integer.highestOneBit(4 * half + 2) * 2)
    private var count = 0L
    // Every place between two samples in 64 steps.
    private val kernels = Array(65) { phase ->
        val cut = minOf(1.0, 1 / step) * .92
        val k = DoubleArray(2 * half) { i ->
            val t = i - half + 1 - phase / 64.0
            val x = PI * t * cut
            (if (abs(x) < 1e-9) 1.0 else sin(x) / x) * (.5 + .5 * cos(PI * (t / (half + 1)).coerceIn(-1.0, 1.0)))
        }
        val sum = k.sum(); FloatArray(k.size) { (k[it] / sum).toFloat() }
    }

    fun hear(value: Float) {
        last[(count and (last.size - 1).toLong()).toInt()] = value
        count++
        while (size < most) {
            val at = size * step; val whole = at.toLong()
            if (whole + half >= count) return
            val kernel = kernels[round((at - whole) * 64).toInt()]
            var sum = 0f
            for (i in kernel.indices) { val place = whole - half + 1 + i; if (place >= 0) sum += kernel[i] * last[(place and (last.size - 1).toLong()).toInt()] }
            sound[size++] = sum
        }
    }
}

private val window = FloatArray(SIZE) { (.5 - .5 * cos(2 * PI * it / SIZE)).toFloat() }

/** The triangles of the mel scale of Slaney from 30 to 11000 Hz: the first bin of each and its weights. */
private val triangles: List<Pair<Int, FloatArray>> = run {
    fun mel(f: Double) = if (f < 1000) f * 3 / 200 else 15 + ln(f / 1000) / (ln(6.4) / 27)
    fun hertz(m: Double) = if (m < 15) m * 200 / 3 else 1000 * exp((m - 15) * (ln(6.4) / 27))
    val low = mel(30.0); val high = mel(11000.0)
    val at = DoubleArray(MELS + 2) { hertz(low + (high - low) * it / (MELS + 1)) }
    List(MELS) { m ->
        val weights = FloatArray(SIZE / 2 + 1) { bin -> val f = bin * WIDE.toDouble() / SIZE
            max(0.0, minOf((f - at[m]) / (at[m + 1] - at[m]), (at[m + 2] - f) / (at[m + 2] - at[m + 1]))).toFloat() }
        val first = weights.indexOfFirst { it > 0 }.coerceAtLeast(0); val end = weights.indexOfLast { it > 0 } + 1
        first to weights.copyOfRange(first, max(first, end))
    }
}

/** The spectrogram Beat This! expects: a row of [MELS] numbers for every [FRAME_MS]. */
internal fun melOf(sound: FloatArray): FloatArray {
    val frames = if (sound.isEmpty()) 0 else 1 + sound.size / HOP
    val result = FloatArray(frames * MELS)
    val re = DoubleArray(SIZE); val im = DoubleArray(SIZE)
    // Two frames at once: one as the real part, one as the imaginary.
    for (pair in 0 until (frames + 1) / 2) {
        for (i in 0 until SIZE) {
            val a = 2 * pair * HOP - SIZE / 2 + i; val b = a + HOP
            re[i] = if (a in sound.indices) (sound[a] * window[i]).toDouble() else 0.0
            im[i] = if (b in sound.indices) (sound[b] * window[i]).toDouble() else 0.0
        }
        transform(re, im)
        for (second in 0..1) {
            val frame = 2 * pair + second
            if (frame >= frames) break
            for (m in 0 until MELS) {
                val (first, weights) = triangles[m]; var sum = 0.0
                for (k in weights.indices) {
                    val bin = first + k; val mirror = (SIZE - bin) % SIZE
                    val r = if (second == 0) re[bin] + re[mirror] else im[bin] + im[mirror]
                    val q = if (second == 0) im[bin] - im[mirror] else re[mirror] - re[bin]
                    sum += weights[k] * hypot(r, q) / 2
                }
                result[frame * MELS + m] = ln(1 + 1000 * sum / 32).toFloat()
            }
        }
    }
    return result
}

/** Where the beats are: @property bar a first beat of a bar, @property even how evenly they come, 0 to 1. @property sure how certain the first beat is. */
internal class Pulse(val period: Double, val bar: Double, val even: Double, val sure: Double)

/** The times of the peaks of [logits] in milliseconds from their beginning, more exact than a frame. */
internal fun peaksOf(logits: FloatArray, least: Float = 0f): DoubleArray {
    val result = ArrayList<Double>()
    for (i in 1 until logits.size - 1) if (logits[i] > least && logits[i] >= logits[i - 1] && logits[i] > logits[i + 1]) {
        // As in Beat This!: only the highest within 60 ms counts.
        if ((maxOf(0, i - 3)..minOf(logits.size - 1, i + 3)).any { logits[it] > logits[i] || it < i && logits[it] == logits[i] && i - it > 1 }) continue
        fun p(k: Int) = 1 / (1 + exp(-logits[k].toDouble()))
        val sum = p(i - 1) + p(i) + p(i + 1)
        result += (i + (p(i + 1) - p(i - 1)) / sum) * FRAME_MS
    }
    return result.toDoubleArray()
}

/** Finds the even pulse in the beats between [from] and [to] milliseconds, or null when they come unevenly: then nothing can be laid over them for long. */
internal fun pulseOf(sounds: Sounds, from: Double, to: Double): Pulse? {
    val beats = peaksOf(sounds.beat).filter { it in from..to }
    if (beats.size < 16) return null
    val gaps = beats.zipWithNext { a, b -> b - a }.sorted()
    val usual = gaps[gaps.size / 2]
    if (usual !in 270.0..1200.0) return null
    fun turn(period: Double): Pair<Double, Double> {
        var re = 0.0; var im = 0.0
        for (t in beats) { val a = 2 * PI * (t - from) / period; re += cos(a); im += sin(a) }
        return hypot(re, im) / beats.size to kotlin.math.atan2(im, re)
    }
    var period = usual
    // A wrong tempo falls apart over the whole length, so the steps are small.
    for ((count, step) in listOf(80 to .0005, 10 to .00005, 10 to .000005)) period = (-count..count).map { period * (1 + it * step) }.maxByOrNull { turn(it).first }!!
    val (even, angle) = turn(period)
    // Most beats of the piece have to be there.
    if (even < .8 || beats.size * period < (to - from) * .6) return null
    val first = from + angle / (2 * PI) * period
    val bars = DoubleArray(4); val counts = IntArray(4)
    var k = 0
    while (true) {
        val t = first + k * period
        if (t > to) break
        val at = round(t / FRAME_MS).toInt()
        if (t >= from && at < sounds.down.size) {
            var top = 0.0; for (i in (at - 2).coerceAtLeast(0)..minOf(at + 2, sounds.down.size - 1)) top = max(top, 1 / (1 + exp(-sounds.down[i].toDouble())))
            bars[k % 4] += top; counts[k % 4]++
        }
        k++
    }
    for (i in 0..3) bars[i] /= counts[i].coerceAtLeast(1).toDouble()
    val best = bars.indices.maxByOrNull { bars[it] }!!
    return Pulse(period, first + best * period, even, bars[best] / (bars.sum() + .15))
}
