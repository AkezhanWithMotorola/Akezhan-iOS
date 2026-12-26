package com.lormusic.app.data

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.mutableStateMapOf
import com.lormusic.app.model.Song
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Which songs carry the mark [E], "explicit". Only a shop or a site says so (YouTube Music, SoundCloud, Apple); nothing is guessed from the words. What was learned is remembered,
 * so that every song is asked for once.
 */
object Explicit {
    private val known = mutableStateMapOf<String, Boolean>()
    private var prefs: SharedPreferences? = null
    private val asked = java.util.Collections.synchronizedSet(HashSet<String>())
    private val one = Mutex()

    fun open(context: Context) {
        if (prefs != null) return
        val p = context.applicationContext.getSharedPreferences("explicit", Context.MODE_PRIVATE); prefs = p
        p.all.forEach { (id, on) -> if (on is Boolean) known.putIfAbsent(id, on) }
    }

    /** Null as long as nobody has said anything. */
    fun of(song: Song): Boolean? = known[song.id]

    fun mark(id: String, on: Boolean) {
        if (known[id] == on) return
        // A list on the screen may be read while a page is loaded.
        androidx.compose.runtime.snapshots.Snapshot.withMutableSnapshot { known[id] = on }
        prefs?.edit()?.putBoolean(id, on)?.apply()
    }

    /** Marks the YouTube song [id] out of what the site has sent about it. */
    internal fun read(id: String, item: org.json.JSONObject) = mark(id, badge(item.opt("badges")) || badge(item.opt("subtitleBadges")))
    internal fun badge(node: Any?): Boolean = node != null && node.toString().contains("MUSIC_EXPLICIT_BADGE")

    /** Looks a song of the phone up where songs are sold. */
    suspend fun learn(context: Context, song: Song) {
        open(context)
        if (known[song.id] != null || song.title.isBlank() || song.artist.isBlank() || song.artist.startsWith("<") || song.artist == "Неизвестный исполнитель" || com.lormusic.app.service.Breaks.isOne(song.id)) return
        one.withLock {
            if (known[song.id] != null || !asked.add(song.id)) return
            try {
                val seconds = (song.durationMs / 1000).toInt()
                val apple = AppleMusic.song(song)
                if (apple != null) { mark(song.id, apple.explicit); return }
                val found = YouTubeMusicRepository.searchYtMusic("${song.artist} ${song.title}", 4).firstOrNull { SameSong.same(it.title, it.artist, (it.durationMs / 1000).toInt(), song.title, song.artist, seconds) } ?: return
                known[found.id]?.let { mark(song.id, it) }
            } catch (e: CancellationException) { asked.remove(song.id); throw e } catch (_: Exception) { asked.remove(song.id) }
        }
    }
}
