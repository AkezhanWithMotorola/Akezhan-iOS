package com.lormusic.app.swiftui

import androidx.compose.animation.core.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.toRect
import androidx.compose.ui.graphics.*
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.akezhan.swift.ui.Anim
import com.akezhan.swift.ui.Node

/** What a view inherits from those around it. */
@Immutable
internal data class Look(
    val dark: Boolean,
    val desk: Desk,
    val tint: Color,
    val type: Type = Type(17f, 400),
    val ink: Node? = null,
    val align: TextAlign = TextAlign.Start,
    val lines: Int = Int.MAX_VALUE,
    val gap: Float = 0f,
    val enabled: Boolean = true,
    val button: Any = "automatic",
    val list: String = "insetGrouped",
    val clear: Boolean = false,
    val picker: String = "menu",
    val field: String = "plain",
    val progress: String = "circular",
    val scale: Float = 1f,
    val bare: Boolean = false,
    val objects: List<Any> = emptyList(),
    val anim: Node? = null,
    /** What the bars cover: whoever scrolls keeps his ends clear of it. */
    val top: Dp = 0.dp,
    val bottom: Dp = 0.dp,
    val page: Page? = null,
    val reader: Reader? = null,
    val inRow: Boolean = false,
    val across: Boolean = false,
    val dismiss: () -> Unit = {},
) {
    val label get() = if (dark) Color.White else Color.Black
    val faint get() = if (dark) Color(0x99EBEBF5) else Color(0x993C3C43)
    val line get() = if (dark) Color(0x99545458) else Color(0x4A3C3C43)
    val fill get() = if (dark) Color(0x3D767680) else Color(0x1F767680)
    val ground get() = if (dark) Color.Black else Color(0xFFF2F2F7)
    val card get() = if (dark) Color(0xFF1C1C1E) else Color.White
    val plain get() = if (dark) Color.Black else Color.White
    val glass get() = if (dark) Color(0xD92A2A2E) else Color(0xE6FCFCFE)
    val rim get() = if (dark) Color(0x29FFFFFF) else Color(0x14000000)
}

internal data class Type(val size: Float, val weight: Int, val italic: Boolean = false, val digits: Boolean = false, val family: FontFamily? = null, val under: Boolean = false, val through: Boolean = false)

internal val LocalLook = compositionLocalOf<Look> { error("no SwiftUi around") }

// ---- fonts ----

/** The sizes of iOS at its usual setting. */
private val STYLES = mapOf("largeTitle" to Type(34f, 400), "title" to Type(28f, 400), "title2" to Type(22f, 400), "title3" to Type(20f, 400), "headline" to Type(17f, 600), "body" to Type(17f, 400), "callout" to Type(16f, 400), "subheadline" to Type(15f, 400), "footnote" to Type(13f, 400), "caption" to Type(12f, 400), "caption2" to Type(11f, 400))

internal fun weight(s: String?) = when (s) { "ultraLight" -> 200; "light" -> 300; "medium" -> 500; "semibold" -> 600; "bold" -> 700; "heavy" -> 800; "black" -> 900; else -> 400 }

internal fun type(n: Node, was: Type): Type = when {
    n.kind == "Font+" -> { val t = type(n.arg(0), was); when (n.arg<String>(1)) { "weight" -> t.copy(weight = weight(n.arg(2))); "italic" -> t.copy(italic = true); else -> t.copy(digits = true) } }
    n.args.size == 1 -> STYLES[n.arg<String>(0)]!!.copy(under = was.under, through = was.through)
    else -> Type(n.arg<Double>(0).toFloat(), weight(n.arg(1)), family = when (n.arg<String?>(2)) { "monospaced" -> FontFamily.Monospace; "serif" -> FontFamily.Serif; else -> null }, under = was.under, through = was.through)
}

@Composable
internal fun Look.text(): TextStyle {
    val t = type; val base = if (t.size >= 20f) androidx.compose.material3.MaterialTheme.typography.titleLarge else androidx.compose.material3.MaterialTheme.typography.bodyLarge
    val style = base.copy(fontSize = t.size.sp, lineHeight = (t.size * (if (t.size >= 28f) 1.2f else 1.28f) + gap).sp, fontWeight = FontWeight(t.weight), fontStyle = if (t.italic) FontStyle.Italic else FontStyle.Normal, letterSpacing = (if (t.size >= 20f) -.012f * t.size else -.01f * t.size).sp, textAlign = align,
        fontFamily = t.family ?: base.fontFamily, fontFeatureSettings = if (t.digits) "tnum" else null, textDecoration = when { t.under && t.through -> TextDecoration.combine(listOf(TextDecoration.Underline, TextDecoration.LineThrough)); t.under -> TextDecoration.Underline; t.through -> TextDecoration.LineThrough; else -> null })
    val b = ink?.takeIf { it.kind.startsWith("LinearGradient") } ?: return style.copy(color = colour(ink))
    return style.copy(brush = brush(b))
}

// ---- colours ----

private fun Look.named(name: String): Color = when (name) {
    "red" -> if (dark) Color(0xFFFF453A) else Color(0xFFFF3B30)
    "orange" -> if (dark) Color(0xFFFF9F0A) else Color(0xFFFF9500)
    "yellow" -> if (dark) Color(0xFFFFD60A) else Color(0xFFFFCC00)
    "green" -> if (dark) Color(0xFF30D158) else Color(0xFF34C759)
    "mint" -> if (dark) Color(0xFF63E6E2) else Color(0xFF00C7BE)
    "teal" -> if (dark) Color(0xFF40CBE0) else Color(0xFF30B0C7)
    "cyan" -> if (dark) Color(0xFF64D2FF) else Color(0xFF32ADE6)
    "blue" -> if (dark) Color(0xFF0A84FF) else Color(0xFF007AFF)
    "indigo" -> if (dark) Color(0xFF5E5CE6) else Color(0xFF5856D6)
    "purple" -> if (dark) Color(0xFFBF5AF2) else Color(0xFFAF52DE)
    "pink" -> if (dark) Color(0xFFFF375F) else Color(0xFFFF2D55)
    "brown" -> if (dark) Color(0xFFAC8E68) else Color(0xFFA2845E)
    "gray" -> Color(0xFF8E8E93)
    "white" -> Color.White
    "black" -> Color.Black
    "clear" -> Color.Transparent
    "primary" -> label
    "secondary" -> faint
    "tertiary" -> if (dark) Color(0x4DEBEBF5) else Color(0x4D3C3C43)
    "accent" -> tint
    "shadow" -> Color(0x54000000)
    "thin" -> if (dark) Color(0x8C3A3A3E) else Color(0xA6FFFFFF)
    "regular" -> if (dark) Color(0xBF2C2C30) else Color(0xCCF8F8FA)
    "thick" -> if (dark) Color(0xE6262628) else Color(0xE6FAFAFC)
    else -> Color.Gray
}

internal fun Look.colour(n: Node?): Color = when {
    n == null -> label
    n.kind == "Color" -> named(n.arg(0))
    n.kind == "Color+" -> colour(n.arg(0)).let { it.copy(alpha = it.alpha * n.arg<Double>(1).toFloat().coerceIn(0f, 1f)) }
    n.kind.startsWith("Colorred") -> Color(n.arg<Double>(0).unit(), n.arg<Double>(1).unit(), n.arg<Double>(2).unit(), n.arg<Double>(3).unit())
    n.kind.startsWith("Colorhue") -> Color.hsv((n.arg<Double>(0) * 360).toFloat().coerceIn(0f, 360f), n.arg<Double>(1).unit(), n.arg<Double>(2).unit(), n.arg<Double>(3).unit())
    n.kind == "Colorwhite" -> n.arg<Double>(0).unit().let { Color(it, it, it) }
    n.kind.startsWith("LinearGradient") -> colour(n.arg<com.akezhan.swift.SwiftArray<Node>>(0).first())
    else -> label
}
private fun Double.unit() = toFloat().coerceIn(0f, 1f)

internal fun isColour(n: Node) = n.kind.startsWith("Color") || n.kind.startsWith("LinearGradient")

internal fun Look.brush(n: Node?): Brush {
    if (n == null || !n.kind.startsWith("LinearGradient")) return SolidColor(colour(n))
    val a = place(n.arg(1)); val b = place(n.arg(2)); val c = n.arg<com.akezhan.swift.SwiftArray<Node>>(0).toList().map { colour(it) }
    return object : ShaderBrush() { override fun createShader(size: Size) = LinearGradientShader(Offset(a.x * size.width, a.y * size.height), Offset(b.x * size.width, b.y * size.height), if (c.size > 1) c else listOf(c[0], c[0])) }
}

/** A word of UnitPoint or Alignment as a part of the width and the height. */
internal fun place(word: String?): Offset { val w = word.orEmpty().lowercase(); return Offset(if ("leading" in w) 0f else if ("trailing" in w) 1f else .5f, if ("top" in w) 0f else if ("bottom" in w) 1f else .5f) }

// ---- shapes ----

internal class Outlined(private val n: Node) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val m = size.minDimension
        return when (n.kind) {
            "Circle" -> Outline.Rounded(androidx.compose.ui.geometry.RoundRect(androidx.compose.ui.geometry.Rect(Offset((size.width - m) / 2, (size.height - m) / 2), Size(m, m)), CornerRadius(m / 2)))
            "Capsule" -> Outline.Rounded(androidx.compose.ui.geometry.RoundRect(size.toRect(), CornerRadius(m / 2)))
            "Ellipse" -> Outline.Generic(Path().apply { addOval(size.toRect()) })
            "RoundedRectangle" -> Outline.Generic(squircle(size, minOf(with(density) { n.arg<Double>(0).dp.toPx() }, m / 2)))
            else -> Outline.Rectangle(size.toRect())
        }
    }
    override fun equals(other: Any?) = other is Outlined && other.n == n
    override fun hashCode() = n.hashCode()
}

/** The corners of iOS begin to bend earlier than a quarter of a circle and more softly. */
internal fun squircle(size: Size, r: Float) = Path().apply {
    val w = size.width; val h = size.height; val k = minOf(r * 1.28f, size.minDimension / 2); val c = k * .32f
    moveTo(k, 0f); lineTo(w - k, 0f); cubicTo(w - c, 0f, w, c, w, k); lineTo(w, h - k); cubicTo(w, h - c, w - c, h, w - k, h); lineTo(k, h); cubicTo(c, h, 0f, h - c, 0f, h - k); lineTo(0f, k); cubicTo(0f, c, c, 0f, k, 0f); close()
}

internal fun shape(n: Node?): Shape = if (n == null) RectangleShape else Outlined(if (n.of is Node && n.kind.startsWith("trim")) n.of as Node else n)

// ---- motion ----

/** How a change which happens now should look: as withAnimation just said, as .animation says, or at once. */
internal fun <T> Look.motion(): AnimationSpec<T> {
    val just = System.nanoTime() - Anim.at < 250_000_000L
    return spec(if (just) Anim.how else anim)
}
internal fun <T> spec(n: Node?): AnimationSpec<T> {
    if (n == null) return snap()
    val s = n.arg<Double>(1).toFloat()
    return when (n.arg<String>(0)) {
        "spring" -> spring((n.arg<Double?>(2) ?: 1.0).toFloat().coerceAtLeast(.05f), (6.2832f / s.coerceAtLeast(.05f)).let { it * it })
        "bouncy" -> spring(.7f, (6.2832f / s).let { it * it })
        "linear" -> tween((s * 1000).toInt(), easing = LinearEasing)
        "easeOut" -> tween((s * 1000).toInt(), easing = CubicBezierEasing(0f, 0f, .58f, 1f))
        else -> tween((s * 1000).toInt(), easing = CubicBezierEasing(.42f, 0f, .58f, 1f))
    }
}
@Composable internal fun Look.moved(v: Float): State<Float> = animateFloatAsState(v, motion(), label = "swift")
