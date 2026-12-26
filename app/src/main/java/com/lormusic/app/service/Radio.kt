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
    /** What Lorraine thinks about the evening, in a few words, when she is connected. */
    var note by mutableStateOf<String?>(null)
    /** Whether the hosts say what the model on the phone writes; null as long as nobody has written anything. */
    var ownWords by mutableStateOf<Boolean?>(null)
        internal set
    /** How far the samplers for the next start are, 0 to 1; null when nobody makes them. */
    var samplers by mutableStateOf<Float?>(null)
        internal set
    /** What was asked for at the request desk. */
    val orders = androidx.compose.runtime.mutableStateListOf<Order>()
    /** What the radio may play. */
    @Volatile var songs: List<Song> = emptyList()
        private set

    fun start(songs: List<Song>) { this.songs = songs; line = null; note = null; on = true }
    fun stop() { if (on) orders.clear(); on = false; speaking = false }

    /** Asks for a song in one's own words. It comes when the one which plays has ended. */
    fun order(text: String) { if (text.isNotBlank()) { orders.removeAll { it.state == Order.State.MISSING }; orders += Order(text.trim().take(200)) } }
}

/** A request. */
internal class Order(val text: String) {
    enum class State { NEW, SEARCHING, WAITING, PLAYING, MISSING }
    var state by mutableStateOf(State.NEW)
        internal set
    var song by mutableStateOf<Song?>(null)
        internal set
}

/** How the listener wants the radio. */
internal class RadioWishes(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("radio", Context.MODE_PRIVATE)
    /** A host speaks between so many songs; 0 is never. */
    var every get() = prefs.getInt("every", 1); set(value) = prefs.edit().putInt("every", value).apply()
    /** Null for both of them in turns. */
    var host: Host? get() = Host.entries.getOrNull(prefs.getInt("host", -1)); set(value) = prefs.edit().putInt("host", value?.ordinal ?: -1).apply()
    var jingles get() = prefs.getBoolean("jingles", true); set(value) = prefs.edit().putBoolean("jingles", value).apply()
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

/** Runs the air over [primary], whose songs [mixer] mixes, while [RadioStation] is on: Lorraine decides, the desk builds, the hosts speak. Lives as long as the player. */
@OptIn(UnstableApi::class)
internal class RadioHost(private val context: Context, private val primary: ExoPlayer, private val mixer: AutoMixEngine) {
    /** What is said over the change of two songs. @property until when it has faded away. @property thin whether it brings music of its own, because there is hardly any. */
    private class Talk(val from: String, val to: String, val file: File, val length: Long, val anchor: Double?, val lines: List<Pair<Double, Line>>, val until: Double, val thin: Boolean) { var moment: Moment? = null }

    private val handler = Handler(primary.applicationLooper)
    // What goes wrong while something is prepared costs an announcement, not the music.
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate + CoroutineExceptionHandler { _, e -> android.util.Log.w("Radio", "Not ready", e) })
    private val wishes = RadioWishes(context)
    private val random = Random(System.currentTimeMillis())
    private val director = RadioDirector(context, random)
    private val maker = RadioMaker(context, random)
    private val voices = Voices(context)
    private val finder = Teasers(context)
    private val samplers = SamplerDesk(context, maker, finder, voices, random, { _, item -> spots(item) }, { mixer.tone(it, true) }, { director.write(it) })
    private var filling: Job? = null
    private var filled = 0
    /** How long the song still plays, for those who may not ask the player itself. */
    @Volatile private var ends = 0L
    private val heard = context.getSharedPreferences("radio_talk", Context.MODE_PRIVATE)
    private val prefs = context.getSharedPreferences("radio", Context.MODE_PRIVATE)
    @Volatile private var ears: TalkModel? = null
    /** Plays the hosts. It does not ask for the audio focus: the music has it. */
    private var air: ExoPlayer? = null
    @Volatile private var was = false
    private var talk: Talk? = null
    /** What [air] has been given, and whether it was told to begin. */
    private var loaded: Talk? = null
    private var begun = false
    private var preparing: Job? = null
    private var pair: Pair<String, String>? = null
    private var building: Job? = null
    private var builtFor: Pair<String, String>? = null
    private var checking: Job? = null
    private var checked: String? = null
    private var deciding: Job? = null
    private var act: Act? = null
    private var song: String? = null
    private var count = 0
    private var since = 0
    private var pattern: String? = null
    private val said = ArrayDeque<String>()
    private val lately = ArrayDeque<String>()
    private var plays = emptyMap<String, Int>()
    private var lastHost = Host.TIMUR
    private var file = 0
    private var look = 0L
    /** How long the player of the hosts takes until something is heard, measured every time. */
    private var lag = prefs.getFloat("lag", 90f)
    private var measured = true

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
        if (!was) { was = true; count = 0; since = LONG; song = null; begin() }
        val here = Breaks[current.mediaId]
        if (song != current.mediaId) { song = current.mediaId; changed(current, here) }
        // Whoever pauses the music does not want to hear the host, either; and nobody speaks into a phone call, for which the system holds the music.
        val goes = primary.playWhenReady && primary.playbackSuppressionReason == Player.PLAYBACK_SUPPRESSION_REASON_NONE
        air?.let { if (begun && RadioStation.speaking && it.playWhenReady != goes) it.playWhenReady = goes }
        for (order in RadioStation.orders.filter { it.state == Order.State.NEW }) take(order)
        val now = primary.currentPosition; ends = primary.duration - now
        if (here != null) {
            if (!begun) { val line = here.lines.lastOrNull { it.first <= now }; line?.let { RadioStation.line = it.second }; RadioStation.speaking = line != null && now < line.first + 900 + line.second.shown.length * 72 && primary.isPlaying }
            duck(); return
        }
        follow(); duck(); refill(); check(); tidy(now); fill()
        if (RadioStation.speaking) return
        val next = primary.nextMediaItemIndex.takeIf { it != C.INDEX_UNSET }?.let(primary::getMediaItemAt)
        talk?.let { ready -> meet(ready, current, next, now) }
        if (next == null || primary.duration <= 0) return
        val remaining = primary.duration - now; val two = current.mediaId to next.mediaId
        if (Breaks.isOne(next.mediaId) || talk != null) return
        val order = RadioStation.orders.firstOrNull { it.state == Order.State.WAITING && it.song?.id == next.mediaId }
        if (builtFor != two && remaining > 16_000 && !mixer.busy) {
            if (order != null) build(two, "Стол заказов") { desk(next) }
            else if (act?.kind == Act.Kind.TEASERS && !mixer.choosing) build(two, SamplerShelf.SAMPLERS) { samplers(next) }
        }
        // It took too long: then at least the name of the next song is said.
        if (building?.isActive == true && builtFor == two) { if (remaining > 28_000) return; building?.cancel() }
        if (pair == two || remaining > 62_000 || mixer.choosing || deciding?.isActive == true && remaining > 45_000) return
        pair = two
        preparing?.cancel()
        val every = wishes.every; val decided = act?.takeIf { it.kind != Act.Kind.TEASERS } ?: Act(Act.Kind.NAME)
        preparing = when {
            order == null && (decided.kind == Act.Kind.QUIET || every == 0 || (count - 1) % every != 0) -> if (wishes.jingles && count % 3 == 0) scope.launch { talk = write(current, next, null) } else null
            else -> scope.launch { talk = write(current, next, decided) }
        }
    }

    /** The station has just been turned on. */
    private fun begin() {
        lately.clear(); said.clear()
        scope.launch {
            plays = withContext(Dispatchers.IO) { Recommended.plays() }
            // The first songs play already while she thinks about the ones after them.
            val (order, why) = director.playlist(RadioStation.songs.let { all -> director.order(all, plays, Recommended.loved, emptySet()) }, plays, Recommended.loved, clock().first) ?: return@launch
            RadioStation.note = why
            val from = primary.currentMediaItemIndex + 1 + (if (Breaks.isOne(primary.currentMediaItem?.mediaId)) 1 else 0)
            if (!was || mixer.busy || from >= primary.mediaItemCount) return@launch
            val stay = (0 until from).map { primary.getMediaItemAt(it).mediaId }.toSet(); val asked = SharedPlayerHolder.chosen.toSet()
            val rest = (from until primary.mediaItemCount).map(primary::getMediaItemAt); val new = order.filter { it.id !in stay && it.id !in asked }
            for (song in new) Recommended.taken[song.id] = song
            val names = new.map { it.id }.toSet()
            primary.replaceMediaItems(from, primary.mediaItemCount, rest.filter { it.mediaId in asked } + new.map { it.toMediaItem() } + rest.filter { it.mediaId !in names && it.mediaId !in asked })
        }
    }

    /** Another song has begun: what comes after it is decided now, while there is time. */
    private fun changed(current: MediaItem, here: Break?) {
        act = null; deciding?.cancel()
        for (order in RadioStation.orders.toList()) if (order.state == Order.State.PLAYING) RadioStation.orders.remove(order) else if (order.song?.id == current.mediaId && order.state == Order.State.WAITING) order.state = Order.State.PLAYING
        if (here != null) { if (here.song.title == SamplerShelf.SAMPLERS) since = 0; return }
        count++; since++
        lately += current.mediaId; while (lately.size > 40) lately.removeFirst()
        deciding = scope.launch {
            delay(3000)
            while (mixer.choosing || primary.duration <= 0) delay(400)
            val from = primary.currentMediaItemIndex + 1; val (hour, minute) = clock()
            val coming = (from until minOf(primary.mediaItemCount, from + 12)).map(primary::getMediaItemAt).filterNot { Breaks.isOne(it.mediaId) }.map { it.mediaId to about(it, mixer.tone(it)) }
            val waiting = RadioStation.orders.any { it.state != Order.State.PLAYING && it.state != Order.State.MISSING }
            val decided = director.act(OnTheAir(about(current, mixer.tone(current)), coming, hour, minute, since, count, said.toList(), waiting))
            act = decided; decided.why?.let { RadioStation.note = it }
            // She wants another song to follow.
            val place = primary.currentMediaItemIndex + 1
            if (decided.next != null && place < primary.mediaItemCount && primary.getMediaItemAt(place).mediaId.let { it != decided.next && it !in SharedPlayerHolder.chosen && !Breaks.isOne(it) } && !mixer.busy && primary.duration - primary.currentPosition > 50_000) {
                val at = (place until primary.mediaItemCount).firstOrNull { primary.getMediaItemAt(it).mediaId == decided.next } ?: return@launch
                SharedPlayerHolder.chosen += decided.next; primary.moveMediaItem(at, place)
            }
        }
    }

    /** Down quickly, up slowly, as a hand at the desk would do it. While the name of the station is sung, a little more of the music stays. */
    private fun duck() {
        val ready = loaded; val at = air?.currentPosition ?: 0
        val low = if (ready == null) 1f else if (ready.thin) .16f else if (at < (ready.lines.firstOrNull()?.first ?: 1e9) - 500) .38f else .3f
        val to = if (begun && RadioStation.speaking && primary.isPlaying && at < (ready?.until ?: 0.0)) low else 1f
        val now = mixer.duck
        mixer.duck = if (to < now) maxOf(to, now * .84f) else minOf(to, now * 1.045f + .002f)
    }

    /** Waits for the moment of [ready], and begins on time. */
    private fun meet(ready: Talk, current: MediaItem, next: MediaItem?, now: Long) {
        val moment = ready.moment
        if (ready.from == current.mediaId && ready.to == next?.mediaId) {
            val time = SystemClock.elapsedRealtime()
            // What is known of both songs gets better while they are listened to; but shortly before the moment it stays.
            if (time >= look && (moment == null || moment.here - now > 2500)) { look = time + 700; mixer.talkAt(ready.length, now + 400, ready.anchor)?.let { ready.moment = it } }
            ready.moment?.let {
                val left = it.here - now
                if (left < 6000 && loaded !== ready) load(ready)
                if (left in -2500L..400L && primary.isPlaying) speak(ready, left)
            }
        } else if (ready.to == current.mediaId && pair?.first == ready.from) {
            // The songs have changed already. Without a mix the first moment is as good as any.
            val at = moment?.there ?: 300
            if (now >= at - 400 && now < at + 4000) { if (primary.isPlaying) speak(ready, at - now) } else if (now >= at + 4000 || at > now + 60_000) talk = null
        } else talk = null
    }

    private fun load(ready: Talk) {
        val player = air ?: ExoPlayer.Builder(context.applicationContext).build().also { made ->
            air = made
            made.addListener(object : Player.Listener { override fun onEvents(player: Player, events: Player.Events) { if (begun && (player.playbackState == Player.STATE_ENDED || player.playerError != null)) { begun = false; loaded = null; RadioStation.speaking = false } } })
        }
        begun = false; loaded = ready
        player.playWhenReady = false
        player.setMediaItem(MediaItem.fromUri(Uri.fromFile(ready.file)))
        player.prepare()
    }

    private fun speak(ready: Talk, left: Long) {
        talk = null
        if (loaded !== ready) load(ready)
        RadioStation.speaking = true
        val from = song
        handler.postDelayed({
            if (loaded !== ready || !RadioStation.on) return@postDelayed
            if (!primary.isPlaying && song == from) { RadioStation.speaking = false; loaded = null; return@postDelayed }
            begun = true; measured = false; air?.play()
        }, (left - lag.toLong()).coerceAtLeast(0))
    }

    /** Which line is heard, and how late it began. */
    private fun follow() {
        val ready = loaded ?: return; val player = air ?: return
        if (!begun || !player.isPlaying) return
        val at = player.currentPosition
        ready.lines.lastOrNull { it.first <= at + 150 }?.let { if (RadioStation.line !== it.second) RadioStation.line = it.second }
        val here = ready.moment?.here
        if (!measured && at > 700 && song == ready.from && here != null) {
            measured = true; val late = primary.currentPosition - here - at
            if (kotlin.math.abs(late) < 400) { lag = (lag + late * .5f).coerceIn(0f, 400f); prefs.edit().putFloat("lag", lag).apply() }
        }
    }

    /** What is laid over the change of two songs. @param act null for the name of the station alone. */
    private suspend fun write(current: MediaItem, next: MediaItem, act: Act?): Talk? {
        val here = mixer.tone(current); val begins = about(next, mixer.tone(next)); val host = act?.host ?: host()
        var line: Line? = null; var call: String? = null; var talked = emptyList<Line>()
        if (act != null) {
            line = act.say?.let { if (act.next == null || act.next == next.mediaId) RadioWords.written(host, it) else null }
            if (line == null) {
                // Two of them talk now and then, when nobody has asked for one of them alone.
                val kind = if (wishes.host == null && random.nextInt(4) == 0) Scene.Kind.DUO else Scene.Kind.NEXT; val known = act.kind == Act.Kind.STORY || kind == Scene.Kind.DUO || random.nextBoolean()
                val scene = Scene(kind, host, clock().first, Scene.tempo(here?.bpm, begins.bpm), if (known) begins.plays else 1)
                talked = director.write(listOf(scene), listOf(begins)).firstOrNull()?.let { RadioWords.composed(scene, it, begins) }.orEmpty(); line = talked.firstOrNull()
            }
            line = line ?: (if (act.kind == Act.Kind.STORY) RadioWords.story(host, begins, random) ?: clock().let { (h, m) -> RadioWords.between(host, about(current, here), begins, h, m, random, pattern).also { pattern = it.first }.second } else null)
                ?: RadioWords.name(host, begins, random, pattern)?.also { pattern = it.first }?.second
            call = if (!wishes.jingles || act.kind == Act.Kind.LOGO) null else if (act.kind == Act.Kind.STORY) (if (begins.plays >= 5) "hit" else if (begins.plays == 0) "new" else null) else "next".takeIf { random.nextInt(3) > 0 }
        }
        val sung = wishes.jingles && (act == null || act.kind == Act.Kind.LOGO)
        val both = if (talked.size > 1) voices.talk(talked) else null
        val voice = both?.first ?: if (talked.size > 1) null else line?.let { voice(it) }
        // Without memory for a voice something recorded is heard.
        val spare = if (line != null && voice == null) maker.pick("words") { it.host == host } else null
        val sound = voice ?: spare?.let { maker.open(it) }; val words = if (voice != null) line else spare?.let { Line(host, it.text, "") }
        val thin = mixer.quietAt(9000)
        val made = maker.talk(sound, words, Tune(here), call, sung, thin, both?.second.orEmpty().drop(1)) ?: return null
        words?.let { said += it.shown; while (said.size > 8) said.removeFirst() }
        val target = File(context.cacheDir, "radio/say-${file++ % 3}.wav")
        withContext(Dispatchers.IO) { made.sound.write(target) }
        return Talk(current.mediaId, next.mediaId, target, made.sound.ms.toLong(), made.anchor, made.lines, made.sound.until(.035), thin)
    }

    /** Puts a piece of radio between two songs, when it is ready in time and both are still there. */
    private fun build(two: Pair<String, String>, title: String, what: suspend () -> Made?) {
        row = emptyList()
        builtFor = two
        building?.cancel(); preparing?.cancel(); talk = null
        building = scope.launch {
            val made = what()?.takeIf { it.sound.ms > 3000 }
            val index = primary.currentMediaItemIndex
            fun fits() = was && primary.currentMediaItem?.mediaId == two.first && index + 1 < primary.mediaItemCount && primary.getMediaItemAt(index + 1).mediaId == two.second && !mixer.busy && primary.duration - primary.currentPosition > 9000 + made!!.lead
            if (made == null || !fits()) { if (act?.kind == Act.Kind.TEASERS) act = Act(Act.Kind.NAME); return@launch }
            val ready = Breaks.keep(context, made, title)
            if (!fits()) return@launch
            SharedPlayerHolder.chosen += two.second
            primary.addMediaItem(index + 1, ready.song.toMediaItem())
            // What was announced comes in the order in which it was announced.
            for ((n, id) in row.drop(1).withIndex()) {
                val place = index + 3 + n; val there = (place until primary.mediaItemCount).firstOrNull { primary.getMediaItemAt(it).mediaId == id } ?: break
                SharedPlayerHolder.chosen += id; if (there != place) primary.moveMediaItem(there, place)
            }
        }
    }
    /** The songs which the samplers told of. */
    private var row = emptyList<String>()

    /** Samplers with the names of the songs; when nobody may or can speak, short pieces without. */
    private suspend fun samplers(next: MediaItem): Made? {
        val rest = (primary.currentMediaItemIndex + 2 until minOf(primary.mediaItemCount, primary.currentMediaItemIndex + 26)).map(primary::getMediaItemAt).filterNot { Breaks.isOne(it.mediaId) }
        // AutoMix may begin a minute before the end, and then it is too late.
        fun left() = ends - MIXED
        if (wishes.every > 0) samplers.make((listOf(next) + rest).mapNotNull(::songOf), false, host(), wishes.jingles, true, ::left)?.let { (made, songs) -> row = songs.map { it.id }; return made }
        return if (left() > 15_000) teasers(next) else null
    }

    /** Makes the samplers with which the station begins the next time, while there is nothing else to do. */
    private fun fill() {
        if (filling?.isActive == true || filled >= 2 || count < 2 || building?.isActive == true || preparing?.isActive == true || wishes.every == 0) return
        filled++
        filling = scope.launch {
            val songs = director.order(RadioStation.songs, plays, Recommended.loved, lately.toSet())
            // The hosts of this evening come first: whoever makes something for tomorrow waits for them.
            SamplerShelf.fill(context, songs, { withContext(Dispatchers.Main) { while (building?.isActive == true || preparing?.isActive == true || primary.duration - primary.currentPosition < 130_000 && primary.duration > 170_000) delay(1000) } })
        }
    }

    private suspend fun desk(next: MediaItem): Made? {
        val tone = mixer.tone(next, true); val host = host()
        val song = about(next, tone); val scene = Scene(Scene.Kind.REQUEST, host, clock().first)
        val line = if (wishes.every == 0) null else director.write(listOf(scene), listOf(song)).firstOrNull()?.let { RadioWords.composed(scene, it, song) }?.singleOrNull() ?: RadioWords.order(host, song, random)
        return coroutineScope {
            val voice = async { line?.let { voice(it) } }; val spots = spots(next); val own = spots?.calm?.let { calm(next, it) }; val said = voice.await()
            maker.desk(said, line.takeIf { said != null }, tune(tone, spots), own)
        }
    }

    /** The first one is the next song, the others are from the songs after it. */
    private suspend fun teasers(next: MediaItem): Made? {
        val from = primary.currentMediaItemIndex + 2
        val rest = (from until minOf(primary.mediaItemCount, from + 24)).map(primary::getMediaItemAt).filterNot { Breaks.isOne(it.mediaId) }
        val ready = ArrayList<Teaser>(); var first: Spots? = null
        for (item in listOf(next) + rest) {
            // The end of the song which plays is near.
            if (ready.size == MOST || ready.size >= 2 && primary.duration - primary.currentPosition < MIXED) break
            val song = songOf(item) ?: continue; val spots = spots(item)
            if (item === next) first = spots
            val spot = spots?.let { finder.any(it, random) }
            if (spot == null) { if (item === next) return null else continue }
            val beat = VoiceEffects.within(spot.beat ?: 500.0); val before = minOf(beat * 2, spot.from)
            val sound = finder.cut(item, spot.from - before, before + spot.length + beat * 2) ?: if (item === next) return null else continue
            ready += Teaser(song, spot, sound, before)
        }
        if (ready.size < 3) return null
        // From one to the next as little changes in tempo as possible.
        val row = arrayListOf(ready.removeAt(0))
        while (ready.isNotEmpty()) { val now = row.last().spot.beat; row += ready.removeAt(ready.indices.minByOrNull { i -> val b = ready[i].spot.beat; if (now == null || b == null) .5 else MixModel.log2(b / now).let { o -> kotlin.math.abs(o - Math.rint(o)) } }!!) }
        val host = host(); val line = if (wishes.every == 0) null else RadioWords.coming(host, row.map { about(it.song.toMediaItem(), null) }, random)
        return coroutineScope {
            val voice = async { line?.let { voice(it) } }; val tone = mixer.tone(next, true); val own = first?.calm?.let { calm(next, it) }; val said = voice.await()
            maker.teasers(row, said, line.takeIf { said != null }, tune(tone, first), own)
        }
    }
    private fun tune(tone: TrackTone?, spots: Spots?) = Tune(spots?.calm?.beat ?: spots?.best?.firstOrNull()?.beat ?: tone?.bpm?.let { 60_000 / it }, tone?.key?.takeIf { tone.sure >= .35 }, tone)
    private suspend fun calm(item: MediaItem, spot: Spot) = finder.cut(item, spot.from, spot.length + 12)?.let { it to spot.length }
    private fun songOf(item: MediaItem) = Recommended.taken[item.mediaId] ?: RadioStation.songs.firstOrNull { it.id == item.mediaId }
    private suspend fun spots(item: MediaItem): Spots? {
        val far = mixer.remote(item)
        if (far && !mixer.free) return null
        return mixer.spots(finder, item, songOf(item)?.durationMs ?: return null, far)
    }

    /** Somebody has asked for a song. */
    private fun take(order: Order) {
        order.state = Order.State.SEARCHING
        scope.launch {
            val song = runCatching { director.find(order.text, Recommended.library.ifEmpty { RadioStation.songs }) { mixer.tone(it) } }.onFailure { if (it is CancellationException) throw it }.getOrNull()
            if (!was || order !in RadioStation.orders) return@launch
            if (song == null) { order.state = Order.State.MISSING; return@launch }
            order.song = song
            // After the song which plays; and when that is ending already, or something was built for its end, after the next one. Requests come in the order in which they were made.
            while (mixer.busy) delay(300)
            Recommended.taken[song.id] = song
            var place = primary.currentMediaItemIndex + 1
            if (Breaks.isOne(primary.currentMediaItem?.mediaId) || place < primary.mediaItemCount && Breaks.isOne(primary.getMediaItemAt(place).mediaId)) place += if (Breaks.isOne(primary.currentMediaItem?.mediaId)) 1 else 2
            else if (primary.duration > 0 && primary.duration - primary.currentPosition < 25_000) place++
            val others = RadioStation.orders.filter { it.state == Order.State.WAITING }.mapNotNull { it.song?.id }
            while (place < primary.mediaItemCount && (primary.getMediaItemAt(place).mediaId in others || Breaks.isOne(primary.getMediaItemAt(place).mediaId))) place++
            SharedPlayerHolder.chosen += song.id
            val there = (primary.currentMediaItemIndex + 1 until primary.mediaItemCount).firstOrNull { primary.getMediaItemAt(it).mediaId == song.id }
            if (primary.currentMediaItem?.mediaId == song.id) { order.state = Order.State.PLAYING; return@launch }
            if (there == null) primary.addMediaItem(place.coerceAtMost(primary.mediaItemCount), song.toMediaItem()) else primary.moveMediaItem(there, place.coerceAtMost(primary.mediaItemCount - 1))
            order.state = Order.State.WAITING; act = null
        }
    }

    private suspend fun voice(line: Line): Sound? = voices.say(line)
    private fun read(file: String) = context.assets.open(file).use { it.readBytes() }

    private fun about(item: MediaItem, tone: TrackTone?) = OnAir(item.mediaMetadata.title?.toString().orEmpty(), item.mediaMetadata.artist?.toString().orEmpty(), tone?.bpm, plays[item.mediaId] ?: 0)
    private fun clock() = Calendar.getInstance().let { it.get(Calendar.HOUR_OF_DAY) to it.get(Calendar.MINUTE) }
    private fun host() = (wishes.host ?: if (lastHost == Host.ALIYA) Host.TIMUR else Host.ALIYA).also { lastHost = it }

    /** The radio does not end. */
    private fun refill() {
        val left = primary.mediaItemCount - primary.currentMediaItemIndex
        if (left > 4 || RadioStation.songs.isEmpty()) return
        val there = (maxOf(0, primary.mediaItemCount - RadioStation.songs.size / 2) until primary.mediaItemCount).map { primary.getMediaItemAt(it).mediaId }.toSet()
        val more = director.order(RadioStation.songs.filter { it.id !in there }, plays, Recommended.loved, lately.toSet()).take(20)
        if (more.isEmpty()) return
        for (song in more) Recommended.taken[song.id] = song
        primary.addMediaItems(more.map { it.toMediaItem() })
    }

    /** A piece of radio is heard once: whoever goes back wants to hear the song before it. */
    private fun tidy(now: Long) {
        val before = primary.currentMediaItemIndex - 1
        if (now > 9000 && before >= 0 && !mixer.busy && Breaks.isOne(primary.getMediaItemAt(before).mediaId)) primary.removeMediaItem(before)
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
            if (!talks || !RadioStation.on || primary.mediaItemCount < 2 || item.mediaId in SharedPlayerHolder.chosen) return@launch
            val place = (0 until primary.mediaItemCount).firstOrNull { primary.getMediaItemAt(it).mediaId == item.mediaId } ?: return@launch
            primary.removeMediaItem(place)
        }
    }
    private fun known(item: MediaItem) = item.localConfiguration?.uri?.scheme !in FILES || Breaks.isOne(item.mediaId) || heard.contains(item.mediaId)

    private suspend fun isTalk(item: MediaItem): Boolean? = runCatching {
        // Talk at two places of it is no intro of a song.
        listOf(20_000L, 70_000L).all { from ->
            val tape = hear(context, item, from) { rate -> Tape(rate, 8, 16000) }?.ear?.sound ?: return null
            if (tape.size < 16000) return null
            withContext(Dispatchers.Default) {
                val model = Voices.loading.withLock { if (!was) return@withContext false; ears ?: TalkModel(read(TalkModel.FILE)).also { ears = it } }
                TalkModel.isTalk(model.hear(tape))
            }
        }
    }.getOrNull()

    private fun silence() { talk = null; loaded = null; begun = false; preparing?.cancel(); air?.stop(); RadioStation.speaking = false; mixer.duck = 1f }

    private fun off() {
        was = false
        silence()
        pair = null; builtFor = null; checked = null; act = null
        checking?.cancel(); building?.cancel(); deciding?.cancel(); filling?.cancel(); filled = 0
        air?.release(); air = null
        val ear = ears; ears = null
        kotlin.concurrent.thread(name = "radio off") { ear?.close() }
    }

    fun close() { handler.removeCallbacks(tick); scope.cancel(); off(); RadioStation.stop() }

    companion object {
        private val FILES = setOf("file", "content")
        /** So long before the end of a song, in milliseconds, nothing may be put behind it any more. */
        private const val MIXED = 68_000L
        /** As if the last samplers had been long ago. */
        private const val LONG = 9
        /** More teasers than that nobody wants to hear at once. */
        private const val MOST = 10

        /** The first thing which is heard when the station is turned on, made for the [first] song. Null when it could not be made: then the song just begins. */
        suspend fun opening(context: Context, first: Song): Song? = withTimeoutOrNull(20_000) { runCatching {
            val wishes = RadioWishes(context); val item = first.toMediaItem()
            val host = if (wishes.every == 0) null else wishes.host ?: Host.entries.random()
            // Four seconds are as long as anybody waits for a radio.
            val tone = TrackAnalyzer(context).use { ears -> MixModel.of(context)?.let { model -> if (ears.remote(item) && !ears.knows(item)) null else withTimeoutOrNull(4000) { ears.tone(item, model) } } }
            val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
            // The host greets in words of the moment and names the first song; when that takes too long, one of the greetings which lie ready is heard.
            val said = if (host == null) null else withTimeoutOrNull(9000) {
                val song = OnAir(first.title, first.artist, tone?.bpm); val scenes = listOf(Scene(Scene.Kind.HELLO, host, hour), Scene(Scene.Kind.NEXT, host, hour))
                val (hello, name) = RadioDirector(context).write(scenes, listOf(song, song), 3500)
                if (hello == null || name == null) null else RadioWords.composed(scenes[1], hello.substringBefore('|').trim() + " " + name, song)?.singleOrNull()?.let { line -> Voices(context).say(line)?.let { it to line } }
            }
            RadioMaker(context).opening(Tune(tone), host, hour, wishes.jingles, said)?.let { Breaks.keep(context, it, RADIO_NAME).song }
        }.onFailure { if (it is CancellationException) throw it; android.util.Log.w("Radio", "No opening", it) }.getOrNull() }
    }
}
