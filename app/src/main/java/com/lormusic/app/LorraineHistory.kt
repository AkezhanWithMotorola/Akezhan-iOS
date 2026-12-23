package com.lormusic.app

import android.content.Context
import android.net.Uri
import android.util.AtomicFile
import org.json.JSONArray
import org.json.JSONObject
import java.io.InputStream
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

internal data class Turn(val role: String, val content: String, val regenerable: Boolean = false, val images: List<String> = emptyList())
internal data class LorraineThread(val id: String = UUID.randomUUID().toString(), val turns: List<Turn> = emptyList(), val savedTitle: String = "") {
    val title: String get() = savedTitle.ifBlank {
        turns.firstOrNull { it.role == "user" }?.content.orEmpty().trim()
            .split(Regex("\\s+")).take(6).joinToString(" ").take(64)
    }
}

internal class LorraineHistory(private val context: Context) {
    private val file = AtomicFile(context.filesDir.resolve("lorraine-history.json"))

    fun load(): List<LorraineThread> =
        runCatching { file.openRead().use { decode(readLimited(it)) } }.getOrDefault(emptyList())

    fun save(chats: List<LorraineThread>) {
        val bytes = encode(chats)
        val stream = file.startWrite()
        try {
            stream.write(bytes)
            file.finishWrite(stream)
        } catch (e: Exception) {
            file.failWrite(stream)
            throw e
        }
    }

    fun export(uri: Uri, chats: List<LorraineThread>) {
        val bytes = encode(chats)
        ZipOutputStream(checkNotNull(context.contentResolver.openOutputStream(uri, "wt"))).use {
            it.putNextEntry(ZipEntry("lorraine-history.json"))
            it.write(bytes)
            it.closeEntry()
        }
    }

    fun import(uri: Uri): List<LorraineThread> =
        ZipInputStream(checkNotNull(context.contentResolver.openInputStream(uri))).use {
            require(it.nextEntry?.name == "lorraine-history.json")
            decode(readLimited(it)).also { _ -> require(it.nextEntry == null) }
        }

    private fun readLimited(input: InputStream): String {
        val data = java.io.ByteArrayOutputStream()
        val buffer = ByteArray(8192)
        while (true) {
            val count = input.read(buffer)
            if (count < 0) break
            require(data.size() + count <= 12 * 1024 * 1024)
            data.write(buffer, 0, count)
        }
        return data.toString("UTF-8")
    }

    private fun encode(chats: List<LorraineThread>): ByteArray {
        val array = JSONArray()
        chats.forEach { chat ->
            val messages = JSONArray()
            chat.turns.forEach {
                val obj = JSONObject().put("role", it.role).put("text", it.content).put("regenerate", it.regenerable)
                if (it.images.isNotEmpty()) {
                    val imgs = JSONArray()
                    it.images.forEach { path -> imgs.put(path) }
                    obj.put("images", imgs)
                }
                messages.put(obj)
            }
            array.put(JSONObject().put("id", chat.id).put("messages", messages).put("title", chat.title))
        }
        return JSONObject().put("version", 1).put("chats", array).toString().toByteArray()
            .also { require(it.size <= 12 * 1024 * 1024) }
    }

    private fun decode(json: String): List<LorraineThread> {
        val root = JSONObject(json)
        require(root.getInt("version") == 1)
        val chats = root.getJSONArray("chats")
        require(chats.length() <= 1000)
        return List(chats.length()) { index ->
            val chat = chats.getJSONObject(index)
            val id = UUID.fromString(chat.getString("id")).toString()
            val messages = chat.getJSONArray("messages")
            require(messages.length() <= 2000)
            LorraineThread(id, List(messages.length()) { i ->
                val message = messages.getJSONObject(i)
                val role = message.getString("role")
                val content = message.getString("text")
                require(role in setOf("user", "assistant") && content.length <= 6000)
                val imgsArray = message.optJSONArray("images")
                val imgs = if (imgsArray != null) List(imgsArray.length().coerceAtMost(5)) { idx -> imgsArray.optString(idx) }.filter { it.isNotBlank() } else emptyList()
                Turn(role, content, role == "assistant" && message.optBoolean("regenerate"), imgs)
            }, chat.optString("title").take(64))
        }.filter { it.turns.isNotEmpty() }.distinctBy { it.id }
    }
}
