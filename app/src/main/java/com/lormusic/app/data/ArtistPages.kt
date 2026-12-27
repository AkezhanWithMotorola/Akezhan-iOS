package com.lormusic.app.data

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.URLEncoder
import java.util.Locale

/** A picture of Apple in the size which is asked for. @property ratio width to height. */
internal class ApplePicture(private val template: String, val ratio: Float) {
    fun url(width: Int, height: Int = (width / ratio).toInt(), crop: String = "bb", format: String = "jpg") = template.replace("{w}", "$width").replace("{h}", "$height").replace("{c}", crop).replace("{f}", format)
    fun write() = JSONObject().put("t", template).put("r", ratio.toDouble())
    companion object {
        fun of(item: JSONObject?): ApplePicture? {
            val d = item?.optJSONObject("dictionary") ?: item ?: return null
            val url = d.optString("url").takeIf { it.startsWith("https://") && "mzstatic.com/" in it && "{w}" in it } ?: return null
            return ApplePicture(url, d.optDouble("width", 1.0).toFloat() / d.optDouble("height", 1.0).toFloat().coerceAtLeast(1f))
        }
        fun read(o: JSONObject?) = o?.optString("t")?.ifBlank { null }?.let { ApplePicture(it, o.optDouble("r", 1.0).toFloat()) }
    }
}

/** The newest record. @property date in the words of the country. */
internal class AppleRelease(val title: String, val date: String, val songs: String, val explicit: Boolean, val picture: ApplePicture?, val page: String)
internal class AppleConcert(val city: String, val where: String, val day: String, val page: String)
internal class AppleTop(val title: String, val album: String, val year: String, val explicit: Boolean)
internal class AppleFriend(val id: String, val name: String, val picture: ApplePicture?)

/** Everything which Apple Music shows about an artist. */
internal class ArtistPage(
    val id: String, val name: String, val logo: ApplePicture?, val picture: ApplePicture?, val film: String?, val colour: Int?, val about: String, val release: AppleRelease?,
    val tops: List<AppleTop>, val concerts: List<AppleConcert>, val friends: List<AppleFriend>, val page: String,
) {
    /** What this page lacks, from the one of another country. */
    fun with(o: ArtistPage?) = if (o == null) this else ArtistPage(id, name, logo ?: o.logo, picture ?: o.picture, film ?: o.film, colour ?: o.colour, about.ifBlank { o.about }, release ?: o.release, tops.ifEmpty { o.tops }, concerts.ifEmpty { o.concerts }, friends.ifEmpty { o.friends }, page)
}

/**
 * The pages of artists in Apple Music, which anybody may read. The idea of what to take from them, how to tell a real biography from an empty one, and to rest when the shop has had enough,
 * is that of the Apple Music plugin of Navidrome (github.com/navidrome/apple-music-plugin).
 */
internal object ArtistPages {
    private const val FRESH = 7 * 24 * 3600_000L
    private const val NOBODY = 3 * 24 * 3600_000L
    private val one = Mutex()
    @Volatile private var rest = 0L

    /** The page, or null when there is none or nobody answers. */
    suspend fun find(context: Context, artist: String, country: String = Locale.getDefault().country, language: String = Locale.getDefault().language): ArtistPage? = withContext(Dispatchers.IO) {
        val name = artist.split(',', ';').first().trim(); val key = SameSong.plain(name); if (key.isEmpty() || name.startsWith("<")) return@withContext null
        val app = context.applicationContext; val file = File(File(app.filesDir, "artists").apply { mkdirs() }, "${key.hashCode().toUInt().toString(36)}_$language.json")
        fun kept(old: Boolean) = runCatching { file.takeIf { it.exists() }?.let { JSONObject(it.readText()) }?.takeIf { it.getString("key") == key && (old || System.currentTimeMillis() - it.getLong("at") < if (it.has("page")) FRESH else NOBODY) } }.getOrNull()
        fun read(o: JSONObject) = o.optJSONObject("page")?.let(::read)
        kept(false)?.let { return@withContext read(it) }
        one.withLock {
            kept(false)?.let { return@withLock read(it) }
            if (System.currentTimeMillis() < rest) return@withLock kept(true)?.let(::read)
            val ids = app.getSharedPreferences("apple_artists", Context.MODE_PRIVATE)
            val known = ids.getString(key, null)
            val (id, answered) = if (known != null) known to true else search(name).let { (found, heard) -> found?.also { ids.edit().putString(key, it).apply() } to heard }
            if (id == null) { if (answered) keep(file, key, null); return@withLock kept(true)?.let(::read) }
            val home = country.lowercase().takeIf { it.length == 2 && it != "us" }
            val page = coroutineScope {
                val near = home?.let { async { page(id, it, language) } }; val far = async { page(id, "us", null) }
                near?.await()?.with(far.await()) ?: far.await()
            }
            if (page == null) { if (rest < System.currentTimeMillis()) rest = System.currentTimeMillis() + 60_000; return@withLock kept(true)?.let(::read) }
            keep(file, key, page); page
        }
    }

    private fun keep(file: File, key: String, page: ArtistPage?) = runCatching {
        file.writeText(JSONObject().put("key", key).put("at", System.currentTimeMillis()).apply { if (page != null) put("page", write(page)) }.toString())
        file.parentFile?.listFiles()?.sortedByDescending { it.lastModified() }?.drop(300)?.forEach { it.delete() }
    }

    private fun search(name: String): Pair<String?, Boolean> {
        val answer = AppleMusic.load("https://itunes.apple.com/search?term=${URLEncoder.encode(name.take(100), "UTF-8")}&entity=musicArtist&limit=8&country=us") ?: run { rest = System.currentTimeMillis() + 60_000; return null to false }
        return choose(answer, name) to true
    }

    /** Only somebody with this very name; among them the shop puts the best known first. */
    fun choose(answer: String, name: String): String? = runCatching {
        val all = JSONObject(answer).optJSONArray("results") ?: return null
        val wanted = SameSong.plain(name)
        List(all.length()) { all.getJSONObject(it) }.firstOrNull { SameSong.plain(it.optString("artistName")) == wanted }?.optLong("artistId")?.takeIf { it > 0 }?.toString()
    }.getOrNull()

    private fun page(id: String, country: String, language: String?): ArtistPage? {
        val url = "https://music.apple.com/$country/artist/-/$id"
        return AppleMusic.load(if (language == null) url else "$url?l=$language")?.let { inPage(it, id, url) }
    }

    private val data = Regex("""<script[^>]*id="serialized-server-data"[^>]*>(.*?)</script>""", RegexOption.DOT_MATCHES_ALL)

    /** Reads the page; what is missing in it stays empty. */
    fun inPage(html: String, id: String, url: String): ArtistPage? = runCatching {
        val text = data.find(html)?.groupValues?.get(1) ?: return null
        val root = if (text.trimStart().startsWith("[")) JSONArray(text).getJSONObject(0) else JSONObject(text).let { it.optJSONArray("data")?.optJSONObject(0) ?: it }
        val sections = (root.optJSONObject("data") ?: root).getJSONArray("sections").objects()
        fun section(mark: String) = sections.firstOrNull { ".marker.$mark" in it.optString("id") }?.optJSONArray("items")?.objects().orEmpty()
        val head = sections.first { it.optString("itemKind") == "artistDetailHeader" }.getJSONArray("items").getJSONObject(0)
        val both = sections.firstOrNull { it.optString("itemKind") == "artistFeaturedContentAndTracks" }?.optJSONArray("items")?.optJSONObject(0)
        val release = both?.optJSONObject("featuredContent")?.takeIf { it.optJSONObject("contentDescriptor")?.optString("kind") == "album" }?.let { f ->
            val d = f.optJSONObject("detailText") ?: return@let null
            AppleRelease(d.text("title"), d.text("headline"), d.text("subtitle"), d.optBoolean("showExplicitBadge"), ApplePicture.of(f.optJSONObject("artwork")), f.page())
        }
        val tops = (both?.optJSONArray("tracks")?.objects() ?: section("TopSongs")).map { t ->
            val under = t.links("subtitleLinks").ifEmpty { t.links("tertiaryLinks") }.joinToString(" · ").replace('\u202f', ' ').split(" · ")
            val year = under.lastOrNull()?.takeIf { it.length == 4 && it.all(Char::isDigit) }.orEmpty()
            AppleTop(t.text("title"), under.dropLast(if (year.isEmpty()) 0 else 1).joinToString(" · "), year, t.optBoolean("showExplicitBadge"))
        }
        val concerts = section("AllUpcomingConcerts").map { AppleConcert(it.text("title"), it.text("subtitle").replace('\u202f', ' '), it.optJSONObject("artwork")?.text("date").orEmpty().take(10), it.page()) }
        val friends = section("SimilarArtists").map { AppleFriend(it.text("id"), it.text("title"), ApplePicture.of(it.optJSONObject("artwork"))) }.filter { it.name.isNotBlank() }
        val film = (head.optJSONObject("videoArtwork")?.optJSONObject("dictionary"))?.let { v -> v.keys().asSequence().sortedByDescending { "1x1" in it }.firstNotNullOfOrNull { v.optJSONObject(it)?.text("video")?.ifBlank { null } } }?.takeIf { it.startsWith("https://mvod.itunes.apple.com/") }
        ArtistPage(id, head.text("title"), ApplePicture.of(head.optJSONObject("artistLogo")), (ApplePicture.of(head.optJSONObject("artwork")) ?: ApplePicture.of(head.optJSONObject("wideArtwork"))), film,
            head.text("keyColor").takeIf { it.length == 6 }?.toIntOrNull(16)?.let { it or (0xFF shl 24) }, about(head.text("bio")), release?.takeIf { it.title.isNotBlank() }, tops.filter { it.title.isNotBlank() }, concerts, friends, url)
    }.getOrNull()

    private val tag = Regex("<[^>]{1,40}>")
    /** Without marks. A short text whose first sentence only invites to Apple Music says nothing about the artist; in a long one the name stands because the artist has talked to them. */
    fun about(raw: String): String { val text = Entities.read(raw.replace(tag, "")).trim(); return if (text.length < 260 && "Apple Music" in text.substringBefore(". ").substringBefore('\n')) "" else text }

    private fun JSONArray.objects() = (0 until length()).mapNotNull(::optJSONObject)
    private fun JSONObject.text(name: String) = if (isNull(name)) "" else optString(name)
    private fun JSONObject.page() = optJSONObject("contentDescriptor")?.text("url").orEmpty().takeIf { it.startsWith("https://music.apple.com/") }.orEmpty()
    private fun JSONObject.links(name: String) = optJSONArray(name)?.objects().orEmpty().map { it.text("title") }.filter { it.isNotBlank() }

    fun write(p: ArtistPage): JSONObject = JSONObject().put("id", p.id).put("name", p.name).put("logo", p.logo?.write()).put("picture", p.picture?.write()).put("film", p.film).put("colour", p.colour).put("about", p.about).put("page", p.page)
        .put("release", p.release?.let { JSONObject().put("title", it.title).put("date", it.date).put("songs", it.songs).put("e", it.explicit).put("p", it.picture?.write()).put("page", it.page) })
        .put("tops", JSONArray(p.tops.map { JSONObject().put("t", it.title).put("a", it.album).put("y", it.year).put("e", it.explicit) }))
        .put("concerts", JSONArray(p.concerts.map { JSONObject().put("c", it.city).put("w", it.where).put("d", it.day).put("p", it.page) }))
        .put("friends", JSONArray(p.friends.map { JSONObject().put("i", it.id).put("n", it.name).put("p", it.picture?.write()) }))

    fun read(o: JSONObject): ArtistPage = ArtistPage(o.text("id"), o.text("name"), ApplePicture.read(o.optJSONObject("logo")), ApplePicture.read(o.optJSONObject("picture")), o.text("film").ifBlank { null }, if (o.has("colour")) o.getInt("colour") else null, o.text("about"),
        o.optJSONObject("release")?.let { AppleRelease(it.text("title"), it.text("date"), it.text("songs"), it.optBoolean("e"), ApplePicture.read(it.optJSONObject("p")), it.text("page")) },
        o.optJSONArray("tops")?.objects().orEmpty().map { AppleTop(it.text("t"), it.text("a"), it.text("y"), it.optBoolean("e")) }, o.optJSONArray("concerts")?.objects().orEmpty().map { AppleConcert(it.text("c"), it.text("w"), it.text("d"), it.text("p")) },
        o.optJSONArray("friends")?.objects().orEmpty().map { AppleFriend(it.text("i"), it.text("n"), ApplePicture.read(it.optJSONObject("p"))) }, o.text("page"))
}
