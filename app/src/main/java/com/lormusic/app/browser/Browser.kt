package com.lormusic.app.browser

import android.annotation.SuppressLint
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.SystemClock
import android.view.KeyCharacterMap
import android.view.KeyEvent
import android.view.ViewGroup
import android.view.WindowManager
import android.webkit.*
import androidx.activity.compose.BackHandler
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.DialogWindowProvider
import com.lormusic.app.Haptic
import com.lormusic.app.beta190Text
import com.lormusic.app.haptic
import com.lormusic.app.keyboard.*
import com.lormusic.app.ui.components.FullWindowDialog
import com.lormusic.app.ui.components.IosSpinner
import com.lormusic.app.ui.components.LocalDialogBottomInset
import com.lormusic.app.ui.components.LocalDialogTopInset
import com.lormusic.app.voids.VoidLinux
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.YearMonth

/** What the owner of the browser wants to do with its pages: catch the sign-in, for example. Every method may be called for every tab. */
internal open class PageWatch {
    open fun started(view: WebView, url: String) {}
    open fun finished(view: WebView, url: String) {}
    /** On a thread of the web view. */
    open fun request(view: WebView, request: WebResourceRequest) {}
    /** Before the first page. [load] opens it. */
    open fun prepare(view: WebView, load: () -> Unit) = load()
}

/** Where the bars stand, as in the settings of Safari. */
internal enum class Bars { COMPACT, BOTTOM, TOP }

/** The bars and the bookmarks, kept between two visits. */
internal object BrowserMemory {
    private fun prefs(context: Context) = context.getSharedPreferences("browser", Context.MODE_PRIVATE)
    fun bars(context: Context) = Bars.entries.firstOrNull { it.name == prefs(context).getString("bars", null) } ?: Bars.BOTTOM
    fun bars(context: Context, to: Bars) = prefs(context).edit().putString("bars", to.name).apply()
    fun marks(context: Context): List<Pair<String, String>> = prefs(context).getString("marks", null)?.lines()?.mapNotNull { l -> l.split('\t', limit = 2).takeIf { it.size == 2 }?.let { it[0] to it[1] } }
        ?: listOf("https://music.youtube.com/" to "YouTube Music", "https://soundcloud.com/" to "SoundCloud", "https://music.apple.com/" to "Apple Music", "https://genius.com/" to "Genius")
    fun marks(context: Context, all: List<Pair<String, String>>) = prefs(context).edit().putString("marks", all.joinToString("\n") { "${it.first}\t${it.second.replace(Regex("\\s+"), " ")}" }).apply()
}

/** One page. */
internal class Tab(val start: String) {
    var view by mutableStateOf<Web?>(null); var url by mutableStateOf(start); var title by mutableStateOf(""); var progress by mutableIntStateOf(0); var loading by mutableStateOf(start.isNotEmpty())
    var back by mutableStateOf(false); var forward by mutableStateOf(false); var field by mutableStateOf<Field?>(null); var moment by mutableStateOf<Moment?>(null); var small by mutableStateOf(false); var picture by mutableStateOf<Bitmap?>(null); var tint by mutableStateOf(Color.White); var desktop by mutableStateOf(false)
    /** The process of the page was killed; the page has to be made anew. */
    var dead by mutableStateOf(false)
    /** WebKit has something to show. Before that its surface is black. */
    var drawn by mutableStateOf(false)
    /** Counts the web views which this tab has had. */
    var life by mutableIntStateOf(0)
    fun again() { if (dead) { dead = false; loading = true; life++ } else view?.reload() }
    /** A small picture of the page for the list of tabs. */
    fun shoot() { if (url.isNotEmpty()) view?.picture { picture = it } }
    fun turnDesktop() { val v = view ?: return; desktop = !desktop; v.desktop(desktop) }
    fun look() { view?.let { back = it.canBack(); forward = it.canForward() } }
}

/** Types into the page. Letters which a key of Android can write come as real keys, and those reach frames inside the page as well; the others go through the script. */
private class PageTypist(val tab: Tab) : Typist {
    private val map = KeyCharacterMap.load(KeyCharacterMap.VIRTUAL_KEYBOARD)
    override fun type(text: String) {
        val view = tab.view ?: return; val keys = if (text.length == 1 && text[0].code < 128) map.getEvents(text.toCharArray()) else null
        val phone = view.system; if (keys != null && phone != null) keys.forEach(phone::dispatchKeyEvent) else view.js("window.__ake&&__ake.type(${quoted(text)})")
    }
    /** WebKit does not take the keys of Android, so there the script does what they do. */
    private fun key(code: Int, script: String) { val t = SystemClock.uptimeMillis(); val phone = tab.view?.system; if (phone != null) { phone.dispatchKeyEvent(KeyEvent(t, t, KeyEvent.ACTION_DOWN, code, 0)); phone.dispatchKeyEvent(KeyEvent(t, t, KeyEvent.ACTION_UP, code, 0)) } else tab.view?.js("window.__ake&&__ake.$script") }
    override fun delete() = key(KeyEvent.KEYCODE_DEL, "erase()")
    override fun enter() = key(KeyEvent.KEYCODE_ENTER, "enter()")
    override fun move(by: Int) = repeat(kotlin.math.abs(by)) { if (by < 0) key(KeyEvent.KEYCODE_DPAD_LEFT, "move(-1)") else key(KeyEvent.KEYCODE_DPAD_RIGHT, "move(1)") }
    override fun before() = tab.field?.before.orEmpty()
}

private class Bridge(private val tab: Tab) {
    @JavascriptInterface fun field(json: String) { val f = Field.read(json.take(2000)); tab.view?.view?.post { tab.field = f } }
    @JavascriptInterface fun moment(json: String) { val m = Moment.read(json.take(500)); tab.view?.view?.post { tab.moment = m } }
}

/**
 * A browser which looks like Safari of iOS 27, over the whole screen.
 * @param title says what it is open for. @param kit the pages may be drawn by WebKit; a sign-in needs the web view of the phone, whose cookies and requests can be read. @param done the button for somebody who has signed in and sees that nothing happens, or null.
 */
@Composable
internal fun SafariBrowser(start: String, watch: PageWatch, close: () -> Unit, title: String = "", kit: Boolean = false, done: ((WebView) -> Unit)? = null) {
    val context = LocalContext.current; val tabs = remember { mutableStateListOf(Tab(start)) }; var at by remember { mutableIntStateOf(0) }; val tab = tabs[at.coerceIn(tabs.indices)]
    var bars by remember { mutableStateOf(BrowserMemory.bars(context)) }; var over by remember { mutableStateOf<Over?>(null) }; var writing by remember { mutableStateOf(false) }; var find by remember { mutableStateOf<String?>(null) }; var system by remember { mutableStateOf(false) }
    DisposableEffect(Unit) { onDispose { tabs.forEach { t -> t.view?.let { runCatching { it.stop(); it.close() } }; t.view = null } } }
    fun closeTab(t: Tab) { t.view?.let { runCatching { it.stop(); it.close() } }; t.view = null; if (tabs.size == 1) close() else { val i = tabs.indexOf(t); tabs.remove(t); if (at >= i && at > 0) at-- } }
    val open: (Tab) -> Unit = { tabs += it; at = tabs.lastIndex; over = null }
    fun go(text: String) { writing = false; if (text.isNotBlank()) { val to = addressOf(text); tab.url = to; tab.loading = true; tab.view?.load(to) } }
    FullWindowDialog(onDismissRequest = close, whole = true) {
        val c = card(); val window = (LocalView.current.parent as? DialogWindowProvider)?.window; val ours = Keyboard.fits(context) && !system
        // The page may not call the keyboard of the phone while there is one here.
        LaunchedEffect(window, ours) { if (ours) window?.addFlags(WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM) else window?.clearFlags(WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM) }
        LaunchedEffect(tab.field == null) { if (tab.field == null) system = false }
        BackHandler { when { over != null -> over = null; writing -> writing = false; find != null -> { find = null; tab.view?.clear() }; tab.moment != null -> tab.moment = null; tab.field != null && ours -> tab.view?.js("window.__ake&&__ake.done()"); tab.view?.canBack() == true -> tab.view?.back(); tabs.size > 1 -> closeTab(tab); else -> close() } }
        val top = LocalDialogTopInset.current; val bottom = LocalDialogBottomInset.current; val field = tab.field; val keys = field != null && ours && !writing && over == null && tab.moment == null
        LaunchedEffect(keys) { if (keys) { delay(260); tab.view?.js("window.__ake&&__ake.show()") } }
        Box(Modifier.fillMaxSize().background(if (tab.start.isEmpty() && tab.url.isEmpty()) c.back else tab.tint)) {
            Column(Modifier.fillMaxSize()) {
                Spacer(Modifier.height(top)); if (bars == Bars.TOP) AnimatedVisibility(!tab.small && !keys) { Spacer(Modifier.height(56.dp)) }
                Box(Modifier.weight(1f).fillMaxWidth()) {
                    for (t in tabs) key(t, t.life) { Page(t, t === tab, watch, kit) }
                    if (tab.url.isEmpty()) StartPage(c, bars) { go(it) }
                }
                AnimatedVisibility(keys, enter = expandVertically(spring(.95f, 520f), Alignment.Top), exit = shrinkVertically(spring(.95f, 700f), Alignment.Top)) {
                    var last by remember { mutableStateOf(field) }; if (field != null) last = field; val f = last ?: return@AnimatedVisibility; val typist = remember(tab) { PageTypist(tab) }; val kind = kindOf(f)
                    Column(Modifier.background(tab.tint)) {
                        Accessory(f, c, { tab.view?.js("window.__ake&&__ake.step($it)") }, { tab.view?.js("window.__ake&&__ake.done()") }) { system = true; tab.view?.view?.let { v -> v.postDelayed({ v.context.getSystemService(android.view.inputmethod.InputMethodManager::class.java)?.showSoftInput(v, 0) }, 120) } }
                        IosKeyboard(kind, when (f.hint) { "search" -> Enter.SEARCH; "next" -> Enter.NEXT; "done" -> Enter.DONE; "go", "send" -> Enter.GO; else -> if (f.many) Enter.RETURN else if (kind == Kind.SEARCH) Enter.SEARCH else Enter.GO }, typist, c.night, loud = true, passwords = kind == Kind.PASSWORD, mic = rememberDictation { typist.type(it) }, bottom = bottom,
                            system = { system = true; tab.view?.view?.let { v -> v.postDelayed({ v.context.getSystemService(android.view.inputmethod.InputMethodManager::class.java)?.showSoftInput(v, 0) }, 120) } })
                    }
                }
            }
            // A little of the page is always seen under the bars, so its end is reached with a drag.
            if (!keys) Chrome(tab, bars, c, tabs.size, top, bottom, title, { if (tab.view?.canBack() == true) tab.view?.back() else if (tabs.size > 1) closeTab(tab) else close() }, { over = it }, { writing = true })
            else SitePill(siteOf(tab.url), c, Modifier.align(Alignment.TopCenter).padding(top = top + 4.dp)) { tab.view?.js("window.__ake&&__ake.done()") }
            if (writing) AddressLine(tab.url, c, { writing = false }, ::go)
            find?.let { text -> FindLine(text, tab, c, { find = it }) { find = null; tab.view?.clear() } }
            Veil(over != null) { over = null }
            AnimatedContent(over, Modifier.fillMaxSize(), transitionSpec = { (slideInVertically(spring(.9f, 420f)) { it / 3 } + fadeIn(tween(160))).togetherWith(slideOutVertically(tween(220)) { it / 3 } + fadeOut(tween(160))) }, contentAlignment = Alignment.BottomCenter, label = "over") { o -> Box(Modifier.fillMaxSize(), Alignment.BottomCenter) { when (o) {
                Over.SHARE -> ShareSheet(tab, c, bottom, { over = null }, { find = "" })
                Over.MENU -> PageMenu(tab, c, bars, bottom, { bars = it; BrowserMemory.bars(context, it) }, { over = null }, close, done?.let { d -> { over = null; tab.view?.system?.let(d) } })
                Over.BOOKS -> Books(tab, c, bottom, { over = null }) { over = null; go(it) }
                Over.TABS -> Tabs(tabs, tab, c, top, bottom, { at = tabs.indexOf(it); over = null }, ::closeTab, { open(Tab("")) }) { over = null }
                null -> {}
            } } }
            tab.moment?.let { m -> Box(Modifier.fillMaxSize().background(Color(0x40000000)).pointerInput(Unit) { detectTapGestures { tab.moment = null } }.padding(24.dp), Alignment.Center) { Box(Modifier.pointerInput(Unit) { detectTapGestures { } }) { MomentCard(m) { v -> tab.moment = null; tab.view?.js("window.__ake&&__ake.set(${quoted(v)})") } } } }
        }
    }
}
private enum class Over { SHARE, MENU, BOOKS, TABS }

@Composable
private fun MomentCard(m: Moment, set: (String) -> Unit) {
    fun day(s: String) = runCatching { LocalDate.parse(s.take(10)) }.getOrNull()
    val zero = { set("") }
    when (m.type) {
        "time" -> { val t = runCatching { LocalTime.parse(m.value) }.getOrNull() ?: LocalTime.of(10, 0); WheelCard(listOf(List(24) { "%02d".format(it) }, List(60) { "%02d".format(it) }), listOf(t.hour, t.minute), listOf(beta190Text("Часы", "Hours", "Години", "Stunden", "Godziny"), beta190Text("Минуты", "Minutes", "Хвилини", "Minuten", "Minuty")), zero, { set("%02d:%02d".format(it[0], it[1])) }) }
        "month" -> { val y = runCatching { YearMonth.parse(m.value) }.getOrNull(); DateCard(y?.atDay(1), null, false, day(m.min + "-01"), runCatching { YearMonth.parse(m.max).atEndOfMonth() }.getOrNull(), zero, { d, _ -> set(YearMonth.from(d).toString()) }) }
        else -> { val both = m.type == "datetime-local"; DateCard(day(m.value), runCatching { LocalDateTime.parse(m.value).toLocalTime() }.getOrNull(), both, day(m.min), day(m.max), zero, { d, t -> set(if (both) "%sT%02d:%02d".format(d, t.hour, t.minute) else d.toString()) }) }
    }
}

@SuppressLint("SetJavaScriptEnabled", "AddJavascriptInterface")
@Composable
private fun Page(tab: Tab, front: Boolean, watch: PageWatch, kit: Boolean) {
    AndroidView({ ctx -> (if (kit) kitPage(ctx, tab) else null) ?: WebView(ctx).apply {
        Proxied.watch(this); tab.view = PhoneWeb(this); layoutParams = ViewGroup.LayoutParams(-1, -1); isFocusableInTouchMode = true
        CookieManager.getInstance().also { it.setAcceptCookie(true); it.setAcceptThirdPartyCookies(this, true) }
        settings.apply {
            javaScriptEnabled = true; domStorageEnabled = true; javaScriptCanOpenWindowsAutomatically = true; setSupportMultipleWindows(false); loadWithOverviewMode = true; useWideViewPort = true; builtInZoomControls = true; displayZoomControls = false; mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW; allowFileAccess = false; allowContentAccess = false
            userAgentString = userAgentString.replace("; wv", "").replace(Regex("""Version/\d+\.\d+\s*"""), "")
        }
        addJavascriptInterface(Bridge(tab), "AkeHookPage")
        var from = 0
        setOnScrollChangeListener { _, _, y, _, old -> if (y < 24) { tab.small = false; from = y } else if ((y > old) != (old > from)) from = old.also { if (kotlin.math.abs(y - old) > 200) from = y }; if (y - from > 90) tab.small = true else if (from - y > 60) tab.small = false }
        webViewClient = object : WebViewClient() {
            override fun onPageStarted(view: WebView, url: String?, favicon: Bitmap?) { tab.url = url.orEmpty(); tab.loading = true; tab.field = null; tab.moment = null; tab.small = false; tab.look(); watch.started(view, url.orEmpty()) }
            override fun onPageFinished(view: WebView, url: String?) {
                tab.url = url.orEmpty(); tab.loading = false; tab.title = view.title.orEmpty(); tab.look(); view.evaluateJavascript(PAGE_SCRIPT, null)
                view.evaluateJavascript(GROUND) { colorOf(it)?.let { c -> tab.tint = c } }
                watch.finished(view, url.orEmpty())
            }
            override fun onReceivedHttpAuthRequest(view: WebView, handler: android.webkit.HttpAuthHandler, host: String?, realm: String?) { if (!Proxied.answers(handler, host)) super.onReceivedHttpAuthRequest(view, handler, host, realm) }
            override fun doUpdateVisitedHistory(view: WebView, url: String?, isReload: Boolean) { tab.url = url.orEmpty(); tab.look() }
            override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? { watch.request(view, request); return null }
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                val s = request.url.scheme?.lowercase(); if (s == "http" || s == "https") return false
                // An app would be opened by a page only if somebody has touched it; the page for those without the app is always good.
                if (s == "intent") runCatching { Intent.parseUri(request.url.toString(), Intent.URI_INTENT_SCHEME).getStringExtra("browser_fallback_url")?.takeIf { it.startsWith("https://") }?.let(view::loadUrl) }
                else if (s in setOf("mailto", "tel") && request.hasGesture()) runCatching { view.context.startActivity(Intent(Intent.ACTION_VIEW, request.url)) }
                return true
            }
            override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean { (view.parent as? ViewGroup)?.removeView(view); view.destroy(); if (tab.view?.system === view) { tab.view = null; tab.loading = false; tab.title = ""; tab.dead = true }; return true }
        }
        webChromeClient = object : WebChromeClient() {
            override fun onProgressChanged(view: WebView, p: Int) { tab.progress = p; if (p > 40) view.evaluateJavascript(PAGE_SCRIPT, null) }
            override fun onReceivedTitle(view: WebView, title: String?) { tab.title = title.orEmpty() }
        }
        watch.prepare(this) { if (tab.url.isNotEmpty() && tab.view?.system === this) loadUrl(tab.url) }
    } }, update = { if (tab.view is KitWeb) it.visibility = if (front && tab.url.isNotEmpty()) android.view.View.VISIBLE else android.view.View.INVISIBLE }, modifier = Modifier.fillMaxSize().graphicsLayer { alpha = if (front && tab.url.isNotEmpty()) 1f else 0f; translationX = if (front) 0f else 1e5f })
    (tab.view as? KitWeb)?.let { web ->
        // The container starts together with the app; the first page waits a moment for it, so as not to go past it. Whenever it is there or gone, WebKit is told.
        LaunchedEffect(web) {
            withTimeoutOrNull(5000) { snapshotFlow { VoidLinux.state }.first { it !is VoidLinux.State.Starting } }; web.route(); if (tab.url.isNotEmpty()) web.load(tab.url)
            snapshotFlow { VoidLinux.state }.collect { web.route() }
        }
    }
    if (front && !tab.drawn && tab.view is KitWeb) Box(Modifier.fillMaxSize().background(tab.tint))
}

/** Asks the page for the colour of its ground. */
private const val GROUND = "(function(){function c(e){var b=e&&getComputedStyle(e).backgroundColor;return b&&!/, 0\\)$/.test(b)&&b!=='transparent'?b:''}return c(document.body)||c(document.documentElement)||'rgb(255, 255, 255)'})()"

/** The same page in WebKit, or null when this phone has to do without it. */
private fun kitPage(context: Context, tab: Tab): android.view.View? {
    val web = WebKit.page(context) ?: return null
    tab.view = web; var from = 0
    web.started = { tab.url = it; tab.loading = true; tab.field = null; tab.moment = null; tab.small = false }
    web.finished = { tab.url = it; tab.loading = false; tab.drawn = true; web.js(KIT_SCRIPT + PAGE_SCRIPT); web.js(GROUND) { c -> colorOf(c)?.let { tab.tint = it } } }
    web.moved = tab::look; web.titled = { tab.title = it }; web.progress = { p -> tab.progress = p; if (p > 60) tab.drawn = true; if (p > 40) web.js(KIT_SCRIPT + PAGE_SCRIPT) }
    web.says = { what, text -> when (what) {
        "field" -> tab.field = Field.read(text.take(2000)); "moment" -> tab.moment = Moment.read(text.take(500)); "url" -> { if (text.startsWith("http")) { tab.url = text.take(4000); tab.look() } }
        "scroll" -> { val y = text.toIntOrNull() ?: 0; if (y < 24 || from - y > 60) { tab.small = false; from = y } else if (y - from > 90) { tab.small = true; from = y } else if (tab.small && y > from || !tab.small && y < from) from = y }
    } }
    return web.view
}

/** "rgb(1, 2, 3)" as the page says it, in quotes. */
internal fun colorOf(said: String?): Color? = Regex("rgba?\\((\\d+),\\s*(\\d+),\\s*(\\d+)").find(said.orEmpty())?.destructured?.let { (r, g, b) -> Color(r.toInt(), g.toInt(), b.toInt()) }

// ---- the bars ----

/** Glass of the bars: they lie over a page, which cannot be blurred, so they are nearly full. */
@Composable
private fun Modifier.glass(c: Card, corner: Dp) = shadow(20.dp, RoundedCornerShape(corner), ambientColor = Color(0x40000000), spotColor = Color(0x40000000)).clip(RoundedCornerShape(corner)).background(if (c.night) Color(0xF01B1B1B) else Color(0xF2FCFCFC)).border(if (c.night) 1.dp else .5.dp, if (c.night) Color(0x1FFFFFFF) else Color(0x1A000000), RoundedCornerShape(corner))

@Composable
private fun Press(sign: Sign, says: String, c: Card, size: Dp = 44.dp, icon: Dp = 24.dp, on: Boolean = true, go: () -> Unit) { val view = LocalView.current
    Box(Modifier.size(size).clip(CircleShape).clickable(on, role = Role.Button) { view.haptic(Haptic.TAP); go() }, Alignment.Center) { SignView(sign, says, size = icon, color = if (on) c.ink else c.ink.copy(alpha = .28f)) } }

@Composable
private fun SearchBar(tab: Tab, c: Card, modifier: Modifier, over: (Over) -> Unit, write: () -> Unit) = Box(modifier.height(44.dp).clip(RoundedCornerShape(22.dp)).background(if (c.night) Color(0x14FFFFFF) else Color(0x0A000000))) {
    Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
        Press(Sign.MENU, beta190Text("Меню страницы", "Page menu", "Меню сторінки", "Seitenmenü", "Menu strony"), c, icon = 21.dp) { over(Over.MENU) }
        Text(siteOf(tab.url).ifEmpty { beta190Text("Поиск или адрес", "Search or address", "Пошук або адреса", "Suche oder Adresse", "Szukaj lub adres") }, Modifier.weight(1f).fillMaxHeight().clickable(onClick = write).wrapContentHeight(), color = if (tab.url.isEmpty()) c.soft else c.ink, fontSize = 17.sp, letterSpacing = (-.4).sp, fontWeight = FontWeight.Medium, textAlign = TextAlign.Center, maxLines = 1, overflow = TextOverflow.StartEllipsis)
        if (tab.loading) Press(Sign.CROSS, beta190Text("Остановить", "Stop", "Зупинити", "Anhalten", "Zatrzymaj"), c, icon = 17.dp) { tab.view?.stop(); tab.loading = false } else Press(Sign.RELOAD, beta190Text("Обновить", "Reload", "Оновити", "Neu laden", "Odśwież"), c, icon = 21.dp) { tab.again() }
    }
    val p by animateFloatAsState(if (tab.loading) tab.progress / 100f else 1f, tween(300), label = "progress"); val seen by animateFloatAsState(if (tab.loading) 1f else 0f, tween(300), label = "seen")
    Box(Modifier.align(Alignment.BottomStart).fillMaxWidth(p.coerceIn(0f, 1f)).height(2.dp).graphicsLayer { alpha = seen }.background(IOS_BLUE))
}

@Composable
private fun Tools(tab: Tab, c: Card, many: Int, last: Boolean, modifier: Modifier, back: () -> Unit, over: (Over) -> Unit) = Row(modifier.height(48.dp), Arrangement.SpaceEvenly, Alignment.CenterVertically) {
    BackPress(tab, c, last, back); Press(Sign.FORWARD, beta190Text("Вперёд", "Forward", "Уперед", "Vor", "Dalej"), c, on = tab.forward) { tab.view?.forward() }
    Press(Sign.SHARE, beta190Text("Действия", "Share", "Дії", "Teilen", "Udostępnij"), c, on = tab.url.isNotEmpty()) { over(Over.SHARE) }; Press(Sign.BOOK, beta190Text("Закладки", "Bookmarks", "Закладки", "Lesezeichen", "Zakładki"), c) { over(Over.BOOKS) }; TabsPress(tab, c, many, over)
}
/** At the first page there is no way back but out. */
@Composable private fun BackPress(tab: Tab, c: Card, last: Boolean, back: () -> Unit) = if (tab.back || !last) Press(Sign.BACK, beta190Text("Назад", "Back", "Назад", "Zurück", "Wstecz"), c, go = back) else Press(Sign.CROSS, beta190Text("Закрыть браузер", "Close the browser", "Закрити браузер", "Browser schließen", "Zamknij przeglądarkę"), c, icon = 20.dp, go = back)
@Composable private fun TabsPress(tab: Tab, c: Card, many: Int, over: (Over) -> Unit) = Press(Sign.TABS, beta190Text("Вкладки: $many", "Tabs: $many", "Вкладки: $many", "Tabs: $many", "Karty: $many"), c) { tab.shoot(); over(Over.TABS) }

@Composable
private fun SitePill(site: String, c: Card, modifier: Modifier, go: () -> Unit) = Box(modifier.height(28.dp).widthIn(min = 96.dp, max = 260.dp).glass(c, 14.dp).clickable(onClick = go).padding(horizontal = 14.dp), Alignment.Center) { Text(site, color = c.ink, fontSize = 12.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.StartEllipsis) }

@Composable
private fun BoxScope.Chrome(tab: Tab, bars: Bars, c: Card, many: Int, top: Dp, bottom: Dp, title: String, back: () -> Unit, over: (Over) -> Unit, write: () -> Unit) {
    val low = maxOf(bottom + 6.dp, 20.dp); val last = many == 1
    if (bars == Bars.TOP) AnimatedContent(tab.small, Modifier.align(Alignment.TopCenter).padding(top = top + 4.dp), transitionSpec = { fadeIn(tween(200)) togetherWith fadeOut(tween(140)) using SizeTransform(false) }, contentAlignment = Alignment.TopCenter, label = "top") { small ->
        if (small) SitePill(siteOf(tab.url), c, Modifier) { tab.small = false } else Box(Modifier.padding(horizontal = 16.dp).widthIn(max = 640.dp).glass(c, 22.dp)) { SearchBar(tab, c, Modifier.fillMaxWidth(), over, write) } }
    AnimatedContent(tab.small, Modifier.align(Alignment.BottomCenter).padding(bottom = low), transitionSpec = { (fadeIn(tween(220)) + scaleIn(spring(.8f, 420f), .86f)).togetherWith(fadeOut(tween(130)) + scaleOut(tween(160), .9f)).using(SizeTransform(false)) }, contentAlignment = Alignment.BottomCenter, label = "bars") { small ->
        if (small) { if (bars != Bars.TOP) SitePill(siteOf(tab.url), c, Modifier) { tab.small = false } else Spacer(Modifier.size(1.dp)) } else when (bars) {
            Bars.COMPACT -> Row(Modifier.padding(horizontal = 24.dp).widthIn(max = 420.dp), Arrangement.spacedBy(10.dp)) {
                Box(Modifier.glass(c, 24.dp).size(48.dp), Alignment.Center) { BackPress(tab, c, last, back) }; Box(Modifier.weight(1f).glass(c, 24.dp)) { SearchBar(tab, c, Modifier.fillMaxWidth().height(48.dp), over, write) }; Box(Modifier.glass(c, 24.dp).size(48.dp), Alignment.Center) { TabsPress(tab, c, many, over) } }
            Bars.BOTTOM -> Column(Modifier.padding(horizontal = 24.dp).widthIn(max = 420.dp).pointerInput(Unit) { detectVerticalDragGestures { _, y -> if (y < -14) { tab.shoot(); over(Over.TABS) } } }.glass(c, if (c.night) 24.dp else 30.dp).padding(horizontal = 10.dp, vertical = 9.dp)) { if (title.isNotEmpty()) Text(title, Modifier.fillMaxWidth().padding(bottom = 7.dp), color = c.soft, fontSize = 12.sp, textAlign = TextAlign.Center, maxLines = 1, overflow = TextOverflow.Ellipsis); SearchBar(tab, c, Modifier.fillMaxWidth(), over, write); Tools(tab, c, many, last, Modifier.fillMaxWidth(), back, over) }
            Bars.TOP -> Box(Modifier.padding(horizontal = 24.dp).widthIn(max = 420.dp).glass(c, 24.dp)) { Tools(tab, c, many, last, Modifier.fillMaxWidth(), back, over) }
        }
    }
}

/** The bar over the keys: to the field before, to the next one, something to fill in, and done. */
@Composable
private fun Accessory(f: Field, c: Card, step: (Int) -> Unit, done: () -> Unit, fill: () -> Unit) = Row(Modifier.padding(horizontal = 16.dp, vertical = 8.dp).fillMaxWidth().height(48.dp).glass(c, 24.dp).padding(horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically) {
    Press(Sign.UP, beta190Text("Предыдущее поле", "Previous field", "Попереднє поле", "Voriges Feld", "Poprzednie pole"), c, icon = 21.dp, on = f.previous) { step(-1) }; Press(Sign.DOWN, beta190Text("Следующее поле", "Next field", "Наступне поле", "Nächstes Feld", "Następne pole"), c, icon = 21.dp, on = f.next) { step(1) }
    Box(Modifier.weight(1f), Alignment.Center) { val k = kindOf(f); if (k == Kind.EMAIL || k == Kind.PASSWORD || k == Kind.PHONE) Text(beta190Text("Автозаполнение", "AutoFill", "Автозаповнення", "Automatisch ausfüllen", "Autouzupełnianie"), Modifier.clip(CircleShape).clickable(onClick = fill).padding(horizontal = 12.dp, vertical = 8.dp), color = Color(0xFF007BF1), fontSize = 15.sp) }
    Press(Sign.CHECK, beta190Text("Готово", "Done", "Готово", "Fertig", "Gotowe"), c, icon = 21.dp, go = done)
}

@Composable
private fun BoxScope.AddressLine(url: String, c: Card, close: () -> Unit, go: (String) -> Unit) {
    var text by remember { mutableStateOf(TextFieldValue(url, TextRange(0, url.length))) }; val focus = remember { FocusRequester() }; LaunchedEffect(Unit) { focus.requestFocus() }
    Box(Modifier.fillMaxSize().background(Color(0x59000000)).pointerInput(Unit) { detectTapGestures { close() } })
    Row(Modifier.align(Alignment.BottomCenter).imePadding().padding(12.dp).widthIn(max = 640.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
        BasicTextField(text, { text = it }, Modifier.weight(1f).focusRequester(focus).glass(c, 24.dp).height(48.dp).padding(horizontal = 18.dp), textStyle = TextStyle(c.ink, 17.sp), singleLine = true, cursorBrush = SolidColor(IOS_BLUE), keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, keyboardType = KeyboardType.Uri, imeAction = ImeAction.Go), keyboardActions = KeyboardActions(onGo = { go(text.text) })) { inside -> Box(Modifier.fillMaxHeight(), Alignment.CenterStart) { if (text.text.isEmpty()) Text(beta190Text("Поиск или адрес", "Search or address", "Пошук або адреса", "Suche oder Adresse", "Szukaj lub adres"), color = c.soft, fontSize = 17.sp); inside() } }
        Box(Modifier.glass(c, 24.dp).size(48.dp), Alignment.Center) { Press(Sign.CROSS, beta190Text("Отмена", "Cancel", "Скасувати", "Abbrechen", "Anuluj"), c, icon = 18.dp, go = close) }
    }
}

@Composable
private fun BoxScope.FindLine(text: String, tab: Tab, c: Card, change: (String) -> Unit, close: () -> Unit) {
    var count by remember { mutableStateOf(0 to 0) }; val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    Row(Modifier.align(Alignment.BottomCenter).imePadding().padding(12.dp).widthIn(max = 640.dp).glass(c, 24.dp).height(48.dp).padding(start = 18.dp), verticalAlignment = Alignment.CenterVertically) {
        BasicTextField(text, { change(it); tab.view?.find(it) { n, all -> count = n to all } }, Modifier.weight(1f).focusRequester(focus), textStyle = TextStyle(c.ink, 17.sp), singleLine = true, cursorBrush = SolidColor(IOS_BLUE), keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search), keyboardActions = KeyboardActions(onSearch = { tab.view?.next(true) }))
        Text("${count.first}/${count.second}", color = c.soft, fontSize = 14.sp); Press(Sign.UP, beta190Text("Выше", "Previous", "Вище", "Zurück", "Poprzednie"), c, icon = 20.dp) { tab.view?.next(false) }; Press(Sign.DOWN, beta190Text("Ниже", "Next", "Нижче", "Weiter", "Następne"), c, icon = 20.dp) { tab.view?.next(true) }; Press(Sign.CROSS, beta190Text("Закрыть", "Close", "Закрити", "Schließen", "Zamknij"), c, icon = 17.dp, go = close)
    }
}

// ---- the sheets ----

@Composable
private fun Veil(on: Boolean, close: () -> Unit) { val a by animateFloatAsState(if (on) .38f else 0f, tween(240), label = "veil"); if (a > 0f) Box(Modifier.fillMaxSize().graphicsLayer { alpha = a }.background(Color.Black).pointerInput(on) { if (on) detectTapGestures { close() } }) }

@Composable
private fun Sheet(c: Card, bottom: Dp, close: () -> Unit, inside: @Composable ColumnScope.() -> Unit) { var drag by remember { mutableFloatStateOf(0f) }
    Column(Modifier.widthIn(max = 560.dp).fillMaxWidth().graphicsLayer { translationY = drag.coerceAtLeast(0f) }.padding(horizontal = 8.dp).padding(bottom = 8.dp).clip(RoundedCornerShape(34.dp)).background(if (c.night) Color(0xFF1C1C1E) else Color(0xFFF2F2F7)).pointerInput(Unit) { detectVerticalDragGestures(onDragEnd = { if (drag > 90.dp.toPx()) close(); drag = 0f }, onDragCancel = { drag = 0f }) { _, y -> drag += y } }.pointerInput(Unit) { detectTapGestures { } }.padding(bottom = bottom.coerceAtLeast(12.dp))) {
        Box(Modifier.align(Alignment.CenterHorizontally).padding(top = 8.dp, bottom = 6.dp).size(36.dp, 5.dp).background(c.faint, CircleShape)); inside() } }

/** A group of lines with one background, as in the lists of iOS. */
@Composable
private fun Group(c: Card, inside: @Composable ColumnScope.() -> Unit) = Column(Modifier.padding(horizontal = 16.dp, vertical = 7.dp).fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(if (c.night) Color(0xFF2C2C2E) else Color.White), content = inside)
@Composable
private fun Line(text: String, sign: Sign?, c: Card, note: String? = null, color: Color = c.ink, end: (@Composable () -> Unit)? = null, go: () -> Unit) { val view = LocalView.current
    Row(Modifier.fillMaxWidth().clickable { view.haptic(Haptic.TAP); go() }.heightIn(min = 52.dp).padding(horizontal = 16.dp, vertical = 8.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) { Column(Modifier.weight(1f)) { Text(text, color = color, fontSize = 17.sp, maxLines = 1, overflow = TextOverflow.Ellipsis); if (note != null) Text(note, color = c.soft, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis) }; end?.invoke(); if (sign != null) SignView(sign, null, size = 22.dp, color = color) } }
@Composable private fun Split(c: Card) = Box(Modifier.fillMaxWidth().padding(start = 16.dp).height(.6.dp).background(c.line))

@Composable
private fun ShareSheet(tab: Tab, c: Card, bottom: Dp, close: () -> Unit, find: () -> Unit) {
    val context = LocalContext.current; val copied = beta190Text("Ссылка скопирована", "Link copied", "Посилання скопійовано", "Link kopiert", "Skopiowano link")
    Sheet(c, bottom, close) {
        Row(Modifier.padding(horizontal = 20.dp, vertical = 8.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) { Box(Modifier.size(48.dp).clip(RoundedCornerShape(12.dp)).background(IOS_BLUE), Alignment.Center) { Text(siteOf(tab.url).take(1).uppercase(), color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold) }
            Column(Modifier.weight(1f)) { Text(tab.title.ifEmpty { siteOf(tab.url) }, color = c.ink, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis); Text(siteOf(tab.url), color = c.soft, fontSize = 14.sp, maxLines = 1) }
            Box(Modifier.size(34.dp).clip(CircleShape).background(c.fill).clickable(onClick = close), Alignment.Center) { SignView(Sign.CROSS, beta190Text("Закрыть", "Close", "Закрити", "Schließen", "Zamknij"), size = 14.dp, color = c.soft) } }
        Group(c) {
            Line(beta190Text("Отправить…", "Share…", "Надіслати…", "Teilen …", "Udostępnij…"), Sign.SHARE, c) { close(); runCatching { context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, tab.url), null)) } }; Split(c)
            Line(beta190Text("Скопировать ссылку", "Copy link", "Скопіювати посилання", "Link kopieren", "Kopiuj link"), Sign.COPY, c) { context.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("link", tab.url)); com.lormusic.app.Toasts.done(context, copied); close() }
        }
        Group(c) {
            val all = remember { BrowserMemory.marks(context) }; val had = all.any { it.first == tab.url }
            Line(if (had) beta190Text("Убрать из закладок", "Remove the bookmark", "Прибрати із закладок", "Lesezeichen entfernen", "Usuń zakładkę") else beta190Text("Добавить закладку", "Add bookmark", "Додати закладку", "Lesezeichen hinzufügen", "Dodaj zakładkę"), if (had) Sign.BIN else Sign.BOOK, c) { BrowserMemory.marks(context, if (had) all.filter { it.first != tab.url } else all + (tab.url to tab.title.ifEmpty { siteOf(tab.url) })); close() }; Split(c)
            Line(beta190Text("Найти на странице", "Find on page", "Знайти на сторінці", "Auf der Seite suchen", "Znajdź na stronie"), Sign.SEARCH, c) { close(); find() }; Split(c)
            Line(beta190Text("Открыть в другом браузере", "Open in another browser", "Відкрити в іншому браузері", "In anderem Browser öffnen", "Otwórz w innej przeglądarce"), Sign.OUT, c) { close(); runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(tab.url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } }
        }
    }
}

@Composable
private fun PageMenu(tab: Tab, c: Card, bars: Bars, bottom: Dp, set: (Bars) -> Unit, close: () -> Unit, leave: () -> Unit, done: (() -> Unit)?) = Sheet(c, bottom, close) {
    var zoom by remember { mutableIntStateOf(tab.view?.zoom() ?: 100) }; fun to(z: Int) { zoom = z.coerceIn(50, 200); tab.view?.zoom(zoom) }
    if (done != null) Group(c) { Line(beta190Text("Я вошёл, продолжить", "I have signed in, go on", "Я увійшов, продовжити", "Angemeldet, weiter", "Zalogowano, dalej"), Sign.CHECK, c, color = IOS_BLUE, go = done) }
    Group(c) {
        Row(Modifier.fillMaxWidth().height(52.dp), verticalAlignment = Alignment.CenterVertically) { Box(Modifier.weight(1f).fillMaxHeight().clickable { to(zoom - 10) }, Alignment.Center) { Text("A", color = c.ink, fontSize = 15.sp) }; Text("$zoom %", Modifier.weight(1f).clickable { to(100) }, color = c.ink, fontSize = 17.sp, textAlign = TextAlign.Center); Box(Modifier.weight(1f).fillMaxHeight().clickable { to(zoom + 10) }, Alignment.Center) { Text("A", color = c.ink, fontSize = 23.sp) } }
        Split(c); Line(if (tab.desktop) beta190Text("Мобильный сайт", "Mobile site", "Мобільний сайт", "Mobile Website", "Strona mobilna") else beta190Text("Сайт для компьютера", "Desktop site", "Сайт для комп'ютера", "Desktop-Website", "Strona na komputer"), Sign.SCREEN, c) { tab.turnDesktop(); close() }
    }
    Group(c) { listOf(Bars.COMPACT to beta190Text("Компактная панель", "Compact", "Компактна панель", "Kompakt", "Kompaktowy"), Bars.BOTTOM to beta190Text("Панель внизу", "Bottom", "Панель унизу", "Unten", "Na dole"), Bars.TOP to beta190Text("Панель вверху", "Top", "Панель угорі", "Oben", "Na górze")).forEachIndexed { i, (b, name) -> if (i > 0) Split(c); Line(name, if (b == bars) Sign.CHECK else null, c) { set(b) } } }
    Group(c) { Line(beta190Text("Закрыть браузер", "Close the browser", "Закрити браузер", "Browser schließen", "Zamknij przeglądarkę"), Sign.CROSS, c, color = Color(0xFFFF383C), go = leave) }
}

@Composable
private fun Books(tab: Tab, c: Card, bottom: Dp, close: () -> Unit, go: (String) -> Unit) { val context = LocalContext.current; var all by remember { mutableStateOf(BrowserMemory.marks(context)) }
    Sheet(c, bottom, close) {
        Text(beta190Text("Закладки", "Bookmarks", "Закладки", "Lesezeichen", "Zakładki"), Modifier.padding(horizontal = 22.dp, vertical = 6.dp), color = c.ink, fontSize = 24.sp, fontWeight = FontWeight.Bold)
        Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
            if (all.isEmpty()) Text(beta190Text("Здесь пусто. Закладка добавляется кнопкой действий.", "Nothing here. Add a bookmark with the share button.", "Тут порожньо. Закладка додається кнопкою дій.", "Noch leer. Lesezeichen kommen über „Teilen“.", "Pusto. Dodaj zakładkę przyciskiem udostępniania."), Modifier.padding(horizontal = 22.dp, vertical = 14.dp), color = c.soft, fontSize = 15.sp)
            else Group(c) { all.forEachIndexed { i, (url, name) -> if (i > 0) Split(c); Line(name, null, c, siteOf(url), end = { Press(Sign.BIN, beta190Text("Удалить закладку", "Delete the bookmark", "Видалити закладку", "Lesezeichen löschen", "Usuń zakładkę"), c, icon = 19.dp) { all = all - (url to name); BrowserMemory.marks(context, all) } }) { go(url) } } }
        }
    }
}

@Composable
private fun Tabs(tabs: List<Tab>, now: Tab, c: Card, top: Dp, bottom: Dp, pick: (Tab) -> Unit, shut: (Tab) -> Unit, more: () -> Unit, close: () -> Unit) = Box(Modifier.fillMaxSize().background(if (c.night) Color(0xFF111113) else Color(0xFFE9E9EE)).pointerInput(Unit) { detectTapGestures { } }) {
    LazyVerticalGrid(GridCells.Adaptive(150.dp), contentPadding = PaddingValues(16.dp, top + 16.dp, 16.dp, bottom + 90.dp), horizontalArrangement = Arrangement.spacedBy(14.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) { items(tabs) { t ->
        Column(Modifier.animateItem(), horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.fillMaxWidth().aspectRatio(.72f).clip(RoundedCornerShape(22.dp)).background(if (c.night) Color(0xFF2C2C2E) else Color.White).border(if (t === now) 3.dp else .5.dp, if (t === now) IOS_BLUE else c.line, RoundedCornerShape(22.dp)).clickable { pick(t) }) {
                t.picture?.let { Image(it.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop, alignment = Alignment.TopCenter) } ?: Box(Modifier.fillMaxSize(), Alignment.Center) { SignView(Sign.STAR, null, size = 40.dp, color = c.faint) }
                Box(Modifier.align(Alignment.TopEnd).padding(8.dp).size(30.dp).clip(CircleShape).background(Color(0x99000000)).clickable { shut(t) }, Alignment.Center) { SignView(Sign.CROSS, beta190Text("Закрыть вкладку", "Close tab", "Закрити вкладку", "Tab schließen", "Zamknij kartę"), size = 13.dp, color = Color.White) }
            }
            Text(t.title.ifEmpty { siteOf(t.url) }.ifEmpty { beta190Text("Новая вкладка", "New tab", "Нова вкладка", "Neuer Tab", "Nowa karta") }, Modifier.padding(top = 7.dp), color = c.ink, fontSize = 13.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        } } }
    Row(Modifier.align(Alignment.BottomCenter).padding(bottom = maxOf(bottom + 6.dp, 20.dp)).glass(c, 26.dp).padding(horizontal = 6.dp), Arrangement.spacedBy(36.dp), Alignment.CenterVertically) { Press(Sign.PLUS, beta190Text("Новая вкладка", "New tab", "Нова вкладка", "Neuer Tab", "Nowa karta"), c, 52.dp, go = more); Text(beta190Text("Вкладок: ${tabs.size}", "Tabs: ${tabs.size}", "Вкладок: ${tabs.size}", "Tabs: ${tabs.size}", "Karty: ${tabs.size}"), color = c.ink, fontSize = 16.sp, fontWeight = FontWeight.SemiBold); Press(Sign.CHECK, beta190Text("Готово", "Done", "Готово", "Fertig", "Gotowe"), c, 52.dp, go = close) }
}

@Composable
private fun StartPage(c: Card, bars: Bars, go: (String) -> Unit) { val context = LocalContext.current; val all = remember { BrowserMemory.marks(context) }
    Column(Modifier.fillMaxSize().background(if (c.night) Color(0xFF111113) else Color(0xFFF2F2F7)).padding(20.dp).padding(top = if (bars == Bars.TOP) 52.dp else 12.dp)) {
        Text(beta190Text("Избранное", "Favourites", "Обране", "Favoriten", "Ulubione"), color = c.ink, fontSize = 22.sp, fontWeight = FontWeight.Bold); Spacer(Modifier.height(14.dp))
        LazyVerticalGrid(GridCells.Adaptive(76.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) { items(all) { (url, name) -> Column(Modifier.clip(RoundedCornerShape(16.dp)).clickable { go(url) }.padding(4.dp), horizontalAlignment = Alignment.CenterHorizontally) { Box(Modifier.size(60.dp).clip(RoundedCornerShape(15.dp)).background(if (c.night) Color(0xFF2C2C2E) else Color.White), Alignment.Center) { Text(name.take(1).uppercase(), color = IOS_BLUE, fontSize = 26.sp, fontWeight = FontWeight.Bold) }; Text(name, Modifier.padding(top = 6.dp), color = c.ink, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis) } } }
    } }

/** Any address in the browser of the app. */
@Composable
internal fun PageDialog(url: String, close: () -> Unit) = SafariBrowser(url, remember { PageWatch() }, close, kit = true)
