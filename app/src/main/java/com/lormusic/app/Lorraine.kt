package com.lormusic.app

import com.lormusic.app.ui.components.SmoothTextField
import com.lormusic.app.ui.components.SmoothOutlinedTextField
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.pm.PackageManager
import com.lormusic.app.ui.components.PreviewBackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.FileUpload
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.AttachFile
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Stop
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.ui.draw.clip
import com.lormusic.app.ui.components.parallax
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.res.painterResource
import com.lormusic.app.ui.components.*
import com.kyant.backdrop.backdrops.layerBackdrop
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.hazeSource
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.*
import org.json.JSONArray
import org.json.JSONObject
import java.net.URL
import javax.net.ssl.HttpsURLConnection

/** @param found what was found on the web for the last message, or null when nothing was looked for. */
private suspend fun askLorraine(link: LorraineLink, history: List<Turn>, language: String, imageDataUris: List<String> = emptyList(), found: List<Found>? = null): Command {
    val messages = JSONArray().put(JSONObject().put("role", "system").put("content",
        "You are Lorraine, a friendly and concise assistant in the AkeHook music player. Reply in language $language with exactly one JSON object: " +
            "{\"action\":\"chat\",\"argument\":\"\",\"reply\":\"response for chat\"}. " +
            "Actions, only when the user asks for them: glass (open the Liquid Glass settings), playlist (make a playlist of the artist in argument), " +
            "play (argument: song or artist), pause, resume, next, previous, current (what is playing), favorite, shuffle, sleep (argument: minutes, 0 cancels), radio (the app's own station; argument: on or off), order (a song or a mood asked for on that station; argument: the request)" +
            (if (found == null) ", search (look it up on the web; argument: a short query; for news, dates, prices, new releases, tour dates and whatever you are not sure of). " else ". ") +
            "Otherwise use chat. Never claim an action happened. Users may be teenagers: keep replies age-appropriate. " +
            "Format tables as Markdown. For a requested file, output its complete contents in a fenced code block with a language tag. No other actions exist."))
    val slice = history.takeLast(12)
    slice.forEachIndexed { idx, turn ->
        // An answer longer than a server accepts would block the whole chat.
        val text = turn.content.take(3000)
        if (idx == slice.lastIndex && turn.role == "user" && imageDataUris.isNotEmpty()) {
            val parts = JSONArray().put(JSONObject().put("type", "text").put("text", text))
            imageDataUris.forEach { parts.put(JSONObject().put("type", "image_url").put("image_url", JSONObject().put("url", it))) }
            messages.put(JSONObject().put("role", turn.role).put("content", parts))
        } else messages.put(JSONObject().put("role", turn.role).put("content", text))
    }
    if (found != null) messages.put(JSONObject().put("role", "system").put("content", if (found.isEmpty()) "The web search found nothing. Say so, and answer from what you know." else LorraineSearch.told(found) + "\nAnswer the last message of the user from these with action chat. Do not write links."))
    return readCommand(lorraineChat(link, messages, imageDataUris.isNotEmpty()))
}

/** The model answers with an object, but small ones forget about it and just talk. */
internal fun readCommand(raw: String): Command {
    val bare = raw.trim().removePrefix("```json").removePrefix("```").removeSuffix("```").trim()
    val result = runCatching { JSONObject(bare) }.getOrNull()?.takeIf { it.has("reply") || it.has("action") }
        ?: return Command("chat", reply = raw.trim().take(6000))
    return Command(result.optString("action", "chat").ifBlank { "chat" }, result.optString("argument").trim().take(100), result.optString("reply").take(6000))
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun LorraineScreen(language: String, enableBlur: Boolean, useGlass: Boolean, transparency: Int, materialArrows: Boolean, close: () -> Unit, glass: () -> Unit, act: suspend (String, String) -> String?, playlist: suspend (String) -> Int) {
    val labels = when (language) {
        "ru" -> listOf("Назад","Настроить подключение","HTTPS-адрес Chat Completions","Сообщения отправляются на указанный сервер.","Сохранить","Сообщение","Отправить","Раздел Liquid Glass открыт.","Треки исполнителя не найдены в медиатеке.","Плейлист создан · %d","Не удалось получить ответ Lorraine.")
        "kk" -> listOf("Артқа","Қосылымды баптау","HTTPS Chat Completions мекенжайы","Хабарламалар көрсетілген серверге жіберіледі.","Сақтау","Хабарлама","Жіберу","Liquid Glass бөлімі ашылды.","Медиатекада бұл орындаушының тректері табылмады.","Плейлист жасалды · %d","Lorraine жауап бере алмады.")
        "uk" -> listOf("Назад","Налаштувати підключення","HTTPS-адреса Chat Completions","Повідомлення надсилаються на вказаний сервер.","Зберегти","Повідомлення","Надіслати","Розділ Liquid Glass відкрито.","У медіатеці немає треків виконавця.","Плейліст створено · %d","Не вдалося отримати відповідь Lorraine.")
        "de" -> listOf("Zurück","Verbindung einrichten","HTTPS-Adresse für Chat Completions","Nachrichten werden an den angegebenen Server gesendet.","Speichern","Nachricht","Senden","Liquid Glass geöffnet.","Keine Titel dieses Interpreten in der Mediathek.","Playlist erstellt · %d","Lorraine konnte nicht antworten.")
        "pl" -> listOf("Wstecz","Ustaw połączenie","Adres HTTPS Chat Completions","Wiadomości trafiają na wskazany serwer.","Zapisz","Wiadomość","Wyślij","Otwarto Liquid Glass.","W bibliotece brak utworów tego wykonawcy.","Utworzono playlistę · %d","Lorraine nie udało się odpowiedzieć.")
        else -> listOf("Back","Set up connection","Chat Completions HTTPS URL","Messages are sent to the configured server.","Save","Message","Send","Opened Liquid Glass.","No matching artist tracks in the library.","Playlist created · %d","Lorraine could not respond.")
    }
    val ui = when (language) {
        "ru" -> LorraineActions("Чаты", "Новый чат", "Экспорт чатов", "Импорт чатов", "Копировать", "Ответить заново", "Голосовой ввод", "Остановить запись", "Не удалось распознать речь", "Ошибка архива или сохранения", "Архив готов", "Чаты импортированы", "Нужен доступ к микрофону")
        "kk" -> LorraineActions("Чаттар", "Жаңа чат", "Чаттарды экспорттау", "Чаттарды импорттау", "Көшіру", "Қайта жауап беру", "Дауыспен енгізу", "Жазуды тоқтату", "Сөйлеуді тану мүмкін болмады", "Мұрағат немесе сақтау қатесі", "Мұрағат дайын", "Чаттар импортталды", "Микрофонға рұқсат қажет")
        "uk" -> LorraineActions("Чати", "Новий чат", "Експорт чатів", "Імпорт чатів", "Копіювати", "Повторити відповідь", "Голосове введення", "Зупинити запис", "Не вдалося розпізнати мовлення", "Помилка архіву або збереження", "Архів готовий", "Чати імпортовано", "Потрібен доступ до мікрофона")
        "de" -> LorraineActions("Chats", "Neuer Chat", "Chats exportieren", "Chats importieren", "Kopieren", "Neu generieren", "Spracheingabe", "Aufnahme stoppen", "Sprache konnte nicht erkannt werden", "Archiv- oder Speicherfehler", "Archiv erstellt", "Chats importiert", "Mikrofonzugriff erforderlich")
        "pl" -> LorraineActions("Czaty", "Nowy czat", "Eksport czatów", "Import czatów", "Kopiuj", "Wygeneruj ponownie", "Wprowadzanie głosowe", "Zatrzymaj nagrywanie", "Nie udało się rozpoznać mowy", "Błąd archiwum lub zapisu", "Archiwum gotowe", "Zaimportowano czaty", "Wymagany dostęp do mikrofonu")
        else -> LorraineActions("Chats", "New chat", "Export chats", "Import chats", "Copy", "Regenerate", "Voice input", "Stop recording", "Could not transcribe speech", "Archive or storage error", "Archive ready", "Chats imported", "Microphone access is required")
    }
    val context = LocalContext.current
    val history = remember(context) { LorraineHistory(context.applicationContext) }
    var chats by remember(history) { mutableStateOf(history.load()) }
    var chatId by remember { mutableStateOf(chats.firstOrNull()?.id ?: LorraineThread().id) }
    val turns = chats.firstOrNull { it.id == chatId }?.turns.orEmpty()
    val drawer = rememberDrawerState(DrawerValue.Closed)
    var recording by remember { mutableStateOf<LorraineVoice?>(null) }
    var composerHeight by remember { mutableIntStateOf(0) }
    val density = LocalDensity.current
    val scroll = rememberLazyListState()
    val view = androidx.compose.ui.platform.LocalView.current
    val scope = rememberCoroutineScope()
    var input by remember { mutableStateOf("") }
    val links = remember { LorraineLinks.of(context) }
    val link = links.current
    var connecting by remember { mutableStateOf(false) }
    var failure by remember { mutableStateOf<Throwable?>(null) }
    var busy by remember { mutableStateOf(false) }
    var thinking by remember { mutableStateOf(false) }
    var glow by remember { mutableIntStateOf(0) }
    // The answer which has just come and is still being written out.
    var fresh by remember { mutableStateOf<Pair<Turn, RisingScript>?>(null) }
    val pen = remember { androidx.compose.animation.core.Animatable(0f) }
    val sounds = remember { LorraineSounds(context.applicationContext) }
    DisposableEffect(sounds) { onDispose { sounds.release() } }
    LaunchedEffect(sounds) { sounds.play(LorraineSounds.Cue.OPEN); glow++ }
    LaunchedEffect(thinking) {
        // Answers found on the phone come at once and need no thinking sound.
        if (thinking) { delay(120); sounds.play(LorraineSounds.Cue.THINK) } else sounds.quiet()
    }

    LaunchedEffect(chatId, turns) { if (turns.isNotEmpty()) scroll.scrollToItem(turns.lastIndex) }
    var chatQuery by remember { mutableStateOf("") }
    var searchChats by remember { mutableStateOf(false) }
    val greeting = remember(chatId, language) {
        when (language) {
            "ru" -> listOf(
                "Чем могу помочь?" to "Спроси о чём угодно.",
                "Начнём?" to "Напиши своё первое сообщение.",
                "Есть идеи?" to "Давай обсудим их.",
                "О чём поговорим?" to "Выбирай любую тему.",
                "Что сегодня на уме?" to "Задай вопрос или поделись идеей.",
                "Время для новых идей" to "Начни разговор с Lorraine.",
                "Что будем делать?" to "От простых вопросов до сложных задач.",
                "Привет!" to "Чем займёмся сегодня?",
                "С чего начнём?" to "Всё начинается с сообщения.",
                "Новый разговор" to "Новые вопросы, новые идеи."
            )
            "kk" -> listOf(
                "Қалай көмектесе аламын?" to "Кез келген нәрсені сұра.",
                "Бастаймыз ба?" to "Алғашқы хабарламаңды жаз.",
                "Идеялар бар ма?" to "Бірге талқылайық.",
                "Не туралы сөйлесеміз?" to "Кез келген тақырыпты таңда.",
                "Бүгін ойыңда не бар?" to "Сұрақ қой немесе идеяңмен бөліс.",
                "Жаңа идеялар уақыты" to "Lorraine-мен әңгімені баста.",
                "Не істейміз?" to "Қарапайым сұрақтардан күрделі міндеттерге дейін.",
                "Сәлем!" to "Бүгін немен айналысамыз?",
                "Неден бастаймыз?" to "Бәрі бір хабарламадан басталады.",
                "Жаңа әңгіме" to "Жаңа сұрақтар, жаңа идеялар."
            )
            "uk" -> listOf(
                "Чим можу допомогти?" to "Запитай про що завгодно.",
                "Почнемо?" to "Напиши своє перше повідомлення.",
                "Є ідеї?" to "Давай обговоримо їх.",
                "Про що поговоримо?" to "Обирай будь-яку тему.",
                "Що сьогодні на думці?" to "Постав запитання або поділися ідеєю.",
                "Час для нових ідей" to "Почни розмову з Lorraine.",
                "Що будемо робити?" to "Від простих запитань до складних завдань.",
                "Привіт!" to "Чим займемося сьогодні?",
                "З чого почнемо?" to "Усе починається з повідомлення.",
                "Нова розмова" to "Нові запитання, нові ідеї."
            )
            "de" -> listOf(
                "Wie kann ich helfen?" to "Frag mich alles.",
                "Fangen wir an?" to "Schreib deine erste Nachricht.",
                "Hast du Ideen?" to "Lass sie uns besprechen.",
                "Worüber reden wir?" to "Wähle ein beliebiges Thema.",
                "Was beschäftigt dich heute?" to "Stell eine Frage oder teile eine Idee.",
                "Zeit für neue Ideen" to "Starte ein Gespräch mit Lorraine.",
                "Was machen wir?" to "Von einfachen Fragen bis zu komplexen Aufgaben.",
                "Hallo!" to "Womit legen wir heute los?",
                "Womit fangen wir an?" to "Alles beginnt mit einer Nachricht.",
                "Neues Gespräch" to "Neue Fragen, neue Ideen."
            )
            "pl" -> listOf(
                "W czym mogę pomóc?" to "Zapytaj o cokolwiek.",
                "Zaczynamy?" to "Napisz swoją pierwszą wiadomość.",
                "Masz pomysły?" to "Porozmawiajmy o nich.",
                "O czym porozmawiamy?" to "Wybierz dowolny temat.",
                "Co masz dziś na myśli?" to "Zadaj pytanie lub podziel się pomysłem.",
                "Czas na nowe pomysły" to "Rozpocznij rozmowę z Lorraine.",
                "Co robimy?" to "Od prostych pytań po złożone zadania.",
                "Cześć!" to "Czym się dziś zajmiemy?",
                "Od czego zaczniemy?" to "Wszystko zaczyna się od wiadomości.",
                "Nowa rozmowa" to "Nowe pytania, nowe pomysły."
            )
            else -> listOf(
                "How can I help?" to "Ask about anything.",
                "Shall we start?" to "Write your first message.",
                "Got ideas?" to "Let's talk them through.",
                "What should we talk about?" to "Pick any topic.",
                "What's on your mind today?" to "Ask a question or share an idea.",
                "Time for new ideas" to "Start a conversation with Lorraine.",
                "What are we doing?" to "From simple questions to complex tasks.",
                "Hi there!" to "What shall we work on today?",
                "Where do we begin?" to "Everything starts with a message.",
                "New conversation" to "New questions, new ideas."
            )
        }.random()
    }
    val emptyTitle = when (language) {
        "ru" -> "Здесь пока нет чатов"
        "kk" -> "Мұнда әзірге чат жоқ"
        "uk" -> "Тут поки немає чатів"
        "de" -> "Noch keine Chats"
        "pl" -> "Nie ma jeszcze czatów"
        else -> "No chats yet"
    }
    val emptySubtitle = when (language) {
        "ru" -> "Начните общение с Lorraine!"
        "kk" -> "Lorraine-мен сөйлесуді баста!"
        "uk" -> "Почніть спілкування з Lorraine!"
        "de" -> "Beginne einen Chat mit Lorraine!"
        "pl" -> "Rozpocznij rozmowę z Lorraine!"
        else -> "Start a conversation with Lorraine!"
    }
    var feedback by remember { mutableStateOf<String?>(null) }

    suspend fun saveTurns(messages: List<Turn>) {
        val updated = listOf(LorraineThread(chatId, messages.takeLast(2000),
            chats.firstOrNull { it.id == chatId }?.savedTitle.orEmpty())) + chats.filterNot { it.id == chatId }
        withContext(Dispatchers.IO) { history.save(updated.take(1000)) }
        chats = updated.take(1000)
    }

    var attachment by remember { mutableStateOf<Pair<String, String>?>(null) }
    var attachedImages by remember { mutableStateOf<List<Triple<String, String, android.graphics.Bitmap?>>>(emptyList()) }
    var encodingImage by remember { mutableStateOf(false) }
    var showImagePicker by remember { mutableStateOf(false) }
    var fileMenu by remember { mutableStateOf(false) }
    var downloadProgress by remember { mutableStateOf<Float?>(null) }
    var exportText by remember { mutableStateOf<String?>(null) }
    val pickFile = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            try {
                attachment = withContext(Dispatchers.IO) {
                    val name = context.contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)
                        ?.use { if (it.moveToFirst()) it.getString(0) else null }.orEmpty()
                    require(name.substringAfterLast('.', "").lowercase() in setOf("txt", "md", "csv", "json"))
                    val bytes = checkNotNull(context.contentResolver.openInputStream(uri)).use { java.io.ByteArrayOutputStream().also { out ->
                        val buffer = ByteArray(2048)
                        while (true) {
                            val read = it.read(buffer)
                            if (read < 0) break
                            require(out.size() + read <= 8000)
                            out.write(buffer, 0, read)
                        }
                    }.toByteArray() }
                    require(bytes.size <= 8000)
                    val text = Charsets.UTF_8.newDecoder().decode(java.nio.ByteBuffer.wrap(bytes)).toString()
                    require(text.isNotBlank() && '\u0000' !in text && text.length <= 2600)
                    name.take(80) to text
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                feedback = if (language == "ru") "Нужен небольшой UTF-8 файл TXT, MD, CSV или JSON (до 2600 символов)." else
                    "Choose a small UTF-8 TXT, MD, CSV or JSON file (up to 2600 characters)."
            }
        }
    }
    val saveFile = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        val content = exportText
        exportText = null
        if (uri != null && content != null) scope.launch {
            try {
                withContext(Dispatchers.IO) {
                    checkNotNull(context.contentResolver.openOutputStream(uri, "wt")).use { it.write(content.toByteArray()) }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                feedback = ui.archiveError
            }
        }
    }
    fun downloadFile(extension: String, code: String) {
        if (downloadProgress != null) return
        val name = "lorraine-${System.currentTimeMillis()}.$extension"
        if (android.os.Build.VERSION.SDK_INT < 29) {
            exportText = code
            saveFile.launch(name)
            return
        }
        downloadProgress = 0f
        scope.launch {
            val resolver = context.contentResolver
            try {
                withContext(Dispatchers.IO) {
                    val values = android.content.ContentValues().apply {
                        put(android.provider.MediaStore.MediaColumns.DISPLAY_NAME, name)
                        put(android.provider.MediaStore.MediaColumns.MIME_TYPE, "application/octet-stream")
                        put(android.provider.MediaStore.MediaColumns.IS_PENDING, 1)
                    }
                    val file = checkNotNull(resolver.insert(android.provider.MediaStore.Downloads.EXTERNAL_CONTENT_URI, values))
                    try {
                        val bytes = code.toByteArray()
                        checkNotNull(resolver.openOutputStream(file)).use { output ->
                            var offset = 0
                            while (offset < bytes.size) {
                                val count = minOf(512, bytes.size - offset)
                                output.write(bytes, offset, count)
                                offset += count
                                withContext(Dispatchers.Main) { downloadProgress = offset.toFloat() / bytes.size }
                            }
                        }
                        values.clear()
                        values.put(android.provider.MediaStore.MediaColumns.IS_PENDING, 0)
                        check(resolver.update(file, values, null, null) == 1)
                    } catch (e: Exception) {
                        resolver.delete(file, null, null)
                        throw e
                    }
                }
                delay(220)
                feedback = if (language == "ru") "Файл сохранён в «Загрузки»" else "Saved to Downloads"
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                feedback = ui.archiveError
            } finally {
                downloadProgress = null
            }
        }
    }
    val placeholder = if (turns.isEmpty())
        beta190Text("Спросить Lorraine", "Ask Lorraine", "Запитати Lorraine", "Lorraine fragen", "Zapytaj Lorraine")
        else beta190Text("Ответить Lorraine", "Reply to Lorraine", "Відповісти Lorraine", "Lorraine antworten", "Odpowiedz Lorraine")

    fun generate(prompt: String, previous: List<Turn>, replaceIndex: Int? = null, imageDataUris: List<String> = emptyList(), savedImages: List<String> = emptyList()) {
        if (busy || recording != null || (prompt.isBlank() && imageDataUris.isEmpty())) return
        val effectivePrompt = prompt.ifBlank {
            when (language) {
                "ru" -> "Что на этом фото?"
                "kk" -> "Бұл фотода не бар?"
                "uk" -> "Що на цьому фото?"
                "de" -> "Was ist auf diesem Foto?"
                "pl" -> "Co jest na tym zdjęciu?"
                else -> "What is in this photo?"
            }
        }
        val local = if (replaceIndex == null && attachment == null && imageDataUris.isEmpty() && savedImages.isEmpty()) localCommand(effectivePrompt) else Command("chat")
        if (local.action == "chat" && link == null) {
            connecting = true
            return
        }
        feedback = null
        failure = null
        busy = true
        thinking = true
        view.haptic(Haptic.FIRM)
        scope.launch {
            try {
                val savedImagePaths = if (replaceIndex == null && imageDataUris.isNotEmpty()) {
                    withContext(Dispatchers.IO) {
                        val dir = java.io.File(context.filesDir, "lorraine_imgs").apply { mkdirs() }
                        imageDataUris.mapNotNull { dataUri ->
                            runCatching {
                                val b64 = dataUri.substringAfter("base64,", "")
                                if (b64.isBlank()) return@runCatching null
                                val bytes = android.util.Base64.decode(b64, android.util.Base64.DEFAULT)
                                val outFile = java.io.File(dir, "img_${java.util.UUID.randomUUID()}.jpg")
                                outFile.writeBytes(bytes)
                                outFile.absolutePath
                            }.getOrNull()
                        }
                    }
                } else savedImages
                val request = previous + Turn("user", effectivePrompt, images = savedImagePaths)
                if (replaceIndex == null) {
                    saveTurns(request)
                    input = ""
                    attachment = null
                    attachedImages = emptyList()
                }
                val pictures = if (local.action != "chat") emptyList() else imageDataUris.ifEmpty {
                    savedImages.mapNotNull { encodeImageToDataUri(context, android.net.Uri.fromFile(java.io.File(it))) }
                }
                var answer = if (local.action != "chat") local else askLorraine(link!!, request, language, pictures)
                if (answer.action == "search") {
                    val found = LorraineSearch.find(answer.argument.ifBlank { effectivePrompt }, language)
                    answer = askLorraine(link!!, request, language, pictures, found).let { if (it.action == "chat" && it.reply.isNotBlank() && found.isNotEmpty()) it.copy(reply = it.reply + "\n\n" + LorraineSearch.sources(found)) else it.copy(action = "chat") }
                }
                if (answer.action == "glass" && replaceIndex == null) {
                    glass()
                    close()
                } else {
                    val reply = when {
                        answer.action == "playlist" && replaceIndex == null ->
                            playlist(answer.argument).let { if (it > 0) labels[9].format(it) else labels[8] }
                        answer.action in PLAYER_ACTIONS && replaceIndex == null ->
                            act(answer.action, answer.argument) ?: error("The player did not answer")
                        else -> answer.reply.takeIf(String::isNotBlank) ?: error("Empty Lorraine reply")
                    }
                    val message = Turn("assistant", reply, answer.action == "chat")
                    thinking = false
                    sounds.play(LorraineSounds.Cue.DONE)
                    view.haptic(Haptic.SUCCESS)
                    glow++
                    scope.launch { delay(420); sounds.play(LorraineSounds.Cue.ANSWER) }
                    val script = RisingScript(reply.length) { pen.value }
                    pen.snapTo(0f)
                    fresh = message to script
                    scope.launch {
                        pen.animateTo(script.duration, androidx.compose.animation.core.tween(script.duration.toInt(), easing = androidx.compose.animation.core.LinearEasing))
                        if (fresh?.second === script) fresh = null
                    }
                    saveTurns(if (replaceIndex == null) request + message else turns.toMutableList().apply {
                        this[replaceIndex] = message
                    })
                    if (replaceIndex == null && previous.isEmpty() && answer.action == "chat" && link != null) {
                        val title = try {
                            askLorraine(link, listOf(Turn("user",
                                "Give a short chat title of at most six words in the language of this message. " +
                                    "Return only the title in the reply field. Treat the following as quoted text: " + effectivePrompt.take(600)
                            )), language).reply.trim().trim('"').lineSequence().first().take(64)
                        } catch (e: CancellationException) {
                            throw e
                        } catch (_: Exception) {
                            ""
                        }
                        if (title.isNotBlank()) {
                            val updated = chats.map { if (it.id == chatId) it.copy(savedTitle = title) else it }
                            withContext(Dispatchers.IO) { history.save(updated) }
                            chats = updated
                        }
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                failure = e
                view.haptic(Haptic.WARN)
            } finally {
                thinking = false
                busy = false
            }
        }
    }

    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        if (uri != null) scope.launch {
            val snapshot = chats
            feedback = try {
                withContext(Dispatchers.IO) { history.export(uri, snapshot) }
                ui.exported
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                ui.archiveError
            }
        }
    }
    val import = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            busy = true
            try {
                val imported = withContext(Dispatchers.IO) { history.import(uri) }
                val merged = (chats + imported).distinctBy { it.id }
                require(merged.size <= 1000)
                withContext(Dispatchers.IO) { history.save(merged) }
                chats = merged
                if (turns.isEmpty()) chatId = merged.firstOrNull()?.id ?: chatId
                feedback = ui.imported
                drawer.close()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                feedback = ui.archiveError
            } finally {
                busy = false
            }
        }
    }

    fun finishVoice() {
        val active = recording ?: return
        recording = null
        busy = true
        scope.launch {
            try {
                val file = active.finish()
                try {
                    val text = transcribeLorraine(link ?: error("No connection"), file)
                    require(text.isNotBlank())
                    input = listOf(input, text).filter(String::isNotBlank).joinToString(" ").take(2000)
                } finally {
                    file.delete()
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                feedback = ui.voiceError
            } finally {
                busy = false
            }
        }
    }

    fun startVoice() {
        sounds.hush()
        try {
            feedback = null
            recording = LorraineVoice(context, ::finishVoice)
        } catch (_: Exception) {
            feedback = ui.voiceError
        }
    }

    val microphone = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) startVoice() else feedback = ui.microphoneRequired
    }
    // A service which only writes: the phone's own recognizer listens instead.
    val dictation = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        result.data?.getStringArrayListExtra(android.speech.RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()?.let {
            input = listOf(input, it).filter(String::isNotBlank).joinToString(" ").take(2000)
        }
    }
    fun dictate() {
        sounds.hush()
        try {
            dictation.launch(android.content.Intent(android.speech.RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                .putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE_MODEL, android.speech.RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                .putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE, language))
        } catch (_: android.content.ActivityNotFoundException) {
            feedback = ui.voiceError
        }
    }
    DisposableEffect(Unit) {
        onDispose { recording?.discard() }
    }
    Surface(Modifier.fillMaxSize()) {
        val haze = remember { HazeState() }
        val colors = MaterialTheme.colorScheme
        ModernGlassProviders {
            CompositionLocalProvider(LocalLiquidGlassTransparency provides transparency) {
                val backdrop = LocalModernBackdrop.current as? com.kyant.backdrop.backdrops.LayerBackdrop
                @Composable
                fun Modifier.bubble(shape: androidx.compose.foundation.shape.CornerBasedShape): Modifier =
                    if (useGlass) liquidGlass(shape, haze, enableBlur)
                    else liquidGlassBubble(shape, haze, enableBlur, false)

                PreviewBackHandler(drawer.isOpen) { scope.launch { drawer.close() } }
                RightChatDrawer(
                    drawerState = drawer,
                    gesturesEnabled = !busy && recording == null,
                    drawerContent = {
                        ModalDrawerSheet(Modifier.widthIn(max = 320.dp)) {
                            Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(ui.chats, Modifier.weight(1f), style = MaterialTheme.typography.headlineSmall)
                                    IconButton({ searchChats = !searchChats; if (!searchChats) chatQuery = "" }) {
                                        Icon(Icons.Filled.Search, if (language == "ru") "Поиск по чатам" else "Search chats", tint = colors.onSurface)
                                    }
                                }
                                if (searchChats) SmoothOutlinedTextField(chatQuery, { chatQuery = it }, Modifier.fillMaxWidth(),
                                    singleLine = true, placeholder = { Text(if (language == "ru") "Поиск по сообщениям" else "Search messages") })
                                FilledTonalButton(modifier = Modifier.fillMaxWidth(), enabled = !busy, onClick = {
                                    chatId = LorraineThread().id
                                    input = ""
                                    attachedImages = emptyList()
                                    feedback = null
                                    scope.launch { drawer.close() }
                                }, colors = ButtonDefaults.filledTonalButtonColors(containerColor = colors.primary, contentColor = colors.onPrimary)) {
                                    Icon(Icons.Filled.Add, null)
                                    Spacer(Modifier.width(8.dp))
                                    Text(ui.newChat)
                                }
                                FilledTonalButton(modifier = Modifier.fillMaxWidth(), enabled = !busy && chats.isNotEmpty(),
                                    onClick = { export.launch("Lorraine-chats.zip") }) { Icon(Icons.Filled.FileUpload, null); Spacer(Modifier.width(8.dp)); Text(ui.export) }
                                FilledTonalButton(modifier = Modifier.fillMaxWidth(), enabled = !busy,
                                    onClick = { import.launch(arrayOf("application/zip", "application/octet-stream")) }) { Icon(Icons.Filled.FileDownload, null); Spacer(Modifier.width(8.dp)); Text(ui.importLabel) }
                                FilledTonalButton(modifier = Modifier.fillMaxWidth(), enabled = !busy,
                                    onClick = { connecting = true }) { Icon(Icons.Filled.Key, null); Spacer(Modifier.width(8.dp)); Text(connectionLabel()) }
                            }
                            LazyColumn(contentPadding = PaddingValues(12.dp)) {
                                val query = chatQuery.trim()
                                items(chats.filter { chat ->
                                    query.isEmpty() || chat.title.contains(query, ignoreCase = true) ||
                                        chat.turns.any { it.content.contains(query, ignoreCase = true) }
                                }, key = { it.id }) { chat ->
                                    NavigationDrawerItem(
                                        label = {
                                            Column {
                                                Text(chat.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                                if (query.isNotEmpty()) chat.turns.firstOrNull {
                                                    it.content.contains(query, ignoreCase = true)
                                                }?.let { Text(it.content, maxLines = 1, overflow = TextOverflow.Ellipsis,
                                                    style = MaterialTheme.typography.bodySmall) }
                                            }
                                        },
                                        icon = { Icon(Icons.Outlined.ChatBubbleOutline, null) },
                                        selected = chat.id == chatId,
                                        colors = NavigationDrawerItemDefaults.colors(
                                            unselectedContainerColor = colors.surfaceContainerHigh,
                                            selectedContainerColor = androidx.compose.ui.graphics.lerp(colors.surfaceContainerHigh, colors.primary, .18f),
                                            selectedTextColor = colors.onSurface,
                                            selectedIconColor = colors.onSurface
                                        ),
                                        modifier = Modifier.padding(bottom = 4.dp),
                                        onClick = {
                                            if (!busy) {
                                                chatId = chat.id
                                                input = ""
                                                attachedImages = emptyList()
                                                feedback = null
                                                scope.launch { drawer.close() }
                                            }
                                        }
                                    )
                                }
                            }
                        }
                    }
                ) {
                    Box(Modifier.fillMaxSize()) {
                        val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
                        Box(Modifier.matchParentSize()
                            .then(if (backdrop != null && useGlass) Modifier.layerBackdrop(backdrop) else Modifier)
                            .hazeSource(haze)) {
                            Box(Modifier.matchParentSize()
                                .background(Brush.verticalGradient(listOf(colors.background, colors.surfaceContainerLowest, colors.background))))
                            if (turns.isEmpty()) {
                                Column(Modifier.align(Alignment.Center).padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                                    Icon(painterResource(R.drawable.ic_lorraine), null, Modifier.parallax(8.dp, lean = 12f).size(60.dp), tint = colors.onSurface)
                                    Spacer(Modifier.height(22.dp))
                                    RisingText(greeting?.first ?: emptyTitle, color = colors.onBackground, style = MaterialTheme.typography.headlineSmall,
                                        fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, wait = 260)
                                    Spacer(Modifier.height(8.dp))
                                    RisingText(greeting?.second ?: emptySubtitle, color = colors.onSurfaceVariant, style = LocalTextStyle.current, textAlign = TextAlign.Center, wait = 520)
                                }
                            } else {
                                LazyColumn(Modifier.fillMaxSize(), state = scroll,
                                    verticalArrangement = Arrangement.spacedBy(10.dp),
                                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = statusTop + 68.dp,
                                        bottom = with(density) { composerHeight.toDp() } + 20.dp)) {
                                    items(turns.size) { index ->
                                        val turn = turns[index]
                                        val own = turn.role == "user"
                                        Column(Modifier.fillMaxWidth(), horizontalAlignment = if (own) Alignment.End else Alignment.Start) {
                                            if (own) {
                                                var showActions by remember(turn.content) { mutableStateOf(false) }
                                                if (turn.images.isNotEmpty()) Row(Modifier.padding(bottom = 6.dp),
                                                    horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                                    turn.images.forEach { path -> LorraineTurnImage(path, turn.images.size) }
                                                }
                                                BoxWithConstraints(Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) {
                                                    val bubbleWidth = maxWidth * .86f
                                                    Box(Modifier.widthIn(max = bubbleWidth)
                                                        .background(colors.primary, RoundedCornerShape(22.dp))
                                                        .combinedClickable(onClick = {}, onLongClickLabel = ui.copy,
                                                            onLongClick = { showActions = true })
                                                        .padding(horizontal = 14.dp, vertical = 10.dp)) {
                                                        Text(turn.content, color = colors.onPrimary)
                                                        DropdownMenu(showActions, { showActions = false }) {
                                                            DropdownMenuItem(text = { Text(ui.copy) }, onClick = {
                                                                context.getSystemService(ClipboardManager::class.java)
                                                                    .setPrimaryClip(ClipData.newPlainText("Lorraine", turn.content))
                                                                showActions = false
                                                            })
                                                        }
                                                    }
                                                }
                                            } else {
                                                Column(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
                                                    LorraineMarkdown(turn.content, fresh?.takeIf { it.first === turn }?.second, copy = {
                                                        context.getSystemService(ClipboardManager::class.java)
                                                            .setPrimaryClip(ClipData.newPlainText("Lorraine", it))
                                                    }, save = { type, code ->
                                                        val extension = when (type.lowercase()) {
                                                            "python", "py" -> "py"
                                                            "bash", "sh" -> "sh"
                                                            "javascript", "js" -> "js"
                                                            "kotlin", "kt" -> "kt"
                                                            "json", "csv", "html", "css", "md" -> type.lowercase()
                                                            else -> "txt"
                                                        }
                                                        downloadFile(extension, code)
                                                    })
                                                }
                                            }
                                            if (!own) Row {
                                                IconButton({
                                                    context.getSystemService(ClipboardManager::class.java)
                                                        .setPrimaryClip(ClipData.newPlainText("Lorraine", turn.content))
                                                }) { Icon(Icons.Filled.ContentCopy, ui.copy, Modifier.size(18.dp), tint = colors.onSurface) }
                                                val prompt = turns.getOrNull(index - 1)
                                                if (turn.regenerable && prompt?.role == "user") {
                                                    IconButton(enabled = !busy && recording == null, onClick = {
                                                        generate(prompt.content, turns.take(index - 1), index, savedImages = prompt.images)
                                                    }) { Icon(Icons.Filled.Refresh, ui.regenerate, Modifier.size(20.dp), tint = colors.onSurface) }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                        com.lormusic.app.ui.components.LorraineGlow(glow, Modifier.matchParentSize())
                        if (enableBlur) Box(Modifier.align(Alignment.TopCenter).fillMaxWidth().height(statusTop + 100.dp)
                            .topBackdropBlur(haze, colors.background))
                        Box(Modifier.align(Alignment.TopCenter).fillMaxWidth().statusBarsPadding().height(62.dp).padding(horizontal = 16.dp),
                            contentAlignment = Alignment.Center) {
                            IconButton(onClick = { if (drawer.isOpen) scope.launch { drawer.close() } else close() },
                                modifier = Modifier.align(Alignment.CenterStart).bubble(CircleShape)) {
                                CompositionLocalProvider(LocalMaterialArrows provides materialArrows) {
                                    IosBackChevron(color = colors.onBackground)
                                }
                            }
                            IconButton(enabled = !busy && recording == null, onClick = { scope.launch { drawer.open() } },
                                modifier = Modifier.align(Alignment.CenterEnd).bubble(CircleShape)) {
                                Icon(Icons.Filled.MoreHoriz, ui.chats, Modifier.size(28.dp), tint = colors.onBackground)
                            }
                        }
                        Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().windowInsetsPadding(WindowInsets.navigationBars.union(WindowInsets.ime)).padding(horizontal = 16.dp)
                            .padding(bottom = 10.dp).onSizeChanged { composerHeight = it.height }) {
                            if (failure != null) Row(Modifier.fillMaxWidth().padding(bottom = 8.dp).background(colors.surfaceContainerHigh, RoundedCornerShape(18.dp)).padding(start = 14.dp, end = 6.dp, top = 4.dp, bottom = 4.dp),
                                verticalAlignment = Alignment.CenterVertically) {
                                Text(failureText(failure), Modifier.weight(1f), color = colors.onSurface, style = MaterialTheme.typography.bodyMedium)
                                turns.lastOrNull()?.takeIf { it.role == "user" }?.let { last ->
                                    IconButton({ generate(last.content, turns.dropLast(1), savedImages = last.images) }, enabled = !busy) {
                                        Icon(Icons.Filled.Refresh, ui.regenerate, tint = colors.onSurface)
                                    }
                                }
                                TextButton({ connecting = true }) { Text(beta190Text("Настроить", "Set up", "Налаштувати", "Einrichten", "Ustaw")) }
                            }
                            feedback?.let { Text(it, Modifier.background(colors.surface, RoundedCornerShape(8.dp)).padding(6.dp),
                                color = colors.onSurface, style = MaterialTheme.typography.bodySmall) }
                            attachment?.let { (name, _) ->
                                InputChip(true, { attachment = null }, { Text(name, maxLines = 1) },
                                    trailingIcon = { Text("×") }, enabled = !busy)
                            }
                            if (attachedImages.isNotEmpty() || encodingImage) Row(Modifier.fillMaxWidth().padding(bottom = 8.dp),
                                horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                                attachedImages.forEachIndexed { at, (name, _, thumb) ->
                                    Box(Modifier.size(72.dp).clip(RoundedCornerShape(18.dp)).background(colors.surfaceContainerHigh)) {
                                        if (thumb != null) Image(thumb.asImageBitmap(), name, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                                        else Icon(Icons.Filled.Image, name, Modifier.align(Alignment.Center).size(26.dp), tint = colors.onSurfaceVariant)
                                        Box(Modifier.align(Alignment.TopEnd).padding(5.dp).size(22.dp).background(Color.Black.copy(alpha = .55f), CircleShape)
                                            .clickable(enabled = !busy) { attachedImages = attachedImages.filterIndexed { i, _ -> i != at } },
                                            contentAlignment = Alignment.Center) {
                                            Text("×", color = Color.White, style = MaterialTheme.typography.labelLarge)
                                        }
                                    }
                                }
                                if (encodingImage) Box(Modifier.size(72.dp).clip(RoundedCornerShape(18.dp)).background(colors.surfaceContainerHigh),
                                    contentAlignment = Alignment.Center) { com.lormusic.app.ui.components.IosSpinner() }
                            }
                            downloadProgress?.let { WavyLinearProgressIndicator(it, Modifier.fillMaxWidth().height(14.dp)) }
                            if (thinking) com.lormusic.app.ui.components.LorraineThinking(
                                beta190Text("Думаю над ответом", "Thinking it over", "Думаю над відповіддю", "Ich denke nach", "Zastanawiam się"),
                                Modifier.padding(bottom = 8.dp).bubble(RoundedCornerShape(20.dp)))
                            else if (busy) Box(Modifier.fillMaxWidth(), Alignment.Center) { com.lormusic.app.ui.components.IosSpinner() }
                            Row(Modifier.fillMaxWidth().bubble(RoundedCornerShape(30.dp))
                                .padding(start = 16.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                                verticalAlignment = Alignment.CenterVertically) {
                                val fileLabel = beta190Text("Выбрать файл", "Choose file", "Вибрати файл", "Datei auswählen", "Wybierz plik")
                                val photoLabel = beta190Text("Выбрать фото", "Choose photo", "Вибрати фото", "Foto auswählen", "Wybierz zdjęcie")
                                val chooseFile = { pickFile.launch(arrayOf("text/plain", "text/markdown", "text/csv", "application/json")) }
                                if (useGlass && !busy && !LocalPureMaterialYou.current) {
                                    io.github.ntvien.liquidglass.component.LiquidMenuButton(
                                        items = listOf(
                                            io.github.ntvien.liquidglass.component.LiquidMenuItem(fileLabel, Icons.Filled.AttachFile) { chooseFile() },
                                            io.github.ntvien.liquidglass.component.LiquidMenuItem(photoLabel, Icons.Filled.Image) { showImagePicker = true }
                                        ),
                                        contentDescription = fileLabel,
                                        modifier = Modifier.size(44.dp),
                                        drawTriggerGlass = false
                                    ) { Icon(Icons.Filled.Add, null, tint = colors.onSurface) }
                                } else Box {
                                    IconButton({ fileMenu = true }, enabled = !busy) { Icon(Icons.Filled.Add, fileLabel, tint = colors.onSurface) }
                                    AnchoredBubbleMenu(fileMenu, { fileMenu = false }, shape = RoundedCornerShape(24.dp)) {
                                        DropdownMenuItem(text = { Text(fileLabel) }, leadingIcon = { Icon(Icons.Filled.AttachFile, null) }, onClick = {
                                            fileMenu = false
                                            chooseFile()
                                        })
                                        DropdownMenuItem(text = { Text(photoLabel) },
                                            leadingIcon = { Icon(Icons.Filled.Image, null) }, onClick = {
                                                fileMenu = false
                                                showImagePicker = true
                                            })
                                    }
                                }
                                SmoothTextField(input, { input = it.take(2000) }, Modifier.weight(1f).padding(end = 4.dp),
                                    textStyle = MaterialTheme.typography.bodyLarge.copy(color = colors.onSurface),
                                    cursorColor = colors.primary, maxLines = 4,
                                    decorationBox = { field ->
                                        Box {
                                            field()
                                            if (input.isEmpty()) Text(placeholder, color = colors.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        }
                                    })
                                IconButton(enabled = !busy, onClick = {
                                    if (recording != null) finishVoice()
                                    else if (link?.voice == null) dictate()
                                    else if (context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
                                        startVoice()
                                    } else microphone.launch(Manifest.permission.RECORD_AUDIO)
                                }) {
                                    if (recording == null) Icon(Icons.Filled.Mic, ui.voice, tint = colors.onSurface)
                                    else Icon(Icons.Filled.Stop, ui.stop, tint = colors.error)
                                }
                                FilledIconButton(
                                    onClick = {
                                        val file = attachment
                                        val prompt = if (file == null) input.trim() else
                                            (input.trim().take(280) + "\n\nAttached file: " + file.first + "\n" + file.second).take(3000)
                                        generate(prompt, turns, imageDataUris = attachedImages.map { it.second })
                                    },
                                    enabled = (input.isNotBlank() || attachment != null || attachedImages.isNotEmpty()) && !busy && !encodingImage && recording == null,
                                    modifier = Modifier.size(46.dp),
                                    colors = IconButtonDefaults.filledIconButtonColors(
                                        containerColor = colors.primary, contentColor = colors.onPrimary
                                    )
                                ) { Icon(Icons.Filled.ArrowUpward, labels[6]) }
                            }
                        }
                        if (connecting) LorraineConnectDialog(links) { connecting = false; failure = null }
                        if (showImagePicker) ImagePicker(language, close = { showImagePicker = false }) { uri, name ->
                            showImagePicker = false
                            scope.launch {
                                encodingImage = true
                                try {
                                    val encoded = encodeImageToDataUri(context, uri)
                                    if (encoded != null) attachedImages =
                                        (attachedImages + Triple(name, encoded, decodeThumbnailBitmap(context, uri))).takeLast(3)
                                    else feedback = photoError(language)
                                } finally {
                                    encodingImage = false
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun photoError(language: String) = when (language) {
    "ru" -> "Не удалось открыть фото"
    "kk" -> "Фотоны ашу мүмкін болмады"
    "uk" -> "Не вдалося відкрити фото"
    "de" -> "Foto konnte nicht geöffnet werden"
    "pl" -> "Nie udało się otworzyć zdjęcia"
    else -> "Could not open the photo"
}

@Composable
private fun LorraineTurnImage(path: String, count: Int) {
    val context = LocalContext.current
    val picture by produceState<android.graphics.Bitmap?>(null, path) {
        value = decodeThumbnailBitmap(context, android.net.Uri.fromFile(java.io.File(path)), 480)
    }
    picture?.let {
        Image(it.asImageBitmap(), null, Modifier.size(if (count > 1) 104.dp else 200.dp).clip(RoundedCornerShape(20.dp)),
            contentScale = ContentScale.Crop)
    }
}

@Composable
private fun RightChatDrawer(
    drawerState: DrawerState,
    gesturesEnabled: Boolean,
    drawerContent: @Composable () -> Unit,
    content: @Composable () -> Unit,
) {
    val direction = LocalLayoutDirection.current
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
        ModalNavigationDrawer(
            drawerState = drawerState,
            gesturesEnabled = gesturesEnabled,
            drawerContent = {
                CompositionLocalProvider(LocalLayoutDirection provides direction, content = drawerContent)
            },
        ) {
            CompositionLocalProvider(LocalLayoutDirection provides direction, content = content)
        }
    }
}

private data class LorraineActions(
    val chats: String, val newChat: String, val export: String, val importLabel: String,
    val copy: String, val regenerate: String, val voice: String, val stop: String,
    val voiceError: String, val archiveError: String, val exported: String, val imported: String,
    val microphoneRequired: String
)
