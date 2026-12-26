package com.lormusic.app.service

/** Who has written what the hosts say. */
internal enum class Writer { /** The small network which comes with the app. */ AUTHOR, /** Gemma, on the phone. */ GEMMA, /** The model behind the key of the listener. */ LINK }

/**
 * How Gemma is asked, and what is taken of its answers. It is a small model: long tasks and forms to be filled in are too much for it, so it is given one short task at a time, with examples, and never has to say a name which it could get wrong.
 */
internal object GemmaWords {
    const val HOST = "Ты ведущий музыкального «Радио Акежана». Перед песней ты говоришь одну живую, образную фразу слушателю на «ты»: о времени суток, о настроении песни, о темпе. Грамотный русский язык, от 5 до 12 слов. " +
        "Не называй песню и артиста, не выдумывай о них фактов, без смайликов и кавычек. Каждый раз по-новому. Дай три разных варианта, каждый с новой строки."
    val examples = listOf(
        "Утро. Дальше быстрая песня: Queen — Don't Stop Me Now, играла часто." to "Кофе остынет, а эта песня никогда.\nПросыпаться легче, когда есть подо что бежать.\nСоседи уже знают её наизусть, и ты тоже.",
        "Ночь. Дальше медленная песня: Сплин — Романс, звучит впервые." to "Город выключил свет, оставим только звук.\nНовое знакомство лучше заводить в тишине.\nГде-то там не спит ещё кто-то с такими же наушниками.")
    /** Whether Gemma writes for this kind: what is said before a sampler is too short for it to matter. */
    fun writes(scene: Scene) = scene.kind == Scene.Kind.NEXT || scene.kind == Scene.Kind.REQUEST || scene.kind == Scene.Kind.DUO

    fun task(scene: Scene, song: OnAir): String {
        val day = when (scene.hour) { in 5..10 -> "Утро"; in 11..16 -> "День"; in 17..22 -> "Вечер"; else -> "Ночь" }
        val pace = when (scene.tempo) { Scene.Tempo.FASTER -> "быстрая "; Scene.Tempo.SLOWER -> "медленная "; else -> "" }
        return "$day. Дальше ${pace}песня: ${RadioWords.clean(song.artist)} — ${RadioWords.clean(song.title)}" + (if (scene.plays >= 5) ", играла часто" else if (scene.plays == 0) ", звучит впервые" else "") + "." + (if (scene.kind == Scene.Kind.REQUEST) " Её заказал слушатель." else "")
    }

    private val names = listOf("Дальше {b}, {o}.", "Слушаем: {b}, {o}.", "В эфире {b}, {o}.", "Встречай: {b}, {o}.", "Теперь {b}, {o}.")
    private val asked = listOf("По твоей заявке {b}, {o}.", "Ты просишь, мы играем: {b}, {o}.", "Твоя заявка в эфире: {b}, {o}.")
    private val replies = listOf("Тогда включаем: {b}, {o}.", "Вот и проверим. {b}, {o}.", "И для этого есть {b}, {o}.", "Согласен с каждым словом. {b}, {o}.")
    /** Words in which a small model gives itself away: "ты погружаясь", "ты погружаемся". */
    private val WRONG = Regex("(^|[^а-яё])ты [а-яё]+(ясь|вшись|емся|имся|ем|им)(?=$|[^а-яё])|вариант|слушател|(^|[^а-яё])песня называется", RegexOption.IGNORE_CASE)

    /** The thoughts in an answer which can be said, in the form of [RadioAuthor]: with the name of the song after them. */
    fun lines(scene: Scene, song: OnAir, answer: String, random: kotlin.random.Random): List<String> {
        val title = RadioWords.clean(song.title).lowercase(); val artist = RadioWords.clean(song.artist).lowercase()
        return answer.lines().map { it.trim().replace(Regex("^(?:\\d+[.)]|[-–—•*])\\s*"), "").trim('"', '«', '»', '*', ' ') }.filter { t ->
            val words = t.split(' ').size
            words in 3..15 && t.last() in ".!?" && !WRONG.containsMatchIn(t) && t.lowercase().let { (title.length < 3 || title !in it) && (artist.length < 3 || artist !in it) }
        }.map { t ->
            when (scene.kind) { Scene.Kind.DUO -> "$t|" + replies.filter { "Согласен" !in it || scene.host == Host.ALIYA }.random(random); Scene.Kind.REQUEST -> "$t " + asked.random(random); else -> "$t " + names.random(random) }
        }.filter { RadioWords.fits(scene, it) }
    }

    const val DESK = "Ты музыкальный редактор радио. Слушатель просит песню или настроение. Выбери из списка одну самую подходящую и ответь только её номером. Если слушатель назвал песню или артиста, которых в списке нет, ответь 0."
    const val PLAN = "Ты музыкальный редактор радио. Составь порядок эфира из списка: песни идут одна за другой по настроению и подходят ко времени суток, один артист не подряд. " +
        "Первая строка: номера всех выбранных песен через запятую, каждый номер один раз. Вторая строка: идея эфира, до восьми слов."
    /** The numbers of a plan, each once and only those which there are, and the idea behind it. */
    fun plan(answer: String, count: Int): Pair<List<Int>, String?> {
        val rows = answer.lines().map { it.trim() }.filter { it.isNotEmpty() }
        val numbers = rows.firstOrNull { r -> r.count { it.isDigit() } > r.count { it.isLetter() } }.orEmpty()
        val idea = rows.lastOrNull { r -> r.count { it.isLetter() } > 8 && r.count { it.isDigit() } < 3 }?.replace(Regex("^(?:идея(?: эфира)?|вторая строка)\\s*:\\s*", RegexOption.IGNORE_CASE), "")?.trim('"', '«', '»', '.', '*', ' ')
        return Regex("\\d+").findAll(numbers).mapNotNull { it.value.toIntOrNull() }.filter { it in 1..count }.distinct().toList() to idea?.takeIf { it.length in 8..90 }?.replaceFirstChar { it.lowercase() }
    }
    fun number(answer: String) = Regex("\\d+").find(answer)?.value?.toIntOrNull() ?: 0
}
