package com.lormusic.app.service

import android.app.ActivityManager
import android.content.Context
import android.os.Process
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.google.ai.edge.litertlm.Backend
import com.google.ai.edge.litertlm.Contents
import com.google.ai.edge.litertlm.ConversationConfig
import com.google.ai.edge.litertlm.Engine
import com.google.ai.edge.litertlm.EngineConfig
import com.google.ai.edge.litertlm.Message
import com.google.ai.edge.litertlm.SamplerConfig
import com.lormusic.app.data.NotThere
import com.lormusic.app.data.Part
import com.lormusic.app.data.fetch
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/**
 * Gemma 4 E2B by Google, the language model which leads the radio on the phone itself: nothing of what it is asked leaves it. It is too large for the app and is loaded when the listener turns it on.
 */
object Gemma {
    /** Made smaller by tools/gemma: the words of other languages, sight and hearing are left out. Then the whole model of Google, for as long as the small one is not there. */
    private val small = Part("gemma-1.litertlm", "https://huggingface.co/Tyare/akehook-gemma-4-e2b/resolve/main/gemma-4-E2B-akehook.litertlm", 993_853_440L, "8bb873850c5e753c278719412e9b3e3ea4a9e873056a48937cb27ad8d865dd14")
    private val whole = Part("gemma-0.litertlm", "https://huggingface.co/litert-community/gemma-4-E2B-it-litert-lm/resolve/c6a1202a829ddd234650c1adaebfa7215c935c8b/gemma-4-E2B-it.litertlm", 2_481_831_936L, "3bbd6af6e175fec302cf1a0ebbbf13a0dd15a446215e20abec980042d9f27415")
    private val parts = listOf(small, whole)
    /** What the engine writes beside the model, once: with it the weights need not be kept in the memory. */
    private const val BESIDE = 720_000_000L

    enum class State { OFF, LOADING, READY, FAILED, /** Not enough space. */ FULL, /** The phone has given up on it twice. */ TOO_MUCH }
    var state by mutableStateOf(State.OFF); private set
    var loaded by mutableStateOf(0f); private set
    /** How much has to be loaded, and how much space is needed then. */
    var megabytes by mutableStateOf(0); private set
    val space get() = megabytes + (BESIDE / 1_000_000).toInt()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var loading: Job? = null
    private var idle: Job? = null
    private val one = Mutex()
    private var engine: Engine? = null
    private var failed = 0L

    private fun prefs(context: Context) = context.getSharedPreferences("gemma", Context.MODE_PRIVATE)
    private fun folder(context: Context) = File(context.noBackupFilesDir, "gemma")
    private fun here(context: Context) = parts.firstOrNull { File(folder(context), it.name).length() == it.size }
    fun enabled(context: Context) = prefs(context).getBoolean("enabled", false)

    /** Only 64-bit ARM, and from 6 GB of memory: the model takes about one while it works. */
    fun possible(context: Context) = Process.is64Bit() && android.os.Build.SUPPORTED_ABIS.firstOrNull() == "arm64-v8a" && ActivityManager.MemoryInfo().also { context.getSystemService(ActivityManager::class.java).getMemoryInfo(it) }.totalMem > 5_000_000_000L

    /** Whether it can be asked now. */
    fun ready(context: Context): Boolean { if (state == State.OFF) refresh(context); return state == State.READY }

    fun refresh(context: Context) {
        if (state == State.LOADING) return
        state = if (!enabled(context) || !possible(context)) State.OFF else if (prefs(context).getInt("opening", 0) >= 2 && engine == null) State.TOO_MUCH else if (here(context) != null) State.READY else State.FAILED
    }

    /** Asks which of the two can be had, for the number of megabytes. */
    suspend fun look(context: Context) = withContext(Dispatchers.IO) {
        val there = here(context) ?: if (code(small) in 200..299) small else whole
        megabytes = (there.size / 1_000_000).toInt()
    }
    private fun code(part: Part) = runCatching { (URL(part.url).openConnection() as HttpURLConnection).run { requestMethod = "HEAD"; connectTimeout = 8000; readTimeout = 8000; try { responseCode } finally { disconnect() } } }.getOrDefault(0)

    /** Off also frees the space. */
    fun enable(context: Context, on: Boolean) {
        val app = context.applicationContext
        prefs(app).edit().putBoolean("enabled", on).remove("opening").apply()
        loading?.cancel()
        if (!on) { state = State.OFF; scope.launch { one.withLock { close(); folder(app).listFiles()?.forEach { it.delete() } } }; return }
        if (here(app) != null) { state = State.READY; return }
        state = State.LOADING; loaded = 0f
        loading = scope.launch {
            var end = State.FAILED
            try {
                one.withLock {
                    folder(app).mkdirs()
                    for (part in parts) {
                        val target = File(folder(app), part.name); megabytes = (part.size / 1_000_000).toInt()
                        if (part === small && code(small).let { it in 400..499 }) continue
                        if (folder(app).usableSpace < part.size - File(target.path + ".part").length() + BESIDE + 300_000_000L) { end = State.FULL; break }
                        try { fetch(target, part) { loaded = it / part.size.toFloat() } } catch (e: NotThere) { if (part === small && e.code in 400..499) continue; throw e }
                        end = State.READY; break
                    }
                }
            } catch (e: CancellationException) { throw e } catch (e: Exception) { android.util.Log.w("Radio", "Gemma did not come", e) }
            currentCoroutineContext().ensureActive()
            state = end
        }
    }

    private fun close() { engine?.let { runCatching { it.close() } }; engine = null }

    /**
     * One question. @param examples pairs of a question and a good answer: they show it more than any rule.
     * @param heat how freely it chooses its words. @return null when it is not there, or not ready after [wait] milliseconds.
     */
    internal suspend fun ask(context: Context, system: String, question: String, examples: List<Pair<String, String>> = emptyList(), heat: Double = .7, tokens: Int = 110, wait: Long = 20_000): String? {
        // Whoever has just failed is not asked again at once.
        if (!ready(context) || System.currentTimeMillis() - failed < 60_000) return null
        val app = context.applicationContext
        return try {
            withTimeoutOrNull(wait) { one.withLock { withContext(Dispatchers.IO) { answer(app, system, question, examples, heat, tokens) } } }
        } catch (e: CancellationException) { throw e } catch (e: Throwable) { failed = System.currentTimeMillis(); prefs(app).edit().remove("opening").apply(); android.util.Log.w("Radio", "Gemma does not answer", e); null }
            .also { idle?.cancel(); idle = scope.launch { delay(150_000); one.withLock { close() } } }
    }

    private suspend fun answer(app: Context, system: String, question: String, examples: List<Pair<String, String>>, heat: Double, tokens: Int): String? {
        idle?.cancel()
        val file = here(app)?.let { File(folder(app), it.name) } ?: return null
        val memory = ActivityManager.MemoryInfo().also { app.getSystemService(ActivityManager::class.java).getMemoryInfo(it) }
        if (engine == null && (memory.lowMemory || memory.availMem - memory.threshold < 700_000_000L)) return null
        // Should the system end the app while the model is opened, that is known at the next start.
        val first = engine == null; if (first) prefs(app).run { edit().putInt("opening", getInt("opening", 0) + 1).commit() }
        val mind = engine ?: Engine(EngineConfig(modelPath = file.path, backend = Backend.CPU(), maxNumTokens = 2048, cacheDir = folder(app).path)).also { try { it.initialize() } catch (e: Throwable) { runCatching { it.close() }; throw e }; engine = it }
        val talk = mind.createConversation(ConversationConfig(systemInstruction = Contents.of(system), initialMessages = examples.flatMap { (q, a) -> listOf(Message.user(Contents.of(q)), Message.model(Contents.of(a))) }, samplerConfig = SamplerConfig(topK = 40, topP = .92, temperature = heat, seed = kotlin.random.Random.nextInt(1, Int.MAX_VALUE))))
        val said = StringBuilder()
        // The call does not hear of a cancellation by itself, and the conversation may only be closed once it is over.
        val job = scope.async { runCatching { talk.sendMessage(question, maxOutputToken = tokens).toString() } }
        try { job.await().getOrThrow().let(said::append) } catch (e: CancellationException) { runCatching { talk.cancelProcess() }; withContext(NonCancellable) { job.join() }; throw e } finally { if (job.isCompleted) runCatching { talk.close() } }
        if (first) prefs(app).edit().remove("opening").apply()
        return said.toString().trim().ifEmpty { null }
    }
}
