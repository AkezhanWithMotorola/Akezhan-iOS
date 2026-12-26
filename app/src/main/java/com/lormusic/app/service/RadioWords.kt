package com.lormusic.app.service

import kotlin.random.Random

/** Who speaks on the radio. @property voice their number in the network. @property air how many dB of clearness the voice needs. */
internal enum class Host(val title: String, val voice: Long, val air: Double) { ALIYA("Алия", 0, 7.0), TIMUR("Тимур", 1, 3.0) }

/** What a host says. @property shown as it is read on the screen. @property spoken the same for [Speech], "+" stands before a stressed vowel. */
internal class Line(val host: Host, val shown: String, val spoken: String)

/** What the hosts know of the songs they talk about. @property plays how often the listener has played it. */
internal class OnAir(val title: String, val artist: String, val bpm: Double? = null, val plays: Int = 0)

/** The words of Радио Акежана. The hosts speak Russian. */
internal object RadioWords {
    private val greetings = listOf(
        "{day}! В эф+ире Р+адио Акеж+ана, с тоб+ой {host}. Н+икаких пом+ех, т+олько тво+я м+узыка.",
        "{day}! Это Р+адио Акеж+ана, у микроф+она {host}. Устр+аивайся поуд+обнее, мы начин+аем.",
        "Прив+ет! {host} на св+язи, и это Р+адио Акеж+ана. {clock}. Поех+али!",
        "{day}! Меня зов+ут {host}, а это тво+ё с+обственное р+адио. Начин+аем с тр+ека «{b}».",
    )
    private val both = listOf(
        "Звуч+ал трек «{a}», {x}. А теп+ерь {y} и п+есня «{b}».",
        "Это б+ыло «{a}». Д+альше на Р+адио Акеж+ана: {y}, «{b}».",
        "{x} уступ+ает м+есто. Встреч+ай: {y}, трек «{b}».",
        "«{a}» позад+и, а вперед+и «{b}». Исполн+яет {y}.",
        "Так звуч+ит {x}. А сейч+ас сд+елаем погр+омче: {y}, «{b}».",
        "Мы сл+ушали «{a}». Без п+аузы перех+одим к тр+еку «{b}».",
    )
    private val next = listOf(
        "Р+адио Акеж+ана. Сейч+ас в эф+ире {y}, «{b}».",
        "{clock}. С тоб+ой {host}, а в эф+ире {y}.",
        "Не переключ+айся: пр+ямо сейч+ас {y} и трек «{b}».",
        "С тоб+ой по-пр+ежнему {host}. Сл+ушаем «{b}», {y}.",
        "На час+ах {time}. Сам+ое вр+емя для п+есни «{b}».",
    )
    /** The name of the next song, short and clear: this is said at every change. {от} is "от" with the artist. */
    private val names = listOf(
        "Следующая п+есня: {b}, {от}.",
        "Следующий трек: {b}, {от}.",
        "А д+альше {b}, {от}.",
        "Теп+ерь {b}, {от}.",
        "Сл+ушаем д+альше: {b}, {от}.",
        "На очереди {b}, {от}.",
    )
    /** For songs which the listener plays again and again. */
    private val loved = listOf(
        "Эта п+есня звуч+ала у тебя чаще друг+их: уже {plays}. {b}, {от}.",
        "Твой л+ичный хит. {plays} на твоём сч+ету! {b}, {от}.",
        "Я зн+аю, что ты л+юбишь. {b}, {от}. Это уже {plays}.",
    )
    private val fresh = listOf("А эта п+есня у нас впервые. {b}, {от}.", "Новинка в твоём эф+ире: {b}, {от}.")
    private val asked = listOf(
        "Ты просишь, мы игр+аем: {b}, {от}. Заявка принята!",
        "По твоей заявке: {b}, {от}. Прямо сейч+ас!",
        "Твоя заявка в эф+ире. {b}, {от}.",
    )
    private val coming = listOf(
        "Скоро на Р+адио Акеж+ана: {all} и не т+олько.",
        "Не переключ+айся! Впереди {all}, и это ещё не всё.",
        "Вот что прозвучит д+альше: {all}.",
    )
    /** Before a sampler. What stands before the "|" and what stands after it are spoken one by one, so that both begin on the beat. */
    private val samplers = listOf(
        "Дальше:|{b}, {от}.",
        "Следующий трек, который теб+я пор+адует, это:|{b}, {от}.",
        "По сп+иску следующим тр+еком б+удет:|{b}, {от}.",
        "А потом зазвучит:|{b}, {от}.",
        "И ещё один пробник:|{b}, {от}.",
        "Следом на Р+адио Акеж+ана:|{b}, {от}.",
        "Прибавь громкость! Дальше:|{b}, {от}.",
        "В списке есть и это:|{b}, {от}.",
    )
    private val welcome = listOf("Добр+о пож+аловать в Р+адио Акеж+ана!|Начнём с пр+обников.|П+ервым в списке:|{b}, {от}.")
    private val again = listOf("Это Р+адио Акеж+ана.|Время пр+обников!|П+ервым в списке:|{b}, {от}.", "Р+адио Акеж+ана, время пр+обников.|Слушай, что будет дальше:|{b}, {от}.")
    private const val LAST = "И под конец:|{b}, {от}."
    private val tempo = listOf(
        "Держ+им темп: {bpm} в мин+уту. {y}, «{b}».",
        "Б+ит не остан+авливается. {bpm} в мин+уту, и это {y}.",
        "Диджей автом+икс уж+е свёл всё за мен+я. {bpm} в мин+уту, трек «{b}».",
    )
    private val faster = listOf(
        "Приб+авим ск+орости! Б+ыло помедл+еннее, а теп+ерь {bpm} в мин+уту. {y}, «{b}».",
        "Ускор+яемся: {bpm} в мин+уту. Держ+ись, это {y}.",
    )

    /** What a host says when the radio goes on. */
    fun greeting(host: Host, song: OnAir, hour: Int, minute: Int, random: Random) = line(greetings.random(random), host, null, song, hour, minute)

    /** What a host says between two songs. @param last the pattern which was used before, it is not taken again. */
    fun between(host: Host, ended: OnAir, begins: OnAir, hour: Int, minute: Int, random: Random, last: String? = null): Pair<String, Line> {
        val ways = both + next + (if (begins.bpm == null) emptyList() else if (ended.bpm != null && begins.bpm > ended.bpm * 1.03 && begins.bpm < ended.bpm * 1.5) tempo + faster else tempo)
        // A name which cannot be read is not read.
        val way = ways.filter { it != last && ("{a}" !in it || speakable(ended.title)) && ("{x}" !in it || speakable(ended.artist)) && ("{b}" !in it || speakable(begins.title)) && ("{y}" !in it || speakable(begins.artist)) }
            .ifEmpty { listOf("{clock}. С тоб+ой {host} и Р+адио Акеж+ана.") }.random(random)
        return way to line(way, host, ended, begins, hour, minute)
    }

    /** The name of the next song, which is said at every change. */
    fun name(host: Host, begins: OnAir, random: Random, last: String? = null): Pair<String, Line>? {
        if (!speakable(begins.title)) return null
        val ways = if (speakable(begins.artist)) names else listOf("Следующая п+есня: {b}.", "Следующий трек: {b}.", "А д+альше {b}.")
        val way = ways.filter { it != last }.random(random)
        return way to line(way, host, null, begins, 0, 0)
    }

    /** For a song which was played very often, or never. Null when there is nothing to say about that. */
    fun story(host: Host, begins: OnAir, random: Random): Line? =
        if (!speakable(begins.title) || !speakable(begins.artist)) null else if (begins.plays >= 5) line(loved.random(random), host, null, begins, 0, 0) else if (begins.plays == 0) line(fresh.random(random), host, null, begins, 0, 0) else null

    /** At the request desk. */
    fun order(host: Host, song: OnAir, random: Random): Line? =
        if (!speakable(song.title)) null else line(if (speakable(song.artist)) asked.random(random) else "Твоя заявка в эф+ире. {b}.", host, null, song, 0, 0)

    /** Before the teasers. */
    fun coming(host: Host, songs: List<OnAir>, random: Random): Line? {
        val artists = songs.map { it.artist }.filter(::speakable).map(::clean).distinct().take(3)
        if (artists.isEmpty()) return null
        val way = coming.random(random)
        fun fill(list: List<String>) = way.replace("{all}", list.joinToString(", "))
        return Line(host, fill(artists).replace(Regex("\\+(?=[а-яёА-ЯЁ])"), ""), letters(fill(artists.map(::spell))))
    }

    /**
     * What is said before every one of [songs], which are heard as short pieces: each a few parts which begin on beats, the last of them the name of the song.
     * @param start whether the station has just been turned on. @param written what Lorraine wants to say before each; where she says nothing, words of the station are taken. Null when one of the names cannot be said.
     */
    fun samplers(host: Host, songs: List<OnAir>, start: Boolean, random: Random, written: List<String?> = emptyList()): List<List<Line>>? {
        if (songs.any { !speakable(it.title) }) return null
        // The first three are what a listener should hear first; then chance decides, and nothing comes twice before all had their turn.
        val deck = ArrayDeque(samplers.take(3).shuffled(random) + samplers.drop(3).shuffled(random))
        return songs.mapIndexed { i, song ->
            val way = written.getOrNull(i)?.let { "${voiced(it)}|{b}, {от}." } ?: when { i == 0 -> (if (start) welcome else again).random(random); i == songs.lastIndex && i > 2 -> LAST; else -> deck.removeFirst().also(deck::addLast) }
            way.split('|').map { line(if (speakable(song.artist)) it else it.replace(", {от}", ""), host, null, song, 0, 0) }
        }
    }

    private val SLOT = Regex("\\{(\\w)\\}")
    /** "ты слушал": nobody knows whether the listener is a he or a she. */
    private val GENDER = Regex("(?:^|[^а-яё])ты [^.!?|]*?[а-яё]{2,}(?:л|ла|лся|лась)(?=$|[^а-яё])")

    private val HE = Regex("(?:^|[^а-яё])я (?:[а-яё]+ ){0,3}?[а-яё]+[аеёиоуыюя](?:л|лся)(?=$|[^а-яё])|(?:^|[^а-яё])(?:наш[её]л|рад|готов|сам)(?=$|[^а-яё])")
    private val SHE = Regex("(?:^|[^а-яё])я (?:[а-яё]+ ){0,3}?[а-яё]+[аеёиоуыюя](?:ла|лась)(?=$|[^а-яё])|(?:^|[^а-яё])(?:нашла|рада|сама)(?=$|[^а-яё])")
    private val GREETING = Regex("добр[а-яё]+ (?:утр|дн|день|вечер|ноч)|(?:утро|день|вечер|ночь) добр")

    /** Whether what [RadioAuthor] or the model has written for [scene] may be said: a song has its name in it once, and it is Russian which looks like a line of a host. */
    fun fits(scene: Scene, text: String): Boolean {
        val slots = SLOT.findAll(text).map { it.groupValues[1] }.toList(); val parts = text.split('|').map { it.trim() }; val kind = scene.kind
        val named = kind == Scene.Kind.NEXT || kind == Scene.Kind.REQUEST || kind == Scene.Kind.DUO
        if (named != ("b" in slots) || slots.size != slots.distinct().size || "a" in slots && "o" in slots || slots.any { it !in setOf("a", "b", "o", "n") } || !named && slots.isNotEmpty()) return false
        if ("n" in slots && scene.plays < 2 || parts.size !in when (kind) { Scene.Kind.DUO -> 2..2; Scene.Kind.HELLO, Scene.Kind.AGAIN -> 2..3; else -> 1..1 }) return false
        val bare = text.replace(SLOT, " ")
        if (parts.any { p -> p.length < 4 || !(p[0].isUpperCase() || p[0] == '{') } || bare.length !in 4..230 || !Regex("[а-яёА-ЯЁ ,.!?:;«»—|-]*").matches(bare)) return false
        if ((kind == Scene.Kind.LINK || kind == Scene.Kind.LAST) && bare.trim().count { it == ' ' } > 6) return false
        // Nobody knows a song again which was never played, and a word which is missing leaves a gap.
        if (scene.plays == 0 && named && Regex("снова|опять|любим|(^|[^а-яё])(ты любишь|уже (был|звуч))|возвращ", RegexOption.IGNORE_CASE).containsMatchIn(text) || Regex("[^.!?|]  |[}],? +(?:песня|трек|от|артист)[,.]").containsMatchIn(text)) return false
        // He is not a she, and in the evening nobody says good morning.
        for ((i, part) in parts.withIndex()) if ((if ((scene.host == Host.ALIYA) == (i % 2 == 0 || kind != Scene.Kind.DUO)) HE else SHE).containsMatchIn(part.lowercase())) return false
        if (GREETING.findAll(text.lowercase()).any { g -> g.value.let { if ("утр" in it) "утро" else if ("вечер" in it) "вечер" else if ("ноч" in it) "ночь" else "день" } != scene.marks[2] }) return false
        // Signs and letters which stand where no writer puts them.
        if (Regex("[.!?] +[а-яё]|[.!?] *[,:.!?]|[а-яё][А-ЯЁ]|[,.!?:][а-яёА-ЯЁ{]|[а-яё][{]|[}][а-яё{]").containsMatchIn(text)) return false
        if (if (named) parts.last().last() !in ".!?" else parts.last().last() != ':') return false
        if (kind == Scene.Kind.HELLO && "Радио Акежана" !in text) return false
        val words = bare.lowercase().split(Regex("[^а-яё]+")).filter { it.isNotEmpty() }
        return words.zipWithNext().none { (a, b) -> a == b && a !in setOf("привет", "очень") } && words.groupingBy { it }.eachCount().all { (w, n) -> w.length < 6 || n < 2 } && !GENDER.containsMatchIn(bare.lowercase())
    }

    /** What was written for [scene] with the names in it, a line for each who speaks; null when one of the names cannot be said. */
    fun composed(scene: Scene, text: String, song: OnAir): List<Line>? {
        if (!speakable(song.title) || !speakable(song.artist)) return null
        val other = if (scene.host == Host.ALIYA) Host.TIMUR else Host.ALIYA
        return voiced(text).split('|').mapIndexed { i, p -> line(p.trim(), if (scene.kind == Scene.Kind.DUO && i % 2 == 1) other else scene.host, null, song, 0, 0) }
    }
    private fun voiced(text: String) = text.replace("{a}", "{y}").replace("{o}", "{от}").replace("{n}", "{plays}").replace("Радио Акежана", "Р+адио Акеж+ана")

    /** What Lorraine has written, or null when a host cannot say it. */
    fun written(host: Host, text: String): Line? {
        val short = text.replace(Regex("[*_#`\\[\\]<>{}]"), "").replace(Regex("\\s+"), " ").trim()
        if (short.length !in 8..260 || short.count { it.isLetter() } < short.length * .6 || Regex("https?:|www\\.").containsMatchIn(short)) return null
        val clean = short.replace(Regex("\\+(?=[а-яёА-ЯЁ])"), "")
        return Line(host, clean, letters(spell(short)))
    }

    private fun line(way: String, host: Host, ended: OnAir?, begins: OnAir, hour: Int, minute: Int): Line {
        val day = when (hour) { in 5..10 -> "Д+оброе +утро"; in 11..16 -> "Д+обрый день"; in 17..22 -> "Д+обрый в+ечер"; else -> "Д+оброй н+очи" }
        val beats = (begins.bpm ?: 0.0).let { kotlin.math.round(it).toInt() }
        fun fill(shown: Boolean): String {
            fun name(text: String) = if (shown) clean(text) else spell(clean(text))
            val time = if (shown) "%d:%02d".format(hour, minute) else hours(hour, minute)
            val values = mapOf("day" to day, "host" to if (host == Host.ALIYA) "Ал+ия" else "Тим+ур", "clock" to if (shown) "На часах $time" else "на час+ах $time", "time" to time,
                "bpm" to if (shown) "$beats ${plural(beats, "удар", "удара", "ударов")}" else "${number(beats)} ${plural(beats, "уд+ар", "уд+ара", "уд+аров")}",
                "от" to if (shown) "от " + RadioNames.of(clean(begins.artist), false) else "от " + spell(RadioNames.of(clean(begins.artist), true)),
                "plays" to if (shown) "${begins.plays} ${plural(begins.plays, "раз", "раза", "раз")}" else "${number(begins.plays)} ${plural(begins.plays, "раз", "р+аза", "раз")}",
                "a" to name(ended?.title.orEmpty()), "x" to name(ended?.artist.orEmpty()), "b" to name(begins.title), "y" to name(begins.artist))
            return Regex("\\{([\\wа-я]+)\\}").replace(way) { values.getValue(it.groupValues[1]) }
        }
        val shown = Regex("\\+(?=[а-яёА-ЯЁ])").replace(fill(true), "").replace(Regex("(^|[.!?] )([а-яё])")) { it.groupValues[1] + it.groupValues[2].uppercase() }
        return Line(host, shown, letters(fill(false)))
    }

    /** What [Speech] can read: small letters, stresses and the marks which make a pause. */
    fun letters(text: String): String = text.lowercase().replace(Regex("[^а-яёa-z'+.,!?;:«»—() -]"), " ").replace(Regex("\\(\\s*\\)|«\\s*»"), " ")
        .replace(Regex("\\s+"), " ").replace(Regex(" +(?=[.,!?;:»)])"), "").trim()

    /** A title without what nobody says: "(Official Video)", "[Remastered 2011]", "feat. …", ".mp3". */
    fun clean(text: String): String {
        val short = text.replace(Regex("\\.(mp3|flac|m4a|ogg|wav|aac)$", RegexOption.IGNORE_CASE), "").replace('_', ' ')
            .replace(Regex("\\s*[(\\[][^)\\]]*(official|video|audio|lyric|remaster|feat|ft\\.|prod|version|клип|премьера|hd|4k)[^)\\]]*[)\\]]", RegexOption.IGNORE_CASE), "")
            .replace(Regex("\\s+(feat\\.?|ft\\.?|prod\\.?)\\s.*$", RegexOption.IGNORE_CASE), "").replace(Regex("\\s+"), " ").trim().ifEmpty { text.trim() }
        return if (short.length <= 60) short else short.take(60).substringBeforeLast(' ')
    }

    /** Whether there is something in it to be read, and no more than one can listen to. */
    fun speakable(text: String): Boolean {
        val known = clean(text)
        if (known.isBlank() || known.startsWith("<") || known.equals("Неизвестный исполнитель", true) || known.equals("SoundCloud", true) || known.equals("YouTube Music", true)) return false
        val count = known.count { it.isLetter() }
        return count >= 2 && known.count { it.isLetter() && (it.lowercaseChar() in 'a'..'z' || it.lowercaseChar() in LETTERS) } >= count * .8
    }

    private const val LETTERS = "абвгдеёжзийклмнопрстуфхцчшщъыьэюяіїєґўәғқңөұүһàáâãäåçèéêëìíîïñòóôõöøùúûüýÿšžčćğışßæœ"

    /** [text] as it is said: numbers as words, and Kazakh and Ukrainian letters as the Russian ones which are the nearest. */
    fun spell(text: String): String = Regex("\\d+|(?:[\\p{L}']|\\+(?=[аеёиоуыэюяАЕЁИОУЫЭЮЯ]))+|[^\\p{L}\\d]+?(?=\\+[аеёиоуыэюяАЕЁИОУЫЭЮЯ]|[\\p{L}\\d']|$)").findAll(text.replace('’', '\'')).joinToString("") { part ->
        val word = part.value
        when {
            word[0].isDigit() -> (if (word.length > 4 || word.length > 1 && word[0] == '0') word.toList().joinToString(" ") { number(it.digitToInt()) } else number(word.toInt())) + " "
            word.any { it.lowercaseChar() in 'a'..'z' } -> plain(word.lowercase())
            word[0].isLetter() || word[0] == '+' && word.length > 1 && word[1].isLetter() -> kazakh(word.lowercase())
            else -> word.replace("&", " и ").replace("+", " плюс ").replace(Regex("[/|]"), ", ").replace('-', ' ')
        }
    }

    /** Kazakh words are stressed at their end. */
    private fun kazakh(word: String): String {
        val plain = word.map { KAZAKH[it] ?: it }.joinToString("")
        val last = plain.indexOfLast { it in "аеёиоуыэюя" }
        return if (word.any { it in "әғқңөұүһ" } && plain.count { it in "аеёиоуыэюя" } > 1) plain.take(last) + "+" + plain.drop(last) else plain
    }
    private val KAZAKH = mapOf('ә' to 'а', 'ғ' to 'г', 'қ' to 'к', 'ң' to 'н', 'ө' to 'о', 'ұ' to 'у', 'ү' to 'у', 'һ' to 'х', 'і' to 'и', 'ї' to 'и', 'є' to 'е', 'ґ' to 'г', 'ў' to 'у')
    private fun plain(word: String) = java.text.Normalizer.normalize(word.replace("ß", "ss").replace("æ", "e").replace("œ", "e").replace("ø", "o").replace("ı", "i"), java.text.Normalizer.Form.NFD).filter { it in 'a'..'z' || it == '\'' }

    private val ones = "н+оль|од+ин|два|три|чет+ыре|пять|шесть|семь|в+осемь|д+евять|д+есять|од+иннадцать|двен+адцать|трин+адцать|чет+ырнадцать|пятн+адцать|шестн+адцать|семн+адцать|восемн+адцать|девятн+адцать".split('|')
    private val tens = "||дв+адцать|тр+идцать|с+орок|пятьдес+ят|шестьдес+ят|с+емьдесят|в+осемьдесят|девян+осто".split('|')
    private val hundreds = "|сто|дв+ести|тр+иста|чет+ыреста|пятьс+от|шестьс+от|семьс+от|восемьс+от|девятьс+от".split('|')

    /** 0 to 9999 in words. @param she for words like "минута". */
    fun number(value: Int, she: Boolean = false): String {
        if (value == 0) return ones[0]
        val list = mutableListOf<String>()
        val thousands = value / 1000 % 10
        if (thousands > 0) list += (if (thousands == 1) "" else number(thousands, true) + " ") + plural(thousands, "т+ысяча", "т+ысячи", "т+ысяч")
        list += hundreds[value / 100 % 10]
        val rest = value % 100
        if (rest >= 20) { list += tens[rest / 10]; if (rest % 10 > 0) list += unit(rest % 10, she) } else if (rest > 0) list += unit(rest, she)
        return list.filter { it.isNotEmpty() }.joinToString(" ")
    }
    private fun unit(value: Int, she: Boolean) = if (she && value == 1) "одн+а" else if (she && value == 2) "две" else ones[value]
    fun plural(value: Int, one: String, few: String, many: String) = if (value % 100 in 11..14) many else when (value % 10) { 1 -> one; in 2..4 -> few; else -> many }

    private fun hours(hour: Int, minute: Int): String {
        val h = "${number(hour)} ${plural(hour, "час", "час+а", "час+ов")}"
        return if (minute == 0) "р+овно $h" else "$h ${number(minute, true)} ${plural(minute, "мин+ута", "мин+уты", "мин+ут")}"
    }
}
