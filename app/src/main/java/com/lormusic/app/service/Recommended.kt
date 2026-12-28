package com.lormusic.app.service

import android.net.Uri
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import com.lormusic.app.data.SoundCloudRepository
import com.lormusic.app.data.YouTubeMusicRepository
import com.lormusic.app.model.Song
import java.util.concurrent.ConcurrentHashMap

/** Songs which AutoMix and the radio may play although nobody has put them into the queue. */
internal object Recommended {
    /** Those which came into the queue: the list on the screen finds them here. */
    val taken = ConcurrentHashMap<String, Song>()
    /** The songs on the phone, without those which the listener has hidden. */
    @Volatile var songs: () -> List<Song> = { emptyList() }
    val library get() = songs()
    /** How often the listener has played every song, and which ones are favourites. Not on the main thread. */
    @Volatile var plays: () -> Map<String, Int> = { emptyMap() }
    @Volatile var loved: (String) -> Boolean = { false }

    private val like = ConcurrentHashMap<String, List<Song>>()

    /**
     * What the services play after this song by themselves: YouTube Music and SoundCloud for their own songs; for a file YouTube Music is asked by its name.
     * Nothing without the network. Songs which last as long as a set or are no more than a snippet are left out.
     */
    suspend fun after(item: MediaItem): List<Song> = like[item.mediaId] ?: run {
        val id = item.mediaId
        val video = if (id.startsWith("yt_v_")) id.removePrefix("yt_v_") else null
        val found = when {
            video != null -> YouTubeMusicRepository.songsLike(video)
            id.startsWith("sc_") -> SoundCloudRepository.songsLike(id.removePrefix("sc_"))
            else -> {
                val name = listOf(item.mediaMetadata.artist, item.mediaMetadata.title).map { it?.toString()?.trim().orEmpty() }
                    .filterNot { it.isBlank() || it.startsWith("<") || it.equals("Неизвестный исполнитель", true) }
                if (name.size < 2) emptyList() else YouTubeMusicRepository.searchYtMusic(name.joinToString(" "), 3).firstOrNull()?.let { YouTubeMusicRepository.songsLike(it.id.removePrefix("yt_v_")) }.orEmpty()
            }
        }.filter { it.durationMs in 75_000..600_000 }
        if (found.isNotEmpty()) { if (like.size > 50) like.clear(); like[id] = found }
        found
    }
}

private val VIDEO_ID = Regex("[A-Za-z0-9_-]{11}")

/** How the player gets to a song. */
internal fun Song.toMediaItem(): MediaItem {
    val metadataBuilder = MediaMetadata.Builder()
        .setTitle(title)
        .setArtist(artist)
        .setAlbumTitle(album)
    if (!albumArtUri.isNullOrBlank()) {
        metadataBuilder.setArtworkUri(Uri.parse(albumArtUri))
    }
    val effectiveUri = if (id.startsWith("yt_v_") && !isLocal) {
        "yt://${id.removePrefix("yt_v_")}"
    } else if ((id.startsWith("sc_") || isRemoteSc) && !isLocal) {
        com.lormusic.app.data.SoundCloudRepository.playerAddress(id.removePrefix("sc_"))
    } else {
        uri
    }
    val youtubeHls = effectiveUri.startsWith("yt://") &&
        effectiveUri.removePrefix("yt://").matches(VIDEO_ID)
    val playbackUri = if (youtubeHls) effectiveUri.replaceFirst("yt://", "yt-hls://") else effectiveUri
    val mediaItemBuilder = MediaItem.Builder()
        .setMediaId(id)
        .setUri(playbackUri)
        .setMediaMetadata(metadataBuilder.build())

    // Only what is a playlist may be called one: a SoundCloud track which exists as a file used to end in "Source error" here.
    if (youtubeHls || effectiveUri.contains(".m3u8")) {
        mediaItemBuilder.setMimeType(androidx.media3.common.MimeTypes.APPLICATION_M3U8)
    }

    return mediaItemBuilder.build()
}
