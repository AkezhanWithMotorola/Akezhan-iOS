package com.lormusic.app.service

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.lormusic.app.data.ListenBrainz
import com.lormusic.app.data.SameSong
import com.lormusic.app.data.YouTubeMusicRepository
import com.lormusic.app.model.AppLanguage
import com.lormusic.app.model.Song
import com.lormusic.app.model.say
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** What the listener has heard, as far as it tells their taste. */
internal class Taste(val title: String, val artist: String, val weight: Float, val id: String = "")

/** A row of songs with the reason why they are there. @property about the song the row is like. */
internal class Shelf(val kind: Kind, val about: String, val songs: List<Song>) {
    enum class Kind { YOURS, NEW, LIKE }
    fun title(language: AppLanguage) = when (kind) {
        Kind.YOURS -> language.say("Для тебя", "For you", "Для тебе", "Für dich", "Dla ciebie")
        Kind.NEW -> language.say("Новые имена", "New names", "Нові імена", "Neue Namen", "Nowe imiona")
        Kind.LIKE -> language.say("Потому что ты слушаешь «$about»", "Because you play “$about”", "Бо ти слухаєш «$about»", "Weil du „$about“ hörst", "Bo słuchasz „$about”")
    }
}

/**
 * Songs somebody may like. Two sources tell what belongs together: ListenBrainz, where people share what they play one after the other, and the radio of YouTube Music. What both name comes
 * first. What is on the phone is taken from there; no artist fills the row, and what was just heard does not come again.
 */
internal object Suggestions {
    /** What fits after the song which plays now. */
    var after by mutableStateOf<List<Song>>(emptyList()); private set
    /** The song [after] belongs to, also while it is still looked for. */
    var asked by mutableStateOf<String?>(null); private set
    var looking by mutableStateOf(false); private set
    /** The rows for the first page. */
    var shelves by mutableStateOf<List<Shelf>>(emptyList()); private set
    var filling by mutableStateOf(false); private set

    private const val PREFS = "suggestions"
    fun goesOn(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean("go_on", true)
    fun goOn(context: Context, on: Boolean) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean("go_on", on).apply()

    private val known = java.util.concurrent.ConcurrentHashMap<String, List<Song>>()
    private fun key(title: String, artist: String) = SameSong.plain(artist).take(24) + "|" + SameSong.plain(title)

    /**
     * One row out of several, each with its weight. The place in a row counts, not its numbers: they cannot be compared.
     * @param avoid keys of songs which shall not come. @param most of one artist.
     */
    internal fun blend(rows: List<Pair<Float, List<Song>>>, avoid: Set<String>, most: Int = 2, favourite: (Song) -> Float = { 1f }): List<Song> {
        val points = LinkedHashMap<String, Float>(); val songs = HashMap<String, Song>()
        for ((weight, row) in rows) for ((place, song) in row.withIndex()) {
            val k = key(song.title, song.artist); if (k in avoid) continue
            points[k] = (points[k] ?: 0f) + weight / (8f + place)
            // The one on the phone needs no network.
            if (songs[k]?.isLocal != true) if (songs[k] == null || song.isLocal) songs[k] = song
        }
        val left = points.entries.map { it.key to it.value * favourite(songs.getValue(it.key)) }.sortedByDescending { it.second }.mapTo(ArrayList()) { songs.getValue(it.first) }
        val out = ArrayList<Song>(); val count = HashMap<String, Int>()
        while (left.isNotEmpty()) {
            fun who(s: Song) = SameSong.plain(s.artist.split(',', '&', ';').first())
            // Not twice the same one in a row, as long as there is another.
            val next = left.firstOrNull { (count[who(it)] ?: 0) < most && who(it) != out.lastOrNull()?.let(::who) } ?: left.firstOrNull { (count[who(it)] ?: 0) < most } ?: break
            left.remove(next); out += next; count.merge(who(next), 1, Int::plus)
        }
        return out
    }

    /** The songs of ListenBrainz as something that can be played: from the phone, else from YouTube Music. */
    private suspend fun playable(likes: List<ListenBrainz.Like>, most: Int): List<Song> = coroutineScope {
        val library = Recommended.library; val doors = Semaphore(4)
        likes.take(most).map { like ->
            async(Dispatchers.IO) {
                library.firstOrNull { SameSong.same(it.title, it.artist, 0, like.title, like.artist, 0) } ?: doors.withPermit {
                    val name = like.artist.replace(Regex("""\s+(?:feat|ft)\.?\s.*$""", RegexOption.IGNORE_CASE), "")
                    YouTubeMusicRepository.searchYtMusic("$name ${like.title}", 4).firstOrNull { SameSong.same(it.title, it.artist, 0, like.title, name, 0) && it.durationMs in 60_000..720_000 }
                }
            }
        }.awaitAll().filterNotNull()
    }

    private suspend fun radio(song: Taste): List<Song> {
        val video = song.id.takeIf { it.startsWith("yt_v_") }?.removePrefix("yt_v_") ?: YouTubeMusicRepository.searchYtMusic("${song.artist} ${song.title}", 3).firstOrNull { SameSong.title(it.title, song.title) }?.id?.removePrefix("yt_v_") ?: return emptyList()
        return YouTubeMusicRepository.songsLike(video).filter { it.durationMs in 75_000..600_000 }
    }

    private fun usable(title: String, artist: String) = title.isNotBlank() && artist.isNotBlank() && !artist.startsWith("<") && !artist.equals("Неизвестный исполнитель", true) && !artist.equals("LorMusic Synth", true)

    /** @param heard what shall not come again: the queue, and what was played lately. */
    suspend fun like(song: Song, heard: Collection<Song>, count: Int = 12): List<Song> = coroutineScope {
        if (!usable(song.title, song.artist) || Breaks.isOne(song.id)) return@coroutineScope emptyList()
        val found = known[song.id] ?: run {
            val taste = Taste(song.title, song.artist, 1f, song.id)
            val people = async { ListenBrainz.number(song.artist, song.title)?.let { playable(ListenBrainz.like(listOf(it)), 14) }.orEmpty() }
            val service = async { runCatching { radio(taste) }.getOrDefault(emptyList()) }
            blend(listOf(1.15f to people.await(), 1f to service.await()), setOf(key(song.title, song.artist)), favourite = ::favour).also { if (it.isNotEmpty()) { if (known.size > 60) known.clear(); known[song.id] = it } }
        }
        val there = heard.mapTo(HashSet()) { key(it.title, it.artist) }
        found.filter { key(it.title, it.artist) !in there && !SameSong.title(it.title, song.title) }.take(count)
    }

    private fun favour(song: Song) = (if (song.isLocal) 1.12f else 1f) * (if (Recommended.loved(song.id)) 1.08f else 1f) * (if (com.lormusic.app.ui.components.StarredArtists.known(song.artist)) 1.15f else 1f)

    /** Looks for what fits after [song] and shows it when it is found. */
    suspend fun follow(song: Song, heard: Collection<Song>) {
        if (asked == song.id && (after.isNotEmpty() || looking)) return
        asked = song.id; after = emptyList(); looking = true
        try { val found = runCatching { like(song, heard) }.onFailure { if (it is kotlinx.coroutines.CancellationException) throw it }.getOrDefault(emptyList()); if (asked == song.id) after = found.onEach { Recommended.taken[it.id] = it } }
        finally { if (asked == song.id) looking = false }
    }

    /**
     * The rows of the first page. [taste] is what was played, the most telling first.
     * @param lately keys are made from these: they were heard a short while ago. @return false when there was no answer.
     */
    suspend fun fill(context: Context, taste: List<Taste>, lately: List<Taste>, force: Boolean = false): Boolean {
        com.lormusic.app.ui.components.StarredArtists.all(context)
        if (filling) return false
        val file = File(context.filesDir, "suggestions.json")
        if (shelves.isEmpty()) withContext(Dispatchers.IO) { runCatching { read(file.readText()) }.getOrNull() }?.let { shelves = it }
        if (!force && shelves.isNotEmpty() && System.currentTimeMillis() - file.lastModified() < 12 * 3_600_000L) return true
        val seeds = seeds(taste); if (seeds.isEmpty()) return false
        filling = true
        try {
            val made = withContext(Dispatchers.IO) { shelves(seeds, taste, lately) }
            if (made.isEmpty()) return false
            shelves = made; made.forEach { s -> s.songs.forEach { Recommended.taken[it.id] = it } }
            withContext(Dispatchers.IO) { runCatching { file.writeText(write(made)) } }
            return true
        } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (_: Exception) { return false } finally { filling = false }
    }

    /** Five songs which stand for the whole taste: what was played most, each by somebody else. */
    internal fun seeds(taste: List<Taste>) = taste.filter { usable(it.title, it.artist) }.sortedByDescending { it.weight }.distinctBy { SameSong.plain(it.artist.split(',', '&', ';').first()) }.take(5)

    private suspend fun shelves(seeds: List<Taste>, taste: List<Taste>, lately: List<Taste>): List<Shelf> = coroutineScope {
        val numbers = seeds.map { async { ListenBrainz.number(it.artist, it.title) } }.awaitAll()
        val likes = ListenBrainz.like(numbers.filterNotNull()).groupBy { it.reference }
        val rows = seeds.mapIndexed { i, seed -> async {
            val people = async { playable(likes[numbers[i]].orEmpty(), 9) }; val service = async { runCatching { radio(seed) }.getOrDefault(emptyList()) }
            seed to blend(listOf(1.15f to people.await(), 1f to service.await()), setOf(key(seed.title, seed.artist)), favourite = ::favour)
        } }.awaitAll().filter { it.second.size >= 4 }
        if (rows.isEmpty()) return@coroutineScope emptyList()
        val just = lately.mapTo(HashSet()) { key(it.title, it.artist) }
        val heard = taste.mapTo(HashSet()) { key(it.title, it.artist) }; val friends = taste.mapTo(HashSet()) { SameSong.plain(it.artist.split(',', '&', ';').first()) }
        buildList {
            val mine = blend(rows.map { (seed, row) -> seed.weight.coerceIn(.4f, 1f) to row }, just, favourite = ::favour).take(24)
            add(Shelf(Shelf.Kind.YOURS, "", mine))
            // Neither the song nor who sings it was heard before.
            val fresh = blend(rows.map { 1f to it.second }, heard, most = 1).filter { !it.isLocal && SameSong.plain(it.artist.split(',', '&', ';').first()) !in friends }.take(18)
            if (fresh.size >= 5) add(Shelf(Shelf.Kind.NEW, "", fresh))
            for ((seed, row) in rows.take(3)) add(Shelf(Shelf.Kind.LIKE, seed.title, row.filter { key(it.title, it.artist) !in just }.take(18)))
        }.filter { it.songs.size >= 4 }
    }

    internal fun write(shelves: List<Shelf>) = JSONArray(shelves.map { s -> JSONObject().put("kind", s.kind.name).put("about", s.about).put("songs", JSONArray(s.songs.map { o ->
        JSONObject().put("id", o.id).put("t", o.title).put("a", o.artist).put("b", o.album).put("d", o.durationMs).put("u", o.uri).put("c", o.coverColorSeed).put("p", o.albumArtUri).put("l", o.isLocal).put("y", o.isRemoteYt).put("f", o.filePath)
    })) }).toString()

    internal fun read(text: String): List<Shelf> { val all = JSONArray(text); return List(all.length()) { all.getJSONObject(it) }.map { s -> val songs = s.getJSONArray("songs"); Shelf(Shelf.Kind.valueOf(s.getString("kind")), s.optString("about"), List(songs.length()) { songs.getJSONObject(it) }.map { o ->
        Song(o.getString("id"), o.getString("t"), o.getString("a"), o.optString("b"), o.optLong("d"), o.getString("u"), o.optInt("c"), o.optString("p").ifBlank { null }, isLocal = o.optBoolean("l"), filePath = o.optString("f").ifBlank { null }, isRemoteYt = o.optBoolean("y")) }) } }
}
