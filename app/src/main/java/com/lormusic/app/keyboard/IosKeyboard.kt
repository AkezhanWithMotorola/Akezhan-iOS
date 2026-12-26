package com.lormusic.app.keyboard

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.platform.*
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import com.lormusic.app.Haptic
import com.lormusic.app.KeyClicks
import com.lormusic.app.beta190Text
import com.lormusic.app.haptic
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Where the letters go. */
internal interface Typist {
    fun type(text: String)
    fun delete()
    fun enter()
    /** Moves the caret by so many characters. */
    fun move(by: Int)
    /** What stands before the caret, the last part of it. */
    fun before(): String
    /** Puts [text] in the place of the word which is being written. */
    fun complete(text: String) { repeat(Suggest.part(before()).length) { delete() }; type("$text ") }
}

internal enum class Enter { RETURN, GO, SEARCH, NEXT, DONE }

/** The colors of the design, for day and night. */
internal class Paints(night: Boolean) {
    val back = if (night) Color(0xFF1B1B1B) else Color(0xFFE0E0E2); val key = if (night) Color(0xFF5A5A5A) else Color.White; val side = if (night) Color(0xFF3A3A3A) else Color.White
    val down = if (night) Color(0xFF8A8A8C) else Color(0xFFC6C7CC); val ink = if (night) Color.White else Color(0xFF111111); val soft = if (night) Color(0xB3FFFFFF) else Color(0x99000000); val line = if (night) Color(0x33FFFFFF) else Color(0x26000000)
    val blue = Color(0xFF0088FF); val shadow = if (night) Color(0x80000000) else Color(0x33000000)
}

internal val PITCH = 55.5.dp; private val HIGH = 45.dp; private val TOP = 13.dp; private val STRIP = 42.dp; private val FOOT = 52.dp

/** How high the keyboard stands, without the bar of the system under it. */
internal fun keyboardHeight(kind: Kind, tongue: Tongue, strip: Boolean): Dp = TOP + PITCH * (if (kind.letters && tongue == Tongue.KK && kind in setOf(Kind.TEXT, Kind.SEARCH)) 5 else 4) + (if (strip) STRIP else 0.dp) + (if (kind.digits) 14.dp else FOOT)
internal fun hasStrip(kind: Kind, passwords: Boolean) = kind == Kind.TEXT || kind == Kind.SEARCH || kind == Kind.EMAIL || kind == Kind.PASSWORD && passwords

/**
 * The keyboard of iOS. It is one drawing: a hand which types fast has two or three fingers down at a time, and each has its own key.
 * @param loud plays the clicks; the fields of the app play them themselves. @param system switches to the keyboard of the phone. @param passwords the row which leads to the saved passwords; they are kept
 * by the phone, so it leads to its keyboard. @param mic dictation, or null when the phone has none.
 */
@Composable
internal fun IosKeyboard(kind: Kind, enter: Enter, typist: Typist, night: Boolean, modifier: Modifier = Modifier, loud: Boolean = false, system: () -> Unit, passwords: Boolean = false, mic: (() -> Unit)? = null, bottom: Dp = 0.dp) {
    val context = LocalContext.current; val view = LocalView.current; val scope = rememberCoroutineScope(); val measure = rememberTextMeasurer(160); val density = LocalDensity.current
    val paints = remember(night) { Paints(night) }; val tongue = Keyboard.tongue
    var page by remember(kind) { mutableStateOf(Page.LETTERS) }; var faces by remember(kind) { mutableStateOf(false) }; var shift by remember(kind) { mutableIntStateOf(0) }; var before by remember(typist) { mutableStateOf(typist.before()) }; var menu by remember { mutableStateOf(false) }
    val down = remember { mutableStateMapOf<PointerId, Key>() }; var choice by remember { mutableStateOf<Choice?>(null) }; var gliding by remember { mutableStateOf(false) }
    val sentences = kind == Kind.TEXT
    fun look() { val now = typist.before(); if (now != before) before = now; if (shift != 2) shift = if (sentences && page == Page.LETTERS && capital(now)) 1 else 0 }
    LaunchedEffect(typist, kind) { while (true) { val now = typist.before(); if (now != before) look(); delay(180) } }
    LaunchedEffect(typist, kind) { look() }
    LaunchedEffect(tongue) { Suggest.load(context, tongue); if (loud) KeyClicks.prepare(context) }
    val space = lettersFor(kind, tongue).title
    val rows = remember(kind, page, tongue, shift > 0) { rows(kind, page, tongue, shift > 0, space) }
    fun click(k: Key) { view.haptic(Haptic.TICK); if (loud) KeyClicks.play(context, when ((k as? Key.Act)?.what) { null -> KeyClicks.Key.LETTER; What.DELETE -> KeyClicks.Key.DELETE; else -> KeyClicks.Key.WIDE }) }
    var lastShift by remember { mutableLongStateOf(0L) }; var lastSpace by remember { mutableLongStateOf(0L) }
    fun done(k: Key, text: String? = null, at: Long) {
        when (k) {
            is Key.Letter -> { typist.type(text ?: k.text); if (page != Page.LETTERS && (text ?: k.text) == "'") page = Page.LETTERS }
            is Key.Act -> when (k.what) {
                What.SHIFT -> { val twice = at - lastShift < 320; lastShift = at; shift = if (twice) 2 else if (shift > 0) 0 else 1; return }
                What.SPACE -> { val b = typist.before(); if (sentences && at - lastSpace < 420 && fullStop(b)) { typist.delete(); typist.type(". ") } else typist.type(" "); lastSpace = at; if (page != Page.LETTERS) page = Page.LETTERS }
                What.NUMBERS -> { page = Page.NUMBERS; return }; What.MARKS -> { page = Page.MARKS; return }; What.LETTERS -> { page = Page.LETTERS; look(); return }
                What.ENTER -> typist.enter(); What.EMOJI -> { faces = true; return }; What.DELETE -> Unit
            }
        }
        look()
    }
    val strip = hasStrip(kind, passwords); val high = keyboardHeight(kind, tongue, strip)
    Box(modifier.fillMaxWidth().height(high + bottom).clip(RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp)).background(paints.back)) {
        Column(Modifier.fillMaxSize()) {
            if (strip) Strip(kind, tongue, before, passwords, paints, system) { word -> click(SPACE_KEY); if (kind == Kind.EMAIL) { repeat(before.substringAfterLast('@').length) { typist.delete() }; typist.type(word) } else typist.complete(word); look() }
            if (faces) Faces(paints, Modifier.weight(1f), { click(LETTER_KEY); typist.type(it); look() }, { click(DELETE_KEY); typist.delete(); look() }, { faces = false }) else {
                Canvas(Modifier.fillMaxWidth().height(TOP + PITCH * rows.size).clearAndSetSemantics { }.pointerInput(rows, typist) {
                    val at = places(rows, size.width.toFloat(), TOP.toPx(), 5.dp.toPx(), 6.dp.toPx(), PITCH.toPx(), HIGH.toPx())
                    val holds = HashMap<PointerId, Job>(); val starts = HashMap<PointerId, Offset>(); var steps = 0
                    fun near(p: Offset) = at.filter { it.key !is Key.Letter || it.key.text.isNotEmpty() }.minBy { val b = it.box; val dx = maxOf(b.left - p.x, 0f, p.x - b.right); val dy = maxOf(b.top - p.y, 0f, p.y - b.bottom); dx * dx + dy * dy * 1.6f }
                    fun up(id: PointerId, time: Long) { holds.remove(id)?.cancel(); starts.remove(id); val k = down.remove(id) ?: return; val c = choice; if (c != null && c.finger == id) { choice = null; done(k, c.all[c.at], time) } else if (gliding && k is Key.Act && k.what == What.SPACE) gliding = false else if (k !is Key.Act || k.what != What.DELETE) done(k, at = time) }
                    try { awaitPointerEventScope { while (true) {
                        val e = awaitPointerEvent()
                        for (c in e.changes) {
                            if (c.changedToDown()) {
                                // The finger before is finished with its letter when the next one comes.
                                down.keys.toList().filter { it != c.id && down[it] is Key.Letter && choice == null }.forEach { up(it, c.uptimeMillis) }
                                val place = near(c.position); val k = place.key; down[c.id] = k; starts[c.id] = c.position; click(k)
                                holds[c.id] = scope.launch {
                                    if (k is Key.Act && k.what == What.DELETE) { typist.delete(); look(); delay(420); var n = 0; while (true) { typist.delete(); click(k); look(); n++; delay(if (n > 12) 45 else 95) } }
                                    if (k is Key.Act && k.what == What.SPACE) { delay(380); gliding = true; steps = 0; starts[c.id]?.let { s -> starts[c.id] = s }; view.haptic(Haptic.TAP) }
                                    if (k is Key.Letter && k.more.isNotEmpty()) { delay(360); val all = if (k.more.startsWith(".")) k.more.split('.').filter { it.isNotEmpty() }.map { ".$it" } else listOf(k.text) + k.more.map { it.toString() }; choice = Choice(c.id, all, 0, place.box); view.haptic(Haptic.TAP) }
                                }
                                c.consume()
                            } else if (c.changedToUp()) { up(c.id, c.uptimeMillis); c.consume() } else if (c.pressed && c.positionChanged()) {
                                val k = down[c.id]; val pick = choice
                                if (pick != null && pick.finger == c.id) { val n = pick.index(c.position.x, size.width.toFloat(), 6.dp.toPx()); if (n != pick.at) { choice = pick.copy(at = n); view.haptic(Haptic.TICK) } }
                                else if (k is Key.Act && k.what == What.SPACE) { val s = starts[c.id]; if (s != null) { val now = ((c.position.x - s.x) / 9.dp.toPx()).toInt(); if (gliding) { if (now != steps) { typist.move(now - steps); steps = now; view.haptic(Haptic.TICK) } } else steps = now } }
                                else if (k is Key.Letter) { val other = near(c.position).key; if (other is Key.Letter && other != k) { holds.remove(c.id)?.cancel(); down[c.id] = other } }
                                c.consume()
                            }
                        }
                    } } } finally { holds.values.forEach { it.cancel() }; down.clear(); choice = null; gliding = false }
                }) {
                    val at = places(rows, size.width, TOP.toPx(), 5.dp.toPx(), 6.dp.toPx(), PITCH.toPx(), HIGH.toPx()); val pressed = down.values.toSet()
                    for (p in at) key(p, p.key in pressed && !(gliding), paints, measure, enter, shift, gliding, kind.digits)
                    choice?.let { choices(it, paints, measure) }
                }
                if (kind.letters) Row(Modifier.fillMaxWidth().height(FOOT).padding(horizontal = 22.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box { Box(Modifier.size(46.dp).pointerInput(Unit) { detectTapGestures(onLongPress = { view.haptic(Haptic.TAP); menu = true }, onTap = { click(SPACE_KEY); if (Keyboard.tongues.size > 1) { Keyboard.next(context); page = Page.LETTERS } else menu = true }) }, Alignment.Center) { SignView(Sign.GLOBE, beta190Text("Язык и системная клавиатура", "Language and system keyboard", "Мова й системна клавіатура", "Sprache und Systemtastatur", "Język i klawiatura systemowa"), size = 26.dp, color = paints.soft) } }
                    Spacer(Modifier.weight(1f))
                    if (mic != null) Box(Modifier.size(46.dp).clip(RoundedCornerShape(23.dp)).clickable { mic() }, Alignment.Center) { SignView(Sign.MIC, beta190Text("Диктовка", "Dictation", "Диктування", "Diktat", "Dyktowanie"), size = 26.dp, color = paints.soft) }
                }
            }
        }
        if (menu) Languages(paints, Modifier.align(Alignment.BottomStart).padding(start = 12.dp, bottom = bottom + 50.dp), { menu = false }, { Keyboard.pick(context, it); page = Page.LETTERS; menu = false }, { menu = false; system() }, { menu = false; Keyboard.turn(context, false); system() })
    }
}

private val SPACE_KEY = Key.Act(What.SPACE, 1f); private val DELETE_KEY = Key.Act(What.DELETE, 1f); private val LETTER_KEY = Key.Letter("")

/** The letters behind a long press. @property at the one under the finger. */
private data class Choice(val finger: PointerId, val all: List<String>, val at: Int, val over: Rect) {
    fun cell() = if (all[0].length > 1) over.width * 1.45f else over.width.coerceIn(0f, over.height * .95f)
    fun left(width: Float, edge: Float) = (over.center.x - cell() / 2).coerceAtMost(width - edge - cell() * all.size).coerceAtLeast(edge)
    fun index(x: Float, width: Float, edge: Float) = ((x - left(width, edge)) / cell()).toInt().coerceIn(all.indices)
}

private fun DrawScope.words(measure: TextMeasurer, text: String, at: Offset, size: TextUnit, color: Color, weight: FontWeight = FontWeight.Normal) {
    val t = measure.measure(text, TextStyle(color, size, weight), maxLines = 1, softWrap = false); drawText(t, topLeft = Offset(at.x - t.size.width / 2f, at.y - t.size.height / 2f))
}

private fun DrawScope.key(p: Place, pressed: Boolean, c: Paints, measure: TextMeasurer, enter: Enter, shift: Int, gliding: Boolean, pad: Boolean) {
    val b = p.box; val k = p.key; val r = CornerRadius(8.5.dp.toPx()); val blue = k is Key.Act && k.what == What.ENTER && enter != Enter.RETURN
    if (k is Key.Letter && k.text.isEmpty()) return
    val bare = pad && p.row == 3 && !(k is Key.Letter && k.text == "0")
    if (!bare || pressed) {
        drawRoundRect(c.shadow, Offset(b.left, b.top + 1.dp.toPx()), b.size, r)
        val base = if (blue) c.blue else if (k is Key.Letter || (k as Key.Act).what == What.SPACE) c.key else c.side
        drawRoundRect(if (pressed) (if (blue) lerp(c.blue, Color.Black, .2f) else c.down) else if (k is Key.Act && k.what == What.SHIFT && shift > 0) c.key else base, b.topLeft, b.size, r)
    }
    val ink = if (blue) Color.White else c.ink; val mid = b.center
    when (k) {
        is Key.Letter -> if (k.under.isNotEmpty() && k.text != "+") { words(measure, k.text, mid - Offset(0f, 7.dp.toPx()), 24.sp, ink); words(measure, k.under, mid + Offset(0f, 12.dp.toPx()), 10.sp, ink, FontWeight.SemiBold) }
            else words(measure, k.under.ifEmpty { k.text }, mid, if (k.under.isNotEmpty()) 19.sp else if (k.text.length > 1) 16.sp else 23.sp, ink.copy(alpha = if (gliding) .25f else 1f))
        is Key.Act -> when (k.what) {
            What.SHIFT -> (if (shift == 2) Sign.LOCKED else if (shift == 1) Sign.SHIFTED else Sign.SHIFT).draw(this, mid, 22.dp.toPx(), ink); What.DELETE -> Sign.DELETE.draw(this, mid, 23.dp.toPx(), ink)
            What.EMOJI -> Sign.SMILE.draw(this, mid, 23.dp.toPx(), ink); What.MARKS -> words(measure, "#+=", mid, 15.sp, ink); What.NUMBERS, What.LETTERS -> words(measure, k.label ?: "123", mid, 16.sp, ink); What.SPACE -> words(measure, if (gliding) "‹  ›" else k.label.orEmpty(), mid, 14.sp, c.soft.copy(alpha = .55f))
            What.ENTER -> when (enter) { Enter.RETURN -> Sign.RETURN; Enter.GO, Enter.NEXT -> Sign.GO; Enter.SEARCH -> Sign.SEARCH; Enter.DONE -> Sign.CHECK }.draw(this, mid, 22.dp.toPx(), ink)
        }
    }
}

private fun DrawScope.choices(c: Choice, p: Paints, measure: TextMeasurer) {
    val cell = c.cell(); val edge = 6.dp.toPx(); val x = c.left(size.width, edge); val high = c.over.height + 4.dp.toPx(); val y = (c.over.top - high - 6.dp.toPx()).coerceAtLeast(1.dp.toPx()); val r = CornerRadius(11.dp.toPx())
    drawRoundRect(p.shadow, Offset(x - 2.dp.toPx(), y + 2.dp.toPx()), Size(cell * c.all.size + 4.dp.toPx(), high), r); drawRoundRect(p.key, Offset(x, y), Size(cell * c.all.size, high), r)
    c.all.forEachIndexed { i, s -> val at = Offset(x + cell * i, y); if (i == c.at) drawRoundRect(p.blue, at, Size(cell, high), r); words(measure, s, at + Offset(cell / 2, high / 2), if (s.length > 1) 16.sp else 24.sp, if (i == c.at) Color.White else p.ink) }
}

@Composable
private fun Strip(kind: Kind, tongue: Tongue, before: String, passwords: Boolean, c: Paints, system: () -> Unit, pick: (String) -> Unit) = Row(Modifier.fillMaxWidth().height(STRIP).padding(top = 6.dp, start = 8.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
    if (kind == Kind.PASSWORD) { if (passwords) Row(Modifier.fillMaxSize().clip(RoundedCornerShape(10.dp)).clickable(onClick = system), Arrangement.Center, Alignment.CenterVertically) { SignView(Sign.KEY, null, size = 20.dp, color = c.ink); Spacer(Modifier.width(6.dp)); Text(beta190Text("Пароли", "Passwords", "Паролі", "Passwörter", "Hasła"), color = c.ink, fontSize = 16.sp) }; return@Row }
    val offers = remember(kind, tongue, before, Suggest.ready(tongue)) { if (kind == Kind.EMAIL) mails(before) else Suggest.three(tongue, before) }
    offers.forEachIndexed { i, w ->
        if (i > 0) Box(Modifier.width(1.dp).height(22.dp).background(c.line))
        Box(Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(10.dp)).clickable { pick(w) }, Alignment.Center) { Text(w, color = c.ink, fontSize = 17.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center) }
    }
}
internal fun mails(before: String): List<String> { if ('@' !in before) return emptyList(); val part = before.substringAfterLast('@'); return listOf("gmail.com", "mail.ru", "icloud.com", "yandex.ru", "outlook.com", "proton.me").filter { it.startsWith(part, true) && !it.equals(part, true) }.take(3) }

@Composable
private fun Languages(c: Paints, modifier: Modifier, close: () -> Unit, pick: (Tongue) -> Unit, system: () -> Unit, always: () -> Unit) {
    Box(Modifier.fillMaxSize().pointerInput(Unit) { detectTapGestures { close() } })
    Column(modifier.widthIn(max = 300.dp).clip(RoundedCornerShape(18.dp)).background(c.key).border(1.dp, c.line, RoundedCornerShape(18.dp)).verticalScroll(rememberScrollState()).padding(6.dp)) {
        @Composable fun line(text: String, on: Boolean = false, go: () -> Unit) = Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable(onClick = go).padding(horizontal = 14.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) { Text(text, Modifier.weight(1f), color = c.ink, fontSize = 16.sp); if (on) SignView(Sign.CHECK, null, size = 16.dp, color = c.blue) }
        for (t in Tongue.entries) line(t.title, t == Keyboard.tongue) { pick(t) }
        Box(Modifier.fillMaxWidth().padding(vertical = 4.dp).height(1.dp).background(c.line))
        line(beta190Text("Системная клавиатура", "System keyboard", "Системна клавіатура", "Systemtastatur", "Klawiatura systemowa"), go = system)
        line(beta190Text("Всегда системная", "Always the system one", "Завжди системна", "Immer die des Systems", "Zawsze systemowa"), go = always)
    }
}

@Composable
private fun Faces(c: Paints, modifier: Modifier, type: (String) -> Unit, delete: () -> Unit, back: () -> Unit) = Column(modifier.fillMaxWidth()) {
    val groups = remember { emojiGroups() }; val grid = rememberLazyGridState(); val scope = rememberCoroutineScope(); val starts = remember { groups.runningFold(0) { n, g -> n + g.size } }
    LazyVerticalGrid(GridCells.Adaptive(44.dp), Modifier.weight(1f).fillMaxWidth().padding(horizontal = 6.dp), grid, contentPadding = PaddingValues(top = 8.dp)) {
        items(groups.flatten()) { e -> Box(Modifier.aspectRatio(1f).clip(RoundedCornerShape(10.dp)).clickable { type(e) }, Alignment.Center) { Text(e, fontSize = 28.sp, maxLines = 1) } }
    }
    Row(Modifier.fillMaxWidth().height(FOOT).padding(horizontal = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.height(40.dp).clip(RoundedCornerShape(10.dp)).clickable(onClick = back).padding(horizontal = 12.dp), Alignment.Center) { Text(if (Keyboard.tongue in setOf(Tongue.RU, Tongue.KK, Tongue.UK)) "АБВ" else "ABC", color = c.ink, fontSize = 16.sp) }
        groups.forEachIndexed { i, g -> Box(Modifier.weight(1f).height(40.dp).clip(RoundedCornerShape(10.dp)).clickable { scope.launch { grid.scrollToItem(starts[i]) } }, Alignment.Center) { Text(g.first(), fontSize = 19.sp, maxLines = 1) } }
        Box(Modifier.size(46.dp).clip(RoundedCornerShape(10.dp)).clickable(onClick = delete), Alignment.Center) { SignView(Sign.DELETE, beta190Text("Удалить", "Delete", "Видалити", "Löschen", "Usuń"), color = c.ink) }
    }
}

/** What this phone can draw, by kind: faces and hands, hearts, animals and food, places and sport, things, flags. */
private fun emojiGroups(): List<List<String>> {
    val paint = android.graphics.Paint(); fun set(vararg r: IntRange) = r.flatMap { it.toList() }.map { String(Character.toChars(it)) + if (it < 0x1F000) "\uFE0F" else "" }.filter { paint.hasGlyph(it) }
    val flags = listOf("KZ", "RU", "UA", "BY", "UZ", "KG", "TJ", "TM", "AZ", "AM", "GE", "DE", "PL", "US", "GB", "FR", "ES", "IT", "PT", "TR", "CN", "JP", "KR", "IN", "BR", "CA", "AU", "SE", "NO", "FI", "CZ", "NL").map { cc -> cc.map { String(Character.toChars(0x1F1E6 + (it - 'A'))) }.joinToString("") }.filter { paint.hasGlyph(it) }
    return listOf(set(0x1F600..0x1F644, 0x1F910..0x1F92F, 0x1F970..0x1F97A, 0x1FAE0..0x1FAE8, 0x1F440..0x1F450, 0x1F645..0x1F64F, 0x1F918..0x1F91F, 0x1FAF0..0x1FAF8, 0x1F466..0x1F487), set(0x2764..0x2764, 0x1F493..0x1F49F, 0x1F90D..0x1F90F, 0x1F9E1..0x1F9E1, 0x1F525..0x1F525, 0x2728..0x2728, 0x2B50..0x2B50, 0x1F4A5..0x1F4AF, 0x1F3B5..0x1F3BC, 0x1F399..0x1F39A, 0x1F3A4..0x1F3A9),
        set(0x1F400..0x1F43E, 0x1F980..0x1F9AE, 0x1F330..0x1F344, 0x1F345..0x1F37F, 0x1F950..0x1F96F), set(0x26BD..0x26BE, 0x1F3C0..0x1F3CA, 0x1F3CF..0x1F3D3, 0x1F680..0x1F6A4, 0x1F6B2..0x1F6B2, 0x1F30D..0x1F320, 0x2600..0x2603, 0x2744..0x2744, 0x1F3D4..0x1F3DF, 0x1F3E0..0x1F3EF), set(0x1F4A1..0x1F4A4, 0x1F4B0..0x1F4B8, 0x1F4BB..0x1F4BF, 0x1F4DA..0x1F4F9, 0x1F500..0x1F514, 0x1F380..0x1F393, 0x1F450..0x1F462), flags).filter { it.isNotEmpty() }
}
