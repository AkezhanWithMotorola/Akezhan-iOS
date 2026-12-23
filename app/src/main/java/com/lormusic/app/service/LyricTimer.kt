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
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.max

private const val VOICE_RATE = 44100
private const val SPEECH = 16000
private const val SPECTRUM = 4096
private const val STEP = 1024
/** Milliseconds between two answers of the aligner. */
private const val LETTER_MS = 20.0

/** Keeps a whole song for [LyricTimer]. */
internal class Tape(rate: Int, seconds: Int) : Listener {
    private val narrow = Narrow(rate, seconds * VOICE_RATE, VOICE_RATE)
    override val full get() = narrow.size >= narrow.sound.size
    override fun hear(value: Double) = narrow.hear(value.toFloat())
    val sound get() = narrow.sound.copyOf(narrow.size)
}

/**
 * Finds when every word of a song is sung. Open-Unmix takes the voice out of the music, the aligner of Tune Studio (MMS of Meta, taught to hear
 * singing) says how likely every letter is every 20 ms, and [align] lays the words over that. Everything stays on the phone.
 */
internal class LyricTimer(voice: File, letters: File) : AutoCloseable {
    private val environment = OrtEnvironment.getEnvironment()
    private fun open(file: File) = OrtSession.SessionOptions().use { it.setIntraOpNumThreads(THREADS); it.setMemoryPatternOptimization(false); environment.createSession(file.path, it) }
    private val voice = open(voice)
    private val letters = try { open(letters) } catch (e: Throwable) { this.voice.close(); throw e }

    /** @param sound one channel at 44100 samples a second. @return the voice of it at 16000. */
    fun sing(sound: FloatArray, alive: () -> Unit = {}): FloatArray {
        val bins = SPECTRUM / 2 + 1; val frames = 1 + sound.size / STEP
        val out = Narrow(VOICE_RATE, (sound.size.toLong() * SPEECH / VOICE_RATE).toInt(), SPEECH)
        val ready = FloatArray(SPECTRUM); val window = DoubleArray(SPECTRUM) { .5 - .5 * cos(2 * PI * it / SPECTRUM) }
        val re = DoubleArray(SPECTRUM); val im = DoubleArray(SPECTRUM); var skip = SPECTRUM / 2
        // The network hears about seven seconds at once, and a bit more on both sides.
        for (from in 0 until frames step PIECE) {
            alive()
            val low = max(0, from - AROUND); val high = minOf(frames, from + PIECE + AROUND); val count = high - low
            val real = FloatArray(count * bins); val imaginary = FloatArray(count * bins); val loud = FloatArray(2 * bins * count)
            for (f in 0 until count) {
                val at = (low + f) * STEP - SPECTRUM / 2
                for (i in 0 until SPECTRUM) { val k = at + i; re[i] = if (k in sound.indices) sound[k] * window[i] else 0.0; im[i] = 0.0 }
                transform(re, im)
                for (b in 0 until bins) { real[f * bins + b] = re[b].toFloat(); imaginary[f * bins + b] = im[b].toFloat(); val m = hypot(re[b], im[b]).toFloat(); loud[b * count + f] = m; loud[(bins + b) * count + f] = m }
            }
            val sung = OnnxTensor.createTensor(environment, FloatBuffer.wrap(loud), longArrayOf(1, 2, bins.toLong(), count.toLong())).use { input ->
                voice.run(mapOf(voice.inputNames.first() to input)).use { (it[0] as OnnxTensor).floatBuffer.let { b -> FloatArray(b.remaining()).also(b::get) } } }
            for (frame in from until minOf(frames, from + PIECE)) {
                val f = frame - low
                for (b in 0 until bins) {
                    val share = minOf(1f, (sung[b * count + f] + sung[(bins + b) * count + f]) / 2 / (loud[b * count + f] + 1e-6f))
                    // The inverse is the forward one with the imaginary part turned over.
                    re[b] = (real[f * bins + b] * share).toDouble(); im[b] = -(imaginary[f * bins + b] * share).toDouble()
                    if (b in 1 until bins - 1) { re[SPECTRUM - b] = re[b]; im[SPECTRUM - b] = -im[b] }
                }
                transform(re, im)
                // Squares of the window add up to 1.5 at this step.
                for (i in 0 until SPECTRUM) ready[i] += (re[i] * window[i] / SPECTRUM / 1.5).toFloat()
                for (i in 0 until STEP) if (skip > 0) skip-- else out.hear(ready[i])
                ready.copyInto(ready, 0, STEP, SPECTRUM); ready.fill(0f, SPECTRUM - STEP)
            }
        }
        repeat(SPECTRUM) { out.hear(0f) }
        return out.sound.copyOf(out.size)
    }

    /** How likely every letter is in every [LETTER_MS] of the voice: logarithms, [LETTERS] for each. */
    fun spell(sound: FloatArray, alive: () -> Unit = {}): FloatArray {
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
        return result
    }

    /**
     * Gives [lines] the times of their words, and the lines without times theirs, too.
     * @param sound one channel at 44100 samples a second. @return null when what is sung is something else.
     */
    fun time(sound: FloatArray, lines: List<LyricLine>, alive: () -> Unit = {}): List<LyricLine>? {
        if (lines.none { it.words().isNotEmpty() } || sound.size < VOICE_RATE * 5) return null
        return lay(spell(sing(sound, alive), alive), lines, alive)
    }

    override fun close() { voice.close(); letters.close() }

    companion object {
        const val LETTERS = 31
        private const val PIECE = 256
        private const val AROUND = 32
        // Fourteen seconds and two more on both sides: as exact as longer pieces, and easy on the memory.
        private const val PART = 700
        private const val EDGE = 100
        private val THREADS = (Runtime.getRuntime().availableProcessors() / 2).coerceIn(1, 4)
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

/** Lays [lines] over what was [heard] and gives them the times of their words. */
internal fun lay(heard: FloatArray, lines: List<LyricLine>, alive: () -> Unit = {}): List<LyricLine>? {
    val frames = heard.size / LyricTimer.LETTERS
    val sung = lines.map { it.words() }; val words = sung.flatten()
    if (words.isEmpty()) return null
    val known = lines.any { it.timeStampMs > 0 }
    val low = IntArray(words.size); val high = IntArray(words.size) { frames }
    if (known) {
        // The times of the lines are about right already; the words are looked for around them.
        var k = 0
        for ((i, line) in lines.withIndex()) {
            val next = (i + 1 until lines.size).firstOrNull { sung[it].isNotEmpty() && lines[it].timeStampMs > line.timeStampMs }?.let { lines[it].timeStampMs } ?: Long.MAX_VALUE / 2
            repeat(sung[i].size) { low[k] = ((line.timeStampMs - SLACK) / LETTER_MS).toInt().coerceIn(0, frames); high[k] = ((next + SLACK) / LETTER_MS).coerceAtMost(frames.toDouble()).toInt(); k++ }
        }
    }
    val found = align(heard, words.map { it.letters }, low, high, alive) ?: return null
    if (found.sure < LEAST_SURE) return null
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

/** @property first and @property last the first and the last frame of every word. @property sure how likely their letters are on average, a logarithm. */
internal class Laid(val first: IntArray, val last: IntArray, val sure: Double)

/** The likeliest way to sing [words] one after another, each within its [low] and [high] frames. Between two words anything may be heard. */
internal fun align(heard: FloatArray, words: List<IntArray>, low: IntArray, high: IntArray, alive: () -> Unit = {}): Laid? {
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
        val base = t * LyricTimer.LETTERS; val silence = heard[base]; val free = max(silence, ANYTHING)
        for (i in a..minOf(b, 2 * t + 1)) {
            var best = now[i]; var step = 0
            if (i > 0 && now[i - 1] > best) { best = now[i - 1]; step = 1 }
            if (i > 1 && i % 2 == 1 && !again[i] && now[i - 2] > best) { best = now[i - 2]; step = 2 }
            if (best <= NEVER) continue
            next[i] = best + if (rest[i]) free else heard[base + label[i]]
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
