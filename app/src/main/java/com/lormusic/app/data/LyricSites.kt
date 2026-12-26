package com.lormusic.app.data

import com.lormusic.app.model.LyricLine
import com.lormusic.app.model.LyricSpan
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/** Sites with lyrics whose answers need more than a text to be taken out. */
internal object LyricSites {
    private const val BROWSER = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 Chrome/124.0.0.0 Safari/537.36"
    private fun coded(s: String) = URLEncoder.encode(s, "UTF-8")

    /** @return null for everything but an answer with an object in it. */
    private fun load(url: String, body: String? = null, type: String = "application/json", vararg headers: Pair<String, String>): JSONObject? = runCatching {
        val connection = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 5000; readTimeout = 5000; setRequestProperty("User-Agent", BROWSER); headers.forEach { (k, v) -> setRequestProperty(k, v) }
            if (body != null) { requestMethod = "POST"; doOutput = true; setRequestProperty("Content-Type", type) }
        }
        try {
            if (body != null) connection.outputStream.use { it.write(body.toByteArray()) }
            if (connection.responseCode != 200) null else JSONObject(connection.inputStream.bufferedReader().use { it.readText() })
        } finally { connection.disconnect() }
    }.getOrNull()

    private fun JSONArray?.objects(): List<JSONObject> = this?.let { all -> List(all.length()) { all.optJSONObject(it) }.filterNotNull() }.orEmpty()

    // ---- NetEase: many of its songs have the time of every word.

    fun netEase(title: String, artist: String, seconds: Int): List<LyricLine> {
        if (title.isBlank()) return emptyList()
        val site = "Referer" to "https://music.163.com"
        val songs = load("https://music.163.com/api/search/get", "s=${coded("$title $artist".trim())}&type=1&offset=0&limit=10", "application/x-www-form-urlencoded", site)?.optJSONObject("result")?.optJSONArray("songs").objects()
        val song = songs.filter { s -> SameSong.same(s.optString("name"), s.optJSONArray("artists").objects().joinToString(" ") { it.optString("name") }, (s.optLong("duration") / 1000).toInt(), title, artist, seconds) }
            .minByOrNull { if (seconds > 0) kotlin.math.abs(it.optLong("duration") / 1000 - seconds) else 0 } ?: return emptyList()
        val all = load("https://music.163.com/api/song/lyric/v1?id=${song.optLong("id")}&cp=false&lv=0&kv=0&tv=0&rv=0&yv=0&ytv=0&yrv=0", null, "", site) ?: return emptyList()
        fun text(name: String) = all.optJSONObject(name)?.optString("lyric").orEmpty()
        return LyricFormats.lines(text("yrc")).takeIf { LyricsRepository.quality(it) == 3 } ?: LyricFormats.lines(text("lrc"))
    }

    // ---- QQ Music

    fun qqMusic(title: String, artist: String, seconds: Int): List<LyricLine> {
        if (title.isBlank()) return emptyList()
        val site = "Referer" to "https://y.qq.com/"
        // The large search wants an account. The one which helps while typing does not, but it does not tell how long a song is.
        val songs = load("https://c.y.qq.com/splcloud/fcgi-bin/smartbox_new.fcg?format=json&key=${coded("$title $artist".trim())}", null, "", site)?.optJSONObject("data")?.optJSONObject("song")?.optJSONArray("itemlist").objects()
        val song = songs.firstOrNull { SameSong.title(it.optString("name"), title) && (artist.isBlank() || SameSong.artist(it.optString("singer"), artist)) } ?: return emptyList()
        val raw = load("https://c.y.qq.com/lyric/fcgi-bin/fcg_query_lyric_new.fcg?songmid=${coded(song.optString("mid"))}&format=json&nobase64=1&g_tk=5381", null, "", site)?.optString("lyric").orEmpty()
        // Another recording of it would be longer.
        return LyricFormats.lines(entities(raw)).takeIf { seconds == 0 || it.isEmpty() || it.last().timeStampMs / 1000 <= seconds + 2 }.orEmpty()
    }

    private fun entities(s: String) = Regex("&#(\\d+);").replace(s) { it.groupValues[1].toInt().toChar().toString() }.replace("&apos;", "'").replace("&quot;", "\"").replace("&lt;", "<").replace("&gt;", ">").replace("&nbsp;", " ").replace("&amp;", "&")

    // ---- YouTube Music: the lyrics which its own app shows.

    fun youTubeMusic(video: String): List<LyricLine> {
        fun ask(where: String, name: String, version: String, more: JSONObject.() -> Unit) = load("https://music.youtube.com/youtubei/v1/$where?prettyPrint=false",
            JSONObject().put("context", JSONObject().put("client", JSONObject().put("clientName", name).put("clientVersion", version).put("hl", "en").put("gl", "US"))).apply(more).toString(), headers = arrayOf("Origin" to "https://music.youtube.com"))
        val page = ask("next", "WEB_REMIX", "1.20241127.01.00") { put("videoId", video); put("isAudioOnly", true) } ?: return emptyList()
        val place = Regex("\"browseId\"\\s*:\\s*\"(MPLYt[^\"]+)\"").find(page.toString())?.groupValues?.get(1) ?: return emptyList()
        return timed(ask("browse", "ANDROID_MUSIC", "7.21.50") { put("browseId", place) }).ifEmpty {
            val shelf = find(ask("browse", "WEB_REMIX", "1.20241127.01.00") { put("browseId", place) }, "musicDescriptionShelfRenderer") as? JSONObject
            LyricFormats.lines(shelf?.optJSONObject("description")?.optJSONArray("runs").objects().joinToString("") { it.optString("text") })
        }
    }

    internal fun timed(answer: JSONObject?): List<LyricLine> = (find(answer, "timedLyricsData") as? JSONArray).objects().mapNotNull { line ->
        val at = line.optJSONObject("cueRange")?.optString("startTimeMilliseconds")?.toLongOrNull() ?: return@mapNotNull null
        val text = line.optString("lyricLine").trim(); if (text.isEmpty()) null else LyricLine(at, text, isInstrumental = text == "♪")
    }

    /** What is called [name], wherever in [all] it stands. */
    private fun find(all: Any?, name: String): Any? = when (all) {
        is JSONObject -> all.opt(name) ?: all.keys().asSequence().firstNotNullOfOrNull { find(all.opt(it), name) }
        is JSONArray -> (0 until all.length()).firstNotNullOfOrNull { find(all.opt(it), name) }
        else -> null
    }

    // ---- LyricsPlus gives every syllable its time.

    /** The lines of LyricsPlus: they tell who sings, and which syllables are the choir's. */
    fun lyricsPlus(lines: JSONArray): List<LyricLine> {
        var leader: String? = null
        return lines.objects().mapNotNull { line ->
            val time = line.optLong("time", -1L); val text = line.optString("text", "").trim()
            if (time < 0L || text.isBlank()) return@mapNotNull null
            val who = line.optJSONObject("element")?.optString("singer")?.takeIf { it.isNotBlank() && it != "v1000" }
            if (leader == null) leader = who
            val (behind, front) = line.optJSONArray("syllabus").objects().partition { it.optBoolean("isBackground") }
            fun sung(pieces: List<JSONObject>): LyricLine? = pieces.joinToString("") { it.optString("text") }.trim().takeIf { it.isNotEmpty() }?.let { said ->
                LyricLine(pieces.first().optLong("time", time), said, timedSpans = syllables(said, JSONArray(pieces)))
            }
            val choir = if (behind.isEmpty()) null else sung(behind)
            val main = if (choir == null || front.isEmpty()) LyricLine(time, text, timedSpans = syllables(text, line.optJSONArray("syllabus"))) else sung(front)?.copy(timeStampMs = time)
            main?.copy(second = who != null && who != leader, behind = choir.takeIf { front.isNotEmpty() })
        }.sortedBy { it.timeStampMs }
    }

    fun syllables(text: String, all: JSONArray?): List<LyricSpan> {
        val spans = ArrayList<LyricSpan>(); var from = 0
        for (piece in all.objects()) {
            val said = piece.optString("text").trim(); val time = piece.optLong("time", -1)
            if (said.isEmpty() || time < 0) continue
            // Another voice in the background is not a part of the line.
            val at = text.indexOf(said, from); if (at < 0) continue
            spans += LyricSpan(at, at + said.length, time, piece.optLong("duration").takeIf { it > 0 }?.let { time + it }); from = at + said.length
        }
        return if (spans.size > 1 || !text.contains(' ')) spans else emptyList()
    }
}
