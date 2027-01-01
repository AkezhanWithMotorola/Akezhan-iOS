package com.lormusic.app.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/**
 * What people listen to one after the other, as ListenBrainz has counted it: free, without an account, made from the listens which its members share.
 * It is asked by the names of songs and learns nothing about who asks.
 */
internal object ListenBrainz {
    /** @property reference the song it is like. @property score how often both were heard in one go. */
    class Like(val title: String, val artist: String, val album: String, val cover: String?, val score: Int, val reference: String, val id: String)

    private const val SITE = "https://labs.api.listenbrainz.org"
    /** Counted from single sittings over the last years: two songs belong together when the same person plays both within five minutes of each other. */
    private const val COUNTED = "session_based_days_7500_session_300_contribution_5_threshold_15_limit_50_skip_30"

    private fun load(path: String): String? = runCatching {
        val connection = (URL(SITE + path).openConnection() as HttpURLConnection).apply { connectTimeout = 6000; readTimeout = 12_000; setRequestProperty("User-Agent", "AkeHook"); setRequestProperty("Accept", "application/json") }
        try { if (connection.responseCode != 200) null else connection.inputStream.bufferedReader().use { it.readText() } } finally { connection.disconnect() }
    }.getOrNull()

    private fun coded(s: String) = URLEncoder.encode(s, "UTF-8").replace("+", "%20")
    private val numbers = java.util.concurrent.ConcurrentHashMap<String, String>()

    /** The number of a song in MusicBrainz; null when it is not known there, or nobody answers. */
    suspend fun number(artist: String, title: String): String? = withContext(Dispatchers.IO) {
        if (artist.isBlank() || title.isBlank()) return@withContext null
        val key = SameSong.plain(artist) + "|" + SameSong.plain(title)
        numbers[key]?.let { return@withContext it.ifEmpty { null } }
        val exact = load("/acr-lookup/json?artist_credit_name=${coded(artist)}&recording_name=${coded(title)}")
        val found = exact?.let { first(it, artist, title) } ?: load("/recording-search/json?query=${coded("$artist $title".take(120))}")?.let { first(it, artist, title) ?: "" }
        if (found != null) { if (numbers.size > 600) numbers.clear(); numbers[key] = found }
        found?.ifEmpty { null }
    }

    /** The first answer which is that song. A name in other letters is the same one when the title says so: Molchat Doma, Молчат Дома. */
    internal fun first(answer: String, artist: String, title: String): String? = runCatching {
        val all = JSONArray(answer)
        List(all.length()) { all.getJSONObject(it) }.firstOrNull { SameSong.title(it.optString("recording_name"), title) && SameSong.artist(it.optString("artist_credit_name"), artist) }?.optString("recording_mbid")?.ifBlank { null }
    }.getOrNull()

    /** What is like the songs with these [numbers], the best first for each of them. */
    suspend fun like(numbers: List<String>): List<Like> = withContext(Dispatchers.IO) {
        if (numbers.isEmpty()) emptyList() else load("/similar-recordings/json?recording_mbids=${numbers.joinToString(",")}&algorithm=$COUNTED")?.let(::likes).orEmpty()
    }

    internal fun likes(answer: String): List<Like> = runCatching {
        val all = JSONArray(answer)
        List(all.length()) { all.getJSONObject(it) }.mapNotNull { r: JSONObject ->
            fun text(name: String) = if (r.isNull(name)) "" else r.optString(name)
            val picture = r.optLong("caa_id"); val release = text("caa_release_mbid")
            Like(text("recording_name"), text("artist_credit_name"), text("release_name"), if (picture > 0 && release.isNotEmpty()) "https://coverartarchive.org/release/$release/$picture-500.jpg" else null, r.optInt("score"), text("reference_mbid"), text("recording_mbid"))
                .takeIf { it.title.isNotBlank() && it.artist.isNotBlank() }
        }
    }.getOrDefault(emptyList())
}
