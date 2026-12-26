package com.lormusic.app.service

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import com.lormusic.app.model.LyricLine
import com.lormusic.app.model.LyricSpan
import java.io.File
import java.nio.FloatBuffer
import java.text.Normalizer
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.max

private const val VOICE_RATE = 44100
private const val SPEECH = 16000
private const val SPECTRUM = 7680
private const val STEP = 1024
/** How many of the 3841 frequencies the network hears; above 17.6 kHz it says nothing. */
private const val BINS = 3072
/** What is taken away is a bit louder than what the network says; its makers measured by how much. */
private const val LOUDER = 1.045f
/** Milliseconds between two answers of the aligner. */
private const val LETTER_MS = 20.0

/** Keeps a whole song for [LyricTimer]. */
internal class Tape(rate: Int, seconds: Int, target: Int = VOICE_RATE) : Listener {
    private val narrow = Narrow(rate, seconds * target, target)
    override val full get() = narrow.size >= narrow.sound.size
    override fun hear(value: Double) = narrow.hear(value.toFloat())
    val sound get() = narrow.sound.copyOf(narrow.size)
}

/**
 * Finds when every word of a song is sung. UVR-MDX-NET Inst 1 knows the music without the voice, so what is left is the voice; the aligner of Tune
 * Studio (MMS of Meta, taught to hear singing) says how likely every letter is every 20 ms, and [align] lays the words over that. Everything stays on the phone.
 */
internal class LyricTimer(private val voice: File, private val letters: File) {
    private val environment = OrtEnvironment.getEnvironment()
    /** Only one network is open at a time, and what it needed to think is given back at once: each takes most of a gigabyte. */
    private fun open(file: File) = OrtSession.SessionOptions().use { it.setIntraOpNumThreads(THREADS); it.setMemoryPatternOptimization(false); it.setCPUArenaAllocator(false); environment.createSession(file.path, it) }

    /** @param sound one channel at 44100 samples a second. @return the voice of it at 16000. */
    fun sing(sound: FloatArray, alive: () -> Unit = {}): FloatArray = open(voice).use { voice ->
        val frames = 1 + sound.size / STEP; val name = voice.inputNames.first()
        val out = Narrow(VOICE_RATE, (sound.size.toLong() * SPEECH / VOICE_RATE).toInt(), SPEECH)
        val ready = FloatArray(SPECTRUM); val window = FloatArray(SPECTRUM) { (.5 - .5 * cos(2 * PI * it / SPECTRUM)).toFloat() }
        val turn = Turn(); val re = FloatArray(SPECTRUM); val im = FloatArray(SPECTRUM); var skip = SPECTRUM / 2
        val half = SPECTRUM / 2
        val real = Array(PIECE) { FloatArray(half + 1) }; val imaginary = Array(PIECE) { FloatArray(half + 1) }
        val input = java.nio.ByteBuffer.allocateDirect(4 * 4 * BINS * PIECE).order(java.nio.ByteOrder.nativeOrder()).asFloatBuffer()
        val shape = longArrayOf(1, 4, BINS.toLong(), PIECE.toLong()); val music = FloatArray(4 * BINS * PIECE)
        // The network hears three seconds at once; what is close to the ends of them it hears again in the next ones.
        for (from in 0 until frames step PIECE - 2 * AROUND) {
            alive()
            for (f in 0 until PIECE) {
                val at = (from - AROUND + f) * STEP - half; val heard = at + SPECTRUM > 0 && at < sound.size
                if (heard) { for (i in 0 until SPECTRUM) { val k = at + i; re[i] = if (k in sound.indices) sound[k] * window[i] else 0f; im[i] = 0f }; turn.go(re, im) }
                if (heard) { re.copyInto(real[f], 0, 0, half + 1); im.copyInto(imaginary[f], 0, 0, half + 1) } else { real[f].fill(0f); imaginary[f].fill(0f) }
            }
            // Left and right are the same, each as its real and its imaginary part. The three lowest frequencies it was never given.
            for (b in 0 until BINS) for (f in 0 until PIECE) {
                val r = if (b < 3) 0f else real[f][b]; val i = if (b < 3) 0f else imaginary[f][b]; val at = b * PIECE + f
                input.put(at, r); input.put(BINS * PIECE + at, i); input.put(2 * BINS * PIECE + at, r); input.put(3 * BINS * PIECE + at, i)
            }
            OnnxTensor.createTensor(environment, input, shape).use { heard -> voice.run(mapOf(name to heard)).use { (it[0] as OnnxTensor).floatBuffer.get(music) } }
            for (f in AROUND until minOf(PIECE - AROUND, frames - from + AROUND)) {
                re.fill(0f); im.fill(0f)
                for (b in 0..half) {
                    val at = b * PIECE + f
                    // The inverse is the forward one with the imaginary part turned over.
                    re[b] = real[f][b]; im[b] = -imaginary[f][b]
                    if (b < BINS) { re[b] -= LOUDER / 2 * (music[at] + music[2 * BINS * PIECE + at]); im[b] += LOUDER / 2 * (music[BINS * PIECE + at] + music[3 * BINS * PIECE + at]) }
                    if (b in 1 until half) { re[SPECTRUM - b] = re[b]; im[SPECTRUM - b] = -im[b] }
                }
                turn.go(re, im)
                // Squares of the window add up to 3/8 of how many windows lie over one another.
                for (i in 0 until SPECTRUM) ready[i] += re[i] * window[i] / SPECTRUM / (.375f * SPECTRUM / STEP)
                for (i in 0 until STEP) if (skip > 0) skip-- else out.hear(ready[i])
                ready.copyInto(ready, 0, STEP, SPECTRUM); ready.fill(0f, SPECTRUM - STEP)
            }
        }
        repeat(SPECTRUM) { out.hear(0f) }
        out.sound.copyOf(out.size)
    }

    /** A Fourier transform of 7680 values: fifteen of 512, put together. */
    internal class Turn {
        private val fft = Fft(PART); private val c = FloatArray(SPECTRUM) { cos(-2 * PI * it / SPECTRUM).toFloat() }; private val s = FloatArray(SPECTRUM) { kotlin.math.sin(-2 * PI * it / SPECTRUM).toFloat() }
        private val res = Array(PARTS) { FloatArray(PART) }; private val ims = Array(PARTS) { FloatArray(PART) }
        fun go(re: FloatArray, im: FloatArray) {
            for (p in 0 until PARTS) { val r = res[p]; val i = ims[p]; for (n in 0 until PART) { r[n] = re[n * PARTS + p]; i[n] = im[n * PARTS + p] }; fft.go(r, i) }
            for (k in 0 until SPECTRUM) {
                var a = 0f; var b = 0f; val n = k % PART; var turn = 0
                for (p in 0 until PARTS) { val r = res[p][n]; val i = ims[p][n]; a += r * c[turn] - i * s[turn]; b += r * s[turn] + i * c[turn]; turn += k; if (turn >= SPECTRUM) turn -= SPECTRUM }
                re[k] = a; im[k] = b
            }
        }
        private companion object { const val PART = 512; const val PARTS = SPECTRUM / PART }
    }

    /** How likely every letter is in every [LETTER_MS] of the voice: logarithms, [LETTERS] for each. */
    fun spell(sound: FloatArray, alive: () -> Unit = {}): FloatArray = open(letters).use { letters ->
        val all = (sound.size + 319) / 320; val result = FloatArray(all * LETTERS)
        for (from in 0 until all step PART) {
            alive()
            val part = FloatArray((PART + 2 * EDGE) * 320); val begin = (from - EDGE) * 320
            sound.copyInto(part, max(0, -begin), max(0, begin), minOf(sound.size, begin + part.size))
            OnnxTensor.createTensor(environment, FloatBuffer.wrap(part), longArrayOf(1, part.size.toLong())).use { input ->
                letters.run(mapOf("audio" to input), setOf("logits")).use { said ->
                    val row = FloatArray(LETTERS); val values = (said[0] as OnnxTensor).floatBuffer
                    for (i in 0 until minOf(PART, all - from)) {
                        values.position((EDGE + i) * LETTERS); values.get(row)
                        val top = row.max(); val sum = ln(row.sumOf { exp((it - top).toDouble()) }).toFloat() + top
                        for (k in row.indices) result[(from + i) * LETTERS + k] = row[k] - sum
                    }
                }
            }
        }
        result
    }

    /**
     * Gives [lines] the times of their words, and the lines without times theirs, too.
     * @param sound one channel at 44100 samples a second. @return null when what is sung is something else.
     */
    fun time(sound: FloatArray, lines: List<LyricLine>, alive: () -> Unit = {}): List<LyricLine>? {
        if (lines.none { it.words().isNotEmpty() } || sound.size < VOICE_RATE * 5) return null
        return lay(spell(sing(sound, alive), alive), lines, alive = alive)
    }

    companion object {
        const val LETTERS = 31
        /** Frames the network hears at once. Its file says 256; LyricWords halves that and with it the memory. */
        const val PIECE = 128
        private const val AROUND = 8
        // Fourteen seconds and two more on both sides: as exact as longer pieces, and easy on the memory.
        private const val PART = 700
        private const val EDGE = 100
        private val THREADS = (Runtime.getRuntime().availableProcessors() / 2).coerceIn(1, 4)
    }
}

/**
 * The small sister of the aligner, which is always there: tools/lyrics/letters.py taught it to hear in a whole song, with the music, what the large one hears in a voice alone.
 * Not good enough to find a line anywhere in a song, but good enough to put it where it is sung when its time is about right.
 */
internal class LyricEars(file: ByteArray) : AutoCloseable {
    private val environment = OrtEnvironment.getEnvironment()
    private val session = OrtSession.SessionOptions().use { it.setIntraOpNumThreads(2); environment.createSession(file, it) }

    /** @param sheet what [melOf] makes of a song: a row for every [LETTER_MS]. @return the same as [LyricTimer.spell]. */
    fun spell(sheet: FloatArray, alive: () -> Unit = {}): FloatArray {
        val frames = sheet.size / ROW; val result = FloatArray(frames * LyricTimer.LETTERS)
        for (from in 0 until frames step PART) {
            alive()
            val a = max(0, from - EDGE); val b = minOf(frames, from + PART + EDGE)
            OnnxTensor.createTensor(environment, FloatBuffer.wrap(sheet, a * ROW, (b - a) * ROW), longArrayOf(1, (b - a).toLong(), ROW.toLong())).use { input ->
                session.run(mapOf("mel" to input)).use { said ->
                    val values = (said[0] as OnnxTensor).floatBuffer; values.position((from - a) * LyricTimer.LETTERS)
                    values.get(result, from * LyricTimer.LETTERS, (minOf(PART, frames - from)) * LyricTimer.LETTERS)
                }
            }
        }
        return result
    }
    override fun close() = session.close()

    companion object {
        const val FILE = "lyrics/letters.onnx"
        private const val ROW = 128
        private const val PART = 1500
        /** All layers together see so many rows to both sides. */
        private const val EDGE = 90
    }
}

/** A word of a line: where it stands there, and its letters as the aligner knows them. */
internal class Word(val start: Int, val end: Int, val letters: IntArray)

private const val KNOWN = "aienoutsrmkldghybpwcvjzf'qx"
private val numbers = IntArray(128).also { it.fill(-1); KNOWN.forEachIndexed { i, c -> it[c.code] = i + 4 } }

/** The letters of the aligner are Latin ones; the rest is written with them the way uroman does it, which taught it. */
private val latin = mapOf('а' to "a", 'б' to "b", 'в' to "v", 'г' to "g", 'д' to "d", 'е' to "e", 'ё' to "e", 'ж' to "zh", 'з' to "z", 'и' to "i", 'й' to "i", 'к' to "k", 'л' to "l", 'м' to "m",
    'н' to "n", 'о' to "o", 'п' to "p", 'р' to "r", 'с' to "s", 'т' to "t", 'у' to "u", 'ф' to "f", 'х' to "kh", 'ц' to "ts", 'ч' to "ch", 'ш' to "sh", 'щ' to "shch", 'ъ' to "", 'ы' to "y", 'ь' to "",
    'э' to "e", 'ю' to "yu", 'я' to "ya", 'ә' to "e", 'ғ' to "gh", 'қ' to "k", 'ң' to "n", 'ө' to "o", 'ұ' to "u", 'ү' to "u", 'һ' to "h", 'і' to "i", 'ї' to "yi", 'є' to "ie", 'ґ' to "gh", 'ў' to "u",
    'ß' to "ss", 'œ' to "oe", 'æ' to "ae", 'ø' to "oe", 'ł' to "l", 'đ' to "d", 'ð' to "th", 'þ' to "th", 'ı' to "i", 'ş' to "sh", 'ç' to "s", '’' to "'", '‘' to "'", '`' to "'")

/** Other scripts, by the tables of the phone; they came with Android 10. */
private val others: ((String) -> String)? by lazy {
    runCatching { val t = android.icu.text.Transliterator.getInstance("Any-Latin; Latin-ASCII"); { s: String -> t.transliterate(s) } }.getOrNull()
}

private fun Char.alone() = Character.UnicodeScript.of(code).let { it == Character.UnicodeScript.HAN || it == Character.UnicodeScript.HIRAGANA || it == Character.UnicodeScript.KATAKANA || it == Character.UnicodeScript.HANGUL }

internal fun lettersOf(word: String): IntArray {
    val written = buildString { for (c in word.lowercase()) append(latin[c] ?: Normalizer.normalize(c.toString(), Normalizer.Form.NFKD).filter { it.code !in 0x300..0x36f }.map { latin[it] ?: it.toString() }.joinToString("")) }
    val known = if (written.any { it.code > 127 && it.isLetter() }) others?.invoke(written)?.lowercase() ?: written else written
    return known.mapNotNull { c -> if (c.code < 128) numbers[c.code].takeIf { it >= 0 } else null }.toIntArray().takeIf { w -> w.any { it != numbers['\''.code] } } ?: IntArray(0)
}

/** What of a line is sung. Titles of parts such as [Chorus] are not. */
internal fun LyricLine.words(): List<Word> {
    if (isTranslation || isInstrumental || content.trim().let { it.startsWith("[") && it.endsWith("]") }) return emptyList()
    val result = ArrayList<Word>(); var i = 0
    while (i < content.length) {
        if (content[i].isWhitespace()) { i++; continue }
        val from = i++
        // Where there are no spaces every sign is a word.
        if (!content[from].alone()) while (i < content.length && !content[i].isWhitespace() && !content[i].alone()) i++
        val letters = lettersOf(content.substring(from, i))
        if (letters.isNotEmpty() || result.isEmpty()) result += Word(from, i, letters) else result[result.size - 1] = Word(result.last().start, i, result.last().letters)
    }
    return result.filter { it.letters.isNotEmpty() }
}

/** Lays [lines] over what was [heard] and gives them the times of their words. @param trust how far a line usually is from its time, in seconds; null when only [slack] counts. */
internal fun lay(heard: FloatArray, lines: List<LyricLine>, slack: Long = SLACK, least: Double = LEAST_SURE, trust: Float? = null, free: Float = ANYTHING, alive: () -> Unit = {}): List<LyricLine>? {
    val frames = heard.size / LyricTimer.LETTERS
    val sung = lines.map { it.words() }; val words = sung.flatten()
    if (words.isEmpty()) return null
    val known = lines.any { it.timeStampMs > 0 }
    val low = IntArray(words.size); val high = IntArray(words.size) { frames }; val wish = IntArray(words.size) { -1 }
    if (known) {
        // The times of the lines are about right already; the words are looked for around them.
        var k = 0
        for ((i, line) in lines.withIndex()) {
            val next = (i + 1 until lines.size).firstOrNull { sung[it].isNotEmpty() && lines[it].timeStampMs > line.timeStampMs }?.let { lines[it].timeStampMs } ?: Long.MAX_VALUE / 2
            if (sung[i].isNotEmpty() && line.timeStampMs > 0) wish[k] = (line.timeStampMs / LETTER_MS).toInt()
            repeat(sung[i].size) { low[k] = ((line.timeStampMs - slack) / LETTER_MS).toInt().coerceIn(0, frames); high[k] = ((next + slack) / LETTER_MS).coerceAtMost(frames.toDouble()).toInt(); k++ }
        }
    }
    val found = align(heard, words.map { it.letters }, low, high, if (trust == null) null else wish, trust ?: 1f, free, alive) ?: return null
    if (found.sure < least) return null
    var k = 0
    return lines.mapIndexed { i, line ->
        if (sung[i].isEmpty()) return@mapIndexed line
        val first = k; k += sung[i].size
        val spans = sung[i].mapIndexed { w, word ->
            val start = (found.first[first + w] * LETTER_MS).toLong()
            val until = if (first + w + 1 < words.size) (found.first[first + w + 1] * LETTER_MS).toLong() else Long.MAX_VALUE
            // A long last vowel is one letter for the network, so a word lasts until the next one, but not over a rest.
            val end = (found.last[first + w] * LETTER_MS).toLong() + 20
            LyricSpan(word.start, word.end, start, minOf(until, if (until - end < 400) until else end + 200).coerceAtLeast(start + 40))
        }
        line.copy(timeStampMs = spans.first().timeMs.coerceAtLeast(1), timedSpans = spans)
    }.let { all ->
        // What is not sung stays where it was between the others.
        if (known) all else { var last = 0L; all.map { line -> if (line.timedSpans.isEmpty()) line.copy(timeStampMs = last + 1) else line.also { last = it.timeStampMs } } }
    }
}

/** By how much all [lines] are late together, in milliseconds, and how many of them agree about that: with the words of another song every line says something else. */
internal class Shift(val late: Long, val agree: Double)

internal fun shiftOf(heard: FloatArray, lines: List<LyricLine>, alive: () -> Unit = {}): Shift? {
    val wide = lay(heard, lines, FAR, -99.0, FAR_TRUST, FREE, alive) ?: return null
    val each = lines.indices.filter { wide[it].timedSpans.isNotEmpty() && lines[it].timeStampMs > 0 }.map { wide[it].timeStampMs - lines[it].timeStampMs }.sorted()
    if (each.isEmpty()) return null
    val late = each[each.size / 2]
    return Shift(late, each.count { kotlin.math.abs(it - late) < 500 } / each.size.toDouble())
}

/**
 * The same with the small network, which needs to know about when every line comes. The lyrics of a site often belong to another edition of the song, so all lines may be
 * late by the same time: that is looked for first, and what is left, a different bit for every line, afterwards.
 */
internal fun layClose(heard: FloatArray, lines: List<LyricLine>, alive: () -> Unit = {}): List<LyricLine>? {
    if (lines.count { it.timeStampMs > 0 && it.words().isNotEmpty() } < 4) return null
    val shift = shiftOf(heard, lines, alive)?.takeIf { it.agree >= AGREE } ?: return null
    return lay(heard, lines.map { if (it.timeStampMs > 0) it.copy(timeStampMs = (it.timeStampMs + shift.late).coerceAtLeast(1)) else it }, NEAR, CLOSE_SURE, NEAR_TRUST, FREE, alive)
}

/** @property first and @property last the first and the last frame of every word. @property sure how likely their letters are on average, a logarithm. */
internal class Laid(val first: IntArray, val last: IntArray, val sure: Double)

/**
 * The likeliest way to sing [words] one after another, each within its [low] and [high] frames. Between two words anything may be heard.
 * @param wish about when a word should begin, or -1, and @param trust by how many seconds that is usually wrong. @param free how likely something is which is not in the words.
 */
internal fun align(heard: FloatArray, words: List<IntArray>, low: IntArray, high: IntArray, wish: IntArray? = null, trust: Float = 1f, free: Float = ANYTHING, alive: () -> Unit = {}): Laid? {
    val letters = words.sumOf { it.size }; val frames = heard.size / LyricTimer.LETTERS
    val states = 2 * letters + 1
    if (frames < letters) return null
    // Every letter is a state, and so is what is between two of them.
    val label = IntArray(states); val word = IntArray(states) { -1 }; val rest = BooleanArray(states); val again = BooleanArray(states)
    var s = 1
    for ((w, all) in words.withIndex()) for ((i, letter) in all.withIndex()) { label[s] = letter; word[s] = w; if (i == 0) rest[s - 1] = true; if (s > 1 && label[s - 2] == letter) again[s] = true; s += 2 }
    rest[states - 1] = true
    val from = IntArray(states); val until = IntArray(states)
    for (i in 0 until states) { from[i] = if (word[i] >= 0) low[word[i]] else if (i > 0) low[word[i - 1]] else 0; until[i] = if (word[i] >= 0) high[word[i]] else if (i + 1 < states) high[word[i + 1]] else frames }
    // The times of the lines are not always in order.
    for (i in 1 until states) from[i] = max(from[i], from[i - 1]); for (i in states - 2 downTo 0) until[i] = minOf(until[i], until[i + 1])
    var now = FloatArray(states) { NEVER }; var next = FloatArray(states); now[0] = 0f
    val row = (states + 3) / 4; val steps = ByteArray(Math.multiplyExact(row, frames))
    var a = 0; var b = 0
    for (t in 0 until frames) {
        if (t % 1000 == 0) alive()
        while (a < states - 1 && until[a] < t) a++
        while (b < states - 1 && from[b + 1] <= t) b++
        next.fill(NEVER)
        val base = t * LyricTimer.LETTERS; val silence = heard[base]; val other = max(silence, free)
        for (i in a..minOf(b, 2 * t + 1)) {
            var best = now[i]; var step = 0
            if (i > 0 && now[i - 1] > best) { best = now[i - 1]; step = 1 }
            if (i > 1 && i % 2 == 1 && !again[i] && now[i - 2] > best) { best = now[i - 2]; step = 2 }
            if (best <= NEVER) continue
            next[i] = best + if (rest[i]) other else heard[base + label[i]]
            // A word which begins far from where it should costs something, but never more than being right can win.
            if (wish != null && step > 0 && i % 2 == 1 && rest[i - 1] && wish[word[i]] >= 0) { val off = (t - wish[word[i]]) * (LETTER_MS / 1000).toFloat() / trust; next[i] -= minOf(off * off / 2, 9f) }
            if (step > 0) { val at = t * row + i / 4; steps[at] = (steps[at].toInt() or (step shl (i % 4 * 2))).toByte() }
        }
        val old = now; now = next; next = old
    }
    s = if (now[states - 1] >= now[states - 2]) states - 1 else states - 2
    if (now[s] <= NEVER) return null
    val first = IntArray(words.size) { -1 }; val last = IntArray(words.size) { -1 }
    // Each letter counts once, by the moment it is clearest.
    var sum = 0.0; var clear = NEVER
    for (t in frames - 1 downTo 0) {
        val w = word[s]
        if (w >= 0) { first[w] = t; if (last[w] < 0) last[w] = t; clear = max(clear, heard[t * LyricTimer.LETTERS + label[s]]) }
        val step = steps[t * row + s / 4].toInt() shr (s % 4 * 2) and 3
        if (step > 0 && w >= 0) { sum += max(clear, -8f); clear = NEVER }
        s -= step
    }
    if (clear > NEVER) sum += max(clear, -8f)
    if (first.any { it < 0 }) return null
    return Laid(first, last, sum / letters)
}

private const val NEVER = -1e30f
/** How likely something is which is not in the lyrics, such as an ad-lib. */
private const val ANYTHING = -2.5f
/** How far the words may be from the time of their line, in milliseconds. */
private const val SLACK = 1200L
internal const val LEAST_SURE = -2.6
/** For the small network: how far off all lines may be together, and then each of them. */
private const val FAR = 2600L
private const val NEAR = 900L
private const val CLOSE_SURE = -3.6
private const val FREE = -1.5f
private const val FAR_TRUST = 1.2f
private const val NEAR_TRUST = .3f
/** So many lines must be late by the same time, or the words are of another song. */
private const val AGREE = .44
