package com.lormusic.app.service

import android.content.Context
import androidx.media3.common.MediaItem
import com.lormusic.app.LorraineLinks
import com.lormusic.app.bestMatches
import com.lormusic.app.data.SoundCloudRepository
import com.lormusic.app.data.YouTubeMusicRepository
import com.lormusic.app.lorraineChat
import com.lormusic.app.model.Song
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.abs
import kotlin.math.ln
import kotlin.random.Random

/** What happens at the next change of songs. @property say what a host shall say, or null for words of the station. @property next the song which shall follow. @property why what Lorraine thinks about it. */
internal class Act(val kind: Kind, val host: Host? = null, val say: String? = null, val next: String? = null, val why: String? = null) {
    enum class Kind {
        /** A host says the name of the next song. */ NAME,
        /** The same, with something about the song and the listener. */ STORY,
        /** The name of the station is sung before that. */ LOGO,
        /** Samplers: short pieces of the songs to come, each with its name. */ TEASERS,
        /** Nobody speaks. */ QUIET
    }
}

/** What is known when Lorraine decides. @property since how many songs were played since the last samplers, and @property count since the radio was turned on. */
internal class OnTheAir(val now: OnAir, val coming: List<Pair<String, OnAir>>, val hour: Int, val minute: Int, val since: Int, val count: Int, val said: List<String>, val waiting: Boolean)

/**
 * Lorraine, who runs the station: she puts the songs into an order, decides what happens between them, writes what the hosts say, and finds what was asked for at the request desk.
 * [Gemma] on the phone decides when the listener has it. Else, with a connection (the key which the listener gave her, on her page), the language model there; without one, or when it does not answer in time, she follows rules on the phone.
 */
internal class RadioDirector(private val context: Context, private val random: Random = Random(System.currentTimeMillis())) {
    private val gemma get() = Gemma.ready(context)
    private val link get() = if (gemma) null else LorraineLinks.of(context).current
    /** Whether the model decides, or the phone. */
    val connected get() = gemma || link != null
    private var failed = 0L

    private suspend fun ask(system: String, question: String, wait: Long): JSONObject? {
        val link = link ?: return null
        // Whoever has just refused is not asked again at once.
        if (System.currentTimeMillis() - failed < 60_000) return null
        val messages = JSONArray().put(JSONObject().put("role", "system").put("content", system)).put(JSONObject().put("role", "user").put("content", question))
        return try {
            withTimeoutOrNull(wait) { objectIn(lorraineChat(link, messages, tokens = if (link.key == null) 1400 else 2500)) }
        } catch (e: CancellationException) { throw e } catch (e: Exception) { failed = System.currentTimeMillis(); android.util.Log.w("Radio", "Lorraine does not answer", e); null }
    }

    private val who = "Ты Лоррейн, ИИ-режиссёр эфира «$RADIO_NAME» в музыкальном плеере. Слушатель один, на «ты», его пол неизвестен: не пиши «ты слушал» или «слушала». Ведущие: Алия (она) и Тимур (он). " +
        "Говорят по-русски, живо и коротко, как на хорошем музыкальном радио. Не выдумывай фактов о песнях, артистах, погоде и новостях: говори только о том, что есть в данных. Реплики безопасны для подростков. "

    /**
     * What the hosts say, a line for each of [scenes]: every word of it is written for the moment, by the model when there is a connection, else by [RadioAuthor] on the phone. Null where neither could do it.
     * @param songs what the scenes are about, for the model.
     */
    suspend fun write(scenes: List<Scene>, songs: List<OnAir> = emptyList(), wait: Long = 14_000): List<String?> {
        if (gemma && songs.size == scenes.size && scenes.any(GemmaWords::writes)) {
            val end = System.currentTimeMillis() + wait
            val lines = scenes.mapIndexed { i, s ->
                val left = end - System.currentTimeMillis()
                if (!GemmaWords.writes(s) || left < 1500) null else Gemma.ask(context, GemmaWords.HOST, GemmaWords.task(s, songs[i]), GemmaWords.examples, wait = left)?.let { GemmaWords.lines(s, songs[i], it, random).randomOrNull(random) }
            }
            if (lines.any { it != null }) {
                RadioStation.writer = Writer.GEMMA
                val rest = scenes.indices.filter { lines[it] == null }; if (rest.isEmpty()) return lines
                val more = RadioAuthor.write(context, rest.map { scenes[it] }, random, RadioWords::fits)
                return lines.mapIndexed { i, l -> l ?: more[rest.indexOf(i)] }
            }
        }
        val told = if (link == null) null else ask(who + "Напиши реплики ведущих, по одной на каждую строку задания. Вместо имён ставь метки: {b} это название песни, {a} артист, {o} это «от» и артист в нужном падеже, {n} сколько раз играла («двенадцать раз»). Метки не склоняй и вставляй не больше одного раза, {a} и {o} вместе не бывают. " +
            "Виды: next: свежая мысль и объявление песни, 6-20 слов, с {b} и {o} или {a}. request: слушатель просил эту песню, с {b} и {o}. duo: двое говорят, реплики через знак |, первый начинает, второй объявляет {b}, {o}. link: 1-6 слов перед отрывком песни, с двоеточием в конце, без меток. last: то же перед последним отрывком. " +
            "hello: начало эфира, 2-3 короткие части через |: приветствие с «Радио Акежана», про пробники, и «Первым в списке:» по-своему. again: то же посреди эфира. Ни одна реплика не повторяет другую. Числа словами. Ответь одним JSON-объектом: {\"lines\":[\"…\"]}.",
            scenes.mapIndexed { i, s -> "${i + 1}. ${s.kind.mark}, говорит ${s.host.title}, ${s.marks[2]}, темп ${s.marks[3]}" + (songs.getOrNull(i)?.let { ": ${RadioWords.clean(it.artist)} — ${RadioWords.clean(it.title)}, играла ${it.plays} раз" } ?: "") }.joinToString("\n"), wait)?.optJSONArray("lines")
        val lines = scenes.mapIndexed { i, s -> told?.optString(i)?.trim()?.takeIf { RadioWords.fits(s, it) } }.toMutableList()
        val left = scenes.indices.filter { lines[it] == null }; val cloud = left.size < scenes.size
        if (left.isNotEmpty()) RadioAuthor.write(context, left.map { scenes[it] }, random, RadioWords::fits).forEachIndexed { i, text -> lines[left[i]] = text }
        if (lines.any { it != null }) RadioStation.writer = if (cloud) Writer.LINK else Writer.AUTHOR
        return lines
    }

    /** What to do at the next change. */
    suspend fun act(air: OnTheAir): Act {
        val rules = rules(air)
        // A request comes first, whatever she thinks.
        if (air.waiting || air.coming.isEmpty() || air.count == 1 && rules.kind == Act.Kind.TEASERS) return rules
        fun row(s: OnAir) = "${RadioWords.clean(s.artist)} — ${RadioWords.clean(s.title)}" + (s.bpm?.let { ", ${it.toInt()} BPM" } ?: "") + ", играла ${s.plays} раз"
        val said = ask(who + "Реши, что будет на стыке со следующей песней. Ответь ровно одним JSON-объектом: {\"act\":\"name|story|logo|teasers|quiet\",\"host\":\"Алия|Тимур\",\"next\":номер песни из списка,\"say\":\"реплика\",\"why\":\"почему, до 8 слов\"}. " +
            "name: ведущий называет следующую песню. story: то же и одна мысль о песне и слушателе (сколько раз играла, темп, время суток). logo: перед репликой поют имя станции. teasers: пробники, отрывки до десяти следующих песен с названиями, не чаще раза в 5 песен. quiet: молчание, редко. " +
            "Обычно next это 1: первые песни подобраны по темпу и тональности. В say обязательно название и артист выбранной песни так, как они написаны, до 160 знаков, числа словами, без эмодзи.",
            "Время ${air.hour}:${"%02d".format(air.minute)}. Песен с начала эфира: ${air.count}, с последних пробников: ${air.since}.\nСейчас: ${row(air.now)}\nДальше:\n" +
                air.coming.take(8).mapIndexed { i, (_, s) -> "${i + 1}. ${row(s)}" }.joinToString("\n") + (if (air.said.isEmpty()) "" else "\nУже говорили (не повторяй): " + air.said.takeLast(5).joinToString(" | ")), 25_000) ?: return rules
        val kind = Act.Kind.entries.firstOrNull { it.name.equals(said.optString("act"), true) } ?: return rules
        val next = air.coming.take(8).getOrNull(said.optInt("next", 1) - 1)
        val song = (next ?: air.coming.first()).second; val text = said.optString("say").trim()
        // She may forget which song she speaks of: then the words of the station are taken.
        val right = plain(RadioWords.clean(song.title)).let { it.isNotEmpty() && it in plain(text) }
        return Act(if (kind == Act.Kind.TEASERS && air.since < 3) Act.Kind.NAME else kind, when (said.optString("host")) { "Алия" -> Host.ALIYA; "Тимур" -> Host.TIMUR; else -> null }, text.takeIf { right }, next?.first, said.optString("why").trim().take(80).ifEmpty { null })
    }

    /** The same without anybody to ask. */
    fun rules(air: OnTheAir): Act {
        if (air.waiting) return Act(Act.Kind.NAME)
        val next = air.coming.firstOrNull()?.second
        return when {
            air.coming.size >= 4 && air.since >= 5 -> Act(Act.Kind.TEASERS)
            next != null && next.plays >= 5 && random.nextInt(3) > 0 -> Act(Act.Kind.STORY)
            next != null && next.plays == 0 && random.nextInt(4) == 0 -> Act(Act.Kind.STORY)
            air.count % 3 == 1 -> Act(Act.Kind.LOGO)
            else -> Act(Act.Kind.NAME)
        }
    }

    /**
     * What the station plays, in which order: what the listener plays most often and what is a favourite comes more often and sooner, something new in between, nothing which has just been played.
     * @param lately what was played lately.
     */
    fun order(songs: List<Song>, plays: Map<String, Int>, loved: (String) -> Boolean, lately: Set<String>): List<Song> {
        // The numbers of a chance which prefers, but does not decide (Gumbel).
        fun luck() = -ln(-ln(random.nextDouble(1e-9, 1.0 - 1e-9)))
        return songs.distinctBy { it.id }.map { song ->
            val count = plays[song.id] ?: 0
            song to 1.1 * ln(1.0 + count) + (if (loved(song.id)) 1.2 else 0.0) + (if (count == 0) .5 else 0.0) - (if (song.id in lately) 5.0 else 0.0) + luck()
        }.sortedByDescending { it.second }.map { it.first }.let(::apart)
    }

    /** Not two songs of the same artist one after the other, where there is a choice. */
    private fun apart(songs: List<Song>): List<Song> {
        val left = songs.toMutableList(); val result = ArrayList<Song>(songs.size)
        while (left.isNotEmpty()) { val at = left.take(6).indexOfFirst { s -> result.lastOrNull()?.artist != s.artist }.coerceAtLeast(0); result += left.removeAt(at) }
        return result
    }

    /** The playlist of the model out of [songs], or null: then the order stays as it is. */
    suspend fun playlist(songs: List<Song>, plays: Map<String, Int>, loved: (String) -> Boolean, hour: Int): Pair<List<Song>, String?>? {
        val some = songs.take(70)
        if (some.size < 6) return null
        if (gemma) {
            val few = some.take(40); val day = when (hour) { in 5..10 -> "Утро"; in 11..16 -> "День"; in 17..22 -> "Вечер"; else -> "Ночь" }
            val said = Gemma.ask(context, GemmaWords.PLAN, "$day, $hour часов. Выбери ${minOf(20, few.size)} песен.\n" + few.mapIndexed { i, s -> "${i + 1}. ${RadioWords.clean(s.artist).take(40)} — ${RadioWords.clean(s.title).take(50)}" }.joinToString("\n"), heat = .4, tokens = 130, wait = 60_000) ?: return null
            val (order, idea) = GemmaWords.plan(said, few.size)
            return if (order.size < 5) null else order.map { few[it - 1] } to idea
        }
        val said = ask(who + "Составь плейлист эфира из списка: 20-30 песен, чтобы они шли одна за другой по настроению и подходили ко времени суток, любимое вперемешку с редким, один артист не подряд. Ответь одним JSON-объектом: {\"order\":[номера],\"why\":\"идея плейлиста, до 10 слов\"}.",
            "Час: $hour.\n" + some.mapIndexed { i, s -> "${i + 1}. ${RadioWords.clean(s.artist)} — ${RadioWords.clean(s.title)} (${plays[s.id] ?: 0}${if (loved(s.id)) ", любимая" else ""})" }.joinToString("\n"), 30_000) ?: return null
        val order = said.optJSONArray("order") ?: return null
        val chosen = (0 until order.length()).mapNotNull { some.getOrNull(order.optInt(it) - 1) }.distinctBy { it.id }
        return if (chosen.size < 5) null else chosen to said.optString("why").trim().take(90).ifEmpty { null }
    }

    /** The song which somebody asks for in their own words, or null. @param tone what is known of a song on the phone. */
    suspend fun find(text: String, library: List<Song>, tone: suspend (MediaItem) -> TrackTone?): Song? = withContext(Dispatchers.IO) {
        fun own(query: String) = bestMatches(query, library, { it.title }, { it.artist }).firstOrNull()
        val bare = wish(text)
        own(bare)?.let { return@withContext it }
        val said = ask(who + "Слушатель пишет в стол заказов. Пойми, какую песню он хочет; если назвал настроение или жанр, выбери одну известную подходящую песню. Ответь одним JSON-объектом: {\"title\":\"название\",\"artist\":\"артист\"}, названия в оригинальном написании.", text.take(300), 20_000)
        // Gemma knows few songs well, so it chooses among those which are there; how they feel, the ears know better.
        if (gemma && moodOf(text) == null && library.isNotEmpty()) {
            val few = library.shuffled(random).take(60)
            val at = Gemma.ask(context, GemmaWords.DESK, "Список:\n" + few.mapIndexed { i, s -> "${i + 1}. ${RadioWords.clean(s.artist).take(40)} — ${RadioWords.clean(s.title).take(50)}" }.joinToString("\n") + "\n\nСлушатель: ${text.take(200)}", heat = .1, tokens = 6, wait = 25_000)?.let(GemmaWords::number) ?: 0
            few.getOrNull(at - 1)?.let { return@withContext it }
        }
        val title = said?.optString("title").orEmpty().trim(); val artist = said?.optString("artist").orEmpty().trim()
        if (title.isNotEmpty()) (own("$artist $title") ?: own(title)?.takeIf { artist.isEmpty() || like(it.artist, artist) })?.let { return@withContext it }
        // A mood, and nobody there who could name a song for it: the ears of AutoMix know how the songs on the phone feel.
        if (title.isEmpty()) moodOf(text)?.let { wanted ->
            library.mapNotNull { song -> tone(song.toMediaItem())?.mood?.takeIf { it.size >= 3 }?.let { m -> song to (0..2).sumOf { wanted[it]?.let { w -> abs(m[it] - w).toDouble() } ?: 0.0 } } }.sortedBy { it.second }.take(8).randomOrNull(random)?.let { return@withContext it.first }
        }
        val query = if (title.isNotEmpty()) "$artist $title".trim() else bare
        fun fits(s: Song) = s.durationMs in 60_000L..720_000L
        val found = runCatching { YouTubeMusicRepository.searchYtMusic(query, 8) }.getOrDefault(emptyList()).firstOrNull(::fits) ?: runCatching { SoundCloudRepository.searchSoundCloud(query, 8) }.getOrDefault(emptyList()).firstOrNull(::fits)
        // What is on the phone sounds at once and costs nothing.
        found?.let { f -> library.firstOrNull { plain(RadioWords.clean(it.title)) == plain(RadioWords.clean(f.title)) && like(it.artist, f.artist) } } ?: found
    }

    companion object {
        private fun plain(text: String) = text.lowercase().replace('ё', 'е').replace(Regex("[^\\p{L}\\p{N}]+"), " ").trim()
        private fun like(a: String, b: String): Boolean { val x = plain(a); val y = plain(b); return x.isNotEmpty() && y.isNotEmpty() && (x in y || y in x) }

        /** The object in an answer: small models like to talk around it. */
        fun objectIn(answer: String): JSONObject? {
            val from = answer.indexOf('{'); val to = answer.lastIndexOf('}')
            return if (from < 0 || to <= from) null else runCatching { JSONObject(answer.substring(from, to + 1)) }.getOrNull()
        }

        private val POLITE = Regex("^(?:лоррейн|алия|тимур|привет|здравствуй(?:те)?|пожалуйста|а|ну|я|хочу(?: услышать| послушать)?|хочется|можно|поставь(?:те)?|включи(?:те)?|сыграй(?:те)?|закажу|заказываю|закажи(?:те)?|запусти(?:те)?|мне|нам|эту|песн[юяи]|трек|play|please)[\\s,.!]+", RegexOption.IGNORE_CASE)
        /** What is asked for, without the words around it: "Привет, поставь пожалуйста песню Кукла колдуна" is "Кукла колдуна". */
        fun wish(text: String): String {
            var rest = text.trim().trim('.', '!', '?', ' ', '"', '«', '»')
            while (true) { val less = rest.replace(POLITE, "").trim(); if (less == rest || less.length < 2) break; rest = less }
            return rest.replace(Regex("[\\s,]+пожалуйста[.!]*$", RegexOption.IGNORE_CASE), "").trim().trim('"', '«', '»')
        }

        /** Energy, happiness and how well one can dance to it, as the ears tell them; null where it does not matter. */
        fun moodOf(text: String): List<Float?>? {
            val t = text.lowercase()
            fun any(vararg parts: String) = parts.any { it in t }
            return when {
                any("груст", "печал", "тоскл", "sad") -> listOf(.25f, .1f, null)
                any("спокой", "расслаб", "медлен", "уснуть", "для сна", "чилл", "chill", "calm") -> listOf(.1f, .5f, .3f)
                any("весёл", "весел", "радост", "настроени", "позитив", "happy") -> listOf(.7f, .95f, null)
                any("танц", "вечерин", "клуб", "dance", "party") -> listOf(.8f, .7f, 1f)
                any("энерг", "бодр", "качает", "трениров", "зал", "быстр", "энергич", "drive", "workout") -> listOf(1f, null, .7f)
                else -> null
            }
        }
    }
}
