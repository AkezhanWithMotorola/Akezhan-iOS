package com.lormusic.app.service

import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.round
import kotlin.math.sin

/**
 * mixingbyakezhan: a small network which learned from 25 thousand transitions of real DJ sets. It runs on the phone.
 * How it is trained: tools/automix in the repository.
 */
internal class MixModel(json: JSONObject) {
    private class Layer(val weights: Array<DoubleArray>, val bias: DoubleArray) {
        operator fun invoke(x: DoubleArray) = DoubleArray(bias.size) { i -> var sum = bias[i]; for (j in x.indices) sum += weights[i][j] * x[j]; sum }
    }
    private val layers = json.getJSONArray("layers").let { all -> List(all.length()) { i ->
        val layer = all.getJSONObject(i)
        Layer(layer.getJSONArray("w").let { w -> Array(w.length()) { w.getJSONArray(it).numbers() } }, layer.getJSONArray("b").numbers())
    } }
    private val lengths = json.getJSONArray("lengths").numbers()
    val key = KeyModel(json.getJSONObject("key"))
    val phrases = PhraseModel(json.getJSONObject("phrases"))
    val styles = json.getJSONArray("styles").let { all -> List(all.length()) { MixStyle(all.getJSONObject(it)) } }

    /** @property fits how much the pair looks like neighbours in a DJ set, 0 to 1. @property beats how long a DJ would overlap them. */
    class Opinion(val fits: Double, val lengths: DoubleArray, val beats: Double)

    /** Tempos in beats per minute, lengths in seconds. */
    fun judge(tempo: Double, nextTempo: Double, length: Double, nextLength: Double): Opinion {
        var h = inputs(tempo, nextTempo, length, nextLength)
        for (i in 0..2) h = layers[i](h).also { for (j in it.indices) it[j] = it[j].coerceAtLeast(0.0) }
        val raw = layers[4](h)
        val top = raw.max()
        val parts = raw.map { exp(it - top) }
        val shares = DoubleArray(raw.size) { parts[it] / parts.sum() }
        return Opinion(1 / (1 + exp(-layers[3](h)[0])), shares, exp(shares.indices.sumOf { shares[it] * ln(lengths[it]) }))
    }

    private fun inputs(a: Double, b: Double, length: Double, next: Double): DoubleArray {
        val ratio = log2(b / a)
        val off = ratio - round(ratio)
        return doubleArrayOf((log2(a) - 6.9) * 3, (log2(b) - 6.9) * 3, (abs(off) * 30).coerceIn(0.0, 6.0), (off * 30).coerceIn(-6.0, 6.0),
            abs(round(ratio)), log2(length.coerceIn(30.0, 1200.0) / 240), log2(next.coerceIn(30.0, 1200.0) / 240))
    }

    companion object {
        const val FILE = "automix/mixingbyakezhan.json"
        fun of(context: android.content.Context) = runCatching { MixModel(JSONObject(context.assets.open(FILE).bufferedReader().use { it.readText() })) }
            .onFailure { android.util.Log.w("AutoMix", "No model, tracks only fade", it) }.getOrNull()
        private fun JSONArray.numbers() = DoubleArray(length()) { getDouble(it) }
        fun log2(x: Double) = ln(x) / ln(2.0)
    }
}

/** How a DJ moved the faders during a transition: points of time and position, both 0 to 1. */
internal class MixStyle(private val json: JSONObject) {
    private class Curve(points: JSONArray) {
        private val at = List(points.length()) { points.getJSONArray(it).let { p -> p.getDouble(0) to p.getDouble(1) } }
        operator fun invoke(time: Double): Double {
            val next = at.indexOfFirst { it.first > time }
            if (next < 0) return at.last().second
            if (next == 0) return at.first().second
            val (a, b) = at[next - 1] to at[next]
            return b.second + (a.second - b.second) * (b.first - time) / (b.first - a.first)
        }
    }
    val name: String = json.getString("name")
    private fun curve(name: String) = json.optJSONArray(name)?.let { Curve(it) }
    private val out = curve("out")!!; private val outBass = curve("outBass")!!; private val outSweep = curve("outSweep"); private val echo = curve("echo")
    private val into = curve("in")!!; private val inBass = curve("inBass")!!; private val inSweep = curve("inSweep")

    /** When the next track gets its bass. */
    val swap = (0..100).firstOrNull { inBass(it / 100.0) >= .5 }?.div(100.0) ?: 0.0

    /** The knobs of the ending track and of the next one. */
    fun at(time: Double) = Knobs(out(time), outBass(time), outSweep?.invoke(time) ?: 0.0, echo?.invoke(time) ?: 0.0) to Knobs(into(time), inBass(time), inSweep?.invoke(time) ?: 0.0)
}

/**
 * Where the music of one end of a track lies. Times are in milliseconds of the track.
 * @property strong until when it plays at full strength. @property loud its loudness for every [LOUD] milliseconds from [begins] on.
 * @property voice how likely someone sings in every [VOICE_MS] from [begins] on. @property downs the first beats of the bars, also of music without an even tempo.
 * @property level how loud its loud parts are. @property first when it first plays at full strength.
 */
internal class EdgeSound(val tempo: Tempo?, val from: Long, val until: Long, val phrases: Phrases? = null, val strong: Long = until,
    val loud: FloatArray? = null, val begins: Double = 0.0, val level: Double = 0.0, val first: Long? = null, val key: Key? = null, val sure: Double = 0.0,
    val voice: FloatArray? = null, val downs: DoubleArray? = null) {
    /** How much is sung in the [span] milliseconds after [time], 0 to 1. */
    fun sings(time: Double, span: Double): Double {
        val all = voice ?: return 0.0
        val a = ((time - begins) / VOICE_MS).toInt().coerceAtLeast(0); val b = ((time + span - begins) / VOICE_MS).toInt().coerceAtMost(all.size - 1)
        if (b < a) return 0.0
        var sum = 0.0; for (i in a..b) sum += all[i]
        return sum / (b - a + 1)
    }

    /** How loud the [span] milliseconds after [time] are, 1 for as loud as the loud parts. */
    fun loudAt(time: Double, span: Double): Double {
        val all = loud ?: return 1.0
        val a = ((time - begins) / LOUD).toInt().coerceAtLeast(0); val b = ((time + span - begins) / LOUD).toInt().coerceAtMost(all.size)
        if (b <= a || level <= 0) return 0.0
        var sum = 0.0; for (i in a until b) sum += all[i]
        return (sum / (b - a) / level).coerceAtMost(1.0)
    }
}

/** How much of the end of a track is always left out: a mix which waits for the last bar is no mix. */
internal fun leaves(length: Double) = minOf(16_000.0, length / 12)

/**
 * @property bar the time of a strong beat; the others stand every [period] from it.
 * @property strength how far the beats stand above what is between them. People who play together drift; a machine does not.
 * @property groove how strong the hits are at the sixteen steps of a bar: of the whole, the bass and the treble.
 */
internal class Tempo(val period: Double, val bar: Double, val strength: Double = 9.0, val groove: DoubleArray? = null) { val bpm get() = 60_000 / period }

/** How much louder than twenty milliseconds before it every moment of [x] is. */
internal fun onsetsOf(x: FloatArray, hop: Double): DoubleArray {
    val loud = DoubleArray(x.size) { ln(1 + 300.0 * x[it]) }
    val back = (20 / hop).toInt().coerceAtLeast(1)
    return DoubleArray(x.size) { if (it < back) 0.0 else (loud[it] - loud[it - back]).coerceAtLeast(0.0) }
}

/** Finds the pulse in [bands] (loudness of the whole, the bass and the treble for every [hop] milliseconds), or null when there is no steady one. */
internal fun findTempo(bands: List<FloatArray>, hop: Double, begins: Double, least: Double = 1.7): Tempo? {
    val size = bands[0].size
    if (size * hop < 8000) return null
    fun onsets(x: FloatArray) = onsetsOf(x, hop)
    // Hats are heard in the treble even when a wall of sound hides them in the whole.
    val hits = DoubleArray(size)
    for (band in bands) { val part = onsets(band); val mean = part.average(); if (mean > 1e-3) for (i in 0 until size) hits[i] += part[i] / mean }
    val mean = hits.average()
    if (mean < .5) return null
    val flat = DoubleArray(size) { hits[it] - mean }
    var best = 0.0
    var lag = 0
    for (l in (300 / hop).toInt()..(1000 / hop).toInt()) {
        // Hits a beat, two and four beats apart; people hear a pulse of about two a second.
        var sum = 0.0
        for (k in intArrayOf(1, 2, 4)) { var s = 0.0; for (i in l * k until size) s += flat[i] * flat[i - l * k]; sum += s / (size - l * k) }
        val score = sum * exp(-.5 * (MixModel.log2(l * hop / 500) / .9).pow(2))
        if (score > best) { best = score; lag = l }
    }
    if (lag == 0) return null
    fun strength(period: Double): Double {
        var total = 0.0
        for (k in intArrayOf(1, 2)) {
            var re = 0.0; var im = 0.0
            val turn = 2 * Math.PI * k / period
            for (i in 0 until size) { re += flat[i] * kotlin.math.cos(turn * i); im += flat[i] * kotlin.math.sin(turn * i) }
            total += kotlin.math.sqrt(re * re + im * im)
        }
        return total
    }
    var period = lag.toDouble()
    for (step in doubleArrayOf(.005, .001, .0002)) period = (-6..6).map { period * (1 + it * step) }.maxByOrNull { strength(it) }!!
    fun on(x: DoubleArray, first: Double, every: Double) = strike(x, first, every)
    val offsets = DoubleArray(period.toInt()) { on(hits, it.toDouble(), period) }
    // In noise every offset is about as good as the best one; a real pulse stands far above the others.
    if (offsets.max() < least * offsets.average()) return null
    // Hats often stand between the beats, the kick stands on them.
    val low = onsets(bands[1])
    val kick = low.average().coerceAtLeast(1e-9)
    val offset = offsets.indices.maxByOrNull { offsets[it] + 2 * on(low, it.toDouble(), period) / kick }!!.toDouble()
    val bar = (0..3).maxByOrNull { on(low, offset + it * period, period * 4) }!!
    val first = offset + bar * period
    return Tempo(period * hop, begins + first * hop, offsets.max() / offsets.average(), grooveOf(bands, first, period, hop))
}

/** How strong the hits of [x] are at [first] and every [every] places after it. */
private fun strike(x: DoubleArray, first: Double, every: Double): Double {
    var sum = 0.0; var n = 0; var at = first
    while (at < x.size - 1) { val i = at.toInt(); sum += maxOf(x[i], x[i + 1], if (i > 0) x[i - 1] else 0.0); n++; at += every }
    return if (n == 0) 0.0 else sum / n
}

/** The hits at the sixteen steps of a bar which begins at [first]. */
internal fun grooveOf(bands: List<FloatArray>, first: Double, period: Double, hop: Double): DoubleArray {
    val groove = DoubleArray(48)
    for (band in 0..2) {
        val part = onsetsOf(bands[band], hop)
        val steps = DoubleArray(16) { strike(part, (first + it * period / 4) % (period * 4), period * 4) }
        val middle = steps.average(); val size = kotlin.math.sqrt(steps.sumOf { (it - middle) * (it - middle) }) + 1e-9
        for (i in 0..15) groove[band * 16 + i] = (steps[i] - middle) / size
    }
    return groove
}

/**
 * What will happen at the end of a track.
 * @property start where the transition begins, a place of the ending track, and @property overlap how long it lasts there.
 * @property cue the place of the next track which is heard [enter] milliseconds after the beginning; what is before it stays silent.
 * @property speed of the next track while both sound. @property style how the knobs move, null for a plain fade. @property beat for the echo.
 */
internal data class MixPlan(val start: Long, val cue: Long, val overlap: Long, val speed: Float, val style: MixStyle?, val enter: Long = 0, val beat: Double = 500.0) {
    /** Whether the beats of both tracks fall together. */
    val matched get() = style != null && style.name != "drop"

    /** The knobs of both tracks at [time], 0 to 1. @param match how much louder the next track has to be at first to be as loud as the ending one. */
    private fun knobs(time: Double, match: Double): Pair<Knobs, Knobs> {
        val (a, b) = style?.at(time) ?: (Knobs(cos(time * PI / 2)) to Knobs(sin(time * PI / 2)))
        val into = b.level * (1 + (match - 1) * (1 - time))
        // Two tracks at once are louder than one. With only one bass a little more is safe.
        val room = if (style?.name?.startsWith("break") == true) 1.0 else (a.level + into).coerceAtLeast(1.0).let { if (style != null) it.pow(.8) else it }
        return Knobs(a.level / room, a.bass, a.sweep, a.echo) to Knobs(into / room, b.bass, b.sweep, b.echo)
    }
    fun ending(match: Double) = MixScript(start.toDouble(), overlap.toDouble(), beat * .75, true) { knobs(it, match).first }
    fun next(match: Double) = MixScript(cue - enter * speed.toDouble(), overlap * speed.toDouble(), beat * .75, false) { knobs(it, match).second }
}

/**
 * @param clash whether the keys are known not to sound well together.
 * @param after no transition can begin before this place of the ending track any more.
 */
internal fun planMix(duration: Long, nextDuration: Long, ends: Pair<TrackEdge?, TrackEdge?>?, model: MixModel?, clash: Boolean = false, after: Long = 0): MixPlan {
    val out = ends?.first?.sound
    val next = ends?.second?.sound
    // The silence at the end of a file and at the beginning of the next one is not a part of the music.
    val until = minOf(out?.until ?: duration, duration - 180).coerceAtLeast(duration - 60_000)
    val fade = planOverlap(duration, ends)
    val simple = MixPlan((until - fade).coerceAtLeast(0), next?.from ?: 0, fade, 1f, null)
    if (model == null) return simple
    // The song still plays at full strength when it is left.
    val end = minOf(out?.strong ?: until, until - leaves(duration.toDouble()).toLong()).coerceAtLeast(duration * 6 / 10).toDouble()
    val last = (minOf(until, duration - 400)).toDouble()
    return together(duration, nextDuration, ends, model, clash, after, end)
        // Someone moved the slider near the end: there is room for less, but it is still a mix.
        ?: listOf(16.0, 8.0).firstNotNullOfOrNull { together(duration, nextDuration, ends, model, clash, after, last, it) }
        ?: drop(duration, out, next, model, after, minOf(end, until - minOf(28_000.0, duration / 7.0)), 4)
        ?: drop(duration, out, next, model, after, last, 2)
        ?: simple
}

/** Both tracks play beat to beat for some bars. Null when they do not go together. @param room how many beats there is still time for, when it is late. */
private fun together(duration: Long, nextDuration: Long, ends: Pair<TrackEdge?, TrackEdge?>?, model: MixModel, clash: Boolean, after: Long, end: Double, room: Double? = null): MixPlan? {
    // Melodies which do not go together are not to be heard together.
    if (clash) return null
    val out = ends?.first?.sound ?: return null
    val next = ends.second?.sound ?: return null
    val a = out.tempo ?: return null
    val b = next.tempo ?: return null
    val ratio = MixModel.log2(b.bpm / a.bpm)
    val speed = 2.0.pow(round(ratio) - ratio)
    // Further than that a voice begins to sound wrong.
    if (abs(speed - 1) > .08) return null
    // A loose beat cannot be matched for long: it would fall apart within a few bars.
    if (minOf(a.strength, b.strength) < 2.0) return null
    // Either both are heard right or both are half a beat off; otherwise the drums of one would fall between those of the other.
    val x = out.phrases?.onBeat ?: 1.0; val y = next.phrases?.onBeat ?: 1.0
    if (x * y + (1 - x) * (1 - y) < .6) return null
    val opinion = model.judge(a.bpm, b.bpm, duration / 1000.0, (if (nextDuration > 0) nextDuration else 210_000) / 1000.0)
    val nextBar = b.period * 4
    val first = b.bar
    val ahead = first + kotlin.math.ceil((next.from - first - b.period * .2) / nextBar) * nextBar
    // The next track takes over on one beat, where it plays at full strength: with its drums and its bass at once. A long quiet beginning is left out.
    val opens = (0..16).map { ahead + it * nextBar }.filter { it - ahead < 32_000 && next.loudAt(it, nextBar) > .75 && next.loudAt(it, nextBar * 4) > .75 }
    // Only a track which stays quiet is brought in slowly, without its bass at first.
    val style = model.styles.firstOrNull { it.name == if (opens.isNotEmpty() || room != null) "takeover" else "blend" } ?: model.styles.first()
    // Four bars, eight when they are short. A blend takes whole phrases: 8 or 16 bars, like AutoMix on a phone.
    var beats = room ?: if (style.swap < .1) (if (a.period * 16 < 8000) 32.0 else 16.0) else 2.0.pow(round(MixModel.log2(opinion.beats))).coerceIn(32.0, 64.0)
    while (beats > 16 && beats * a.period > minOf(36_000L, duration / 5)) beats /= 2
    val overlap = beats * a.period
    val bar = a.period * 4
    val half = style.swap * overlap
    val latest = a.bar + kotlin.math.floor((end - overlap - a.bar) / bar + .02) * bar
    // Better a little earlier than in the middle of a phrase. More than a few bars of a song are not to be lost for that.
    val starts = (0..minOf(8, (18_000 / bar).toInt())).map { latest - it * bar }.filter { it >= duration * .5 && it >= after }.associateWith {
        news(out.phrases, it, bar) + (if (half > 0) .5 * news(out.phrases, it + half, bar) else 0.0) +
            // No hole in the middle: every bar of it has to be loud.
            1.5 * (0 until round(overlap / bar).toInt()).minOf { n -> out.loudAt(it + n * bar, bar) } - (latest - it) / bar * .05 -
            // Nobody is to be cut off in the middle of a word.
            .4 * out.sings(it + overlap - 300, 500.0) }
    // The next track gets its bass where a new part of it begins, and where it is as loud as it can be: the ending one gives way to more, not to less.
    val swap = round(half * speed / nextBar) * nextBar
    val cues = opens.ifEmpty { (0..8).map { ahead + it * nextBar }.filter { it == ahead || it - ahead < 24_000 } }.associateWith {
        news(next.phrases, it + swap, nextBar) + (if (swap > 0) .3 * news(next.phrases, it, nextBar) else 0.0) + 2 * next.loudAt(it + swap, nextBar * 4) - (it - ahead) / nextBar * .06 }
    val (start, cue) = starts.keys.flatMap { s -> cues.keys.map { s to it } }
        .maxByOrNull { (s, c) -> starts.getValue(s) + cues.getValue(c) - 5 * duet(out, s, next, c, overlap, speed) } ?: return null
    return MixPlan(round(start).toLong(), round(cue).toLong().coerceAtLeast(0), round(overlap).toLong(), speed.toFloat(), style, beat = a.period)
}

/** How much of the time both sing at once: nothing gives a mix away like two voices. */
private fun duet(out: EdgeSound, start: Double, next: EdgeSound, cue: Double, overlap: Double, speed: Double): Double {
    if (out.voice == null || next.voice == null) return 0.0
    val count = (overlap / VOICE_MS).toInt().coerceAtLeast(1)
    return (0 until count).sumOf { out.sings(start + it * VOICE_MS, 1.0) * next.sings(cue + it * VOICE_MS * speed, 1.0) } / count
}

/** The beats do not go together: the ending track is thinned out and thrown into an echo, and the next one comes in at full strength on its first beat. */
private fun drop(duration: Long, out: EdgeSound?, next: EdgeSound?, model: MixModel, after: Long, end: Double, bars: Int): MixPlan? {
    val style = model.styles.firstOrNull { it.name == "drop" } ?: return null
    val a = out?.tempo
    val beat = a?.period ?: 500.0
    val bar = beat * 4
    val length = bar * bars
    val enter = style.swap * length
    val possible = { it: Double -> it - enter >= after && it - enter >= duration * .4 && it - enter + length <= duration - 180 }
    val at = if (a == null) {
        val latest = minOf(end, duration - 200 - length + enter)
        // Music without an even tempo has first beats, too.
        out?.downs?.filter { it > latest - 12_000 && it <= latest && possible(it) }?.maxByOrNull { out.loudAt(it - 3000, 3000.0) - out.sings(it - 400, 500.0) - (latest - it) / 30_000 }
            ?: maxOf(latest, after + enter).takeIf(possible)
    } else {
        val latest = a.bar + kotlin.math.floor((end - a.bar) / bar + .02) * bar
        (-6..8).map { latest - it * bar }.filter { (it <= latest || latest - enter < after) && possible(it) }
            .maxByOrNull { news(out.phrases, it, bar) + 1.5 * minOf(out.loudAt(it - bar, bar), out.loudAt(it - bar * 2, bar)) - abs(latest - it) / bar * .05 - .4 * out.sings(it - 400, 500.0) }
    } ?: return null
    val b = next?.tempo
    val cue = if (next == null) 0.0 else if (b == null) {
        // No bars to go by: where it becomes loud, or where it is loudest when it never does.
        val places = (0..80).map { next.from + it * 250.0 }
        val opens = places.firstOrNull { next.loudAt(it, 2000.0) > .65 && next.loudAt(it, 6000.0) > .65 } ?: places.maxByOrNull { next.loudAt(it, 6000.0) - (it - next.from) / 60_000 }!!
        next.downs?.filter { abs(it - opens) < 1500 }?.minByOrNull { abs(it - opens) } ?: next.first?.minus(20.0)?.takeIf { abs(it - opens) < 1500 } ?: opens
    } else {
        val nextBar = b.period * 4
        val ahead = b.bar + kotlin.math.ceil((next.from - b.bar - b.period * .2) / nextBar) * nextBar
        (0..8).map { ahead + it * nextBar }.filter { it == ahead || it - ahead < 20_000 }
            .maxByOrNull { 2 * next.loudAt(it, nextBar) + next.loudAt(it, nextBar * 4) + .5 * news(next.phrases, it, nextBar) - (it - ahead) / nextBar * .06 }!!
    }
    return MixPlan(round(at - enter).toLong(), round(cue).toLong().coerceAtLeast(0), round(length).toLong(), 1f, style, round(enter).toLong(), beat)
}

/** How new the music sounds at [time]; 0 when nothing is known. */
private fun news(phrases: Phrases?, time: Double, bar: Double): Double {
    val place = (time - (phrases ?: return 0.0).first) / bar
    // Where the count was turned by some beats, the phrases do not apply.
    if (abs(place - round(place)) > .1) return 0.0
    return phrases.news.getOrElse(round(place).toInt()) { 0.0 }
}

/** By how many milliseconds of its own the next track is behind the beat of the ending one; negative when it is ahead. */
internal fun mixDrift(nextPosition: Long, position: Long, start: Long, mix: MixPlan): Double =
    (position - start - mix.enter) * mix.speed.toDouble() - (nextPosition - mix.cue)

/** The ending song goes away under the first sounds of a break: thinner and thinner, and into an echo. */
private val intoBreak by lazy { MixStyle(JSONObject("""{"name":"break-in","out":[[0,1],[0.45,0.85],[0.8,0.25],[1,0]],"outBass":[[0,1],[0.5,0]],"outSweep":[[0,0],[0.4,0.1],[1,0.75]],"echo":[[0,0],[0.3,0.4],[1,0.9]],"in":[[0,1],[1,1]],"inBass":[[0,1],[1,1]]}""")) }
/** The last hit of a break rings on over the first bars of the song. */
private val outOfBreak by lazy { MixStyle(JSONObject("""{"name":"break-out","out":[[0,1],[1,1]],"outBass":[[0,1],[1,1]],"in":[[0,1],[1,1]],"inBass":[[0,1],[1,1]]}""")) }

/** The transition from or to a piece of radio, which knows itself how it wants to begin and to end. */
internal fun planBreak(duration: Long, here: Break?, there: Break?, ends: Pair<TrackEdge?, TrackEdge?>?, after: Long): MixPlan {
    if (here != null) {
        val start = maxOf(duration - here.tail, after).coerceIn(0, (duration - 500).coerceAtLeast(0))
        return MixPlan(start, if (there != null) 0 else ends?.second?.sound?.from ?: 0, (duration - 150 - start).coerceAtLeast(300), 1f, outOfBreak)
    }
    val lead = there!!.lead.coerceAtLeast(400); val out = ends?.first?.sound
    val until = minOf(out?.until ?: duration, duration - 180).coerceAtLeast(duration - 60_000)
    val end = minOf(out?.strong ?: until, until - leaves(duration.toDouble()).toLong()).coerceAtLeast(duration * 6 / 10).toDouble()
    val tempo = out?.tempo; val bar = tempo?.let { it.period * 4 }
    // It is gone on the first beat of a bar.
    var gone = if (tempo != null && bar != null) tempo.bar + kotlin.math.floor((end - tempo.bar) / bar + .02) * bar else end
    while (gone - lead < after) gone += bar ?: 500.0
    val start = (gone - lead).toLong().coerceAtMost(duration - lead - 350).coerceAtLeast(0)
    return MixPlan(start, 0, minOf(lead + 200, duration - start - 200).coerceAtLeast(300), 1f, intoBreak, beat = tempo?.period ?: 500.0)
}
