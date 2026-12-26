package com.lormusic.app.data

import android.content.Context
import android.util.Base64
import android.util.LruCache
import com.lormusic.app.model.LyricLine
import com.lormusic.app.model.Song
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import kotlin.math.abs

enum class LyricsSource(val label: String) {
    AUTO("Auto"),
    BETTER_LYRICS("BetterLyrics"),
    LRCLIB("LRCLIB"),
    LYRICS_PLUS("LyricsPlus"),
    SIMP_MUSIC("SimpMusic"),
    NETEASE("NetEase"),
    KUGOU("KuGou"),
    GENIUS("Genius"),
    YOUTUBE_MUSIC("YouTube Music"),
    QQ_MUSIC("QQ Music"),
    PAXSENIX("PaxSenix"),
    LRC_RED("lrc.red"),
    MEGALOBIZ("Megalobiz"),
    LYRICS_OVH("lyrics.ovh"),
    /** The file of the song itself, or one the listener has added. */
    DEVICE("LRC")
}

object LyricsRepository {

    val preferredSource = androidx.compose.runtime.mutableStateOf(LyricsSource.AUTO)
    val resolvedSource = androidx.compose.runtime.mutableStateOf<LyricsSource?>(null)
    val availableSources = androidx.compose.runtime.mutableStateOf<List<LyricsSource>>(emptyList())

    private val memoryCache = LruCache<String, List<LyricLine>>(120)
    private val resolvedSourceCache = LruCache<String, LyricsSource>(120)

    private val bracketsCleanupRegex = Regex("""\s*[\(\[][^)\]]*(?:official|video|audio|lyrics|lyric|visualizer|mv|hd|hq|4k|remaster|prod\.|feat\.|ft\.)[^)\]]*[\)\]]""", RegexOption.IGNORE_CASE)

    private val lyricsPlusServers = listOf(
        "https://lyricsplus.prjktla.my.id",
        "https://lyricsplus.atomix.one",
        "https://lyricsplus.binimum.org",
        "https://lyricsplus.prjktla.workers.dev",
        "https://lyricsplus-seven.vercel.app",
        "https://lyrics-plus-backend.vercel.app"
    )

    private fun keyOf(song: Song) = "${song.artist.lowercase().trim()}|${song.title.lowercase().trim()}|${song.durationMs}"

    /** 0 nothing, 1 only the text, 2 with the times of lines, 3 with those of words. */
    internal fun quality(lines: List<LyricLine>) = when { lines.isEmpty() -> 0; lines.any { it.timedSpans.isNotEmpty() } -> 3; lines.any { it.timeStampMs > 0L } -> 2; else -> 1 }

    /** Where to look, the best first. The later ones are asked only when the earlier ones know no times. */
    private val first = listOf(LyricsSource.BETTER_LYRICS, LyricsSource.SIMP_MUSIC, LyricsSource.LYRICS_PLUS, LyricsSource.LRCLIB, LyricsSource.NETEASE, LyricsSource.YOUTUBE_MUSIC)
    private val second = listOf(LyricsSource.QQ_MUSIC, LyricsSource.PAXSENIX, LyricsSource.KUGOU, LyricsSource.LRC_RED, LyricsSource.MEGALOBIZ)
    private val text = listOf(LyricsSource.GENIUS, LyricsSource.LYRICS_OVH)

    /** Sites cannot be told to stop, so they are asked here and nobody waits for the slow ones. */
    private val asking = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + Dispatchers.IO)

    suspend fun getLyricsForSong(context: Context, song: Song): List<LyricLine> = withContext(Dispatchers.IO) {
        if (!song.customLyrics.isNullOrBlank()) {
            val parsed = parse(song.customLyrics)
            if (parsed.isNotEmpty()) return@withContext parsed
        }
        val source = preferredSource.value; val songKey = keyOf(song)
        fun show(lines: List<LyricLine>, from: LyricsSource?): List<LyricLine> {
            memoryCache.put("${source.name}|$songKey", lines)
            if (from != null) { memoryCache.put("${from.name}|$songKey", lines); resolvedSourceCache.put(songKey, from); if (from !in availableSources.value) availableSources.value = availableSources.value + from }
            resolvedSource.value = from
            return lines
        }
        memoryCache.get("${source.name}|$songKey")?.takeIf { it.isNotEmpty() }?.let { return@withContext show(it, if (source == LyricsSource.AUTO) resolvedSourceCache.get(songKey) else source) }
        if (source != LyricsSource.AUTO) return@withContext ask(context, song, source).let { if (it.isEmpty()) it else show(it, source) }

        val own = ask(context, song, LyricsSource.DEVICE)
        if (quality(own) >= 2) return@withContext show(own, LyricsSource.DEVICE)
        val kept = LyricLibrary.kept(context, song)
        if (kept != null && kept.fresh && quality(kept.lines) > quality(own)) return@withContext show(kept.lines, kept.source)
        val (lines, from) = search(context, song)
        // Without a network what was found long ago is still there.
        if (kept != null && quality(kept.lines) >= quality(lines)) return@withContext show(kept.lines, kept.source)
        if (quality(own) >= quality(lines)) return@withContext if (own.isEmpty()) own else show(own, LyricsSource.DEVICE)
        if (from != null) LyricLibrary.keep(context, song, lines, from)
        show(lines, from)
    }

    /** Asks everybody else in the meantime, for the list of sources next to the lyrics. */
    suspend fun probeAvailableSources(context: Context, song: Song): List<LyricsSource> = withContext(Dispatchers.IO) {
        val songKey = keyOf(song)
        val found = LyricsSource.entries.filter { it != LyricsSource.AUTO }.map { source ->
            async {
                val key = "${source.name}|$songKey"
                val lines = memoryCache.get(key)?.takeIf { it.isNotEmpty() } ?: ask(context, song, source).also { if (it.isNotEmpty()) memoryCache.put(key, it) }
                source.takeIf { lines.isNotEmpty() }
            }
        }.awaitAll().filterNotNull()
        availableSources.value = found
        found
    }

    private suspend fun search(context: Context, song: Song): Pair<List<LyricLine>, LyricsSource?> {
        var best = emptyList<LyricLine>(); var from: LyricsSource? = null
        for (group in listOf(first, second, text)) {
            val answers = kotlinx.coroutines.channels.Channel<Pair<LyricsSource, List<LyricLine>>>(group.size)
            group.forEach { source -> asking.launch { answers.trySend(source to ask(context, song, source)) } }
            var until = System.currentTimeMillis() + PATIENCE
            for (i in group.indices) {
                val (source, lines) = kotlinx.coroutines.withTimeoutOrNull((until - System.currentTimeMillis()).coerceAtLeast(1)) { answers.receive() } ?: break
                val better = quality(lines) - quality(best)
                if (better > 0 || better == 0 && lines.isNotEmpty() && from in group && group.indexOf(source) < group.indexOf(from)) { best = lines; from = source }
                if (quality(best) == 3) return best to from
                // There is something to show; times of words are worth a moment more, but not a long one.
                if (quality(best) == 2) until = minOf(until, System.currentTimeMillis() + 2000)
            }
            if (quality(best) >= 2) break
        }
        return best to from
    }

    /** Everything one source has, or nothing: it never fails. */
    private suspend fun ask(context: Context, song: Song, source: LyricsSource): List<LyricLine> {
        val seconds = (song.durationMs / 1000L).toInt().coerceAtLeast(0)
        // As it is written, without what is added in brackets, and with the artist taken out of the title.
        val names = LinkedHashSet<Pair<String, String>>()
        val title = song.title.trim(); val artist = song.artist.trim()
        names += cleanQueryTitle(title).ifBlank { title } to cleanQueryArtist(artist)
        if (title.contains(" - ")) title.split(" - ", limit = 2).let { (a, t) -> if (t.isNotBlank()) names += cleanQueryTitle(t).ifBlank { t } to cleanQueryArtist(a) }
        val video = extractYtVideoId(song)
        fun each(query: (String, String) -> List<LyricLine>): List<LyricLine> { var best = emptyList<LyricLine>(); for ((t, a) in names) { val lines = query(t, a); if (quality(lines) > quality(best)) best = lines; if (quality(best) >= 2) break }; return best }
        return try {
            when (source) {
                LyricsSource.AUTO -> emptyList()
                LyricsSource.DEVICE -> LyricLibrary.own(context, song) ?: LyricLibrary.inFile(context, song)
                LyricsSource.BETTER_LYRICS -> each { t, a -> queryBetterLyrics(t, a, song.album, seconds) }
                LyricsSource.LRCLIB -> each { t, a -> queryLrclibGet(t, a, song.album, seconds).takeIf { quality(it) >= 2 } ?: queryLrclibSearch(t, a, seconds) }
                LyricsSource.LYRICS_PLUS -> each { t, a -> queryLyricsPlus(t, a, song.album, seconds) }
                LyricsSource.SIMP_MUSIC -> video?.let { querySimpMusicByVideoId(it) }.orEmpty()
                LyricsSource.YOUTUBE_MUSIC -> video?.let { LyricSites.youTubeMusic(it) }.orEmpty()
                LyricsSource.NETEASE -> each { t, a -> LyricSites.netEase(t, a, seconds) }
                LyricsSource.QQ_MUSIC -> each { t, a -> LyricSites.qqMusic(t, a, seconds) }
                LyricsSource.KUGOU -> each { t, a -> queryKuGou(t, a, seconds) }
                LyricsSource.PAXSENIX -> each { t, a -> queryPaxSenix(t, a, song.album, seconds) }
                LyricsSource.LRC_RED -> each(::queryLrcRed)
                LyricsSource.MEGALOBIZ -> each(::queryMegalobiz)
                LyricsSource.GENIUS -> each(::queryGenius)
                LyricsSource.LYRICS_OVH -> each(::queryLyricsOvh)
            }
        } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) { emptyList() }
    }

    private const val PATIENCE = 6500L

    /** For lyrics which were added just now. */
    internal fun forgetAll() { memoryCache.evictAll(); resolvedSourceCache.evictAll() }

    private fun cleanQueryTitle(raw: String): String {
        return raw
            .replace(bracketsCleanupRegex, "")
            .replace(Regex("""\s*\((?:feat\.?|ft\.?)[^)]*\)""", RegexOption.IGNORE_CASE), "")
            .replace(Regex("""\s*\[(?:feat\.?|ft\.?)[^\]]*]""", RegexOption.IGNORE_CASE), "")
            .replace(Regex("""\s+(?:feat\.?|ft\.?)\s+.*$""", RegexOption.IGNORE_CASE), "")
            .trim()
    }

    private fun cleanQueryArtist(raw: String): String {
        val lower = raw.lowercase()
        if (lower.contains("unknown") || lower.contains("неизвестн") || lower == "<unknown>") {
            return ""
        }
        return raw
            .replace(Regex("""\s*-\s*Topic$""", RegexOption.IGNORE_CASE), "")
            .split(Regex("""[,;&/]|(?:\s+(?:feat\.?|ft\.?|x|&)\s+)""", RegexOption.IGNORE_CASE))
            .firstOrNull()
            ?.trim() ?: raw.trim()
    }

    private fun extractYtVideoId(song: Song): String? {
        if (song.uri.startsWith("yt://")) {
            return song.uri.removePrefix("yt://").trim().takeIf { it.length == 11 }
        }
        if (song.id.startsWith("yt_v_")) {
            return song.id.removePrefix("yt_v_").trim().takeIf { it.length == 11 }
        }
        if (song.id.startsWith("yt_")) {
            return song.id.removePrefix("yt_").trim().takeIf { it.length == 11 }
        }
        return null
    }

    private fun querySimpMusicByVideoId(videoId: String): List<LyricLine> {
        return runCatching {
            val url = URL("https://api-lyrics.simpmusic.org/v1/$videoId")
            val conn = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 4500
                readTimeout = 4500
                setRequestProperty("User-Agent", "SimpMusicLyrics/1.0")
                setRequestProperty("Accept", "application/json")
            }
            if (conn.responseCode != 200) return emptyList()
            val body = conn.inputStream.bufferedReader().use { it.readText() }
            val json = JSONObject(body)
            if (!json.optBoolean("success", false)) return emptyList()
            val arr = json.optJSONArray("data") ?: return emptyList()
            var bestPlain: List<LyricLine> = emptyList()
            for (i in 0 until arr.length()) {
                val item = arr.getJSONObject(i)
                val rich = item.optString("richSyncLyrics", "").takeIf { it != "null" && it.isNotBlank() }
                if (!rich.isNullOrBlank()) {
                    val parsed = parseRawToLines(rich)
                    if (quality(parsed) == 3) return parsed
                }
                val synced = item.optString("syncedLyrics", "").takeIf { it != "null" && it.isNotBlank() }
                if (!synced.isNullOrBlank()) {
                    val parsed = parseRawToLines(synced)
                    if (parsed.isNotEmpty()) return parsed
                }
                val plain = item.optString("plainLyrics", "").takeIf { it != "null" && it.isNotBlank() }
                if (!plain.isNullOrBlank() && bestPlain.isEmpty()) {
                    bestPlain = parseRawToLines(plain)
                }
            }
            bestPlain
        }.getOrDefault(emptyList())
    }

    private fun queryLrclibGet(title: String, artist: String, album: String, durationSec: Int): List<LyricLine> {
        if (title.isBlank() || artist.isBlank()) return emptyList()
        return runCatching {
            val encTitle = URLEncoder.encode(title, "UTF-8")
            val encArtist = URLEncoder.encode(artist, "UTF-8")
            val encAlbum = URLEncoder.encode(album, "UTF-8")
            val durParam = if (durationSec > 0) "&duration=$durationSec" else ""
            val url = URL("https://lrclib.net/api/get?track_name=$encTitle&artist_name=$encArtist&album_name=$encAlbum$durParam")
            val conn = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 5000
                readTimeout = 5000
                setRequestProperty("User-Agent", "AkeHook/2.2")
            }
            if (conn.responseCode != 200) return emptyList()
            val body = conn.inputStream.bufferedReader().use { it.readText() }
            val json = JSONObject(body)
            val synced = json.optString("syncedLyrics", "").takeIf { it != "null" && it.isNotBlank() }
            val plain = json.optString("plainLyrics", "").takeIf { it != "null" && it.isNotBlank() }
            when {
                !synced.isNullOrBlank() -> parseRawToLines(synced)
                !plain.isNullOrBlank() -> parseRawToLines(plain)
                else -> emptyList()
            }
        }.getOrDefault(emptyList())
    }

    private fun queryLrclibSearch(title: String, artist: String, durationSec: Int): List<LyricLine> {
        if (title.isBlank()) return emptyList()
        return runCatching {
            val q = if (artist.isNotBlank()) "$artist $title" else title
            val encQ = URLEncoder.encode(q, "UTF-8")
            val url = URL("https://lrclib.net/api/search?q=$encQ")
            val conn = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 5500
                readTimeout = 5500
                setRequestProperty("User-Agent", "AkeHook/2.2")
            }
            if (conn.responseCode != 200) return emptyList()
            val body = conn.inputStream.bufferedReader().use { it.readText() }
            val arr = JSONArray(body)
            if (arr.length() == 0) return emptyList()

            var bestSynced: String? = null
            var bestPlain: String? = null
            var bestScore = Int.MAX_VALUE

            for (i in 0 until arr.length()) {
                val item = arr.getJSONObject(i)
                val synced = item.optString("syncedLyrics", "").takeIf { it != "null" && it.isNotBlank() }
                val plain = item.optString("plainLyrics", "").takeIf { it != "null" && it.isNotBlank() }
                val itemDur = item.optDouble("duration", 0.0).toInt()
                val diff = if (durationSec > 0 && itemDur > 0) abs(itemDur - durationSec) else 10
                if (!SameSong.same(item.optString("trackName"), item.optString("artistName"), itemDur, title, artist, durationSec)) continue

                if (!synced.isNullOrBlank() && diff < bestScore) {
                    bestScore = diff
                    bestSynced = synced
                }
                if (bestPlain == null && !plain.isNullOrBlank()) {
                    bestPlain = plain
                }
            }

            when {
                !bestSynced.isNullOrBlank() -> parseRawToLines(bestSynced)
                !bestPlain.isNullOrBlank() -> parseRawToLines(bestPlain)
                else -> emptyList()
            }
        }.getOrDefault(emptyList())
    }

    private fun queryBetterLyrics(title: String, artist: String, album: String, durationSec: Int): List<LyricLine> {
        if (title.isBlank() || artist.isBlank()) return emptyList()
        for (endpoint in listOf("/getLyrics", "/qq/getLyrics")) {
            val res = runCatching {
                val sb = StringBuilder("https://api.betterlyrics.org$endpoint?s=${URLEncoder.encode(title, "UTF-8")}&a=${URLEncoder.encode(artist, "UTF-8")}")
                if (durationSec > 0) sb.append("&d=$durationSec")
                if (album.isNotBlank() && !album.equals("YouTube Music", ignoreCase = true)) {
                    sb.append("&al=${URLEncoder.encode(album, "UTF-8")}")
                }
                val conn = (URL(sb.toString()).openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    connectTimeout = 5000
                    readTimeout = 5000
                    setRequestProperty("User-Agent", "Mozilla/5.0")
                    setRequestProperty("Accept", "application/json")
                }
                if (conn.responseCode != 200) return@runCatching emptyList<LyricLine>()
                val body = conn.inputStream.bufferedReader().use { it.readText() }
                val json = JSONObject(body)
                val ttml = json.optString("ttml", "").takeIf { it != "null" && it.isNotBlank() }
                val lrc = json.optString("lrc", "").takeIf { it != "null" && it.isNotBlank() }
                    ?: json.optString("lyrics", "").takeIf { it != "null" && it.isNotBlank() }
                when {
                    !ttml.isNullOrBlank() -> {
                        if (ttml.trimStart().startsWith("<")) parseTtmlToLines(ttml) else parseRawToLines(ttml)
                    }
                    !lrc.isNullOrBlank() -> {
                        if (lrc.trimStart().startsWith("<")) parseTtmlToLines(lrc) else parseRawToLines(lrc)
                    }
                    else -> emptyList()
                }
            }.getOrDefault(emptyList())
            if (res.isNotEmpty()) return res
        }
        return emptyList()
    }

    private fun queryLyricsPlus(title: String, artist: String, album: String, durationSec: Int): List<LyricLine> {
        if (title.isBlank() || artist.isBlank()) return emptyList()
        for (base in lyricsPlusServers) {
            val res = runCatching {
                val sb = StringBuilder("$base/v2/lyrics/get?title=${URLEncoder.encode(title, "UTF-8")}&artist=${URLEncoder.encode(artist, "UTF-8")}")
                if (durationSec > 0) sb.append("&duration=$durationSec")
                if (album.isNotBlank() && !album.equals("YouTube Music", ignoreCase = true)) {
                    sb.append("&album=${URLEncoder.encode(album, "UTF-8")}")
                }
                sb.append("&source=apple,lyricsplus,musixmatch,spotify,musixmatch-word")
                val conn = (URL(sb.toString()).openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    connectTimeout = 4500
                    readTimeout = 4500
                    setRequestProperty("User-Agent", "Mozilla/5.0")
                    setRequestProperty("Accept", "application/json")
                }
                if (conn.responseCode != 200) return@runCatching emptyList<LyricLine>()
                val body = conn.inputStream.bufferedReader().use { it.readText() }
                val json = JSONObject(body)
                val lyricsArr = json.optJSONArray("lyrics") ?: return@runCatching emptyList<LyricLine>()
                LyricSites.lyricsPlus(lyricsArr)
            }.getOrDefault(emptyList())
            if (res.isNotEmpty()) return res
        }
        return emptyList()
    }

    private fun queryPaxSenix(title: String, artist: String, album: String, durationSec: Int): List<LyricLine> {
        if (title.isBlank() || artist.isBlank()) return emptyList()
        val encT = URLEncoder.encode(title, "UTF-8")
        val encA = URLEncoder.encode(artist, "UTF-8")
        val durParam = if (durationSec > 0) "&d=$durationSec" else ""
        val urls = listOf(
            "https://lyrics.paxsenix.org/apple-music/lyrics?t=$encT&a=$encA$durParam",
            "https://lyrics.paxsenix.org/musixmatch/lyrics?t=$encT&a=$encA$durParam",
            "https://lyrics.paxsenix.org/musixmatch/lyrics-search?t=$encT&a=$encA$durParam"
        )
        for (u in urls) {
            val res = runCatching {
                val conn = (URL(u).openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    connectTimeout = 4500
                    readTimeout = 4500
                    setRequestProperty("User-Agent", "AkeHook/2.2")
                    setRequestProperty("Accept", "application/json")
                }
                if (conn.responseCode != 200) return@runCatching emptyList<LyricLine>()
                val body = conn.inputStream.bufferedReader().use { it.readText() }.trim()
                if (body.startsWith("{")) {
                    val json = JSONObject(body)
                    val lrc = json.optString("lrc", "").takeIf { it != "null" && it.isNotBlank() }
                        ?: json.optString("syncedLyrics", "").takeIf { it != "null" && it.isNotBlank() }
                        ?: json.optString("lyrics", "").takeIf { it != "null" && it.isNotBlank() }
                        ?: json.optString("plain", "").takeIf { it != "null" && it.isNotBlank() }
                    if (!lrc.isNullOrBlank()) return@runCatching parseRawToLines(lrc)
                }
                emptyList<LyricLine>()
            }.getOrDefault(emptyList())
            if (res.isNotEmpty()) return res
        }
        return emptyList()
    }

    private fun queryKuGou(title: String, artist: String, durationSec: Int): List<LyricLine> {
        if (title.isBlank()) return emptyList()
        return runCatching {
            val keyword = if (artist.isNotBlank()) "$artist - $title" else title
            // This site takes a plus for a plus.
            val encKeyword = URLEncoder.encode(keyword, "UTF-8").replace("+", "%20")
            val searchUrl = URL("https://mobileservice.kugou.com/api/v3/search/song?version=9108&plat=0&pagesize=8&showtype=0&keyword=$encKeyword")
            val searchConn = (searchUrl.openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 5000
                readTimeout = 5000
                setRequestProperty("User-Agent", "Mozilla/5.0")
            }
            if (searchConn.responseCode != 200) return emptyList()
            val searchJson = JSONObject(searchConn.inputStream.bufferedReader().use { it.readText() })
            val infoArr = searchJson.optJSONObject("data")?.optJSONArray("info") ?: return emptyList()
            if (infoArr.length() == 0) return emptyList()

            var bestHash = ""
            var bestDurMs = if (durationSec > 0) durationSec * 1000L else 180000L
            for (i in 0 until infoArr.length()) {
                val item = infoArr.getJSONObject(i)
                val hash = item.optString("hash", "")
                val itemDurSec = item.optInt("duration", 0)
                if (!SameSong.same(item.optString("songname"), item.optString("singername"), itemDurSec, title, artist, durationSec)) continue
                if (hash.isNotBlank()) {
                    if (bestHash.isEmpty()) {
                        bestHash = hash
                        if (itemDurSec > 0) bestDurMs = itemDurSec * 1000L
                    }
                    if (durationSec > 0 && itemDurSec > 0 && abs(itemDurSec - durationSec) <= 8) {
                        bestHash = hash
                        bestDurMs = itemDurSec * 1000L
                        break
                    }
                }
            }
            if (bestHash.isBlank()) return emptyList()

            val candidatesUrl = URL("https://lyrics.kugou.com/search?ver=1&man=yes&client=pc&keyword=$encKeyword&duration=$bestDurMs&hash=$bestHash")
            val candConn = (candidatesUrl.openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 5000
                readTimeout = 5000
                setRequestProperty("User-Agent", "Mozilla/5.0")
            }
            if (candConn.responseCode != 200) return emptyList()
            val candJson = JSONObject(candConn.inputStream.bufferedReader().use { it.readText() })
            val candidates = candJson.optJSONArray("candidates") ?: return emptyList()
            if (candidates.length() == 0) return emptyList()

            val firstCand = candidates.getJSONObject(0)
            val candId = firstCand.optString("id", "")
            val accessKey = firstCand.optString("accesskey", "")
            if (candId.isBlank() || accessKey.isBlank()) return emptyList()

            val dlUrl = URL("https://lyrics.kugou.com/download?ver=1&client=pc&id=$candId&accesskey=$accessKey&fmt=lrc&charset=utf8")
            val dlConn = (dlUrl.openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 5000
                readTimeout = 5000
                setRequestProperty("User-Agent", "Mozilla/5.0")
            }
            if (dlConn.responseCode != 200) return emptyList()
            val dlJson = JSONObject(dlConn.inputStream.bufferedReader().use { it.readText() })
            val b64 = dlJson.optString("content", "")
            if (b64.isBlank()) return emptyList()
            val decoded = String(Base64.decode(b64, Base64.DEFAULT), Charsets.UTF_8)
            parseRawToLines(decoded)
        }.getOrDefault(emptyList())
    }

    private fun queryLrcRed(title: String, artist: String): List<LyricLine> {
        if (title.isBlank() || artist.isBlank()) return emptyList()
        return runCatching {
            val q = URLEncoder.encode("$title $artist", "UTF-8")
            val searchConn = (URL("https://lrc.red/search.json?q=$q").openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 4500
                readTimeout = 4500
                setRequestProperty("User-Agent", "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 Chrome/120.0.0.0 Safari/537.36")
                setRequestProperty("Referer", "https://lrc.red/")
            }
            if (searchConn.responseCode != 200) return emptyList()
            val searchBody = searchConn.inputStream.bufferedReader().use { it.readText() }.trim()
            val items = if (searchBody.startsWith("[")) {
                JSONArray(searchBody)
            } else {
                val obj = JSONObject(searchBody)
                obj.optJSONArray("results") ?: obj.optJSONArray("data") ?: obj.optJSONArray("tracks") ?: return emptyList()
            }
            if (items.length() == 0) return emptyList()
            val first = items.optJSONObject(0) ?: return emptyList()
            val isrc = first.optString("isrc", "").ifBlank { first.optString("id", "") }
            if (isrc.isBlank()) return emptyList()

            val ttmlConn = (URL("https://lrc.red/s/$isrc.ttml").openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 4500
                readTimeout = 4500
                setRequestProperty("User-Agent", "Mozilla/5.0")
                setRequestProperty("Referer", "https://lrc.red/")
            }
            if (ttmlConn.responseCode != 200) return emptyList()
            val ttml = ttmlConn.inputStream.bufferedReader().use { it.readText() }
            if (ttml.contains("<p")) parseTtmlToLines(ttml) else parseRawToLines(ttml)
        }.getOrDefault(emptyList())
    }

    private fun queryMegalobiz(title: String, artist: String): List<LyricLine> {
        if (title.isBlank()) return emptyList()
        return runCatching {
            val q = URLEncoder.encode(if (artist.isNotBlank()) "$artist $title" else title, "UTF-8")
            val searchConn = (URL("https://www.megalobiz.com/search/all?qry=$q").openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 5000
                readTimeout = 5000
                setRequestProperty("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 Chrome/124.0.0.0 Safari/537.36")
            }
            if (searchConn.responseCode != 200) return emptyList()
            val html = searchConn.inputStream.bufferedReader().use { it.readText() }
            val linkRegex = Regex("""href="(/lrc/maker/[^"]+)"""")
            val match = linkRegex.find(html) ?: return emptyList()
            val pagePath = match.groupValues[1]

            val pageConn = (URL("https://www.megalobiz.com$pagePath").openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 5000
                readTimeout = 5000
                setRequestProperty("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 Chrome/124.0.0.0 Safari/537.36")
            }
            if (pageConn.responseCode != 200) return emptyList()
            val pageHtml = pageConn.inputStream.bufferedReader().use { it.readText() }
            val spanRegex = Regex("""<span id="lrc_\d+_lyrics"[^>]*>(.*?)</span>""", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE))
            val spanMatch = spanRegex.find(pageHtml) ?: return emptyList()
            val rawLrc = decodeHtmlEntities(spanMatch.groupValues[1].replace(Regex("<br\\s*/?>", RegexOption.IGNORE_CASE), "\n").replace(Regex("<[^>]+>"), ""))
            parseRawToLines(rawLrc)
        }.getOrDefault(emptyList())
    }

    private fun queryLyricsOvh(title: String, artist: String): List<LyricLine> {
        if (title.isBlank() || artist.isBlank()) return emptyList()
        return runCatching {
            val encArtist = URLEncoder.encode(artist, "UTF-8").replace("+", "%20")
            val encTitle = URLEncoder.encode(title, "UTF-8").replace("+", "%20")
            val url = URL("https://api.lyrics.ovh/v1/$encArtist/$encTitle")
            val conn = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 4500
                readTimeout = 4500
                setRequestProperty("User-Agent", "AkeHook/2.2")
            }
            if (conn.responseCode != 200) return emptyList()
            val json = JSONObject(conn.inputStream.bufferedReader().use { it.readText() })
            val lyrics = json.optString("lyrics", "").trim()
            if (lyrics.isNotBlank()) parseRawToLines(lyrics) else emptyList()
        }.getOrDefault(emptyList())
    }

    private fun queryGenius(title: String, artist: String): List<LyricLine> {
        if (title.isBlank()) return emptyList()
        return runCatching {
            val q = URLEncoder.encode(if (artist.isNotBlank()) "$artist $title" else title, "UTF-8")
            val searchConn = (URL("https://genius.com/api/search/multi?q=$q").openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 5000
                readTimeout = 5000
                setRequestProperty("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 Chrome/124.0.0.0 Safari/537.36")
                setRequestProperty("Accept", "application/json")
            }
            if (searchConn.responseCode != 200) return emptyList()
            val searchJson = JSONObject(searchConn.inputStream.bufferedReader().use { it.readText() })
            val sections = searchJson.optJSONObject("response")?.optJSONArray("sections") ?: return emptyList()
            var songPath: String? = null
            for (s in 0 until sections.length()) {
                val sec = sections.getJSONObject(s)
                val type = sec.optString("type", "")
                if (type == "song" || type == "top_hit") {
                    val hits = sec.optJSONArray("hits") ?: continue
                    for (h in 0 until hits.length()) {
                        val hit = hits.getJSONObject(h)
                        if (hit.optString("type") == "song") {
                            val res = hit.optJSONObject("result") ?: continue
                            val path = res.optString("path", "")
                            if (path.isNotBlank() && !path.endsWith("-annotated")) {
                                songPath = path
                                break
                            }
                        }
                    }
                }
                if (songPath != null) break
            }
            val finalPath = songPath ?: return emptyList()
            val pageConn = (URL("https://genius.com$finalPath").openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 5000
                readTimeout = 5000
                setRequestProperty("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 Chrome/124.0.0.0 Safari/537.36")
            }
            if (pageConn.responseCode != 200) return emptyList()
            val html = pageConn.inputStream.bufferedReader().use { it.readText() }
            val containerRegex = Regex("""<div[^>]*data-lyrics-container="true"[^>]*>(.*?)</div>""", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE))
            val matches = containerRegex.findAll(html).toList()
            if (matches.isEmpty()) return emptyList()
            val rawBuilder = StringBuilder()
            for (m in matches) {
                val block = m.groupValues[1]
                    .replace(Regex("""<div[^>]*data-exclude-from-selection="true"[^>]*>.*?</div>""", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE)), "")
                    .replace(Regex("""<br\s*/?>""", RegexOption.IGNORE_CASE), "\n")
                    .replace(Regex("""<[^>]+>"""), "")
                rawBuilder.append(decodeHtmlEntities(block)).append("\n")
            }
            val plainText = rawBuilder.toString().lines()
                .map { it.trim() }
                .filter { it.isNotBlank() && !it.startsWith("[") }
                .joinToString("\n")
            parseRawToLines(plainText)
        }.getOrDefault(emptyList())
    }

    private fun decodeHtmlEntities(input: String): String {
        return input
            .replace("&amp;", "&")
            .replace("&quot;", "\"")
            .replace("&#x27;", "'")
            .replace("&#39;", "'")
            .replace("&apos;", "'")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&nbsp;", " ")
    }

    private fun parseTtmlTimeMs(raw: String): Long? {
        val s = raw.trim()
        if (s.isEmpty()) return null
        if (s.endsWith("ms")) {
            return s.removeSuffix("ms").toDoubleOrNull()?.toLong()
        }
        if (s.endsWith("s")) {
            val sec = s.removeSuffix("s").toDoubleOrNull() ?: return null
            return (sec * 1000.0).toLong()
        }
        val parts = s.split(":")
        return when (parts.size) {
            3 -> {
                val h = parts[0].toLongOrNull() ?: return null
                val m = parts[1].toLongOrNull() ?: return null
                val sec = parts[2].toDoubleOrNull() ?: return null
                ((h * 3600 + m * 60) * 1000L) + (sec * 1000.0).toLong()
            }
            2 -> {
                val m = parts[0].toLongOrNull() ?: return null
                val sec = parts[1].toDoubleOrNull() ?: return null
                (m * 60 * 1000L) + (sec * 1000.0).toLong()
            }
            else -> {
                val sec = s.toDoubleOrNull() ?: return null
                (sec * 1000.0).toLong()
            }
        }
    }

    fun parseTtmlToLines(ttml: String): List<LyricLine> {
        val pRegex = Regex("""<p\b([^>]*)>(.*?)</p>""", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE))
        val beginRegex = Regex("""\bbegin\s*=\s*["']([^"']+)["']""", RegexOption.IGNORE_CASE)
        val endRegex = Regex("""\bend\s*=\s*["']([^"']+)["']""", RegexOption.IGNORE_CASE)
        val agentRegex = Regex("""\bttm:agent\s*=\s*["']([^"']+)["']""", RegexOption.IGNORE_CASE)
        // A group sings from the middle of the stage, not from the other side.
        val groups = Regex("""<ttm:agent\b[^>]*>""").findAll(ttml).map { it.value }.filter { "group" in it }.mapNotNull { Regex("""xml:id\s*=\s*["']([^"']+)["']""").find(it)?.groupValues?.get(1) }.toSet()
        var leader: String? = null
        val out = mutableListOf<LyricLine>()

        fun line(at: Long, written: String): LyricLine? {
            val tags = Regex("""<span\b([^>]*)>([^<]*)</span>|<[^>]+>|([^<]+)""", RegexOption.DOT_MATCHES_ALL)
            val text = StringBuilder()
            val spans = mutableListOf<com.lormusic.app.model.LyricSpan>()
            tags.findAll(written).forEach { part ->
                val timed = part.groups[1] != null
                val fragment = decodeHtmlEntities(part.groupValues[if (timed) 2 else 3])
                val start = text.length
                text.append(fragment)
                val cue = beginRegex.find(part.groupValues[1])?.groupValues?.get(1)?.let(::parseTtmlTimeMs)
                if (cue != null && text.length > start) {
                    val endTime = endRegex.find(part.groupValues[1])?.groupValues?.get(1)?.let(::parseTtmlTimeMs)
                    spans.add(com.lormusic.app.model.LyricSpan(start, text.length, cue, endTime))
                }
            }
            return if (text.isBlank()) null else LyricLine(timeStampMs = at, content = text.toString(), timedSpans = spans)
        }

        for (match in pRegex.findAll(ttml)) {
            val attrs = match.groupValues[1]
            val beginStr = beginRegex.find(attrs)?.groupValues?.get(1) ?: continue
            val timeMs = parseTtmlTimeMs(beginStr) ?: continue
            val who = agentRegex.find(attrs)?.groupValues?.get(1)?.takeIf { it !in groups }
            if (leader == null) leader = who
            val (main, choir) = withoutChoir(match.groupValues[2])
            val behind = choir?.let { line(timeMs, it) }?.let { l ->
                val bare = l.content.trim(); val cut = l.content.indexOf(bare)
                l.copy(timeStampMs = l.timedSpans.firstOrNull()?.timeMs ?: timeMs, content = bare,
                    timedSpans = l.timedSpans.map { it.copy(start = (it.start - cut).coerceIn(0, bare.length), end = (it.end - cut).coerceIn(0, bare.length)) }.filter { it.start < it.end })
            }
            val sung = line(timeMs, main)
            // Sometimes only the choir sings.
            (sung?.copy(behind = behind) ?: behind)?.let { out.add(it.copy(second = who != null && who != leader)) }
        }
        return out.sortedBy { it.timeStampMs }
    }

    /** Takes a translation out of a line of TTML, and what is sung in the background: it is a span with others inside. */
    private fun withoutChoir(inner: String): Pair<String, String?> {
        val role = Regex("""<span\b[^>]*ttm:role\s*=\s*["']x-(translation|roman|bg)["'][^>]*>""", RegexOption.IGNORE_CASE)
        val edge = Regex("""<(/?)span\b[^>]*>""", RegexOption.IGNORE_CASE)
        var rest = inner; var choir: String? = null
        while (true) {
            val open = role.find(rest) ?: break
            var depth = 1; var close: MatchResult? = null
            for (m in edge.findAll(rest, open.range.last + 1)) { if (m.value.endsWith("/>")) continue; depth += if (m.groupValues[1].isEmpty()) 1 else -1; if (depth == 0) { close = m; break } }
            val end = close?.range ?: (rest.length until rest.length)
            if (open.groupValues[1].equals("bg", true)) choir = (choir?.plus(" ") ?: "") + withoutChoir(rest.substring(open.range.last + 1, end.first)).first
            rest = rest.substring(0, open.range.first) + rest.substring(minOf(end.last + 1, rest.length))
        }
        return rest to choir
    }

    fun parseRawToLines(raw: String): List<LyricLine> = LyricFormats.lines(raw)

    /** Whatever [raw] is: TTML, or LRC and its relatives. */
    fun parse(raw: String): List<LyricLine> = if (raw.trimStart('\uFEFF', ' ', '\n', '\r', '\t').startsWith("<")) parseTtmlToLines(raw) else parseRawToLines(raw)

    suspend fun translateLyricLines(lines: List<LyricLine>, targetLang: String): List<LyricLine> = withContext(Dispatchers.IO) {
        if (lines.isEmpty()) return@withContext lines
        try {
            val baseLines = lines.filter { !it.isTranslation }
            val result = mutableListOf<LyricLine>()
            val chunkSize = 25
            for (chunk in baseLines.chunked(chunkSize)) {
                val combined = chunk.joinToString("\n") { it.content }
                val encoded = URLEncoder.encode(combined, "UTF-8")
                val url = URL("https://translate.googleapis.com/translate_a/single?client=gtx&sl=auto&tl=$targetLang&dt=t&q=$encoded")
                val conn = (url.openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    connectTimeout = 7000
                    readTimeout = 7000
                    setRequestProperty("User-Agent", "Mozilla/5.0")
                }
                val translatedLines = if (conn.responseCode in 200..299) {
                    val resp = conn.inputStream.bufferedReader().use { it.readText() }
                    val jsonArray = JSONArray(resp)
                    val sentences = jsonArray.optJSONArray(0)
                    val sb = StringBuilder()
                    if (sentences != null) {
                        for (i in 0 until sentences.length()) {
                            val item = sentences.optJSONArray(i)
                            if (item != null) sb.append(item.optString(0))
                        }
                    }
                    sb.toString().split("\n")
                } else {
                    emptyList()
                }
                for (i in chunk.indices) {
                    val orig = chunk[i]
                    result.add(orig)
                    val tr = translatedLines.getOrNull(i)?.trim()
                    if (!tr.isNullOrBlank() && !tr.equals(orig.content.trim(), ignoreCase = true)) {
                        result.add(
                            LyricLine(
                                timeStampMs = orig.timeStampMs,
                                content = tr,
                                isTranslation = true
                            )
                        )
                    }
                }
            }
            result
        } catch (_: Exception) {
            lines
        }
    }
}
