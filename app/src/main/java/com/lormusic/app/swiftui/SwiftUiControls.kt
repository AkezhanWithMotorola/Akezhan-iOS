package com.lormusic.app.swiftui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.foundation.gestures.awaitHorizontalTouchSlopOrCancellation
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.*
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import com.akezhan.swift.*
import com.akezhan.swift.ui.*
import com.lormusic.app.Haptic
import com.lormusic.app.haptic
import com.lormusic.app.ui.components.IosSpinner
import kotlin.math.roundToInt

@Composable
internal fun Control(n: Node, m: Modifier) {
    val look = LocalLook.current
    when (n.kind) {
        "ToggleisOn" -> { val on = n.arg<Binding<Boolean>>(1); if (look.bare) Switch(on.get(), look, m) { on.set(it) } else Between(m, { Words(n.arg<Any>(0)) }) { Switch(on.get(), look) { on.set(it) } } }
        "Slider" -> SliderView(n, m)
        "Stepper" -> { val v = n.arg<Binding<Long>>(1); val r = n.arg<SwiftRange<Long>?>(2); val by = n.arg<Long>(3)
            Between(m, { Words(n.arg<Any>(0)) }) { Row(Modifier.clip(CircleShapeOf).background(look.fill), verticalAlignment = Alignment.CenterVertically) { val view = LocalView.current
                for (s in listOf(-1, 1)) { val next = v.get() + s * by; val can = r == null || next in r.lower..r.upper
                    Box(Modifier.size(46.dp, 32.dp).clickable(can) { view.haptic(Haptic.TICK); v.set(next) }, Alignment.Center) { Icon(Symbols[if (s < 0) "minus" else "plus"], null, Modifier.size(19.dp), tint = look.label.copy(alpha = if (can) 1f else .3f)) }
                    if (s < 0) Box(Modifier.size(1.dp, 18.dp).background(look.line)) } } } }
        "TextField" -> Field(n.arg(1), n.arg(0), n.arg(2), m)
        "Picker" -> Choose(n, m)
        "ProgressView" -> { val v = n.arg<Double?>(1)
            if (v == null) Column(m, horizontalAlignment = Alignment.CenterHorizontally) { IosSpinner(color = look.faint); n.arg<String?>(0)?.let { With(look.copy(ink = Node.color("secondary"), type = Type(13f, 400))) { Words(it) } } }
            else { val part by look.moved((v / n.arg<Double>(2)).toFloat().coerceIn(0f, 1f)); Box(m.then(Stretch(true, false)).height(6.dp).drawBehind { drawRoundRect(look.fill, cornerRadius = CornerRadius(size.height)); drawRoundRect(look.tint, size = Size(size.width * part, size.height), cornerRadius = CornerRadius(size.height)) }) } }
        "Menu" -> { var open by remember { mutableStateOf(false) }; Box(m.tapped(look.enabled, null) { open = true }) { With(look.copy(ink = look.ink ?: tone(look.tint))) { Words(n.arg<Any>(0)) }; if (open) Popped({ open = false }) { MenuRows(n.arg(1)) { open = false } } } }
        "DisclosureGroupcontent" -> { var open by remember { mutableStateOf(false) }; val turn by animateFloatAsState(if (open) 90f else 0f, label = "open")
            Column(m.fillMaxWidth()) { Row(Modifier.fillMaxWidth().tapped(true, null) { open = !open }, verticalAlignment = Alignment.CenterVertically) { Box(Modifier.weight(1f)) { Words(n.arg<Any>(0)) }; Icon(Symbols["chevron.right"], null, Modifier.size(22.dp).graphicsLayer { rotationZ = turn }, tint = look.tint) }
                androidx.compose.animation.AnimatedVisibility(open) { Stack(false, 10.dp, 0f, Modifier.padding(top = 10.dp)) { With(look.copy(inRow = false)) { Content(n.arg(1)) } } } } }
        "Heading" -> Box(Modifier.padding(start = 32.dp, end = 32.dp, top = 22.dp, bottom = 8.dp)) { With(look.copy(type = if (look.list == "plain") Type(20f, 700) else Type(17f, 600))) { Words(n.arg<Any>(0)) } }
        "Footing" -> Box(Modifier.padding(start = 32.dp, end = 32.dp, top = 8.dp)) { With(look.copy(type = Type(13f, 400), ink = Node.color("secondary"))) { Words(n.arg<Any>(0)) } }
        "Gap" -> Spacer(Modifier.height(24.dp))
        "LazyVStack" -> Stack(false, n.arg<Double?>(1)?.dp ?: 8.dp, place(n.arg(0)).x, m) { With(look.copy(across = false)) { Content(n.arg(2)) } }
        else -> error("SwiftUI: ${n.kind} cannot be shown")
    }
}

/** A name on the left, what belongs to it on the right. */
@Composable
private fun Between(m: Modifier, left: @Composable () -> Unit, right: @Composable () -> Unit) = Row(m.fillMaxWidth(), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) { Box(Modifier.weight(1f)) { left() }; right() }

/** The switch of iOS 26: a wide thumb. */
@Composable
private fun Switch(on: Boolean, look: Look, m: Modifier = Modifier, set: (Boolean) -> Unit) {
    val view = LocalView.current; val at by animateFloatAsState(if (on) 1f else 0f, spring(.78f, 520f), label = "switch"); val back by animateColorAsState(if (on) look.colour(Node.color("green")) else look.fill, label = "switch")
    Box(m.size(64.dp, 28.dp).toggleable(on, remember { MutableInteractionSource() }, null, look.enabled, Role.Switch) { view.haptic(if (it) Haptic.ON else Haptic.OFF); set(it) }.clip(CircleShapeOf).background(back)) {
        Box(Modifier.offset { IntOffset((2.dp + 21.dp * at).roundToPx(), 2.dp.roundToPx()) }.size(39.dp, 24.dp).shadow(2.dp, CircleShapeOf).background(Color.White, CircleShapeOf))
    }
}

@Composable
private fun SliderView(n: Node, m: Modifier) {
    val look = LocalLook.current; val value = n.arg<Binding<Double>>(0); val r = n.arg<SwiftRange<Double>>(1); val low = r.lower; val high = r.upper.let { if (it > low) it else low + 1 }; val step = n.arg<Double?>(2); val told by rememberUpdatedState(n.arg<F1<Boolean, Void>?>(3))
    val set by rememberUpdatedState { p: Float -> val v = low + (high - low) * p.coerceIn(0f, 1f); value.set(if (step == null) v else (low + Math.rint((v - low) / step) * step).coerceIn(low, high)) }
    var held by remember { mutableStateOf(false) }; val part = { ((value.get().coerceIn(low, high) - low) / (high - low)).toFloat() }; val thick by animateDpAsState(if (held) 8.dp else 6.dp, label = "slider"); val grown by animateFloatAsState(if (held) 1.12f else 1f, spring(.6f, 400f), label = "slider")
    Box(m.then(Stretch(true, false)).height(28.dp).semantics { progressBarRangeInfo = ProgressBarRangeInfo(part(), 0f..1f); setProgress { set(it); true } }.pointerInput(look.enabled) {
        if (look.enabled) awaitEachGesture {
            val d = awaitFirstDown(); val thumb = 38.dp.toPx(); val from = part(); var moved = 0f
            val s = awaitHorizontalTouchSlopOrCancellation(d.id) { c, o -> c.consume(); moved = o } ?: return@awaitEachGesture
            held = true; told?.call(true); val start = from + moved / (size.width - thumb); set(start)
            horizontalDrag(s.id) { c -> set(from + (c.position.x - d.position.x) / (size.width - thumb)); c.consume() }
            held = false; told?.call(false)
        }
    }.drawBehind {
        val t = thick.toPx(); val y = (size.height - t) / 2; val w = 38.dp.toPx(); val x = (size.width - w) * part() + w / 2
        drawRoundRect(look.fill, Offset(0f, y), Size(size.width, t), CornerRadius(t)); drawRoundRect(look.tint, Offset(0f, y), Size(x, t), CornerRadius(t))
    }) { Box(Modifier.offset { val w = 38.dp.toPx(); IntOffset(0, 2.dp.roundToPx()) }.graphicsLayer { translationX = 0f }.fillMaxWidth()) { Thumb(part, grown) } }
}
@Composable
private fun Thumb(part: () -> Float, grown: Float) = androidx.compose.ui.layout.Layout({ Box(Modifier.graphicsLayer { scaleX = grown; scaleY = grown }.shadow(3.dp, CircleShapeOf).background(Color.White, CircleShapeOf)) }) { ms, c -> val p = ms[0].measure(Constraints.fixed(38.dp.roundToPx(), 24.dp.roundToPx())); layout(c.maxWidth, p.height) { p.place(((c.maxWidth - p.width) * part()).roundToInt(), 0) } }

@Composable
internal fun Field(text: Binding<String>, hint: String, secret: Boolean, m: Modifier) {
    val look = LocalLook.current; val style = look.text(); val box = if (look.field == "roundedBorder") Modifier.border(.5.dp, look.line, RoundedOf(10.dp, 10.dp)).padding(horizontal = 10.dp, vertical = 8.dp) else Modifier
    // What was typed stays here until Swift has it: otherwise the cursor jumps.
    var shown by remember { mutableStateOf(androidx.compose.ui.text.input.TextFieldValue(text.get())) }; val now = text.get(); if (shown.text != now) shown = shown.copy(text = now, selection = androidx.compose.ui.text.TextRange(now.length))
    BasicTextField(shown, { shown = it; if (it.text != text.get()) text.set(it.text) }, m.then(Stretch(true, false)).then(box), look.enabled, textStyle = style, singleLine = true, cursorBrush = SolidColor(look.tint), visualTransformation = if (secret) PasswordVisualTransformation() else VisualTransformation.None, decorationBox = { f -> Box(contentAlignment = Alignment.CenterStart) { if (shown.text.isEmpty()) Text(hint, style = style.copy(color = look.faint.copy(alpha = .5f)), maxLines = 1); f() } })
}

@Composable
internal fun SearchField(text: Binding<String>, hint: String, m: Modifier) {
    val look = LocalLook.current
    Row(m.fillMaxWidth().height(44.dp).background(look.fill, CircleShapeOf).padding(horizontal = 12.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
        Icon(Symbols["magnifyingglass"], null, Modifier.size(22.dp), tint = look.faint); Field(text, hint, false, Modifier.weight(1f))
        if (text.get().isNotEmpty()) Icon(Symbols["xmark.circle.fill"], null, Modifier.size(20.dp).tapped(true, null) { text.set("") }, tint = look.faint)
    }
}

// ---- choosing ----

private class Choice(val tag: Any?, val item: Views.Item)
private fun choices(all: List<Views.Item>): List<Choice> = all.flatMap { i ->
    var v = i.view; var tag: Any? = null; var found = false
    while (v is Node && v.of != null) { if (v.kind == "tag") { tag = v.arg(0); found = true }; v = v.of }
    val n = v as? Node
    when (n?.kind) { "ForEach" -> { val (seq, how) = rows(n); seq.toList().flatMap { e -> one(how.second, e).let { r -> choices(r).map { if (it.tag != null) it else Choice(how.first.call(e), it.item) } } } }; "Group" -> choices(Views.read(n.arg(0))); else -> listOf(Choice(if (found) tag else null, i)) }
}

@Composable
private fun Choose(n: Node, m: Modifier) {
    val look = LocalLook.current; val on = n.arg<Binding<Any?>>(1); val all = choices(Views.read(n.arg(2))); val now = on.get(); val view = LocalView.current
    fun take(c: Choice) { view.haptic(Haptic.TICK); on.set(c.tag) }
    when (look.picker) {
        "segmented" -> { val i = all.indexOfFirst { Rt.eq(it.tag, now) }; val at by animateFloatAsState(i.coerceAtLeast(0).toFloat(), spring(.82f, 420f), label = "segment")
            Row(m.fillMaxWidth().height(36.dp).background(look.fill, CircleShapeOf).padding(2.dp).drawBehind { if (i >= 0) { val w = size.width / all.size; drawRoundRect(if (look.dark) Color(0xFF636366) else Color.White, Offset(w * at, 0f), Size(w, size.height), CornerRadius(size.height / 2)) } }) {
                for (c in all) key(c.tag) { Box(Modifier.weight(1f).fillMaxHeight().tapped(look.enabled, null) { take(c) }, Alignment.Center) { With(look.copy(type = Type(14f, if (Rt.eq(c.tag, now)) 600 else 500), lines = 1, ink = null, inRow = false)) { Items(listOf(c.item)) } } } } }
        "inline" -> Column(m.fillMaxWidth()) { for (c in all) key(c.tag) { Row(Modifier.fillMaxWidth().heightIn(min = 40.dp).tapped(look.enabled, null) { take(c) }, verticalAlignment = Alignment.CenterVertically) { Box(Modifier.weight(1f)) { Items(listOf(c.item)) }; if (Rt.eq(c.tag, now)) Icon(Symbols["checkmark"], null, Modifier.size(22.dp), tint = look.tint) } } }
        else -> { var open by remember { mutableStateOf(false) }
            Between(m.tapped(look.enabled, null) { open = true }, { if (!look.bare) Words(n.arg<Any>(0)) }) { Box { Row(verticalAlignment = Alignment.CenterVertically) { With(look.copy(ink = Node.color("secondary"), lines = 1, inRow = false)) { all.firstOrNull { Rt.eq(it.tag, now) }?.let { Items(listOf(it.item)) } }; Icon(Symbols["chevron.up.chevron.down"], null, Modifier.size(18.dp), tint = look.faint) }
                if (open) Popped({ open = false }) { for (c in all) key(c.tag) { MenuRow({ open = false; take(c) }, Rt.eq(c.tag, now)) { Items(listOf(c.item)) } } } } } }
    }
}

// ---- menus ----

@Composable
internal fun Held(m: Modifier, menu: Content0, content: @Composable () -> Unit) {
    val view = LocalView.current; var open by remember { mutableStateOf(false) }; val row = LocalRow.current; val show = { view.haptic(Haptic.SNAP); open = true }
    if (row != null) DisposableEffect(row) { row.long = show; onDispose { row.long = null } }
    Box(if (row != null) m else m.tapped(true, show) {}) { content(); if (open) Popped({ open = false }) { MenuRows(menu) { open = false } } }
}

@Composable
private fun Popped(close: () -> Unit, rows: @Composable () -> Unit) {
    val look = LocalLook.current; val grow = remember { androidx.compose.animation.core.Animatable(.6f) }; LaunchedEffect(Unit) { grow.animateTo(1f, spring(.75f, 500f)) }
    Popup(object : PopupPositionProvider { override fun calculatePosition(anchorBounds: IntRect, windowSize: IntSize, layoutDirection: LayoutDirection, popupContentSize: IntSize) = IntOffset((anchorBounds.right - popupContentSize.width).coerceIn(24, (windowSize.width - popupContentSize.width - 24).coerceAtLeast(24)), if (anchorBounds.bottom + popupContentSize.height + 24 < windowSize.height) anchorBounds.bottom + 8 else (anchorBounds.top - popupContentSize.height - 8).coerceAtLeast(24)) }, close, PopupProperties(focusable = true)) {
        val s = RoundedOf(26.dp, 26.dp)
        Column(Modifier.graphicsLayer { scaleX = grow.value; scaleY = grow.value; alpha = ((grow.value - .6f) * 4).coerceIn(0f, 1f); transformOrigin = androidx.compose.ui.graphics.TransformOrigin(.9f, 0f) }.shadow(18.dp, s).background(if (look.dark) Color(0xFF2A2A2D) else Color(0xFFFAFAFC), s).width(250.dp).heightIn(max = 420.dp).verticalScroll(rememberScrollState()).padding(vertical = 8.dp)) { With(look.copy(top = 0.dp, bottom = 0.dp, inRow = false, across = false, ink = null, type = Type(17f, 400), bare = false)) { rows() } }
    }
}

@Composable
private fun MenuRow(tap: () -> Unit, on: Boolean, content: @Composable () -> Unit) { val look = LocalLook.current
    Row(Modifier.fillMaxWidth().clickable(onClick = tap).heightIn(min = 44.dp).padding(horizontal = 18.dp, vertical = 8.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) { Box(Modifier.width(18.dp)) { if (on) Icon(Symbols["checkmark"], null, Modifier.size(18.dp), tint = look.label) }; content() } }

@Composable
private fun MenuRows(c: Content0, close: () -> Unit) {
    val look = LocalLook.current
    for (i in Views.read(c)) key(i.key) { val n = i.view as? Node
        when (n?.kind) {
            "Button" -> { val red = n.arg<String?>(1) == "destructive"; val label = n.arg<Any>(0); val icon = (label as? Node)?.takeIf { it.kind == "LabelsystemImage" }
                val ink = if (red) Node.color("red") else null
                Row(Modifier.fillMaxWidth().clickable { close(); n.arg<F0<Void>>(2).call() }.heightIn(min = 44.dp).padding(horizontal = 20.dp, vertical = 8.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) { With(look.copy(ink = ink)) { if (icon != null) Symbol(icon.arg(1), Modifier); Words(icon?.arg<Any>(0) ?: label) } } }
            "Divider" -> Box(Modifier.fillMaxWidth().padding(vertical = 6.dp, horizontal = 20.dp).height(.5.dp).background(look.line))
            else -> Box(Modifier.padding(horizontal = 20.dp, vertical = 6.dp)) { Draw(i.view) }
        }
    }
}
