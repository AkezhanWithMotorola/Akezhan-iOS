package com.lormusic.app.service

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import java.nio.LongBuffer

/** Sorted lines "word\tvalue" as they lie in the file: looked up without making thousands of objects of them. */
internal class WordList(private val bytes: ByteArray) {
    operator fun get(word: String): String? {
        val key = word.toByteArray()
        var low = 0; var high = bytes.size
        while (low < high) {
            var start = (low + high) / 2
            while (start > low && bytes[start - 1] != LINE) start--
            var tab = start
            while (bytes[tab] != TAB) tab++
            var end = tab
            while (end < bytes.size && bytes[end] != LINE) end++
            val order = compare(key, start, tab)
            when { order == 0 -> return String(bytes, tab + 1, end - tab - 1); order < 0 -> high = start; else -> low = end + 1 }
        }
        return null
    }
    private fun compare(key: ByteArray, from: Int, to: Int): Int {
        for (i in 0 until minOf(key.size, to - from)) { val d = (key[i].toInt() and 255) - (bytes[from + i].toInt() and 255); if (d != 0) return d }
        return key.size - (to - from)
    }
    private companion object { const val LINE = '\n'.code.toByte(); const val TAB = '\t'.code.toByte() }
}

/**
 * How words are said. A small network which was taught on three million Russian words tells where a word is stressed, and how every letter of it sounds; it reads
 * English words, too, as a Russian host would say them. What it says wrong of the known words stands in [list]: "word" to the place of its stress ("3", or "3ё" when that
 * "е" is a "ё"), "=w+ord" or an English word to its sounds.
 */
internal class Speech(network: ByteArray, private val list: WordList) : AutoCloseable {
    private val environment = OrtEnvironment.getEnvironment()
    private val session: OrtSession = OrtSession.SessionOptions().use { it.setIntraOpNumThreads(1); environment.createSession(network, it) }
    private val sounds = session.metadata.customMetadata.getValue("sounds").split('|')

    /** The sounds of [text] in the letters which [RadioVoice] reads. A "+" before a vowel is a stress which is known. */
    fun write(text: String): String {
        val parts = Regex("[а-яёa-z'+-]*[а-яёa-z][а-яёa-z'+-]*|[^а-яёa-z]").findAll(text.lowercase().replace('’', '\'').replace(Regex(" [—–-]+ "), " — ")).map { it.value }.toList()
        // Long words with a "-" are two; and so are English ones.
        val tokens = parts.flatMap { p -> if ('-' in p && (p.length > MAX || p.any { it in 'a'..'z' })) p.split('-').filter(String::isNotEmpty).flatMap { listOf(" ", it) } else listOf(p.trim('-', '\'')) }
        val said = say(tokens.filter { it.isNotEmpty() && it.any(Char::isLetter) }.distinct())
        val out = StringBuilder()
        for ((i, token) in tokens.withIndex()) {
            val known = said[token]
            if (known != null) out.append(if (token == "в") (if (tokens.drop(i + 1).firstOrNull { it.any(Char::isLetter) }?.trimStart('+')?.firstOrNull()?.let { it in "кпстфхцчшщ" } == true) "f" else "v") else known)
            else out.append(when (token) { "«", "“" -> "“"; "»", "”" -> "”"; "\"" -> ""; else -> if (token.length == 1 && token[0] in " .,!?;:…—()") token else " " })
        }
        return out.toString().replace(Regex(" +"), " ").replace(Regex(" (?=[.,!?;:…”)])"), "").trim()
    }

    private fun say(words: List<String>): Map<String, String> {
        val result = HashMap<String, String>()
        val open = LinkedHashMap<String, String>()   // the word -> the same with its stress
        for (word in words) {
            val bare = word.replace("+", "")
            val vowels = bare.count { it in VOWELS }
            when {
                bare.any { it in 'a'..'z' } -> list[bare]?.let { result[word] = it } ?: if (bare.length <= 4 && bare.none { it in "aeiouy" }) result[word] = spelled(bare) else open[word] = bare
                Regex("\\+[$VOWELS]") in word -> open[word] = word
                // "в", "не", "что": short words lean on their neighbours.
                list["=$bare"] != null -> result[word] = list["=$bare"]!!
                vowels == 0 -> result[word] = if (bare.length in 2..5) spelled(bare) else ""
                'ё' in bare -> open[word] = bare.replaceFirst("ё", "+ё")
                vowels == 1 -> open[word] = bare.replace(Regex("[$VOWELS]"), "+$0")
                else -> list[bare]?.let { place -> open[word] = mark(bare, place.trimEnd('ё').toInt(), place.endsWith('ё')) } ?: run { open[word] = "" }
            }
        }
        val unknown = open.filterValues { it.isEmpty() }.keys.toList()
        if (unknown.isNotEmpty()) run(unknown.map { it.replace("+", "") }, "stress") { i, answer ->
            val bare = unknown[i].replace("+", "")
            val best = (0 until minOf(bare.length, MAX) * 2).filter { bare[it / 2] in VOWELS && (it % 2 == 0 || bare[it / 2] in "её") }.maxBy { answer(it / 2, it % 2) }
            open[unknown[i]] = mark(bare, best / 2, best % 2 == 1)
        }
        for ((word, marked) in open.entries.toList()) list["=$marked"]?.let { result[word] = it; open.remove(word) }
        val rest = open.entries.toList()
        if (rest.isNotEmpty()) run(rest.map { it.value }, "sound") { i, answer ->
            result[rest[i].key] = (0 until minOf(rest[i].value.replace("+", "").length, MAX)).joinToString("") { at -> sounds[sounds.indices.maxBy { answer(at, it) }] }
        }
        return result
    }

    private fun mark(word: String, at: Int, yo: Boolean) = word.take(at) + "+" + (if (yo) 'ё' else word[at]) + word.drop(at + 1)
    /** ДДТ, BTS: letter by letter, and the last one is stressed. */
    private fun spelled(word: String): String = word.mapNotNull { NAMES[it] }.let { all -> all.dropLast(1).joinToString("") { it.replace("ˈ", "") } + (all.lastOrNull() ?: "") }

    /** Runs the network over [words], in which "+" marks the stress. [use] gets the number of a word and its answer [name]: how likely every kind is at every letter. */
    private fun run(words: List<String>, name: String, use: (Int, (Int, Int) -> Float) -> Unit) {
        val width = words.maxOf { it.replace("+", "").length }.coerceAtMost(MAX)
        val letters = LongArray(words.size * width); val stress = LongArray(words.size * width)
        for ((i, word) in words.withIndex()) {
            var at = 0
            for (c in word) if (c == '+') { if (at < width) stress[i * width + at] = 1 } else { if (at < width) letters[i * width + at] = LETTERS.indexOf(c) + 1L; at++ }
        }
        val shape = longArrayOf(words.size.toLong(), width.toLong())
        val all = OnnxTensor.createTensor(environment, LongBuffer.wrap(letters), shape).use { a -> OnnxTensor.createTensor(environment, LongBuffer.wrap(stress), shape).use { b ->
            session.run(mapOf("letters" to a, "stress_in" to b), setOf(name)).use { out -> (out[0] as OnnxTensor).floatBuffer.let { f -> FloatArray(f.remaining()).also(f::get) } }
        } }
        val kinds = all.size / letters.size
        for (i in words.indices) use(i) { at, kind -> all[(i * width + at) * kinds + kind] }
    }

    override fun close() = session.close()

    companion object {
        const val FILE = "radio/speech.onnx"
        const val WORDS = "radio/words.txt"
        private const val MAX = 24
        private const val VOWELS = "аеёиоуыэюя"
        private const val LETTERS = "абвгдеёжзийклмнопрстуфхцчшщъыьэюя-abcdefghijklmnopqrstuvwxyz'"
        private val NAMES = ("аˈɑ бbˈɛ вvˈɛ гɡˈɛ дdˈɛ еˈje ёˈjo жʒˈɛ зzˈɛ иˈi йˈi кkˈɑ лˈɛl мˈɛm нˈɛn оˈo пpˈɛ рˈɛr сˈɛs тtˈɛ уˈu фˈɛf хxˈɑ цʦˈɛ чʧˈe шʃˈɑ щɕːˈɑ ыˈy эˈɛ юˈju яˈjɑ " +
            "aˈɛj bbʲˈi csʲˈi ddʲˈi eˈi fˈɛf gʤˈi hˈɛjʧ iˈɑj jʤˈɛj kkˈɛj lˈɛl mˈɛm nˈɛn oˈou ppʲˈi qkʲˈju rˈɑr sˈɛs ttʲˈi uˈju vvʲˈi wdˈɑblju xˈɛks yuˈɑj zzˈɛt").split(' ').associate { it[0] to it.drop(1) }
    }
}
