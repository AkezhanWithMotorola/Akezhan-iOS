package com.lormusic.app.data

import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/** A large file which the app loads when the listener asks for it. @property change bytes to be changed once the file is known to be the right one: where, and to what. */
internal class Part(val name: String, val url: String, val size: Long, val sum: String, val change: List<Pair<Long, ByteArray>> = emptyList())
internal class NotThere(val code: Int) : IOException("HTTP $code")

/** Goes on where it stopped; what is not exactly the known file is thrown away. */
internal suspend fun fetch(target: File, part: Part, progress: (Long) -> Unit) {
    if (target.length() == part.size) return
    target.parentFile?.mkdirs()
    val begun = File(target.path + ".part"); if (begun.length() >= part.size) begun.delete()
    val connection = (URL(part.url).openConnection() as HttpURLConnection).apply { connectTimeout = 20_000; readTimeout = 30_000; if (begun.length() > 0) setRequestProperty("Range", "bytes=${begun.length()}-") }
    try {
        val more = connection.responseCode == 206
        if (!more && connection.responseCode != 200) throw NotThere(connection.responseCode)
        var count = if (more) begun.length() else 0L
        connection.inputStream.use { input -> java.io.FileOutputStream(begun, more).use { output ->
            val buffer = ByteArray(1 shl 16)
            while (true) {
                currentCoroutineContext().ensureActive()
                val size = input.read(buffer); if (size < 0) break
                count += size; if (count > part.size) throw IOException("Too long"); output.write(buffer, 0, size); progress(count)
            }
        } }
    } finally { connection.disconnect() }
    val sum = MessageDigest.getInstance("SHA-256").also { d -> begun.inputStream().use { input -> val buffer = ByteArray(1 shl 16); while (true) { val size = input.read(buffer); if (size < 0) break; d.update(buffer, 0, size) } } }
        .digest().joinToString("") { "%02x".format(it) }
    if (sum == part.sum && part.change.isNotEmpty()) java.io.RandomAccessFile(begun, "rw").use { f -> part.change.forEach { (at, bytes) -> f.seek(at); f.write(bytes) } }
    if (sum != part.sum || !begun.renameTo(target)) { begun.delete(); throw IOException("Not the file it should be") }
}
