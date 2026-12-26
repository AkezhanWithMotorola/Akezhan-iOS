package com.lormusic.app.data

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.lormusic.app.BuildConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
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

/** @property note who has given the badge. @property place where the request stands in the queue, from 1, or null when there is none. */
data class VerifiedUser(val id: String, val name: String, val badge: Badge?, val note: String?, val state: State, val asked: Long?, val place: Int?, val waiting: Int?) {
    enum class State { NONE, WAITING, DONE, REFUSED }
    /** Whether they see the requests of others. */
    val decides get() = badge == Badge.AUTHOR || badge == Badge.COAUTHOR

    companion object {
        fun read(o: JSONObject) = VerifiedUser(o.getString("id"), o.getString("name"), Badge.of(text(o, "badge")), text(o, "note"),
            when (o.optString("state")) { "waiting" -> State.WAITING; "done" -> State.DONE; "refused" -> State.REFUSED; else -> State.NONE },
            o.optLong("asked").takeIf { it > 0 }, o.optInt("place").takeIf { it > 0 }, o.optInt("waiting").takeIf { it > 0 })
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
    private var key: String? = null
    private var read = false

    private fun file(context: Context) = File(context.noBackupFilesDir, "verified.json")
    private fun prefs(context: Context) = context.getSharedPreferences("verification", Context.MODE_PRIVATE)

    fun open(context: Context) {
        if (read) return; read = true
        server = address(prefs(context).getString("server", null) ?: BuildConfig.VERIFY_SITE).orEmpty()
        runCatching { JSONObject(file(context).readText()) }.getOrNull()?.let { o -> key = o.optString("key").ifBlank { null }; me = if (key == null) null else runCatching { VerifiedUser.read(o) }.getOrNull() }
    }

    /** "site.vercel.app" and the like as an address, or null when it is none. Only HTTPS: the secret goes there. */
    internal fun address(text: String): String? = runCatching {
        val u = URI(text.trim().let { if ("://" in it) it else "https://$it" }.trimEnd('/'))
        if (u.scheme == "https" && u.host?.contains('.') == true && u.userInfo == null && u.query == null && u.fragment == null && u.path.isNullOrEmpty()) "https://${u.authority}" else null
    }.getOrNull()

    /** Another server knows nothing of this user: name and badge belong to the old one. @return false when [text] is no address. */
    fun move(context: Context, text: String): Boolean {
        val to = address(text) ?: return false
        if (to != server) { server = to; prefs(context).edit().putString("server", to).apply(); key = null; me = null; file(context).delete() }
        return true
    }

    private fun keep(context: Context, o: JSONObject): VerifiedUser {
        val user = VerifiedUser.read(o); o.optString("key").ifBlank { null }?.let { key = it }
        val whole = JSONObject(o.toString()).put("key", key); val f = file(context); val new = File(f.path + ".new"); new.writeText(whole.toString()); new.renameTo(f)
        return user.also { me = it }
    }

    private suspend fun call(path: String, body: JSONObject? = null, post: Boolean = body != null, named: Boolean = true): JSONObject = withContext(Dispatchers.IO) {
        if (server.isEmpty()) throw Refused("no_server")
        val c = (URL(server + path).openConnection() as HttpURLConnection).apply { connectTimeout = 12_000; readTimeout = 20_000; instanceFollowRedirects = false; if (named) setRequestProperty("Authorization", "Bearer ${me?.id}.$key") }
        try {
            if (post) { c.requestMethod = "POST"; c.doOutput = true; c.setRequestProperty("Content-Type", "application/json"); c.outputStream.use { it.write((body ?: JSONObject()).toString().toByteArray()) } }
            val good = c.responseCode in 200..299
            val text = (if (good) c.inputStream else c.errorStream)?.use { it.readBytes().decodeToString() }.orEmpty()
            val said = runCatching { JSONObject(text) }.getOrNull() ?: throw Refused("no_server")
            if (!good) throw Refused(said.optString("error", "not_ready"))
            said
        } finally { c.disconnect() }
    }

    private suspend fun mine(context: Context, said: JSONObject) = withContext(Dispatchers.Main) { keep(context.applicationContext, said) }

    suspend fun refresh(context: Context) {
        if (key == null) return
        try { mine(context, call("/api/me")) } catch (e: CancellationException) { throw e } catch (e: Refused) {
            // The server has forgotten this user: then there is nothing to show, either.
            if (e.code == "who_are_you") withContext(Dispatchers.Main) { key = null; me = null; file(context).delete() } else throw e
        }
    }
    suspend fun register(context: Context, name: String) = mine(context, call("/api/register", JSONObject().put("name", name), named = false))
    suspend fun rename(context: Context, name: String) = mine(context, call("/api/name", JSONObject().put("name", name)))
    suspend fun request(context: Context) = mine(context, call("/api/request", post = true))
    suspend fun withdraw(context: Context) = mine(context, call("/api/withdraw", post = true))
    /** The key of the author, which only the server knows. It is not kept. */
    suspend fun author(context: Context, secret: String) = mine(context, call("/api/author", JSONObject().put("key", secret.trim())))

    suspend fun requests(): Pair<List<BadgeRequest>, List<Badge>> = call("/api/requests").let { o ->
        val all = o.getJSONArray("requests"); val may = o.getJSONArray("may")
        List(all.length()) { i -> all.getJSONObject(i).let { BadgeRequest(it.getString("id"), it.getString("name"), it.getLong("asked")) } } to List(may.length()) { may.getString(it) }.mapNotNull(Badge::of)
    }
    /** @param badge null refuses the request, or takes the badge away. */
    suspend fun decide(id: String, badge: Badge?): VerifiedUser = VerifiedUser.read(call("/api/decide", JSONObject().put("id", id).put("badge", badge?.mark ?: "none")))
    suspend fun find(name: String): VerifiedUser = VerifiedUser.read(call("/api/find?name=" + URLEncoder.encode(name, "UTF-8")))
}
