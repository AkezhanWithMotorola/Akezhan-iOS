package com.lormusic.app

import android.animation.TimeInterpolator
import android.animation.ValueAnimator
import android.app.Activity
import android.app.Application
import android.app.Dialog
import android.content.Context
import android.content.ContextWrapper
import android.content.res.Configuration
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PathMeasure
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.view.WindowManager
import android.view.animation.AccelerateDecelerateInterpolator
import android.view.animation.PathInterpolator
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import java.lang.ref.WeakReference
import kotlin.math.min

/** The small messages of iOS 17: a rounded piece of frosted glass low on the screen, whose sign draws itself. Sizes, colours and times are those of AlertKit (MIT, github.com/sparrowcode/AlertKit). */
internal object Toasts {
    enum class Sign { DONE, ERROR, HEART, WAIT, NONE }

    private val main by lazy { Handler(Looper.getMainLooper()) }
    private var front: WeakReference<Activity>? = null
    private var shown: Dialog? = null
    private val away = Runnable { hide() }

    fun watch(app: Application) = app.registerActivityLifecycleCallbacks(object : Application.ActivityLifecycleCallbacks {
        override fun onActivityResumed(a: Activity) { front = WeakReference(a) }
        // A window may not outlive its activity.
        override fun onActivityDestroyed(a: Activity) { if (front?.get() === a) { front = null; drop() } }
        override fun onActivityStopped(a: Activity) { if (front?.get() === a) drop() }
        override fun onActivityCreated(a: Activity, state: Bundle?) = Unit
        override fun onActivityStarted(a: Activity) = Unit
        override fun onActivityPaused(a: Activity) = Unit
        override fun onActivitySaveInstanceState(a: Activity, state: Bundle) = Unit
    })

    fun done(context: Context, title: String, subtitle: String? = null) = show(context, title, subtitle, Sign.DONE)
    fun error(context: Context, title: String, subtitle: String? = null) = show(context, title, subtitle, Sign.ERROR)

    /** Says it; what was said before goes away. With [Sign.WAIT] it stays until the next one or [hide]. */
    fun show(context: Context, title: String, subtitle: String? = null, sign: Sign = signOf(title)) {
        if (Looper.myLooper() != Looper.getMainLooper()) { main.post { show(context, title, subtitle, sign) }; return }
        val activity = (front?.get() ?: context.activity())?.takeUnless { it.isFinishing || it.isDestroyed }
        val ok = activity != null && runCatching { open(activity, title, subtitle, sign) }.onFailure { drop() }.isSuccess
        // Outside of the app there is only what Android offers.
        if (!ok) runCatching { Toast.makeText(context.applicationContext, title, Toast.LENGTH_SHORT).show() }
    }

    fun hide() {
        main.removeCallbacks(away)
        val dialog = shown ?: return; shown = null
        val decor = dialog.window?.decorView ?: return close(dialog)
        if (Build.VERSION.SDK_INT >= 31) dialog.window?.setBackgroundBlurRadius(0)
        decor.animate().alpha(0f).scaleX(.8f).scaleY(.8f).setDuration(200).withEndAction { close(dialog) }.start()
        // An animation which never ends, because the screen went dark, must not leave the window there.
        main.postDelayed({ close(dialog) }, 600)
    }

    private fun drop() { main.removeCallbacks(away); shown?.let(::close); shown = null }
    private fun close(dialog: Dialog) { runCatching { if (dialog.isShowing) dialog.dismiss() } }

    private fun open(activity: Activity, title: String, subtitle: String?, sign: Sign) {
        drop()
        val dp = activity.resources.displayMetrics.density
        val dark = this.dark ?: (activity.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES)
        val dialog = Dialog(activity, android.R.style.Theme_Translucent_NoTitleBar)
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
        val view = ToastView(activity, title, subtitle, sign, dark).apply { setOnClickListener { hide() } }
        dialog.setContentView(view)
        val window = dialog.window ?: return
        val blurs = Build.VERSION.SDK_INT >= 31 && activity.windowManager.isCrossWindowBlurEnabled
        window.setBackgroundDrawable(GradientDrawable().apply { cornerRadius = 14 * dp; setColor(if (dark) (if (blurs) 0xA6262628 else 0xF5262628).toInt() else (if (blurs) 0xB3F2F2F4 else 0xFAF2F2F4).toInt()) })
        if (blurs) window.setBackgroundBlurRadius((30 * dp).toInt())
        window.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
        window.addFlags(WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN)
        window.setLayout(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        window.setGravity(Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL)
        val bars = if (Build.VERSION.SDK_INT >= 30) activity.window.decorView.rootWindowInsets?.getInsets(android.view.WindowInsets.Type.navigationBars() or android.view.WindowInsets.Type.ime())?.bottom ?: 0
            else @Suppress("DEPRECATION") (activity.window.decorView.rootWindowInsets?.systemWindowInsetBottom ?: 0)
        window.attributes = window.attributes.apply { y = bars + ((64 + above) * dp).toInt(); windowAnimations = 0 }
        window.decorView.apply { alpha = 0f; scaleX = .8f; scaleY = .8f }
        dialog.show(); shown = dialog
        window.decorView.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(200).setInterpolator(PathInterpolator(.42f, 0f, .58f, 1f)).start()
        view.draw()
        when (sign) { Sign.ERROR -> view.haptic(Haptic.OFF); Sign.DONE, Sign.HEART -> view.haptic(Haptic.ON); else -> Unit }
        view.announceForAccessibility(title)
        // Long sentences need longer than the second and a half of a word.
        if (sign != Sign.WAIT) main.postDelayed(away, (1500L + 28L * (title.length + (subtitle?.length ?: 0) - 24).coerceIn(0, 90)))
    }

    /** What stands at the bottom of the screen above the bar of the system, in dp: the dock and the small player. */
    @Volatile var above = 0
    /** Whether the app itself is dark, whatever the phone is; null as long as it has not said so. */
    @Volatile var dark: Boolean? = null

    private tailrec fun Context.activity(): Activity? = when (this) { is Activity -> this; is ContextWrapper -> baseContext.activity(); else -> null }

    private val wrong = Regex("не удалось|не вдалося|ошибк|помилк|неверн|невірн|failed|could ?n.t|error|invalid|nicht heruntergeladen|konnte|fehler|ungültig|nie udało|błąd|nieprawid|қате|болмады", RegexOption.IGNORE_CASE)
    private val liked = Regex("добавлено в (общее )?(избран|любим)|додано до (улюбл|загального обран)|added to (unified )?favo|zu (gemeinsamen )?favoriten hinzu|dodano do (wspólnych )?ulub|таңдаулыларға қосылды", RegexOption.IGNORE_CASE)
    fun signOf(text: String) = when { wrong.containsMatchIn(text) -> Sign.ERROR; liked.containsMatchIn(text) -> Sign.HEART; else -> Sign.DONE }
}

/** What stands inside: the sign on the left, a line of 17 and a smaller one under it. */
internal class ToastView(context: Context, title: String, subtitle: String?, sign: Toasts.Sign, dark: Boolean) : LinearLayout(context) {
    private val dp = resources.displayMetrics.density
    private val icon: SignView?
    private val widest = min(resources.displayMetrics.widthPixels * .8f, 270 * dp).toInt()

    init {
        val colour = if (dark) 0xFFA9A9AB.toInt() else 0xFF585758.toInt()
        orientation = HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
        val side = (17 * dp).toInt(); val edge = ((if (subtitle == null) 13 else 15) * dp).toInt()
        setPadding(side, edge, side + if (sign == Toasts.Sign.NONE) 0 else (3 * dp).toInt(), edge)
        icon = if (sign == Toasts.Sign.NONE) null else SignView(context, sign, colour).also { addView(it, LayoutParams((20 * dp).toInt(), (20 * dp).toInt()).apply { marginEnd = (12 * dp).toInt() }) }
        val lines = LinearLayout(context).apply { orientation = VERTICAL }
        fun line(text: String, size: Float, weight: Int, many: Int) = TextView(context).apply {
            this.text = text; setTextColor(colour); textSize = size; maxLines = many; ellipsize = TextUtils.TruncateAt.END; includeFontPadding = false
            typeface = runCatching { androidx.core.content.res.ResourcesCompat.getFont(context, R.font.inter) }.getOrNull().let { if (Build.VERSION.SDK_INT >= 28) android.graphics.Typeface.create(it, weight, false) else android.graphics.Typeface.create(it, if (weight > 500) 1 else 0) }
        }
        lines.addView(line(title, 15f, 600, 4), LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT))
        subtitle?.let { lines.addView(line(it, 13f, 400, 3), LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT).apply { topMargin = (4 * dp).toInt() }) }
        addView(lines, LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f).apply { width = LayoutParams.WRAP_CONTENT; weight = 0f })
    }

    override fun onMeasure(width: Int, height: Int) = super.onMeasure(MeasureSpec.makeMeasureSpec(if (MeasureSpec.getMode(width) == MeasureSpec.UNSPECIFIED) widest else min(widest, MeasureSpec.getSize(width)), MeasureSpec.AT_MOST), height)

    fun draw() { icon?.start() }
    /** Every line drawn to its end, for a picture. */
    fun drawn() { icon?.finish() }
}

/** The tick, the cross, the heart and the wheel, each drawn as iOS does it. */
private class SignView(context: Context, private val sign: Toasts.Sign, colour: Int) : View(context) {
    private val pen = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = colour; strokeWidth = 3 * resources.displayMetrics.density; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND; style = if (sign == Toasts.Sign.HEART) Paint.Style.FILL else Paint.Style.STROKE }
    private var part = 0f; private var runner: ValueAnimator? = null
    private var lines = emptyList<Path>()

    override fun onSizeChanged(w: Int, h: Int, oldW: Int, oldH: Int) {
        val s = w.toFloat(); val inset = pen.strokeWidth / 2
        fun path(vararg p: Float) = Path().apply { moveTo(p[0], p[1]); for (i in 2 until p.size step 2) lineTo(p[i], p[i + 1]) }
        lines = when (sign) {
            Toasts.Sign.DONE -> listOf(path(s * .1f, s * .54f, s * .38f, s * .80f, s - inset, s * .22f))
            Toasts.Sign.ERROR -> { val a = s * .14f; val b = s * .86f; listOf(path(a, a, b, b), path(a, b, b, a)) }
            Toasts.Sign.HEART -> listOf(Path().apply {
                fun x(v: Double) = (v * s).toFloat()
                moveTo(x(.5), x(.95)); cubicTo(x(.17), x(.66), x(.0), x(.5), x(.0), x(.3)); cubicTo(x(.0), x(.14), x(.12), x(.03), x(.275), x(.03)); cubicTo(x(.36), x(.03), x(.445), x(.07), x(.5), x(.135))
                cubicTo(x(.555), x(.07), x(.64), x(.03), x(.725), x(.03)); cubicTo(x(.88), x(.03), x(1.0), x(.14), x(1.0), x(.3)); cubicTo(x(1.0), x(.5), x(.83), x(.66), x(.5), x(.95)); close()
            })
            else -> emptyList()
        }
    }

    fun start() {
        val wheel = sign == Toasts.Sign.WAIT
        val ease: TimeInterpolator = when { wheel -> TimeInterpolator { it }; sign == Toasts.Sign.HEART -> android.view.animation.OvershootInterpolator(2.4f); else -> AccelerateDecelerateInterpolator() }
        runner = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = when (sign) { Toasts.Sign.WAIT -> 1000; Toasts.Sign.ERROR -> 440; Toasts.Sign.HEART -> 420; else -> 300 }
            if (wheel) repeatCount = ValueAnimator.INFINITE else startDelay = 120
            interpolator = ease; addUpdateListener { part = it.animatedValue as Float; invalidate() }; start()
        }
    }
    fun finish() { runner?.cancel(); part = 1f; invalidate() }
    override fun onDetachedFromWindow() { runner?.cancel(); super.onDetachedFromWindow() }

    override fun onDraw(canvas: Canvas) {
        when (sign) {
            Toasts.Sign.WAIT -> for (i in 0 until 8) {
                val late = ((part * 8).toInt() - i + 8) % 8
                pen.alpha = (255 * (1f - late * .11f)).toInt(); pen.strokeWidth = width * .11f
                canvas.save(); canvas.rotate(i * 45f, width / 2f, height / 2f); canvas.drawLine(width / 2f, height * .08f, width / 2f, height * .28f, pen); canvas.restore()
            }
            Toasts.Sign.HEART -> { canvas.save(); canvas.scale(part, part, width / 2f, height / 2f); lines.forEach { canvas.drawPath(it, pen) }; canvas.restore() }
            else -> lines.forEachIndexed { i, line ->
                // The second stroke of the cross follows the first.
                val done = (part * lines.size - i).coerceIn(0f, 1f); if (done == 0f) return@forEachIndexed
                val measure = PathMeasure(line, false); val piece = Path(); measure.getSegment(0f, measure.length * done, piece, true); canvas.drawPath(piece, pen)
            }
        }
    }
}
