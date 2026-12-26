package com.lormusic.app.keyboard

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Three words above the keys. They come from a list of common words which is in the app and from the names of the songs on the phone. Nothing that is typed is kept or sent anywhere.
 */
object Suggest {
    /** Names from the library: titles and artists, one word each. */
    @Volatile var library: List<String> = emptyList()
    private val lists = androidx.compose.runtime.mutableStateMapOf<Tongue, List<String>>()

    internal suspend fun load(context: Context, tongue: Tongue) { if (tongue !in lists) lists[tongue] = withContext(Dispatchers.IO) { runCatching { context.assets.open("keyboard/${tongue.code}.txt").bufferedReader().readLines() }.getOrDefault(emptyList()) } }

    internal fun ready(tongue: Tongue) = tongue in lists

    fun learn(names: Sequence<String>) { library = names.flatMap { WORD.findAll(it) }.map { it.value }.filter { it.length > 2 }.groupingBy { it }.eachCount().entries.sortedByDescending { it.value }.take(4000).map { it.key } }
    private val WORD = Regex("[\\p{L}'’]+")

    /** The word which is being written. */
    internal fun part(before: CharSequence): String = before.toString().takeLastWhile { it.isLetter() || it == '\'' || it == '’' }

    internal fun three(tongue: Tongue, before: CharSequence) = three(lists[tongue].orEmpty(), library, before)
    internal fun three(words: List<String>, library: List<String>, before: CharSequence): List<String> {
        val part = part(before); val low = part.lowercase()
        if (low.isEmpty()) return words.asSequence().filter { it.length in 1..6 }.take(3).map { if (capital(before)) it.replaceFirstChar(Char::uppercase) else it }.toList()
        val out = LinkedHashSet<String>()
        words.asSequence().filter { it.length > low.length && it.startsWith(low, true) }.take(2).forEach(out::add)
        library.asSequence().filter { it.length > low.length && it.startsWith(low, true) }.take(1).forEach { n -> if (out.none { it.equals(n, true) }) out += n }
        words.asSequence().filter { it.length > low.length && it.startsWith(low, true) }.take(4).forEach { if (out.size < 3) out += it }
        // Nothing goes on like that, so perhaps a key was missed.
        if (out.size < 3 && low.length > 2 && words.none { it.equals(low, true) }) words.asSequence().filter { near(low, it) }.take(3 - out.size).forEach(out::add)
        val shout = part.length > 1 && part.all { !it.isLetter() || it.isUpperCase() }
        return out.map { if (shout) it.uppercase() else if (part[0].isUpperCase()) it.replaceFirstChar(Char::uppercase) else it }.take(3)
    }

    /** One slip apart: a wrong letter, a missing one, one too many or two changed over. */
    internal fun near(a: String, word: String): Boolean {
        val b = word.lowercase(); if (kotlin.math.abs(a.length - b.length) > 1 || a == b) return false
        var i = 0; while (i < a.length && i < b.length && a[i] == b[i]) i++
        var j = 0; while (j < a.length - i && j < b.length - i && a[a.length - 1 - j] == b[b.length - 1 - j]) j++
        val x = a.length - i - j; val y = b.length - i - j
        return x <= 1 && y <= 1 || x == 2 && y == 2 && a[i] == b[i + 1] && a[i + 1] == b[i]
    }
}
