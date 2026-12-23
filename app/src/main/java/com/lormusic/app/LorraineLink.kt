package com.lormusic.app

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.net.ssl.HttpsURLConnection
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/** A service with the OpenAI protocol where the user has a key of their own. */
internal enum class LorraineService(val label: String, val base: String, val keys: String) {
    GROQ("Groq", "https://api.groq.com/openai/v1", "https://console.groq.com/keys"),
    GEMINI("Gemini", "https://generativelanguage.googleapis.com/v1beta/openai", "https://aistudio.google.com/apikey"),
    OPENROUTER("OpenRouter", "https://openrouter.ai/api/v1", "https://openrouter.ai/keys");

    /**
     * Services rename their models all the time, so they are looked up in the list of the service itself.
     * Returns the model for text and the one which sees pictures; null when there is none.
     */
    fun pick(models: List<String>): Pair<String?, String?> {
        val ids = models.map { it.removePrefix("models/") }
        fun newest(regex: Regex) = ids.mapNotNull { id -> regex.matchEntire(id)?.let { it.groupValues[1].toDouble() to id } }.maxByOrNull { it.first }?.second
        return when (this) {
            GROQ -> {
                val sees = ids.firstOrNull { "llama-4" in it && "guard" !in it } ?: ids.firstOrNull { "qwen3.6" in it || "-vl" in it || "vision" in it }
                (ids.firstOrNull { it.endsWith("gpt-oss-120b") } ?: ids.firstOrNull { "llama-3.3-70b" in it } ?: ids.firstOrNull { it.endsWith("gpt-oss-20b") } ?: sees) to sees
            }
            GEMINI -> newest(Regex("gemini-(\\d+(?:\\.\\d+)?)-flash")).let { it to it }
            // The router itself chooses a free model.
            OPENROUTER -> "openrouter/free" to "openrouter/free"
        }
    }
}

/** @property key null for the server of LorMusic, which needs none. */
internal data class LorraineLink(val base: String, val key: String?, val model: String, val vision: String?, val voice: String?) {
    val chat get() = if (key == null) base else "$base/chat/completions"
    // Never shown in logs or reports.
    override fun toString() = "LorraineLink($base, $model)"
}

/** Why there is no answer; the page explains each case in words. */
internal class LorraineFailure(val reason: Reason) : IOException(reason.name) {
    enum class Reason { KEY, BUSY, PICTURE, SERVER, MODEL }
}

internal fun failureOf(code: Int, pictures: Boolean) = LorraineFailure(when {
    code == 401 || code == 403 -> LorraineFailure.Reason.KEY
    code == 429 || code == 402 -> LorraineFailure.Reason.BUSY
    pictures && code in setOf(400, 404, 413, 415, 422) -> LorraineFailure.Reason.PICTURE
    code == 400 || code == 404 -> LorraineFailure.Reason.MODEL
    else -> LorraineFailure.Reason.SERVER
})

/** Remembers the connection. The key is encrypted with one that never leaves the phone's key store. */
internal class LorraineLinks private constructor(context: Context) {
    private val prefs = context.getSharedPreferences("lorraine_link", Context.MODE_PRIVATE)
    /** The user's own service, or null. */
    var own by mutableStateOf(load()); private set

    /** Where questions go now; null when this build knows no server and the user gave no key. */
    val current: LorraineLink? get() = own ?: BuildConfig.LORRAINE_ENDPOINT.takeIf(String::isNotBlank)
        ?.let { LorraineLink(it, null, "gpt-oss-120b", "", "") }

    fun save(link: LorraineLink?) {
        if (link?.key == null) prefs.edit().clear().apply() else {
            val cipher = Cipher.getInstance(CIPHER).apply { init(Cipher.ENCRYPT_MODE, secret()) }
            val sealed = cipher.iv + cipher.doFinal(link.key.toByteArray())
            prefs.edit().putString("base", link.base).putString("model", link.model).putString("vision", link.vision).putString("voice", link.voice)
                .putString("key", Base64.encodeToString(sealed, Base64.NO_WRAP)).apply()
        }
        own = link?.takeIf { it.key != null }
    }

    // A backup restored on another phone brings the text but not the key store: then there is simply no connection.
    private fun load(): LorraineLink? = runCatching {
        val sealed = Base64.decode(prefs.getString("key", null) ?: return null, Base64.NO_WRAP)
        val cipher = Cipher.getInstance(CIPHER).apply { init(Cipher.DECRYPT_MODE, secret(), GCMParameterSpec(128, sealed, 0, IV)) }
        val key = String(cipher.doFinal(sealed, IV, sealed.size - IV))
        LorraineLink(prefs.getString("base", null)!!, key, prefs.getString("model", null)!!, prefs.getString("vision", null), prefs.getString("voice", null))
    }.getOrNull()

    private fun secret(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").apply {
            init(KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build())
        }.generateKey()
    }

    companion object {
        private const val CIPHER = "AES/GCM/NoPadding"
        private const val ALIAS = "lorraine_link"
        private const val IV = 12
        @Volatile private var shared: LorraineLinks? = null
        fun of(context: Context): LorraineLinks = shared ?: synchronized(this) { shared ?: LorraineLinks(context.applicationContext).also { shared = it } }
    }
}

private fun open(address: String, key: String?): HttpsURLConnection {
    val url = URL(address)
    require(url.protocol == "https" && url.userInfo == null && url.host.isNotBlank())
    return (url.openConnection() as HttpsURLConnection).apply {
        instanceFollowRedirects = false // The key must not follow anyone elsewhere.
        connectTimeout = 12000
        readTimeout = 90000
        if (key != null) setRequestProperty("Authorization", "Bearer $key")
    }
}

private fun HttpURLConnection.json(pictures: Boolean = false): JSONObject {
    val code = responseCode
    if (code !in 200..299) throw failureOf(code, pictures)
    return JSONObject(inputStream.bufferedReader().use { it.readText() })
}

/** Sends [messages] and returns the text of the answer. */
internal suspend fun lorraineChat(link: LorraineLink, messages: JSONArray, pictures: Boolean = false, tokens: Int = if (link.key == null) 1400 else 4000): String =
    withContext(Dispatchers.IO) {
        if (pictures && link.vision == null) throw LorraineFailure(LorraineFailure.Reason.PICTURE)
        val model = if (pictures && !link.vision.isNullOrEmpty()) link.vision else link.model
        val connection = open(link.chat, link.key)
        try {
            connection.requestMethod = "POST"
            connection.setRequestProperty("Content-Type", "application/json")
            connection.doOutput = true
            connection.outputStream.use { it.write(JSONObject().put("model", model).put("messages", messages).put("max_tokens", tokens).toString().toByteArray()) }
            answerText(connection.json(pictures))
        } finally { connection.disconnect() }
    }

/** The text of the first choice, without the thoughts which some models write down before it. */
internal fun answerText(envelope: JSONObject): String {
    val message = envelope.optJSONArray("choices")?.optJSONObject(0)?.optJSONObject("message")
    val text = if (message == null || message.isNull("content")) "" else message.optString("content")
    return text.replace(Regex("(?s)^\\s*<think>.*?</think>"), "").trim().ifEmpty { throw LorraineFailure(LorraineFailure.Reason.SERVER) }
}

/** Checks a key with a real question and finds out which models it opens. [model] overrules the choice. */
internal suspend fun connectLorraine(service: LorraineService, key: String, model: String): LorraineLink = withContext(Dispatchers.IO) {
    val connection = open("${service.base}/models", key)
    val ids = try {
        val data = connection.json().getJSONArray("data")
        List(data.length()) { data.getJSONObject(it).optString("id") }
    } finally { connection.disconnect() }
    val (text, vision) = service.pick(ids)
    val chosen = model.ifBlank { text ?: throw LorraineFailure(LorraineFailure.Reason.MODEL) }
    LorraineLink(service.base, key, chosen, vision, ids.firstOrNull { "whisper" in it && "turbo" in it } ?: ids.firstOrNull { "whisper" in it }).also {
        lorraineChat(it, JSONArray().put(JSONObject().put("role", "user").put("content", "Say OK")), tokens = 400)
    }
}

/** Speech to text. The server of LorMusic takes the bare recording, the others a form. */
internal suspend fun transcribeLorraine(link: LorraineLink, file: File): String = withContext(Dispatchers.IO) {
    val connection = open(if (link.key == null) URL(URL(link.base), "/v1/audio/transcriptions").toString() else "${link.base}/audio/transcriptions", link.key)
    try {
        connection.requestMethod = "POST"
        connection.doOutput = true
        if (link.key == null) {
            connection.setRequestProperty("Content-Type", "audio/mp4")
            connection.setFixedLengthStreamingMode(file.length())
            connection.outputStream.use { out -> file.inputStream().use { it.copyTo(out) } }
        } else {
            val border = "lormusic" + java.util.UUID.randomUUID().toString().replace("-", "")
            connection.setRequestProperty("Content-Type", "multipart/form-data; boundary=$border")
            connection.outputStream.use { out ->
                out.write(("--$border\r\nContent-Disposition: form-data; name=\"model\"\r\n\r\n${link.voice}\r\n--$border\r\n" +
                    "Content-Disposition: form-data; name=\"file\"; filename=\"voice.m4a\"\r\nContent-Type: audio/mp4\r\n\r\n").toByteArray())
                file.inputStream().use { it.copyTo(out) }
                out.write("\r\n--$border--\r\n".toByteArray())
            }
        }
        connection.json().getString("text").trim()
    } finally { connection.disconnect() }
}
