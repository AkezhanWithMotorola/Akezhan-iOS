package com.lormusic.app.swiftui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import androidx.compose.ui.zIndex
import com.akezhan.swift.*
import com.akezhan.swift.ui.*
import com.akezhan.swift.ui.State
import com.lormusic.app.Haptic
import com.lormusic.app.haptic

/** Puts what Swift remembers into snapshot state, so that Compose sees who reads what. */
internal fun connect(context: android.content.Context) {
    State.maker = object : State.Maker { override fun <T> make(first: T) = object : State.Box<T> { private val v = mutableStateOf(first); override fun get() = v.value; override fun set(n: T) { v.value = n } } }
    val shelf = context.applicationContext.getSharedPreferences("swift", 0)
    Stores.shelf = object : Stores.Shelf {
        override fun read(key: String) = shelf.all[key].let { if (it is String && it.startsWith("d:")) it.drop(2).toDoubleOrNull() else if (it is String) it.removePrefix("s:") else it }
        override fun write(key: String, v: Any?) = shelf.edit().run { when (v) { null -> remove(key); is Long -> putLong(key, v); is Boolean -> putBoolean(key, v); is Double -> putString(key, "d:$v"); else -> putString(key, "s:$v") } }.apply()
    }
    Rt.out = java.util.function.Consumer { android.util.Log.i("Swift", it.trimEnd()) }
}

/** Shows a view of Swift. [picture] draws what AsyncImage names, [close] is what dismiss() of the outermost view does. */
@Composable
internal fun SwiftUi(view: View, dark: Boolean, modifier: Modifier = Modifier, top: Dp = 0.dp, bottom: Dp = 0.dp, objects: List<Any> = emptyList(), close: () -> Unit = {}, picture: @Composable (String, Modifier) -> Unit) {
    val desk = remember { Desk() }; desk.picture = picture; desk.top = top; desk.bottom = bottom
    val look = Look(dark, desk, if (dark) Color(0xFFFF375F) else Color(0xFFFF2D55), top = top, bottom = bottom, objects = objects, dismiss = close)
    CompositionLocalProvider(LocalLook provides look) { DeskView(desk, modifier) { Draw(view) } }
}

/** What a view remembers from one time to the next. */
private class Keeper : Host {
    private val states = HashMap<Int, State<*>>(); lateinit var look: Look
    @Suppress("UNCHECKED_CAST") override fun <T> state(place: Int, first: State<T>?): State<T> = states.getOrPut(place) { first ?: State.of(null) } as State<T>
    override fun <T> `object`(kind: Class<T>): T = kind.cast(look.objects.lastOrNull(kind::isInstance) ?: error("${kind.simpleName} is missing: give it with .environmentObject"))!!
    override fun environment(name: String): Any? = when (name) { "colorScheme" -> if (look.dark) "dark" else "light"; "dismiss" -> F0<Void> { look.dismiss(); null }; else -> null }
}

@Composable
internal fun Draw(view: View, modifier: Modifier = Modifier) {
    if (view is Node) { if (view.of == null) Core(view, modifier) else Changed(view, modifier) } else Own(view, modifier)
}

@Composable
private fun Own(view: View, modifier: Modifier) {
    val k = remember(view.javaClass) { Keeper() }; k.look = LocalLook.current
    view.`install$`(k)
    Draw(view.body, modifier)
}

/** What stands in braces. */
@Composable
internal fun Content(c: Content0) = Items(Views.read(c))
@Composable
internal fun Items(all: List<Views.Item>, modifier: Modifier = Modifier) { val calm = remember { booleanArrayOf(false) }; for (i in all) key(i.key) { Draw(i.view, modifier.then(entering(calm[0]))) }; SideEffect { calm[0] = true } }

/** Whoever appears because of withAnimation fades in. */
@Composable
private fun entering(late: Boolean): Modifier {
    val a = remember { if (late && System.nanoTime() - Anim.at < 250_000_000L && Anim.how != null) Animatable(0f) else null } ?: return Modifier
    LaunchedEffect(a) { a.animateTo(1f, tween(260)) }
    return Modifier.graphicsLayer { alpha = a.value }
}

@Suppress("UNCHECKED_CAST")
internal fun rows(n: Node): Pair<Seq<Any>, Pair<F1<Any, Any>, Content1<Any>>> = n.arg<Seq<Any>>(0) to (n.arg<F1<Any, Any>>(1) to n.arg<Content1<Any>>(2))
internal fun one(c: Content1<Any>, e: Any): List<Views.Item> { val b = Views(); c.build(b, e); return b.items }

@Composable
private fun Core(n: Node, m: Modifier) {
    var look = LocalLook.current
    // Whoever does not scroll stays clear of the bars of the system.
    if ((look.top > 0.dp || look.bottom > 0.dp) && n.kind !in WHOLE) {
        val safe = m.padding(top = look.top, bottom = look.bottom)
        CompositionLocalProvider(LocalLook provides look.copy(top = 0.dp, bottom = 0.dp)) { Core(n, safe) }
        return
    }
    when (n.kind) {
        "Group" -> Items(Views.read(n.arg(0)), m)
        "ForEach" -> { val (all, how) = rows(n); for (e in all) key(how.first.call(e)) { Items(one(how.second, e), m) } }
        "EmptyView" -> {}
        "Text" -> Text(n.arg<String>(0), m, style = look.text(), maxLines = look.lines, overflow = TextOverflow.Ellipsis)
        "ImagesystemName" -> Symbol(n.arg(0), m)
        "Image" -> look.desk.picture("asset:" + n.arg<String>(0), m)
        "AsyncImage" -> Box(m.then(Stretch())) { look.desk.picture(n.arg<String?>(0).orEmpty(), Modifier.fillMaxSize()) }
        "LabelsystemImage" -> Labelled(m, { Draw(Node.of("ImagesystemName", n.arg<Any>(1))) }) { Draw(Node.of("Text", n.arg<Any>(0))) }
        "LabeltitleIcon" -> Labelled(m, { Content(n.arg(1)) }) { Content(n.arg(0)) }
        "VStack", "HStack" -> {
            val across = n.kind == "HStack"; val p = place(n.arg(0))
            Stack(across, n.arg<Double?>(1)?.dp ?: 8.dp, if (across) p.y else p.x, m) { With(look.copy(across = across, inRow = false)) { Content(n.arg(2)) } }
        }
        "ZStack" -> Box(m, bias(n.arg(0))) { With(look.copy(across = false)) { Content(n.arg(1)) } }
        "SpacerminLength" -> Box(m.then(SPACE).then(Stretch(look.across, !look.across, n.arg<Double?>(0)?.dp ?: 8.dp)))
        "Divider" -> Box(if (look.across) m.width(.5.dp).then(Stretch(false, true)).background(look.line) else m.height(.5.dp).then(Stretch(true, false)).background(look.line))
        "Rectangle", "Circle", "Capsule", "Ellipse", "RoundedRectangle" -> Box(m.then(Stretch()).background(look.brush(look.ink), shape(n)))
        "GeometryReadercontent" -> BoxWithConstraints(m.then(Stretch())) { val g = GeometryProxy(maxWidth.value.toDouble(), maxHeight.value.toDouble()); Items(one(n.arg(0), g)) }
        "ScrollViewReadercontent" -> { val r = remember { Reader() }; With(look.copy(reader = r)) { Items(one(n.arg(0), r), m) } }
        "ScrollView" -> Scrolling(n, m)
        "List" -> ListView(n.arg(0), m)
        "Section" -> Stack(false, 8.dp, 0f, m) { Heading(n.arg<Any?>(0)); Content(n.arg(1)) }
        "Grid" -> Grid(n, m)
        "Button" -> Pressable(n, m)
        "NavigationStack" -> Pages(n.arg(0), m)
        "NavigationLink" -> { val page = look.page; Pressable(Node.of("Button", n.arg<Any>(0), null, F0<Void> { page?.push(n.arg(1)); null }), m, onward = true) }
        "TabView" -> Tabs(n, m)
        "Linkdestination" -> { val c = LocalContext.current; Pressable(Node.of("Button", n.arg<Any>(0), null, F0<Void> { runCatching { c.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(n.arg<String>(1)))) }; null }), m) }
        else -> if (isColour(n)) Box(m.then(Stretch()).background(look.brush(n))) else Control(n, m)
    }
}
private val WHOLE = setOf("Group", "ForEach", "List", "ScrollView", "ScrollViewReadercontent", "ZStack", "NavigationStack", "TabView", "Color", "EmptyView", "LinearGradientcolorsStartPointEndPoint")

@Composable internal fun With(look: Look, content: @Composable () -> Unit) = CompositionLocalProvider(LocalLook provides look, content = content)
internal fun bias(word: String?) = place(word).let { BiasAlignment(it.x * 2 - 1, it.y * 2 - 1) }

@Composable
internal fun Symbol(name: String, m: Modifier) {
    val look = LocalLook.current; val size = look.type.size * 1.22f * look.scale
    Icon(Symbols[name], null, m.size(size.dp), tint = look.colour(look.ink))
}
@Composable
private fun Labelled(m: Modifier, icon: @Composable () -> Unit, title: @Composable () -> Unit) {
    val look = LocalLook.current
    if (look.inRow) Stack(true, 14.dp, .5f, m) { Box(Modifier.width(26.dp), Alignment.Center) { With(look.copy(ink = look.ink ?: Node.color("accent"))) { icon() } }; title() }
    else Stack(true, 6.dp, .5f, m) { icon(); title() }
}

// ---- what follows a view after a dot ----

@Composable
private fun Changed(top: Node, outer: Modifier) {
    val was = LocalLook.current; var look = was; var m = outer; var n: View = top
    while (n is Node && n.of != null) {
        val x: Node = n; val of = x.of
        when (x.kind) {
            // what is inherited
            "font" -> x.arg<Node?>(0)?.let { look = look.copy(type = type(it, look.type)) }
            "fontWeight" -> x.arg<String?>(0)?.let { look = look.copy(type = look.type.copy(weight = weight(it))) }
            "italic" -> look = look.copy(type = look.type.copy(italic = true))
            "underline" -> look = look.copy(type = look.type.copy(under = true))
            "strikethrough" -> look = look.copy(type = look.type.copy(through = x.arg(0)))
            "monospacedDigit" -> look = look.copy(type = look.type.copy(digits = true))
            "foregroundStyle" -> x.arg<Node?>(0)?.let { look = look.copy(ink = it) }
            "tint" -> x.arg<Node?>(0)?.let { look = look.copy(tint = look.colour(it)) }
            "multilineTextAlignment" -> look = look.copy(align = when (x.arg<String>(0)) { "center" -> androidx.compose.ui.text.style.TextAlign.Center; "trailing" -> androidx.compose.ui.text.style.TextAlign.End; else -> androidx.compose.ui.text.style.TextAlign.Start })
            "lineLimit" -> look = look.copy(lines = x.arg<Long?>(0)?.toInt() ?: Int.MAX_VALUE)
            "lineSpacing" -> look = look.copy(gap = x.arg<Double>(0).toFloat())
            "imageScale" -> look = look.copy(scale = when (x.arg<String>(0)) { "small" -> .8f; "large" -> 1.28f; else -> 1f })
            "disabled" -> if (x.arg(0)) { look = look.copy(enabled = false); m = m.alpha(.4f) }
            "buttonStyle" -> look = look.copy(button = x.arg(0))
            "listStyle" -> look = look.copy(list = x.arg(0))
            "scrollContentBackground" -> look = look.copy(clear = x.arg<String>(0) == "hidden")
            "pickerStyle" -> look = look.copy(picker = x.arg(0))
            "textFieldStyle" -> look = look.copy(field = x.arg(0))
            "progressViewStyle" -> look = look.copy(progress = x.arg(0))
            "labelsHidden" -> look = look.copy(bare = true)
            "environmentObject" -> look = look.copy(objects = look.objects + x.arg<Any>(0))
            "preferredColorScheme" -> x.arg<String?>(0)?.let { look = look.copy(dark = it == "dark") }
            "animationvalue" -> look = look.copy(anim = x.arg(0))
            "ignoresSafeArea" -> look = look.copy(top = 0.dp, bottom = 0.dp)
            "accessory" -> look.desk.accessory = x.arg(0)
            // size and place
            "padding" -> { val v = x.arg<Double?>(1)?.dp ?: 16.dp; m = when (x.arg<String>(0)) { "all" -> m.padding(v.coerceAtLeast(0.dp)); "horizontal" -> m.padding(horizontal = v); "vertical" -> m.padding(vertical = v); "top" -> m.padding(top = v); "bottom" -> m.padding(bottom = v); "leading" -> m.padding(start = v); else -> m.padding(end = v) } }
            "framewidthHeightAlignment" -> { val p = place(x.arg(2)); m = m.then(Frame(look.sized(x.arg(0)), look.sized(x.arg(1)), null, null, null, null, p.x, p.y)) }
            "frameminWidthMaxWidthMinHeightMaxHeightAlignment" -> { val p = place(x.arg(4)); m = m.then(Frame(null, null, x.arg<Double?>(0)?.dp, x.arg<Double?>(1)?.dp, x.arg<Double?>(2)?.dp, x.arg<Double?>(3)?.dp, p.x, p.y)) }
            "aspectRatiocontentMode" -> { val r = x.arg<Double?>(0)?.toFloat() ?: 1f; m = if (x.arg<String>(1) == "fit") m.aspectRatio(r) else m.clipToBounds() }
            "fixedSize" -> m = m.wrapContentSize(unbounded = true)
            "zIndex" -> m = m.zIndex(x.arg<Double>(0).toFloat())
            "offset" -> { val a = look.moved(x.arg<Double>(0).toFloat()); val b = look.moved(x.arg<Double>(1).toFloat()); m = m.offset { IntOffset(a.value.dp.roundToPx(), b.value.dp.roundToPx()) } }
            // paint
            "background" -> { val c = x.arg<Node>(0); val s = shape(x.arg(1)); m = if (c.kind.startsWith("LinearGradient")) m.background(look.brush(c), s) else { val shown = animateColorAsState(look.colour(c), look.motion(), label = "swift"); m.drawBehind { drawOutline(s.createOutline(size, layoutDirection, this), shown.value) } } }
            "clipShape" -> m = m.clip(shape(x.arg(0)))
            "shadow" -> { val r = x.arg<Double>(1).dp; val c = look.colour(x.arg(0)); val y = x.arg<Double>(3).dp; m = m.drawBehind { soft(c, r.toPx(), y.toPx()) } }
            "opacity" -> { val a = look.moved(x.arg<Double>(0).toFloat()); m = m.graphicsLayer { alpha = a.value.coerceIn(0f, 1f) } }
            "hidden" -> m = m.alpha(0f)
            "scaleEffect" -> { val a = look.moved(x.arg<Double>(0).toFloat()); m = m.graphicsLayer { scaleX = a.value; scaleY = a.value } }
            "rotationEffect" -> { val a = look.moved(x.arg<Node>(0).arg<Double>(0).toFloat()); m = m.graphicsLayer { rotationZ = a.value } }
            "blurradius" -> x.arg<Double>(0).let { if (it > 0) m = m.blur(it.dp, BlurredEdgeTreatment.Unbounded) }
            "accessibilityLabel" -> { val t = x.arg<String>(0); m = m.semantics { contentDescription = t } }
            // what happens
            "onTapGesture" -> m = m.tapped(look.enabled, null) { x.arg<F0<Void>>(0).call() }
            "onLongPressGesture" -> { val v = LocalView.current; m = m.tapped(look.enabled, { v.haptic(Haptic.SNAP); x.arg<F0<Void>>(0).call() }) {} }
            "onAppearperform" -> LaunchedEffect(Unit) { x.arg<F0<Void>>(0).call() }
            "onDisappearperform" -> { val f by rememberUpdatedState(x.arg<F0<Void>>(0)); DisposableEffect(Unit) { onDispose { f.call() } } }
            "task" -> DisposableEffect(Unit) { val j = Rt.job(x.arg(0)); onDispose { j.cancel() } }
            "onChange" -> { val v = x.arg<Any?>(0); val old = remember { arrayOf(v) }; val f = x.arg<F2<Any?, Any?, Void>>(1); SideEffect { if (!Rt.eq(old[0], v)) { val o = old[0]; old[0] = v; f.call(o, v) } } }
            "id" -> look.reader?.let { r -> val k = x.arg<Any>(0); m = m.onPlaced { c -> r.places[k] = c }; DisposableEffect(k) { onDispose { r.places.remove(k) } } }
            "navigationTitle" -> look.page?.let { p -> val t = x.arg<String>(0); SideEffect { p.title = t } }
            "navigationBarTitleDisplayMode" -> look.page?.let { p -> val s = x.arg<String>(0) != "inline"; SideEffect { p.large = s } }
            "toolbarcontent" -> look.page?.let { p -> val c = x.arg<Content0>(0); val at = look; SideEffect { p.bar = c; p.look = at } }
            "searchabletextPrompt" -> look.page?.let { p -> SideEffect { p.search = x.arg<Binding<String>>(0) to x.arg(1) } }
            "sheet", "cover" -> { val on = x.arg<Binding<Boolean>>(0); val c = x.arg<Content0>(1); look.desk.Offer(on, x.kind == "cover", look, c) }
            "alert" -> look.desk.Ask(x, look)
            "tag", "tabItem", "badge", "contentShape", "swipeActions", "onDeleteperform", "onMoveperform", "listRowBackground", "listRowSeparator", "resizable" -> {} // whoever holds the row or the page reads these
            // those which need a box of their own
            "overlay" -> { val now = look; val out = m; return With(now) { Box(out) { Draw(of); Box(Modifier.matchParentSize(), bias(x.arg(0))) { With(now.copy(top = 0.dp, bottom = 0.dp)) { Content(x.arg(1)) } } } } }
            "backgroundView" -> { val now = look; val out = m; return With(now) { Box(out) { Box(Modifier.matchParentSize(), Alignment.Center) { With(now.copy(top = 0.dp, bottom = 0.dp)) { Content(x.arg(0)) } }; Draw(of) } } }
            "contextMenumenuItems" -> { val now = look; val out = m; return With(now) { Held(out, x.arg(0)) { Draw(of) } } }
            "modifier" -> { val c = x.arg<ViewModifier>(0); val now = look; val out = m; return With(now) { Draw(c.bodyContent(of), out) } }
            "fill" -> return With(look) { Box(m.then(Stretch()).background(look.brush(x.arg(0)), shape(of as Node))) }
            "strokelineWidth", "strokeBorderlineWidth" -> { val s = shape(of as Node); val cut = (of as Node).takeIf { it.kind == "trimfromTo" }; val b = look.brush(x.arg(0)); val w = x.arg<Double>(1).dp; val end = look.moved(cut?.arg<Double>(1)?.toFloat() ?: 1f); val start = cut?.arg<Double>(0)?.toFloat() ?: 0f
                return Box(m.then(Stretch()).drawBehind { val o = s.createOutline(size, layoutDirection, this); val stroke = Stroke(w.toPx(), cap = if (cut != null) StrokeCap.Round else StrokeCap.Butt)
                    if (cut == null) drawOutline(o, b, style = stroke) else { val all = Path().apply { addOutline(o) }; val part = Path(); PathMeasure().run { setPath(all, false); getSegment(length * start, length * end.value, part, true) }; drawPath(part, b, style = stroke) } }) }
            else -> {}
        }
        n = of
    }
    val inner = n
    if (look == was) Draw(inner, m) else With(look) { Draw(inner, m) }
}

@Composable
private fun Look.sized(v: Double?): Dp? { val a = moved((v ?: 0.0).toFloat()); return if (v == null) null else a.value.dp }

private fun androidx.compose.ui.graphics.drawscope.DrawScope.soft(c: Color, r: Float, y: Float) {
    if (r <= 0f) return
    val p = android.graphics.Paint().apply { color = c.copy(alpha = c.alpha * .6f).toArgb(); maskFilter = android.graphics.BlurMaskFilter(r, android.graphics.BlurMaskFilter.Blur.NORMAL) }
    drawContext.canvas.nativeCanvas.drawRoundRect(r * .3f, y + r * .3f, size.width - r * .3f, y + size.height - r * .3f, r, r, p)
}

@Composable
internal fun Modifier.tapped(on: Boolean, long: (() -> Unit)?, tap: () -> Unit): Modifier = combinedClickable(remember { MutableInteractionSource() }, null, on, onLongClick = long, onClick = tap)

// ---- buttons ----

@Composable
internal fun Words(x: Any?) = when (x) { is String -> Draw(Node.of("Text", x)); is View -> Draw(x); is Content0 -> Content(x); else -> {} }

@Composable
internal fun Pressable(n: Node, m: Modifier, onward: Boolean = false) {
    val look = LocalLook.current; val source = remember { MutableInteractionSource() }; val down by source.collectIsPressedAsState(); val view = LocalView.current
    val red = n.arg<String?>(1) == "destructive"; val act by rememberUpdatedState(n.arg<F0<Void>>(2))
    val tap = Modifier.clickable(source, null, look.enabled, role = androidx.compose.ui.semantics.Role.Button) { view.haptic(Haptic.TICK); act.call() }
    val style = look.button; val tint = if (red) look.colour(Node.color("red")) else look.tint
    val deep = look.copy(button = "automatic", inRow = false)
    if (look.inRow && style !is ButtonStyle) {
        // The whole row takes the tap.
        val row = LocalRow.current; val on = look.enabled
        if (row != null) DisposableEffect(row, on) { row.act = if (on) ({ view.haptic(Haptic.TICK); act.call(); Unit }) else null; onDispose { row.act = null } }
        return Row(m.fillMaxWidth().then(if (row == null) tap else Modifier), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.weight(1f)) { With(if (n.arg<Any>(0) !is Content0 && !onward && look.ink == null) look.copy(ink = tone(tint)) else look) { Words(n.arg<Any>(0)) } }
        if (onward) Icon(Symbols["chevron.right"], null, Modifier.size(20.dp), tint = look.faint.copy(alpha = .4f))
        }
    }
    val dim by androidx.compose.animation.core.animateFloatAsState(if (down) 1f else 0f, if (down) tween(60) else tween(240), label = "press")
    when (style) {
        is ButtonStyle -> Draw(style.makeBodyConfiguration(ButtonStyleConfiguration(Node.of("Group", Content0 { b -> b.add(0, if (n.arg<Any>(0) is String) Node.of("Text", n.arg<Any>(0)) else n.arg<Any>(0).let { (it as? View) ?: Node.of("Group", it) }) }), down)), m.then(tap))
        "borderedProminent", "bordered", "glass" -> {
            val full = style == "borderedProminent"
            Box(m.then(tap).graphicsLayer { val s = 1f + .03f * dim; scaleX = s; scaleY = s }.background(when (style) { "bordered" -> tint.copy(alpha = .16f); "glass" -> look.glass; else -> tint }, CircleShapeOf).then(if (style == "glass") Modifier.border(.5.dp, look.rim, CircleShapeOf) else Modifier).drawWithContent { drawContent(); drawRect(Color.White, alpha = .12f * dim) }.padding(horizontal = 16.dp, vertical = 9.dp), Alignment.Center) {
                With(deep.copy(ink = look.ink ?: tone(if (full) Color.White else if (style == "glass") look.label else tint), type = deep.type.copy(weight = maxOf(deep.type.weight, 500)))) { Words(n.arg<Any>(0)) }
            }
        }
        else -> Box(m.then(tap).graphicsLayer { alpha = 1f - .7f * dim }) { With(if (style == "plain" && !red) deep else deep.copy(ink = look.ink ?: tone(tint))) { Words(n.arg<Any>(0)) } }
    }
}
internal val CircleShapeOf = androidx.compose.foundation.shape.CircleShape
internal fun tone(c: Color): Node = Node.of("ColorredGreenBlueOpacity", c.red.toDouble(), c.green.toDouble(), c.blue.toDouble(), c.alpha.toDouble())
