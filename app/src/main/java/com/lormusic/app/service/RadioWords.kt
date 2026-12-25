package com.lormusic.app.service

import kotlin.random.Random

/** Who speaks on the radio. @property voice their number in the network. */
internal enum class Host(val title: String, val voice: Long) { ALIYA("Алия", 0), TIMUR("Тимур", 1) }

/** What a host says. @property shown as it is read on the screen. @property spoken the same in the letters of the network, "+" stands before a stressed vowel. */
internal class Line(val host: Host, val shown: String, val spoken: String)

/** What the hosts know of the songs they talk about. */
internal class OnAir(val title: String, val artist: String, val bpm: Double? = null)

/** The words of Радио Акежана. The hosts speak Russian; names of songs in other letters are written down as they sound. */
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

    private fun line(way: String, host: Host, ended: OnAir?, begins: OnAir, hour: Int, minute: Int): Line {
        val day = when (hour) { in 5..10 -> "Д+оброе +утро"; in 11..16 -> "Д+обрый день"; in 17..22 -> "Д+обрый в+ечер"; else -> "Д+оброй н+очи" }
        val beats = (begins.bpm ?: 0.0).let { kotlin.math.round(it).toInt() }
        fun fill(shown: Boolean): String {
            fun name(text: String) = if (shown) clean(text) else spell(clean(text))
            val time = if (shown) "%d:%02d".format(hour, minute) else hours(hour, minute)
            val values = mapOf("day" to day, "host" to if (host == Host.ALIYA) "Ал+ия" else "Тим+ур", "clock" to if (shown) "На часах $time" else "на час+ах $time", "time" to time,
                "bpm" to if (shown) "$beats ${plural(beats, "удар", "удара", "ударов")}" else "${number(beats)} ${plural(beats, "уд+ар", "уд+ара", "уд+аров")}",
                "a" to name(ended?.title.orEmpty()), "x" to name(ended?.artist.orEmpty()), "b" to name(begins.title), "y" to name(begins.artist))
            return Regex("\\{(\\w+)\\}").replace(way) { values.getValue(it.groupValues[1]) }
        }
        val shown = Regex("\\+(?=[а-яёА-ЯЁ])").replace(fill(true), "").replace(Regex("(^|[.!?] )([а-яё])")) { it.groupValues[1] + it.groupValues[2].uppercase() }
        // A breath before the name: said in one go nobody understands it.
        return Line(host, shown, letters(fill(false)).replace("р+адио акеж+ана", "р+адио, акеж+ана"))
    }

    /** What the network can read: small Russian letters, stresses and the marks which make a pause. */
    fun letters(text: String): String = text.lowercase().replace(Regex("[«»\"“”„()\\[\\]]"), "").replace(Regex(" ?[—–] |[;:]"), ", ").replace('-', ' ').replace(Regex("[^а-яё+.,!? ]"), "")
        .replace(Regex("([.,!?])[.,]+"), "$1").replace(Regex(" +([.,!?])"), "$1").replace(Regex("\\s+"), " ").trim()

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

    /** [text] in Russian letters: numbers as words, other letters as they sound. */
    fun spell(text: String): String = Regex("\\d+|[\\p{L}']+|[^\\p{L}\\d]+").findAll(text.replace('’', '\'')).joinToString("") { part ->
        val word = part.value
        when {
            word[0].isDigit() -> (if (word.length > 4 || word.length > 1 && word[0] == '0') word.toList().joinToString(" ") { number(it.digitToInt()) } else number(word.toInt())) + " "
            word.any { it.lowercaseChar() in 'a'..'z' } -> english(plain(word.lowercase()))
            word[0].isLetter() -> word.lowercase().map { KAZAKH[it] ?: it }.joinToString("")
            else -> word.replace("&", " и ").replace("+", " плюс ").replace("/", ", ")
        }
    }

    private val KAZAKH = mapOf('ә' to 'а', 'ғ' to 'г', 'қ' to 'к', 'ң' to 'н', 'ө' to 'о', 'ұ' to 'у', 'ү' to 'у', 'һ' to 'х', 'і' to 'и', 'ї' to 'и', 'є' to 'е', 'ґ' to 'г', 'ў' to 'у')
    private fun plain(word: String) = java.text.Normalizer.normalize(word.replace("ß", "ss").replace("æ", "e").replace("œ", "e").replace("ø", "o").replace("ı", "i"), java.text.Normalizer.Form.NFD).filter { it in 'a'..'z' || it == '\'' }

    /** Words of songs which are not said the way they are written. */
    private val words = """a э|the з+э|i ай|i'm айм|i'll айл|i've айв|you ю|your ёр|you're ёр|my май|me ми|we ви|he хи|she ши|they зэй|this зис|that зэт|there зэр|their зэр|love лав|loves лавз|lover л+авер|lovers л+аверс|
        |loving л+авинг|of ов|to ту|two ту|too ту|one уан|once уанс|do ду|does даз|don't доунт|can't кэнт|won't воунт|no ноу|know ноу|now нау|new нью|night найт|nights найтс|tonight тун+айт|light лайт|lights лайтс|
        |right райт|fight файт|high хай|sky скай|life лайф|live лив|alive эл+айв|time тайм|fire ф+айер|die дай|died дайд|cry край|eyes айз|eye ай|like лайк|mind майнд|ride райд|drive драйв|wild уайлд|
        |heart харт|hearts хартс|girl гёрл|girls гёрлс|world уорлд|work уорк|word уорд|words уордс|her хёр|hurt хёрт|heaven х+эвен|dead дэд|death дэс|head хэд|dream дрим|dreams дримз|beat бит|beats битс|beautiful бь+ютифул|
        |baby б+эйби|bad бэд|back бэк|black блэк|man мэн|dance дэнс|dancing д+энсинг|dancer д+энсер|last ласт|fast фаст|again эг+эйн|away эу+эй|day дэй|days дэйз|way уэй|say сэй|play плэй|stay стэй|game гейм|name нэйм|same сэйм|
        |fake фэйк|make мэйк|take тэйк|wake уэйк|daddy д+эдди|issues +ишьюс|issue +ишью|young янг|neighbourhood н+ейборхуд|neighborhood н+ейборхуд|weeknd у+икенд|weekend у+икенд|blinding бл+айндинг|money м+ани|honey х+ани|
        |come кам|some сам|something с+амсинг|nothing н+асинг|everything +эврисинг|blood блад|mother м+азер|brother бр+азер|another эн+азер|other +азер|people пипл|cool кул|moon мун|room рум|good гуд|look лук|food фуд|
        |who ху|what уот|when уэн|where уэр|why уай|how хау|house хаус|out аут|about эб+аут|down даун|town таун|sound саунд|around эр+аунд|without уиз+аут|could куд|would вуд|should шуд|enough ин+аф|through сру|
        |queen куин|king кинг|friend фрэнд|friends фрэндз|sweater су+этер|weather у+эзер|summer с+амер|winter у+интер|sun сан|run ран|fun фан|up ап|us ас|just джаст|but бат|just джаст|under +андер|
        |music мь+юзик|video в+идео|radio р+эйдио|remix р+имикс|slowed сл+оуд|reverb рив+ёрб|phonk фонк|funk фанк|dj дидж+ей|mc эмс+и|lil лил|feat фит|xxxtentacion экс экс экс тентасьон|eminem эмин+ем|rihanna ри+анна|
        |beyonce бей+онсе|billie б+илли|eilish +айлиш|drake дрейк|kanye к+анье|jay джей|lana л+ана|rey рей|imagine им+эджин|dragons др+агонс|coldplay к+олдплей|linkin л+инкин|park парк|queens куинс|stone стоун|stones ст+оунс|
        |arctic +арктик|monkeys м+анкис|radiohead р+эйдиохед|nirvana нирв+ана|metallica мет+аллика|depeche деп+еш|mode мод|daft дафт|punk панк|gorillaz гор+илаз|adele ад+эль|sia с+иа|zayn зейн|chase чейз|atlantic атл+антик|
        |taylor т+эйлор|swift свифт|ariana ари+ана|grande гр+анде|dua д+уа|lipa л+ипа|bruno бр+уно|mars марс|post пост|malone мал+оун|travis тр+эвис|scott скотт|michael майкл|jackson джексон|michelle миш+ель|
        |chris крис|charlie ч+арли|puth пус|justin дж+астин|bieber б+ибер|ed эд|sheeran ш+иран|sean шон|paul пол|john джон|david дэ+йвид|george джордж|crazy кр+эйзи|lazy л+эйзи|lady л+эйди|ladies л+эйдис|cruel кр+уэл|
        |changes ч+эйнджес|change чейндж|strange стрейндж|angel +эйнджел|angels +эйнджелс|danger д+эйнджер|stranger стр+эйнджер|ocean +оушен|soul соул|cold колд|gold голд|old олд|roll ролл|rolling р+оллинг|close клоуз|
        |alone эл+оун|home хоум|phone фоун|bones боунз|broken бр+оукен|smoke смоук|hope хоуп|rose роуз|roses р+оузес|only +оунли|over +оувер|lonely л+оунли|hello хэл+оу|go гоу|so соу|show шоу|slow слоу|low лоу|flow флоу|
        |blue блу|true тру|rule рул|rules рулс|music мь+юзик|human хь+юман|future фь+ючер|use юз|used юзд|perfect п+ёрфект|voce восе|na на|mira мира|de де|la ла|el эль|amor ам+ор|corazon корас+он|despacito деспас+ито|gata гата|
        |be би|see си|sea си|free фри|feel фил|feeling ф+илинг|feelings ф+илингс|deep дип|sleep слип|need нид|sweet суит|street стрит|believe бил+ив|leave лив|please плиз|police пол+ис|machine маш+ин|magic м+эджик|
        |and энд|for фор|from фром|with уиз|in ин|on он|it ит|is из|are ар|was уоз|were вёр|have хэв|had хэд|has хэз|if иф|not нот|all олл|ball болл|call колл|fall фолл|falling ф+оллинг|wall уолл|walk уок|talk ток|small смолл""".trimMargin()
        .replace("\n", "").split('|').map { it.trim() }.filter { ' ' in it }.associate { it.substringBefore(' ') to it.substringAfter(' ') }

    private val pairs = listOf("tch" to "ч", "sch" to "ш", "igh" to "ай", "tion" to "шн", "sion" to "жн", "ough" to "о", "augh" to "о", "eau" to "о", "sh" to "ш", "ch" to "ч", "th" to "с", "ph" to "ф", "gh" to "г", "ck" to "к", "wh" to "у", "qu" to "кв", "kn" to "н", "wr" to "р",
        "ee" to "и", "ea" to "и", "oo" to "у", "ou" to "ау", "ow" to "оу", "oa" to "оу", "ai" to "эй", "ay" to "эй", "ey" to "и", "ei" to "ей", "ie" to "и", "oy" to "ой", "oi" to "ой", "au" to "о", "aw" to "о", "ew" to "ью", "ue" to "у", "er" to "ер", "ur" to "ёр", "ir" to "ёр",
        "ce" to "се", "ci" to "си", "cy" to "си", "ge" to "дж", "gi" to "джи", "ss" to "сс", "x" to "кс", "j" to "дж", "yo" to "ё", "ya" to "я", "yu" to "ю", "ye" to "е")
    private val single = mapOf('a' to "а", 'b' to "б", 'c' to "к", 'd' to "д", 'e' to "е", 'f' to "ф", 'g' to "г", 'h' to "х", 'i' to "и", 'k' to "к", 'l' to "л", 'm' to "м", 'n' to "н", 'o' to "о", 'p' to "п", 'q' to "к", 'r' to "р", 's' to "с", 't' to "т", 'u' to "у", 'v' to "в", 'w' to "в", 'y' to "и", 'z' to "з")
    private val names = "эй би си ди и эф джи эйч ай джей кей эл эм эн оу пи кью ар эс ти ю ви дабл-ю экс уай зед".split(' ')

    private fun english(word: String): String {
        words[word]?.let { return it }
        val bare = word.replace("'", "")
        words[bare]?.let { return it }
        // Letters without a vowel are read one by one: "bts", "ddt".
        if (bare.length in 1..4 && bare.none { it in "aeiouy" }) return bare.map { names[it - 'a'] }.joinToString(" ")
        for ((end, sound) in listOf("s" to "с", "ed" to "д", "ing" to "инг", "in" to "ин")) if (bare.endsWith(end) && bare.length > end.length + 2) words[bare.removeSuffix(end)]?.let { return it + sound }
        val out = StringBuilder(); var i = 0
        // A vowel, a consonant and a silent e: "name", "side", "tone", "cute".
        fun long(at: Int) = at + 2 < bare.length && bare[at] in "aiou" && bare[at + 1] !in "aeiouywxh" && bare[at + 2] == 'e' && at + 3 >= bare.length
        while (i < bare.length) {
            if (long(i)) { out.append(when (bare[i]) { 'a' -> "эй"; 'i' -> "ай"; 'o' -> "оу"; else -> "ю" }); i++; continue }
            if (i == bare.length - 1 && bare[i] == 'e' && i >= 2 && bare.take(i).any { it in "aeiouy" }) { i++; continue }
            if (i == 0 && bare[0] == 'e') { out.append('э'); i++; continue }
            val pair = pairs.firstOrNull { bare.startsWith(it.first, i) }
            if (pair != null) { out.append(pair.second); i += pair.first.length } else { out.append(single[bare[i]] ?: ""); i++ }
        }
        return out.toString()
    }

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
