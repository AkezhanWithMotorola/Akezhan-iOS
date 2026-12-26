package com.lormusic.app.data

import android.content.Context
import com.lormusic.app.model.Song
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder

/**
 * The moving covers of Apple Music. The page of an album names its film; when it cannot be read, the open catalogue of m8tec (github.com/m8tec/apple-music-animated-artworks) is asked.
 * Most albums have none, and that is remembered too.
 */
internal object AnimatedCovers {
    private const val AGAIN = 14 * 24 * 3600_000L
    private val one = Mutex()

    private fun key(song: Song) = "${SameSong.plain(song.artist.split(',', '&', ';').first())}|${SameSong.plain(if (song.isRemoteYt && song.album == "YouTube Music" || song.isRemoteSc) song.title else song.album.ifBlank { song.title })}"

    /** The address of the film (HLS or MP4), or null. */
    suspend fun find(context: Context, song: Song): String? = withContext(Dispatchers.IO) {
        if (song.artist.isBlank() || song.title.isBlank() || song.artist.startsWith("<") || com.lormusic.app.service.Breaks.isOne(song.id)) return@withContext null
        val prefs = context.applicationContext.getSharedPreferences("animated_covers", Context.MODE_PRIVATE); val key = key(song)
        fun kept(): String? = prefs.getString(key, null)?.takeIf { it.substringAfter(' ').isNotEmpty() || System.currentTimeMillis() - (it.substringBefore(' ').toLongOrNull() ?: 0) < AGAIN }
        kept()?.let { return@withContext it.substringAfter(' ').ifEmpty { null } }
        one.withLock {
            kept()?.let { return@withLock it.substringAfter(' ').ifEmpty { null } }
            var answered = false
            val apple = try { AppleMusic.songs(song) } catch (e: CancellationException) { throw e } catch (_: Exception) { null }
            apple?.firstOrNull()?.let { Explicit.mark(song.id, it.explicit) }
            val film = apple?.take(3)?.firstNotNullOfOrNull { one -> one.page?.let(AppleMusic::load)?.let { answered = true; inPage(it) } } ?: run {
                val album = apple?.firstOrNull()?.album?.ifBlank { null } ?: song.album
                fun enc(s: String) = URLEncoder.encode(s, "UTF-8")
                AppleMusic.load("https://artwork.m8tec.top/api/v1/artwork/search?artist=${enc(song.artist)}&album=${enc(album)}").let { if (it != null && apple != null) answered = true; it?.let(::inAnswer) }
            }
            // Without the net nothing is known, so nothing is remembered.
            if (film != null || answered) prefs.edit().putString(key, "${System.currentTimeMillis()} ${film.orEmpty()}").apply()
            film
        }
    }

    fun forget(context: Context, song: Song) = context.applicationContext.getSharedPreferences("animated_covers", Context.MODE_PRIVATE).edit().remove(key(song)).apply()

    private val address = Regex("""https://mvod\.itunes\.apple\.com/[^"'\s<>\\]+?\.(?:m3u8|mp4)""")

    /** The film of the album itself stands first in its page, square ones before tall ones. */
    fun inPage(page: String): String? {
        val text = page.replace("\\u002F", "/").replace("\\/", "/").replace("&amp;", "&")
        for (name in listOf("motionDetailSquare", "motionSquareVideo1x1", "videoArtwork", "amp-ambient-video")) {
            val at = text.indexOf(name); if (at < 0) continue
            address.find(text, at)?.takeIf { it.range.first - at < 4000 }?.let { return it.value }
        }
        return null
    }

    fun inAnswer(answer: String): String? {
        fun walk(node: Any?, wanted: Boolean): String? = when (node) {
            is JSONObject -> node.keys().asSequence().sortedByDescending { "square" in it.lowercase() }.firstNotNullOfOrNull { walk(node.opt(it), true) }
            is JSONArray -> (0 until node.length()).firstNotNullOfOrNull { walk(node.opt(it), wanted) }
            is String -> node.takeIf { it.startsWith("https://") && it.substringBefore('?').let { p -> p.endsWith(".m3u8") || p.endsWith(".mp4") } }
            else -> null
        }
        return runCatching { walk(if (answer.trimStart().startsWith("[")) JSONArray(answer) else JSONObject(answer), false) }.getOrNull()
    }
}
