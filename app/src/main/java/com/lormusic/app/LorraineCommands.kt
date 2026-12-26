package com.lormusic.app

/** What Lorraine can do in the app. [argument] is a search, an artist or minutes. */
internal data class Command(val action: String, val argument: String = "", val reply: String = "")

/** Actions carried out by the player; the others are handled on Lorraine's page. */
internal val PLAYER_ACTIONS = setOf("play", "pause", "resume", "next", "previous", "current", "favorite", "shuffle", "sleep", "radio", "order")

private val artistPlaylist = Regex(
    "(?:из песен|из треков|з пісень|songs by|tracks by|playlist (?:of|by|for)(?! (?:songs|tracks) by)|playlist von|playlistę z utworów)\\s+(.+)",
    RegexOption.IGNORE_CASE)
private const val PLEASE = "(?:\\s*,?\\s*(?:пожалуйста|будь ласка|please|bitte|proszę|өтінемін))?"
private fun whole(pattern: String) = Regex("(?:$pattern)$PLEASE")

// Only whole phrases: "why does the music pause" is a question, not an order.
private val phrases = listOf(
    "pause" to whole("(?:поставь |постав )?(?:на )?пауз[ауы]|останови(?: музыку| трек| песню)?|зупини(?: музику)?|стоп|stop(?: the)?(?: music)?|pause(?: the)?(?: music| song)?|musik anhalten|zatrzymaj(?: muzykę)?|тоқтат|музыканы тоқтат|кідірт"),
    "resume" to whole("продолж(?:и|ай)(?: музыку| играть)?|включи музыку|продовж(?:уй)?|увімкни музику|play|resume|continue|play(?: some)? music|spiel musik|weiter abspielen|wznów|włącz muzykę|жалғастыр|музыка қос|музыканы қос"),
    "next" to whole("(?:включи |поставь )?следующ(?:ий|ая|ую)(?: трек| песня| песню)?|дальше|переключи(?: трек| песню)?|наступн(?:ий|а|у)(?: трек| пісня| пісню)?|next(?: song| track)?|skip(?: this)?(?: song| track)?|nächste[rs]?(?: titel| song)?|następn[ya](?: utwór| piosenka)?|келесі(?: трек| ән)?"),
    "previous" to whole("(?:включи |поставь )?предыдущ(?:ий|ая|ую)(?: трек| песня| песню)?|попередн(?:ій|я|ю)(?: трек| пісня| пісню)?|previous(?: song| track)?|vorherige[rs]?(?: titel| song)?|poprzedni[ae]?(?: utwór| piosenka)?|алдыңғы(?: трек| ән)?"),
    "current" to whole("(?:что|какая песня|какой трек|кто)(?: это| сейчас)?(?: играет| поёт| поет)(?: сейчас)?|що(?: зараз)? грає|what(?:'s| is)(?: now)? playing(?: now)?|what song is this|was läuft(?: gerade)?|co(?: teraz)? gra|қазір не ойнап тұр|бұл қандай ән"),
    "favorite" to whole("(?:добавь|кинь)(?: это| трек| песню| эту песню| этот трек)? в (?:избранное|любимые)|лайкни(?: трек| песню)?|поставь лайк|додай(?: це| пісню)? в (?:обране|улюблені)|(?:add(?: this)?(?: song| track)? to favou?rites|like this(?: song| track)?)|zu favoriten hinzufügen|dodaj do ulubionych|таңдаулыларға қос"),
    "shuffle" to whole("(?:включи |выключи )?(?:перемеш(?:ай|ивание)(?: треки| песни)?|шафл)|перемішай|shuffle(?: the)?(?: songs| queue| music)?|mischen|pomieszaj|араластыр"),
)
private val radioOn = whole("(?:включи|запусти|поставь|увімкни|открой|play|start|turn on|włącz|қос|spiele?)(?: мне)? (?:the )?(?:радио|радіо|radio)(?: акежана| akezhan)?|(?:радио|радіо|radio)(?: акежана| akezhan)?")
private val radioOff = whole("(?:выключи|останови|отключи|вимкни|stop|turn off|wyłącz|өшір) (?:the )?(?:радио|радіо|radio)(?: акежана| akezhan)?")
/** "Закажи на радио ..." is found while the current song plays, and a host announces it. */
private val order = Regex("(?:закажи|замов|request|order|wünsch dir|zamów)(?: мне| нам)?(?: (?:на радио|на радіо|в эфир|on the radio|im radio|w radiu))?\\s+(?:песню |песни |трек |пісню |the song |song )?(.{2,150}?)(?: (?:на радио|на радіо|в эфир|on the radio|im radio|w radiu))?$PLEASE")
private val sleepOff = whole("(?:выключи|отключи|отмени) таймер(?: сна)?|вимкни таймер(?: сну)?|(?:cancel|turn off)(?: the)? sleep timer|ұйқы таймерін өшір")
private val sleepIn = listOf(
    Regex("(?:.*таймер.*?|(?:выключи|останови|вимкни|зупини)(?: музыку| музику)? через )\\s*(\\d{1,3})\\s*(мин|хв|час|год)?.*"),
    Regex("(?:.*(?:sleep )?timer.*?|stop(?: the)?(?: music)? (?:in|after) )\\s*(\\d{1,3})\\s*(min|hour|stunde|godz)?.*"),
    Regex("()?(\\d{1,3})\\s*(минут|сағат)тан кейін (?:өшір|тоқтат).*"),
)
private val play = Regex("(?:включи|поставь|сыграй|воспроизведи|запусти|увімкни|постав|зіграй|play|spiele?|włącz|zagraj|puść|қос|ойнат)\\s+(?:мне |нам |me )?(?:песню |песни |трек |треки |музыку |пісню |пісні |the song |song |songs by |some |music by |den song |piosenkę |utwór )?(.{2,100}?)$PLEASE")
private val playKazakh = Regex("(.{2,100}?)(?: әнін| тректерін)? (?:қос|ойнат)$PLEASE")
/** "Поставь таймер", "включи лайк" and the like are not songs. */
private val notSong = Regex("(?:таймер|будильник|режим|тему|тёмную|темную|светлую|свет|уведомлен|звук|timer|alarm|dark |light |mode|notification).*|.*(?:режим|mode)")

/** Understands an order without any server; "chat" means that the text is a question for the model. */
internal fun localCommand(text: String): Command {
    val query = text.trim()
    val lower = query.lowercase().trim(' ', '.', '!', '?')
    if (listOf("liquid glass", "ликвид гласс", "рідке скло").any { it in lower }) return Command("glass")
    artistPlaylist.find(query)?.groupValues?.get(1)?.trim(' ', '.', '!', '?')?.takeIf(String::isNotBlank)?.let { return Command("playlist", it.take(100)) }
    phrases.firstOrNull { (_, regex) -> regex.matches(lower) }?.let { return Command(it.first) }
    if (radioOn.matches(lower)) return Command("radio", "on")
    if (radioOff.matches(lower)) return Command("radio", "off")
    order.matchEntire(lower)?.let { return Command("order", it.groupValues[1].trim(' ', '"', '«', '»', '“', '”')) }
    if (sleepOff.matches(lower)) return Command("sleep", "0")
    sleepIn.firstNotNullOfOrNull { it.matchEntire(lower) }?.let { found ->
        val number = found.groupValues.drop(1).firstNotNullOfOrNull { it.toIntOrNull() } ?: return@let
        val hours = listOf("час", "год", "hour", "stunde", "godz", "сағат").any { it == found.groupValues.last() }
        return Command("sleep", (if (hours) number * 60 else number).coerceIn(1, 720).toString())
    }
    val song = (play.matchEntire(lower) ?: playKazakh.matchEntire(lower))?.groupValues?.get(1)?.trim(' ', '"', '«', '»', '“', '”').orEmpty()
    return if (song.length >= 2 && !notSong.matches(song)) Command("play", song) else Command("chat")
}

/** Songs which answer [query] best: every word must occur in the title or the artist. */
internal fun <T> bestMatches(query: String, songs: List<T>, title: (T) -> String, artist: (T) -> String): List<T> {
    fun plain(text: String) = text.lowercase().replace('ё', 'е').replace(Regex("[^\\p{L}\\p{N}]+"), " ").trim()
    val wanted = plain(query)
    if (wanted.isEmpty()) return emptyList()
    val words = wanted.split(' ')
    return songs.mapNotNull { song ->
        val name = plain(title(song)); val by = plain(artist(song))
        val score = when {
            name == wanted -> 0
            by == wanted -> 1
            name.startsWith(wanted) -> 2
            words.all { word -> " $name $by".contains(" $word") } -> 3
            else -> return@mapNotNull null
        }
        score to song
    }.sortedBy { it.first }.map { it.second }
}

/** What Lorraine says after an action of the player. */
internal fun commandReply(language: String, action: String, detail: String = ""): String {
    val lines = when (language) {
        "ru" -> listOf("Включаю: %s", "Ничего не нашлось по запросу «%s».", "Поставила на паузу.", "Продолжаю.", "Сейчас играет: %s", "Сейчас ничего не играет.", "Добавила в избранное: %s", "Уже в избранном: %s", "Перемешивание включено.", "Перемешивание выключено.", "Музыка остановится через %s мин.", "Таймер сна выключен.", "Выхожу в эфир. Радио Акежана начинается!", "Радио выключено.", "Заявка принята: %s. Прозвучит после текущей песни.")
        "kk" -> listOf("Қосамын: %s", "«%s» бойынша ештеңе табылмады.", "Кідірттім.", "Жалғастырамын.", "Қазір ойнап тұр: %s", "Қазір ештеңе ойнап тұрған жоқ.", "Таңдаулыларға қостым: %s", "Таңдаулыларда бар: %s", "Араластыру қосулы.", "Араластыру өшірулі.", "Музыка %s минуттан кейін тоқтайды.", "Ұйқы таймері өшірілді.", "Эфирге шығамын. Акежан радиосы басталады!", "Радио өшірулі.", "Өтініш қабылданды: %s. Қазіргі әннен кейін ойнайды.")
        "uk" -> listOf("Вмикаю: %s", "За запитом «%s» нічого не знайдено.", "Поставила на паузу.", "Продовжую.", "Зараз грає: %s", "Зараз нічого не грає.", "Додала в обране: %s", "Уже в обраному: %s", "Перемішування увімкнено.", "Перемішування вимкнено.", "Музика зупиниться через %s хв.", "Таймер сну вимкнено.", "Виходжу в ефір. Радіо Акежана починається!", "Радіо вимкнено.", "Заявку прийнято: %s. Прозвучить після поточної пісні.")
        "de" -> listOf("Ich spiele: %s", "Nichts gefunden zu „%s“.", "Pausiert.", "Weiter geht's.", "Gerade läuft: %s", "Gerade läuft nichts.", "Zu den Favoriten hinzugefügt: %s", "Schon in den Favoriten: %s", "Zufallswiedergabe an.", "Zufallswiedergabe aus.", "Die Musik stoppt in %s Min.", "Sleep-Timer aus.", "Ich gehe auf Sendung. Radio Akezhan beginnt!", "Das Radio ist aus.", "Wunsch angenommen: %s. Läuft nach dem aktuellen Titel.")
        "pl" -> listOf("Włączam: %s", "Nic nie znaleziono dla „%s”.", "Wstrzymano.", "Gramy dalej.", "Teraz gra: %s", "Teraz nic nie gra.", "Dodano do ulubionych: %s", "Już w ulubionych: %s", "Losowe odtwarzanie włączone.", "Losowe odtwarzanie wyłączone.", "Muzyka zatrzyma się za %s min.", "Wyłącznik czasowy wyłączony.", "Wchodzę na antenę. Radio Akezhana zaczyna!", "Radio wyłączone.", "Życzenie przyjęte: %s. Zabrzmi po bieżącym utworze.")
        else -> listOf("Playing: %s", "Nothing found for “%s”.", "Paused.", "Playing on.", "Now playing: %s", "Nothing is playing now.", "Added to favorites: %s", "Already in favorites: %s", "Shuffle is on.", "Shuffle is off.", "The music will stop in %s min.", "Sleep timer is off.", "Going on air. Radio Akezhan begins!", "The radio is off.", "Request accepted: %s. It comes after the current song.")
    }
    val at = listOf("play", "missing", "pause", "resume", "current", "silence", "favorite", "liked", "shuffled", "ordered", "sleep", "awake", "air", "off air", "order").indexOf(action)
    return lines[at].replace("%s", detail)
}
