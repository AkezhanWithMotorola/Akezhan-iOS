package com.lormusic.app.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.lormusic.app.Haptic
import com.lormusic.app.beta190Text
import com.lormusic.app.data.Badge
import com.lormusic.app.data.BadgeRequest
import com.lormusic.app.data.Verification
import com.lormusic.app.data.VerifiedUser
import com.lormusic.app.haptic
import com.lormusic.app.ui.components.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.sin

/** The row at the top of the settings: who the listener is, and the badge. */
@Composable
internal fun ProfileCard(open: () -> Unit) {
    val context = LocalContext.current; remember { Verification.open(context) }
    LaunchedEffect(Unit) { try { Verification.refresh(context) } catch (e: CancellationException) { throw e } catch (_: Exception) { } }
    val me = Verification.me
    Surface(shape = RoundedCornerShape(24.dp), color = MaterialTheme.colorScheme.surfaceContainerLow, modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.clickable(onClick = open).padding(16.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
            Avatar(me?.name)
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(me?.name ?: beta190Text("Войти в AkeHook", "Sign in to AkeHook", "Увійти в AkeHook", "Bei AkeHook anmelden", "Zaloguj się do AkeHook"), Modifier.weight(1f, false), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    me?.badge?.let { Spacer(Modifier.width(6.dp)); BadgeMark(it, 20.dp) }
                }
                Text(line(me), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Icon(Icons.Filled.ChevronRight, null, tint = MaterialTheme.colorScheme.onSurface.copy(alpha = .5f))
        }
    }
}

@Composable
private fun line(me: VerifiedUser?) = when {
    me == null -> beta190Text("Telegram, Google, GitHub или просто имя", "Telegram, Google, GitHub or just a name", "Telegram, Google, GitHub або просто ім'я", "Telegram, Google, GitHub oder nur ein Name", "Telegram, Google, GitHub albo sama nazwa")
    me.badge == Badge.AUTHOR -> Badge.AUTHOR.title()
    me.badge != null -> note(me)
    me.state == VerifiedUser.State.WAITING -> beta190Text("Заявка в очереди: ${me.place ?: "…"}", "In the queue: ${me.place ?: "…"}", "Заявка в черзі: ${me.place ?: "…"}", "In der Warteschlange: ${me.place ?: "…"}", "W kolejce: ${me.place ?: "…"}")
    me.state == VerifiedUser.State.REFUSED -> beta190Text("Заявка отклонена", "The request was refused", "Заявку відхилено", "Anfrage abgelehnt", "Prośba odrzucona")
    else -> beta190Text("Без галочки", "Not verified", "Без галочки", "Nicht verifiziert", "Niezweryfikowany")
}

@Composable
private fun note(me: VerifiedUser) = if (me.note?.contains("соавтора") == true) beta190Text("Верифицировано с помощью соавтора проекта", "Verified by a co-author of the project", "Верифіковано за допомогою співавтора проєкту", "Verifiziert durch einen Co-Autor des Projekts", "Zweryfikowane przez współautora projektu")
    else beta190Text("Верифицировано с помощью автора проекта", "Verified by the author of the project", "Верифіковано за допомогою автора проєкту", "Verifiziert durch den Autor des Projekts", "Zweryfikowane przez autora projektu")

@Composable
private fun Avatar(name: String?, size: androidx.compose.ui.unit.Dp = 52.dp) {
    val c = MaterialTheme.colorScheme.primary
    Box(Modifier.size(size).background(Brush.linearGradient(listOf(lerp(c, Color.White, .2f), lerp(c, Color.Black, .3f))), CircleShape), Alignment.Center) {
        if (name == null) BadgeMark(Badge.CHECK, size * .56f) else Text(name.take(1).uppercase(), color = Color.White, style = if (size > 60.dp) MaterialTheme.typography.headlineLarge else MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
    }
}

/** What went wrong, for people. */
@Composable
private fun words(code: String?): String? = when (code) {
    null -> null
    "no_server" -> beta190Text("Сервер верификации не отвечает. Проверь адрес и интернет.", "The verification server does not answer. Check the address and the connection.", "Сервер верифікації не відповідає. Перевір адресу та інтернет.", "Der Server antwortet nicht. Prüfe Adresse und Verbindung.", "Serwer nie odpowiada. Sprawdź adres i połączenie.")
    "guarded" -> beta190Text("Защита Vercel приняла эту сеть за бота. Попробуй другую сеть: мобильный интернет, Wi-Fi или VPN.", "The guard of Vercel takes this network for a bot. Try another one: mobile data, Wi-Fi or a VPN.", "Захист Vercel прийняв цю мережу за бота. Спробуй іншу: мобільний інтернет, Wi-Fi або VPN.", "Der Schutz von Vercel hält dieses Netz für einen Bot. Versuche ein anderes: Mobilfunk, WLAN oder VPN.", "Ochrona Vercel uznała tę sieć za bota. Spróbuj innej: danych mobilnych, Wi-Fi lub VPN.")
    "bad_name" -> beta190Text("Имя от 2 до 32 знаков, без значков", "2 to 32 characters, without symbols", "Ім'я від 2 до 32 знаків, без значків", "2 bis 32 Zeichen, ohne Symbole", "Od 2 do 32 znaków, bez symboli")
    "name_taken" -> beta190Text("Это имя уже занято", "This name is taken", "Це ім'я вже зайняте", "Dieser Name ist vergeben", "Ta nazwa jest zajęta")
    "name_is_fixed" -> beta190Text("С бейджем или заявкой имя не меняется", "The name is fixed while there is a badge or a request", "З бейджем або заявкою ім'я не змінюється", "Mit Abzeichen oder Anfrage bleibt der Name", "Z odznaką lub prośbą nazwa się nie zmienia")
    "has_badge" -> beta190Text("Бейдж уже есть, вторую верификацию пройти нельзя", "There is a badge already", "Бейдж уже є, вдруге верифікуватися не можна", "Es gibt schon ein Abzeichen", "Odznaka już jest")
    "refused_today" -> beta190Text("Заявку отклонили. Попробуй снова через день", "The request was refused. Try again in a day", "Заявку відхилено. Спробуй за день", "Abgelehnt. Versuch es in einem Tag wieder", "Odrzucono. Spróbuj za dzień")
    "slow_down" -> beta190Text("Слишком много попыток, попробуй позже", "Too many attempts, try later", "Забагато спроб, спробуй пізніше", "Zu viele Versuche, später noch einmal", "Za dużo prób, spróbuj później")
    "wrong_key" -> beta190Text("Ключ не подходит", "The key is wrong", "Ключ не підходить", "Der Schlüssel stimmt nicht", "Klucz nie pasuje")
    "no_such_user" -> beta190Text("Такого пользователя нет", "There is no such user", "Такого користувача немає", "Diesen Nutzer gibt es nicht", "Nie ma takiego użytkownika")
    "wrong_code" -> beta190Text("Код не подходит", "The code is wrong", "Код не підходить", "Der Code stimmt nicht", "Kod nie pasuje")
    "not_yet" -> beta190Text("Платформа ещё не подтвердила вход", "The platform has not confirmed yet", "Платформа ще не підтвердила вхід", "Die Plattform hat noch nicht bestätigt", "Platforma jeszcze nie potwierdziła")
    "login_is_over" -> beta190Text("Время вышло. Начни вход заново", "Too late. Start again", "Час вийшов. Почни вхід заново", "Zu spät. Beginne neu", "Czas minął. Zacznij od nowa")
    "linked_elsewhere" -> beta190Text("Этот аккаунт уже подключён к другому имени", "This account belongs to another name already", "Цей акаунт уже підключено до іншого імені", "Dieses Konto gehört schon zu einem anderen Namen", "To konto należy już do innej nazwy")
    "no_browser" -> beta190Text("На телефоне нет браузера", "There is no browser on this phone", "На телефоні немає браузера", "Kein Browser auf diesem Telefon", "Brak przeglądarki")
    "already_done" -> beta190Text("Заявку уже разобрали", "Somebody has decided already", "Заявку вже розглянули", "Schon entschieden", "Już rozpatrzono")
    else -> beta190Text("Не получилось, попробуй ещё раз", "That did not work, try again", "Не вийшло, спробуй ще раз", "Das hat nicht geklappt", "Nie udało się, spróbuj ponownie")
}

/** The page of the settings. */
@Composable
internal fun VerificationContent() {
    val context = LocalContext.current; val scope = rememberCoroutineScope(); val view = LocalView.current
    remember { Verification.open(context) }
    var busy by remember { mutableStateOf(false) }; var wrong by remember { mutableStateOf<String?>(null) }; var queue by remember { mutableStateOf(false) }
    fun go(what: suspend () -> Unit) { if (busy) return; busy = true; wrong = null; scope.launch { try { what() } catch (e: CancellationException) { throw e } catch (e: Verification.Refused) { wrong = e.code } catch (_: java.io.IOException) { wrong = "no_server" } catch (_: Exception) { wrong = "?" } finally { busy = false } } }
    LaunchedEffect(Unit) { go { Verification.refresh(context) } }
    val me = Verification.me
    Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(16.dp)) {
        if (Verification.server.isEmpty()) Address(null) else if (me == null) { SignInCard(busy, ::go); if (Verification.signIn == null) NewName(busy) { name -> go { Verification.register(context, name); view.haptic(Haptic.SNAP) } } } else {
            Column(Modifier.fillMaxWidth().padding(vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Avatar(me.name, 92.dp); Spacer(Modifier.height(14.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(me.name, Modifier.weight(1f, false), color = MaterialTheme.colorScheme.onSurface, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
                    me.badge?.let { Spacer(Modifier.width(8.dp)); BadgeMark(it, 26.dp) }
                }
                me.badge?.let { Spacer(Modifier.height(10.dp)); BadgeChip(it) }
                if (me.badge != Badge.AUTHOR) { Spacer(Modifier.height(8.dp)); Text(line(me), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center) }
            }
            me.track?.let { t -> FavouriteSong(t, busy) { go { Verification.track(context, null) } } }
            if (me.badge == null) Button({ if (me.state == VerifiedUser.State.WAITING) queue = true else go { Verification.request(context); view.haptic(Haptic.SNAP); queue = true } }, Modifier.fillMaxWidth().height(52.dp), enabled = !busy) {
                if (busy) IosSpinner(size = 20.dp) else Text(if (me.state == VerifiedUser.State.WAITING) beta190Text("Открыть очередь", "Open the queue", "Відкрити чергу", "Warteschlange öffnen", "Otwórz kolejkę") else beta190Text("Получить верификацию", "Get verified", "Отримати верифікацію", "Verifizieren lassen", "Poproś o weryfikację"), fontWeight = FontWeight.SemiBold)
            }
        }
        Text(words(wrong).orEmpty(), Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite }, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center)
        if (me != null && Verification.server.isNotEmpty()) SignInCard(busy, ::go)
        if (me?.decides == true) Requests(me)
        if (me?.badge == Badge.AUTHOR) People()
        if (Verification.server.isNotEmpty()) { var more by remember { mutableStateOf(false) }
            TextButton({ more = !more }, Modifier.align(Alignment.CenterHorizontally)) { Text(beta190Text("Для автора проекта", "For the author", "Для автора проєкту", "Für den Autor", "Dla autora")) }
            AnimatedVisibility(more) { Column(verticalArrangement = Arrangement.spacedBy(16.dp)) { if (me != null && me.badge != Badge.AUTHOR) OwnerKey(busy) { go { Verification.author(context, it); view.haptic(Haptic.SNAP) } }; Address(Verification.server) } }
        }
    }
    if (queue) VerificationQueue { queue = false }
}

@Composable
private fun Card(content: @Composable ColumnScope.() -> Unit) = Surface(Modifier.fillMaxWidth(), RoundedCornerShape(24.dp), MaterialTheme.colorScheme.surfaceContainerLow) { Column(Modifier.padding(16.dp), Arrangement.spacedBy(12.dp), content = content) }

/** The song put here from the menu of a song. */
@Composable
private fun FavouriteSong(track: com.lormusic.app.data.ProfileTrack, busy: Boolean, off: () -> Unit) = Surface(Modifier.fillMaxWidth(), RoundedCornerShape(24.dp), MaterialTheme.colorScheme.surfaceContainerLow) {
    Row(Modifier.padding(12.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
        SongArtwork(kotlin.math.abs(track.id.hashCode()), Modifier.size(60.dp), track.art, null, cornerRadius = 14.dp)
        Column(Modifier.weight(1f)) {
            Text(beta190Text("Любимый трек", "Favourite song", "Улюблений трек", "Lieblingslied", "Ulubiony utwór"), color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelLarge)
            Text(track.title, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis); Text(track.artist, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        IconButton(off, enabled = !busy) { Icon(Icons.Filled.Close, beta190Text("Убрать из профиля", "Take off the profile", "Прибрати з профілю", "Aus dem Profil entfernen", "Usuń z profilu")) }
    }
}

@Composable
private fun NewName(busy: Boolean, done: (String) -> Unit) = Card {
    var name by remember { mutableStateOf("") }
    Text(beta190Text("Как тебя зовут?", "What is your name?", "Як тебе звати?", "Wie heißt du?", "Jak masz na imię?"), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
    Text(beta190Text("Имя увидит автор проекта. Почта и пароль не нужны.", "The author of the project will see it. No e-mail, no password.", "Ім'я побачить автор проєкту. Пошта й пароль не потрібні.", "Der Autor sieht den Namen. Keine E-Mail, kein Passwort.", "Autor projektu zobaczy nazwę. Bez e-maila i hasła."), color = MaterialTheme.colorScheme.onSurfaceVariant)
    SmoothOutlinedTextField(name, { name = it.take(32) }, Modifier.fillMaxWidth(), label = { Text(beta190Text("Имя", "Name", "Ім'я", "Name", "Nazwa")) }, singleLine = true, shape = RoundedCornerShape(18.dp))
    Button({ done(name) }, Modifier.fillMaxWidth().height(52.dp), enabled = !busy && name.trim().length >= 2) { if (busy) IosSpinner(size = 20.dp) else Text(beta190Text("Продолжить", "Continue", "Продовжити", "Weiter", "Dalej"), fontWeight = FontWeight.SemiBold) }
}

@Composable
private fun OwnerKey(busy: Boolean, done: (String) -> Unit) = Card {
    var key by remember { mutableStateOf("") }
    Text(beta190Text("Ключ автора", "Key of the author", "Ключ автора", "Schlüssel des Autors", "Klucz autora"), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
    Text(beta190Text("Тот же, что OWNER_KEY в настройках сервера. С ним появятся синяя корона и заявки.", "The same as OWNER_KEY in the settings of the server. It brings the blue crown and the requests.", "Той самий, що OWNER_KEY у налаштуваннях сервера. З ним з'являться синя корона й заявки.", "Derselbe wie OWNER_KEY auf dem Server. Er bringt die blaue Krone und die Anfragen.", "Ten sam co OWNER_KEY na serwerze. Daje niebieską koronę i prośby."), color = MaterialTheme.colorScheme.onSurfaceVariant)
    SmoothOutlinedTextField(key, { key = it }, Modifier.fillMaxWidth(), singleLine = true, visualTransformation = PasswordVisualTransformation(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password), shape = RoundedCornerShape(18.dp))
    Button({ done(key); key = "" }, Modifier.fillMaxWidth().height(48.dp), enabled = !busy && key.length >= 16) { Text(beta190Text("Войти как автор", "Sign in as the author", "Увійти як автор", "Als Autor anmelden", "Zaloguj jako autor")) }
}

@Composable
private fun Address(now: String?) = Card {
    val context = LocalContext.current; var text by remember(now) { mutableStateOf(now.orEmpty()) }; var bad by remember { mutableStateOf(false) }
    Text(beta190Text("Адрес сервера", "Server address", "Адреса сервера", "Serveradresse", "Adres serwera"), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
    Text(if (now == null) beta190Text("Верификация ещё не подключена. Автор проекта разворачивает сайт на Vercel и вписывает сюда его адрес.", "Verification is not connected yet. The author puts the site on Vercel and enters its address here.", "Верифікацію ще не підключено. Автор розгортає сайт на Vercel і вписує сюди адресу.", "Noch nicht verbunden. Der Autor stellt die Seite auf Vercel und trägt hier die Adresse ein.", "Jeszcze niepodłączone. Autor umieszcza stronę na Vercel i wpisuje tu adres.")
        else beta190Text("С новым адресом имя и бейдж начнутся заново.", "With a new address name and badge begin anew.", "З новою адресою ім'я та бейдж почнуться заново.", "Mit neuer Adresse beginnen Name und Abzeichen neu.", "Z nowym adresem nazwa i odznaka zaczną się od nowa."), color = MaterialTheme.colorScheme.onSurfaceVariant)
    SmoothOutlinedTextField(text, { text = it; bad = false }, Modifier.fillMaxWidth(), singleLine = true, isError = bad, placeholder = { Text("akehook.vercel.app") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri), shape = RoundedCornerShape(18.dp))
    FilledTonalButton({ bad = !Verification.move(context, text) }, Modifier.fillMaxWidth().height(48.dp), enabled = text.isNotBlank() && text != now) { Text(beta190Text("Сохранить", "Save", "Зберегти", "Sichern", "Zapisz")) }
}

/** Who waits. The author and the co-authors see it. */
@Composable
private fun Requests(me: VerifiedUser) = Card {
    val scope = rememberCoroutineScope(); val view = LocalView.current
    var all by remember { mutableStateOf<List<BadgeRequest>?>(null) }; var may by remember { mutableStateOf(emptyList<Badge>()) }; var wrong by remember { mutableStateOf<String?>(null) }; var busy by remember { mutableStateOf<String?>(null) }; var round by remember { mutableIntStateOf(0) }
    LaunchedEffect(me.id, me.badge, round) { while (true) { try { Verification.requests().let { all = it.first; may = it.second }; wrong = null } catch (e: CancellationException) { throw e } catch (e: Exception) { wrong = (e as? Verification.Refused)?.code ?: "no_server" }; delay(20_000) } }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(beta190Text("Заявки", "Requests", "Заявки", "Anfragen", "Prośby") + (all?.size?.takeIf { it > 0 }?.let { "  $it" } ?: ""), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        IconButton({ round++ }) { Icon(Icons.Filled.Refresh, beta190Text("Обновить", "Refresh", "Оновити", "Aktualisieren", "Odśwież")) }
    }
    if (wrong != null) Text(words(wrong)!!, color = MaterialTheme.colorScheme.error)
    if (all?.isEmpty() == true) Text(beta190Text("Пока никто не ждёт", "Nobody is waiting", "Поки ніхто не чекає", "Niemand wartet", "Nikt nie czeka"), color = MaterialTheme.colorScheme.onSurfaceVariant)
    all?.forEach { r -> key(r.id) {
        HorizontalDivider()
        Person(r.name, null, busy == r.id, may) { badge -> busy = r.id; scope.launch { try { Verification.decide(r.id, badge); view.haptic(Haptic.SNAP); all = all?.filter { it.id != r.id } } catch (e: CancellationException) { throw e } catch (e: Exception) { wrong = (e as? Verification.Refused)?.code ?: "no_server"; round++ } finally { busy = null } } }
    } }
}

/** The author names co-authors here, and gives or takes any badge. */
@Composable
private fun People() = Card {
    val scope = rememberCoroutineScope(); val view = LocalView.current
    var name by remember { mutableStateOf("") }; var found by remember { mutableStateOf<VerifiedUser?>(null) }; var wrong by remember { mutableStateOf<String?>(null) }; var busy by remember { mutableStateOf(false) }
    fun go(what: suspend () -> VerifiedUser) { if (busy) return; busy = true; wrong = null; scope.launch { try { found = what() } catch (e: CancellationException) { throw e } catch (e: Exception) { wrong = (e as? Verification.Refused)?.code ?: "no_server"; if (wrong == "no_such_user") found = null } finally { busy = false } } }
    Text(beta190Text("Соавторы и бейджи", "Co-authors and badges", "Співавтори та бейджі", "Co-Autoren und Abzeichen", "Współautorzy i odznaki"), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
        SmoothOutlinedTextField(name, { name = it.take(32) }, Modifier.weight(1f), singleLine = true, placeholder = { Text(beta190Text("Имя пользователя", "Name of the user", "Ім'я користувача", "Name des Nutzers", "Nazwa użytkownika")) }, shape = RoundedCornerShape(18.dp))
        FilledTonalButton({ go { Verification.find(name) } }, Modifier.height(52.dp), enabled = !busy && name.trim().length >= 2) { Text(beta190Text("Найти", "Find", "Знайти", "Suchen", "Szukaj")) }
    }
    words(wrong)?.let { Text(it, color = MaterialTheme.colorScheme.error) }
    found?.let { u -> Person(u.name, u.badge, busy, if (u.badge == Badge.AUTHOR) emptyList() else listOf(Badge.COAUTHOR, Badge.CHECK, Badge.SUPPORTER, Badge.BETA), take = u.badge != null) { go { Verification.decide(u.id, it).also { view.haptic(Haptic.SNAP) } } } }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Person(name: String, badge: Badge?, busy: Boolean, may: List<Badge>, take: Boolean = true, decide: (Badge?) -> Unit) = Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Avatar(name, 40.dp); Text(name, Modifier.weight(1f, false), fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis); badge?.let { BadgeMark(it) }; if (busy) IosSpinner(size = 18.dp)
    }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        may.filter { it != badge }.forEach { b -> Box(Modifier.clip(CircleShape).clickable(!busy) { decide(b) }.heightIn(min = 40.dp), Alignment.Center) { BadgeChip(b) } }
        if (may.isNotEmpty() && take) TextButton({ decide(null) }, enabled = !busy) { Text(if (badge == null) beta190Text("Отклонить", "Refuse", "Відхилити", "Ablehnen", "Odrzuć") else beta190Text("Забрать", "Take away", "Забрати", "Entziehen", "Odbierz"), color = MaterialTheme.colorScheme.error) }
    }
}

/**
 * The queue takes the whole screen, and the back button does not leave it: it only shakes. The way out is to withdraw the request, or the badge. The app can be left with the home gesture, and when it is
 * opened anew it begins where it always does.
 */
@Composable
internal fun VerificationQueue(close: () -> Unit) {
    val context = LocalContext.current; val scope = rememberCoroutineScope(); val view = LocalView.current
    val shake = remember { Animatable(0f) }; var told by remember { mutableStateOf(false) }; var leaving by remember { mutableStateOf(false) }
    val stay = { told = true; view.haptic(Haptic.FIRM); scope.launch { shake.snapTo(1f); shake.animateTo(0f, tween(520, easing = LinearEasing)) }; Unit }
    val me = Verification.me; val done = me?.badge != null; val refused = me?.state == VerifiedUser.State.REFUSED
    LaunchedEffect(done, refused) { if (done) view.haptic(Haptic.SNAP); while (!done && !refused) { delay(6000); try { Verification.refresh(context) } catch (e: CancellationException) { throw e } catch (_: Exception) { } } }
    FullWindowDialog(onDismissRequest = { if (done || refused) close() else stay() }) {
        BackHandler { if (done || refused) close() else stay() }
        val c = MaterialTheme.colorScheme
        Box(Modifier.fillMaxSize().background(c.background)) {
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 28.dp, vertical = 32.dp).widthIn(max = 520.dp).align(Alignment.Center)
                .graphicsLayer { translationX = (sin(shake.value * PI * 7) * shake.value * 14.dp.toPx()).toFloat() }, Arrangement.Center, Alignment.CenterHorizontally) {
                Box(Modifier.size(184.dp), Alignment.Center) {
                    if (!done && !refused) Rings()
                    AnimatedContent(if (done) me?.badge else null, transitionSpec = { fadeIn(tween(240)) togetherWith fadeOut(tween(160)) }, label = "badge") { b -> Box(Modifier.size(120.dp), Alignment.Center) {
                        if (b != null) BadgeMark(b, 112.dp, new = true) else Text(if (refused) "–" else (me?.place ?: 1).toString(), color = c.onSurface, style = MaterialTheme.typography.displayLarge, fontWeight = FontWeight.Bold)
                    } }
                }
                Spacer(Modifier.height(28.dp))
                Text(when {
                    done -> me!!.name
                    refused -> beta190Text("Заявку отклонили", "The request was refused", "Заявку відхилено", "Anfrage abgelehnt", "Prośba odrzucona")
                    else -> beta190Text("Ты в очереди", "You are in the queue", "Ти в черзі", "Du bist in der Warteschlange", "Jesteś w kolejce")
                }, color = c.onSurface, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
                Spacer(Modifier.height(10.dp))
                Text(when {
                    done -> note(me!!)
                    refused -> words("refused_today")!!
                    else -> beta190Text("Заявка ушла автору проекта. Как только он ответит, бейдж появится здесь сам.", "The request is with the author of the project. The badge will appear here by itself.", "Заявка пішла автору проєкту. Щойно він відповість, бейдж з'явиться тут сам.", "Die Anfrage ist beim Autor. Das Abzeichen erscheint hier von selbst.", "Prośba jest u autora projektu. Odznaka pojawi się tu sama.")
                }, Modifier.semantics { liveRegion = LiveRegionMode.Polite }, style = MaterialTheme.typography.bodyLarge, color = c.onSurfaceVariant, textAlign = TextAlign.Center)
                Spacer(Modifier.height(36.dp))
                if (done || refused) Button(close, Modifier.fillMaxWidth().height(52.dp)) { Text(beta190Text("Готово", "Done", "Готово", "Fertig", "Gotowe"), fontWeight = FontWeight.SemiBold) }
                else {
                    TextButton({ leaving = true; scope.launch { try { Verification.withdraw(context); close() } catch (e: CancellationException) { throw e } catch (_: Exception) { leaving = false; told = true } } }, enabled = !leaving) {
                        if (leaving) IosSpinner(size = 20.dp) else Text(beta190Text("Отозвать заявку", "Withdraw the request", "Відкликати заявку", "Anfrage zurückziehen", "Wycofaj prośbę"), color = c.error) }
                    AnimatedVisibility(told) { Text(beta190Text("Пока заявка в очереди, вернуться назад нельзя. Можно дождаться ответа или отозвать её.", "There is no way back while the request waits. Wait for the answer or withdraw it.", "Поки заявка в черзі, повернутися не можна. Дочекайся відповіді або відклич її.", "Solange die Anfrage wartet, gibt es kein Zurück. Warte oder zieh sie zurück.", "Dopóki prośba czeka, nie można wrócić. Poczekaj lub ją wycofaj."),
                        Modifier.padding(top = 8.dp), style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant, textAlign = TextAlign.Center) }
                }
            }
        }
    }
}

/** Rings which run outwards while somebody waits. */
@Composable
private fun Rings() {
    val t by rememberInfiniteTransition(label = "queue").animateFloat(0f, 1f, infiniteRepeatable(tween(3600, easing = LinearEasing)), label = "ring"); val c = Badge.CHECK.color
    Canvas(Modifier.fillMaxSize()) {
        val most = size.minDimension / 2; drawCircle(c.copy(alpha = .14f), most * .58f)
        for (i in 0..2) { val at = (t + i / 3f) % 1f; drawCircle(c, most * (.58f + .42f * at), Offset(size.width / 2, size.height / 2), (1 - at) * .5f, androidx.compose.ui.graphics.drawscope.Stroke(1.6.dp.toPx())) }
    }
}
