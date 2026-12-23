package com.lormusic.app.service

import org.json.JSONObject
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.round
import kotlin.math.sin
import kotlin.math.sqrt

/** A key of a song. [tonic] counts semitones from C. */
internal data class Key(val tonic: Int, val minor: Boolean) {
    /** The name DJs use: neighbours on the wheel sound well together, the same name is the same key. */
    val camelot: String get() = "${number()}${if (minor) "A" else "B"}"
    private fun number() = ((if (minor) tonic + 3 else tonic) * 7 + 7) % 12 + 1

    /** Whether both may sound at once: the same key, its relative one, or a step along the wheel. */
    fun near(other: Key): Boolean {
        val away = abs(number() - other.number()).let { minOf(it, 12 - it) }
        return away == 0 || away == 1 && minor == other.minor
    }
}

/** What the picker knows about a song. @property sure how certain the key is, 0 to 1. */
internal data class TrackTone(val bpm: Double?, val key: Key?, val sure: Double) {
    fun save() = "${bpm ?: 0.0};${key?.tonic ?: -1};${key?.minor ?: false};$sure"
    val known get() = bpm != null && key != null && sure >= SURE

    companion object {
        /** Below that the key is wrong too often to choose songs by it. */
        const val SURE = .5
        fun load(line: String?): TrackTone? = runCatching {
            val (bpm, tonic, minor, sure) = line!!.split(';')
            TrackTone(bpm.toDouble().takeIf { it > 0 }, tonic.toInt().takeIf { it >= 0 }?.let { Key(it, minor.toBoolean()) }, sure.toDouble())
        }.getOrNull()
    }
}

/** Hears a piece of music sample by sample and keeps only what the analysis needs. */
internal class Ear(private val rate: Int, seconds: Int, private val melody: Boolean) {
    private val most = seconds * 200
    /** Loudness of every five milliseconds: whole, of the bass, of the treble. */
    val bands = List(3) { FloatArray(most) }
    var count = 0; private set
    private val every = round(rate / 5512.5).toInt().coerceAtLeast(1)
    private val sound = FloatArray(if (melody) seconds * rate / every else 0)
    private var heard = 0
    private var part = 0f
    private var parts = 0
    private var low = 0.0
    private var middle = 0.0
    private val sums = DoubleArray(3)
    private var samples = 0
    private val slow = 1 - exp(-2 * PI * 150 / rate)
    private val fast = 1 - exp(-2 * PI * 3000 / rate)
    val full get() = count >= most

    fun hear(value: Double) {
        if (full) return
        low += (value - low) * slow
        middle += (value - middle) * fast
        val high = value - middle
        sums[0] += value * value; sums[1] += low * low; sums[2] += high * high
        // The remainder is kept, or the beats would drift from their times.
        if (++samples >= (count + 1L) * rate / 200 - count.toLong() * rate / 200) {
            for (i in 0..2) { bands[i][count] = sqrt(sums[i] / samples).toFloat(); sums[i] = 0.0 }
            count++
            samples = 0
        }
        if (melody) {
            part += value.toFloat()
            if (++parts == every) { if (heard < sound.size) sound[heard++] = part / every; part = 0f; parts = 0 }
        }
    }

    fun tempo(begins: Double) = findTempo(bands.map { it.copyOf(count) }, 5.0, begins)
    fun notes() = chroma(sound.copyOf(heard), rate.toDouble() / every)
}

private const val FRAME = 8192

/**
 * How strong each of the twelve notes is in [sound] (mono, [rate] samples a second): in the bass, the middle and the top.
 * tools/automix/key.py does the same when it trains.
 */
internal fun chroma(sound: FloatArray, rate: Double): DoubleArray? {
    val low = (35 * FRAME / rate).toInt() + 1
    val high = minOf((2100 * FRAME / rate).toInt(), FRAME / 2 - 1)
    val bins = high - low + 1
    val mean = DoubleArray(bins)
    val re = DoubleArray(FRAME); val im = DoubleArray(FRAME)
    var frames = 0
    var at = 0
    val near = DoubleArray(41)
    while (at + FRAME <= sound.size) {
        for (i in 0 until FRAME) { re[i] = sound[at + i] * (.5 - .5 * cos(2 * PI * i / FRAME)); im[i] = 0.0 }
        transform(re, im)
        val power = DoubleArray(bins) { sqrt(re[it + low] * re[it + low] + im[it + low] * im[it + low]) }
        val top = power.max()
        if (top > 1e-3) {
            // What stands above its surroundings is a note; an even carpet of sound is drums and noise.
            for (i in 0 until bins) {
                for (j in 0..40) near[j] = power.getOrElse(i + j - 20) { 0.0 }
                near.sort()
                mean[i] += sqrt(max(power[i] - near[20], 0.0) / top)
            }
            frames++
        }
        at += FRAME / 2
    }
    if (frames < 4) return null
    val pitch = DoubleArray(bins) { 12 * MixModel.log2((it + low) * rate / FRAME / 440) + 69 }
    fun hertz(i: Int) = (i + low) * rate / FRAME
    // Records are not always tuned to 440.
    val tuning = (0..19).map { -.5 + it * .05 }.maxByOrNull { shift ->
        pitch.indices.sumOf { i -> if (hertz(i) > 150) mean[i] * cos(PI * (pitch[i] - shift - round(pitch[i] - shift))).pow(8) else 0.0 }
    }!!
    val result = DoubleArray(36)
    for ((band, edges) in listOf(40.0 to 160.0, 160.0 to 640.0, 640.0 to 2000.0).withIndex()) {
        val notes = DoubleArray(12); val weights = DoubleArray(12)
        for (i in 0 until bins) if (hertz(i) >= edges.first && hertz(i) < edges.second) {
            val exact = pitch[i] - tuning; val note = Math.rint(exact)
            val weight = cos(PI * (exact - note)).pow(4)
            val name = Math.floorMod(note.toInt(), 12)
            notes[name] += weight * mean[i]; weights[name] += weight
        }
        for (i in 0..11) notes[i] /= max(weights[i], 1e-9)
        val middle = notes.average()
        val size = sqrt(notes.sumOf { (it - middle) * (it - middle) }) + 1e-9
        for (i in 0..11) result[band * 12 + i] = (notes[i] - middle) / size
    }
    return result
}

/** Tells the key by the notes. It learned that from two hundred tracks whose keys are known. */
internal class KeyModel(json: JSONObject) {
    private val weights = json.getJSONArray("w").let { all -> List(2) { i -> all.getJSONArray(i).let { w -> DoubleArray(36) { w.getDouble(it) } } } }
    private val bias = json.getJSONArray("b").let { doubleArrayOf(it.getDouble(0), it.getDouble(1)) }

    fun tell(notes: DoubleArray): Pair<Key, Double> {
        val scores = DoubleArray(24) { k ->
            val tonic = k % 12; val kind = k / 12
            bias[kind] + (0..35).sumOf { weights[kind][it] * notes[it / 12 * 12 + (it + tonic) % 12] }
        }
        val top = scores.max()
        val parts = scores.map { exp(it - top) }
        val best = scores.indices.maxByOrNull { scores[it] }!!
        return Key(best % 12, best >= 12) to parts[best] / parts.sum()
    }
}

/**
 * Which of [songs] should follow [now]: one in the same key, as fast or faster. Null when there is none.
 * The nearest tempo wins, and among about equal ones the pair which the model likes.
 */
internal fun pickNext(now: TrackTone, songs: List<TrackTone?>, model: MixModel?): Int? {
    if (!now.known) return null
    val bpm = now.bpm!!
    val fits = songs.withIndex().filter { (_, song) -> song != null && song.known && song.key == now.key }
    // Beats can be matched up to six percent; a song at 70 goes with one at 140.
    val close = fits.mapNotNull { (i, song) ->
        val ratio = MixModel.log2(song!!.bpm!! / bpm)
        val faster = ratio - round(ratio)
        if (faster < -.006 || faster > .084) null
        else i to faster * 12 - (model?.judge(bpm, song.bpm, 210.0, 210.0)?.fits ?: 0.0)
    }
    close.minByOrNull { it.second }?.let { return it.first }
    return fits.filter { it.value!!.bpm!! >= bpm }.minByOrNull { it.value!!.bpm!! }?.index
}

/** [songs] in the order of [ids], or as they were when those are not the same songs. */
internal fun <T> inOrder(songs: List<T>, ids: List<String>, id: (T) -> String): List<T> {
    if (songs.size != ids.size || songs.indices.all { id(songs[it]) == ids[it] }) return songs
    val waiting = songs.groupByTo(HashMap(), id)
    return ids.map { waiting[it]?.removeFirstOrNull() ?: return songs }
}

private fun transform(re: DoubleArray, im: DoubleArray) {
    val size = re.size
    var j = 0
    for (i in 1 until size) {
        var bit = size shr 1
        while (j and bit != 0) { j = j xor bit; bit = bit shr 1 }
        j = j xor bit
        if (i < j) { val r = re[i]; re[i] = re[j]; re[j] = r; val m = im[i]; im[i] = im[j]; im[j] = m }
    }
    var length = 2
    while (length <= size) {
        val half = length / 2
        for (k in 0 until half) {
            val c = cos(-2 * PI * k / length); val s = sin(-2 * PI * k / length)
            for (a in k until size step length) {
                val b = a + half
                val r = re[b] * c - im[b] * s; val q = re[b] * s + im[b] * c
                re[b] = re[a] - r; im[b] = im[a] - q; re[a] += r; im[a] += q
            }
        }
        length *= 2
    }
}
