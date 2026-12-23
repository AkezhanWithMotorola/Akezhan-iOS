package com.lormusic.app.data

import android.app.ActivityManager
import android.content.Context
import androidx.annotation.OptIn
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import com.lormusic.app.model.LyricLine
import com.lormusic.app.model.LyricSpan
import com.lormusic.app.model.Song
import com.lormusic.app.service.LyricTimer
import com.lormusic.app.service.Tape
import com.lormusic.app.service.hear
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/** The times of words for lyrics which have only those of lines, or none at all. The networks for it are loaded when the listener asks for them. */
object LyricWords {
    private class Part(val name: String, val url: String, val size: Long, val sum: String)

    /** Open-Unmix (MIT) from its place, and the aligner of Tune Studio (CC BY-NC 4.0) made four times smaller by tools/lyrics/shrink.py. */
    private val voice = Part("voice-1.onnx", "https://huggingface.co/MixDirective/open-unmix-umxhq-vocals-onnx/resolve/e06097d3193a4c3168b5ddd2a479a680b1176c16/model.onnx", 35623512L, "f27742bb52b24cb039614dc76d0764e279df3eb2a9d6daa82c6daee3369ec747")
    private val letters = Part("letters-1.onnx", "https://github.com/AkezhanWithMotorola/Akezhan-iOS/releases/download/lyrics-1/aligner-int8.onnx", 356117884L, "24286df2f82b190e346fda9e8c6e766ae532cdb2c07b5f44ecf87116f32faea1")
    private val parts = listOf(voice, letters)
    val megabytes = (parts.sumOf { it.size } / 1_000_000).toInt()

    enum class State { OFF, LOADING, READY, FAILED }
    var state by mutableStateOf(State.OFF); private set
    var loaded by mutableStateOf(0f); private set
    /** The song whose words are being looked for, and those which got theirs here. */
    var working by mutableStateOf<String?>(null); private set
    var done by mutableStateOf(emptySet<String>()); private set

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var loading: Job? = null
    private val one = Mutex()

    private fun prefs(context: Context) = context.getSharedPreferences("lyric_words", Context.MODE_PRIVATE)
    private fun file(context: Context, part: Part) = File(File(context.noBackupFilesDir, "words"), part.name)
    private fun here(context: Context) = parts.all { file(context, it).length() == it.size }
    fun enabled(context: Context) = prefs(context).getBoolean("enabled", false)
    /** The larger network needs about a gigabyte while it works. */
    fun possible(context: Context) = android.os.Process.is64Bit() && ActivityManager.MemoryInfo().also { context.getSystemService(ActivityManager::class.java).getMemoryInfo(it) }.totalMem > 3_400_000_000L

    fun refresh(context: Context) { if (state != State.LOADING) state = if (!enabled(context)) State.OFF else if (here(context)) State.READY else if (state == State.FAILED) State.FAILED else State.OFF }

    /** Off also frees the space. */
    fun enable(context: Context, on: Boolean) {
        val app = context.applicationContext
        prefs(app).edit().putBoolean("enabled", on).apply()
        loading?.cancel()
        if (!on) { state = State.OFF; scope.launch { one.withLock { parts.forEach { file(app, it).delete(); File(file(app, it).path + ".part").delete() } } }; return }
        if (here(app)) { state = State.READY; return }
        state = State.LOADING; loaded = 0f
        loading = scope.launch {
            val result = runCatching { one.withLock { var before = 0L; for (part in parts) { load(app, part) { loaded = (before + it) / parts.sumOf { p -> p.size }.toFloat() }; before += part.size } } }
            currentCoroutineContext().ensureActive()
            state = if (result.isSuccess) State.READY else State.FAILED
        }
    }

    /** Goes on where it stopped; what is not exactly the known file is thrown away. */
    private suspend fun load(context: Context, part: Part, progress: (Long) -> Unit) {
        val target = file(context, part)
        if (target.length() == part.size) return
        target.parentFile?.mkdirs()
        val begun = File(target.path + ".part"); if (begun.length() >= part.size) begun.delete()
        val connection = (URL(part.url).openConnection() as HttpURLConnection).apply { connectTimeout = 20_000; readTimeout = 30_000; if (begun.length() > 0) setRequestProperty("Range", "bytes=${begun.length()}-") }
        try {
            val more = connection.responseCode == 206
            if (!more && connection.responseCode != 200) throw IOException("HTTP ${connection.responseCode}")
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
        if (sum != part.sum || !begun.renameTo(target)) { begun.delete(); throw IOException("Not the file it should be") }
    }

    /** Whether there is anything to do for [lines]. */
    fun wants(lines: List<LyricLine>) = lines.isNotEmpty() && lines.none { it.timedSpans.isNotEmpty() }

    /** Listens to the whole song without playing it. @return null when it did not work or the text is of another song. */
    @OptIn(UnstableApi::class)
    internal suspend fun time(context: Context, song: Song, item: MediaItem, lines: List<LyricLine>): List<LyricLine>? {
        if (!enabled(context) || !here(context) || !possible(context) || !wants(lines)) return null
        val memory = File(File(context.cacheDir, "words"), nameOf(song, lines))
        withContext(Dispatchers.IO) { runCatching { linesOf(memory.readText()) }.getOrNull() }?.let { known -> if (known.isEmpty()) return null; done = done + song.id; return known }
        if (song.durationMs > LONGEST * 1000L) return null
        return one.withLock {
            working = song.id
            try {
                val heard = hear(context, item, 0) { rate -> Tape(rate, LONGEST) }?.takeIf { it.whole && !it.ear.full } ?: return@withLock null
                val job = currentCoroutineContext()
                val timed = withContext(Dispatchers.Default) { LyricTimer(file(context, voice), file(context, letters)).use { it.time(heard.ear.sound, lines) { job.ensureActive() } } }
                withContext(Dispatchers.IO) { runCatching { memory.parentFile?.mkdirs(); memory.writeText(textOf(timed.orEmpty())) } }
                timed?.also { done = done + song.id }
            } catch (e: kotlinx.coroutines.CancellationException) { throw e
            } catch (e: Throwable) { android.util.Log.w("LyricWords", "No times for the words", e); null
            } finally { working = null }
        }
    }

    private const val LONGEST = 720

    private fun nameOf(song: Song, lines: List<LyricLine>) = MessageDigest.getInstance("SHA-256").digest("1|${song.id}|${lines.joinToString("\n") { "${it.timeStampMs}|${it.content}" }}".toByteArray()).take(16).joinToString("") { "%02x".format(it) }

    internal fun textOf(lines: List<LyricLine>) = JSONArray().also { all -> lines.forEach { line ->
        all.put(JSONObject().put("t", line.timeStampMs).put("c", line.content).put("x", line.isTranslation).put("i", line.isInstrumental)
            .put("w", JSONArray().also { w -> line.timedSpans.forEach { s -> w.put(JSONArray().put(s.start).put(s.end).put(s.timeMs).put(s.endTimeMs ?: -1L)) } }))
    } }.toString()

    internal fun linesOf(text: String): List<LyricLine> = JSONArray(text).let { all -> List(all.length()) { i -> all.getJSONObject(i).let { line ->
        LyricLine(line.getLong("t"), line.getString("c"), line.getBoolean("x"), line.getBoolean("i"), line.getJSONArray("w").let { w -> List(w.length()) { k -> w.getJSONArray(k).let { s -> LyricSpan(s.getInt(0), s.getInt(1), s.getLong(2), s.getLong(3).takeIf { it >= 0 }) } } })
    } } }
}
