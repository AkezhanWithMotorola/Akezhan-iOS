package com.lormusic.app.service

import android.content.Context
import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import com.lormusic.app.model.Song
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.random.Random

/** Something which lies in the app. @property hit its strongest moment, which belongs on a beat, in milliseconds. */
internal class Piece(val file: String, val kind: String, val ms: Double, val hit: Double, val host: Host?, val say: String?, val text: String, val bpm: Double?, val first: Double, val key: Key?) {
    companion object {
        fun load(json: String, folder: String): List<Piece> = org.json.JSONArray(json).let { all -> List(all.length()) { all.getJSONObject(it) }.map { c ->
            Piece(folder + c.getString("file"), c.getString("kind"), c.getDouble("ms"), c.optDouble("hit", 0.0), c.optString("host").let { h -> Host.entries.firstOrNull { it.name == h } }, c.optString("say").ifEmpty { null },
                c.optString("text"), c.optDouble("bpm").takeIf { it > 0 }, c.optDouble("first", 0.0), if (c.has("tonic")) Key(c.getInt("tonic"), c.optBoolean("minor")) else null) } }
    }
}

/** The music which something is made for. @property beat in milliseconds. */
internal class Tune(val beat: Double?, val key: Key?, val tone: TrackTone?) {
    constructor(tone: TrackTone?) : this(tone?.bpm?.let { 60_000 / it }, tone?.key?.takeIf { tone.sure >= .35 }, tone)
}

/** What the maker has made. @property anchor the moment of it which belongs on the first beat of a bar, if any. @property lines who says what from when on. */
internal class Made(val sound: Sound, val anchor: Double?, val lines: List<Pair<Double, Line>>, val lead: Double = 0.0, val tail: Double = 0.0)

/** A teaser which is cut already. @property spot where it is in the song. */
internal class Teaser(val song: Song, val spot: Spot, val sound: Sound, val before: Double)

/**
 * A sampler: a short piece of a song, before which a host says its name.
 * @property key of the song, null when nobody is sure. @property said the parts of what is said, one channel at [RadioVoice.RATE]; the last one is the name of the song.
 * @property cut gives the piece with a bit of the song before it, and some bars more, to speak over; it is asked for once, when its turn has come. Null when the song cannot be read.
 */
internal class Sampler(val song: Song, val spot: Spot, val key: Key?, val tone: TrackTone?, val lines: List<Line>, val said: List<FloatArray>, val cut: suspend () -> Sound?) {
    /** How much of the song [cut] gives before the piece, and after it. */
    val before get() = minOf(VoiceEffects.within(spot.beat ?: 500.0) * 2, spot.from)
    val after get() = bar * MORE + VoiceEffects.within(spot.beat ?: 500.0) * 2
    val bar get() = (spot.beat ?: 500.0) * 4
    companion object { /** So many bars more may be needed for what is said about the next song. */ const val MORE = 3 }
}

/**
 * A piece of radio which stands between two songs as if it was a song itself, so that everything goes on as usual: the notification, the buttons, the lock screen.
 * @property lead how long it is laid over the end of the song before it. @property tail how long before its own end the next song begins, in milliseconds.
 */
internal class Break(val song: Song, val lead: Long, val tail: Long, val length: Long, val lines: List<Pair<Double, Line>>)
internal object Breaks {
    const val NAME = "radio_break_"
    private val all = ConcurrentHashMap<String, Break>()
    private var count = System.currentTimeMillis()
    operator fun get(id: String?): Break? = id?.let(all::get)
    fun isOne(id: String?) = id?.startsWith(NAME) == true

    /** Writes [made] where the player finds it. The ones from before are taken away when nobody needs them any more. */
    suspend fun keep(context: Context, made: Made, title: String): Break = withContext(Dispatchers.IO) {
        val id = "$NAME${count++}"; val folder = File(context.cacheDir, "radio"); val file = File(folder, "$id.wav")
        folder.listFiles { f -> f.name.startsWith(NAME) }?.sortedBy { it.lastModified() }?.dropLast(5)?.forEach { it.delete(); all.remove(it.nameWithoutExtension) }
        made.sound.write(file)
        enter(id, file, title, made.sound.ms.toLong(), made.lead, made.tail, made.lines)
    }
    private fun enter(id: String, file: File, title: String, length: Long, lead: Double, tail: Double, lines: List<Pair<Double, Line>>): Break {
        val song = Song(id, title, RADIO_NAME, RADIO_NAME, length, Uri.fromFile(file).toString(), 7, isLocal = true, filePath = file.path)
        return Break(song, lead.toLong(), tail.toLong(), length, lines).also { all[id] = it; Recommended.taken[id] = song }
    }

    /** The same with a [file] which was made before; it is taken away from where it lies. */
    fun adopt(context: Context, file: File, tail: Double, lines: List<Pair<Double, Line>>, title: String): Break {
        val id = "$NAME${count++}"; val place = File(context.cacheDir, "radio/$id.wav"); place.parentFile?.mkdirs()
        if (!file.renameTo(place)) { file.copyTo(place, true); file.delete() }
        return enter(id, place, title, (place.length() - 44) * 1000 / (4 * STUDIO), 0.0, tail, lines)
    }
}

/**
 * The desk of the station: it builds jingles, teasers and breaks out of single sounds on the phone, for the very song they stand beside: on its beat, in its key, and with the
 * effects which [EffectModel] finds fitting.
 */
@OptIn(UnstableApi::class)
internal class RadioMaker(private val context: Context, private val random: Random = Random(System.currentTimeMillis())) {
    private fun text(file: String) = runCatching { context.assets.open("radio/$file").bufferedReader().use { it.readText() } }.getOrNull()
    val pieces: List<Piece> by lazy {
        listOf("clips.json" to "", "sounds/own.json" to "sounds/", "sounds/pack.json" to "sounds/").flatMap { (index, folder) -> text(index)?.let { json -> runCatching { Piece.load(json, folder) }.getOrNull() }.orEmpty() }
    }
    private val effects by lazy { runCatching { EffectModel(org.json.JSONObject(text("effects.json")!!)) }.getOrNull() }
    private var lastEffect: VoiceEffect? = null
    private val used = ArrayDeque<String>()

    /** One which was not heard lately. */
    fun pick(kind: String, fits: (Piece) -> Boolean = { true }): Piece? {
        val all = pieces.filter { it.kind == kind && fits(it) }
        val one = all.filter { it.file !in used }.ifEmpty { all }.randomOrNull(random) ?: return null
        used += one.file; while (used.size > 24) used.removeFirst()
        return one
    }
    suspend fun open(piece: Piece): Sound? = hear(context, MediaItem.Builder().setUri("asset:///radio/${piece.file}").build(), 0) { rate -> Record(rate, piece.ms / 1000 + .1) }?.ear?.sound?.takeIf { it.size > 100 }

    /** [voice] with what the small network finds best for this song. Returns also how much later the voice begins. */
    fun dress(voice: Sound, kind: EffectModel.Kind, tune: Tune): Pair<Sound, Double> {
        val effect = effects?.choose(tune.tone, kind, voice.ms / 1000, random, lastEffect) ?: if (kind == EffectModel.Kind.CALL) VoiceEffect.THROW else VoiceEffect.ROOM
        lastEffect = effect
        return VoiceEffects.on(voice, effect, tune.beat ?: 500.0)
    }

    /** The name of the station, sung in the key of [tune] and on its beat. Returns it, where its first note is and where the last one, which is held, begins. */
    suspend fun name(tune: Tune): Triple<Sound, Double, Double>? {
        // The tune of the name is made of five notes which are the same in a minor key and in the major one next to it.
        val root = tune.key?.let { if (it.minor) (it.tonic + 3) % 12 else it.tonic }
        var beat = tune.beat ?: 500.0; while (beat > 714) beat /= 2; while (beat < 357) beat *= 2
        val all = pieces.filter { it.kind == "name" && it.bpm != null }
        val far = { p: Piece -> abs(MixModel.log2(60_000 / p.bpm!! / beat)) }
        val near = root?.let { r -> all.filter { it.key?.tonic == r }.ifEmpty { all.filter { it.key?.tonic == (r + 11) % 12 } } }.orEmpty().ifEmpty { all.filter { it.key?.tonic == all.randomOrNull(random)?.key?.tonic } }
        val piece = near.minByOrNull(far) ?: return null
        val turn = if (root == null) 0 else ((root - piece.key!!.tonic + 18) % 12) - 6
        val speed = 60_000 / piece.bpm!! / beat
        val sound = even(open(piece) ?: return null)
        return withContext(Dispatchers.Default) { Triple(sound.stretched(speed, Math.pow(2.0, turn / 12.0)), piece.first / speed, piece.first / speed + 4 * beat) }
    }

    /** Music to speak over, [length] milliseconds of it, beginning with a bar: some bars of the song itself when nobody sings there, else a bed brought to its tempo and key. */
    suspend fun bed(tune: Tune, length: Double, own: Pair<Sound, Double>? = null): Sound? {
        val bars: Sound
        if (own != null) bars = own.first else {
            val beat = tune.beat
            fun major(k: Key) = if (k.minor) k.tonic + 3 else k.tonic
            fun turn(p: Piece): Int {
                val a = tune.key ?: return 0; val b = p.key ?: return 0
                return (major(a) - major(b) + 30) % 12 - 6
            }
            fun speed(p: Piece): Double { if (beat == null) return 1.0; val r = 60_000 / p.bpm!! / beat; val o = MixModel.log2(r); return Math.pow(2.0, o - Math.rint(o)) }
            val piece = pieces.filter { it.kind == "bed" && it.bpm != null }.minByOrNull { 14 * abs(MixModel.log2(speed(it))) + .35 * abs(turn(it)) + random.nextDouble() * .8 } ?: return null
            val sound = open(piece) ?: return null; val bar = 240_000 / piece.bpm!!
            val count = kotlin.math.floor((sound.ms - piece.first + 20) / bar).toInt().coerceAtLeast(1)
            bars = withContext(Dispatchers.Default) { sound.part(piece.first, piece.first + count * bar).stretched(speed(piece), Math.pow(2.0, turn(piece) / 12.0)) }
        }
        return withContext(Dispatchers.Default) {
            val reel = Reel(length + 50); var at = 0.0; val round = own?.second ?: bars.ms
            // Every round is laid over the end of the last one for a moment, so that nothing clicks.
            val piece = bars.faded(4.0, 4.0)
            while (at < length) { reel.put(piece, at); at += round }
            Sound(reel.raw.first, reel.raw.second).part(0.0, length)
        }
    }

    private suspend fun effect(kind: String, reel: Reel, at: Double, gain: Double = 1.0, longest: Double = 1e9): Double {
        val piece = pick(kind) { it.hit <= longest } ?: pick(kind) ?: return at
        val sound = open(piece) ?: return at
        // What would begin before the beginning is cut off.
        val from = at - piece.hit; val part = if (from < 0) sound.part(-from).faded(25.0, 1.0) else sound
        reel.put(part, maxOf(0.0, from), gain); return maxOf(0.0, from)
    }

    /** What is laid over the change of two songs: [said] by [line]'s host, before it a call or the name of the station. @param call what to call first. @param thin whether the music is too quiet to stand alone under a voice. @param later what the other host says in [said], and when. */
    suspend fun talk(said: Sound?, line: Line?, tune: Tune, call: String? = null, name: Boolean = false, thin: Boolean = false, later: List<Pair<Double, Line>> = emptyList()): Made? {
        val reel = Reel(500.0); val lines = ArrayList<Pair<Double, Line>>(); var at = 0.0; var anchor: Double? = null; val beat = tune.beat ?: 500.0
        if (name) name(tune)?.let { (sound, first, last) ->
            // The swell ends where she begins to sing, and the hit falls on the note which she holds.
            at = maxOf(first, 700.0); effect("reverse", reel, at, .8, 900.0)
            val (wet, late) = withContext(Dispatchers.Default) { VoiceEffects.on(sound, if (random.nextBoolean()) VoiceEffect.HALL else VoiceEffect.ECHO, beat) }
            reel.put(wet, at - first - late, .9); effect("hit", reel, at - first + last, .55, 300.0)
            anchor = at; at += last - first + beat * 1.5
        }
        if (call != null) pick("call") { it.say == call && (line == null || it.host == line.host) }?.let { piece -> open(piece)?.let { voice ->
            if (at == 0.0) { at = 420.0; effect(listOf("whoosh", "glitch", "imaging", "dtmf", "noise").random(random), reel, at, .75, 700.0) }
            val (wet, late) = withContext(Dispatchers.Default) { dress(even(voice), EffectModel.Kind.CALL, tune) }
            reel.put(wet, (at - late).coerceAtLeast(0.0)); at += voice.ms * .92 + 60
            if (line == null) lines += at to Line(piece.host ?: Host.ALIYA, piece.text, "")
        } }
        if (said != null && line != null) {
            if (at == 0.0) { at = 380.0; effect(listOf("whoosh", "reverse", "imaging").random(random), reel, at, .6, 700.0) }
            val (wet, late) = withContext(Dispatchers.Default) { dress(said, EffectModel.Kind.LINE, tune) }
            reel.put(wet, (at - late).coerceAtLeast(0.0)); lines += at to line; for ((after, more) in later) lines += at + after to more; at += said.ms
        }
        if (at == 0.0) return null
        if (!thin) return Made(reel.mixed().faded(1.0, 200.0), anchor, lines)
        val whole = Reel(reel.ms); bed(tune, reel.ms + 400)?.let { whole.put(it.faded(500.0, 900.0), 0.0, .5) }
        whole.put(Sound(reel.raw.first, reel.raw.second), 0.0); return Made(whole.mixed().faded(1.0, 200.0), anchor, lines)
    }

    /** The voices lie in the app at different loudness. */
    private fun even(voice: Sound): Sound { val gain = (.16 / voice.loudness().coerceAtLeast(1e-4)).toFloat().coerceAtMost(4f); return Sound(FloatArray(voice.size) { voice.left[it] * gain }, FloatArray(voice.size) { voice.right[it] * gain }) }

    /** How the station goes on: it is dialled, she sings its name, a host greets over music made for the first song, and that begins on the beat. */
    suspend fun opening(tune: Tune, host: Host?, hour: Int, jingles: Boolean, said: Pair<Sound, Line>? = null): Made? {
        val beat = VoiceEffects.within(tune.beat ?: 500.0); val bar = beat * 4; val reel = Reel(1000.0); val lines = ArrayList<Pair<Double, Line>>(); var at = 0.0
        if (jingles) {
            pick("dtmf")?.let { open(it) }?.let { reel.put(it, 0.0, .9); at = it.ms }
            val sung = name(Tune(beat, tune.key, tune.tone))
            if (sung != null) {
                val (sound, first, last) = sung; val start = at + 650; effect("reverse", reel, start, .9, 1200.0)
                val (wet, late) = withContext(Dispatchers.Default) { VoiceEffects.on(sound, VoiceEffect.HALL, beat) }
                reel.put(wet, start - first - late); at = start + last - first; effect("hit", reel, at, .8, 300.0)
            }
        }
        val music = at; at += if (jingles) beat * 2 else beat
        val part = when (hour) { in 5..10 -> "morning"; in 11..16 -> "day"; in 17..22 -> "evening"; else -> "night" }
        val greeting = if (host == null || said != null) null else pick("greeting") { it.host == host && it.say == part }
        val voice = (said?.first ?: greeting?.let { open(it) })?.let(::even)
        if (voice == null && !jingles) return null
        val end = if (voice == null) music + bar else music + ceil((at - music + voice.ms + beat * .5) / bar) * bar
        val whole = Reel(end + 500); bed(tune, end - music)?.let { whole.put(it.faded(3.0, 60.0), music, .85) }
        if (voice != null) {
            val (wet, late) = withContext(Dispatchers.Default) { dress(voice, EffectModel.Kind.GREETING, tune) }
            whole.duck(voice, at, .42); reel.put(wet, at - late); lines += at to (said?.second ?: Line(greeting!!.host!!, greeting.text, ""))
        }
        // The rise ends exactly where the song begins.
        effect("riser", reel, end, .55, end - music); effect("hit", reel, end, .6, 300.0)
        whole.put(Sound(reel.raw.first, reel.raw.second), 0.0)
        val sound = whole.mixed().let { it.part(0.0, minOf(it.ms, end + 1800)).faded(2.0, 900.0) }
        return Made(sound, null, lines, 0.0, sound.ms - end)
    }

    /** The request desk: it is dialled, a host tells what was asked for over some bars of the very song, and the song begins on the beat. @param own bars of it where nobody sings, and how long they are. */
    suspend fun desk(said: Sound?, line: Line?, tune: Tune, own: Pair<Sound, Double>?): Made? {
        val beat = VoiceEffects.within(tune.beat ?: 500.0); val bar = beat * 4; val lead = 900.0; val reel = Reel(1000.0); val lines = ArrayList<Pair<Double, Line>>()
        // The song before it goes away under the dialling.
        effect("whoosh", reel, lead - 150, .7, 700.0); pick("dtmf")?.let { open(it) }?.let { reel.put(it, lead, .9) }
        val music = lead + 640; var at = music + beat; effect("hit", reel, music, .6, 300.0)
        val host = line?.host ?: Host.entries.random(random)
        pick("call") { it.say == "desk" && it.host == host }?.let { p -> open(p)?.let { v -> val (wet, late) = withContext(Dispatchers.Default) { dress(even(v), EffectModel.Kind.CALL, tune) }; reel.put(wet, at - late); lines += at to Line(host, p.text, ""); at += v.ms + beat * .5 } }
        val speech = at; if (said != null && line != null) at += said.ms
        val end = music + ceil((at - music + beat * .5) / bar) * bar
        val whole = Reel(end + 500); (bed(tune, end - music, own) ?: return null).let { whole.put(it.faded(3.0, 60.0), music, if (own == null) .85 else .8) }
        if (said != null && line != null) {
            val (wet, late) = withContext(Dispatchers.Default) { dress(said, EffectModel.Kind.LINE, tune) }
            whole.duck(said, speech, .42); reel.put(wet, speech - late); lines += speech to line
        }
        effect("riser", reel, end, .55, end - music); effect("hit", reel, end, .55, 300.0)
        whole.put(Sound(reel.raw.first, reel.raw.second), 0.0)
        val sound = whole.mixed().let { it.part(0.0, minOf(it.ms, end + 1500)).faded(2.0, 700.0) }
        return Made(sound, null, lines, lead, sound.ms - end)
    }

    /**
     * Short pieces of the songs to come, one flowing into the next on the beat; then she sings the name of the station, and the song of the first piece begins.
     * @param tune of the first song. @param own bars of it where nobody sings.
     */
    suspend fun teasers(all: List<Teaser>, said: Sound?, line: Line?, tune: Tune, own: Pair<Sound, Double>?): Made? {
        if (all.size < 2) return null
        val reel = Reel(all.sumOf { it.spot.length } + 9000); val lines = ArrayList<Pair<Double, Line>>(); val lead = 1100.0
        var at = lead; var pulse = all[0].spot.beat; var before: Teaser? = null
        effect("reverse", reel, at, .8, 1000.0)
        val changes = ArrayList<Pair<Double, Boolean>>()
        for (teaser in all) {
            val own = teaser.spot.beat; val now = pulse
            // As fast as the one before it, when that changes it so little that nobody hears it; 70 goes with 140.
            val ratio = if (own != null && now != null) MixModel.log2(own / now).let { Math.pow(2.0, it - Math.rint(it)) } else null
            val together = before != null && ratio != null && abs(ratio - 1) < .065
            val speed = if (together) ratio!! else 1.0
            val sound = withContext(Dispatchers.Default) { teaser.sound.stretched(speed) }
            val early = teaser.before / speed; val length = teaser.spot.length / speed; val beat = VoiceEffects.within((own ?: 500.0) / speed)
            withContext(Dispatchers.Default) {
                // It comes in under the last beats of the one before, without its bass, and is there with all it has on the first beat of its bar.
                if (together && early > 100) { val into = sound.part(0.0, early).faded(early, 3.0).copied(); for (side in into.sides) VoiceEffects.pass(side, 260.0, true); reel.put(into, at - early, .8) }
                val body = sound.part(early, early + length)
                reel.put(body.faded(if (together || before == null) 3.0 else 12.0, 8.0), at)
                // Then it goes out over two beats, thinner and thinner; or it leaves only an echo when the next one is quicker or slower.
                val rest = sound.part(early + length, early + length + beat * 2)
                if (rest.ms > 60) { val out = rest.faded(3.0, rest.ms * .97).copied(); for (side in out.sides) VoiceEffects.pass(side, 320.0, true); reel.put(out, at + length, .75) }
                val echo = body.part(body.ms - beat); if (echo.ms > 100) reel.put(VoiceEffects.delay(echo.faded(5.0, 5.0), beat, .5, 2600.0), at + length - beat, .28)
            }
            if (before != null) changes += at to together
            if (own != null) pulse = own / speed
            at += length; before = teaser
        }
        for ((n, change) in changes.withIndex()) if (!change.second || n % 3 == 1) effect(if (change.second) "imaging" else listOf("whoosh", "whoosh", "noise", "glitch").random(random), reel, change.first, if (change.second) .4 else .62, 1000.0)
        val end = back(reel, at, tune, own, line?.host ?: Host.ALIYA, lines)
        if (said != null && line != null) {
            // Over the first two of them it is told what is to come.
            val start = lead + 350; val (wet, late) = withContext(Dispatchers.Default) { dress(said, EffectModel.Kind.LINE, tune) }
            reel.duck(said, start, .36); reel.put(wet, start - late); lines.add(0, start to line)
        }
        val sound = withContext(Dispatchers.Default) { reel.finished(end + 1800, 2.0, 900.0) }
        return Made(sound, null, lines, lead, sound.ms - end)
    }
    /** After pieces of other songs [reel] goes back to the station at [back]: she sings its name in the key and on the beat of the first song. Returns where that song begins. */
    private suspend fun back(reel: Reel, back: Double, tune: Tune, own: Pair<Sound, Double>?, host: Host, lines: MutableList<Pair<Double, Line>>): Double {
        val beat = VoiceEffects.within(tune.beat ?: 500.0); val bar = beat * 4
        effect("hit", reel, back, .75, 300.0); effect("reverse", reel, back + bar - 30, .6, 900.0)
        var end = back + bar
        val sung = name(Tune(beat, tune.key, tune.tone)); if (sung != null) end = back + bar + bar * 2
        // The music lies there first and makes room for her.
        bed(tune, end - back, own)?.let { reel.put(it.faded(30.0, 60.0), back, if (own == null) .6 else .75) }
        sung?.let { (sound, first, last) ->
            reel.duck(sound, back + bar - first, .45)
            val (wet, late) = withContext(Dispatchers.Default) { VoiceEffects.on(sound, VoiceEffect.HALL, beat) }
            reel.put(wet, back + bar - first - late); effect("hit", reel, back + bar - first + last, .6, 300.0)
            lines += back + bar to Line(host, RADIO_NAME, "")
        }
        effect("riser", reel, end, .5, end - back); effect("hit", reel, end, .5, 300.0)
        return end
    }

    /**
     * The samplers: a host names a song, a piece of it follows, over its end the next one is named, and so on. The voice belongs to both songs: it begins on the beat of the first
     * and in its key, and arrives in those of the second, while the music itself goes from one tempo to the other. Then the station is sung, and the song of the first piece begins.
     * @param start whether the station has just been turned on. @param own bars of the first song where nobody sings. @param jingles whether the station is dialled and sung at the start.
     */
    suspend fun samplers(all: List<Sampler>, tune: Tune, own: Pair<Sound, Double>?, start: Boolean, jingles: Boolean): Made? {
        if (all.size < 2) return null
        val reel = Reel(all.sumOf { it.spot.length + it.bar * 2 } + 26_000); val lines = ArrayList<Pair<Double, Line>>(); val lead = if (start) 0.0 else 1100.0
        // First somebody welcomes the listener over bars of the first song.
        val first = all[0]; val beat = VoiceEffects.within(first.spot.beat ?: tune.beat ?: 500.0); val bar = beat * 4; var at = lead
        if (start && jingles) { pick("dtmf")?.let { open(it) }?.let { reel.put(it, 0.0, .9); at = it.ms + 120 } } else effect("reverse", reel, maxOf(at, 500.0).also { at = it }, .8, 1000.0)
        if (start && jingles) name(Tune(beat, tune.key, tune.tone))?.let { (sound, note, last) ->
            val sing = at + 650; effect("reverse", reel, sing, .9, 1200.0)
            val (wet, late) = withContext(Dispatchers.Default) { VoiceEffects.on(sound, VoiceEffect.HALL, beat) }
            reel.put(wet, sing - note - late); at = sing + last - note
        }
        effect("hit", reel, at, .75, 300.0)
        val places = VoiceTune.lay(first.said.map { it.size * 1000.0 / RadioVoice.RATE }, grid(beat, beat, 18_000.0)) ?: return null
        val music = at; at = music + ceil((beat - places[0].at) / bar) * bar
        (bed(tune, at - music, own) ?: return null).let { reel.put(it.faded(3.0, 60.0), music, if (own == null) .85 else .8) }
        say(reel, first, places, at, tune.key, tune.key, beat, lines)
        effect("riser", reel, at, .5, at - music); effect("hit", reel, at, .5, 300.0)
        var sound = first.cut() ?: return null; var plain = true
        var i = 0
        while (true) {
            val one = all[i]; val early = one.before; val length = one.spot.length; val pulse = one.spot.beat ?: 500.0; val within = VoiceEffects.within(pulse)
            // What cannot be read is left out, and then nobody may speak about it.
            var n = i + 1; var after: Sound? = null
            while (n < all.size && after == null) { after = all[n].cut(); if (after == null) n++ }
            val next = all.getOrNull(n)
            withContext(Dispatchers.Default) {
                val into = sound.part(0.0, early)
                // It comes in without its bass under the last beats before it.
                if (plain && into.ms > 100) { val thin = into.faded(into.ms, 3.0).copied(); for (side in thin.sides) VoiceEffects.pass(side, 260.0, true); reel.put(thin, at - early, .5) }
            }
            if (next == null || after == null) {
                val body = sound.part(early, early + length); val rest = sound.part(early + length, early + length + within * 2)
                reel.put(body.faded(3.0, 8.0), at); if (rest.ms > 60) reel.put(rest.faded(3.0, rest.ms * .97), at + length, .7)
                at += length; break
            }
            // As quick as the next one, when that is not too far; 70 goes with 140.
            val to = next.spot.beat?.let { b -> if (one.spot.beat == null) null else MixModel.log2(b / pulse).let { pulse * Math.pow(2.0, it - Math.rint(it)) } }
            val flows = to != null && abs(to / pulse - 1) < .19; val goal = if (flows) to!! else pulse
            val times = VoiceTune.lay(next.said.map { it.size * 1000.0 / RadioVoice.RATE }, grid(pulse, goal, length + one.bar * Sampler.MORE)) ?: return null
            // Some of the piece belongs to itself; what the voice needs more is added to it.
            val more = ceil((-times[0].at - length * .42) / one.bar).toInt().coerceIn(0, Sampler.MORE)
            val whole = bars(sound, early, length, more, one.bar); val still = length + (more - 1) * one.bar; val turn = turning(pulse, goal)
            withContext(Dispatchers.Default) {
                reel.put(whole.part(0.0, still + 12).faded(3.0, 12.0), at)
                // The last bar goes from beat to beat a bit more like the next song.
                var here = at + still
                for ((k, b) in turn.withIndex()) {
                    val from = still + k * pulse; val speed = pulse / b
                    reel.put(whole.part(from, from + pulse + 12 * speed).stretched(speed).faded(12.0, 12.0), here); here += b
                }
                val rest = whole.part(still + one.bar, still + one.bar + within * 2)
                if (flows && rest.ms > 60) { val out = rest.stretched(pulse / goal).let { it.faded(3.0, it.ms * .97) }.copied(); for (side in out.sides) VoiceEffects.pass(side, 320.0, true); reel.put(out, here, .7) }
                else { val echo = whole.part(still + one.bar - within, still + one.bar); if (echo.ms > 100) reel.put(VoiceEffects.delay(echo.faded(5.0, 5.0), within, .5, 2600.0), here - within, .28) }
                at = here
            }
            say(reel, next, times, at, one.key, next.key, VoiceEffects.within(goal), lines)
            if (!flows) effect(listOf("whoosh", "noise", "glitch").random(random), reel, at, .6, 1000.0) else if (i % 3 == 1) effect("imaging", reel, at, .4, 1000.0)
            sound = after; plain = flows; i = n
        }
        val end = back(reel, at, tune, own, first.lines[0].host, lines)
        return withContext(Dispatchers.Default) { reel.finished(end + 1800, 2.0, 900.0) }.let { Made(it, null, lines, lead, it.ms - end) }
    }

    /** The beats of the last bar, on the way from one tempo to another: the last two are as long as those of the next song, so that it can come in already. */
    private fun turning(from: Double, to: Double) = listOf(from * Math.pow(to / from, .33), from * Math.pow(to / from, .67), to, to)

    /** Where a word may begin before a change: on beats, and on half ones when they are slow. */
    private fun grid(from: Double, to: Double, length: Double): List<Double> {
        val result = ArrayList<Double>(); var at = 0.0; val turn = turning(from, to).reversed(); var n = 0
        while (-at < length) { val b = turn.getOrElse(n++) { from }; if (b > 450) result += at - b / 2; at -= b; result += at }
        return result.sorted()
    }

    /** The piece itself and [more] bars after it. When the song has ended by then, its last bar comes again. */
    private fun bars(sound: Sound, early: Double, length: Double, more: Int, bar: Double): Sound {
        val need = length + more * bar + bar / 2
        if (sound.ms - early >= need - bar / 2) return sound.part(early)
        val reel = Reel(need + 100); val have = kotlin.math.floor((sound.ms - early) / bar + .02) * bar; reel.put(sound.part(early, early + have).faded(0.1, 4.0), 0.0); var at = have
        while (at < need) { reel.put(sound.part(early + have - bar, early + have).faded(4.0, 4.0), at); at += bar }
        return Sound(reel.raw.first, reel.raw.second)
    }

    /** What a host says before [next], whose first beat is at [end], in the key of the song which ends and then in that of [next]. */
    private suspend fun say(reel: Reel, next: Sampler, places: List<VoiceTune.Place>, end: Double, from: Key?, to: Key?, beat: Double, lines: MutableList<Pair<Double, Line>>) {
        val begin = places[0].at; val voice = Reel(-begin + 200)
        withContext(Dispatchers.Default) {
            for ((part, place) in next.said.zip(places)) {
                // The key changes while the voice speaks, and is the new one two beats before the song is there.
                val sung = VoiceTune.sung(part, RadioVoice.RATE, place.speed, from, to) { ms -> (place.at + ms / place.speed - begin) / (-begin - 2 * beat).coerceAtLeast(1.0) }
                voice.put(wide(sung, RadioVoice.RATE), place.at - begin)
            }
        }
        val dry = Sound(voice.raw.first, voice.raw.second); val effect = smooth.filter { it != lastEffect }.random(random); lastEffect = effect
        val (wet, late) = withContext(Dispatchers.Default) { VoiceEffects.on(dry, effect, beat, .8) }
        reel.duck(dry, end + begin, .36); reel.put(wet, end + begin - late)
        // The welcome is read sentence by sentence, the others as a whole.
        if (places.size > 2) places.dropLast(2).forEachIndexed { i, p -> lines += end + p.at to next.lines[i] }
        val last = next.lines.takeLast(2); lines += end + places[places.size - last.size].at to Line(last[0].host, last.joinToString(" ") { it.shown }, "")
    }

    /** Effects which leave a voice as it is and only give it room. */
    private val smooth = listOf(VoiceEffect.ROOM, VoiceEffect.ECHO, VoiceEffect.DOTTED, VoiceEffect.DOUBLE, VoiceEffect.HALL)

    private fun Sound.copied() = Sound(left.copyOf(), if (right === left) left.copyOf() else right.copyOf())
}
