package com.lormusic.app.keyboard

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.PixelFormat
import android.os.Build
import android.speech.RecognizerIntent
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.view.accessibility.AccessibilityManager
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.ExtractedTextRequest
import android.view.inputmethod.InputConnection
import android.view.inputmethod.InputMethodManager
import androidx.activity.OnBackPressedCallback
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.findViewTreeOnBackPressedDispatcherOwner
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.*
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.findViewTreeLifecycleOwner
import androidx.lifecycle.findViewTreeViewModelStoreOwner
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.findViewTreeSavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.BreakIterator
import java.util.Locale

/** The choices about the keyboard of the app: whether it is used at all, and which languages it has. */
object Keyboard {
    var on by mutableStateOf(true); private set
    var tongue by mutableStateOf(Tongue.EN); private set
    /** Those which the globe goes through. */
    var tongues by mutableStateOf(listOf(Tongue.EN)); private set
    private var read = false
    private fun prefs(context: Context) = context.getSharedPreferences("keyboard", Context.MODE_PRIVATE)

    fun open(context: Context, language: String) {
        val system = context.resources.configuration.locales.let { l -> List(l.size()) { l[it].language } }
        tongues = (listOf(language) + system + (if (language == "kk" || language == "uk") listOf("ru") else emptyList()) + "en").mapNotNull(Tongue::of).distinct()
        if (read) { if (tongue !in tongues) tongue = tongues.first(); return }; read = true
        on = prefs(context).getBoolean("on", true); tongue = prefs(context).getString("tongue", null)?.let(Tongue::of) ?: tongues.first(); if (tongue !in tongues) tongues = tongues + tongue
    }
    fun turn(context: Context, to: Boolean) { on = to; prefs(context).edit().putBoolean("on", to).apply() }
    internal fun pick(context: Context, to: Tongue) { tongue = to; if (to !in tongues) tongues = tongues + to; prefs(context).edit().putString("tongue", to.code).apply() }
    internal fun next(context: Context) = pick(context, tongues[(tongues.indexOf(tongue) + 1) % tongues.size])

    /** TalkBack reads the keys of the system keyboard, and real keys need its help for some languages. */
    internal fun fits(context: Context): Boolean = on && context.getSystemService(AccessibilityManager::class.java)?.isTouchExplorationEnabled != true &&
        context.resources.configuration.let { it.keyboard == Configuration.KEYBOARD_NOKEYS || it.keyboard == Configuration.KEYBOARD_UNDEFINED || it.hardKeyboardHidden == Configuration.HARDKEYBOARDHIDDEN_YES }
}

internal fun kindOf(info: EditorInfo): Kind = when (info.inputType and InputType.TYPE_MASK_CLASS) {
    InputType.TYPE_CLASS_PHONE -> Kind.PHONE
    InputType.TYPE_CLASS_NUMBER -> if (info.inputType and InputType.TYPE_NUMBER_FLAG_DECIMAL != 0) Kind.DECIMAL else Kind.NUMBER
    InputType.TYPE_CLASS_TEXT -> when (info.inputType and InputType.TYPE_MASK_VARIATION) {
        InputType.TYPE_TEXT_VARIATION_URI -> Kind.URL
        InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS, InputType.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS -> Kind.EMAIL
        InputType.TYPE_TEXT_VARIATION_PASSWORD, InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD, InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD -> Kind.PASSWORD
        else -> if (enterOf(info) in setOf(Enter.SEARCH, Enter.GO)) Kind.SEARCH else Kind.TEXT
    }
    else -> Kind.TEXT
}
internal fun enterOf(info: EditorInfo): Enter = if (info.imeOptions and EditorInfo.IME_FLAG_NO_ENTER_ACTION != 0) Enter.RETURN else when (info.imeOptions and EditorInfo.IME_MASK_ACTION) {
    EditorInfo.IME_ACTION_GO, EditorInfo.IME_ACTION_SEND -> Enter.GO; EditorInfo.IME_ACTION_SEARCH -> Enter.SEARCH; EditorInfo.IME_ACTION_NEXT -> Enter.NEXT; EditorInfo.IME_ACTION_DONE -> Enter.DONE; else -> Enter.RETURN
}
/** How many chars the last sign takes which the eye sees as one: a family of emoji is a dozen. */
internal fun lastSign(before: CharSequence): Int { if (before.isEmpty()) return 0; val b = BreakIterator.getCharacterInstance(Locale.ROOT); b.setText(before.toString()); val end = b.last(); return end - b.previous() }

/** Types into a field of the app. */
private class LineTypist(private val line: InputConnection, private val info: EditorInfo) : Typist {
    override fun type(text: String) { line.commitText(text, 1) }
    override fun delete() { if (!line.getSelectedText(0).isNullOrEmpty()) line.commitText("", 1) else { val n = lastSign(line.getTextBeforeCursor(40, 0) ?: ""); if (n > 0) line.deleteSurroundingText(n, 0) } }
    override fun enter() { val e = enterOf(info); if (e == Enter.RETURN) { if (info.inputType and InputType.TYPE_TEXT_FLAG_MULTI_LINE != 0) type("\n") else line.performEditorAction(EditorInfo.IME_ACTION_UNSPECIFIED) } else line.performEditorAction(info.imeOptions and EditorInfo.IME_MASK_ACTION) }
    override fun move(by: Int) { val t = line.getExtractedText(ExtractedTextRequest(), 0) ?: return; val to = (t.selectionStart + by).coerceIn(0, t.text?.length ?: 0); line.setSelection(t.startOffset + to, t.startOffset + to) }
    override fun before() = line.getTextBeforeCursor(60, 0)?.toString().orEmpty()
}

/** One field which is being filled. */
private class Session(val view: View, val typist: Typist, val kind: Kind, val enter: Enter, val system: CompletableDeferred<Unit>)

/**
 * Puts the keyboard of iOS under every field of [content], in dialogs too. The fields ask Compose for a keyboard as always and are answered here: the keys stand in a window of their own right over that of
 * the field, and the window of the field is told that the lower part of it is covered, as Android would tell it of its own keyboard.
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun KeyboardHost(language: String, content: @Composable () -> Unit) {
    val context = LocalContext.current; val parent = rememberCompositionContext(); val scope = rememberCoroutineScope()
    remember(language) { Keyboard.open(context, language) }
    val host = remember { Host(scope) }; host.parent = parent; host.night = MaterialTheme.colorScheme.background.luminance() < .5f
    val dictation = rememberDictation { words -> scope.launch { delay(400); host.session?.typist?.type(words) } }; host.mic = dictation
    DisposableEffect(host) { onDispose { host.gone() } }
    InterceptPlatformTextInput(remember(host) { PlatformTextInputInterceptor { request, next ->
        val view = next.view
        if (Keyboard.fits(view.context) && view.isAttachedToWindow) {
            val info = EditorInfo().apply { packageName = view.context.packageName; fieldId = view.id }
            val session = Session(view, LineTypist(request.createInputConnection(info), info), kindOf(info), enterOf(info), CompletableDeferred())
            try { host.show(session); session.system.await() } finally { host.end(session) }
            view.post { view.context.getSystemService(InputMethodManager::class.java)?.showSoftInput(view, 0) }
        }
        next.startInputMethod(request)
    } }) {
        val plain = LocalSoftwareKeyboardController.current
        CompositionLocalProvider(LocalSoftwareKeyboardController provides remember(plain) { object : SoftwareKeyboardController { override fun show() { host.back(); plain?.show() }; override fun hide() { host.hide(); plain?.hide() } } }, content = content)
    }
}

/** Speech instead of keys, by whatever the phone has for it; null when it has nothing. */
@Composable
internal fun rememberDictation(heard: (String) -> Unit): (() -> Unit)? {
    val context = LocalContext.current; val tell by rememberUpdatedState(heard)
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r -> if (r.resultCode == Activity.RESULT_OK) r.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()?.let { tell(it) } }
    val ask = remember { Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM) }
    val there = remember { ask.resolveActivity(context.packageManager) != null }
    return if (there) { { runCatching { launcher.launch(Intent(ask).putExtra(RecognizerIntent.EXTRA_LANGUAGE, Keyboard.tongue.code)) } } } else null
}

private class Host(private val scope: CoroutineScope) {
    var parent: CompositionContext? = null; var mic: (() -> Unit)? by mutableStateOf(null); var night by mutableStateOf(true)
    var session by mutableStateOf<Session?>(null); private set
    /** The last field, still shown while the keys go down. */
    private var shown by mutableStateOf<Session?>(null)
    private val rise = Animatable(0f)
    private var window: ComposeView? = null; private var over: View? = null; private var told: View? = null; private var flagged: View? = null
    private var leaving: Job? = null; private var moving: Job? = null; private var back: OnBackPressedCallback? = null; private var high = 0

    fun show(s: Session) {
        leaving?.cancel(); if (over !== s.view && window != null) gone()
        session = s; shown = s; quiet(s.view)
        if (window == null) put(s.view)
        listen(s.view)
        if (back == null) back = object : OnBackPressedCallback(true) { override fun handleOnBackPressed() { s.view.clearFocus(); hide() } }.also { s.view.findViewTreeOnBackPressedDispatcherOwner()?.onBackPressedDispatcher?.addCallback(it) }
        move(1f)
    }
    /** The field lets go. Often another one takes over in the same moment, and then the keys stay. */
    fun end(s: Session) { if (session !== s) return; session = null; leaving = scope.launch { delay(if (s.system.isCompleted) 0 else 90); hide() } }
    fun hide() { back?.remove(); back = null; if (window != null) move(0f) { if (session == null) gone() } }
    fun back() { val s = session ?: return; if (rise.targetValue < 1f) show(s) }

    private fun move(to: Float, done: () -> Unit = {}) { moving?.cancel(); moving = scope.launch { rise.animateTo(to, spring(.95f, if (to > 0) 520f else 700f)) { tell() }; tell(); done() } }

    /** The window of the field gets a lower edge which is the upper one of the keys. */
    private fun tell() { told?.let { ViewCompat.requestApplyInsets(it) } }
    private fun listen(view: View) {
        val at = view.parent as? View ?: return; if (told === at) return; unlisten(); told = at
        ViewCompat.setOnApplyWindowInsetsListener(at) { _, insets ->
            val bottom = (high * rise.value).toInt().coerceAtLeast(0)
            if (bottom == 0) insets else WindowInsetsCompat.Builder(insets).also {
                if (Build.VERSION.SDK_INT >= 30) it.setInsets(WindowInsetsCompat.Type.ime(), Insets.of(0, 0, 0, bottom)).setVisible(WindowInsetsCompat.Type.ime(), true)
                else @Suppress("DEPRECATION") { val s = insets.systemWindowInsets; it.setSystemWindowInsets(Insets.of(s.left, s.top, s.right, maxOf(s.bottom, bottom))) }
            }.build()
        }
    }
    private fun unlisten() { told?.let { ViewCompat.setOnApplyWindowInsetsListener(it, null); ViewCompat.requestApplyInsets(it) }; told = null }

    /** Keeps the keyboard of the system away from the window of the field. */
    private fun quiet(view: View) {
        val root = view.rootView; val p = root.layoutParams as? WindowManager.LayoutParams ?: return
        if (flagged === root || p.flags and WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM != 0) return
        loud(); p.flags = p.flags or WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM; runCatching { manager(view).updateViewLayout(root, p) }; flagged = root
    }
    private fun loud() { flagged?.let { root -> (root.layoutParams as? WindowManager.LayoutParams)?.let { p -> p.flags = p.flags and WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM.inv(); if (root.isAttachedToWindow) runCatching { manager(root).updateViewLayout(root, p) } } }; flagged = null }
    private fun manager(view: View) = view.context.getSystemService(WindowManager::class.java)

    private fun put(view: View) {
        val w = ComposeView(view.context).apply {
            setParentCompositionContext(this@Host.parent); setViewTreeLifecycleOwner(view.findViewTreeLifecycleOwner()); setViewTreeViewModelStoreOwner(view.findViewTreeViewModelStoreOwner()); setViewTreeSavedStateRegistryOwner(view.findViewTreeSavedStateRegistryOwner())
            setContent { Keys() }
        }
        val p = WindowManager.LayoutParams(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.TYPE_APPLICATION_PANEL,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED, PixelFormat.TRANSLUCENT).apply {
            gravity = Gravity.BOTTOM; token = view.windowToken; title = "AkeHook keyboard"
            if (Build.VERSION.SDK_INT >= 30) { fitInsetsTypes = 0; layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS }
        }
        if (runCatching { manager(view).addView(w, p) }.isSuccess) { window = w; over = view }
    }

    @Composable
    private fun Keys() {
        val s = shown ?: return; val density = LocalDensity.current
        // The bar of the system is part of the keyboard; it is read from the window underneath, for this one is told nothing.
        val bar = with(density) { (ViewCompat.getRootWindowInsets(s.view)?.getInsets(WindowInsetsCompat.Type.navigationBars())?.bottom ?: 0).toDp() }
        val passwords = s.kind == Kind.PASSWORD; val h: Dp = keyboardHeight(s.kind, Keyboard.tongue, hasStrip(s.kind, passwords)) + bar
        SideEffect { val px = with(density) { h.roundToPx() }; if (px != high) { high = px; tell() } }
        Box(Modifier.graphicsLayer { translationY = (1 - rise.value) * size.height }) { IosKeyboard(s.kind, s.enter, s.typist, night, system = { s.system.complete(Unit) }, passwords = passwords, mic = mic, bottom = bar) }
    }

    /** At once and for good: the window of the field is closing. */
    fun gone() { moving?.cancel(); back?.remove(); back = null; window?.let { w -> runCatching { manager(w).removeViewImmediate(w) }; w.disposeComposition() }; window = null; over = null; shown = null; scope.launch { rise.snapTo(0f) }; unlisten(); loud() }
}
