package com.lormusic.app.data

import android.content.Context
import androidx.compose.runtime.mutableStateMapOf
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import com.lormusic.app.model.Song
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.json.JSONObject

/**
 * In which formats Apple Music has the album of a song: Lossless, Hi-Res Lossless, Dolby Atmos and whatever they add next. It stands in the open page of the album, so nobody has to
 * sign in. The recordings themselves are encrypted there and are only for their subscribers; this only tells what there is.
 */
internal object AudioFormats {
    private const val AGAIN = 14 * 24 * 3600_000L
    private val known = mutableStateMapOf<String, List<String>>()

    /** The names of the formats of [song], the best first; null as long as nothing is known. */
    fun of(song: Song): List<String>? = known[song.id]

    suspend fun learn(context: Context, song: Song) {
        if (known.containsKey(song.id) || song.artist.isBlank() || song.title.isBlank() || song.artist.startsWith("<") || com.lormusic.app.service.Breaks.isOne(song.id)) return
        val prefs = context.applicationContext.getSharedPreferences("audio_formats", Context.MODE_PRIVATE); val key = "${SameSong.plain(song.artist)}|${SameSong.plain(song.title)}"
        val kept = withContext(Dispatchers.IO) { prefs.getString(key, null) }
        if (kept != null && System.currentTimeMillis() - (kept.substringBefore('\n').toLongOrNull() ?: 0) < AGAIN) { known[song.id] = kept.split('\n').drop(1).filter { it.isNotEmpty() }; return }
        // Songs which are only passed by are not asked for.
        delay(3500)
        val page = AppleMusic.songs(song)?.firstOrNull()?.page
        val text = withContext(Dispatchers.IO) { page?.let(AppleMusic::load) } ?: return
        val found = inPage(text) ?: return
        known[song.id] = found
        withContext(Dispatchers.IO) { prefs.edit().putString(key, (listOf(System.currentTimeMillis().toString()) + found).joinToString("\n")).apply() }
    }

    private val badges = Regex(""""audioBadges"\s*:\s*(\{[^{}]*\})""")
    private val names = linkedMapOf("hiResLossless" to "Hi-Res Lossless", "lossless" to "Lossless", "dolbyAtmos" to "Dolby Atmos", "dolbyAudio" to "Dolby Audio", "digitalMaster" to "Apple Digital Master")

    /** Reads the badges of the album itself, which stand first. A badge that did not exist when this was written gets its name from its key. */
    fun inPage(page: String): List<String>? {
        val found = badges.find(page.replace("\\\"", "\"")) ?: return null
        val all = runCatching { JSONObject(found.groupValues[1]) }.getOrNull() ?: return null
        val on = all.keys().asSequence().filter { all.optBoolean(it) }.toSet()
        // Hi-Res says it already.
        return (names.filterKeys { it in on && !(it == "lossless" && "hiResLossless" in on) }.values + (on - names.keys).sorted().map(::spoken)).toList()
    }

    /** "spatialVideoPlus" becomes "Spatial Video Plus". */
    internal fun spoken(key: String) = key.replace(Regex("(?<=[a-z0-9])(?=[A-Z])"), " ").replaceFirstChar { it.uppercase() }

    /** What the player really plays, for example "ALAC · 24 bit · 96 kHz" or "AAC · 256 kbit/s · 44.1 kHz". */
    fun played(format: Format?): String? {
        val mime = format?.sampleMimeType ?: return null
        val name = when {
            mime == MimeTypes.AUDIO_ALAC -> "ALAC (Lossless)"
            mime == MimeTypes.AUDIO_FLAC -> "FLAC (Lossless)"
            mime == MimeTypes.AUDIO_RAW -> "PCM (Lossless)"
            mime == MimeTypes.AUDIO_TRUEHD -> "Dolby TrueHD"
            mime == MimeTypes.AUDIO_E_AC3_JOC -> "Dolby Atmos (E-AC-3)"
            mime == MimeTypes.AUDIO_E_AC3 -> "Dolby Digital Plus"
            mime == MimeTypes.AUDIO_AC3 -> "Dolby Digital"
            mime == MimeTypes.AUDIO_AC4 -> "Dolby AC-4"
            mime == MimeTypes.AUDIO_AAC -> "AAC"
            mime == MimeTypes.AUDIO_MPEG -> "MP3"
            mime == MimeTypes.AUDIO_OPUS -> "Opus"
            mime == MimeTypes.AUDIO_VORBIS -> "Vorbis"
            else -> mime.substringAfter('/').uppercase()
        }
        val bits = when (format.pcmEncoding) { C.ENCODING_PCM_16BIT -> 16; C.ENCODING_PCM_24BIT -> 24; C.ENCODING_PCM_32BIT, C.ENCODING_PCM_FLOAT -> 32; else -> null }
        val rate = format.sampleRate.takeIf { it > 0 }?.let { if (it % 1000 == 0) "${it / 1000} kHz" else "%.1f kHz".format(java.util.Locale.ROOT, it / 1000f) }
        return listOfNotNull(name, bits?.let { "$it bit" }, format.bitrate.takeIf { it > 0 }?.let { "${it / 1000} kbit/s" }, rate, format.channelCount.takeIf { it > 2 }?.let { "$it ch" }).joinToString(" · ")
    }
}
