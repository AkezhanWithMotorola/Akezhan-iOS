package com.lormusic.app.service

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.SonicAudioProcessor
import androidx.media3.common.util.UnstableApi
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tanh

/** Samples a second of everything the radio makes. */
internal const val STUDIO = 44100

/** A piece of stereo sound at [STUDIO] samples a second. One channel twice is the middle. */
internal class Sound(val left: FloatArray, val right: FloatArray = left) {
    constructor(length: Int) : this(FloatArray(length), FloatArray(length))
    val size get() = left.size
    val ms get() = size * 1000.0 / STUDIO
    val sides get() = listOf(left, right)

    fun loudness(): Double { var sum = 0.0; var count = 0; for (i in 0 until size) { val v = (left[i] + right[i]) / 2; if (abs(v) > .004f) { sum += v * v; count++ } }; return sqrt(sum / count.coerceAtLeast(1)) }
    /** The last moment which is louder than [level], in milliseconds. */
    fun until(level: Double): Double {
        val step = STUDIO / 20; var i = size / step - 1
        while (i >= 0) { var sum = 0.0; for (j in i * step until (i + 1) * step) sum += left[j].toDouble() * left[j] + right[j] * right[j]; if (sqrt(sum / step / 2) > level) return (i + 1) * 50.0; i-- }
        return 0.0
    }
    fun part(from: Double, to: Double = ms) = Sound(cut(left, from, to), cut(right, from, to))
    private fun cut(x: FloatArray, from: Double, to: Double): FloatArray { val a = at(from).coerceIn(0, x.size); return x.copyOfRange(a, at(to).coerceIn(a, x.size)) }

    /** Goes in and out softly. */
    fun faded(into: Double, out: Double): Sound {
        val a = at(into).coerceAtLeast(1); val b = at(out).coerceAtLeast(1)
        fun f(x: FloatArray) = FloatArray(x.size) { x[it] * minOf(1f, it / a.toFloat(), (x.size - 1 - it) / b.toFloat()) }
        return Sound(f(left), f(right))
    }
    fun backwards() = Sound(left.reversedArray(), right.reversedArray())
    companion object { fun at(ms: Double) = (ms * STUDIO / 1000).toInt() }
}

/** Where sounds are laid on each other. It grows when it is too short. */
internal class Reel(length: Double) {
    private var left = FloatArray(Sound.at(length)); private var right = FloatArray(left.size)
    val ms get() = left.size * 1000.0 / STUDIO
    /** What lies on it, as it is. */
    val raw get() = left to right

    /** Lays [sound] at [at] milliseconds. @param pan -1 is left and 1 right. */
    fun put(sound: Sound, at: Double, gain: Double = 1.0, pan: Double = 0.0) {
        val from = Sound.at(at)
        if (from + sound.size > left.size) { left = left.copyOf(from + sound.size); right = right.copyOf(left.size) }
        val l = (gain * minOf(1.0, 1 - pan)).toFloat(); val r = (gain * minOf(1.0, 1 + pan)).toFloat()
        for (i in maxOf(0, -from) until sound.size) { left[from + i] += sound.left[i] * l; right[from + i] += sound.right[i] * r }
    }

    /** Makes everything which lies here already quieter while [voice] speaks: [depth] is what is left of it. */
    fun duck(voice: Sound, at: Double, depth: Double) {
        val from = Sound.at(at); val step = STUDIO / 200
        val down = exp(-5.0 / 35); val up = exp(-5.0 / 320); var open = 1.0
        // It goes down shortly before the first word, and it does not pump between two words.
        val ahead = 10; val blocks = voice.size / step
        val loud = BooleanArray(blocks + 1) { b -> var top = 0f; for (i in b * step until minOf(voice.size, (b + 1) * step)) top = max(top, abs(voice.left[i])); top > .02f }
        for (b in -ahead..blocks + 260) {
            val speaks = (b..b + ahead).any { it in loud.indices && loud[it] } || (b - 24..b).any { it in loud.indices && loud[it] }
            val to = if (speaks) depth else 1.0; val last = open
            open = to + (open - to) * (if (to < open) down else up)
            for (i in 0 until step) { val k = from + b * step + i; if (k !in left.indices) continue; val g = (last + (open - last) * i / step).toFloat(); left[k] *= g; right[k] *= g }
        }
    }

    private fun soft(x: Float): Float { val a = abs(x); return if (a < .7f) x else (if (x > 0) 1 else -1) * (.7f + .27f * tanh((a - .7f) / .27f)) }

    /** The same as [mixed], cut to [length] and faded, for a long reel: nothing of it lies in the memory twice. The reel is empty afterwards. */
    fun finished(length: Double, into: Double, out: Double): Sound {
        val size = Sound.at(length).coerceAtMost(left.size); val a = Sound.at(into).coerceAtLeast(1).toFloat(); val b = Sound.at(out).coerceAtLeast(1).toFloat()
        fun ready(x: FloatArray): FloatArray { for (i in 0 until size) x[i] = soft(x[i]) * minOf(1f, i / a, (size - 1 - i) / b); return if (x.size == size) x else x.copyOf(size) }
        val l = ready(left); left = FloatArray(0); val r = ready(right); right = FloatArray(0)
        return Sound(l, r)
    }

    /** All of it, never louder than a record may be. */
    fun mixed(): Sound {
        return Sound(FloatArray(left.size) { soft(left[it]) }, FloatArray(left.size) { soft(right[it]) })
    }
}

/** Two channels of 16 bits. */
internal fun Sound.write(file: File) {
    file.parentFile?.mkdirs()
    // Whoever still plays the old one keeps it.
    file.delete()
    RandomAccessFile(file, "rw").use { out ->
        val head = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN)
        head.put("RIFF".toByteArray()).putInt(36 + size * 4).put("WAVEfmt ".toByteArray()).putInt(16).putShort(1).putShort(2).putInt(STUDIO).putInt(STUDIO * 4).putShort(4).putShort(16).put("data".toByteArray()).putInt(size * 4)
        out.write(head.array())
        val block = ByteBuffer.allocate(16384).order(ByteOrder.LITTLE_ENDIAN); var i = 0
        while (i < size) {
            block.clear()
            while (i < size && block.hasRemaining()) { block.putShort((left[i].coerceIn(-1f, 1f) * 32767).toInt().toShort()); block.putShort((right[i].coerceIn(-1f, 1f) * 32767).toInt().toShort()); i++ }
            out.write(block.array(), 0, block.position())
        }
    }
}

/** Keeps both channels of what it hears, up to [seconds]. */
internal class Record(private val rate: Int, seconds: Double) : Listener {
    private val most = (seconds * STUDIO).toInt()
    // Most music has the right rate already.
    private val same = rate == STUDIO
    private val left = if (same) null else Narrow(rate, most, STUDIO); private val right = if (same) null else Narrow(rate, most, STUDIO)
    private val plain = if (same) Array(2) { FloatArray(most) } else null
    private var count = 0
    override val full get() = if (same) count >= most else left!!.size >= most
    override fun hear(value: Double) = hear(value, value)
    override fun hear(left: Double, right: Double) {
        if (full) return
        if (plain != null) { plain[0][count] = left.toFloat(); plain[1][count] = right.toFloat(); count++ } else { this.left!!.hear(left.toFloat()); this.right!!.hear(right.toFloat()) }
    }
    val sound get() = if (plain != null) Sound(plain[0].copyOf(count), plain[1].copyOf(count)) else Sound(left!!.sound.copyOf(left.size), right!!.sound.copyOf(right.size))
}

/** One channel at [rate] samples a second as [Sound]. */
internal fun wide(voice: FloatArray, rate: Int): Sound {
    if (rate == STUDIO) return Sound(voice)
    val to = Narrow(rate, (voice.size.toLong() * STUDIO / rate).toInt(), STUDIO)
    for (x in voice) to.hear(x)
    repeat(40) { to.hear(0f) }
    return Sound(to.sound.copyOf(to.size))
}

/** The same sound [speed] times as fast and [pitch] times as high. */
@OptIn(UnstableApi::class)
internal fun Sound.stretched(speed: Double, pitch: Double = 1.0): Sound {
    if (abs(speed - 1) < .002 && abs(pitch - 1) < .002) return this
    val sonic = SonicAudioProcessor()
    sonic.configure(AudioProcessor.AudioFormat(STUDIO, 2, C.ENCODING_PCM_16BIT))
    sonic.setSpeed(speed.toFloat()); sonic.setPitch(pitch.toFloat()); sonic.flush()
    val expected = (size / speed).toInt(); val l = FloatArray(expected); val r = FloatArray(expected); var n = 0
    fun take() { while (true) { val out = sonic.output; if (!out.hasRemaining()) break; val s = out.order(ByteOrder.nativeOrder()).asShortBuffer(); while (s.remaining() >= 2) { val a = s.get() / 32768f; val b = s.get() / 32768f; if (n < expected) { l[n] = a; r[n] = b; n++ } }; out.position(out.limit()) } }
    var i = 0
    while (i < size) {
        val count = minOf(8192, size - i); val block = ByteBuffer.allocateDirect(count * 4).order(ByteOrder.nativeOrder())
        repeat(count) { block.putShort((left[i].coerceIn(-1f, 1f) * 32767).toInt().toShort()); block.putShort((right[i].coerceIn(-1f, 1f) * 32767).toInt().toShort()); i++ }
        block.flip(); sonic.queueInput(block); take()
    }
    sonic.queueEndOfStream(); take()
    return Sound(l, r)
}

/** What a voice may go through. tools/radio/effects.py does the same when it teaches [EffectModel]. */
internal enum class VoiceEffect {
    /** A small room, so that nobody hears that it was made without one. */ ROOM,
    /** A great hall. */ HALL,
    /** One quick repeat, as at a stadium. */ SLAP,
    /** The words come back on every beat, from the left and the right in turns. */ ECHO,
    /** The same three sixteenths apart: it runs across the beat. */ DOTTED,
    /** Only the last word comes back, again and again. */ THROW,
    /** Begins like from a telephone and then opens. */ PHONE,
    /** Three of them who speak at once. */ DOUBLE,
    /** The first sound stumbles on the beat, then it speaks on. */ STUTTER,
    /** A second voice an octave below. */ DEEP
}

/** Lays effects on a voice. All of it is calculated once, before it is heard. */
internal object VoiceEffects {
    /**
     * [voice] with [effect]. @param beat how long a beat of the music is, in milliseconds. @param wet how strong, 1 is usual.
     * Returns the sound and how much later the voice begins in it, in milliseconds.
     */
    fun on(voice: Sound, effect: VoiceEffect, beat: Double, wet: Double = 1.0): Pair<Sound, Double> {
        val pulse = within(beat)
        fun with(tail: Double, vararg parts: Pair<Sound, Double>): Sound { val reel = Reel(voice.ms + tail); for ((part, gain) in parts) reel.put(part, 0.0, gain); return Sound(reel.raw.first, reel.raw.second) }
        return when (effect) {
            VoiceEffect.ROOM -> with(500.0, voice to 1.0, reverb(voice, .7, 5200.0) to .16 * wet) to 0.0
            VoiceEffect.HALL -> with(2600.0, voice to 1.0, reverb(voice, 2.4, 3800.0) to .34 * wet) to 0.0
            VoiceEffect.SLAP -> with(900.0, voice to 1.0, delay(voice, minOf(pulse / 4, 130.0), .22, 3600.0) to .42 * wet, reverb(voice, .8, 4500.0) to .10 * wet) to 0.0
            VoiceEffect.ECHO -> with(pulse * 5, voice to 1.0, delay(voice, pulse, .45, 2900.0) to .36 * wet, reverb(voice, 1.4, 4000.0) to .10 * wet) to 0.0
            VoiceEffect.DOTTED -> with(pulse * 4.5, voice to 1.0, delay(voice, pulse * .75, .5, 3100.0) to .36 * wet, reverb(voice, 1.2, 4000.0) to .08 * wet) to 0.0
            VoiceEffect.THROW -> with(pulse * 7, voice to 1.0, delay(last(voice), pulse, .66, 2700.0) to .62 * wet, reverb(voice, 1.0, 4300.0) to .12 * wet) to 0.0
            VoiceEffect.PHONE -> with(900.0, phone(voice, wet) to 1.0, reverb(voice, .9, 4400.0) to .12 * wet) to 0.0
            VoiceEffect.DOUBLE -> with(900.0, voice to .86, double(voice) to .55 * wet, reverb(voice, 1.0, 4600.0) to .14 * wet) to 0.0
            VoiceEffect.STUTTER -> stutter(voice, pulse).let { (sound, late) -> Reel(sound.ms + 900).run { put(sound, 0.0); put(reverb(sound, .9, 4400.0), 0.0, .14 * wet); Sound(raw.first, raw.second) } to late }
            VoiceEffect.DEEP -> with(1500.0, voice to .9, voice.stretched(1.0, .5) to .5 * wet, reverb(voice, 1.5, 3000.0) to .2 * wet) to 0.0
        }
    }

    /** A beat between 330 and 660 milliseconds: a slower one is halved, a quicker one doubled. */
    fun within(beat: Double): Double { var b = beat.coerceIn(100.0, 4000.0); while (b > 660) b /= 2; while (b < 330) b *= 2; return b }

    private val COMBS = intArrayOf(1116, 1188, 1277, 1356, 1422, 1491, 1557, 1617)
    private val PASSES = intArrayOf(556, 441, 341, 225)

    /** The room alone, without the voice: Schroeder and Moorer's way, as in Freeverb. @param seconds until it is gone. @param bright what is above it fades sooner. */
    fun reverb(voice: Sound, seconds: Double, bright: Double): Sound {
        val size = voice.size + (seconds * STUDIO).toInt(); val wait = STUDIO * 18 / 1000
        val damp = exp(-2 * PI * bright / STUDIO).toFloat()
        val sides = List(2) { side ->
            val out = FloatArray(size); val x = voice.sides[side]
            for (c in COMBS) {
                val length = c + side * 23; val line = FloatArray(length); var at = 0; var low = 0f
                val back = Math.pow(10.0, -3.0 * length / STUDIO / seconds).toFloat()
                for (i in 0 until size) {
                    val old = line[at]; out[i] += old
                    low = old * (1 - damp) + low * damp
                    val from = i - wait
                    line[at] = (if (from in x.indices) x[from] else 0f) + low * back
                    if (++at == length) at = 0
                }
            }
            for (p in PASSES) {
                val length = p + side * 23; val line = FloatArray(length); var at = 0
                for (i in 0 until size) { val old = line[at]; val into = out[i]; out[i] = old - into; line[at] = into + old * .5f; if (++at == length) at = 0 }
            }
            // The lows of a voice only make a room muddy.
            pass(out, 240.0, true); out
        }
        // As loud as the voice itself, whatever the room is like: what is asked for is what is heard.
        val gain = (voice.loudness() / Sound(sides[0], sides[1]).loudness().coerceAtLeast(1e-6)).toFloat().coerceAtMost(8f)
        for (side in sides) for (i in side.indices) side[i] *= gain
        return Sound(sides[0], sides[1])
    }

    /** The repeats alone, from side to side. @param feedback how much of every repeat is left in the next one. */
    fun delay(voice: Sound, ms: Double, feedback: Double, bright: Double): Sound {
        val gap = Sound.at(ms).coerceAtLeast(1); var times = 1; var left = feedback; while (left > .02 && times < 9) { times++; left *= feedback }
        val size = voice.size + gap * times; val sides = List(2) { FloatArray(size) }
        var now = FloatArray(voice.size) { (voice.left[it] + voice.right[it]) / 2 }; var gain = 1f
        for (n in 1..times) {
            // Every repeat is thinner and darker than the one before.
            now = now.copyOf(); pass(now, bright, false); pass(now, 260.0, true)
            val near = if (n % 2 == 1) 0 else 1
            for (i in now.indices) { sides[near][gap * n + i] += now[i] * gain; sides[1 - near][gap * n + i] += now[i] * gain * .35f }
            gain *= feedback.toFloat()
        }
        return Sound(sides[0], sides[1])
    }

    /** The last word of [voice] alone, or its last half second when it has none. */
    fun last(voice: Sound): Sound {
        val step = STUDIO / 100; val blocks = voice.size / step
        val loud = FloatArray(blocks) { b -> var s = 0f; for (i in b * step until (b + 1) * step) s += voice.left[i] * voice.left[i]; sqrt(s / step) }
        val top = loud.maxOrNull() ?: return voice; val end = loud.indexOfLast { it > top * .08f }.coerceAtLeast(0)
        // The quietest moment between a quarter of a second and a second before the end is the gap in front of the last word.
        val from = (end - 95).coerceAtLeast(0); val to = (end - 28).coerceAtLeast(0)
        val gap = (from..to).minByOrNull { loud[it] * (1 + .15f * abs(it - (end - 45)) / 50) } ?: 0
        val a = gap * step; val soft = STUDIO / 60
        fun f(x: FloatArray) = FloatArray(x.size) { if (it < a) 0f else x[it] * minOf(1f, (it - a) / soft.toFloat()) }
        return Sound(f(voice.left), f(voice.right))
    }

    /** The first half from a telephone, up to the pause which is the nearest to the middle; then as it is. */
    private fun phone(voice: Sound, wet: Double): Sound {
        val thin = voice.sides.map { x -> x.copyOf().also { y -> pass(y, 480.0, true); pass(y, 480.0, true); pass(y, 2900.0, false); pass(y, 2900.0, false); for (i in y.indices) y[i] = tanh(y[i] * 6f) * .22f } }
        val step = STUDIO / 50; val blocks = voice.size / step
        val middle = (blocks * 3 / 10..blocks * 6 / 10).minByOrNull { b -> var s = 0f; for (i in b * step until minOf(voice.size, (b + 2) * step)) s += abs(voice.left[i]); s } ?: 0
        val soft = STUDIO / 40f; val at = middle * step
        fun f(side: Int) = FloatArray(voice.size) { val open = ((it - at) / soft).coerceIn(0f, 1f).let { o -> 1 - (1 - o) * wet.toFloat().coerceAtMost(1f) }; voice.sides[side][it] * open + thin[side][it] * (1 - open) }
        return Sound(f(0), f(1))
    }

    /** Two more of the same, a little beside in time and height, left and right. */
    private fun double(voice: Sound): Sound {
        fun side(early: Double, turn: Double, rate: Double): FloatArray {
            val x = FloatArray(voice.size) { (voice.left[it] + voice.right[it]) / 2 }
            return FloatArray(x.size + STUDIO / 20) { i ->
                // A delay which slowly wanders bends the height of a voice.
                val at = i - (early + 2.2 * sin(2 * PI * rate * i / STUDIO + turn)) * STUDIO / 1000; val k = kotlin.math.floor(at).toInt(); val f = (at - k).toFloat()
                (if (k in x.indices) x[k] else 0f) * (1 - f) + (if (k + 1 in x.indices) x[k + 1] else 0f) * f
            }
        }
        return Sound(side(17.0, 0.0, .9), side(26.0, 2.1, .7))
    }

    /** The first sound three times in sixteenths, then all of it. */
    private fun stutter(voice: Sound, beat: Double): Pair<Sound, Double> {
        val start = voice.left.indexOfFirst { abs(it) > .03f }.coerceAtLeast(0) * 1000.0 / STUDIO; val step = beat / 4
        val piece = voice.part(start, start + step * .92).faded(2.0, 12.0); val late = step * 3 - start
        val reel = Reel(voice.ms + step * 3)
        for (n in 0..2) reel.put(piece, n * step, .7 + .1 * n, if (n % 2 == 0) -.35 else .35)
        reel.put(voice.part(start), step * 3)
        return Sound(reel.raw.first, reel.raw.second) to late
    }

    /** Cuts what is below [hz], or above it, 12 decibels an octave. */
    fun pass(x: FloatArray, hz: Double, high: Boolean) {
        val w = 2 * PI * hz / STUDIO; val a = sin(w) / 1.414; val c = cos(w); val n = 1 + a
        val b0 = (if (high) (1 + c) / 2 else (1 - c) / 2) / n; val b1 = (if (high) -(1 + c) else 1 - c) / n; val a1 = -2 * c / n; val a2 = (1 - a) / n
        var x1 = 0.0; var x2 = 0.0; var y1 = 0.0; var y2 = 0.0
        for (i in x.indices) { val now = x[i].toDouble(); val y = b0 * now + b1 * x1 + b0 * x2 - a1 * y1 - a2 * y2; x2 = x1; x1 = now; y2 = y1; y1 = y; x[i] = y.toFloat() }
    }
}

/**
 * Chooses the effect for a voice: a small network which learned on a computer which of them sounds best over which music (tools/radio/effects.py).
 * It gets tempo, key, style and mood of the song, what is said and how long that takes.
 */
internal class EffectModel(json: org.json.JSONObject) {
    /** What is said: the name of the station or a short call, a sentence of a host, or a greeting. */
    enum class Kind { CALL, LINE, GREETING }
    private class Layer(val weights: Array<FloatArray>, val bias: FloatArray)
    private fun org.json.JSONArray.row() = FloatArray(length()) { getDouble(it).toFloat() }
    private val layers = json.getJSONArray("layers").let { all -> List(all.length()) { all.getJSONObject(it).let { l -> Layer(l.getJSONArray("w").let { w -> Array(w.length()) { w.getJSONArray(it).row() } }, l.getJSONArray("b").row()) } } }
    private val styles = json.getInt("styles")

    /** How good each [VoiceEffect] is, higher is better. */
    fun judge(tone: TrackTone?, kind: Kind, seconds: Double): FloatArray {
        val style = tone?.style; val mood = tone?.mood
        var x = FloatArray(8 + styles)
        x[0] = (((tone?.bpm ?: 115.0) - 115) / 30).toFloat(); x[1] = if (tone?.key?.minor == true) 1f else 0f
        for (i in 0..2) x[2 + i] = mood?.getOrNull(i) ?: .5f
        x[5] = if (kind == Kind.CALL) 1f else 0f; x[6] = if (kind == Kind.GREETING) 1f else 0f; x[7] = (seconds / 6).toFloat()
        if (style != null) { val length = sqrt(style.sumOf { (it * it).toDouble() }).coerceAtLeast(1e-6).toFloat(); for (i in 0 until minOf(styles, style.size)) x[8 + i] = style[i] / length * 4 }
        for ((n, layer) in layers.withIndex()) x = FloatArray(layer.bias.size) { i -> var s = layer.bias[i]; for (j in x.indices) s += layer.weights[i][j] * x[j]; if (n < layers.lastIndex) max(0f, s) else s }
        return x
    }

    /** One of the best, not always the same. @param last what was used before. */
    fun choose(tone: TrackTone?, kind: Kind, seconds: Double, random: kotlin.random.Random, last: VoiceEffect? = null): VoiceEffect {
        val good = judge(tone, kind, seconds); val top = good.max()
        val weights = VoiceEffect.entries.map { if (it == last) 0.0 else exp((good[it.ordinal] - top) / CHANGE.toDouble()) }
        var left = random.nextDouble() * weights.sum()
        for ((i, w) in weights.withIndex()) { left -= w; if (left <= 0) return VoiceEffect.entries[i] }
        return VoiceEffect.entries[good.indices.maxByOrNull { good[it] }!!]
    }

    companion object { const val FILE = "radio/effects.json"; private const val CHANGE = .35f }
}
