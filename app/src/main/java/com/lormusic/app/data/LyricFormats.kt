package com.lormusic.app.data

import com.lormusic.app.model.LyricLine
import com.lormusic.app.model.LyricSpan

/**
 * Reads lyrics the way people write them down: LRC with one time or several before a line, with times of words (`<00:12.30>` inside of a line, or
 * one more `[00:12.30]`), with an offset, and the lines of NetEase with the time of every word. What has no times at all is given back as plain lines.
 */
internal object LyricFormats {
    private const val TIME = """(\d{1,3}):(\d{1,2})(?:[.:](\d{1,3}))?"""
    private val stamp = Regex("""\[$TIME]""")
    private val inner = Regex("""[<\[]$TIME[>\]]""")
    private val offset = Regex("""^\[offset:\s*([+-]?\d+)\s*]$""", RegexOption.IGNORE_CASE)
    private val tag = Regex("""^\[(?:ti|ar|al|au|by|re|ve|la|id|hash|total|length|offset|sign|qq|tool|kana|language|lr|encoding|#):.*]$""", RegexOption.IGNORE_CASE)
    private val measured = Regex("""^\[(\d+),(\d+)](.*)$""")
    private val word = Regex("""\((\d+),(\d+),\d+\)([^(]*(?:\((?!\d+,\d+,\d+\))[^(]*)*)""")
    /** Who wrote what: the Chinese sites sing it at the beginning of every song. */
    private val credit = Regex("""^(?:(?:作词|作詞|作曲|编曲|編曲|制作|製作|混音|母带|母帶|监制|監製|录音|錄音|和声|和聲|合声|出品|发行|發行|吉他|贝斯|貝斯|鼓|键盘|鍵盤|弦乐|弦樂|钢琴|鋼琴|词|詞|曲|OP|SP)[\p{IsHan}\s/&]{0,8}|(?:Lyrics|Composed|Produced|Arranged|Written|Music|Mixed|Mastered) by)\s*[:：].*""", RegexOption.IGNORE_CASE)

    private fun ms(minutes: String, seconds: String, part: String) = minutes.toLong() * 60_000 + seconds.toLong() * 1000 + when (part.length) { 1 -> part.toLong() * 100; 2 -> part.toLong() * 10; 3 -> part.toLong(); else -> 0 }
    private fun MatchResult.time() = ms(groupValues[1], groupValues[2], groupValues[3])

    /** A line put together from [pieces], each with its time; without spaces around it. @param ends when the last word is over, if that is known. */
    private fun line(at: Long, pieces: List<Triple<Long, Long?, String>>, ends: Long? = null): LyricLine? {
        val whole = pieces.joinToString("") { it.third }; val before = whole.length - whole.trimStart().length; val text = whole.trim()
        if (text.isEmpty()) return null
        val spans = ArrayList<LyricSpan>(); var place = -before
        for ((i, piece) in pieces.withIndex()) {
            val (time, until, said) = piece
            val from = (place + (said.length - said.trimStart().length)).coerceIn(0, text.length); val to = (place + said.trimEnd().length).coerceIn(0, text.length); place += said.length
            if (to > from) spans += LyricSpan(from, to, time, until ?: pieces.getOrNull(i + 1)?.first ?: ends)
        }
        return LyricLine(at, text, isInstrumental = instrumental(text), timedSpans = spans)
    }

    private fun instrumental(text: String) = text == "♪" || text == "..." || text.equals("[Instrumental]", ignoreCase = true)

    /** A line and the sign of who sings it. */
    private class Sung(val line: LyricLine, val who: String?)

    fun lines(raw: String): List<LyricLine> {
        val synced = ArrayList<Sung>(); val plain = ArrayList<String>(); var earlier = 0L
        for (written in Entities.read(raw.removePrefix("\uFEFF")).lineSequence()) {
            val row = written.trim()
            if (row.isEmpty()) continue
            offset.find(row)?.let { earlier = it.groupValues[1].toLongOrNull() ?: 0; continue }
            val exact = measured.find(row)
            if (exact != null) {
                val words = word.findAll(exact.groupValues[3]).map { Triple(it.groupValues[1].toLong(), it.groupValues[1].toLong() + it.groupValues[2].toLong(), it.groupValues[3]) }.toList()
                if (words.isNotEmpty()) line(exact.groupValues[1].toLong(), words)?.takeUnless { credit.matches(it.content) }?.let { synced += Sung(it, null) }
                continue
            }
            // The choir in a row of its own belongs to the line before it.
            val times = ArrayList<Long>(); var at = 0; val behind = choir.find(row)?.groupValues?.get(1)
            while (behind == null) { val m = stamp.matchAt(row, at) ?: break; times += m.time(); at = m.range.last + 1; while (at < row.length && row[at] == ' ') at++ }
            if (behind != null) inner.find(behind)?.let { times += it.time() }
            if (times.isEmpty()) { if (behind == null && !tag.matches(row) && !row.startsWith("{\"")) plain += voiced(row).second; continue }
            val (who, said) = if (behind != null) "bg" to behind else voiced(row.substring(at)); val marks = inner.findAll(said).toList()
            if (marks.isEmpty()) {
                val text = said.trim()
                if (text.isNotEmpty() && !credit.matches(text)) for (t in times) synced += Sung(LyricLine(t, text, isInstrumental = instrumental(text)), who)
                continue
            }
            // What stands before the first mark is sung from the time of the line on.
            val pieces = ArrayList<Triple<Long, Long?, String>>()
            if (said.substring(0, marks[0].range.first).isNotBlank()) pieces += Triple(times[0], null, said.substring(0, marks[0].range.first))
            for ((i, m) in marks.withIndex()) pieces += Triple(m.time(), null, said.substring(m.range.last + 1, marks.getOrNull(i + 1)?.range?.first ?: said.length))
            val end = if (pieces.last().third.isBlank()) pieces.removeAt(pieces.size - 1).first else null
            if (pieces.isEmpty()) continue
            // One time for a whole line is not the time of its words.
            val whole = line(times[0], pieces, end) ?: continue
            val sung = if (whole.timedSpans.size == 1 && whole.content.contains(' ')) whole.copy(timedSpans = emptyList()) else whole
            // A chorus which comes again has the times of its words only once.
            if (!credit.matches(sung.content)) for (t in times) synced += Sung(if (t == times[0]) sung else moved(sung, t - times[0]), who)
        }
        if (synced.isEmpty()) return plain.map { LyricLine(content = it) }
        // A positive offset means: everything sooner.
        return stage(synced.map { if (earlier == 0L) it else Sung(moved(it.line, -earlier), it.who) }.sortedBy { it.line.timeStampMs })
    }

    private fun moved(l: LyricLine, by: Long) = l.copy(timeStampMs = (l.timeStampMs + by).coerceAtLeast(0), timedSpans = l.timedSpans.map { s -> s.copy(timeMs = (s.timeMs + by).coerceAtLeast(0), endTimeMs = s.endTimeMs?.let { (it + by).coerceAtLeast(0) }) })

    /** The first voice stands on the left, the other one on the right, and the choir under the line it sings with. */
    private fun stage(all: List<Sung>): List<LyricLine> {
        val out = ArrayList<LyricLine>(); var leader: String? = null
        for (sung in all) {
            val last = out.lastOrNull()
            if (sung.who == "bg" && last != null && last.behind == null && sung.line.timeStampMs - last.timeStampMs < 12_000) { out[out.size - 1] = last.copy(behind = sung.line); continue }
            // v1000 is everybody together.
            val one = sung.who?.takeIf { it != "bg" && it != "v1000" }
            if (leader == null) leader = one
            out += if (one != null && one != leader) sung.line.copy(second = true) else sung.line
        }
        return out
    }

    /** Who sings, in front of a line or of its first word: `v1:`, `v2:`, and `bg:` for the choir. */
    private val voice = Regex("""^\s*(?:[<\[]$TIME[>\]]\s*)?[\[(]?(v\d{1,4}|bg)[\])]?\s*:\s*""", RegexOption.IGNORE_CASE)
    private val choir = Regex("""^\[bg:\s*(.*?)]?$""", RegexOption.IGNORE_CASE)

    /** Takes the sign of the voice out of [said]; the time which may stand before it stays. */
    private fun voiced(said: String): Pair<String?, String> {
        val m = voice.find(said) ?: return null to said
        val mark = m.groups[4]!!
        return mark.value.lowercase() to said.substring(0, mark.range.first).trimEnd('[', '(', ' ') + said.substring(m.range.last + 1)
    }

    /** ID3: the text of a whole song, USLT. */
    fun unsynced(data: ByteArray): String? = runCatching {
        val end = zero(data, 4, data[0].toInt()); text(data, end, data.size, data[0].toInt()).trim().ifBlank { null }
    }.getOrNull()

    /** ID3: words or lines with their times, SYLT. Given back as LRC. */
    fun synced(data: ByteArray): String? = runCatching {
        val code = data[0].toInt(); if (data[4].toInt() != 2) return null
        var at = zero(data, 6, code); val out = StringBuilder(); var open = false
        while (at < data.size) {
            val next = zero(data, at, code); if (next + 4 > data.size) break
            val said = text(data, at, next - if (code == 1 || code == 2) 2 else 1, code)
            var time = 0L; for (i in 0 until 4) time = time shl 8 or (data[next + i].toLong() and 0xff)
            at = next + 4
            val mark = "%02d:%02d.%03d".format(java.util.Locale.ROOT, time / 60000, time / 1000 % 60, time % 1000)
            if (!open || said.startsWith("\n") || said.startsWith("\r")) { if (open) out.append('\n'); out.append("[$mark]"); open = true }
            out.append("<$mark>").append(said.trim('\n', '\r'))
            // Where every piece is a line of its own there is no sign for a new one.
            if (said.endsWith("\n")) open = false.also { out.append('\n') }
        }
        val all = out.toString()
        if ('\n' in all) all else all.replace("<", "\n[").replace(">", "]").lines().filter { it.length > 11 }.joinToString("\n")
    }.getOrNull()?.ifBlank { null }

    /** Where the text which begins [at] is over, after its zero. */
    private fun zero(data: ByteArray, at: Int, code: Int): Int {
        var i = at
        if (code == 1 || code == 2) { while (i + 1 < data.size) { if (data[i].toInt() == 0 && data[i + 1].toInt() == 0) return i + 2; i += 2 } } else while (i < data.size) if (data[i++].toInt() == 0) return i
        return data.size
    }

    private fun text(data: ByteArray, from: Int, to: Int, code: Int) = if (to <= from) "" else String(data, from, to - from, when (code) { 0 -> Charsets.ISO_8859_1; 1 -> Charsets.UTF_16; 2 -> Charsets.UTF_16BE; else -> Charsets.UTF_8 }).removePrefix("\uFEFF").trimEnd('\u0000')
}

/** Whether what a site has found is the song which was looked for: many of them give anything rather than nothing. */
internal object SameSong {
    private val aside = Regex("""\s*[(\[（【][^)\]）】]*[)\]）】]|\s+-\s+.*$|\s+(?:feat|ft)\.?\s.*$""", RegexOption.IGNORE_CASE)
    fun plain(s: String) = java.text.Normalizer.normalize(s.lowercase(), java.text.Normalizer.Form.NFKD).filter { it.isLetterOrDigit() }
    private fun core(s: String) = plain(s.replace(aside, "")).ifEmpty { plain(s) }

    fun title(found: String, wanted: String): Boolean { val a = core(found); val b = core(wanted); return a.isNotEmpty() && b.isNotEmpty() && (a == b || minOf(a.length, b.length) >= 4 && (a.startsWith(b) || b.startsWith(a))) }
    fun artist(found: String, wanted: String): Boolean { val a = plain(found); val b = plain(wanted); return a.isNotEmpty() && b.isNotEmpty() && (a.contains(b) || b.contains(a)) }

    private fun scripts(s: String) = s.filter { it.isLetter() }.map { Character.UnicodeScript.of(it.code) }.toSet()

    /** @param seconds how long both are; 0 when that is not known. */
    fun same(title: String, artist: String, seconds: Int, wantedTitle: String, wantedArtist: String, wantedSeconds: Int): Boolean {
        val apart = if (seconds > 0 && wantedSeconds > 0) kotlin.math.abs(seconds - wantedSeconds) else null
        if (!title(title, wantedTitle)) return false
        // A name in other letters, 周杰伦 for Jay Chou, cannot be compared; then the length has to tell. In the same letters it is somebody else.
        return if (wantedArtist.isBlank() || artist(artist, wantedArtist)) apart == null || apart <= 12 else scripts(artist).let { it.isNotEmpty() && it.intersect(scripts(wantedArtist)).isEmpty() } && apart != null && apart <= 2
    }
}
