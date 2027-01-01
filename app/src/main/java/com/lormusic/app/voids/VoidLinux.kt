package com.lormusic.app.voids

import android.content.Context
import android.net.ConnectivityManager
import android.net.LinkProperties
import android.net.Network
import android.os.Build
import android.system.Os
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.io.EOFException
import java.io.File
import java.io.InputStream
import java.net.InetSocketAddress
import java.net.PasswordAuthentication
import java.net.Proxy
import java.net.ProxySelector
import java.net.SocketAddress
import java.net.URI
import java.security.SecureRandom
import java.util.concurrent.TimeUnit
import java.util.zip.GZIPInputStream
import kotlin.concurrent.thread

/**
 * Void Linux inside the app. Nobody needs root for it: proot stands between the programs of Void and the kernel of the phone and shows them a folder of
 * the app as their whole world. In there runs the server of AkeHook (the folder `void/server`), and what the app wants from the network goes through it.
 * As long as the container is not there, or when it cannot be there, the app reaches the network by itself.
 */
internal object VoidLinux {
    sealed interface State {
        data object Off : State
        /** @property part how much of the image lies in its place, 0 to 1. */
        data class Unpacking(val part: Float) : State
        data object Starting : State
        data class On(val port: Int) : State
        data class Failed(val why: String) : State
    }

    private const val TAG = "VoidLinux"
    /** With another image this is another number: then it is unpacked anew. */
    private const val IMAGE = 1
    const val USER = "akehook"

    /** What the server tells about the container, or null. Not for the main thread. */
    fun tells(): org.json.JSONObject? = runCatching {
        val c = java.net.URL("http://127.0.0.1:${port.also { check(it != 0) }}/api/system").openConnection(Proxy.NO_PROXY) as java.net.HttpURLConnection; c.connectTimeout = 2000; c.readTimeout = 8000; c.setRequestProperty("X-AkeHook", word)
        try { org.json.JSONObject(c.inputStream.bufferedReader().use { it.readText() }) } finally { c.disconnect() }
    }.getOrNull()

    var state by mutableStateOf<State>(State.Off)
        private set
    /** Only the app knows it. Whoever else on the phone finds the port gets nothing. */
    val word: String = ByteArray(24).also { SecureRandom().nextBytes(it) }.joinToString("") { "%02x".format(it) }
    @Volatile var port = 0; private set
    @Volatile private var process: Process? = null
    @Volatile private var wanted = false
    private var runner: Thread? = null
    private var network: ConnectivityManager.NetworkCallback? = null

    private fun prefs(context: Context) = context.getSharedPreferences("void", Context.MODE_PRIVATE)
    fun isWanted(context: Context) = prefs(context).getBoolean("on", true)

    fun abi(): String? = Build.SUPPORTED_ABIS.firstOrNull { it in setOf("arm64-v8a", "x86_64") }
    private fun image(context: Context): String? = abi()?.let { "void/$it.bin" }?.takeIf { f -> runCatching { context.assets.open(f).close() }.isSuccess }
    /** Whether there is an image for this phone. */
    fun fits(context: Context) = image(context) != null && File(context.applicationInfo.nativeLibraryDir, "libproot.so").exists()
    fun root(context: Context) = File(context.filesDir, "void")

    fun set(context: Context, on: Boolean) { prefs(context).edit().putBoolean("on", on).apply(); if (on) start(context) else stop() }

    @Synchronized fun start(context: Context) {
        val app = context.applicationContext
        if (wanted || !isWanted(app)) return
        if (!fits(app)) { state = State.Failed("no image for ${Build.SUPPORTED_ABIS.firstOrNull()}"); return }
        wanted = true; Way.take(); watchNetwork(app)
        runner = thread(name = "void") {
            var failed = 0
            while (wanted && failed < 4) {
                val began = System.currentTimeMillis()
                val why = runCatching { unpack(app); if (wanted) run(app) else "stopped" }.getOrElse { Log.w(TAG, "The container does not run", it); it.message ?: it.javaClass.simpleName }
                port = 0; process = null
                if (!wanted) break
                // What ran for a while and then broke gets a new chance; what never runs is left alone.
                if (System.currentTimeMillis() - began > 60_000) failed = 0
                failed++; state = State.Failed(why); Log.w(TAG, "The container has ended: $why")
                runCatching { Thread.sleep(800L * failed * failed) }
            }
            if (!wanted) state = State.Off
        }
    }

    @Synchronized fun stop() { wanted = false; port = 0; process?.let { p -> runCatching { p.outputStream.close() }; thread { if (!p.waitFor(2, TimeUnit.SECONDS)) p.destroyForcibly() } }; runner?.interrupt(); runner = null; state = State.Off }

    private fun unpack(context: Context) {
        val root = root(context); val mark = File(root, ".akehook"); val stamp = "$IMAGE ${abi()} ${context.packageManager.getPackageInfo(context.packageName, 0).lastUpdateTime}"
        if (mark.exists() && mark.readText() == stamp) return
        state = State.Unpacking(0f)
        // What somebody has installed or written there stays; the files of the image are written over.
        val file = image(context)!!; val whole = context.assets.open(file).use { it.available() }.coerceAtLeast(1)
        context.assets.open(file).use { raw -> val counted = Counted(raw) { state = State.Unpacking((it.toFloat() / whole).coerceAtMost(1f)) }; Tar.unpack(GZIPInputStream(counted, 1 shl 16), root) { !wanted } }
        for (d in listOf("dev", "proc", "sys", "tmp", "root", "run")) File(root, d).mkdirs()
        if (!wanted) return
        mark.writeText(stamp)
    }

    private fun run(context: Context): String {
        state = State.Starting
        val root = root(context); val libs = context.applicationInfo.nativeLibraryDir; val tmp = File(context.cacheDir, "proot").apply { mkdirs() }; writeNames(context)
        val builder = ProcessBuilder(listOf("$libs/libproot.so", "--kill-on-exit", "--link2symlink", "-0", "-r", root.path, "-b", "/dev", "-b", "/proc", "-b", "/sys", "-w", "/root", "/usr/bin/akehook-server"))
        builder.environment().apply {
            clear(); put("PROOT_LOADER", "$libs/libprootloader.so"); put("PROOT_TMP_DIR", tmp.path); put("PATH", "/usr/local/bin:/usr/bin:/bin:/usr/sbin:/sbin"); put("HOME", "/root"); put("LANG", "C.UTF-8"); put("TERM", "dumb"); put("TMPDIR", "/tmp"); put("AKEHOOK_WORD", word)
        }
        val p = builder.start(); process = p; val said = StringBuilder()
        thread(name = "void-errors") { runCatching { p.errorStream.bufferedReader().forEachLine { l -> Log.w(TAG, l); synchronized(said) { if (said.length < 600) said.append(l).append('\n') } } } }
        val lines = p.inputStream.bufferedReader()
        while (true) {
            val line = lines.readLine() ?: break
            val n = line.removePrefix("READY ").toIntOrNull()?.takeIf { line.startsWith("READY ") } ?: continue
            port = n; state = State.On(n); Log.i(TAG, "Void Linux is there, port $n")
        }
        val code = p.waitFor(); return synchronized(said) { said.lines().lastOrNull { it.isNotBlank() } } ?: "code $code"
    }

    // ---- the names of the network: Android tells them to its own programs in another way, so they are written down for Void

    private fun watchNetwork(context: Context) {
        if (network != null) return
        val manager = context.getSystemService(ConnectivityManager::class.java) ?: return
        network = object : ConnectivityManager.NetworkCallback() { override fun onLinkPropertiesChanged(network: Network, link: LinkProperties) { thread { writeNames(context) } } }.also { runCatching { manager.registerDefaultNetworkCallback(it) } }
    }
    private fun writeNames(context: Context) = runCatching {
        val manager = context.getSystemService(ConnectivityManager::class.java); val link = manager.getLinkProperties(manager.activeNetwork)
        val own = link?.dnsServers.orEmpty().mapNotNull { it.hostAddress }.filter { '%' !in it }
        val text = (own + listOf("1.1.1.1", "8.8.8.8")).distinct().take(3).joinToString("") { "nameserver $it\n" } + "options timeout:3 attempts:2\n"
        val file = File(root(context), "etc/resolv.conf"); if (file.parentFile?.isDirectory == true && runCatching { file.readText() }.getOrNull() != text) { val new = File(file.path + ".new"); new.writeText(text); Os.rename(new.path, file.path) }
    }

    /** Sends everything that is for the network into the container. */
    private object Way : ProxySelector() {
        private var before: ProxySelector? = null
        private var taken = false
        @Synchronized fun take() {
            if (taken) return; taken = true; before = getDefault(); setDefault(this)
            java.net.Authenticator.setDefault(object : java.net.Authenticator() {
                override fun getPasswordAuthentication(): PasswordAuthentication? = if (requestorType == RequestorType.PROXY && requestingPort == port && port != 0) PasswordAuthentication(USER, word.toCharArray()) else null
            })
        }
        /** The container first. When it cannot reach a place the phone itself tries: a song shall not stop because of it. */
        override fun select(uri: URI?): List<Proxy> {
            val p = port; val host = uri?.host.orEmpty().trim('[', ']'); val old = { before?.select(uri)?.takeIf { it.isNotEmpty() } ?: listOf(Proxy.NO_PROXY) }
            if (uri == null) throw IllegalArgumentException("no address")
            return if (p == 0 || host == "localhost" || host.startsWith("127.") || host == "::1" || uri.scheme !in setOf("http", "https")) old() else listOf(Proxy(Proxy.Type.HTTP, InetSocketAddress.createUnresolved("127.0.0.1", p).let { InetSocketAddress(java.net.InetAddress.getByAddress(byteArrayOf(127, 0, 0, 1)), it.port) })) + old()
        }
        override fun connectFailed(uri: URI?, address: SocketAddress?, error: java.io.IOException?) { if (error != null) Log.w(TAG, "Not through the container: ${uri?.host}: ${error.message}") }
    }
}

private class Counted(private val from: InputStream, private val tell: (Long) -> Unit) : InputStream() {
    private var n = 0L; private var told = 0L
    private fun add(k: Int): Int { if (k > 0) { n += k; if (n - told > 200_000) { told = n; tell(n) } }; return k }
    override fun read(): Int = from.read().also { if (it >= 0) add(1) }
    override fun read(b: ByteArray, off: Int, len: Int): Int = add(from.read(b, off, len))
    override fun close() = from.close()
}

/** As much of tar as the image needs. Nothing is written outside of the folder. */
internal object Tar {
    fun unpack(input: InputStream, to: File, stop: () -> Boolean = { false }) {
        val root = to.canonicalFile; root.mkdirs(); val head = ByteArray(512); val buffer = ByteArray(1 shl 16); var longName: String? = null; var longLink: String? = null
        fun full(b: ByteArray, n: Int): Boolean { var at = 0; while (at < n) { val k = input.read(b, at, n - at); if (k < 0) return if (at == 0) false else throw EOFException(); at += k }; return true }
        fun text(from: Int, n: Int): String { var e = from; while (e < from + n && head[e] != 0.toByte()) e++; return String(head, from, e - from, Charsets.UTF_8) }
        fun number(from: Int, n: Int): Long = if (head[from].toInt() and 0x80 != 0) (1 until n).fold((head[from].toLong() and 0x7f)) { a, i -> a shl 8 or (head[from + i].toLong() and 0xff) } else text(from, n).trim().ifEmpty { "0" }.toLong(8)
        fun skip(n: Long) { var left = n; while (left > 0) { val k = input.read(buffer, 0, minOf(left, buffer.size.toLong()).toInt()); if (k < 0) throw EOFException(); left -= k } }
        while (!stop() && full(head, 512)) {
            if (head.all { it == 0.toByte() }) break
            val size = number(124, 12); val kind = head[156].toInt().toChar(); val pad = (512 - size % 512) % 512
            if (kind == 'x' || kind == 'L' || kind == 'K') {
                val b = ByteArray(size.toInt().coerceAtMost(1 shl 20)); full(b, b.size); skip(size - b.size + pad); val s = String(b, Charsets.UTF_8)
                if (kind == 'L') longName = s.trimEnd('\u0000') else if (kind == 'K') longLink = s.trimEnd('\u0000')
                else { var at = 0; while (at < b.size) { val space = (at until b.size).firstOrNull { b[it] == ' '.code.toByte() } ?: break; val n = String(b, at, space - at).toIntOrNull() ?: break; val line = String(b, space + 1, n - (space - at) - 2, Charsets.UTF_8); when (line.substringBefore('=')) { "path" -> longName = line.substringAfter('='); "linkpath" -> longLink = line.substringAfter('=') }; at += n } }
                continue
            }
            val prefix = if (text(257, 5) == "ustar") text(345, 155) else ""; val name = (longName ?: if (prefix.isEmpty()) text(0, 100) else "$prefix/${text(0, 100)}").trim('/'); val link = longLink ?: text(157, 100); longName = null; longLink = null
            val parts = name.split('/').filter { it.isNotEmpty() && it != "." }; if (parts.isEmpty() || ".." in parts) { skip(size + pad); continue }
            // The folder above may be a link of the image, like /bin; it has to lead to a place inside.
            val above = File(root, parts.dropLast(1).joinToString("/")); above.mkdirs(); if (!above.canonicalPath.let { it == root.path || it.startsWith(root.path + "/") }) { skip(size + pad); continue }
            val file = File(above, parts.last()); val mode = (number(100, 8).toInt() and 0b111_111_111) or 0b110_000_000; val old = runCatching { Os.lstat(file.path) }.getOrNull()
            when (kind) {
                '5' -> { if (old != null && !android.system.OsConstants.S_ISDIR(old.st_mode)) file.delete(); file.mkdirs(); Os.chmod(file.path, mode or 0b001_000_000) }
                '2' -> { if (old != null) { if (android.system.OsConstants.S_ISDIR(old.st_mode)) continue; file.delete() }; Os.symlink(link, file.path) }
                '0', '\u0000' -> { if (old != null) file.delete(); file.outputStream().use { o -> var left = size; while (left > 0) { val k = input.read(buffer, 0, minOf(left, buffer.size.toLong()).toInt()); if (k < 0) throw EOFException(); o.write(buffer, 0, k); left -= k } }; Os.chmod(file.path, mode); skip(pad); continue }
            }
            skip(size + pad)
        }
    }
}
