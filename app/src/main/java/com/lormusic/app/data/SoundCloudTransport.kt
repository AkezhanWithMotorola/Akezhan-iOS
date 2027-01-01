package com.lormusic.app.data

import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import org.json.JSONObject

/** Public catalog/streams remain usable when an optional account session expires. */
object SoundCloudTransport {
    const val USER_AGENT =
        "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/142.0.0.0 Safari/537.36"

    fun open(
        url: String,
        token: String? = null,
        connectTimeout: Int = 10000,
        readTimeout: Int = 15000,
    ): HttpURLConnection {
        fun connection(auth: String?): HttpURLConnection =
            (URL(url).openConnection() as HttpURLConnection).apply {
                setRequestProperty("User-Agent", USER_AGENT)
                setRequestProperty("Accept", "application/json, text/plain, */*")
                setRequestProperty("Origin", "https://soundcloud.com")
                setRequestProperty("Referer", "https://soundcloud.com/")
                if (!auth.isNullOrBlank() && auth != "guest")
                    setRequestProperty("Authorization", "OAuth $auth")
                this.connectTimeout = connectTimeout
                this.readTimeout = readTimeout
            }
        val auth = token?.takeIf { it.isNotBlank() && it != "guest" }
        val first = connection(auth)
        if (auth != null && first.responseCode in listOf(401, 403)) {
            first.disconnect()
            return connection(null)
        }
        return first
    }

    /** What SoundCloud answered instead of what was asked for. */
    class Refused(val code: Int) : java.io.IOException("SoundCloud HTTP $code")

    /** Why there is no sound: [gone] when it will not help to ask again. */
    class NoStream(val gone: Boolean, cause: Throwable? = null) :
        java.io.IOException(if (gone) "SoundCloud does not give this track to anybody but its own app" else "SoundCloud did not answer", cause)

    fun fetch(url: String, token: String?): JSONObject {
        val c = open(url, token)
        try {
            if (c.responseCode !in 200..299) throw Refused(c.responseCode)
            return JSONObject(c.inputStream.bufferedReader().use { it.readText() })
        } finally {
            c.disconnect()
        }
    }

    /** One of the forms in which SoundCloud has a track. */
    class Form(val url: String, val hls: Boolean, val mime: String, val snipped: Boolean)

    /** The forms that can be played. Encrypted ones are left out: their keys are given to nobody, and the player would only say "Source error". */
    fun forms(track: JSONObject): List<Form> {
        val all = track.optJSONObject("media")?.optJSONArray("transcodings") ?: return emptyList()
        return (0 until all.length()).mapNotNull { all.optJSONObject(it) }.mapNotNull { t ->
            val format = t.optJSONObject("format"); val protocol = format?.optString("protocol").orEmpty(); val url = t.optString("url")
            if (!url.startsWith("https://") || protocol != "hls" && protocol != "progressive") null
            else Form(url, protocol == "hls", format?.optString("mime_type").orEmpty(), t.optBoolean("snipped") || url.contains("/preview/"))
        }
    }

    /**
     * In which order to try them for a player that expects a playlist, when [hls], or a plain file. The other kind is never among them: a player which waits for a playlist
     * cannot read a file. Opus in a playlist is no use to it either. A whole track goes before a piece of it, AAC before MP3.
     */
    fun playable(forms: List<Form>, hls: Boolean): List<Form> = forms.filter { it.hls == hls && !(hls && (it.mime.startsWith("audio/ogg") || "opus" in it.mime)) }
        .sortedWith(compareBy({ it.snipped }, { !(it.mime.startsWith("audio/mp4") || it.mime.startsWith("audio/aac")) }))

    fun transcodings(track: JSONObject, download: Boolean): List<String> {
        val all = track.optJSONObject("media")?.optJSONArray("transcodings") ?: return emptyList()
        return (0 until all.length())
            .mapNotNull { all.optJSONObject(it) }
            .filter { t ->
                val mime = t.optJSONObject("format")?.optString("mime_type").orEmpty()
                !download ||
                    (!t.optBoolean("snipped", false) &&
                        "encrypted" !in t.optJSONObject("format")?.optString("protocol").orEmpty() &&
                        (mime.startsWith("audio/mpeg") ||
                            mime.startsWith("audio/mp4") ||
                            mime.startsWith("audio/aac")))
            }
            .sortedBy {
                if (it.optJSONObject("format")?.optString("protocol") == "progressive") 0 else 1
            }
            .mapNotNull { it.optString("url").takeIf { u -> u.startsWith("https://") } }
    }

    /**
     * The address of the sound of the track [id]. It is signed and lives only for some minutes, so it is asked for whenever the player opens the track.
     * @param choose which of the forms to try, one after the other.
     */
    fun resolve(
        id: String,
        clientId: () -> String,
        refresh: () -> Unit,
        token: () -> String?,
        api: String = "https://api-v2.soundcloud.com",
        choose: (JSONObject) -> List<String>,
    ): String {
        var why: Throwable? = null
        repeat(3) { attempt ->
            val cid = clientId()
            fun ask(url: String, account: Boolean) = fetch(url + (if ('?' in url) "&" else "?") + "client_id=$cid", if (account) token() else null)
            try {
                val track = ask("$api/tracks/$id", true)
                val auth = track.optString("track_authorization").takeIf { it.isNotBlank() }?.let { "?track_authorization=" + URLEncoder.encode(it, "UTF-8") }.orEmpty()
                val forms = choose(track)
                if (forms.isEmpty()) throw NoStream(true)
                for (form in forms) try {
                    val url = ask(form + if ('?' in form) auth.replace('?', '&') else auth, URL(form).host.lowercase() in ACCOUNT)
                        .optString("url")
                    if (url.startsWith(api.substringBefore("//") + "//")) return url
                } catch (e: Refused) {
                    // This form is not for us; an old client id spoils all of them.
                    why = e; if (e.code == 401 || e.code == 429) throw e
                }
                if (attempt > 0) throw NoStream(why is Refused, why)
            } catch (e: NoStream) {
                throw e
            } catch (e: Refused) {
                why = e
                if (e.code == 404 || e.code == 410) throw NoStream(true, e)
                if (e.code == 429 || e.code >= 500) Thread.sleep(700L * (attempt + 1))
            } catch (e: Exception) {
                // No network: another client id would not help, and looking for one takes long.
                if (e is InterruptedException || e is java.io.InterruptedIOException && e !is java.net.SocketTimeoutException) throw java.io.InterruptedIOException()
                why = e; if (attempt == 1) throw NoStream(false, e)
                return@repeat
            }
            if (attempt == 0) refresh()
        }
        throw NoStream(why is Refused && (why as Refused).code == 403, why)
    }

    private val ACCOUNT = setOf("api-v2.soundcloud.com", "api.soundcloud.com")
}
