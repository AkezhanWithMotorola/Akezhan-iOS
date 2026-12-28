package com.lormusic.app.swiftui

import androidx.activity.compose.BackHandler
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitHorizontalTouchSlopOrCancellation
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.*
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import com.akezhan.swift.*
import com.akezhan.swift.ui.*
import com.lormusic.app.Haptic
import com.lormusic.app.haptic
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.HazeStyle
import dev.chrisbanes.haze.HazeTint
import dev.chrisbanes.haze.hazeEffect
import dev.chrisbanes.haze.hazeSource
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

private val SOFT = spring<Float>(.92f, 320f)

/** Glass: what lies behind it shows blurred, or, where the phone cannot do that, a little. */
internal fun Modifier.glass(look: Look, shape: Shape, behind: HazeState?): Modifier = clip(shape).then(if (behind != null && android.os.Build.VERSION.SDK_INT >= 31) Modifier.hazeEffect(behind, HazeStyle(look.plain, HazeTint(look.glass.copy(alpha = if (look.dark) .55f else .62f)), 22.dp, 0f)) else Modifier.background(look.glass)).border(.5.dp, look.rim, shape)

// ---- NavigationStack ----

internal class Page(val content: Content0, val push: (Content0) -> Unit) {
    var title by mutableStateOf(""); var large by mutableStateOf(true); var bar by mutableStateOf<Content0?>(null); var look: Look? = null
    var search by mutableStateOf<Pair<Binding<String>, String>?>(null)
    /** How far the page was scrolled, in dp; null: it does not scroll. */
    var scrolled by mutableStateOf<(() -> Float)?>(null)
    val move = Animatable(0f)
}

@Composable
internal fun Pages(root: Content0, m: Modifier) {
    val look = LocalLook.current; val scope = rememberCoroutineScope(); val pages = remember { mutableStateListOf<Page>() }
    fun push(c: Content0) { val p = Page(c, ::push); pages += p; scope.launch { p.move.snapTo(1f); p.move.animateTo(0f, SOFT) } }
    // The first page is made anew with everything around it, the others stay as they were opened.
    val first = remember { Page(root, ::push) }
    fun pop() { val p = pages.lastOrNull() ?: return; scope.launch { p.move.animateTo(1f, SOFT); pages.remove(p) } }
    PredictiveBackHandler(pages.isNotEmpty()) { back ->
        val p = pages.last()
        try { back.collect { p.move.snapTo(it.progress * .35f) }; pop() } catch (e: kotlinx.coroutines.CancellationException) { scope.launch { p.move.animateTo(0f, SOFT) }; throw e }
    }
    Box(m.then(Stretch()).clipToBoundsOf()) {
        val all = listOf(first) + pages
        all.forEachIndexed { i, p -> key(p) {
            val over = all.getOrNull(i + 1)
            Box(Modifier.fillMaxSize().graphicsLayer {
                val away = 1f - (over?.move?.value ?: 1f)
                translationX = size.width * (p.move.value - .3f * away); alpha = if (i < all.size - 2) 0f else 1f
            }.drawWithContent { drawContent(); if (over != null) drawRect(Color.Black, alpha = .12f * (1f - over.move.value).coerceIn(0f, 1f)) }
                .then(if (i > 0) Modifier.pointerInput(p) { edge({ scope.launch { p.move.snapTo((p.move.value + it / size.width).coerceIn(0f, 1f)) } }) { v -> if (v > 600f || p.move.value > .4f) pop() else scope.launch { p.move.animateTo(0f, SOFT) } } } else Modifier)) {
                PageView(p, if (i == 0) root else p.content, look, if (i > 0) ::pop else null)
            }
        } }
    }
}
private fun Modifier.clipToBoundsOf() = clip(RectangleShape)

/** Going back begins at the left edge. */
private suspend fun androidx.compose.ui.input.pointer.PointerInputScope.edge(drag: (Float) -> Unit, end: (Float) -> Unit) = awaitEachGesture {
    val down = awaitFirstDown(false, androidx.compose.ui.input.pointer.PointerEventPass.Initial); if (down.position.x > 28.dp.toPx()) return@awaitEachGesture
    awaitPointerEvent() // the same finger going down, which the row under it has taken
    val speed = androidx.compose.ui.input.pointer.util.VelocityTracker()
    val first = awaitHorizontalTouchSlopOrCancellation(down.id) { c, over -> c.consume(); drag(over) } ?: return@awaitEachGesture
    val whole = horizontalDrag(first.id) { c -> speed.addPosition(c.uptimeMillis, c.position); drag(c.positionChange().x); c.consume() }
    end(if (whole) speed.calculateVelocity().x else 0f)
}

@Composable
private fun PageView(p: Page, content: Content0, was: Look, back: (() -> Unit)?) {
    val bar = was.top + 48.dp; val haze = remember { HazeState() }
    val look = was.copy(page = p, top = bar, dismiss = back ?: was.dismiss)
    Box(Modifier.fillMaxSize().background(if (look.list == "plain") look.plain else look.ground)) {
        Box(Modifier.fillMaxSize().hazeSource(haze)) { With(look) { Content(content) } }
        val ground = if (look.list == "plain") look.plain else look.ground
        Box(Modifier.fillMaxWidth().height(bar + 6.dp).drawBehind { val a = ((p.scrolled?.invoke() ?: 0f) / 24f).coerceIn(0f, 1f); drawRect(Brush.verticalGradient(0f to ground.copy(alpha = .96f), .7f to ground.copy(alpha = .8f), 1f to ground.copy(alpha = 0f)), alpha = a) })
        val items = p.bar?.let { bars(Views.read(it)) }.orEmpty()
        Box(Modifier.fillMaxWidth().padding(top = was.top).height(48.dp).padding(horizontal = 16.dp)) {
            Text(p.title, Modifier.align(Alignment.Center).padding(horizontal = 96.dp).graphicsLayer { alpha = if (!p.large) 1f else p.scrolled?.let { ((it() - 26f) / 18f).coerceIn(0f, 1f) } ?: 1f }, style = look.copy(type = Type(17f, 600)).text(), maxLines = 1, overflow = TextOverflow.Ellipsis)
            Row(Modifier.align(Alignment.CenterStart), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
                if (back != null) Box(Modifier.size(42.dp).glass(look, CircleShapeOf, haze).clickable(onClick = back).semantics { contentDescription = "Back" }, Alignment.Center) { Icon(Symbols["chevron.left"], null, Modifier.size(28.dp).offset(x = (-1).dp), tint = look.label) }
                Bar(items.filter { it.first in LEFT }.map { it.second }, p, look, haze)
            }
            Box(Modifier.align(Alignment.CenterEnd)) { Bar(items.filter { it.first !in LEFT && it.first != "principal" && it.first != "bottomBar" }.map { it.second }, p, look, haze) }
        }
    }
}
private val LEFT = setOf("topBarLeading", "navigationBarLeading", "cancellationAction")
private fun bars(all: List<Views.Item>): List<Pair<String, Views.Item>> = all.flatMap { i -> val n = i.view as? Node; when (n?.kind) { "ToolbarItem" -> Views.read(n.arg(1)).map { n.arg<String>(0) to it }; "Group" -> bars(Views.read(n.arg(0))); else -> listOf("primaryAction" to i) } }

@Composable
private fun Bar(items: List<Views.Item>, p: Page, look: Look, haze: HazeState) {
    if (items.isEmpty()) return
    Row(Modifier.height(42.dp).glass(look, CircleShapeOf, haze).padding(horizontal = 13.dp), Arrangement.spacedBy(16.dp), Alignment.CenterVertically) { With((p.look ?: look).copy(ink = tone(look.label), across = true, top = 0.dp, bottom = 0.dp, type = Type(17f, 500), button = "automatic")) { Items(items) } }
}

/** The big title and the search field which stand at the start of what scrolls. */
@Composable
private fun Top(p: Page, look: Look) = Column(Modifier.fillMaxWidth()) {
    if (p.large && p.title.isNotEmpty()) Text(p.title, Modifier.padding(start = 20.dp, end = 20.dp, bottom = 8.dp), style = look.copy(type = Type(34f, 700)).text(), maxLines = 1, overflow = TextOverflow.Ellipsis)
    p.search?.let { (text, hint) -> With(look.copy(ink = null)) { SearchField(text, hint, Modifier.padding(horizontal = 16.dp).padding(bottom = 10.dp)) } }
}

// ---- List ----

private class Line(val key: String, val first: Boolean, val last: Boolean, val card: Boolean, val swipe: List<Node>, val look: List<Node>, val items: () -> List<Views.Item>)

private class Lines { val all = ArrayList<Line>(); var open = ArrayList<(Boolean, Boolean) -> Line>()
    fun close() { open.forEachIndexed { i, f -> all += f(i == 0, i == open.size - 1) }; open = ArrayList() }
    fun word(key: String, items: List<Views.Item>) { all += Line(key, false, false, false, emptyList(), emptyList()) { items } }
    fun row(key: String, swipe: List<Node>, look: List<Node>, items: () -> List<Views.Item>) { open += { a, b -> Line(key, a, b, true, swipe, look, items) } }
}

private val GAP = listOf(Views.read(Content0 { b -> b.add(0, Node.of("Gap")) })[0])

private fun Lines.read(all: List<Views.Item>, path: String) {
    for (i in all) {
        var v = i.view; val mods = ArrayList<Node>(); val key = "$path/${i.key}"
        while (v is Node && v.of != null) { mods += v; v = v.of }
        val n = v as? Node
        when (n?.kind) {
            "Section" -> { close(); if (n.arg<Any?>(0) == null && all.isNotEmpty()) word("$key/g", GAP); n.arg<Any?>(0)?.let { word("$key/h", listOf(Views.read(Content0 { b -> b.add(0, Node.of("Heading", it)) })[0])) }; read(Views.read(n.arg(1)), key); close(); n.arg<Any?>(2)?.let { word("$key/f", listOf(Views.read(Content0 { b -> b.add(0, Node.of("Footing", it)) })[0])) } }
            "Group" -> read(Views.read(n.arg(0)), key)
            "ForEach" -> { val (seq, how) = rows(n); val list = seq.toList(); val erase = mods.firstOrNull { it.kind == "onDeleteperform" }
                list.forEachIndexed { at, e -> row("$key/${how.first.call(e)}", if (erase == null) emptyList() else listOf(Node.of("Button", Node.of("ImagesystemName", "trash.fill"), "destructive", F0<Void> { erase.arg<F1<Any, Void>>(0).call(SwiftArray.of(at.toLong())); null })), emptyList()) { one(how.second, e) } } }
            else -> { val swipe = mods.firstOrNull { it.kind == "swipeActions" }?.let { Views.read(it.arg(0)).mapNotNull { x -> x.view as? Node } }.orEmpty(); row(key, swipe, mods) { listOf(i) } }
        }
    }
}

/** Whether a row can be tapped as a whole, and what then happens. */
internal class RowTap { var act by mutableStateOf<(() -> Unit)?>(null); var long by mutableStateOf<(() -> Unit)?>(null) }
internal val LocalRow = compositionLocalOf<RowTap?> { null }

@Composable
internal fun ListView(c: Content0, m: Modifier) {
    val look = LocalLook.current; val page = look.page?.takeIf { look.top > 0.dp }; val state = rememberLazyListState(); val grouped = look.list != "plain"
    val lines = Lines().apply { read(Views.read(c), ""); close() }.all; val density = LocalDensityOf()
    if (page != null) SideEffect { page.scrolled = { if (state.firstVisibleItemIndex > 0) 999f else state.firstVisibleItemScrollOffset / density } }
    look.reader?.let { r -> r.list = { id, y -> lines.indexOfFirst { it.key.endsWith("/$id") }.takeIf { it >= 0 }?.let { i -> state.animateScrollToItem(i + if (page != null) 1 else 0, -((1 - y) * 0 + state.layoutInfo.viewportSize.height * y * .8f).roundToInt()); true } ?: false } }
    val rowLook = look.copy(top = 0.dp, bottom = 0.dp, inRow = true, across = false, lines = look.lines)
    LazyColumn(m.then(Stretch()).background(if (look.clear) Color.Transparent else if (grouped) look.ground else look.plain).imePadding(), state, PaddingValues(top = look.top, bottom = look.bottom + 16.dp)) {
        if (page != null) item("#top") { Top(page, look) }
        itemsIndexed(lines, { _, l -> l.key }, { _, l -> l.card }) { _, l ->
            With(if (l.card) rowLook else rowLook.copy(inRow = false)) { if (!l.card) Items(l.items()) else RowView(l, grouped, look) }
        }
    }
}
@Composable private fun LocalDensityOf() = androidx.compose.ui.platform.LocalDensity.current.density

@Composable
private fun RowView(l: Line, grouped: Boolean, look: Look) {
    val tap = remember { RowTap() }; val source = remember { MutableInteractionSource() }; val down by source.collectIsPressedAsState()
    val r = 26.dp; val shape = if (grouped) RoundedOf(if (l.first) r else 0.dp, if (l.last) r else 0.dp) else RectangleShape
    val back = l.look.firstOrNull { it.kind == "listRowBackground" }?.arg<Node?>(0)?.let { look.colour(it) } ?: if (grouped) look.card else if (look.clear) Color.Transparent else look.plain
    val line = l.look.none { it.kind == "listRowSeparator" && it.arg<String>(0) == "hidden" }
    Swiped(l.swipe, Modifier.padding(horizontal = if (grouped) 16.dp else 0.dp).fillMaxWidth().clip(shape), look) {
        val act = tap.act; val long = tap.long
        Box(Modifier.fillMaxWidth().background(back).drawBehind { if (down) drawRect(look.fill); if (line && !l.last) drawRect(look.line, Offset(16.dp.toPx(), size.height - .5.dp.toPx()), Size(size.width - 32.dp.toPx(), .5.dp.toPx())) }
            .then(if (act != null || long != null) Modifier.combinedClickable(source, null, onLongClick = long) { act?.invoke() } else Modifier).heightIn(min = 50.dp).padding(horizontal = 16.dp, vertical = 9.dp), Alignment.CenterStart) {
            CompositionLocalProvider(LocalRow provides tap) { Stack(false, 4.dp, 0f, Modifier.fillMaxWidth()) { Items(l.items()) } }
        }
    }
}
internal fun RoundedOf(top: Dp, bottom: Dp) = androidx.compose.foundation.shape.RoundedCornerShape(top, top, bottom, bottom)

/** Buttons which lie to the right of a row and come out when it is pulled to the left. */
@Composable
private fun Swiped(actions: List<Node>, m: Modifier, look: Look, row: @Composable () -> Unit) {
    if (actions.isEmpty()) return Box(m) { row() }
    val scope = rememberCoroutineScope(); val at = remember { Animatable(0f) }; val wide = with(androidx.compose.ui.platform.LocalDensity.current) { (76.dp * actions.size).toPx() }
    Box(m) {
        if (at.value < 0f) Row(Modifier.matchParentSize(), Arrangement.End) {
            for (a in actions) { var b: View = a; var tint: Color? = null; while (b is Node && b.of != null) { if (b.kind == "tint") tint = look.colour(b.arg(0)); b = b.of }; val n = b as Node
                Box(Modifier.width(76.dp).fillMaxHeight().background(tint ?: if (n.arg<String?>(1) == "destructive") look.colour(Node.color("red")) else Color.Gray).clickable { scope.launch { at.animateTo(0f, SOFT) }; n.arg<F0<Void>>(2).call() }, Alignment.Center) { With(look.copy(ink = Node.color("white"), type = Type(15f, 500))) { Words(n.arg<Any>(0)) } } }
        }
        Box(Modifier.offset { IntOffset(at.value.roundToInt(), 0) }.draggable(rememberDraggableState { d -> scope.launch { at.snapTo((at.value + d).coerceIn(-wide * 1.2f, 0f)) } }, Orientation.Horizontal, onDragStopped = { v -> at.animateTo(if (v < -400 || v < 400 && at.value < -wide / 2) -wide else 0f, SOFT) })) { row() }
    }
}

@Composable
internal fun Heading(x: Any?) { if (x != null) { val look = LocalLook.current; Box(Modifier.padding(horizontal = 4.dp)) { With(look.copy(type = Type(20f, 700), ink = look.ink)) { Words(x) } } } }

// ---- ScrollView ----

internal class Reader : ScrollViewProxy {
    val places = HashMap<Any, LayoutCoordinates>(); var scroll: ScrollState? = null; var content: LayoutCoordinates? = null; var viewport = 0; var across = false
    var list: (suspend (Any, Float) -> Boolean)? = null; lateinit var scope: kotlinx.coroutines.CoroutineScope
    override fun go(id: Any, anchor: String?) { if (!::scope.isInitialized) return; scope.launch {
        val p = place(anchor ?: "top"); if (list?.invoke(id, p.y) == true) return@launch
        val c = content?.takeIf { it.isAttached } ?: return@launch; val x = places[id]?.takeIf { it.isAttached } ?: return@launch; val o = c.localPositionOf(x, Offset.Zero)
        scroll?.animateScrollTo((if (across) o.x - (viewport - x.size.width) * p.x else o.y - (viewport - x.size.height) * p.y).roundToInt().coerceAtLeast(0), spring(1f, 90f))
    } }
}

@Composable
internal fun Scrolling(n: Node, m: Modifier) {
    val look = LocalLook.current; val across = n.arg<String>(0) == "horizontal"; val inner = look.copy(top = 0.dp, bottom = 0.dp, across = false, inRow = false)
    val page = look.page?.takeIf { look.top > 0.dp && !across }; val items = Views.read(n.arg(1)); val density = LocalDensityOf(); val r = look.reader; if (r != null) r.scope = rememberCoroutineScope()
    if (!across && items.any { lazy(it.view) != null }) return LazyScrolling(items, m, look, inner, page)
    val state = rememberScrollState()
    if (page != null) SideEffect { page.scrolled = { state.value / density } }
    if (r != null) SideEffect { r.scroll = state; r.across = across }
    val seen = if (r != null) Modifier.onSizeChanged { r.viewport = if (across) it.width else it.height } else Modifier
    if (across) Box(m.then(Stretch(true, false)).then(seen).horizontalScroll(state)) { Stack(true, 8.dp, .5f, if (r != null) Modifier.onPlaced { r.content = it } else Modifier) { With(inner) { Items(items) } } }
    else Box(m.then(Stretch()).then(seen).verticalScroll(state).padding(top = look.top, bottom = look.bottom)) {
        Column(if (r != null) Modifier.onPlaced { r.content = it } else Modifier) { if (page != null) Top(page, look); Stack(false, 8.dp, .5f, Modifier.fillMaxWidth()) { With(inner) { Items(items) } } }
    }
}

private fun lazy(v: View): Node? { var x = v; while (x is Node && x.of != null) { if (x.kind != "padding") return null; x = x.of }; return (x as? Node)?.takeIf { it.kind == "LazyVStack" } }

/** A LazyVStack within a ScrollView makes only the rows which are seen. */
@Composable
private fun LazyScrolling(items: List<Views.Item>, m: Modifier, look: Look, inner: Look, page: Page?) {
    val state = rememberLazyListState(); val density = LocalDensityOf()
    if (page != null) SideEffect { page.scrolled = { if (state.firstVisibleItemIndex > 0) 999f else state.firstVisibleItemScrollOffset / density } }
    LazyColumn(m.then(Stretch()), state, PaddingValues(top = look.top, bottom = look.bottom)) {
        if (page != null) item("#top") { Top(page, look) }
        for (i in items) {
            val z = lazy(i.view)
            if (z == null) item(i.key.toString()) { Stack(false, 8.dp, .5f, Modifier.fillMaxWidth()) { With(inner) { Items(listOf(i)) } } }
            else {
                var pad = PaddingValues(); var x = i.view
                while (x is Node && x.of != null) { val v = x.arg<Double?>(1)?.dp ?: 16.dp; val e = x.arg<String>(0); if (e == "all" || e == "horizontal") pad = PaddingValues(horizontal = v); x = x.of }
                val gap = z.arg<Double?>(1)?.dp ?: 8.dp; val rows = Lines().apply { read(Views.read(z.arg(2)), i.key.toString()); close() }.all; val at = place(z.arg(0)).x
                itemsIndexed(rows, { _, l -> l.key }) { n, l -> Stack(false, gap, at, Modifier.fillMaxWidth().padding(pad).padding(top = if (n > 0) gap else 0.dp)) { With(inner) { Items(l.items()) } } }
            }
        }
    }
}

// ---- grid ----

@Composable
internal fun Grid(n: Node, m: Modifier) {
    val gap = n.arg<Double?>(1)?.dp ?: 8.dp; val sizes = n.arg<SwiftArray<Node>>(0).toList().map { it.arg<Node>(0) }
    Layout({ With(LocalLook.current.copy(across = false)) { Content(n.arg(2)) } }, m, object : MeasurePolicy {
        fun Density.columns(w: Int): Int = sizes.sumOf { s -> if (s.kind == "adaptive") ((w + gap.roundToPx()) / (s.arg<Double>(0).dp + gap).roundToPx()).coerceAtLeast(1) else 1 }
        fun Density.wide(w: Int) = columns(w).let { (w - gap.roundToPx() * (it - 1)) / it }
        override fun MeasureScope.measure(measurables: List<Measurable>, constraints: Constraints): MeasureResult {
            val w = if (constraints.hasBoundedWidth) constraints.maxWidth else 320.dp.roundToPx(); val c = columns(w); val one = wide(w); val g = gap.roundToPx()
            val rows = measurables.map { it.measure(Constraints(maxWidth = one.coerceAtLeast(0))) }.chunked(c); val high = rows.sumOf { r -> r.maxOf { it.height } } + g * (rows.size - 1).coerceAtLeast(0)
            return layout(w, high) { var y = 0; for (r in rows) { r.forEachIndexed { i, p -> p.placeRelative(i * (one + g) + (one - p.width) / 2, y) }; y += r.maxOf { it.height } + g } }
        }
        override fun IntrinsicMeasureScope.minIntrinsicWidth(measurables: List<IntrinsicMeasurable>, height: Int) = 0
        override fun IntrinsicMeasureScope.maxIntrinsicWidth(measurables: List<IntrinsicMeasurable>, height: Int) = WIDE
        override fun IntrinsicMeasureScope.minIntrinsicHeight(measurables: List<IntrinsicMeasurable>, width: Int): Int { val w = if (width == Constraints.Infinity) 320.dp.roundToPx() else width; val one = wide(w); return measurables.chunked(columns(w)).sumOf { r -> r.maxOf { it.minIntrinsicHeight(one) } + gap.roundToPx() } }
        override fun IntrinsicMeasureScope.maxIntrinsicHeight(measurables: List<IntrinsicMeasurable>, width: Int) = minIntrinsicHeight(measurables, width)
    })
}

// ---- TabView ----

@Composable
internal fun Tabs(n: Node, m: Modifier) {
    val look = LocalLook.current; val scope = Views.read(n.arg(1)); val chosen = n.arg<Binding<Any?>?>(0); var own by remember { mutableStateOf<Any?>(null) }; val haze = remember { HazeState() }
    val tabs = scope.mapIndexed { i, item -> var v = item.view; var tag: Any = i.toLong(); var label: Content0? = null; var badge = 0L; while (v is Node && v.of != null) { when (v.kind) { "tag" -> tag = v.arg(0); "tabItem", "tabItemlabel" -> label = v.arg(0); "badge" -> badge = v.arg(0) }; v = v.of }; Tab(item, tag, label, badge) }
    val now = (if (chosen != null) chosen.get() else own) ?: tabs.first().tag; val seen = remember { mutableStateListOf<Any>() }; if (now !in seen) SideEffect { if (now !in seen) seen += now }
    val extra = look.desk.accessory; val bar = 62.dp; val low = maxOf(look.bottom, 14.dp)
    val covered = low + bar + 8.dp + if (extra != null) 58.dp else 0.dp
    Box(m.then(Stretch()).background(look.ground)) {
        Box(Modifier.fillMaxSize().hazeSource(haze)) { for (t in tabs) if (t.tag == now || t.tag in seen) key(t.tag) { Box(Modifier.fillMaxSize().then(if (t.tag == now) Modifier else Away)) { With(look.copy(bottom = covered)) { Items(listOf(t.item)) } } } }
        Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(covered + 12.dp).background(Brush.verticalGradient(listOf(look.ground.copy(alpha = 0f), look.ground.copy(alpha = .85f)))))
        Column(Modifier.align(Alignment.BottomCenter).padding(start = 21.dp, end = 21.dp, bottom = low).widthIn(max = 480.dp), Arrangement.spacedBy(10.dp)) {
            if (extra != null) Box(Modifier.fillMaxWidth().height(48.dp).glass(look, CircleShapeOf, haze), Alignment.CenterStart) { With(look.copy(top = 0.dp, bottom = 0.dp)) { Content(extra) } }
            Row(Modifier.fillMaxWidth().height(bar).glass(look, CircleShapeOf, haze).padding(4.dp)) {
                for (t in tabs) { val on = t.tag == now; val view = androidx.compose.ui.platform.LocalView.current
                    val pill by androidx.compose.animation.core.animateFloatAsState(if (on) 1f else 0f, SOFT, label = "tab")
                    Box(Modifier.weight(1f).fillMaxHeight().drawBehind { if (pill > .01f) drawRoundRect(look.fill, Offset(size.width * .5f * (1 - pill), 0f), Size(size.width * pill, size.height), androidx.compose.ui.geometry.CornerRadius(size.height / 2), alpha = pill) }
                        .clickable(remember { MutableInteractionSource() }, null, role = androidx.compose.ui.semantics.Role.Tab) { view.haptic(Haptic.TICK); if (chosen != null) chosen.set(t.tag) else own = t.tag }, Alignment.Center) {
                        With(look.copy(ink = if (on) tone(look.tint) else tone(look.label), type = Type(10f, 600), lines = 1, top = 0.dp, bottom = 0.dp)) { TabLabel(t.label) }
                    }
                }
            }
        }
    }
}
private class Tab(val item: Views.Item, val tag: Any, val label: Content0?, val badge: Long)
/** Stays as it is but is not drawn. */
private val Away = Modifier.layout { m, c -> m.measure(c); layout(0, 0) {} }

@Composable
private fun TabLabel(c: Content0?) = Column(horizontalAlignment = Alignment.CenterHorizontally) {
    for (i in if (c == null) emptyList() else Views.read(c)) key(i.key) { val n = i.view as? Node; val look = LocalLook.current
        val name = when (n?.kind) { "LabelsystemImage" -> n.arg<String>(1); "ImagesystemName" -> n.arg<String>(0); else -> null }
        if (name != null) Icon(Symbols[name], null, Modifier.size(27.dp), tint = look.colour(look.ink))
        if (n?.kind == "LabelsystemImage") Text(n.arg<String>(0), style = look.text(), maxLines = 1) else if (name == null) Draw(i.view)
    }
}

// ---- what lies above everything: sheets and questions ----

@Stable
internal class Desk {
    class Sheet(val full: Boolean, val ask: Node?) { var on: Binding<Boolean>? = null; lateinit var look: Look; var content by mutableStateOf<Content0?>(null); val at = Animatable(1f) }
    val sheets = mutableStateListOf<Sheet>(); var accessory: Content0? by mutableStateOf(null); var top = 0.dp; var bottom = 0.dp; lateinit var picture: @Composable (String, Modifier) -> Unit

    @Composable fun Offer(on: Binding<Boolean>, full: Boolean, look: Look, c: Content0) { val s = remember { Sheet(full, null) }; put(s, on, look, c) }
    @Composable fun Ask(n: Node, look: Look) { val s = remember { Sheet(false, n) }; put(s, n.arg(1), look, n.arg(2)) }
    @Composable private fun put(s: Sheet, on: Binding<Boolean>, look: Look, c: Content0) { val open = on.get(); SideEffect { s.on = on; s.look = look; s.content = c; if (open && s !in sheets) sheets += s } }
}

@Composable
internal fun DeskView(desk: Desk, m: Modifier, content: @Composable () -> Unit) = Box(m.fillMaxSize().background(Color.Black)) {
    Box(Modifier.fillMaxSize().graphicsLayer {
        val back = desk.sheets.filter { it.ask == null && !it.full }.maxOfOrNull { 1f - it.at.value }?.coerceIn(0f, 1f) ?: 0f
        if (back > 0f) { scaleX = 1f - .07f * back; scaleY = scaleX; translationY = 6.dp.toPx() * back; shape = androidx.compose.foundation.shape.RoundedCornerShape(38.dp * back); clip = true }
    }) { content() }
    for (s in desk.sheets) key(s) { if (s.ask != null) Question(desk, s) else SheetView(desk, s) }
}

@Composable
private fun SheetView(desk: Desk, s: Desk.Sheet) {
    val scope = rememberCoroutineScope(); val open = s.on?.get() == true
    LaunchedEffect(open) { if (open) s.at.animateTo(0f, spring(.9f, 300f)) else { s.at.animateTo(1f, spring(1f, 380f)); desk.sheets.remove(s) } }
    val close = { s.on?.set(false); Unit }; BackHandler(open, close)
    var high by remember { mutableIntStateOf(1) }
    fun pull(d: Float) { scope.launch { s.at.snapTo((s.at.value + d / high).coerceIn(0f, 1f)) } }
    fun let(v: Float) { if (v > 900f || s.at.value > .28f) close() else scope.launch { s.at.animateTo(0f, spring(.9f, 300f)) } }
    // A list within the sheet moves first; at its start the sheet goes along.
    val nested = remember { object : NestedScrollConnection {
        override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset { if (available.y < 0 && s.at.value > 0f) { pull(available.y); return Offset(0f, available.y) }; return Offset.Zero }
        override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset { if (available.y > 0 && source == NestedScrollSource.UserInput) { pull(available.y); return Offset(0f, available.y) }; return Offset.Zero }
        override suspend fun onPreFling(available: Velocity): Velocity { if (s.at.value > 0f) { let(available.y); return available }; return Velocity.Zero }
    } }
    val look = s.look.copy(top = if (s.full) desk.top else 12.dp, bottom = desk.bottom, page = null, reader = null, dismiss = close, inRow = false, across = false, ink = null, type = Type(17f, 400))
    Box(Modifier.fillMaxSize().drawBehind { drawRect(Color.Black, alpha = .4f * (1f - s.at.value).coerceIn(0f, 1f)) }.then(if (open) Modifier.tapped(true, null, close) else Modifier))
    Box(Modifier.fillMaxSize().padding(top = if (s.full) 0.dp else desk.top + 10.dp).onSizeChanged { high = it.height.coerceAtLeast(1) }.graphicsLayer {
        translationY = size.height * s.at.value; val r = if (s.full) 44.dp * (s.at.value * 6).coerceAtMost(1f) else 38.dp; shape = RoundedOf(r, 0.dp); clip = r > 0.dp }
        .background(look.ground).nestedScroll(nested).draggable(rememberDraggableState(::pull), Orientation.Vertical, onDragStopped = { let(it) }).tapped(true, null) {}) {
        With(look) { s.content?.let { Content(it) } }
        if (!s.full) Box(Modifier.align(Alignment.TopCenter).padding(top = 6.dp).size(36.dp, 5.dp).background(look.faint.copy(alpha = .35f), CircleShapeOf))
    }
}

@Composable
private fun Question(desk: Desk, s: Desk.Sheet) {
    val open = s.on?.get() == true; val look = s.look.copy(top = 0.dp, bottom = 0.dp, page = null, inRow = false, across = false)
    LaunchedEffect(open) { if (open) s.at.animateTo(0f, spring(.8f, 420f)) else { s.at.animateTo(1f, spring(1f, 700f)); desk.sheets.remove(s) } }
    BackHandler(open) { s.on?.set(false) }
    Box(Modifier.fillMaxSize().drawBehind { drawRect(Color.Black, alpha = .35f * (1f - s.at.value).coerceIn(0f, 1f)) }.tapped(true, null) {}, Alignment.Center) {
        Column(Modifier.width(300.dp).graphicsLayer { alpha = 1f - s.at.value.coerceIn(0f, 1f); val k = 1f + .12f * s.at.value; scaleX = k; scaleY = k }.clip(androidx.compose.foundation.shape.RoundedCornerShape(34.dp)).background(if (look.dark) Color(0xFF2A2A2D) else Color(0xFFF9F9FB)).padding(16.dp)) {
            Text(s.ask!!.arg<String>(0), Modifier.padding(start = 8.dp, end = 8.dp, top = 6.dp), style = look.copy(type = Type(17f, 600), ink = null).text())
            s.ask.arg<Content0?>(3)?.let { Box(Modifier.padding(start = 8.dp, end = 8.dp, top = 6.dp)) { With(look.copy(type = Type(15f, 400), ink = Node.color("secondary"))) { Content(it) } } }
            Spacer(Modifier.height(18.dp))
            val all = s.content?.let { Views.read(it) }.orEmpty().mapNotNull { it.view as? Node }.filter { it.kind == "Button" }.ifEmpty { listOf(Node.of("Button", "OK", null, F0<Void> { null })) }
            val one: @Composable (Node, Modifier) -> Unit = { b, m -> val red = b.arg<String?>(1) == "destructive"; val main = all.size == 1 || b.arg<String?>(1) == null
                Box(m.height(46.dp).clip(CircleShapeOf).background(if (main) look.tint else look.fill).clickable { s.on?.set(false); b.arg<F0<Void>>(2).call() }, Alignment.Center) { With(look.copy(ink = if (red) Node.color("red") else if (main) Node.color("white") else null, type = Type(17f, 500), lines = 1)) { Words(b.arg<Any>(0)) } } }
            if (all.size == 2) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { for (b in all) one(b, Modifier.weight(1f)) } else Column(verticalArrangement = Arrangement.spacedBy(8.dp)) { for (b in all) one(b, Modifier.fillMaxWidth()) }
        }
    }
}
