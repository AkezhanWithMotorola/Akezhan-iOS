package com.lormusic.app.data

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.annotation.OptIn
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.MetadataRetriever
import androidx.media3.extractor.metadata.id3.BinaryFrame
import androidx.media3.extractor.metadata.id3.TextInformationFrame
import androidx.media3.extractor.metadata.vorbis.VorbisComment
import com.lormusic.app.model.LyricLine
import com.lormusic.app.model.Song
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

/** The lyrics which are on the phone: those in the files of the songs, those the listener has added, and everything that was found before. They need no network. */
internal object LyricLibrary {
    /** @property fresh whether there is no need to look for something better yet. */
    class Kept(val lines: List<LyricLine>, val source: LyricsSource?, val fresh: Boolean)

    var size by mutableIntStateOf(0); private set

    private fun folder(context: Context) = File(context.filesDir, "lyrics")
    private fun plain(s: String) = s.lowercase().trim()
    private fun name(vararg parts: String) = MessageDigest.getInstance("SHA-256").digest(parts.joinToString("|").toByteArray()).take(16).joinToString("") { "%02x".format(it) }
    private fun found(context: Context, song: Song) = File(folder(context), name(plain(song.artist), plain(song.title), "${song.durationMs / 1000}") + ".json")
    /** Files which were added know no length, and the name of the artist may be missing. */
    private fun added(context: Context, artist: String, title: String) = File(folder(context), "own-" + name(plain(artist), plain(title)) + ".json")

    private val spoiled = Regex("^\\s*(?:v\\d{1,4}|bg)\\s*:|&(?:#[xX]?[0-9a-fA-F]+|[a-z]{2,6});")

    private fun read(file: File): Kept? = runCatching {
        val all = JSONObject(file.readText()); val lines = LyricWords.linesOf(all.getJSONArray("lines").toString())
        val best = lines.any { it.timedSpans.isNotEmpty() }; val age = System.currentTimeMillis() - all.optLong("at")
        // Before 2.10 the signs of HTML and those of the voices were kept as if somebody sang them.
        if (file.name.startsWith("own-").not() && lines.any { spoiled.containsMatchIn(it.content) }) return null
        Kept(lines, LyricsSource.entries.firstOrNull { it.name == all.optString("source") }, best || age < TimeUnit.DAYS.toMillis(if (lines.any { it.timeStampMs > 0 }) 30 else 3)).takeIf { lines.isNotEmpty() }
    }.getOrNull()

    private fun write(file: File, lines: List<LyricLine>, source: LyricsSource) {
        file.parentFile?.mkdirs(); val half = File(file.path + ".part")
        half.writeText(JSONObject().put("source", source.name).put("at", System.currentTimeMillis()).put("lines", org.json.JSONArray(LyricWords.textOf(lines))).toString())
        if (!half.renameTo(file)) half.delete()
    }

    fun count(context: Context) { size = folder(context).list { _, name -> name.endsWith(".json") }?.size ?: 0 }

    fun own(context: Context, song: Song): List<LyricLine>? = (read(added(context, song.artist, song.title)) ?: read(added(context, song.artist.split(',', '&', ';').first(), song.title)) ?: read(added(context, "", song.title)))?.lines

    fun kept(context: Context, song: Song): Kept? = found(context, song).takeIf { it.exists() }?.let { file -> read(file)?.also { file.setLastModified(System.currentTimeMillis()) } }

    fun keep(context: Context, song: Song, lines: List<LyricLine>, source: LyricsSource) {
        val clean = lines.filterNot { it.isTranslation }; if (clean.isEmpty()) return
        runCatching {
            write(found(context, song), clean, source)
            // What was not heard for the longest time goes first; what the listener added stays.
            val all = folder(context).listFiles { f -> f.name.endsWith(".json") && !f.name.startsWith("own-") }.orEmpty()
            if (all.size > MOST) all.sortedBy { it.lastModified() }.take(all.size - MOST + MOST / 20).forEach { it.delete() }
        }
        count(context)
    }

    /** Adds .lrc, .txt and .ttml files. The song is told by the tags in them, or by a name like "Artist - Title". @return how many were read. */
    suspend fun add(context: Context, files: List<Uri>): Int = withContext(Dispatchers.IO) {
        var good = 0
        for (uri in files) runCatching {
            val name = context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { if (it.moveToFirst()) it.getString(0) else null } ?: uri.lastPathSegment.orEmpty()
            val raw = context.contentResolver.openInputStream(uri)!!.use { input -> val data = ByteArray(LARGEST + 1); var size = 0; while (size < data.size) { val n = input.read(data, size, data.size - size); if (n < 0) break; size += n }; check(size <= LARGEST); textOf(data.copyOf(size)) }
            val lines = LyricsRepository.parse(raw); check(lines.isNotEmpty())
            val (artist, title) = songOf(name, raw); check(title.isNotBlank())
            write(added(context, artist, title), lines, LyricsSource.DEVICE); good++
        }
        LyricsRepository.forgetAll(); count(context); good
    }

    /** UTF-8 unless it cannot be; older files are in the letters of Windows. */
    internal fun textOf(data: ByteArray): String {
        if (data.size > 1 && (data[0].toInt() and 0xff to (data[1].toInt() and 0xff)).let { it == (0xff to 0xfe) || it == (0xfe to 0xff) }) return String(data, Charsets.UTF_16)
        return runCatching { Charsets.UTF_8.newDecoder().decode(java.nio.ByteBuffer.wrap(data)).toString() }.getOrElse { String(data, java.nio.charset.Charset.forName("windows-1251")) }
    }

    internal fun songOf(name: String, raw: String): Pair<String, String> {
        fun tag(id: String) = Regex("""^\s*\[$id:\s*(.*?)\s*]\s*$""", setOf(RegexOption.MULTILINE, RegexOption.IGNORE_CASE)).find(raw)?.groupValues?.get(1).orEmpty()
        val base = name.substringBeforeLast('.').replace('_', ' ').replace(Regex("""^\d{1,3}\s*[.\-–]\s*(?=\S)"""), "").trim(); val parts = base.split(Regex("""\s+[-–—]\s+"""), 2)
        return tag("ar").ifBlank { if (parts.size > 1) parts[0].trim() else "" } to tag("ti").ifBlank { parts.last().trim() }
    }

    /** What stands in the file of the song itself: ID3 of MP3 and WAV, the comments of FLAC and OGG, the tags of M4A. Files next to it, too, where Android lets the app see them. */
    @OptIn(UnstableApi::class)
    suspend fun inFile(context: Context, song: Song): List<LyricLine> {
        val beside = withContext(Dispatchers.IO) { song.filePath?.let { path -> listOf("lrc", "elrc", "ttml", "txt").firstNotNullOfOrNull { end -> runCatching { File(path.substringBeforeLast('.') + "." + end).takeIf { it.canRead() && it.length() in 1..LARGEST }?.let { LyricsRepository.parse(textOf(it.readBytes())) } }.getOrNull()?.ifEmpty { null } } } }
        if (beside != null) return beside
        if (!song.isLocal && !song.uri.startsWith("content:") && !song.uri.startsWith("file:")) return emptyList()
        val uri = if (song.uri.startsWith("content:") || song.uri.startsWith("file:")) Uri.parse(song.uri) else song.filePath?.let { Uri.fromFile(File(it)) } ?: return emptyList()
        return withContext(Dispatchers.IO) { runCatching {
            val tracks = MetadataRetriever.retrieveMetadata(context, MediaItem.fromUri(uri)).get(5, TimeUnit.SECONDS)
            val texts = ArrayList<String>()
            for (t in 0 until tracks.length) for (f in 0 until tracks[t].length) { val meta = tracks[t].getFormat(f).metadata ?: continue
                for (i in 0 until meta.length()) when (val entry = meta[i]) {
                    is BinaryFrame -> when (entry.id) { "SYLT" -> LyricFormats.synced(entry.data); "USLT" -> LyricFormats.unsynced(entry.data); else -> null }?.let { texts += it }
                    is TextInformationFrame -> if (entry.id == "USLT" || entry.id == "TXXX" && entry.description?.contains("lyrics", true) == true) texts += entry.values.joinToString("\n")
                    is VorbisComment -> if (entry.key.uppercase() in setOf("LYRICS", "SYNCEDLYRICS", "UNSYNCEDLYRICS", "UNSYNCED LYRICS")) texts += entry.value
                } }
            texts.map { LyricsRepository.parse(it) }.maxByOrNull { LyricsRepository.quality(it) }.orEmpty()
        }.getOrDefault(emptyList()) }
    }

    private const val MOST = 3000
    private const val LARGEST = 1_000_000
}
