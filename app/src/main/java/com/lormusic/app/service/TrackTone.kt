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

/** What the picker knows about a song. @property sure how certain the key is, 0 to 1. @property style and @property mood see [Sounds]. */
internal class TrackTone(val bpm: Double?, val key: Key?, val sure: Double, val style: FloatArray? = null, val mood: FloatArray? = null) {
    fun save() = "${bpm ?: 0.0};${key?.tonic ?: -1};${key?.minor ?: false};$sure;${style?.joinToString(",") ?: ""};${mood?.joinToString(",") ?: ""}"
    val known get() = bpm != null && key != null && sure >= SURE

    companion object {
        /** Below that the key is wrong too often to choose songs by it. */
        const val SURE = .5
        fun load(line: String?): TrackTone? = runCatching {
            val parts = line!!.split(';')
            val (bpm, tonic, minor, sure, style) = parts
            fun numbers(s: String?) = s?.takeIf { it.isNotEmpty() }?.split(',')?.map { it.toFloat() }?.toFloatArray()
            TrackTone(bpm.toDouble().takeIf { it > 0 }, tonic.toInt().takeIf { it >= 0 }?.let { Key(it, minor.toBoolean()) }, sure.toDouble(),
                numbers(style), numbers(parts.getOrNull(5)))
        }.getOrNull()
    }
}

/** Hears a piece of music sample by sample and keeps only what the analysis needs. */
internal class Ear(private val rate: Int, seconds: Int, private val melody: Boolean, wide: Boolean = false) : Listener {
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
    override val full get() = count >= most
    private val narrow = if (wide) Narrow(rate, seconds * WIDE) else null
    /** All of it for [SoundModel]. */
    val wide get() = narrow?.let { it.sound.copyOf(it.size) }

    override fun hear(value: Double) {
        if (full) return
        narrow?.hear(value.toFloat())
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

    /** A part of what was heard, from and to in steps of five milliseconds. */
    fun part(from: Int, to: Int): Ear {
        val result = Ear(rate, ((to - from) + 199) / 200, melody)
        val end = minOf(to, count)
        for (i in 0..2) bands[i].copyInto(result.bands[i], 0, from, end)
        result.count = end - from
        if (melody) {
            val a = (from.toLong() * rate / 200 / every).toInt(); val b = minOf(heard, a + result.sound.size)
            if (b > a) { sound.copyInto(result.sound, 0, a, b); result.heard = b - a }
        }
        return result
    }

    fun tempo(begins: Double) = findTempo(bands.map { it.copyOf(count) }, 5.0, begins)
    fun notes() = sheetOf(sound.copyOf(heard), rate.toDouble() / every)
    /** What every beat of [tempo] sounds like; [begins] as it was for the tempo. */
    fun beats(tempo: Tempo, begins: Double) = beatsOf(bands.map { it.copyOf(count) }, sound.copyOf(heard), rate.toDouble() / every, tempo, begins)
}

private const val FRAME = 8192
/** Half semitones, six octaves from the lowest C of a piano. */
private const val STEPS = 144

/**
 * A sheet of [sound] (mono, [rate] samples a second): how strong each of [STEPS] half semitones is in every frame.
 * tools/automix/key.py does the same when it trains.
 */
internal fun sheetOf(sound: FloatArray, rate: Double): Array<FloatArray>? {
    val frames = (sound.size - FRAME) / (FRAME / 2) + 1
    if (sound.size < FRAME || frames < 8) return null
    val bins = FRAME / 2 + 1
    val window = DoubleArray(FRAME) { .5 - .5 * cos(2 * PI * it / FRAME) }
    val re = DoubleArray(FRAME); val im = DoubleArray(FRAME)
    val low = (150 * FRAME / rate).toInt() + 1; val high = minOf((2100 * FRAME / rate).toInt(), bins - 1)
    val mean = DoubleArray(bins)
    val power = Array(frames) { frame ->
        for (i in 0 until FRAME) { re[i] = sound[frame * (FRAME / 2) + i] * window[i]; im[i] = 0.0 }
        transform(re, im)
        val x = FloatArray(bins) { sqrt(re[it] * re[it] + im[it] * im[it]).toFloat() }
        var top = 1e-9; for (i in low..high) top = max(top, x[i].toDouble())
        for (i in low..high) mean[i] += x[i] / top
        x
    }
    fun pitch(bin: Int) = 12 * MixModel.log2(max(bin * rate / FRAME, 1.0) / 440) + 69
    // Records are not always tuned to 440.
    val tuning = (0..19).map { it * .05 - .5 }.maxByOrNull { shift ->
        (low..high).sumOf { val p = pitch(it) - shift; mean[it] * mean[it] * cos(PI * (p - round(p))).pow(8) }
    }!!
    class Part(val bin: Int, val weight: Float)
    val parts = Array(STEPS) { ArrayList<Part>() }
    for (bin in (25 * FRAME / rate).toInt() + 1 until bins) {
        val at = (pitch(bin) - tuning - 24) * 2
        for (step in at.toInt()..at.toInt() + 1) { val weight = 1 - abs(at - step); if (step in 0 until STEPS && weight > 0) parts[step] += Part(bin, weight.toFloat()) }
    }
    val sums = parts.map { p -> max(p.sumOf { it.weight.toDouble() }, 1e-9).toFloat() }
    val sheet = Array(STEPS) { FloatArray(frames) }
    for (frame in 0 until frames) {
        var level = 0f
        for (step in 0 until STEPS) { var v = 0f; for (part in parts[step]) v += part.weight * power[frame][part.bin]; v /= sums[step]; sheet[step][frame] = v; level += v }
        level = level / STEPS + 1e-6f
        for (step in 0 until STEPS) sheet[step][frame] = kotlin.math.ln(1 + sheet[step][frame] / level)
    }
    return sheet
}

/** Tells the key by the sheet: a small network which learned from the electronic tracks of GiantSteps. */
internal class KeyModel(json: JSONObject) {
    private class Conv(json: JSONObject) {
        val shape = json.getJSONArray("shape").let { s -> IntArray(4) { s.getInt(it) } }
        val weights = json.getJSONArray("w").floats(); val bias = json.getJSONArray("b").floats()

        /** The size stays the same: outside there is silence. */
        operator fun invoke(x: Array<Array<FloatArray>>): Array<Array<FloatArray>> {
            val (outs, ins, tall, wide) = shape; val height = x[0].size; val width = x[0][0].size
            return Array(outs) { o ->
                val y = Array(height) { FloatArray(width) { bias[o] } }
                for (i in 0 until ins) for (a in 0 until tall) for (b in 0 until wide) {
                    val weight = weights[((o * ins + i) * tall + a) * wide + b]; val dy = a - tall / 2; val dx = b - wide / 2
                    for (h in max(0, -dy) until minOf(height, height - dy)) { val from = x[i][h + dy]; val to = y[h]; for (w in max(0, -dx) until minOf(width, width - dx)) to[w] += weight * from[w + dx] }
                }
                for (row in y) for (w in row.indices) if (row[w] < 0) row[w] = 0f
                y
            }
        }
    }
    private val convs = json.getJSONArray("convs").let { all -> List(all.length()) { Conv(all.getJSONObject(it)) } }
    private val fold = json.getJSONArray("fold").floats(); private val foldBias = json.getJSONArray("foldBias").floats()
    private val ask = json.getJSONArray("ask").floats(); private val askBias = json.getJSONArray("askBias").floats()

    fun tell(sheet: Array<FloatArray>): Pair<Key, Double> {
        val chances = chances(sheet); val best = chances.indices.maxByOrNull { chances[it] }!!
        return Key(best % 12, best >= 12) to chances[best]
    }

    /** A chance for each of the twelve major and then the twelve minor keys. */
    fun chances(sheet: Array<FloatArray>): DoubleArray {
        var x = arrayOf(sheet)
        for (conv in convs) x = conv(x)
        val channels = x.size; val size = foldBias.size; val octaves = STEPS / 24
        val means = Array(channels) { c -> FloatArray(STEPS) { x[c][it].average().toFloat() } }
        // The same note of all octaves together.
        val notes = Array(24) { note -> FloatArray(size) { h ->
            var sum = foldBias[h]
            for (c in 0 until channels) for (o in 0 until octaves) sum += fold[h * channels * octaves + c * octaves + o] * means[c][o * 24 + note]
            max(sum, 0f)
        } }
        val scores = DoubleArray(24) { k ->
            val kind = k / 12; var sum = askBias[kind]
            for (n in 0 until 24) for (h in 0 until size) sum += ask[(kind * 24 + n) * size + h] * notes[(n + 2 * (k % 12)) % 24][h]
            sum.toDouble()
        }
        val top = scores.max()
        val parts = scores.map { exp(it - top) }
        return DoubleArray(24) { parts[it] / parts.sum() }
    }
}

internal fun org.json.JSONArray.floats() = FloatArray(length()) { getDouble(it).toFloat() }

/**
 * Which of [songs] should follow [now]: one in the same key, as fast or faster. When there is none, one whose beats can be matched and whose key goes
 * well with this one, or is not known for certain; and when there is none of these, either, the one whose tempo is the nearest. Null when no tempo is known.
 * The nearest tempo wins, and among about equal ones the pair which the model likes, which sounds alike and is in the same mood.
 */
internal fun pickNext(now: TrackTone, songs: List<TrackTone?>, model: MixModel?): Int? {
    val bpm = now.bpm ?: return null
    val fits = songs.withIndex().filter { (_, song) -> song != null && now.known && song.known && song.key == now.key }
    // Beats can be matched up to six percent; a song at 70 goes with one at 140.
    fun close(list: List<IndexedValue<TrackTone?>>) = list.mapNotNull { (i, song) ->
        val ratio = MixModel.log2(song!!.bpm!! / bpm)
        val faster = ratio - round(ratio)
        if (faster < -.006 || faster > .084) null
        else i to faster * 12 - (model?.judge(bpm, song.bpm, 210.0, 210.0)?.fits ?: 0.0) - (if (now.style != null && song.style != null) alike(now.style, song.style) * .3 else 0.0) +
            (if (now.mood != null && song.mood != null) now.mood.indices.sumOf { k -> abs(now.mood[k] - song.mood[k]).toDouble() } / now.mood.size else 0.0)
    }
    fun best(list: List<IndexedValue<TrackTone?>>) = close(list).minByOrNull { it.second }?.first
    best(fits)?.let { return it }
    val others = songs.withIndex().filter { it.value?.bpm != null }
    // Better beat to beat in a neighbouring key than the same key at another tempo: that would be no mix.
    if (now.known) best(others.filter { it.value!!.known && it.value!!.key!!.near(now.key!!) })?.let { return it }
    best(others.filter { !now.known || !it.value!!.known })?.let { return it }
    // Nothing goes with it beat to beat: then at least the song whose tempo is the nearest, and among about equal ones that in the same key.
    return others.minByOrNull { (_, song) -> apart(now, song!!)!! + (if (MixModel.log2(song.bpm!! / bpm).let { it - round(it) } < 0) .02 else 0.0) - (if (now.known && song.known && song.key!!.near(now.key!!)) .03 else 0.0) }?.index
}

/** How far apart the tempos of both are, in octaves: a song at 70 goes with one at 140. Null when one is not known. */
internal fun apart(a: TrackTone, b: TrackTone): Double? {
    val ratio = MixModel.log2((b.bpm ?: return null) / (a.bpm ?: return null))
    return abs(ratio - round(ratio))
}

/** Whether both can be mixed beat to beat without spoiling the sound: up to eight percent. */
internal fun together(a: TrackTone, b: TrackTone) = (apart(a, b) ?: 1.0) <= .11 && !(a.known && b.known && !a.key!!.near(b.key!!))

/** [songs] in the order of [ids], with those of [more] which came in; or as they were when some are missing or not known: then the player is still being told. */
internal fun <T> inOrder(songs: List<T>, ids: List<String>, more: (String) -> T? = { null }, id: (T) -> String): List<T> {
    if (songs.size > ids.size || songs.size == ids.size && songs.indices.all { id(songs[it]) == ids[it] }) return songs
    val waiting = songs.groupByTo(HashMap(), id)
    val all = ids.map { waiting[it]?.removeFirstOrNull() ?: more(it) ?: return songs }
    return if (waiting.values.all { it.isEmpty() }) all else songs
}

internal fun transform(re: DoubleArray, im: DoubleArray) {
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
