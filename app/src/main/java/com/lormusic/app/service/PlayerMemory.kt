package com.lormusic.app.service

import android.content.Context
import android.os.Handler
import android.os.Looper
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.exoplayer.ExoPlayer
import com.lormusic.app.model.PlaybackContext
import com.lormusic.app.model.PlaybackContextType
import com.lormusic.app.model.Song
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors

/** What the player plays, as a page needs it which has just been opened. */
internal class Remembered(val queue: List<Song>, val index: Int, val position: Long, val shuffle: Boolean, val repeat: Int, val context: PlaybackContext?)

/**
 * The player lives longer than the page: the music goes on when the app is swiped away, and the page which comes back has to show it. This remembers the songs of the
 * queue as long as the process lives, and writes them and the place in the song down for the time after it. Main thread, but for the writing.
 */
internal object PlayerMemory {
    private val songs = ConcurrentHashMap<String, Song>()
    private val writer = Executors.newSingleThreadExecutor { Thread(it, "player-memory").apply { isDaemon = true; priority = Thread.MIN_PRIORITY } }
    private val handler by lazy { Handler(Looper.getMainLooper()) }
    private var context: PlaybackContext? = null
    private var shuffle = false

    /** The page knows more about a song than the player does. */
    fun know(queue: Collection<Song>) { if (songs.size > 6000) songs.clear(); queue.forEach { songs[it.id] = it } }
    fun know(context: PlaybackContext?, shuffle: Boolean) { this.context = context; this.shuffle = shuffle }

    fun known(id: String): Song? = songs[id] ?: Recommended.taken[id]

    fun song(item: MediaItem): Song = songs[item.mediaId] ?: Recommended.taken[item.mediaId] ?: item.mediaMetadata.let { m ->
        val id = item.mediaId
        Song(id, m.title?.toString().orEmpty(), m.artist?.toString().orEmpty(), m.albumTitle?.toString().orEmpty(), 0L, item.localConfiguration?.uri?.toString().orEmpty(), id.hashCode(),
            m.artworkUri?.toString(), isLocal = !id.startsWith("yt_") && !id.startsWith("sc_"), isRemoteYt = id.startsWith("yt_"), isRemoteSc = id.startsWith("sc_"))
    }

    /** What [player] has in it now, or null when that is nothing. */
    fun playing(player: Player): Remembered? {
        val count = player.mediaItemCount
        if (count == 0 || ExternalPlaybackSession.active) return null
        return Remembered(List(count) { song(player.getMediaItemAt(it)) }, player.currentMediaItemIndex.coerceIn(0, count - 1), player.currentPosition.coerceAtLeast(0), shuffle, player.repeatMode, context)
    }

    // ---- For the time after the process.

    private fun folder(context: Context) = File(context.filesDir, "player").apply { mkdirs() }

    fun watch(app: Context, player: ExoPlayer) {
        val folder = folder(app)
        fun place() {
            if (player.mediaItemCount == 0 || ExternalPlaybackSession.active) return
            val item = player.currentMediaItem?.mediaId ?: return
            // A jingle is gone tomorrow: the song after it is where to go on.
            val json = JSONObject().put("id", if (Breaks.isOne(item)) (player.currentMediaItemIndex until player.mediaItemCount).map { player.getMediaItemAt(it).mediaId }.firstOrNull { !Breaks.isOne(it) } else item)
                .put("at", if (Breaks.isOne(item)) 0 else player.currentPosition.coerceAtLeast(0)).put("repeat", player.repeatMode).put("shuffle", shuffle).toString()
            writer.execute { write(File(folder, "place.json"), json) }
        }
        val queue = Runnable {
            val now = playing(player) ?: return@Runnable; val about = context
            val from = (now.index - 100).coerceAtLeast(0); val some = now.queue.drop(from).take(MOST).filterNot { Breaks.isOne(it.id) }
            writer.execute { write(File(folder, "queue.json"), written(some, about)) }
        }
        val tick = object : Runnable { override fun run() { if (player.isPlaying) { place(); handler.postDelayed(this, 10_000) } } }
        player.addListener(object : Player.Listener {
            override fun onTimelineChanged(timeline: Timeline, reason: Int) {
                if (reason != Player.TIMELINE_CHANGE_REASON_PLAYLIST_CHANGED) return
                // The radio moves several songs at once.
                handler.removeCallbacks(queue); handler.postDelayed(queue, 800)
            }
            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) = place()
            override fun onIsPlayingChanged(isPlaying: Boolean) { place(); handler.removeCallbacks(tick); if (isPlaying) handler.postDelayed(tick, 10_000) }
            override fun onPositionDiscontinuity(oldPosition: Player.PositionInfo, newPosition: Player.PositionInfo, reason: Int) { if (reason == Player.DISCONTINUITY_REASON_SEEK) place() }
        })
    }

    /** Never half a file, whenever the phone is switched off. */
    private fun write(file: File, text: String) { runCatching { val next = File(file.path + ".new"); next.writeText(text); if (!next.renameTo(file)) next.delete() } }

    /** What was played when the app was last there. */
    fun last(app: Context): Remembered? = runCatching {
        val folder = folder(app); val place = JSONObject(File(folder, "place.json").readText())
        val (queue, about) = read(File(folder, "queue.json").readText())
        val index = queue.indexOfFirst { it.id == place.optString("id") }
        if (index < 0) return null
        Remembered(queue, index, place.optLong("at"), place.optBoolean("shuffle"), place.optInt("repeat"), about)
    }.getOrNull()

    fun written(songs: List<Song>, context: PlaybackContext?): String = JSONObject().put("songs", JSONArray().also { all ->
        for (s in songs) all.put(JSONObject().put("id", s.id).put("title", s.title).put("artist", s.artist).put("album", s.album).put("ms", s.durationMs).put("uri", s.uri).put("seed", s.coverColorSeed)
            .put("art", s.albumArtUri).put("local", s.isLocal).put("path", s.filePath).put("folder", s.folderName).put("added", s.dateAddedSec).put("genre", s.genre).put("year", s.year).put("track", s.trackNumber).put("yt", s.isRemoteYt).put("sc", s.isRemoteSc))
    }).also { if (context != null && context.type != PlaybackContextType.RADIO) it.put("from", context.type.name).put("name", context.title) }.toString()

    fun read(text: String): Pair<List<Song>, PlaybackContext?> {
        val json = JSONObject(text); val all = json.getJSONArray("songs")
        fun JSONObject.text(name: String) = if (isNull(name)) null else optString(name)
        val songs = List(all.length()) { all.getJSONObject(it) }.map { s ->
            Song(s.getString("id"), s.optString("title"), s.optString("artist"), s.optString("album"), s.optLong("ms"), s.optString("uri"), s.optInt("seed"), s.text("art"), s.optBoolean("local"), s.text("path"),
                s.text("folder") ?: "Музыка", s.optLong("added"), s.optString("genre"), s.optString("year"), s.optString("track"), isRemoteYt = s.optBoolean("yt"), isRemoteSc = s.optBoolean("sc"))
        }
        return songs to PlaybackContextType.entries.firstOrNull { it.name == json.optString("from") }?.let { PlaybackContext(it, json.text("name")) }
    }

    private const val MOST = 600
}
