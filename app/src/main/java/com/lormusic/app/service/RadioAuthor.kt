package com.lormusic.app.service

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.content.Context
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.FileInputStream
import java.nio.ByteBuffer
import java.nio.FloatBuffer
import java.nio.LongBuffer
import java.nio.channels.FileChannel
import kotlin.math.exp
import kotlin.math.ln
import kotlin.random.Random

/** What a host is to write, and what is known about the moment. @property tempo how the next song goes, next to the one which ends. @property plays how often the listener has heard it. */
internal class Scene(val kind: Kind, val host: Host, val hour: Int, val tempo: Tempo = Tempo.EVEN, val plays: Int = 1) {
    enum class Kind(val mark: String) {
        /** The next song. */ NEXT("next"), /** What was asked for. */ REQUEST("request"), /** The same, but both hosts talk. */ DUO("duo"),
        /** Before a sampler, before the last one, and before the first one: when the station begins, and later. */ LINK("link"), LAST("last"), HELLO("hello"), AGAIN("again")
    }
    enum class Tempo(val mark: String) { EVEN("ровно"), FASTER("быстрее"), SLOWER("медленнее") }

    val marks get() = listOf(kind.mark, if (host == Host.ALIYA) "aliya" else "timur", when (hour) { in 5..10 -> "утро"; in 11..16 -> "день"; in 17..22 -> "вечер"; else -> "ночь" }, tempo.mark,
        if (plays >= 5) "часто" else if (plays == 0) "впервые" else "обычно")

    companion object {
        fun tempo(before: Double?, after: Double?): Tempo {
            if (before == null || after == null || before <= 0 || after <= 0) return Tempo.EVEN
            // 70 and 140 beats are the same pace.
            var by = after / before; while (by > 1.42) by /= 2; while (by < .71) by *= 2
            return if (by > 1.06) Tempo.FASTER else if (by < .94) Tempo.SLOWER else Tempo.EVEN
        }
    }
}

/**
 * Lorraine on the phone: a language model (ruGPT-3 small, taught with the lines of this station, see tools/radio/hosts.py) which writes what the hosts say. It draws word after word, so it does not say the
 * same twice. The names are not its business: it writes "{b}" for the song, "{a}" for the artist, "{o}" for "от" and the artist, and "{n}" for how often it was played.
 */
internal class RadioAuthor(network: ByteBuffer, list: ByteArray, taught: ByteArray) : AutoCloseable {
    /** @property sure how likely it finds its own words, the least likely one apart; the nearer to nothing the better. */
    class Written(val text: String, val sure: Double, val least: Double)

    private val environment = OrtEnvironment.getEnvironment()
    private val session: OrtSession = OrtSession.SessionOptions().use { it.setIntraOpNumThreads(2); environment.createSession(network, it) }
    /** The words, each with its length before it; the marks are the last ones. */
    private val words: List<ByteArray> = ArrayList<ByteArray>().also { all -> var at = 0; while (at < list.size) { val n = list[at].toInt() and 255; all += list.copyOfRange(at + 1, at + 1 + n); at += n + 1 } }
    private val marks: Map<String, Int> = HashMap<String, Int>().also { found -> for (i in words.indices.reversed()) { val word = String(words[i]); if (word == "<begin>") { found[word] = i; break }; found[word] = i } }

    /** What a word is made of: only Russian letters and signs, or something which no host says. */
    private val shown = words.map { String(it) }
    private val russian = BooleanArray(words.size) { Regex("[а-яёА-ЯЁ ,.!?:;«»—-]+").matches(shown[it]) }

    /** Which words may come next: a request has its song in it once, two speak only in a dialogue, and a line ends where a line of its kind can end. */
    private class Form(val scene: Scene) {
        private val named = scene.kind == Scene.Kind.NEXT || scene.kind == Scene.Kind.REQUEST || scene.kind == Scene.Kind.DUO
        private val bars = when (scene.kind) { Scene.Kind.DUO -> 1..1; Scene.Kind.HELLO, Scene.Kind.AGAIN -> 1..2; else -> 0..0 }
        private val used = HashSet<String>(); private var parts = 0; private var last = ' '
        fun ends() = if (named) "{b}" in used && parts in bars && last in ".!?" else parts in bars && last == ':'
        fun slot(word: String) = when (word) {
            "|" -> parts < bars.last && last in ".!?" && !(named && "{b}" in used)
            "{b}" -> named && word !in used && parts == bars.last; "{a}", "{o}" -> named && "{a}" !in used && "{o}" !in used && parts == bars.last
            "{n}" -> named && scene.plays >= 2 && word !in used; else -> false
        }
        /** Behind the colon a link is over. */
        fun word() = named || last != ':'
        fun take(word: String) { if (word == "|") parts++ else if (word[0] == '{') used += word; word.lastOrNull { it != ' ' }?.let { last = it } }
    }

    /** The sentences it was taught with, as numbers. */
    private val taught: Set<Int> = ByteBuffer.wrap(taught).asIntBuffer().let { b -> HashSet<Int>().apply { while (b.hasRemaining()) add(b.get()) } }

    /** Whether a sentence of [text] is its own, and not one it was taught with. Which words lead to the name does not count. */
    fun new(scene: Scene, text: String) = text.split(Regex("(?<=[.!?:|])\\s+|\\|")).map(::bare).any { it.isNotEmpty() && ("{b}" !in it || scene.kind == Scene.Kind.REQUEST) && it.hashCode() !in taught }
    private fun bare(text: String) = Regex("[а-яё]+|\\{\\w\\}").findAll(text.lowercase()).joinToString(" ") { it.value }

    /**
     * The best of several lines for [scene]: one which may be said, which is new, and of which the network is sure. When nothing new comes, one it was taught with is as good.
     * @param before what was said already.
     */
    fun compose(scene: Scene, random: Random, before: Set<String> = emptySet(), fits: (Scene, String) -> Boolean = RadioWords::fits, going: () -> Unit = {}): String? {
        var best: Written? = null; var plain: String? = null
        repeat(TRIES) {
            going(); val one = write(scene, random) ?: return@repeat
            if (one.text in before || one.least < LEAST || !fits(scene, one.text)) return@repeat
            if (!new(scene, one.text)) { plain = plain ?: one.text; return@repeat }
            if (one.sure > (best?.sure ?: UNSURE)) best = one
            if (one.sure > SURE_ENOUGH) return one.text
        }
        return best?.text ?: plain
    }

    /** One line, or null when it did not come to an end. About songs it speaks more freely than in a greeting. */
    fun write(scene: Scene, random: Random, heat: Double = if (scene.kind == Scene.Kind.NEXT || scene.kind == Scene.Kind.REQUEST || scene.kind == Scene.Kind.DUO) .9 else .7): Written? {
        var give = longArrayOf(marks.getValue("<begin>").toLong(), *scene.marks.map { marks.getValue("<$it>").toLong() }.toLongArray()); val end = marks.getValue("<end>")
        val text = java.io.ByteArrayOutputStream(); var held: OrtSession.Result? = null; val form = Form(scene); val first = marks.getValue("<begin>"); var sum = 0.0; var least = 0.0; var count = 0
        try {
            repeat(MOST) {
                val before = held; val ids = OnnxTensor.createTensor(environment, LongBuffer.wrap(give), longArrayOf(1, give.size.toLong()))
                val past = before?.get(1) as OnnxTensor? ?: OnnxTensor.createTensor(environment, FloatBuffer.allocate(0), longArrayOf(LAYERS.toLong(), 2, 1, HEADS.toLong(), 0, WIDE.toLong()))
                val said = session.run(mapOf("ids" to ids, "past" to past)); ids.close(); if (before == null) past.close() else before.close(); held = said
                val (next, likely) = draw((said[0] as OnnxTensor).floatBuffer, random, heat) { if (it == end) form.ends() else if (it >= first) form.slot(shown[it]) else russian[it] && form.word() } ?: return null; sum += likely; least = minOf(least, likely); count++
                if (next == end) return Written(text.toString("UTF-8").trim(), sum / count, least)
                text.write(words[next]); form.take(shown[next]); give = longArrayOf(next.toLong())
            }
        } finally { held?.close() }
        return null
    }

    /** One of the likely words; what is hardly ever said is never said. With it comes how likely it was. */
    private fun draw(scores: FloatBuffer, random: Random, heat: Double, may: (Int) -> Boolean): Pair<Int, Double>? {
        val n = scores.remaining(); val all = FloatArray(n).also(scores::get); val top = all.max()
        var every = 0.0; for (s in all) every += exp((s - top).toDouble()); val all1 = ln(every)
        val best = all.indices.filter { all[it] > top - 12 && may(it) }.ifEmpty { return null }.let { few -> val m = few.maxOf { all[it] }; few.filter { all[it] > m - 9 } }
        val likely = best.map { it to exp((all[it] - top) / heat) }.sortedByDescending { it.second }
        val whole = likely.sumOf { it.second }; var sum = 0.0; var kept = 0
        while (kept < likely.size && sum < SURE * whole) sum += likely[kept++].second
        var at = random.nextDouble() * sum
        for (i in 0 until kept) { at -= likely[i].second; if (at <= 0) return likely[i].first.let { it to all[it] - top - all1 } }
        return likely[0].first.let { it to all[it] - top - all1 }
    }

    override fun close() = session.close()

    companion object {
        const val FILE = "radio/host.onnx"
        const val WORDS = "radio/host.bin"
        const val TAUGHT = "radio/host.known"
        private const val LAYERS = 12; private const val HEADS = 12; private const val WIDE = 64
        private const val MOST = 60
        private const val SURE = .93
        private const val TRIES = 6
        private const val LEAST = -5.0
        private const val UNSURE = -1.35
        private const val SURE_ENOUGH = -.95

        /** Lets it write for [scenes], one line each; null where nothing useful came of it. @param fits whether a line may be said. */
        suspend fun write(context: Context, scenes: List<Scene>, random: Random, fits: (Scene, String) -> Boolean): List<String?> = withContext(Dispatchers.Default) {
            // What cannot be spoken need not be written.
            if (!Voices.roomy(context)) return@withContext scenes.map { null }
            try {
                Voices.loading.withLock {
                    val network = context.assets.openFd(FILE).use { f -> FileInputStream(f.fileDescriptor).channel.map(FileChannel.MapMode.READ_ONLY, f.startOffset, f.length) }
                    RadioAuthor(network, context.assets.open(WORDS).use { it.readBytes() }, context.assets.open(TAUGHT).use { it.readBytes() }).use { author ->
                        val job = coroutineContext[kotlinx.coroutines.Job]; val before = HashSet<String>()
                        scenes.map { scene -> author.compose(scene, random, before, fits) { if (job?.isActive == false) throw CancellationException() }?.also(before::add) }
                    }
                }
            } catch (e: CancellationException) { throw e } catch (e: Throwable) { android.util.Log.w("Radio", "Nobody writes", e); scenes.map { null } }
        }
    }
}
