package com.lormusic.app.browser

import android.content.Context
import android.graphics.Bitmap
import android.os.Build
import android.util.Log
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.webkit.WebView
import com.lormusic.app.voids.VoidLinux
import org.json.JSONObject
import org.wpewebkit.wpeview.WPEChromeClient
import org.wpewebkit.wpeview.WPEJsPromptResult
import org.wpewebkit.wpeview.WPEView
import org.wpewebkit.wpeview.WPEViewClient

/** A page, whoever draws it: WebKit, the engine of Safari, or the web view of the phone. */
internal interface Web {
    val view: View
    /** For a page which is not the phone's own web view: what only that one can do is not there. */
    val system: WebView? get() = null
    fun load(url: String); fun back(); fun forward(); fun canBack(): Boolean; fun canForward(): Boolean; fun reload(); fun stop()
    fun js(code: String, said: ((String?) -> Unit)? = null)
    /** Looks for [text] and tells which of how many is shown. */
    fun find(text: String, tell: (Int, Int) -> Unit); fun next(ahead: Boolean); fun clear()
    fun zoom(): Int; fun zoom(to: Int); fun desktop(on: Boolean)
    /** A small picture of what is seen, for the list of tabs. */
    fun picture(then: (Bitmap) -> Unit)
    fun close()
}

/** The web view of the phone. */
internal class PhoneWeb(private val web: WebView) : Web {
    override val view get() = web
    override val system get() = web
    override fun load(url: String) = web.loadUrl(url)
    override fun back() = web.goBack()
    override fun forward() = web.goForward()
    override fun canBack() = web.canGoBack()
    override fun canForward() = web.canGoForward()
    override fun reload() = web.reload()
    override fun stop() = web.stopLoading()
    override fun js(code: String, said: ((String?) -> Unit)?) = web.evaluateJavascript(code, said?.let { s -> android.webkit.ValueCallback { s(it) } })
    override fun find(text: String, tell: (Int, Int) -> Unit) { web.setFindListener { n, all, _ -> tell(if (all == 0) 0 else n + 1, all) }; web.findAllAsync(text) }
    override fun next(ahead: Boolean) = web.findNext(ahead)
    override fun clear() = web.clearMatches()
    override fun zoom() = web.settings.textZoom
    override fun zoom(to: Int) { web.settings.textZoom = to }
    private var phone: String? = null
    override fun desktop(on: Boolean) { web.settings.userAgentString = if (on) web.settings.userAgentString.also { phone = it }.replace(Regex("\\(Linux; Android[^)]*\\)"), "(X11; Linux x86_64)").replace(" Mobile", "") else phone; web.reload() }
    override fun picture(then: (Bitmap) -> Unit) { if (web.width < 1 || web.height < 1) return; val k = 360f / web.width; runCatching { Bitmap.createBitmap(360, (web.height * k).toInt().coerceIn(1, 900), Bitmap.Config.RGB_565).also { b -> android.graphics.Canvas(b).apply { scale(k, k); translate(-web.scrollX.toFloat(), -web.scrollY.toFloat()); web.draw(this) } } }.onSuccess(then) }
    override fun close() { (web.parent as? ViewGroup)?.removeView(web); web.destroy() }
}

/** WebKit for Android, the port WPE. It is there from Android 12 on, on phones with 64 bits. */
internal object WebKit {
    /** It could not be opened once: then it is left alone until the app starts anew. */
    @Volatile var broken = false
    private var loaded = false
    fun fits() = Build.VERSION.SDK_INT >= 31 && Build.SUPPORTED_ABIS.firstOrNull() in setOf("arm64-v8a", "x86_64")
    private fun prefs(context: Context) = context.getSharedPreferences("browser", Context.MODE_PRIVATE)
    fun isOn(context: Context) = prefs(context).getBoolean("webkit", true)
    fun set(context: Context, on: Boolean) = prefs(context).edit().putBoolean("webkit", on).apply()

    /** Loads the engine when it is needed for the first time: 113 megabytes are not read for nothing. */
    @Synchronized fun ready(context: Context): Boolean {
        if (!fits() || broken || !isOn(context)) return false
        // WPE would also follow the activities, but it keeps a reference which is gone a moment later. Nothing here needs it.
        if (!loaded) runCatching { System.loadLibrary("WPEAndroidRuntime"); check(KitProxy.repair()) { "not the library it was written for" }; loaded = true }.onFailure { Log.w("WebKit", "It cannot be loaded", it); broken = true }
        return loaded
    }
    /** A page drawn by WebKit, or null when this phone cannot have it or the listener has switched it off. */
    fun page(context: Context): KitWeb? = if (ready(context)) runCatching { KitWeb(context) }.onFailure { Log.w("WebKit", "No page", it); broken = true }.getOrNull() else null
    /** In a process of WebKit itself: [LorMusicApp] has nothing to do there but this. */
    fun serves(process: String): Boolean {
        val kind = process.substringAfter(':', "").trimEnd { it.isDigit() }
        val libraries = when (kind) { "WPEWebProcess" -> listOf("gstreamer-1.0", "WPEAndroidService"); "WPENetworkProcess" -> listOf("WPEAndroidService"); else -> return false }
        libraries.forEach(System::loadLibrary); return true
    }
}

/** A page of WebKit. What its Android side does not offer, like the search on a page, is done by a script in the page. */
internal class KitWeb(context: Context) : Web {
    private val web = WPEView(context)
    override val view: View get() = web
    var started: (String) -> Unit = {}; var finished: (String) -> Unit = {}; var moved: () -> Unit = {}; var progress: (Int) -> Unit = {}; var titled: (String) -> Unit = {}
    /** What a page says to the app: the name and the text. */
    var says: (String, String) -> Unit = { _, _ -> }
    private val ua = "Mozilla/5.0 (iPhone; CPU iPhone OS 18_7 like Mac OS X) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/26.0 Mobile/15E148 Safari/604.1"
    private var size = 100

    init {
        web.layoutParams = ViewGroup.LayoutParams(-1, -1); web.isFocusableInTouchMode = true; KitProxy.count(1)
        web.settings.setUserAgentString(ua)
        web.setWPEViewClient(object : WPEViewClient() {
            override fun onPageStarted(view: WPEView, url: String) { started(url); moved() }
            override fun onPageFinished(view: WPEView, url: String) { if (size != 100) zoom(size); finished(url); moved() }
        })
        web.setWPEChromeClient(object : WPEChromeClient {
            override fun onProgressChanged(view: WPEView, progress: Int) { this@KitWeb.progress(progress); moved() }
            override fun onReceivedTitle(view: WPEView, title: String) = titled(title)
            // A page cannot call Java here, but it can ask a question. Nobody sees it.
            override fun onJsPrompt(view: WPEView, url: String, message: String, default: String, result: WPEJsPromptResult): Boolean {
                if (!message.startsWith("akehook:")) return false
                says(message.removePrefix("akehook:"), default); result.cancel(); return true
            }
        })
    }
    private var way = -1
    /** Through the container when it is there, else straight. */
    fun route() { val port = VoidLinux.port; if (port != way) { way = port; KitProxy.use(port) } }
    override fun load(url: String) { route(); web.loadUrl(url) }
    override fun back() = web.goBack()
    override fun forward() = web.goForward()
    override fun canBack() = web.canGoBack()
    override fun canForward() = web.canGoForward()
    override fun reload() = web.reload()
    override fun stop() = web.stopLoading()
    override fun js(code: String, said: ((String?) -> Unit)?) = web.evaluateJavascript(code) { v -> said?.let { s -> web.post { s(v) } } }
    private var tell: (Int, Int) -> Unit = { _, _ -> }
    override fun find(text: String, tell: (Int, Int) -> Unit) { this.tell = tell; js("$FIND;__akeFind.look(${JSONObject.quote(text)})", ::told) }
    override fun next(ahead: Boolean) = js("window.__akeFind&&__akeFind.step(${if (ahead) 1 else -1})", ::told)
    override fun clear() = js("window.__akeFind&&__akeFind.clear()")
    private fun told(s: String?) { Regex("(\\d+)/(\\d+)").find(s.orEmpty())?.destructured?.let { (n, all) -> tell(n.toInt(), all.toInt()) } }
    override fun zoom() = size
    override fun zoom(to: Int) { size = to; js("document.documentElement.style.webkitTextSizeAdjust='$to%'") }
    override fun desktop(on: Boolean) { web.settings.setUserAgentString(if (on) "Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/26.0 Safari/605.1.15" else ua); web.reload() }
    override fun picture(then: (Bitmap) -> Unit) {
        // WebKit draws on a surface of its own, which has to be copied.
        val from = web.getChildAt(0) as? android.view.SurfaceView ?: return; if (from.width < 1 || !from.holder.surface.isValid) return
        runCatching { val b = Bitmap.createBitmap(360, (from.height * 360f / from.width).toInt().coerceIn(1, 900), Bitmap.Config.ARGB_8888); android.view.PixelCopy.request(from, b, { if (it == android.view.PixelCopy.SUCCESS) then(b) }, android.os.Handler(android.os.Looper.getMainLooper())) }
    }
    private var open = true
    override fun close() { if (!open) return; open = false; (web.parent as? ViewGroup)?.removeView(web); web.destroy(); KitProxy.count(-1) }

    private companion object {
        /** Marks what is found with the means of CSS, so that the page itself is not changed. */
        const val FIND = """window.__akeFind=window.__akeFind||(function(){var all=[],at=0;function show(){if(!window.CSS||!CSS.highlights)return;CSS.highlights.delete('ake');CSS.highlights.delete('akenow');if(all.length){CSS.highlights.set('ake',new Highlight(...all));CSS.highlights.set('akenow',new Highlight(all[at]));var r=all[at].getBoundingClientRect();scrollBy({top:r.top-innerHeight/2,behavior:'smooth'})}}
if(!document.getElementById('ake-find')){var s=document.createElement('style');s.id='ake-find';s.textContent='::highlight(ake){background:#ffe066;color:#000}::highlight(akenow){background:#ff9f0a;color:#000}';document.head.appendChild(s)}
return{look:function(t){all=[];at=0;t=t.toLowerCase();if(t){var w=document.createTreeWalker(document.body,NodeFilter.SHOW_TEXT),n;while((n=w.nextNode())&&all.length<2000){var p=n.parentElement;if(!p||/^(SCRIPT|STYLE|NOSCRIPT)$/.test(p.tagName)||!p.getClientRects().length)continue;var s=n.data.toLowerCase(),i=-1;while((i=s.indexOf(t,i+1))>=0){var r=document.createRange();r.setStart(n,i);r.setEnd(n,i+t.length);all.push(r)}}}show();return this.told()},step:function(d){if(all.length)at=(at+d+all.length)%all.length;show();return this.told()},clear:function(){all=[];show()},told:function(){return(all.length?at+1:0)+'/'+all.length}}})()"""
    }
}

/** What the Android side of WebKit has no way for: a few lines of C speak with its libraries (void/kitproxy.c). Here it is told to go through the container. */
internal object KitProxy {
    private val there by lazy { runCatching { System.loadLibrary("kitproxy"); true }.getOrElse { Log.w("WebKit", "No way to its proxy", it); false } }
    @JvmStatic private external fun set(url: String?): Boolean
    @JvmStatic private external fun mend(): Boolean
    @JvmStatic private external fun pages(more: Int)
    /** Two mistakes of WPE: without this a page keeps one core busy for ever, and its picture can stand still. See void/kitproxy.c. False when it did not work out. */
    fun repair(): Boolean = there && runCatching { mend() }.getOrElse { Log.w("WebKit", "It cannot be mended", it); false }
    /** How many pages are open: one more or one less. */
    fun count(more: Int) { if (there) runCatching { pages(more) } }
    fun use(port: Int) { if (there) runCatching { if (!set(if (port == 0) null else "http://${VoidLinux.USER}:${VoidLinux.word}@127.0.0.1:$port")) Log.w("WebKit", "The proxy was not taken") }.onFailure { Log.w("WebKit", "The proxy was not taken", it) } }
}

/** The same for the web view of the phone, where it can be told. */
internal object Proxied {
    private var told = 0
    fun watch(web: WebView) { val port = VoidLinux.port; if (port != told) tell(port); web.tag = port }
    /** The web view asks for the word of the container as for that of a page. */
    fun answers(handler: android.webkit.HttpAuthHandler, host: String?): Boolean { if (VoidLinux.port == 0 || host?.substringBefore(':') != "127.0.0.1") return false; if (!handler.useHttpAuthUsernamePassword()) return false; handler.proceed(VoidLinux.USER, VoidLinux.word); return true }
    private fun tell(port: Int) = runCatching {
        if (!androidx.webkit.WebViewFeature.isFeatureSupported(androidx.webkit.WebViewFeature.PROXY_OVERRIDE)) return@runCatching
        val c = androidx.webkit.ProxyController.getInstance(); val now = java.util.concurrent.Executor { it.run() }
        if (port == 0) c.clearProxyOverride(now) {} else c.setProxyOverride(androidx.webkit.ProxyConfig.Builder().addProxyRule("http://127.0.0.1:$port").addDirect().addBypassRule("127.0.0.1").addBypassRule("localhost").build(), now) {}
        told = port
    }.onFailure { Log.w("Web", "The web view keeps its own way", it) }
}
