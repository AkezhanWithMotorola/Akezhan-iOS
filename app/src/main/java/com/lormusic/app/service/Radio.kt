package com.lormusic.app.service

import android.app.ActivityManager
import android.content.Context
import android.net.Uri
import android.os.Handler
import android.os.SystemClock
import androidx.annotation.OptIn
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import com.lormusic.app.model.Song
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.File
import java.io.FileInputStream
import java.nio.channels.FileChannel
import java.util.Calendar
import kotlin.random.Random

/** The name of the station is the same in every language. */
const val RADIO_NAME = "Радио Акежана"

/** Радио Акежана: the songs of the listener, mixed by AutoMix, with hosts and jingles. Everything of it is made on the phone. */
internal object RadioStation {
    var on by mutableStateOf(false)
        private set
    /** What was said last, and whether it is being said now. */
    var line by mutableStateOf<Line?>(null)
        internal set
    var speaking by mutableStateOf(false)
        internal set
    /** What the radio may play. */
    @Volatile var songs: List<Song> = emptyList()
        private set

    fun start(songs: List<Song>) { this.songs = songs; line = null; on = true }
    fun stop() { on = false; speaking = false }
}

/** How the listener wants the radio. */
internal class RadioWishes(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("radio", Context.MODE_PRIVATE)
    /** A host speaks between so many songs; 0 is never. */
    var every get() = prefs.getInt("every", 2); set(value) = prefs.edit().putInt("every", value).apply()
    /** Null for both of them in turns. */
    var host: Host? get() = Host.entries.getOrNull(prefs.getInt("host", -1)); set(value) = prefs.edit().putInt("host", value?.ordinal ?: -1).apply()
    var jingles get() = prefs.getBoolean("jingles", true); set(value) = prefs.edit().putBoolean("jingles", value).apply()
}

/** A piece which was recorded before: a jingle, or words of a host. */
internal class Clip(val file: String, val length: Long, val kind: String, val host: Host?, val text: String) {
    val item: MediaItem get() = MediaItem.Builder().setMediaId(kind).setUri("asset:///radio/$file").build()

    companion object {
        fun load(json: String): List<Clip> = org.json.JSONArray(json).let { all -> List(all.length()) { all.getJSONObject(it) }.map { c ->
            Clip(c.getString("file"), c.getLong("ms"), c.getString("kind"), c.optString("host").let { h -> Host.entries.firstOrNull { it.name == h } }, c.optString("text")) } }
    }
}

/** Where someone may speak. @property here in the ending song, and @property there the same moment in the next one, in milliseconds. */
internal data class Moment(val here: Long, val there: Long)

/**
 * The best moment for a host who speaks for [length] ms around the mix of two songs: where nobody sings, neither at the end of the first one nor at the
 * beginning of the next, and as near to the mix as possible.
 */
internal fun talkMoment(length: Long, mix: MixPlan, out: EdgeSound?, next: EdgeSound?, after: Long = 0): Moment {
    val end = mix.start + mix.overlap
    // The next song is heard from its cue on; until the end of the mix its time goes with its speed.
    fun there(here: Double) = if (here <= end) mix.cue + (here - mix.start - mix.enter) * mix.speed else mix.cue + (mix.overlap - mix.enter) * mix.speed.toDouble() + (here - end)
    val changes = mix.start + mix.overlap * (if (mix.style != null) mix.style.swap.coerceIn(.2, .8) else .5)
    fun sung(here: Double): Double {
        val first = if (here < end) (out?.sings(here, STEP) ?: 0.0) * (if (here < changes) 1.0 else .4) else 0.0
        val second = if (here > mix.start + mix.enter) (next?.sings(there(here), STEP) ?: 0.0) * (if (here < changes) .4 else 1.0) else 0.0
        return maxOf(first, second)
    }
    val from = (mix.start - length - 6000).coerceAtLeast(after); val to = end + 12_000
    val best = (from..maxOf(from, to) step 250).minByOrNull { start ->
        val steps = (length / STEP).toInt().coerceAtLeast(1)
        (0 until steps).sumOf { sung(start + it * STEP) } / steps +
            // Nobody listens to a greeting for a song which began long ago: the middle of the words belongs to the change.
            kotlin.math.abs(start + length / 2 - changes) / 60_000
    } ?: from
    return Moment(best, there(best.toDouble()).toLong())
}
private const val STEP = 500.0

/** Speaks into the music of [primary], which [mixer] mixes, while [RadioStation] is on. Lives as long as the player. */
@OptIn(UnstableApi::class)
internal class RadioHost(private val context: Context, private val primary: ExoPlayer, private val mixer: AutoMixEngine) {
    private class Talk(val from: String, val to: String, val items: List<MediaItem>, val length: Long, val lines: Map<Int, Line>) { var moment: Moment? = null }

    private val handler = Handler(primary.applicationLooper)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val wishes = RadioWishes(context)
    private val clips by lazy { runCatching { Clip.load(context.assets.open("radio/clips.json").bufferedReader().use { it.readText() }) }.getOrDefault(emptyList()) }
    private val heard = context.getSharedPreferences("radio_talk", Context.MODE_PRIVATE)
    private val random = Random(System.currentTimeMillis())
    private val loading = Mutex()
    @Volatile private var ears: TalkModel? = null
    /** Plays the hosts and the jingles. It does not ask for the audio focus: the music has it. */
    private var air: ExoPlayer? = null
    private var lines = emptyMap<Int, Line>()
    @Volatile private var was = false
    private var talk: Talk? = null
    private var preparing: Job? = null
    private var pair: Pair<String, String>? = null
    private var checking: Job? = null
    private var checked: String? = null
    private var song: String? = null
    private var count = 0
    private var pattern: String? = null
    private var lastHost = Host.TIMUR
    private var used = ArrayDeque<String>()
    private var file = 0
    private var look = 0L

    private val tick = object : Runnable {
        override fun run() {
            runCatching { update() }.onFailure { android.util.Log.w("Radio", "Off air", it); silence() }
            handler.postDelayed(this, if (!was) 400 else if (RadioStation.speaking || mixer.duck < 1f) 40 else 100)
        }
    }
    init { handler.post(tick) }

    private fun update() {
        if (!RadioStation.on || ExternalPlaybackSession.active) { if (was) off(); return }
        val current = primary.currentMediaItem ?: return
        if (!was) { was = true; count = 0; song = current.mediaId; open(current) }
        // Whoever pauses the music does not want to hear the host, either; and nobody speaks into a phone call, for which the system holds the music.
        val goes = primary.playWhenReady && primary.playbackSuppressionReason == Player.PLAYBACK_SUPPRESSION_REASON_NONE
        air?.let { if (RadioStation.speaking && it.playWhenReady != goes) it.playWhenReady = goes }
        duck()
        if (song != current.mediaId) { song = current.mediaId; count++ }
        refill()
        check()
        if (RadioStation.speaking) return
        val next = primary.nextMediaItemIndex.takeIf { it != C.INDEX_UNSET }?.let(primary::getMediaItemAt)
        val now = primary.currentPosition
        talk?.let { ready ->
            val moment = ready.moment
            if (ready.from == current.mediaId && ready.to == next?.mediaId) {
                val time = SystemClock.elapsedRealtime()
                // What is known of both songs gets better while they are listened to.
                if (time >= look) { look = time + 700; mixer.talkAt(ready.length, now)?.let { ready.moment = it } }
                ready.moment?.let { if (now >= it.here && now < it.here + 2500 && primary.isPlaying) speak(ready) }
            } else if (ready.to == current.mediaId && pair?.first == ready.from) {
                // The songs have changed already. Without a mix the first moment is as good as any.
                val at = moment?.there ?: 300
                if (now >= at - 100 && now < at + 4000) { if (primary.isPlaying) speak(ready) } else if (now >= at + 4000 || at > now + 60_000) talk = null
            } else talk = null
        }
        if (next == null || pair == current.mediaId to next.mediaId || talk != null) return
        val remaining = primary.duration - now
        if (primary.duration <= 0 || remaining > 62_000 || mixer.choosing) return
        pair = current.mediaId to next.mediaId
        preparing?.cancel()
        val every = wishes.every
        if (every > 0 && (count + 1) % every == 0) preparing = scope.launch { talk = write(current, next) }
        else if (wishes.jingles && every != 1 && (count + 1) % 3 == 0) clip("sweep")?.let { talk = Talk(current.mediaId, next.mediaId, listOf(it.item), it.length, emptyMap()) }
    }

    /** Down quickly, up slowly, as a hand at the desk would do it. */
    private fun duck() {
        val low = if (air?.currentMediaItem?.mediaId in JINGLES) .34f else .24f
        val to = if (RadioStation.speaking && primary.isPlaying) low else 1f
        val now = mixer.duck
        mixer.duck = if (to < now) maxOf(to, now * .82f) else minOf(to, now * 1.045f + .002f)
    }

    private fun speak(what: Talk) {
        talk = null
        lines = what.lines
        val player = air ?: ExoPlayer.Builder(context.applicationContext).build().also { made ->
            air = made
            made.addListener(object : Player.Listener {
                override fun onEvents(player: Player, events: Player.Events) {
                    lines[player.currentMediaItemIndex]?.takeIf { player.playWhenReady && player.playbackState == Player.STATE_READY }?.let { RadioStation.line = it }
                    if (player.playbackState == Player.STATE_ENDED || player.playerError != null) RadioStation.speaking = false
                }
            })
        }
        RadioStation.speaking = true
        player.setMediaItems(what.items)
        player.prepare()
        player.play()
    }

    /** The station goes on: a jingle at once, and a greeting as soon as it is made. */
    private fun open(current: MediaItem) {
        if (wishes.jingles) clip("open")?.let { speak(Talk("", "", listOf(it.item), it.length, emptyMap())) }
        if (wishes.every == 0) return
        scope.launch {
            val host = host(); val (hour, minute) = clock()
            // A slow phone may need too long for its own words: then something recorded is heard in time.
            val made = scope.async { say(RadioWords.greeting(host, about(current, null), hour, minute, random)) }
            val said = withTimeoutOrNull(17_000) { made.await() } ?: recorded(host) ?: return@launch
            // The jingle is not interrupted; and a greeting in the middle of a song would be strange.
            while (RadioStation.speaking) delay(50)
            if (RadioStation.on && primary.currentMediaItem?.mediaId == current.mediaId && primary.currentPosition < 25_000) speak(Talk("", "", listOf(said.first), said.second, mapOf(0 to said.third)))
        }
    }

    /** What is said between two songs, or null when that did not work. */
    private suspend fun write(current: MediaItem, next: MediaItem): Talk? {
        val host = host()
        val jingle = if (wishes.jingles && random.nextInt(3) > 0) clip("ident") else null
        val (item, length, line) = (if (random.nextInt(4) == 0) recorded(host) else null) ?: run {
            val (hour, minute) = clock()
            val (way, line) = RadioWords.between(host, about(current, mixer.tone(current)), about(next, mixer.tone(next)), hour, minute, random, pattern)
            pattern = way
            say(line) ?: recorded(host) ?: return null
        }
        return Talk(current.mediaId, next.mediaId, listOfNotNull(jingle?.item, item), length + (jingle?.length ?: 0), mapOf((if (jingle != null) 1 else 0) to line))
    }

    /** Words which were recorded before. */
    private fun recorded(host: Host) = clip("words", host)?.let { Triple(it.item, it.length, Line(host, it.text, "")) }

    /** Null when it did not work, or when the phone has no memory to spare for a voice. */
    private suspend fun say(line: Line): Triple<MediaItem, Long, Line>? = withContext(Dispatchers.Default) {
        runCatching {
            val sound = loading.withLock {
                if (!was || !roomy()) return@withContext null
                val sounds = Speech(read(Speech.FILE), WordList(read(Speech.WORDS))).use { it.write(line.spoken) }
                val network = context.assets.openFd(RadioVoice.FILE).use { f -> FileInputStream(f.fileDescriptor).channel.map(FileChannel.MapMode.READ_ONLY, f.startOffset, f.length) }
                RadioVoice(network).use { it.say(sounds, line.host.voice) }
            }
            val ready = studio(sound ?: return@withContext null, RadioVoice.RATE, line.host.air)
            // One is heard while the next one is written.
            val target = File(context.cacheDir, "radio/say-${file++ % 3}.wav")
            writeWave(target, ready, RadioVoice.RATE)
            Triple(MediaItem.Builder().setMediaId("say").setUri(Uri.fromFile(target)).build(), ready.size * 1000L / RadioVoice.RATE, line)
        }.onFailure { android.util.Log.w("Radio", "The host is silent", it) }.getOrNull()
    }
    private fun read(file: String) = context.assets.open(file).use { it.readBytes() }
    private fun roomy(): Boolean {
        val memory = ActivityManager.MemoryInfo().also { (context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager).getMemoryInfo(it) }
        return !memory.lowMemory && memory.availMem - memory.threshold > 500L * 1024 * 1024
    }

    private fun about(item: MediaItem, tone: TrackTone?) = OnAir(item.mediaMetadata.title?.toString().orEmpty(), item.mediaMetadata.artist?.toString().orEmpty(), tone?.bpm)
    private fun clock() = Calendar.getInstance().let { it.get(Calendar.HOUR_OF_DAY) to it.get(Calendar.MINUTE) }
    private fun host() = (wishes.host ?: if (lastHost == Host.ALIYA) Host.TIMUR else Host.ALIYA).also { lastHost = it }

    /** One which was not heard lately. */
    private fun clip(kind: String, host: Host? = null): Clip? {
        val all = clips.filter { it.kind == kind && (host == null || it.host == host) }
        val fresh = all.filter { it.file !in used }.ifEmpty { all }.randomOrNull(random) ?: return null
        used += fresh.file; while (used.size > 12) used.removeFirst()
        return fresh
    }

    /** The radio does not end. */
    private fun refill() {
        val left = primary.mediaItemCount - primary.currentMediaItemIndex
        if (left > 4 || RadioStation.songs.isEmpty()) return
        val lately = (maxOf(0, primary.mediaItemCount - RadioStation.songs.size / 2) until primary.mediaItemCount).map { primary.getMediaItemAt(it).mediaId }.toSet()
        val more = RadioStation.songs.filter { it.id !in lately }.shuffled(random).take(20)
        if (more.isEmpty()) return
        for (song in more) Recommended.taken[song.id] = song
        primary.addMediaItems(more.map { it.toMediaItem() })
    }

    /** What is not music is taken out before its turn comes. */
    private fun check() {
        val index = (primary.currentMediaItemIndex until minOf(primary.mediaItemCount, primary.currentMediaItemIndex + 4)).firstOrNull { !known(primary.getMediaItemAt(it)) } ?: return
        val item = primary.getMediaItemAt(index)
        if (checking?.isActive == true || checked == item.mediaId) return
        checked = item.mediaId
        checking = scope.launch {
            val talks = isTalk(item) ?: false
            heard.edit().putBoolean(item.mediaId, talks).apply()
            if (!talks || !RadioStation.on || primary.mediaItemCount < 2) return@launch
            val place = (0 until primary.mediaItemCount).firstOrNull { primary.getMediaItemAt(it).mediaId == item.mediaId } ?: return@launch
            primary.removeMediaItem(place)
        }
    }
    private fun known(item: MediaItem) = item.localConfiguration?.uri?.scheme !in FILES || heard.contains(item.mediaId)

    private suspend fun isTalk(item: MediaItem): Boolean? = runCatching {
        // Talk at two places of it is no intro of a song.
        listOf(20_000L, 70_000L).all { from ->
            val tape = hear(context, item, from) { rate -> Tape(rate, 8, 16000) }?.ear?.sound ?: return null
            if (tape.size < 16000) return null
            withContext(Dispatchers.Default) {
                val model = loading.withLock { if (!was) return@withContext false; ears ?: TalkModel(read(TalkModel.FILE)).also { ears = it } }
                TalkModel.isTalk(model.hear(tape))
            }
        }
    }.getOrNull()

    private fun silence() { talk = null; preparing?.cancel(); air?.stop(); RadioStation.speaking = false; mixer.duck = 1f }

    private fun off() {
        was = false
        silence()
        pair = null; checked = null
        checking?.cancel()
        air?.release(); air = null
        val ear = ears; ears = null
        kotlin.concurrent.thread(name = "radio off") { ear?.close() }
    }

    fun close() { handler.removeCallbacks(tick); scope.cancel(); off(); RadioStation.stop() }

    private companion object {
        val JINGLES = setOf("open", "ident", "sweep")
        val FILES = setOf("file", "content")
    }
}
