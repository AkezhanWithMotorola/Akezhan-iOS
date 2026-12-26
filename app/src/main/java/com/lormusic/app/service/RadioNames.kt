package com.lormusic.app.service

/** Names of artists as they stand after "от": Oliver Tree → "+Оливера Tree", Виктор Цой → "Виктора Цоя". Bands stay as they are. */
internal object RadioNames {
    /** First names which people have on both sides of the Atlantic, as a Russian host declines them. */
    private val foreign = ("oliver +Оливера,michael М+айкла,justin Дж+астина,david Д+эвида,john Дж+она,james Дж+еймса,robert Р+оберта,freddie Фр+едди,elton +Элтона,bruno Бр+уно,ed +Эда,sam С+эма,adam +Адама,shawn Ш+она," +
        "sean Ш+она,charlie Ч+арли,travis Тр+эвиса,post П+оста,kendrick К+ендрика,frank Фр+энка,chris Кр+иса,jason Дж+ейсона,ariana Ари+аны,rihanna Ри+анны,madonna Мад+онны,shakira Шак+иры,selena Сел+ены,dua Д+уа," +
        "billie Б+илли,taylor Т+ейлор,lana Л+аны,katy К+эти,lady Л+еди,miley М+айли,britney Бр+итни,celine Сел+ин,whitney У+итни,doja Д+оджа,olivia Ол+ивии,camila Кам+илы,sabrina Сабр+ины,adele Ад+ель,sia С+ии," +
        "beyonce Бейонс+е,beyoncé Бейонс+е,eminem Эмин+ема,drake Др+ейка,moby М+оби,zedd З+едда,avicii Ав+ичи,alan +Алана,calvin К+элвина,martin М+артина,tom Т+ома,paul П+ола,george Дж+орджа,bob Б+оба,elvis +Элвиса," +
        "stevie Ст+иви,phil Ф+ила,rick Р+ика,rod Р+ода,nick Н+ика,ben Б+ена,lewis Л+ьюиса,harry Г+арри,joji Дж+оджи,mac М+ака,tyler Т+айлера,jack Дж+ека,jacob Дж+ейкоба,daniel Д+эниела,lenny Л+енни,enrique Энр+ике," +
        "ricky Р+икки,luis Лу+иса,marc М+арка,andrea Андр+еа,tones Tones,robin Р+обина,kevin К+евина,roy Р+оя,ray Р+эя,nicki Н+ики,cardi К+арди,megan М+еган,halsey Х+олзи,ellie +Элли,jessie Дж+есси,jennifer Дженн+ифер," +
        "christina Крист+ины,gwen Гв+ен,amy +Эми,norah Н+оры,lorde Л+орд,birdy Б+ёрди,sade Шад+э,cher Шер,don Д+она,barry Б+арри,eric +Эрика,kurt К+урта,ozzy +Оззи,alice +Элиса,steve Ст+ива,mark М+арка,peter П+итера," +
        "zivert З+иверт,miyagi Мияги,morgenshtern Моргенш+терна,scriptonite Скрипт+онита,basta Б+асты,jony Дж+они,egor Ег+ора,timur Тим+ура,max М+акса,anna +Анны,maria Мар+ии,elena Ел+ены,ivan Ив+ана")
        .split(',').associate { it.substringBefore(' ') to it.substringAfter(' ') }

    private const val MEN = " виктор юрий максим макс егор иван дмитрий дима сергей серёга андрей александр саша алексей алекс михаил миша николай коля олег павел паша пётр петр владимир вова влад владислав денис артём артем антон тимур тимати роман рома " +
        "кирилл игорь григорий гриша леонид валерий вячеслав слава станислав стас филипп эдуард эд борис булат иосиф аркадий евгений женя константин костя данил данила даниил матвей мот марк арсений арсен руслан рустам ринат айдар ерлан нурлан " +
        "димаш кудайберген батырхан мейрамбек алишер азамат жандос ержан ербол бауыржан серик тахир георгий гоша глеб захар илья лев семён семен тимофей фёдор федор ярослав шамиль элвин эльвин эмин "
    private const val WOMEN = " анна аня алла алсу анастасия настя ани ирина ира елена лена екатерина катя мария маша полина ольга оля наталья наташа светлана света татьяна таня юлия юля жанна земфира валерия лолита любовь людмила люся софия софья " +
        "вера вика виктория диана дарья даша ева елизавета лиза зара инна карина клава ксения кристина лариса марина надежда нюша ника нина оксана пелагея рита маргарита роза тина ёлка елка айгерим айгуль асель алия динара жазира карлыгаш мадина салтанат сауле "
    private const val VOWELS = "аеёиоуыэюя"

    /** [artist] after "от". @param spoken with "+" before stressed vowels where they are known, else as it is written. */
    fun of(artist: String, spoken: Boolean): String {
        val words = artist.trim().split(Regex("\\s+"))
        // "A & B", "A, B": two of them are not declined, a wrong ending hurts more than none.
        if (words.isEmpty() || words.size > 3 || artist.any { it in ",&/+" } || words.any { it.equals("и", true) || it.equals("feat", true) }) return artist.trim()
        val first = words[0]
        foreign[first.lowercase()]?.let { said -> return if (spoken) (listOf(said) + words.drop(1)).joinToString(" ") else artist.trim() }
        val low = first.lowercase(); val man = MEN.contains(" $low "); val woman = WOMEN.contains(" $low ")
        if (!man && !woman) return if (words.size == 1 && plainName(low)) decline(first, true) else artist.trim()
        return words.mapIndexed { i, w -> if (i == 0) (if (low in FIXED) w else decline(w, man, i > 0)) else decline(w, man, true) }.joinToString(" ")
    }
    private val FIXED = setOf("алсу", "ани", "тимати", "карлыгаш", "асель", "айгуль", "айгерим", "салтанат", "люси")
    /** Single names of rappers and singers which end like a man's name: Баста, Скриптонит, Моргенштерн. */
    private fun plainName(word: String) = word in setOf("баста", "скриптонит", "моргенштерн", "гуф", "нойз", "элджей", "джизус", "фараон", "хаски", "оксимирон", "кравц", "тимати", "егор", "лоррейн", "акежан", "бьянка", "максим")

    private fun decline(word: String, man: Boolean, family: Boolean = false): String {
        val low = word.lowercase(); val stem = word.dropLast(1); val end = low.last(); val before = low.getOrNull(low.length - 2) ?: ' '
        if (end !in 'а'..'я' && end != 'ё') return word
        if (low == "павел") return word.take(3) + "ла"
        if (low == "пётр") return "Петра"
        if (low == "лев") return "Льва"
        if (low == "любовь") return "Любови"
        // MakSim and other women with a name like a man's are asked for by their first name only.
        return when {
            man && family && (low.endsWith("ский") || low.endsWith("цкий") || low.endsWith("ной")) -> word.dropLast(2) + "ого"
            man && low.endsWith("ий") && family -> word.dropLast(2) + "его"
            !man && family && low.endsWith("ая") -> word.dropLast(2) + "ой"
            !man && family && (low.endsWith("ова") || low.endsWith("ева") || low.endsWith("ёва") || low.endsWith("ина") || low.endsWith("ына")) -> stem + "ой"
            end == 'а' -> stem + (if (before in "гкхжшчщ") "и" else "ы")
            end == 'я' -> stem + "и"
            man && end == 'й' -> stem + "я"
            man && end == 'ь' -> stem + "я"
            end == 'ь' -> if (family) word else stem + "и"
            man && end !in VOWELS -> word + "а"
            else -> word
        }
    }
}
