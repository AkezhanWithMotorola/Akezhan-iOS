package com.lormusic.app.data

import com.lormusic.app.model.Song
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/** What Apple says about a song. @property page the address of its album. @property explicit also when the shop only has a cleaned version: then the song itself is not clean. */
internal class AppleSong(val page: String?, val album: String, val explicit: Boolean, val collection: Long, val track: Long = 0)

/** The shop of Apple, as far as anybody may look into it without an account. */
internal object AppleMusic {
    const val BROWSER = "Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/17.4 Safari/605.1.15"

    /** What stands there; nothing when there is no such page, and null when nobody answers. */
    fun load(url: String): String? = runCatching {
        val connection = (URL(url).openConnection() as HttpURLConnection).apply { connectTimeout = 8000; readTimeout = 12_000; setRequestProperty("User-Agent", BROWSER); setRequestProperty("Accept-Language", "en-US,en;q=0.9") }
        try { if (connection.responseCode == 404) "" else if (connection.responseCode != 200) null else connection.inputStream.bufferedReader().use { it.readText() } } finally { connection.disconnect() }
    }.getOrNull()

    suspend fun song(song: Song): AppleSong? = songs(song)?.firstOrNull()

    private val heard = java.util.Collections.synchronizedMap(object : LinkedHashMap<String, List<AppleSong>>(64, .75f, true) { override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, List<AppleSong>>) = size > 80 })

    /** The song on every album which it is on, the likeliest first. Null when the shop does not answer: it does not like many questions in a minute. */
    suspend fun songs(song: Song): List<AppleSong>? = withContext(Dispatchers.IO) {
        heard[song.id]?.let { return@withContext it }
        val words = "${song.artist.split(',', '&', ';').first().trim()} ${song.title}".take(120)
        val answer = load("https://itunes.apple.com/search?media=music&entity=song&limit=15&term=${URLEncoder.encode(words, "UTF-8")}") ?: return@withContext null
        all(answer, song).also { heard[song.id] = it }
    }

    fun choose(answer: String, song: Song) = all(answer, song).firstOrNull()

    /** The same song out of what the shop has found. When its album is known, only that one counts: another one has another cover. */
    fun all(answer: String, song: Song): List<AppleSong> = runCatching {
        val all = JSONObject(answer).optJSONArray("results") ?: return emptyList()
        val known = song.album.isNotBlank() && !song.isRemoteSc && !song.album.equals("YouTube Music", true) && !song.album.startsWith("<")
        val found = List(all.length()) { all.getJSONObject(it) }.filter { r ->
            SameSong.same(r.optString("trackName"), r.optString("artistName"), (r.optLong("trackTimeMillis") / 1000).toInt(), song.title, song.artist, (song.durationMs / 1000).toInt())
        }.sortedBy { r -> kotlin.math.abs(r.optLong("trackTimeMillis") - song.durationMs) / 2000 }.distinctBy { it.optLong("collectionId") }
        (if (known) found.filter { SameSong.title(it.optString("collectionName"), song.album) }.ifEmpty { found.take(1) } else found).map { r ->
            AppleSong(r.optString("collectionViewUrl").ifBlank { null }?.substringBefore('?'), r.optString("collectionName"), r.optString("trackExplicitness").let { e -> e == "explicit" || e == "cleaned" && !Regex("\\bclean", RegexOption.IGNORE_CASE).containsMatchIn(song.title + " " + song.album) }, r.optLong("collectionId"), r.optLong("trackId"))
        }
    }.getOrDefault(emptyList())
}
