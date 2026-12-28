package com.lormusic.app.swiftui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.*
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.text.Editable
import android.text.InputType
import android.text.Selection
import android.text.TextPaint
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.inputmethod.BaseInputConnection
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import android.view.inputmethod.InputMethodManager
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.runtime.*
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.runtime.snapshots.SnapshotStateObserver
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.content.res.ResourcesCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat
import androidx.customview.widget.ExploreByTouchHelper
import com.akezhan.swift.F0
import com.akezhan.swift.F3
import com.akezhan.swift.Rt
import com.akezhan.swift.ui.*
import com.akezhan.swift.ui.Picture
import com.akezhan.ui.Screen
import com.akezhan.ui.Told
import com.lormusic.app.Haptic
import com.lormusic.app.R
import com.lormusic.app.haptic
import java.nio.IntBuffer
import java.util.IdentityHashMap
import com.akezhan.swift.ui.State as SwiftState
import com.akezhan.swift.ui.View as SwiftView

/**
 * What the phone gives the interface in Swift: an empty canvas, the widths of letters, touches, the keyboard and the clock. There is no look of anything in here:
 * whatever is seen is drawn by the Swift code in src/main/swiftui, which swift2java has turned into Java.
 */
internal class SwiftScreen(context: Context, app: SwiftView, private var dark: Boolean, close: () -> Unit, private val word: (String) -> String, private val cover: (String, Int, (Bitmap?) -> Unit) -> Bitmap?) : View(context), Phone {
    private val dots = resources.displayMetrics.density.toDouble()
    private val main = Handler(Looper.getMainLooper())
    private val font: Typeface = runCatching { ResourcesCompat.getFont(context, R.font.inter) }.getOrNull() ?: Typeface.DEFAULT
    private val paper = Canvas2(); private val screen: Screen
    private var insetTop = 0.0; private var insetBottom = 0.0; private var keys = 0.0
    var shade: (Boolean) -> Unit = {}
    private var shown: Boolean? = null

    init {
        isFocusable = true; isFocusableInTouchMode = true; defaultFocusHighlightEnabled = false
        Phones.phone = this
        screen = Screen.make(app, dark, F0 { close(); null })
    }

    // ---- frames ----

    override fun second() = clock()
    companion object { /** Tests wind it by hand. */ var clock: () -> Double = { System.nanoTime() / 1e9 } }
    override fun wake() { if (Looper.myLooper() == Looper.getMainLooper()) postInvalidateOnAnimation() else main.post { postInvalidateOnAnimation() } }
    private val nap = Runnable { invalidate() }; private var naps = false
    override fun nap(seconds: Double) { if (naps) return; naps = true; postOnAnimationDelayed(nap, ((seconds - .006) * 1000).toLong().coerceAtLeast(1)) }
    fun fit(top: Double, bottom: Double, keys: Double, dark: Boolean) { insetTop = top; insetBottom = bottom; this.keys = keys; this.dark = dark; resize() }
    private fun resize() { if (width > 0) { Phones.phone = this; screen.resize(width / dots, height / dots, insetTop, insetBottom, keys, dark) } }
    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) = resize()

    override fun onDraw(canvas: Canvas) {
        naps = false; removeCallbacks(nap)
        Phones.phone = this
        Snapshot.sendApplyNotifications()
        canvas.save(); canvas.scale(dots.toFloat(), dots.toFloat())
        paper.on(canvas, false, 0.0, 0.0); screen.frame(paper)
        Snapshot.notifyObjectsInitialized() // or a change of what has just been made would go unnoticed
        canvas.restore()
        val d = screen.isDark; if (d != shown) { shown = d; shade(d) }
        if (touch.isEnabledHere()) { touch.invalidateRoot() }
    }

    override fun onAttachedToWindow() { super.onAttachedToWindow(); observer.start(); invalidate() }
    override fun onDetachedFromWindow() { observer.stop(); super.onDetachedFromWindow() }

    // ---- what the views have read ----

    private val stale = IdentityHashMap<Any, F0<Void>>()
    private val observer = SnapshotStateObserver { f -> if (Looper.myLooper() == Looper.getMainLooper()) f() else main.post(f) }
    private val changed: (Any) -> Unit = { stale[it]?.call() }
    override fun watch(who: Any, stale: F0<Void>, body: F0<Void>) { this.stale[who] = stale; observer.observeReads(who, changed) { body.call() } }
    override fun forget(who: Any) { stale.remove(who); observer.clear(who) }

    // ---- fingers ----

    @android.annotation.SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        Phones.phone = this
        val x = e.x / dots; val y = e.y / dots; val t = e.eventTime / 1000.0
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> screen.touch(0, x, y, t)
            MotionEvent.ACTION_MOVE -> { for (i in 0 until e.historySize) screen.touch(1, e.getHistoricalX(i) / dots, e.getHistoricalY(i) / dots, e.getHistoricalEventTime(i) / 1000.0); screen.touch(1, x, y, t) }
            MotionEvent.ACTION_UP -> screen.touch(2, x, y, t)
            MotionEvent.ACTION_CANCEL -> screen.touch(3, x, y, t)
        }
        Snapshot.sendApplyNotifications()
        return true
    }

    fun back() = screen.back().also { Snapshot.sendApplyNotifications() }
    fun lean(part: Double) = screen.lean(part)
    override fun buzz(kind: String) { haptic(when (kind) { "on" -> Haptic.ON; "off" -> Haptic.OFF; "snap" -> Haptic.SNAP; else -> Haptic.TICK }) }

    // ---- letters ----

    private fun paint(f: Face): TextPaint = f.made as? TextPaint ?: made.getOrPut(f) {
        TextPaint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG or Paint.LINEAR_TEXT_FLAG).apply {
            typeface = when (f.design) { "monospaced" -> Typeface.MONOSPACE; "serif" -> Typeface.SERIF; else -> font }
            if (f.design != "monospaced" && f.design != "serif") fontVariationSettings = "'wght' ${f.weight}" else if (f.weight >= 600) isFakeBoldText = true
            textSize = f.size.toFloat(); letterSpacing = if (f.size >= 20) -.022f else if (f.size >= 13) -.012f else 0f
            if (f.slants) textSkewX = -.2f
            if (f.digits) fontFeatureSettings = "'tnum'"
            isUnderlineText = f.under; isStrikeThruText = f.through
        }
    }.also { f.made = it }
    private val made = HashMap<Face, TextPaint>()
    override fun width(text: String, from: Long, to: Long, face: Face) = if (to <= from) 0.0 else paint(face).measureText(text, from.toInt(), to.toInt()).toDouble()
    override fun steps(text: String, face: Face): Reals {
        val r = Reals(text.length.toLong()); if (text.isEmpty()) return r
        val f = FloatArray(text.length); paint(face).getTextWidths(text, f)
        for (i in f.indices) r.at[i] = f[i].toDouble()
        return r
    }
    override fun up(face: Face) = -paint(face).ascent().toDouble()
    override fun down(face: Face) = paint(face).descent().toDouble()

    // ---- pictures ----

    private class Loaded(val bitmap: Bitmap) : Picture {
        /** What lies behind glass is painted without the graphics chip, which cannot read pictures kept there. */
        val soft: Bitmap? by lazy { if (bitmap.config == Bitmap.Config.HARDWARE) runCatching { bitmap.copy(Bitmap.Config.ARGB_8888, false) }.getOrNull() else bitmap }
        override fun width() = bitmap.width.toDouble()
        override fun height() = bitmap.height.toDouble()
    }
    override fun picture(name: String, side: Double, ready: F0<Void>): Picture? {
        came[name]?.let { return Loaded(it) }
        return cover(name, (side * dots).toInt()) { b -> if (b != null) main.post { came[name] = b; ready.call(); came.remove(name); wake() } }?.let(::Loaded)
    }
    /** What has just been loaded, while the engine fetches it. */
    private val came = HashMap<String, Bitmap>()

    override fun paint(p: Pixels, scale: Double, x: Double, y: Double): Paper {
        val b = bitmap(p); b.eraseColor(0)
        val c = Canvas(b); c.scale(scale.toFloat(), scale.toFloat()); c.translate(x.toFloat(), y.toFloat())
        return Canvas2().also { it.on(c, true, 0.0, 0.0) }
    }
    override fun dry(p: Pixels) { bitmap(p).copyPixelsToBuffer(IntBuffer.wrap(p.at)); p.fresh = true }
    private fun bitmap(p: Pixels) = p.made as? Bitmap ?: Bitmap.createBitmap(p.width.toInt(), p.height.toInt(), Bitmap.Config.ARGB_8888).also { p.made = it }

    // ---- the rest of the phone ----

    override fun open(url: String) { runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } }
    private val clips get() = context.getSystemService(ClipboardManager::class.java)
    override fun copy(text: String) { clips.setPrimaryClip(ClipData.newPlainText("", text)) }
    override fun copied() = clips.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(context)?.toString().orEmpty()
    override fun later(f: F0<Void>) { main.post { f.call() } }
    override fun word(name: String) = word.invoke(name)
    @Suppress("DEPRECATION") override fun say(aloud: String) = announceForAccessibility(aloud)

    // ---- the keyboard ----

    private val typed: Editable = Editable.Factory.getInstance().newEditable("")
    private var writes = false; private var hides = false; private var tells: F3<String, Long, Long, Void>? = null; private var done: F0<Void>? = null
    private val keyboard get() = context.getSystemService(InputMethodManager::class.java)

    override fun type(text: String, from: Long, to: Long, secret: Boolean, changed: F3<String, Long, Long, Void>, done: F0<Void>) {
        tells = changed; this.done = done
        val fresh = !writes || typed.toString() != text || hides != secret
        writes = true; hides = secret
        if (typed.toString() != text) { BaseInputConnection.removeComposingSpans(typed); typed.replace(0, typed.length, text) }
        Selection.setSelection(typed, from.toInt().coerceIn(0, typed.length), to.toInt().coerceIn(0, typed.length))
        requestFocus()
        if (fresh) keyboard.restartInput(this) else marks()
        keyboard.showSoftInput(this, 0)
    }
    override fun quiet() { if (!writes) return; writes = false; tells = null; done = null; keyboard.hideSoftInputFromWindow(windowToken, 0); keyboard.restartInput(this) }

    private fun marks() = keyboard.updateSelection(this, Selection.getSelectionStart(typed), Selection.getSelectionEnd(typed), BaseInputConnection.getComposingSpanStart(typed), BaseInputConnection.getComposingSpanEnd(typed))
    private fun told() { marks(); Phones.phone = this; tells?.call(typed.toString(), Selection.getSelectionStart(typed).coerceAtLeast(0).toLong(), Selection.getSelectionEnd(typed).coerceAtLeast(0).toLong()); Snapshot.sendApplyNotifications() }

    override fun onCheckIsTextEditor() = writes
    override fun onCreateInputConnection(out: EditorInfo): InputConnection? {
        if (!writes) return null
        out.inputType = InputType.TYPE_CLASS_TEXT or if (hides) InputType.TYPE_TEXT_VARIATION_PASSWORD else InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
        out.imeOptions = EditorInfo.IME_ACTION_DONE or EditorInfo.IME_FLAG_NO_FULLSCREEN
        out.initialSelStart = Selection.getSelectionStart(typed); out.initialSelEnd = Selection.getSelectionEnd(typed)
        return object : BaseInputConnection(this, true) {
            private var deep = 0
            override fun getEditable() = typed
            private fun after(r: Boolean): Boolean { if (deep == 0) told(); return r }
            override fun beginBatchEdit(): Boolean { deep++; return true }
            override fun endBatchEdit(): Boolean { if (deep > 0 && --deep == 0) told(); return deep > 0 }
            override fun commitText(t: CharSequence, at: Int) = after(super.commitText(t.toString().replace('\n', ' '), at))
            override fun setComposingText(t: CharSequence, at: Int) = after(super.setComposingText(t, at))
            override fun finishComposingText() = after(super.finishComposingText())
            override fun deleteSurroundingText(a: Int, b: Int) = after(super.deleteSurroundingText(a, b))
            override fun setSelection(a: Int, b: Int) = after(super.setSelection(a, b))
            override fun performEditorAction(a: Int): Boolean { done?.call(); return true }
        }
    }

    override fun onKeyDown(code: Int, e: KeyEvent): Boolean {
        if (!writes) return super.onKeyDown(code, e)
        val a = minOf(Selection.getSelectionStart(typed), Selection.getSelectionEnd(typed)).coerceAtLeast(0); val b = maxOf(Selection.getSelectionStart(typed), Selection.getSelectionEnd(typed)).coerceAtLeast(0)
        when {
            code == KeyEvent.KEYCODE_ENTER -> done?.call()
            code == KeyEvent.KEYCODE_DEL -> { if (a != b) typed.delete(a, b) else if (a > 0) typed.delete(Character.offsetByCodePoints(typed, a, -1), a); told() }
            code == KeyEvent.KEYCODE_DPAD_LEFT -> { Selection.setSelection(typed, (a - 1).coerceAtLeast(0)); told() }
            code == KeyEvent.KEYCODE_DPAD_RIGHT -> { Selection.setSelection(typed, (b + 1).coerceAtMost(typed.length)); told() }
            e.unicodeChar != 0 && !e.isCtrlPressed -> { typed.replace(a, b, String(Character.toChars(e.unicodeChar))); told() }
            else -> return super.onKeyDown(code, e)
        }
        return true
    }

    // ---- for those who listen instead of looking ----

    private inner class Touch : ExploreByTouchHelper(this) {
        private var all: List<Told> = emptyList()
        private val on = context.getSystemService(android.view.accessibility.AccessibilityManager::class.java)
        private var last = 0L
        fun isEnabledHere(): Boolean { if (!on.isEnabled) return false; val n = SystemClock.uptimeMillis(); if (n - last < 400) return false; last = n; return true }
        private fun read() { Phones.phone = this@SwiftScreen; all = screen.elements().toList() }
        override fun getVirtualViewAt(x: Float, y: Float): Int { read(); val px = x / dots; val py = y / dots; val i = all.indexOfLast { px >= it.x && py >= it.y && px <= it.x + it.w && py <= it.y + it.h }; return if (i < 0) HOST_ID else i }
        override fun getVisibleVirtualViews(ids: MutableList<Int>) { read(); ids.addAll(all.indices) }
        override fun onPopulateNodeForVirtualView(id: Int, n: AccessibilityNodeInfoCompat) {
            val t = all.getOrNull(id)
            n.contentDescription = t?.label ?: " "
            val x = ((t?.x ?: 0.0) * dots).toInt(); val y = ((t?.y ?: 0.0) * dots).toInt()
            @Suppress("DEPRECATION") n.setBoundsInParent(Rect(x, y, x + ((t?.w ?: 1.0) * dots).toInt().coerceAtLeast(1), y + ((t?.h ?: 1.0) * dots).toInt().coerceAtLeast(1)))
            if (t == null) return
            n.className = when (t.role) { "button" -> "android.widget.Button"; "switch" -> "android.widget.Switch"; "slider" -> "android.widget.SeekBar"; "field" -> "android.widget.EditText"; else -> "android.widget.TextView" }
            if (t.role == "switch") { n.isCheckable = true; n.isChecked = t.state == "on" } else if (t.state.isNotEmpty()) n.stateDescription = t.state
            if (t.act != null) { n.isClickable = true; n.addAction(AccessibilityNodeInfoCompat.ACTION_CLICK) }
        }
        override fun onPerformActionForVirtualView(id: Int, action: Int, args: android.os.Bundle?): Boolean {
            if (action != AccessibilityNodeInfoCompat.ACTION_CLICK) return false
            Phones.phone = this@SwiftScreen; all.getOrNull(id)?.act?.call() ?: return false; Snapshot.sendApplyNotifications(); wake(); return true
        }
    }
    private val touch = Touch().also { ViewCompat.setAccessibilityDelegate(this, it) }
    override fun dispatchHoverEvent(e: MotionEvent) = touch.dispatchHoverEvent(e) || super.dispatchHoverEvent(e)

    // ---- the canvas ----

    private inner class Canvas2 : Paper {
        private lateinit var c: Canvas
        private var small = false
        private val fill = Paint(Paint.ANTI_ALIAS_FLAG); private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }
        private val image = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG); private val rect = RectF()
        // Where the corner is and how large a point is there.
        private var at = DoubleArray(96); private var n = 0

        fun on(c: Canvas, small: Boolean, x: Double, y: Double) { this.c = c; this.small = small; n = 0; at[0] = x; at[1] = y; at[2] = 1.0 }
        private fun push() { n += 3; if (n + 3 > at.size) at = at.copyOf(at.size * 2); at[n] = at[n - 3]; at[n + 1] = at[n - 2]; at[n + 2] = at[n - 1] }
        override fun small() = small
        override fun x() = at[n]
        override fun y() = at[n + 1]
        override fun save() { c.save(); push() }
        override fun layer(x: Double, y: Double, w: Double, h: Double, alpha: Double) { c.saveLayerAlpha(x.toFloat(), y.toFloat(), (x + w).toFloat(), (y + h).toFloat(), (alpha.coerceIn(0.0, 1.0) * 255).toInt()); push() }
        override fun restore() { c.restore(); n -= 3 }
        override fun move(x: Double, y: Double) { c.translate(x.toFloat(), y.toFloat()); at[n] += x * at[n + 2]; at[n + 1] += y * at[n + 2] }
        override fun zoom(x: Double, y: Double) { c.scale(x.toFloat(), y.toFloat()); at[n + 2] *= x }
        override fun turn(degrees: Double) = c.rotate(degrees.toFloat())
        override fun clip(x: Double, y: Double, w: Double, h: Double) { c.clipRect(x.toFloat(), y.toFloat(), (x + w).toFloat(), (y + h).toFloat()) }
        override fun clipTo(t: Trace) { c.clipPath(path(t)) }
        @Suppress("DEPRECATION") override fun sees(x: Double, y: Double, w: Double, h: Double) = !c.quickReject(x.toFloat(), y.toFloat(), (x + w).toFloat(), (y + h).toFloat(), Canvas.EdgeType.AA)
        override fun box(x: Double, y: Double, w: Double, h: Double, colour: Long) { fill.shader = null; fill.color = colour.toInt(); c.drawRect(x.toFloat(), y.toFloat(), (x + w).toFloat(), (y + h).toFloat(), fill) }

        private fun path(t: Trace): Path = t.made as? Path ?: Path().also { p ->
            var i = 0; val v = t.at
            for (k in 0 until t.count) when (t.steps[k].toInt()) {
                0 -> { p.moveTo(v[i].toFloat(), v[i + 1].toFloat()); i += 2 }
                1 -> { p.lineTo(v[i].toFloat(), v[i + 1].toFloat()); i += 2 }
                2 -> { p.cubicTo(v[i].toFloat(), v[i + 1].toFloat(), v[i + 2].toFloat(), v[i + 3].toFloat(), v[i + 4].toFloat(), v[i + 5].toFloat()); i += 6 }
                else -> p.close()
            }
            t.made = p
        }

        override fun fill(t: Trace, colour: Long) { fill.shader = null; fill.color = colour.toInt(); c.drawPath(path(t), fill) }
        override fun stroke(t: Trace, colour: Long, width: Double, from: Double, to: Double) {
            line.color = colour.toInt(); line.strokeWidth = width.toFloat()
            if (from <= 0.0 && to >= 1.0) return c.drawPath(path(t), line)
            val m = PathMeasure(path(t), false); val part = Path(); m.getSegment(m.length * from.toFloat(), m.length * to.toFloat(), part, true); c.drawPath(part, line)
        }
        private fun shaded(t: Trace, s: Shader) { fill.color = Color.BLACK; fill.shader = s; c.drawPath(path(t), fill); fill.shader = null }
        private fun places(r: Reals) = FloatArray(r.at.size) { r.at[it].toFloat() }
        override fun shade(t: Trace, colours: Wholes, places: Reals, ax: Double, ay: Double, bx: Double, by: Double) = shaded(t, LinearGradient(ax.toFloat(), ay.toFloat(), bx.toFloat(), by.toFloat(), colours.at, places(places), Shader.TileMode.CLAMP))
        override fun glow(t: Trace, colours: Wholes, places: Reals, x: Double, y: Double, r: Double) = shaded(t, RadialGradient(x.toFloat(), y.toFloat(), r.toFloat(), colours.at, places(places), Shader.TileMode.CLAMP))
        override fun write(text: String, from: Long, to: Long, x: Double, y: Double, face: Face, colour: Long) { if (to > from) { val p = paint(face); p.color = colour.toInt(); c.drawText(text, from.toInt(), to.toInt(), x.toFloat(), y.toFloat(), p) } }
        private fun draw(b: Bitmap, x: Double, y: Double, w: Double, h: Double, alpha: Double) { image.alpha = (alpha.coerceIn(0.0, 1.0) * 255).toInt(); rect.set(x.toFloat(), y.toFloat(), (x + w).toFloat(), (y + h).toFloat()); c.drawBitmap(b, null, rect, image) }
        override fun pixels(p: Pixels, x: Double, y: Double, w: Double, h: Double, alpha: Double) { val b = bitmap(p); if (p.fresh) { b.copyPixelsFromBuffer(IntBuffer.wrap(p.at)); p.fresh = false }; draw(b, x, y, w, h, alpha) }
        override fun picture(p: Picture, x: Double, y: Double, w: Double, h: Double, alpha: Double) { val b = (p as Loaded).let { if (small) it.soft else it.bitmap }; if (b != null && !b.isRecycled) draw(b, x, y, w, h, alpha) }
    }
}

/** Shows a view written in Swift. */
@Composable
internal fun SwiftUi(app: SwiftView, dark: Boolean, modifier: Modifier, top: Dp, bottom: Dp, close: () -> Unit, word: (String) -> String, cover: (String, Int, (Bitmap?) -> Unit) -> Bitmap?) {
    val shut by rememberUpdatedState(close); val say by rememberUpdatedState(word); val keys = WindowInsets.ime.getBottom(LocalDensity.current) / LocalDensity.current.density
    var view by remember { mutableStateOf<SwiftScreen?>(null) }
    AndroidView({ c ->
        SwiftScreen(c, app, dark, { shut() }, { say(it) }, cover).also { v ->
            view = v
            v.shade = { d -> var p = v.parent; while (p != null && p !is DialogWindowProvider) p = p.parent; (p as? DialogWindowProvider)?.window?.let { WindowCompat.getInsetsController(it, v).run { isAppearanceLightStatusBars = !d; isAppearanceLightNavigationBars = !d } } }
        }
    }, modifier) { it.fit(top.value.toDouble(), bottom.value.toDouble(), keys.toDouble(), dark) }
    PredictiveBackHandler { going ->
        try { going.collect { view?.lean(it.progress.toDouble()) }; if (view?.back() != true) shut() } catch (e: kotlinx.coroutines.CancellationException) { view?.lean(0.0); throw e }
    }
}

internal fun connect(context: Context) {
    SwiftState.maker = object : SwiftState.Maker { override fun <T> make(first: T) = object : SwiftState.Box<T> { private val v = mutableStateOf(first); override fun get() = v.value; override fun set(n: T) { v.value = n } } }
    val shelf = context.applicationContext.getSharedPreferences("swift", 0)
    Stores.shelf = object : Stores.Shelf {
        override fun read(key: String) = shelf.all[key].let { if (it is String && it.startsWith("d:")) it.drop(2).toDoubleOrNull() else if (it is String) it.removePrefix("s:") else it }
        override fun write(key: String, v: Any?) = shelf.edit().run { when (v) { null -> remove(key); is Long -> putLong(key, v); is Boolean -> putBoolean(key, v); is Double -> putString(key, "d:$v"); else -> putString(key, "s:$v") } }.apply()
    }
    Rt.out = java.util.function.Consumer { android.util.Log.i("Swift", it.trimEnd()) }
}
