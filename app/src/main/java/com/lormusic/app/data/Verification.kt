package com.lormusic.app.data

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.lormusic.app.BuildConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL
import java.net.URLEncoder

/** What is worn beside a name. The marks are those of the server, server/verify. */
enum class Badge(val mark: String) {
    AUTHOR("author"), COAUTHOR("coauthor"), CHECK("check"), SUPPORTER("supporter"), BETA("beta");
    companion object { fun of(mark: String?) = entries.firstOrNull { it.mark == mark } }
}

/** Where one can sign in with. The marks are those of the server. */
enum class Platform(val mark: String, val title: String) {
    TELEGRAM("telegram", "Telegram"), GOOGLE("google", "Google"), GITHUB("github", "GitHub");
    companion object { fun of(mark: String?) = entries.firstOrNull { it.mark == mark } }
}

/** A sign-in which has begun. The [secret] stays on the phone; the [code] comes back from the platform. @property name what to offer as a name when nobody is known there yet. */
data class SignIn(val id: String, val secret: String, val way: Platform, val url: String, val began: Long, val code: String? = null, val name: String? = null) {
    fun over(now: Long = System.currentTimeMillis()) = now - began !in 0 until 600_000
    fun write() = JSONObject().put("id", id).put("secret", secret).put("way", way.mark).put("url", url).put("began", began).put("code", code).put("name", name).toString()
    companion object {
        fun read(text: String): SignIn? = runCatching { val o = JSONObject(text); SignIn(o.getString("id"), o.getString("secret"), Platform.of(o.getString("way"))!!, o.getString("url"), o.getLong("began"), o.optString("code").ifEmpty { null }, if (o.has("name")) o.getString("name") else null) }.getOrNull()
        /** The code out of "akehook://auth?login=…&code=…" when it is for this sign-in: anybody can send such an address. */
        fun code(address: String?, id: String): String? = runCatching {
            val u = URI(address.orEmpty()); if (u.scheme != "akehook" || u.host != "auth") return null
            val q = u.rawQuery.orEmpty().split('&').associate { it.substringBefore('=') to it.substringAfter('=', "") }
            q["code"]?.takeIf { q["login"] == id && Regex("[\\w-]{6,64}").matches(it) }
        }.getOrNull()
    }
}

/** The favourite song on the page of the account. */
data class ProfileTrack(val id: String, val title: String, val artist: String, val art: String?)

/** @property note who has given the badge. @property place where the request stands in the queue, from 1, or null when there is none. */
data class VerifiedUser(val id: String, val name: String, val badge: Badge?, val note: String?, val state: State, val asked: Long?, val place: Int?, val waiting: Int?, val links: Map<Platform, String> = emptyMap(), val awards: Set<Int> = emptySet(), val track: ProfileTrack? = null) {
    enum class State { NONE, WAITING, DONE, REFUSED }
    /** Whether they see the requests of others. */
    val decides get() = badge == Badge.AUTHOR || badge == Badge.COAUTHOR

    companion object {
        fun read(o: JSONObject) = VerifiedUser(o.getString("id"), o.getString("name"), Badge.of(text(o, "badge")), text(o, "note"),
            when (o.optString("state")) { "waiting" -> State.WAITING; "done" -> State.DONE; "refused" -> State.REFUSED; else -> State.NONE },
            o.optLong("asked").takeIf { it > 0 }, o.optInt("place").takeIf { it > 0 }, o.optInt("waiting").takeIf { it > 0 },
            o.optJSONObject("links")?.let { l -> l.keys().asSequence().mapNotNull { k -> Platform.of(k)?.let { it to l.optString(k) } }.toMap() } ?: emptyMap(),
            o.optJSONArray("awards")?.let { a -> List(a.length()) { a.optInt(it) }.toSet() } ?: emptySet(), o.optJSONObject("track")?.let { t -> ProfileTrack(t.optString("id"), t.optString("title"), t.optString("artist"), text(t, "art")) })
        // JSON's null comes as the word "null" from optString.
        private fun text(o: JSONObject, key: String) = if (o.isNull(key)) null else o.optString(key).ifBlank { null }
    }
}

/** Somebody who waits for a badge. */
data class BadgeRequest(val id: String, val name: String, val asked: Long)

/**
 * The name of the listener and the badge beside it. The server knows a name and a secret which was made for this phone; no address and no password is asked for.
 * The secret lies where neither other apps nor the backup of the phone get at it.
 */
object Verification {
    class Refused(val code: String) : IOException(code)

    var me by mutableStateOf<VerifiedUser?>(null); private set
    /** The address of the site, or empty. */
    var server by mutableStateOf(""); private set
    /** What the site offers, or null while it has not said so. */
    var ways by mutableStateOf<List<Platform>?>(null); private set
    var signIn by mutableStateOf<SignIn?>(null); private set
    private var key: String? = null
    private var read = false

    private fun file(context: Context) = File(context.noBackupFilesDir, "verified.json")
    private fun signInFile(context: Context) = File(context.noBackupFilesDir, "signin.json")
    private fun prefs(context: Context) = context.getSharedPreferences("verification", Context.MODE_PRIVATE)

    fun open(context: Context) {
        if (read) return; read = true
        server = address(prefs(context).getString("server", null) ?: BuildConfig.VERIFY_SITE).orEmpty()
        runCatching { JSONObject(file(context).readText()) }.getOrNull()?.let { o -> key = o.optString("key").ifBlank { null }; me = if (key == null) null else runCatching { VerifiedUser.read(o) }.getOrNull() }
        signIn = runCatching { SignIn.read(signInFile(context).readText()) }.getOrNull()?.takeUnless { it.over() }
    }

    /** "site.vercel.app" and the like as an address, or null when it is none. Only HTTPS: the secret goes there. */
    internal fun address(text: String): String? = runCatching {
        val u = URI(text.trim().let { if ("://" in it) it else "https://$it" }.trimEnd('/'))
        if (u.scheme == "https" && u.host?.contains('.') == true && u.userInfo == null && u.query == null && u.fragment == null && u.path.isNullOrEmpty()) "https://${u.authority}" else null
    }.getOrNull()

    /** Another server knows nothing of this user: name and badge belong to the old one. @return false when [text] is no address. */
    fun move(context: Context, text: String): Boolean {
        val to = address(text) ?: return false
        if (to != server) { server = to; prefs(context).edit().putString("server", to).apply(); forget(context); ways = null; begin(context, null) }
        return true
    }

    private fun keep(context: Context, o: JSONObject): VerifiedUser {
        val user = VerifiedUser.read(o); o.optString("key").ifBlank { null }?.let { key = it }
        val whole = JSONObject(o.toString()).put("key", key); val f = file(context); val new = File(f.path + ".new"); new.writeText(whole.toString()); new.renameTo(f)
        com.lormusic.app.Achievements.of(context).merge(user.awards)
        return user.also { me = it }
    }

    /** The guard in front of the site sometimes wants a browser to prove itself, at random. The site itself has not seen such a request, so it is safe to send it again. */
    private suspend fun call(path: String, body: JSONObject? = null, post: Boolean = body != null, named: Boolean = true): JSONObject {
        for (wait in longArrayOf(600, 1500, 3000)) try { return once(path, body, post, named) } catch (e: Refused) { if (e.code != "guarded") throw e; delay(wait) }
        return once(path, body, post, named)
    }

    private suspend fun once(path: String, body: JSONObject?, post: Boolean, named: Boolean): JSONObject = withContext(Dispatchers.IO) {
        if (server.isEmpty()) throw Refused("no_server")
        val c = (URL(server + path).openConnection() as HttpURLConnection).apply { connectTimeout = 12_000; readTimeout = 20_000; instanceFollowRedirects = false; if (named && key != null) setRequestProperty("Authorization", "Bearer ${me?.id}.$key") }
        try {
            if (post) { c.requestMethod = "POST"; c.doOutput = true; c.setRequestProperty("Content-Type", "application/json"); c.outputStream.use { it.write((body ?: JSONObject()).toString().toByteArray()) } }
            val good = c.responseCode in 200..299
            if (c.getHeaderField("x-vercel-mitigated") != null) throw Refused("guarded")
            val text = (if (good) c.inputStream else c.errorStream)?.use { it.readBytes().decodeToString() }.orEmpty()
            val said = runCatching { JSONObject(text) }.getOrNull() ?: throw Refused("no_server")
            if (!good) throw Refused(said.optString("error", "not_ready"))
            said
        } finally { c.disconnect() }
    }

    private suspend fun mine(context: Context, said: JSONObject) = withContext(Dispatchers.Main) { keep(context.applicationContext, said) }

    suspend fun refresh(context: Context) {
        if (key == null) return
        try {
            mine(context, call("/api/me"))
            val won = com.lormusic.app.Achievements.of(context).unlocked; if (me?.awards?.containsAll(won) == false) mine(context, call("/api/profile", JSONObject().put("awards", JSONArray(won.toList()))))
        } catch (e: CancellationException) { throw e } catch (e: Refused) {
            // The server has forgotten this user: then there is nothing to show, either.
            if (e.code == "who_are_you") withContext(Dispatchers.Main) { forget(context) } else throw e
        }
    }
    suspend fun register(context: Context, name: String) = mine(context, call("/api/register", JSONObject().put("name", name), named = false))
    suspend fun rename(context: Context, name: String) = mine(context, call("/api/name", JSONObject().put("name", name)))
    suspend fun request(context: Context) = mine(context, call("/api/request", post = true))
    suspend fun withdraw(context: Context) = mine(context, call("/api/withdraw", post = true))
    /** The key of the author, which only the server knows. It is not kept. */
    suspend fun author(context: Context, secret: String) = mine(context, call("/api/author", JSONObject().put("key", secret.trim())))

    private fun forget(context: Context) { key = null; me = null; file(context).delete() }
    private fun begin(context: Context, s: SignIn?) { signIn = s; signInFile(context).let { f -> if (s == null) f.delete() else f.writeText(s.write()) } }

    suspend fun askWays() { val o = call("/api/ways", named = false).getJSONArray("ways"); val all = List(o.length()) { o.getString(it) }.mapNotNull(Platform::of); withContext(Dispatchers.Main) { ways = all } }
    /** With a name on this phone the platform is added to it, without one it signs in. @return the address to open. */
    suspend fun start(context: Context, way: Platform): String {
        val o = call("/api/login", JSONObject().put("way", way.mark)); val url = o.getString("url")
        if (!url.startsWith("https://")) throw Refused("no_server")
        withContext(Dispatchers.Main) { begin(context.applicationContext, SignIn(o.getString("login"), o.getString("secret"), way, url, System.currentTimeMillis())) }
        return url
    }
    fun cancel(context: Context) = begin(context.applicationContext, null)
    /** The browser has come back. [SignInWatch][com.lormusic.app.ui.screens.SignInWatch] does the rest. */
    fun arrive(context: Context, intent: android.content.Intent?) {
        val address = intent?.dataString ?: return; if (intent.scheme != "akehook") return
        open(context); intent.data = null
        val s = signIn ?: return; SignIn.code(address, s.id)?.let { begin(context.applicationContext, s.copy(code = it)) }
    }
    /** @param name for somebody new. @return whether they are in; otherwise a name is wanted, see [signIn]. */
    suspend fun finish(context: Context, code: String, name: String? = null): Boolean {
        val app = context.applicationContext; val s = signIn ?: throw Refused("login_is_over")
        val said = try { call("/api/finish", JSONObject().put("login", s.id).put("secret", s.secret).put("code", code).apply { if (name != null) put("name", name) }) }
            catch (e: Refused) { if (e.code == "login_is_over" || e.code == "linked_elsewhere") withContext(Dispatchers.Main) { begin(app, null) }; throw e }
        return withContext(Dispatchers.Main) {
            if (said.optBoolean("fresh")) { begin(app, s.copy(code = code, name = said.optString("name"))); false } else { keep(app, said); begin(app, null); true }
        }
    }
    /** @param track null takes it off the page. */
    suspend fun track(context: Context, track: ProfileTrack?) = mine(context, call("/api/profile", JSONObject().put("track", track?.let { JSONObject().put("id", it.id).put("title", it.title).put("artist", it.artist).put("art", it.art) } ?: JSONObject.NULL)))
    suspend fun unlink(context: Context, way: Platform) = mine(context, call("/api/unlink", JSONObject().put("way", way.mark)))
    /** This phone forgets who it is; the user comes back with a platform. */
    suspend fun leave(context: Context) { call("/api/leave", post = true); withContext(Dispatchers.Main) { forget(context.applicationContext) } }

    suspend fun requests(): Pair<List<BadgeRequest>, List<Badge>> = call("/api/requests").let { o ->
        val all = o.getJSONArray("requests"); val may = o.getJSONArray("may")
        List(all.length()) { i -> all.getJSONObject(i).let { BadgeRequest(it.getString("id"), it.getString("name"), it.getLong("asked")) } } to List(may.length()) { may.getString(it) }.mapNotNull(Badge::of)
    }
    /** @param badge null refuses the request, or takes the badge away. */
    suspend fun decide(id: String, badge: Badge?): VerifiedUser = VerifiedUser.read(call("/api/decide", JSONObject().put("id", id).put("badge", badge?.mark ?: "none")))
    suspend fun find(name: String): VerifiedUser = VerifiedUser.read(call("/api/find?name=" + URLEncoder.encode(name, "UTF-8")))
}
