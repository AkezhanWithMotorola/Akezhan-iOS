package com.lormusic.app

import android.content.Context
import android.net.ConnectivityManager
import androidx.compose.runtime.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.BorderStroke
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.lormusic.app.ui.components.PhysicsSwitch
import androidx.compose.material3.*
import com.lormusic.app.model.Song
import kotlinx.coroutines.channels.Channel
import java.util.Calendar

internal class Achievements private constructor(private val app: Context) {
    companion object {
        @Volatile private var instance: Achievements? = null
        fun of(context: Context): Achievements = instance ?: synchronized(this) {
            instance ?: Achievements(context.applicationContext).also { instance = it }
        }
    }
    val names = listOf("Первый звук","Меломан","Музыкальный архивариус","На повторе","Любимый исполнитель","Машина времени","Музыкальный путешественник","Без границ","Коллекционер","Архивариус","Музыкальный склад","Мой первый плейлист","Куратор","Идеальный порядок","Независимость","Красная сторона","Оранжевая сторона","Двойной агент","Исследователь","Облачный коллекционер","Стекольщик","Стекольный завод","Минималист","Дизайнер","Хамелеон","Олдфаг","Сам себе дизайнер","Двери гнутся","Холодный линукс","Вайбкодер","Кириешки","I don't know what LorMusic is","А где музыка?","Передумал","Кто выключил свет?","Стекло разбилось","Сочный пингвин","Подозрительный пользователь","Зачем тебе вайбкод","Бета-тестер","Охотник за багами","Ветеран LorMusic","У истоков","Создатель")
    val hints = listOf("Прослушать первый трек","Прослушать 100 разных треков","Прослушать 1000 разных треков","Прослушать один трек 5 раз","Послушать 20 разных треков одного исполнителя","Вернуться к треку спустя месяц","Послушать 50 разных исполнителей","Послушать музыку из всех источников","Добавить в избранное 10 треков","Добавить в избранное 100 треков","Собрать 1000 треков в медиатеке","Создать плейлист","Создать 5 плейлистов","Изменить метаданные трека","Послушать локальный трек без интернета","Войти в YouTube Music","Войти в SoundCloud","Войти в оба сервиса","Воспроизвести результат поиска","Собрать треки обоих сервисов в одном плейлисте","Включить Liquid Glass","Выставить мощность стекла на 100%","Отключить декоративные эффекты","Изменить акцентный цвет","Сменить иконку 5 раз","Выбрать иконку «Винил»","Изменить порядок кнопок навигации")
    private val prefs = app.getSharedPreferences("achievements", Context.MODE_PRIVATE)
    var enabled by mutableStateOf(prefs.getBoolean("enabled",false))
        private set
    var unlocked by mutableStateOf(prefs.getStringSet("awards",emptySet()).orEmpty().map { it.toInt() }.toSet())
        private set
    val notifications = Channel<Int>(Channel.UNLIMITED)
    private var searchSelection: String? = null
    fun selectSearchResult(song: Song) {
        searchSelection = if (enabled) song.id else null
    }
    fun enable(value: Boolean) {
        enabled = value
        prefs.edit().putBoolean("enabled",value).apply()
        searchSelection = null
        if (value) installation()
    }
    fun installation() {
        if (!enabled) return
        val installed = app.packageManager.getPackageInfo(app.packageName,0).firstInstallTime
        val yearAgo = Calendar.getInstance().apply { add(Calendar.YEAR,-1) }.timeInMillis
        if (installed in 1 until yearAgo) award(42)
        // First public 1.8.0 beta was published on November 11, 2026.
        if (installed in 1 until 1794355200000L) award(43)
    }
    fun award(id: Int) {
        if (!enabled || id in unlocked) return
        unlocked = unlocked + id
        prefs.edit().putStringSet("awards",unlocked.map { it.toString() }.toSet()).apply()
        notifications.trySend(id)
    }
    /** What was won on another phone of the same person, without a notice for it. */
    fun merge(won: Set<Int>) {
        val all = unlocked + won.filter { it in 1..names.size }; if (all.size == unlocked.size) return
        unlocked = all; prefs.edit().putStringSet("awards", all.map { it.toString() }.toSet()).apply()
    }
    private fun add(key: String, item: String): Int {
        val current = prefs.getStringSet(key,emptySet()).orEmpty()
        if (item in current) return current.size
        val next = current + item
        prefs.edit().putStringSet(key,next).apply()
        return next.size
    }
    fun count(key: String, threshold: Int, id: Int) {
        if (!enabled || id in unlocked) return
        val n = prefs.getInt(key,0) + 1
        prefs.edit().putInt(key,n).apply()
        if (n >= threshold) award(id)
    }
    fun favorite(id: String) {
        if (!enabled) return
        val n = add("favorites",id)
        if (n >= 10) award(9)
        if (n >= 100) award(10)
    }
    fun played(song: Song, playlist: String?) {
        if (!enabled) return
        award(1)
        if (searchSelection == song.id) award(19)
        searchSelection = null
        val last = prefs.getLong("last/"+song.id,0)
        if (last > 0 && last < Calendar.getInstance().apply { add(Calendar.MONTH,-1) }.timeInMillis) award(6)
        prefs.edit().putLong("last/"+song.id,System.currentTimeMillis()).apply()
        count("plays/"+song.id,5,4)
        val n = add("tracks",song.id)
        if (n >= 100) award(2)
        if (n >= 1000) award(3)
        val artist = song.artist.trim().lowercase()
        if (artist.isNotBlank()) {
            if (add("artist/"+artist,song.id) >= 20) award(5)
            if (add("artists",artist) >= 50) award(7)
        }
        val source = when { song.isRemoteYt -> "yt"; song.isRemoteSc -> "sc"; song.isLocal -> "local"; else -> null }
        if (source != null && add("sources",source) == 3) award(8)
        if (song.isLocal) {
            val network = app.getSystemService(ConnectivityManager::class.java)
            val online = network?.getNetworkCapabilities(network.activeNetwork)
                ?.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_VALIDATED) == true
            if (!online) award(15)
        }
        if (song.title.trim().equals("Линукс",true)) award(29)
        if (playlist?.trim().equals("для вайбкода",true)) award(30)
    }
    fun progress(id: Int): Pair<Int,Int>? {
        fun size(key: String) = prefs.getStringSet(key, emptySet()).orEmpty().size
        return when (id) {
            2 -> size("tracks") to 100
            3 -> size("tracks") to 1000
            5 -> (prefs.all.filterKeys { it.startsWith("artist/") }.values
                .maxOfOrNull { (it as? Set<*>)?.size ?: 0 } ?: 0) to 20
            7 -> size("artists") to 50
            9 -> size("favorites") to 10
            10 -> size("favorites") to 100
            13 -> prefs.getInt("playlists", 0) to 5
            25 -> prefs.getInt("icons", 0) to 5
            else -> null
        }
    }
}

internal fun Achievements.notification(id: Int, language: String): String =
    (when (language) {
        "ru" -> "Достижение открыто"
        "kk" -> "Жетістік ашылды"
        "uk" -> "Досягнення відкрито"
        "de" -> "Erfolg freigeschaltet"
        "pl" -> "Osiągnięcie odblokowane"
        else -> "Achievement unlocked"
    }) + " · " + (awardNames[language] ?: names)[id - 1]

private val awardNames = mapOf(
    "en" to "First Sound|Music Lover|Music Archivist|On Repeat|Favorite Artist|Time Machine|Musical Traveler|Without Borders|Collector|Archivist|Music Warehouse|My First Playlist|Curator|Perfect Order|Independence|Red Side|Orange Side|Double Agent|Explorer|Cloud Collector|Glazier|Glass Factory|Minimalist|Designer|Chameleon|Old Timer|My Own Designer|Doors Bend|Cold Linux|Vibe Coder|Kirieshki|I don't know what LorMusic is|Where's the Music?|Changed My Mind|Who Turned Off the Lights?|Broken Glass|Juicy Penguin|Suspicious User|Why Vibe Code?|Beta Tester|Bug Hunter|LorMusic Veteran|From the Start|Creator".split('|'),
    "uk" to "Перший звук|Меломан|Музичний архіваріус|На повторі|Улюблений виконавець|Машина часу|Музичний мандрівник|Без кордонів|Колекціонер|Архіваріус|Музичний склад|Мій перший плейліст|Куратор|Ідеальний порядок|Незалежність|Червоний бік|Помаранчевий бік|Подвійний агент|Дослідник|Хмарний колекціонер|Скляр|Скляний завод|Мінімаліст|Дизайнер|Хамелеон|Старожил|Сам собі дизайнер|Двері гнуться|Холодний Linux|Вайбкодер|Кирієшки|I don't know what LorMusic is|А де музика?|Передумав|Хто вимкнув світло?|Скло розбилося|Соковитий пінгвін|Підозрілий користувач|Навіщо тобі вайбкод?|Бета-тестер|Мисливець на баги|Ветеран LorMusic|Біля витоків|Творець".split('|'),
    "de" to "Erster Klang|Musikfan|Musikarchivar|Auf Repeat|Lieblingsinterpret|Zeitmaschine|Musikreisender|Grenzenlos|Sammler|Archivar|Musiklager|Meine erste Playlist|Kurator|Perfekte Ordnung|Unabhängigkeit|Rote Seite|Orange Seite|Doppelagent|Entdecker|Cloud-Sammler|Glaser|Glasfabrik|Minimalist|Designer|Chamäleon|Alter Hase|Mein eigenes Design|Verbogene Türen|Kaltes Linux|Vibe-Coder|Kirijeschki|I don't know what LorMusic is|Wo ist die Musik?|Umgedacht|Wer hat das Licht ausgemacht?|Glasscherben|Saftiger Pinguin|Verdächtiger Nutzer|Warum Vibe Coding?|Betatester|Bugjäger|LorMusic-Veteran|Von Anfang an|Schöpfer".split('|'),
    "pl" to "Pierwszy dźwięk|Meloman|Archiwista muzyczny|Na okrągło|Ulubiony wykonawca|Wehikuł czasu|Muzyczny podróżnik|Bez granic|Kolekcjoner|Archiwista|Magazyn muzyki|Moja pierwsza playlista|Kurator|Idealny porządek|Niezależność|Czerwona strona|Pomarańczowa strona|Podwójny agent|Odkrywca|Kolekcjoner w chmurze|Szklarz|Huta szkła|Minimalista|Projektant|Kameleon|Stary wyjadacz|Własny projekt|Drzwi się wyginają|Zimny Linux|Vibe Coder|Kirieszki|I don't know what LorMusic is|Gdzie jest muzyka?|Zmiana zdania|Kto zgasił światło?|Rozbite szkło|Soczysty pingwin|Podejrzany użytkownik|Po co ci vibe coding?|Beta tester|Łowca błędów|Weteran LorMusic|Od początku|Twórca".split('|')
)

private val awardHints = mapOf(
    "en" to "Listen to your first track|Listen to 100 different tracks|Listen to 1000 different tracks|Listen to one track 5 times|Listen to 20 tracks by one artist|Return to a track after a month|Listen to 50 different artists|Listen to music from all sources|Favorite 10 tracks|Favorite 100 tracks|Collect 1000 library tracks|Create a playlist|Create 5 playlists|Edit track metadata|Listen to a local track offline|Sign in to YouTube Music|Sign in to SoundCloud|Sign in to both services|Play a search result|Put tracks from both services in one playlist|Enable Liquid Glass|Set glass strength to 100%|Disable decorative effects|Change the accent color|Change the app icon 5 times|Choose the Vinyl icon|Reorder the navigation buttons".split('|'),
    "uk" to "Прослухати перший трек|Прослухати 100 різних треків|Прослухати 1000 різних треків|Прослухати один трек 5 разів|Прослухати 20 треків одного виконавця|Повернутися до треку через місяць|Послухати 50 різних виконавців|Послухати музику з усіх джерел|Додати до обраного 10 треків|Додати до обраного 100 треків|Зібрати 1000 треків у медіатеці|Створити плейліст|Створити 5 плейлістів|Змінити метадані треку|Прослухати локальний трек без інтернету|Увійти в YouTube Music|Увійти в SoundCloud|Увійти в обидва сервіси|Відтворити результат пошуку|Зібрати треки обох сервісів в одному плейлісті|Увімкнути Liquid Glass|Встановити силу скла на 100%|Вимкнути декоративні ефекти|Змінити акцентний колір|Змінити іконку 5 разів|Вибрати іконку «Вініл»|Змінити порядок кнопок навігації".split('|'),
    "de" to "Höre deinen ersten Titel|Höre 100 unterschiedliche Titel|Höre 1000 unterschiedliche Titel|Höre einen Titel fünfmal|Höre 20 Titel eines Interpreten|Kehre nach einem Monat zu einem Titel zurück|Höre 50 verschiedene Interpreten|Höre Musik aus allen Quellen|Markiere 10 Titel als Favoriten|Markiere 100 Titel als Favoriten|Sammle 1000 Titel in der Mediathek|Erstelle eine Playlist|Erstelle 5 Playlists|Bearbeite Titelmetadaten|Höre einen lokalen Titel offline|Melde dich bei YouTube Music an|Melde dich bei SoundCloud an|Melde dich bei beiden Diensten an|Spiele ein Suchergebnis ab|Sammle Titel beider Dienste in einer Playlist|Aktiviere Liquid Glass|Stelle die Glasstärke auf 100 %|Deaktiviere Dekorationseffekte|Ändere die Akzentfarbe|Ändere das App-Symbol fünfmal|Wähle das Symbol „Vinyl“|Ordne die Navigationsschaltflächen neu".split('|'),
    "pl" to "Posłuchaj pierwszego utworu|Posłuchaj 100 różnych utworów|Posłuchaj 1000 różnych utworów|Posłuchaj jednego utworu 5 razy|Posłuchaj 20 utworów jednego wykonawcy|Wróć do utworu po miesiącu|Posłuchaj 50 różnych wykonawców|Posłuchaj muzyki ze wszystkich źródeł|Dodaj 10 utworów do ulubionych|Dodaj 100 utworów do ulubionych|Zbierz 1000 utworów w bibliotece|Utwórz playlistę|Utwórz 5 playlist|Edytuj metadane utworu|Posłuchaj lokalnego utworu offline|Zaloguj się do YouTube Music|Zaloguj się do SoundCloud|Zaloguj się do obu serwisów|Odtwórz wynik wyszukiwania|Zbierz utwory z obu serwisów na jednej playliście|Włącz Liquid Glass|Ustaw siłę szkła na 100%|Wyłącz efekty dekoracyjne|Zmień kolor akcentu|Zmień ikonę 5 razy|Wybierz ikonę „Winyl”|Zmień kolejność przycisków nawigacji".split('|')
)

@Composable
internal fun AchievementSettings(store: Achievements, language: String) {
    val names = awardNames[language] ?: store.names
    val hints = awardHints[language] ?: store.hints
    val shapes = RoundedCornerShape(20.dp)
    val colors = MaterialTheme.colorScheme
    val visibleIds = (1..44).filterNot { it in setOf(40, 41, 44) }
    val sections = listOf(
        Triple(beta190Text("Прослушивание", "Listening", "Прослуховування", "Hören", "Słuchanie"), beta190Text("Прослушивание музыки", "Listening to music", "Прослуховування музики", "Musik hören", "Słuchanie muzyki"), 1..8),
        Triple(beta190Text("Медиатека", "Library", "Медіатека", "Mediathek", "Biblioteka"), beta190Text("Медиатека", "Library", "Медіатека", "Mediathek", "Biblioteka"), 9..15),
        Triple(beta190Text("Сервисы", "Services", "Сервіси", "Dienste", "Serwisy"), beta190Text("Музыкальные сервисы", "Music services", "Музичні сервіси", "Musikdienste", "Serwisy muzyczne"), 16..20),
        Triple(beta190Text("Кастомизация", "Customization", "Персоналізація", "Personalisierung", "Personalizacja"), beta190Text("Кастомизация", "Customization", "Персоналізація", "Personalisierung", "Personalizacja"), 21..27),
        Triple(beta190Text("Секретные", "Secret", "Секретні", "Geheim", "Sekretne"), beta190Text("Секретные достижения", "Secret achievements", "Секретні досягнення", "Geheime Erfolge", "Sekretne osiągnięcia"), 28..39),
        Triple(beta190Text("Эксклюзивные", "Exclusive", "Ексклюзивні", "Exklusiv", "Ekskluzywne"), beta190Text("Эксклюзивные достижения", "Exclusive achievements", "Ексклюзивні досягнення", "Exklusive Erfolge", "Ekskluzywne osiągnięcia"), 42..43),
    )
    var expanded by androidx.compose.runtime.saveable.rememberSaveable { mutableIntStateOf(0) }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Surface(shape = shapes, color = colors.surfaceContainerLow) {
            ListItem(
                colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                headlineContent = { Text(beta190Text("Достижения", "Achievements", "Досягнення", "Erfolge", "Osiągnięcia")) },
                supportingContent = { Text(beta190Text("Собирать награды за активность в приложении", "Earn awards for activity in the app", "Збирати нагороди за активність у застосунку", "Sammle Erfolge für deine Aktivität", "Zdobywaj nagrody za aktywność w aplikacji")) },
                leadingContent = { AwardBadge(Icons.Filled.EmojiEvents, true) },
                trailingContent = { PhysicsSwitch(store.enabled, store::enable) }
            )
        }
        if (store.enabled) {
            val earned = visibleIds.count { it in store.unlocked }
            val ratio = earned.toFloat() / visibleIds.size
            Surface(shape = shapes, color = colors.surfaceContainerLow) {
                Row(Modifier.fillMaxWidth().padding(vertical = 16.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) { Text("$earned", style = MaterialTheme.typography.titleLarge); Text(beta190Text("Получено", "Earned", "Отримано", "Erreicht", "Zdobyte")) }
                    Column(horizontalAlignment = Alignment.CenterHorizontally) { Text("${visibleIds.size}", style = MaterialTheme.typography.titleLarge); Text(beta190Text("Всего", "Total", "Усього", "Gesamt", "Łącznie")) }
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            CircularProgressIndicator(progress = { ratio }, modifier = Modifier.size(23.dp), strokeWidth = 3.dp)
                            Text("${(ratio * 100).toInt()}%", style = MaterialTheme.typography.titleLarge)
                        }
                        Text(beta190Text("Прогресс", "Progress", "Прогрес", "Fortschritt", "Postęp"))
                    }
                }
            }
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                sections.forEachIndexed { i, section ->
                    FilterChip(selected = expanded == i, onClick = { expanded = i }, label = { Text(section.first) })
                }
            }
            val icons = listOf(Icons.Filled.MusicNote, Icons.Filled.Layers, Icons.Filled.Cloud, Icons.Filled.Palette, Icons.Filled.Flag, Icons.Filled.EmojiEvents)
            sections.forEachIndexed { index, section ->
                Surface(onClick = { expanded = if (expanded == index) -1 else index }, shape = shapes, color = colors.surfaceContainerLow) {
                    ListItem(
                        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                        headlineContent = { Text(section.second) },
                        leadingContent = { Icon(icons[index], null) },
                        trailingContent = { Icon(if (expanded == index) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore, null) }
                    )
                }
                if (expanded == index) section.third.forEach { id ->
                    val done = id in store.unlocked
                    val hidden = !done && id in 28..39
                    val progress = if (done || hidden) null else store.progress(id)
                    Surface(shape = shapes, color = if (done) colors.primaryContainer.copy(alpha = .34f) else colors.surfaceContainerLow,
                        border = if (done) BorderStroke(1.dp, colors.primary.copy(alpha = .65f)) else null) {
                        ListItem(
                            colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                            headlineContent = { Text(if (hidden) beta190Text("Секретное достижение", "Secret achievement", "Секретне досягнення", "Geheimer Erfolg", "Sekretne osiągnięcie") else names[id - 1]) },
                            supportingContent = { Text(hints.getOrNull(id - 1) ?: when (id) {
                                42 -> beta190Text("Пользоваться приложением больше года", "Use the app for more than a year", "Користуватися застосунком понад рік", "Nutze die App länger als ein Jahr", "Używaj aplikacji przez ponad rok")
                                43 -> beta190Text("Пользоваться LorMusic до версии 1.8.0", "Use LorMusic before version 1.8.0", "Користуватися LorMusic до версії 1.8.0", "Nutze LorMusic vor Version 1.8.0", "Używaj LorMusic przed wersją 1.8.0")
                                else -> if (done) beta190Text("Открыто", "Unlocked", "Відкрито", "Freigeschaltet", "Odblokowane") else beta190Text("Условие скрыто", "Requirement hidden", "Умову приховано", "Bedingung verborgen", "Warunek ukryty")
                            }) },
                            leadingContent = { AwardBadge(if (hidden) Icons.Filled.Lock else icons[index], done) },
                            trailingContent = {
                                if (done) Icon(Icons.Filled.CheckCircle, beta190Text("Получено", "Earned", "Отримано", "Erreicht", "Zdobyte"), tint = colors.primary)
                                else if (progress != null) {
                                    val (current, target) = progress
                                    Column(Modifier.width(72.dp), horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(5.dp)) {
                                        Text("$current / $target", style = MaterialTheme.typography.labelSmall)
                                        LinearProgressIndicator(progress = { (current.toFloat()/target).coerceIn(0f,1f) }, modifier = Modifier.fillMaxWidth())
                                    }
                                } else Icon(Icons.Filled.Lock, beta190Text("Закрыто", "Locked", "Заблоковано", "Gesperrt", "Zablokowane"), tint = colors.onSurfaceVariant)
                            }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun AwardBadge(icon: androidx.compose.ui.graphics.vector.ImageVector, highlighted: Boolean) {
    val colors = MaterialTheme.colorScheme
    Surface(shape = RoundedCornerShape(14.dp), color = if (highlighted) colors.primaryContainer else colors.surfaceContainerHighest) {
        Box(Modifier.size(38.dp), contentAlignment = Alignment.Center) {
            Icon(icon, null, tint = if (highlighted) colors.onPrimaryContainer else colors.onSurfaceVariant)
        }
    }
}
