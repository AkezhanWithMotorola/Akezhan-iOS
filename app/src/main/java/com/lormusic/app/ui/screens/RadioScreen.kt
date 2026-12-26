package com.lormusic.app.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.*
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.clickable
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.lormusic.app.Haptic
import com.lormusic.app.service.RADIO_NAME
import com.lormusic.app.beta190Text
import com.lormusic.app.haptic
import com.lormusic.app.model.LocalStrings
import com.lormusic.app.model.Song
import com.lormusic.app.service.Host
import com.lormusic.app.service.Order
import com.lormusic.app.service.RadioStation
import com.lormusic.app.service.RadioWishes
import com.lormusic.app.service.autoMixPreferences
import com.lormusic.app.ui.components.*
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.hazeSource
import com.lormusic.app.ui.components.PhysicsSwitch as Switch

/** Радио Акежана: the station, what the hosts say, and how the listener wants it. */
@Composable
fun RadioScreen(
    currentSong: Song?, nextSong: Song?, isPlaying: Boolean, isStarting: Boolean,
    onPrepare: () -> Unit, onStart: () -> Unit, onStop: () -> Unit, onTogglePlay: () -> Unit, onBack: () -> Unit,
    expressiveHeader: Boolean, hazeState: HazeState?, enableBlur: Boolean, useLiquidGlass: Boolean,
) {
    val context = LocalContext.current
    val view = LocalView.current
    val density = LocalDensity.current
    val wishes = remember { RadioWishes(context) }
    val mix = remember { autoMixPreferences(context) }
    var headerHeight by remember { mutableStateOf(68.dp) }
    val on = RadioStation.on
    LaunchedEffect(on) { if (!on) onPrepare() }
    Box(Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).then(if (hazeState != null) Modifier.hazeSource(hazeState) else Modifier).appBackdropSource(), Alignment.TopCenter) {
            val station: @Composable () -> Unit = { Station(on, on && isPlaying, isStarting) { if (!on) onStart() else onTogglePlay() } }
            val rest: @Composable ColumnScope.() -> Unit = {
                Speaker(on)
                Desk(on, isStarting, onStart)
                if (on) Songs(currentSong, nextSong)
                Surface(shape = RoundedCornerShape(24.dp), color = MaterialTheme.colorScheme.surfaceContainerLow) {
                    Column(Modifier.padding(vertical = 14.dp)) {
                        var host by remember { mutableStateOf(wishes.host) }
                        var every by remember { mutableIntStateOf(wishes.every) }
                        var jingles by remember { mutableStateOf(wishes.jingles) }
                        var recommend by remember { mutableStateOf(mix.getBoolean("recommend", true)) }
                        Choice(beta190Text("Ведущие", "Hosts", "Ведучі", "Moderation", "Prowadzący"),
                            listOf(null to beta190Text("Оба", "Both", "Обоє", "Beide", "Oboje"), Host.ALIYA to Host.ALIYA.title, Host.TIMUR to Host.TIMUR.title), host) { host = it; wishes.host = it }
                        Spacer(Modifier.height(12.dp))
                        Choice(beta190Text("Как часто говорят", "How often they speak", "Як часто говорять", "Wie oft sie sprechen", "Jak często mówią"),
                            listOf(1 to beta190Text("Всегда", "Always", "Завжди", "Immer", "Zawsze"), 2 to beta190Text("Через раз", "In turns", "Через раз", "Mal so", "Co drugi"),
                                4 to beta190Text("Редко", "Rarely", "Рідко", "Selten", "Rzadko"), 0 to beta190Text("Молчат", "Never", "Мовчать", "Nie", "Milczą")), every) { every = it; wishes.every = it }
                        Spacer(Modifier.height(6.dp))
                        val colors = ListItemDefaults.colors(containerColor = Color.Transparent)
                        ListItem(colors = colors, headlineContent = { Text(beta190Text("Джинглы", "Jingles", "Джингли", "Jingles", "Dżingle")) },
                            supportingContent = { Text(beta190Text("Поются в тональности и в ритм трека", "Sung in the key and on the beat of the song", "Співаються в тональності й ритмі треку", "Gesungen in Tonart und Takt des Titels", "Śpiewane w tonacji i rytmie utworu")) },
                            trailingContent = { Switch(jingles, { jingles = it; wishes.jingles = it }) })
                        ListItem(colors = colors, headlineContent = { Text(beta190Text("Рекомендованные треки", "Recommended songs", "Рекомендовані треки", "Empfohlene Titel", "Polecane utwory")) },
                            supportingContent = { Text(beta190Text("Если ничего своего не подходит по BPM. Из сети — только по Wi-Fi", "When none of your own fits by BPM. From the network only on Wi-Fi", "Якщо нічого свого не підходить за BPM. З мережі — лише через Wi-Fi", "Wenn nichts Eigenes zu den BPM passt. Aus dem Netz nur über WLAN", "Gdy nic własnego nie pasuje do BPM. Z sieci tylko przez Wi-Fi")) },
                            trailingContent = { Switch(recommend, { recommend = it; mix.edit().putBoolean("recommend", it).apply() }) })
                        GemmaItem(colors)
                    }
                }
                if (on) FilledTonalButton({ view.haptic(Haptic.FIRM); onStop() }, Modifier.align(Alignment.CenterHorizontally)) {
                    Text(beta190Text("Выключить радио", "Turn the radio off", "Вимкнути радіо", "Radio ausschalten", "Wyłącz radio"))
                }
            }
            val edges = PaddingValues(start = 16.dp, end = 16.dp, top = headerHeight + 12.dp, bottom = LocalBottomControlsHeight.current + 32.dp)
            // On its side, or on a tablet, what is said stands beside the station.
            if (LocalConfiguration.current.screenWidthDp >= 700) Row(Modifier.widthIn(max = 1040.dp).verticalScroll(rememberScrollState()).padding(edges), Arrangement.spacedBy(14.dp)) {
                Box(Modifier.weight(1f)) { station() }
                Column(Modifier.weight(1f), Arrangement.spacedBy(14.dp), content = rest)
            } else Column(Modifier.verticalScroll(rememberScrollState()).padding(edges), Arrangement.spacedBy(14.dp)) { station(); rest() }
        }
        Box(Modifier.align(Alignment.TopCenter).fillMaxWidth().onSizeChanged { headerHeight = with(density) { it.height.toDp() } }) {
            val label = if (on) beta190Text("Выключить радио", "Turn the radio off", "Вимкнути радіо", "Radio ausschalten", "Wyłącz radio") else beta190Text("Включить радио", "Turn the radio on", "Увімкнути радіо", "Radio einschalten", "Włącz radio")
            val icon = if (on) Icons.Filled.PowerSettingsNew else Icons.Filled.Radio
            val title = LocalStrings.current.navRadio; val act = { if (on) onStop() else onStart() }
            if (expressiveHeader) ExpressiveScreenHeader(title = title, onBack = onBack, onAction = act, actionIcon = icon, actionLabel = label, applyStatusInsets = true)
            else LegacyScreenHeader(title = title, onBack = onBack, onAction = act, actionIcon = icon, actionLabel = label, applyStatusInsets = true, hazeState = hazeState, enableBlur = enableBlur, useLiquidGlass = useLiquidGlass)
        }
    }
}

/** Gemma, the model which leads the show; it is loaded once and then needs no net. */
@Composable
private fun GemmaItem(colors: ListItemColors) {
    val context = androidx.compose.ui.platform.LocalContext.current; val gemma = com.lormusic.app.service.Gemma
    if (!remember { gemma.possible(context) }) return
    var on by remember { mutableStateOf(gemma.enabled(context)) }
    LaunchedEffect(Unit) { gemma.refresh(context); gemma.look(context) }
    val again = on && gemma.state.let { it != com.lormusic.app.service.Gemma.State.READY && it != com.lormusic.app.service.Gemma.State.LOADING }
    ListItem(colors = colors, modifier = Modifier.clickable(again) { gemma.enable(context, true) }, headlineContent = { Text("Gemma 4 E2B") },
        supportingContent = {
            Column(Modifier.animateContentSize()) {
                Text(if (!on) beta190Text("Большая нейросеть Google ведёт эфир: пишет ведущим, составляет порядок песен и понимает заявки. Всё на телефоне", "Google's large model leads the show: it writes for the hosts, orders the songs and understands requests. All on the phone", "Велика нейромережа Google веде ефір: пише ведучим, складає порядок пісень і розуміє замовлення. Усе на телефоні", "Das große Modell von Google leitet die Sendung: Es schreibt für die Moderation, ordnet die Titel und versteht Wünsche. Alles auf dem Handy", "Duży model Google prowadzi audycję: pisze prowadzącym, układa utwory i rozumie życzenia. Wszystko w telefonie") +
                    (if (gemma.megabytes == 0) "" else beta190Text(". Загрузка ${gemma.megabytes} МБ, место ${gemma.space} МБ", ". Download ${gemma.megabytes} MB, space ${gemma.space} MB", ". Завантаження ${gemma.megabytes} МБ, місце ${gemma.space} МБ", ". Download ${gemma.megabytes} MB, Platz ${gemma.space} MB", ". Pobieranie ${gemma.megabytes} MB, miejsce ${gemma.space} MB"))
                else when (gemma.state) {
                    com.lormusic.app.service.Gemma.State.LOADING -> beta190Text("Загружаю ${gemma.megabytes} МБ", "Loading ${gemma.megabytes} MB", "Завантажую ${gemma.megabytes} МБ", "${gemma.megabytes} MB werden geladen", "Pobieram ${gemma.megabytes} MB") + " · ${(gemma.loaded * 100).toInt()}%"
                    com.lormusic.app.service.Gemma.State.READY -> beta190Text("Ведёт эфир. Интернет ей не нужен", "Leads the show. It needs no internet", "Веде ефір. Інтернет їй не потрібен", "Leitet die Sendung. Internet braucht sie nicht", "Prowadzi audycję. Nie potrzebuje internetu")
                    com.lormusic.app.service.Gemma.State.FULL -> beta190Text("Не хватает места: нужно ${gemma.space} МБ. Освободи и нажми", "Not enough space: ${gemma.space} MB are needed. Free some and tap", "Не вистачає місця: треба ${gemma.space} МБ. Звільни й натисни", "Zu wenig Platz: ${gemma.space} MB nötig. Freigeben und tippen", "Za mało miejsca: potrzeba ${gemma.space} MB. Zwolnij i dotknij")
                    com.lormusic.app.service.Gemma.State.TOO_MUCH -> beta190Text("Телефону не хватило памяти. Нажми, чтобы попробовать ещё раз", "The phone ran out of memory. Tap to try again", "Телефону забракло пам'яті. Натисни, щоб спробувати ще раз", "Dem Handy fehlte Speicher. Zum Wiederholen tippen", "Telefonowi zabrakło pamięci. Dotknij, aby spróbować ponownie")
                    else -> beta190Text("Загрузка прервалась. Нажми, чтобы продолжить", "The download stopped. Tap to go on", "Завантаження перервалося. Натисни, щоб продовжити", "Der Download brach ab. Zum Fortsetzen tippen", "Pobieranie przerwane. Dotknij, aby kontynuować")
                })
                if (on && gemma.state == com.lormusic.app.service.Gemma.State.LOADING) LinearProgressIndicator({ gemma.loaded }, Modifier.fillMaxWidth().padding(top = 8.dp))
            }
        }, trailingContent = { Switch(on, { on = it; gemma.enable(context, it) }) })
}

/** The station itself: waves go out from the button, as strong as the music is. */
@Composable
private fun Station(on: Boolean, playing: Boolean, starting: Boolean, onPress: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val levels = rememberLiveLevels(28, playing)
    val lit by animateFloatAsState(if (on) 1f else 0f, tween(500), label = "station")
    // The waves rest with the music: nothing is drawn for nothing.
    var wave by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(playing) { if (playing) { var last = withFrameNanos { it }; while (true) withFrameNanos { wave = (wave + (it - last) / 3.2e9f) % 1f; last = it } } }
    val top = lerp(colors.surfaceContainerHigh, colors.primaryContainer, lit); val bottom = lerp(colors.surfaceContainerLow, colors.tertiaryContainer, lit)
    val ink = lerp(colors.onSurface, colors.onPrimaryContainer, lit)
    Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(32.dp)).background(Brush.linearGradient(listOf(top, bottom)))) {
        Canvas(Modifier.matchParentSize()) {
            val middle = Offset(size.width / 2, 132.dp.toPx()); val far = size.width * .62f
            val strength = levels.loudness
            repeat(4) { i ->
                val at = (wave + i / 4f) % 1f
                drawCircle(ink.copy(alpha = (1 - at) * (.16f + .34f * strength) * lit), 48.dp.toPx() + far * at, middle, style = Stroke((1.5f + 5f * strength * (1 - at)).dp.toPx()))
            }
            val all = levels.values; val gap = 4.dp.toPx(); val side = 24.dp.toPx(); val width = (size.width - side * 2 - gap * (all.size - 1)) / all.size
            for (i in all.indices) {
                val height = (width + 30.dp.toPx() * all[i])
                drawRoundRect(ink.copy(alpha = .16f + .5f * lit), Offset(side + i * (width + gap), size.height - 20.dp.toPx() - height), androidx.compose.ui.geometry.Size(width, height), androidx.compose.ui.geometry.CornerRadius(width / 2))
            }
        }
        Column(Modifier.fillMaxWidth().padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Row(Modifier.clip(CircleShape).background(colors.surface.copy(alpha = .55f)).padding(horizontal = 12.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                val dot by animateColorAsState(if (playing) Color(0xFFFF3B30) else colors.outline, label = "dot")
                val pulse = if (playing) rememberInfiniteTransition(label = "live").animateFloat(1f, .35f, infiniteRepeatable(tween(900), RepeatMode.Reverse), label = "live") else null
                Box(Modifier.size(8.dp).graphicsLayer { alpha = pulse?.value ?: 1f }.background(dot, CircleShape))
                Spacer(Modifier.width(8.dp))
                Text(when {
                    starting -> beta190Text("Ищу волну", "Tuning in", "Шукаю хвилю", "Suche den Sender", "Szukam stacji")
                    playing -> beta190Text("В эфире", "On air", "В ефірі", "Auf Sendung", "Na antenie")
                    on -> beta190Text("Пауза", "Paused", "Пауза", "Pause", "Pauza")
                    else -> beta190Text("Не в эфире", "Off air", "Не в ефірі", "Nicht auf Sendung", "Poza anteną")
                }, style = MaterialTheme.typography.labelLarge, color = colors.onSurface)
            }
            Spacer(Modifier.height(28.dp))
            val label = if (playing) beta190Text("Пауза", "Paused", "Пауза", "Pause", "Pauza") else beta190Text("Включить радио", "Turn the radio on", "Увімкнути радіо", "Radio einschalten", "Włącz radio")
            WavyPlayPauseButton(playing, onPress, Modifier.semantics { contentDescription = label }, 96.dp)
            Spacer(Modifier.height(24.dp))
            Text(RADIO_NAME, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.ExtraBold, color = ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(beta190Text("Твоя музыка, ИИ-ведущие, всё прямо на телефоне", "Your music, AI hosts, all on the phone itself", "Твоя музика, ШІ-ведучі, усе прямо на телефоні", "Deine Musik, KI-Moderation, alles auf dem Handy", "Twoja muzyka, prowadzący AI, wszystko w telefonie"),
                style = MaterialTheme.typography.bodyMedium, color = ink.copy(alpha = .75f), textAlign = androidx.compose.ui.text.style.TextAlign.Center)
            Spacer(Modifier.height(56.dp))
        }
    }
}

/** What the host says, word for word. */
@Composable
private fun Speaker(on: Boolean) {
    val colors = MaterialTheme.colorScheme
    val line = RadioStation.line.takeIf { on }
    val speaking = RadioStation.speaking && line != null
    Surface(shape = RoundedCornerShape(24.dp), color = colors.surfaceContainerLow) { Column {
        Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            val back by animateColorAsState(if (speaking) colors.primary else colors.secondaryContainer, label = "microphone")
            Box(Modifier.size(48.dp).background(back, CircleShape), Alignment.Center) {
                Icon(if (line == null) Icons.Filled.Radio else Icons.Filled.Mic, null, tint = if (speaking) colors.onPrimary else colors.onSecondaryContainer)
            }
            Spacer(Modifier.width(14.dp))
            AnimatedContent(line, Modifier.weight(1f), transitionSpec = { fadeIn(tween(260)) togetherWith fadeOut(tween(160)) }, label = "line") { said ->
                Column {
                    Text(said?.host?.title ?: "${Host.ALIYA.title} · ${Host.TIMUR.title}", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text(said?.shown ?: if (on) beta190Text("Ведущие готовятся к эфиру", "The hosts are getting ready", "Ведучі готуються до ефіру", "Die Moderation macht sich bereit", "Prowadzący przygotowują się")
                        else beta190Text("Назовут каждый трек, покажут, что будет дальше, и сыграют заявки. Говорят по-русски", "They name every song, show what comes next and play requests. They speak Russian", "Назвуть кожен трек, покажуть, що буде далі, і зіграють заявки. Говорять російською", "Sie sagen jeden Titel an, zeigen, was kommt, und spielen Wünsche. Sie sprechen Russisch", "Zapowiadają każdy utwór, pokazują, co dalej, i grają życzenia. Mówią po rosyjsku"),
                        style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
                }
            }
        }
        // The samplers with which the station will begin.
        val samplers = RadioStation.samplers.takeIf { !on }
        if (samplers != null) Column(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 16.dp), Arrangement.spacedBy(8.dp)) {
            Text(if (samplers >= 1f) beta190Text("Пробники готовы: эфир начнётся с них", "Samplers are ready: the show begins with them", "Пробники готові: ефір почнеться з них", "Hörproben sind fertig: damit beginnt die Sendung", "Próbki gotowe: od nich zacznie się audycja")
                else beta190Text("Готовлю пробники для начала эфира", "Making samplers for the start of the show", "Готую пробники для початку ефіру", "Hörproben für den Anfang der Sendung entstehen", "Przygotowuję próbki na początek audycji"),
                style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
            if (samplers < 1f) { val far by animateFloatAsState(samplers, tween(400), label = "samplers"); LinearProgressIndicator({ far }, Modifier.fillMaxWidth()) }
        }
        // What Lorraine has in mind for the next songs.
        val note = if (!on) null else RadioStation.note ?: RadioStation.writer?.let { writer ->
            if (writer == com.lormusic.app.service.Writer.GEMMA) beta190Text("реплики пишет Gemma 4 E2B прямо на телефоне", "Gemma 4 E2B writes the lines right on the phone", "репліки пише Gemma 4 E2B просто на телефоні", "Gemma 4 E2B schreibt die Texte direkt auf dem Handy", "teksty pisze Gemma 4 E2B prosto w telefonie")
            else if (writer == com.lormusic.app.service.Writer.AUTHOR) beta190Text("пишу реплики ведущим прямо на телефоне", "I write the hosts' lines right on the phone", "пишу репліки ведучим просто на телефоні", "ich schreibe den Moderatoren direkt auf dem Handy", "piszę kwestie prowadzących prosto na telefonie")
            else beta190Text("пишу реплики ведущим через твою модель", "I write the hosts' lines with your model", "пишу репліки ведучим через твою модель", "ich schreibe den Moderatoren mit deinem Modell", "piszę kwestie prowadzących twoim modelem") }
        if (note != null) Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.AutoAwesome, null, Modifier.size(16.dp), tint = colors.primary)
            Spacer(Modifier.width(8.dp))
            Text("Лоррейн: $note", style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    } }
}

/** The request desk: a song, an artist or a mood in one's own words. */
@Composable
private fun Desk(on: Boolean, starting: Boolean, onStart: () -> Unit) {
    val colors = MaterialTheme.colorScheme; val view = LocalView.current
    var text by remember { mutableStateOf("") }
    val focus = androidx.compose.ui.platform.LocalFocusManager.current
    val send = {
        if (text.isNotBlank()) {
            view.haptic(Haptic.FIRM)
            RadioStation.order(text); text = ""; focus.clearFocus()
            // Whoever asks for a song wants to hear the radio.
            if (!on && !starting) onStart()
        }
    }
    Surface(shape = RoundedCornerShape(24.dp), color = colors.surfaceContainerLow) {
        Column(Modifier.fillMaxWidth().padding(16.dp), Arrangement.spacedBy(10.dp)) {
            Text(beta190Text("Стол заказов", "Request desk", "Стіл замовлень", "Wunschtitel", "Koncert życzeń"), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextField(text, { text = it.take(200) }, Modifier.weight(1f), singleLine = true, shape = RoundedCornerShape(18.dp),
                    placeholder = { Text(beta190Text("Песня или настроение", "Song or mood", "Пісня або настрій", "Titel oder Stimmung", "Utwór lub nastrój"), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    colors = TextFieldDefaults.colors(focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent, focusedContainerColor = colors.surfaceContainerHighest, unfocusedContainerColor = colors.surfaceContainerHighest),
                    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(imeAction = androidx.compose.ui.text.input.ImeAction.Send), keyboardActions = androidx.compose.foundation.text.KeyboardActions(onSend = { send() }))
                Spacer(Modifier.width(8.dp))
                FilledIconButton(send, Modifier.size(52.dp), enabled = text.isNotBlank(), shape = RoundedCornerShape(18.dp)) {
                    Icon(Icons.AutoMirrored.Filled.Send, beta190Text("Заказать", "Request", "Замовити", "Wünschen", "Zamów"))
                }
            }
            if (RadioStation.orders.isEmpty()) Text(beta190Text("Лоррейн найдёт трек, пока играет текущий, и поставит его следующим", "Lorraine finds the song while the current one plays and puts it next", "Лоррейн знайде трек, поки грає поточний, і поставить його наступним", "Lorraine sucht den Titel, während der aktuelle läuft, und spielt ihn als Nächstes", "Lorraine znajdzie utwór, gdy gra bieżący, i puści go jako następny"),
                style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
            for (order in RadioStation.orders.takeLast(4)) Row(verticalAlignment = Alignment.CenterVertically) {
                val song = order.song
                if (order.state == Order.State.NEW || order.state == Order.State.SEARCHING) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.5.dp)
                else Icon(when (order.state) { Order.State.PLAYING -> Icons.Filled.GraphicEq; Order.State.MISSING -> Icons.Filled.SearchOff; else -> Icons.Filled.CheckCircle }, null, Modifier.size(20.dp), tint = if (order.state == Order.State.MISSING) colors.error else colors.primary)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(if (song == null) order.text else "${song.artist} — ${song.title}", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(when (order.state) {
                        Order.State.WAITING -> beta190Text("Принято, прозвучит после текущего", "Accepted, comes after the current song", "Прийнято, прозвучить після поточного", "Angenommen, läuft nach dem aktuellen Titel", "Przyjęte, zabrzmi po bieżącym utworze")
                        Order.State.PLAYING -> beta190Text("Уже в эфире", "On air now", "Уже в ефірі", "Läuft gerade", "Już na antenie")
                        Order.State.MISSING -> beta190Text("Не нашлось. Попробуй название и артиста", "Not found. Try the title and the artist", "Не знайшлося. Спробуй назву й артиста", "Nicht gefunden. Versuch es mit Titel und Künstler", "Nie znaleziono. Podaj tytuł i artystę")
                        else -> beta190Text("Ищу", "Searching", "Шукаю", "Suche", "Szukam")
                    }, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                }
            }
        }
    }
}

@Composable
private fun Songs(now: Song?, next: Song?) {
    Surface(shape = RoundedCornerShape(24.dp), color = MaterialTheme.colorScheme.surfaceContainerLow) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            listOf(beta190Text("Сейчас", "Now", "Зараз", "Jetzt", "Teraz") to now, beta190Text("Дальше", "Next", "Далі", "Danach", "Następnie") to next).forEach { (label, song) ->
                if (song != null) Row(verticalAlignment = Alignment.CenterVertically) {
                    SongArtwork(seed = song.coverColorSeed, albumArtUri = song.albumArtUri, songUri = song.uri, cornerRadius = 12.dp, modifier = Modifier.size(48.dp))
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text(song.title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(song.artist, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    Spacer(Modifier.width(10.dp))
                    Text(label, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                }
            }
        }
    }
}

@Composable
private fun <T> Choice(title: String, options: List<Pair<T, String>>, chosen: T, onChoose: (T) -> Unit) {
    val view = LocalView.current
    Column(Modifier.padding(horizontal = 16.dp)) {
        Text(title, style = MaterialTheme.typography.titleSmall)
        Spacer(Modifier.height(4.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            for ((value, name) in options) {
                val picked = value == chosen; val colors = MaterialTheme.colorScheme
                // Narrower at the sides than a chip of Material: four words stand side by side on a small phone.
                Surface(selected = picked, onClick = { view.haptic(Haptic.TAP); onChoose(value) }, modifier = Modifier.weight(1f).semantics { role = Role.RadioButton }, shape = RoundedCornerShape(10.dp),
                    color = if (picked) colors.secondaryContainer else Color.Transparent, contentColor = if (picked) colors.onSecondaryContainer else colors.onSurfaceVariant,
                    border = if (picked) null else BorderStroke(1.dp, colors.outline)) {
                    Box(Modifier.heightIn(min = 36.dp).padding(horizontal = 4.dp), Alignment.Center) { Text(name, style = MaterialTheme.typography.labelMedium, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis) }
                }
            }
        }
    }
}
