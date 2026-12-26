package com.lormusic.app.data

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.mutableStateMapOf
import com.lormusic.app.model.Song
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Which songs carry the mark [E], "explicit". A shop or a site says so (YouTube Music, SoundCloud, Apple); what was learned is remembered, so that every song is asked for once. Of songs which no shop
 * knows the words decide, when there are lyrics: that lasts until the app is closed, and the word of a shop goes before it.
 */
object Explicit {
    private val known = mutableStateMapOf<String, Boolean>()
    private val heard = mutableStateMapOf<String, Boolean>()
    private var prefs: SharedPreferences? = null
    private val asked = java.util.Collections.synchronizedSet(HashSet<String>())
    private val one = Mutex()

    fun open(context: Context) {
        if (prefs != null) return
        val p = context.applicationContext.getSharedPreferences("explicit", Context.MODE_PRIVATE); prefs = p
        p.all.forEach { (id, on) -> if (on is Boolean) known.putIfAbsent(id, on) }
    }

    /** Null as long as nobody has said anything. */
    fun of(song: Song): Boolean? = known(song.id)
    fun known(id: String): Boolean? = known[id] ?: heard[id]
    /** Is told the song about which something new is known. Any thread. */
    @Volatile var told: ((String) -> Unit)? = null

    fun mark(id: String, on: Boolean) {
        if (known[id] == on) return
        // A list on the screen may be read while a page is loaded.
        androidx.compose.runtime.snapshots.Snapshot.withMutableSnapshot { known[id] = on }
        prefs?.edit()?.putBoolean(id, on)?.apply()
        told?.invoke(id)
    }

    /** The lyrics of a song have come. Only bad words mark it; that there are none says nothing, for lyrics are often cleaned. */
    fun hear(id: String, lines: Sequence<String>) {
        if (known[id] != null || heard[id] != null || !coarse(lines)) return
        androidx.compose.runtime.snapshots.Snapshot.withMutableSnapshot { heard[id] = true }
        told?.invoke(id)
    }
    /** Two such words, or it may be a slip of whoever wrote the lyrics down. */
    internal fun coarse(lines: Sequence<String>) = lines.flatMap { WORD.findAll(it.lowercase()) }.count { BAD.matches(it.value.replace('ё', 'е')) } >= 2
    private val WORD = Regex("[\\p{L}*']+")
    private val BAD = Regex("(mother)?fuck\\p{L}*|f\\*+(k|ck)?(in|ing|ed|er)?|(bull)?shit\\p{L}*|s\\*+t|bitch\\p{L}*|nigg(a|as|er|ers|az)|puss(y|ies)|dickhead|cunts?|" +
        "(на|по|о|ни|до|за|а|от)?ху(й|я|е|ю|и)\\p{L}*|(за|на|по|вы|до|у|от|разъ|съ|въ|про|под|при)?ъ?еб(а|и|л|у|н)\\p{L}*|\\p{L}*пизд\\p{L}*|бля(дь|ди|дей|дск\\p{L}*|дство|ть)?|мудак\\p{L}*|сук(а|и|у|ой|ам)|сучк(а|и|у)")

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
