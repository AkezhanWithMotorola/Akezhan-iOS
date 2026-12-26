package com.lormusic.app.keyboard

/** What a field wants to be filled with; every kind has its own keys. */
enum class Kind { TEXT, SEARCH, URL, EMAIL, PASSWORD, PHONE, DECIMAL, NUMBER; val digits get() = this >= PHONE; val letters get() = !digits }

/** The languages of the letters. [more] is behind a long press. */
enum class Tongue(val code: String, val title: String, rows: String, more: String) {
    RU("ru", "Русский", "йцукенгшщзх фывапролджэ ячсмитьбю", "её ьъ"),
    EN("en", "English", "qwertyuiop asdfghjkl zxcvbnm", "eéèêë aàáâäå oôöòó uûüùú iîïí cç nñ sß yÿ"),
    KK("kk", "Қазақша", "әіңғүұқөһ йцукенгшщзх фывапролджэ ячсмитьбю", "её ьъ"),
    UK("uk", "Українська", "йцукенгшщзхї фівапролджє ячсмитьбю", "гґ ь'"),
    DE("de", "Deutsch", "qwertzuiopü asdfghjklöä yxcvbnm", "sß eéè aàâ"),
    PL("pl", "Polski", "qwertyuiop asdfghjkl zxcvbnm", "aą cć eę lł nń oó sś zżź");

    val rows = rows.split(' '); private val under = more.split(' ').associate { it[0] to it.drop(1) }
    fun more(c: Char): String = under[c].orEmpty()
    companion object { fun of(code: String) = entries.firstOrNull { it.code == code } }
}

/** One key. [wide] is its share of the free room of the row; letters have 1. */
internal sealed interface Key {
    val wide: Float
    data class Letter(val text: String, val more: String = "", override val wide: Float = 1f, val under: String = "") : Key
    data class Act(val what: What, override val wide: Float, val label: String? = null) : Key
}
internal enum class What { SHIFT, DELETE, NUMBERS, MARKS, LETTERS, SPACE, ENTER, EMOJI }
internal enum class Page { LETTERS, NUMBERS, MARKS }
/** @property inset empty room on both sides, counted in letters. */
internal data class Row(val keys: List<Key>, val inset: Float = 0f)
/** A key and where it is; [box] is what is drawn. */
internal class Place(val key: Key, val box: androidx.compose.ui.geometry.Rect, val row: Int)

private const val DIGITS = "1234567890"

/** On a field for an address there is nothing to be written in Russian. */
internal fun lettersFor(kind: Kind, tongue: Tongue) = if (kind == Kind.URL || kind == Kind.EMAIL || kind == Kind.PASSWORD) (if (tongue == Tongue.DE || tongue == Tongue.PL) tongue else Tongue.EN) else tongue

internal fun rows(kind: Kind, page: Page, tongue: Tongue, upper: Boolean, space: String): List<Row> {
    if (kind.digits) return pad(kind)
    val t = lettersFor(kind, tongue)
    fun letter(c: Char) = Key.Letter(if (upper) c.uppercase() else c.toString(), t.more(c).let { if (upper) it.uppercase() else it })
    fun plain(s: String) = s.map { Key.Letter(it.toString(), MARKS[it].orEmpty()) }
    val del = { w: Float -> Key.Act(What.DELETE, w) }
    val top = when (page) {
        Page.LETTERS -> { val most = t.rows.maxOf { it.length }; t.rows.mapIndexed { i, r ->
if (i == t.rows.lastIndex) Row(listOf(Key.Act(What.SHIFT, 1f)) + r.map(::letter) + del(1f)) else Row(r.map(::letter), (most - r.length) / 2f)
        } }
        Page.NUMBERS -> listOf(Row(plain(DIGITS)), Row(plain("-/:;()€&@\"")), Row(listOf(Key.Act(What.MARKS, 1f)) + plain(".,?!'").map { it.copy(wide = 1.34f) } + del(1f)))
        Page.MARKS -> listOf(Row(plain("[]{}#%^*+=")), Row(plain("_\\|~<>$£₸•")), Row(listOf(Key.Act(What.NUMBERS, 1f)) + plain(".,?!'").map { it.copy(wide = 1.34f) } + del(1f)))
    }
    val flip = Key.Act(if (page == Page.LETTERS) What.NUMBERS else What.LETTERS, if (kind == Kind.SEARCH || kind == Kind.TEXT) 1.25f else 2.35f, if (page != Page.LETTERS) (if (t == Tongue.RU || t == Tongue.KK || t == Tongue.UK) "АБВ" else "ABC") else if (kind == Kind.PASSWORD) ".?123" else "123")
    fun dot(s: String) = Key.Letter(s, if (s == ".") ".com.ru.kz".takeIf { kind != Kind.TEXT && kind != Kind.SEARCH && kind != Kind.PASSWORD }.orEmpty() else "")
    val face = Key.Act(What.EMOJI, 1.15f); val enter = Key.Act(What.ENTER, if (kind == Kind.SEARCH) 1.65f else 2.35f)
    val last = when (kind) {
        Kind.URL -> listOf(flip.copy(wide = 1.9f), Key.Act(What.SPACE, 3.1f, space), dot("/"), dot("."), enter.copy(wide = 1.65f))
        Kind.EMAIL -> listOf(flip, Key.Act(What.SPACE, 3.0f, space), dot("@"), dot("."), enter)
        Kind.PASSWORD -> listOf(flip, Key.Act(What.SPACE, 2.8f, space), dot("@"), dot("."), enter)
        Kind.SEARCH -> listOf(flip, face, Key.Act(What.SPACE, 4.6f, space), dot("."), enter)
        else -> listOf(flip, face, Key.Act(What.SPACE, 5.2f, space), enter)
    }
    return top + Row(last)
}

/** What lies under the marks. */
private val MARKS = mapOf('-' to "–—•", '/' to "\\", '€' to "$£₸₽¥", '&' to "§", '"' to "«»„“”", '.' to "…", '?' to "¿", '!' to "¡", '\'' to "’‘`", '%' to "‰", '=' to "≠≈", '0' to "°")

private fun pad(kind: Kind): List<Row> {
    val names = listOf("", "ABC", "DEF", "GHI", "JKL", "MNO", "PQRS", "TUV", "WXYZ")
    val last = listOf(when (kind) { Kind.PHONE -> Key.Letter("+", "*#", 1f, "+*#"); Kind.DECIMAL -> Key.Letter(","); else -> Key.Letter("") }, Key.Letter("0"), Key.Act(What.DELETE, 1f))
    return (0..2).map { r -> Row((1..3).map { c -> (r * 3 + c).let { Key.Letter("$it", under = names[it - 1]) } }) } + Row(last)
}

/** Whether the next letter ought to be a capital, by what stands before the caret. */
internal fun capital(before: CharSequence): Boolean { val b = before.trimEnd(' '); return b.isEmpty() || b.endsWith('\n') || before.length > b.length && b.last() in ".!?…" }
/** Two spaces make a full stop. @param before the text before the second one. */
internal fun fullStop(before: CharSequence) = before.length >= 2 && before.last() == ' ' && before[before.length - 2].let { it.isLetterOrDigit() || it in ")\"»'" }

/**
 * Puts the keys on their places. Letters are all as wide as the widest row lets them be; shift and delete share what is left of theirs; the lowest row and the digits fill the whole width.
 * @param side the edge of the keyboard. @param gap between two keys. @param pitch from one row to the next. @param high of a key.
 */
internal fun places(rows: List<Row>, width: Float, top: Float, side: Float, gap: Float, pitch: Float, high: Float): List<Place> {
    val most = rows.dropLast(1).maxOf { r -> r.keys.count { it is Key.Letter } }.coerceAtLeast(3); val unit = (width - 2 * side - (most - 1) * gap) / most; val out = ArrayList<Place>()
    rows.forEachIndexed { i, r ->
        val gaps = (r.keys.size - 1) * gap; val full = width - 2 * side; val acts = r.keys.count { it is Key.Act }; val letters = r.keys.filterIsInstance<Key.Letter>().sumOf { it.wide.toDouble() }.toFloat() * unit
        val spread = i == rows.lastIndex; val all = r.keys.sumOf { it.wide.toDouble() }.toFloat()
        fun wide(k: Key) = when { spread -> (full - gaps) * k.wide / all; k is Key.Letter -> k.wide * unit; else -> (full - gaps - letters) / acts }
        var x = side + if (!spread && acts == 0) (full - gaps - letters) / 2 else 0f; val y = top + i * pitch
        for (k in r.keys) { val w = wide(k); out += Place(k, androidx.compose.ui.geometry.Rect(x, y, x + w, y + high), i); x += w + gap }
    }
    return out
}
