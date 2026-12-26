package com.lormusic.app.service

import android.app.ActivityManager
import android.content.Context
import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import com.lormusic.app.model.Song
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileInputStream
import java.nio.channels.FileChannel
import kotlin.math.abs
import kotlin.random.Random

/** The hosts at their microphone. */
internal class Voices(private val context: Context) {
    private fun read(file: String) = context.assets.open(file).use { it.readBytes() }
    private fun roomy() = Companion.roomy(context)

    /** What a host says, spoken, as it comes from a studio. Null when it did not work, or when the phone has no memory to spare for a voice. */
    suspend fun say(line: Line): Sound? = all(listOf(listOf(line))).firstOrNull()?.let { part -> withContext(Dispatchers.Default) { wide(part[0], RadioVoice.RATE) } }

    /** Several lines one after the other, as people talk. Returns also when each begins. */
    suspend fun talk(lines: List<Line>): Pair<Sound, List<Pair<Double, Line>>>? = all(listOf(lines)).firstOrNull()?.takeIf { it.size == lines.size }?.let { parts -> withContext(Dispatchers.Default) {
        val gap = RadioVoice.RATE * 190 / 1000; val whole = FloatArray(parts.sumOf { it.size } + gap * (parts.size - 1)); var at = 0
        val begins = parts.mapIndexed { i, p -> p.copyInto(whole, at); (at * 1000.0 / RadioVoice.RATE to lines[i]).also { at += p.size + gap } }
        wide(whole, RadioVoice.RATE) to begins
    } }

    /**
     * Many things to say, each in parts, with the voice opened only once. One channel at [RadioVoice.RATE].
     * @param go whether there is still time for one more, and @param done how many there are. What is missing at the end was not said.
     */
    suspend fun all(texts: List<List<Line>>, go: () -> Boolean = { true }, done: (Int) -> Unit = {}): List<List<FloatArray>> = withContext(Dispatchers.Default) {
        val result = ArrayList<List<FloatArray>>()
        runCatching {
            loading.withLock {
                if (!roomy()) return@withContext result
                val sounds = Speech(read(Speech.FILE), WordList(read(Speech.WORDS))).use { speech -> texts.map { parts -> parts.map { speech.write(it.spoken) } } }
                val network = context.assets.openFd(RadioVoice.FILE).use { f -> FileInputStream(f.fileDescriptor).channel.map(FileChannel.MapMode.READ_ONLY, f.startOffset, f.length) }
                RadioVoice(network).use { voice ->
                    // The same few words before a song are said once.
                    val known = HashMap<String, FloatArray>()
                    for ((lines, parts) in texts.zip(sounds)) {
                        ensureActive()
                        if (!go()) return@use
                        result += parts.zip(lines).map { (text, line) -> known.getOrPut("${line.host} $text") { studio(voice.say(text, line.host.voice) ?: return@use, RadioVoice.RATE, line.host.air) } }
                        done(result.size)
                    }
                }
            }
        }.onFailure { if (it is CancellationException) throw it; android.util.Log.w("Radio", "The host is silent", it) }
        result
    }

    companion object {
        /** Voices and other large networks one after the other: together they would take too much memory. */
        /** Whether the phone has memory to spare for a network of this size. */
        fun roomy(context: Context): Boolean {
            val memory = ActivityManager.MemoryInfo().also { (context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager).getMemoryInfo(it) }
            return !memory.lowMemory && memory.availMem - memory.threshold > 500L * 1024 * 1024
        }
        val loading = Mutex()
    }
}

/**
 * Makes the samplers out of songs: listens to them, finds their best moments, puts them into an order in which tempo and key change little, and lets a host name each.
 * @param spots the best moments of a song and @param tone its tempo and key.
 */
@OptIn(UnstableApi::class)
internal class SamplerDesk(private val context: Context, private val maker: RadioMaker, private val finder: Teasers, private val voices: Voices, private val random: Random,
    private val spots: suspend (Song, MediaItem) -> Spots?, private val tone: suspend (MediaItem) -> TrackTone?, private val author: suspend (List<Scene>) -> List<String?> = { emptyList() }) {

    /**
     * @param songs of them those which can be used are taken; when [fixed] the first one stays the first. @param quiet waits until a voice may be opened. @param left milliseconds until it must be ready.
     * @param done how many songs are finished, listening being the first half. Returns also the songs in the order in which they are heard.
     */
    suspend fun make(songs: List<Song>, start: Boolean, host: Host, jingles: Boolean, fixed: Boolean, left: () -> Long = { Long.MAX_VALUE }, quiet: suspend () -> Unit = {}, done: (Int) -> Unit = {}): Pair<Made, List<Song>>? {
        class Found(val song: Song, val item: MediaItem, val spot: Spot, val tone: TrackTone?) { val key = tone?.key?.takeIf { tone.sure >= SURE } }
        val found = ArrayList<Found>(); var calm: Spot? = null
        for ((n, song) in songs.withIndex()) {
            // A host needs some seconds for every song, too.
            if (found.size == MOST || found.size >= LEAST && left() < 12_000 + 5_000L * found.size) break
            if (!RadioWords.speakable(song.title) || found.any { RadioWords.clean(it.song.title).equals(RadioWords.clean(song.title), true) }) { if (n == 0 && fixed) return null else continue }
            val item = song.toMediaItem(); val all = spots(song, item); val spot = all?.let { finder.any(it, random) }
            if (spot == null) { if (n == 0 && fixed) return null else continue }
            if (found.isEmpty()) calm = all.calm
            found += Found(song, item, spot, tone(item)); done(found.size)
        }
        if (found.size < LEAST) return null
        val row = arrayListOf(found.removeAt(0))
        while (found.isNotEmpty()) { val now = row.last(); row += found.removeAt(found.indices.minByOrNull { far(now.spot.beat, now.key, found[it].spot.beat, found[it].key) }!!) }
        quiet()
        val hour = java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY)
        // Every word before the songs is written for this row of them.
        val written = if (left() < 20_000 + 5_000L * row.size) emptyList() else author(row.indices.map { Scene(if (it == 0) (if (start) Scene.Kind.HELLO else Scene.Kind.AGAIN) else if (it == row.lastIndex) Scene.Kind.LAST else Scene.Kind.LINK, host, hour) })
        val texts = RadioWords.samplers(host, row.map { OnAir(it.song.title, it.song.artist) }, start, random, written) ?: return null
        val said = voices.all(texts, { left() > 9_000 }) { done(MOST + it) }
        if (said.size < LEAST) return null
        val ready = said.indices.map { i ->
            val one = row[i]; lateinit var self: Sampler
            self = Sampler(one.song, one.spot, one.key, one.tone, texts[i], said[i]) { finder.cut(one.item, one.spot.from - self.before, self.before + one.spot.length + self.after, self.before + one.spot.length * .95) }
            self
        }
        val first = row[0]; val own = calm?.let { c -> finder.cut(first.item, c.from, c.length + 12)?.let { it to c.length } }
        val made = maker.samplers(ready, Tune(calm?.beat ?: first.spot.beat ?: first.tone?.bpm?.let { 60_000 / it }, first.key, first.tone), own, start, jingles) ?: return null
        return made to ready.map { it.song }
    }

    companion object {
        /** More of them nobody wants to hear at once, and fewer are none. */
        const val MOST = 10
        const val LEAST = 3
        private const val SURE = .35

        /** How much changes from one song to another: tempo first (70 goes with 140), then the key. */
        fun far(beat: Double?, key: Key?, other: Double?, next: Key?): Double =
            (if (beat == null || other == null) .3 else MixModel.log2(other / beat).let { abs(it - Math.rint(it)) }) + (if (key == null || next == null) .03 else if (key == next) 0.0 else if (key.near(next)) .015 else .06)
    }
}

/**
 * Samplers for the next time the station is turned on: ten songs cannot be listened to while somebody waits, so they are made before, and lie ready.
 * They are heard once; then new ones are made while the radio plays.
 */
internal class SamplerShelf(context: Context) {
    private val app = context.applicationContext
    private val sound = File(app.filesDir, "radio/samplers.wav"); private val card = File(app.filesDir, "radio/samplers.json")
    private val wishes = RadioWishes(app)
    /** Whoever has chosen another host since does not want to hear the old one. */
    private fun mark() = "1:${wishes.host}:${wishes.every == 0}:${wishes.jingles}"

    private fun look(): JSONObject? = runCatching { JSONObject(card.readText()) }.getOrNull()?.takeIf { it.optString("mark") == mark() && sound.length() > 100_000 }
    val ready get() = look() != null

    fun keep(made: Made, songs: List<Song>) {
        card.delete(); made.sound.write(sound)
        card.writeText(JSONObject().put("mark", mark()).put("tail", made.tail).put("songs", JSONArray(songs.map { it.id })).put("lines", JSONArray(made.lines.map { (at, l) -> JSONArray(listOf(at, l.host.name, l.shown)) })).toString())
    }

    /** The samplers and the songs in them, when all of these are still among [songs]. They are gone afterwards. */
    fun take(songs: List<Song>): Pair<Song, List<Song>>? {
        val o = look() ?: return null; card.delete()
        return runCatching {
            val known = songs.associateBy { it.id }; val row = o.getJSONArray("songs").let { a -> List(a.length()) { known[a.getString(it)] ?: return null } }
            val lines = o.getJSONArray("lines").let { a -> List(a.length()) { a.getJSONArray(it).let { l -> l.getDouble(0) to Line(Host.valueOf(l.getString(1)), l.getString(2), "") } } }
            Breaks.adopt(app, sound, o.getDouble("tail"), lines, SAMPLERS).song to row
        }.getOrNull()
    }

    companion object {
        const val SAMPLERS = "Пробники"

        /** Makes them out of [songs], which come in the order in which they are wanted, when there are none. [done] tells how far it is, 0 to 1. Listens and speaks for a minute or more. */
        suspend fun fill(context: Context, songs: List<Song>, quiet: suspend () -> Unit = {}, done: (Float) -> Unit = {}): Boolean {
            val shelf = SamplerShelf(context); val wishes = shelf.wishes
            if (shelf.ready) return true
            if (wishes.every == 0) return false
            return withContext(Dispatchers.Default) {
                runCatching {
                    val model = MixModel.of(context) ?: return@withContext false; val random = Random(System.currentTimeMillis()); val finder = Teasers(context)
                    TrackAnalyzer(context).use { ears ->
                        // Only what lies on the phone: nobody has asked for anything yet.
                        val own = songs.filter { !ears.remote(it.toMediaItem()) }.take(SamplerDesk.MOST * 2)
                        val (made, row) = SamplerDesk(context, RadioMaker(context, random), finder, Voices(context), random, { song, item -> finder.find(item, song.durationMs, ears::ears, true) }, { ears.tone(it, model) }, { RadioDirector(context, random).write(it) })
                            .make(own, true, wishes.host ?: Host.entries.random(random), wishes.jingles, false, quiet = quiet) { done(it / (2f * SamplerDesk.MOST)) } ?: return@withContext false
                        withContext(Dispatchers.IO) { shelf.keep(made, row) }
                    }
                    true
                }.onFailure { if (it is CancellationException) throw it; android.util.Log.w("Radio", "No samplers", it) }.getOrDefault(false)
            }
        }
    }
}
