package com.lormusic.app.ui.screens

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.lormusic.app.R
import com.lormusic.app.Toasts
import com.lormusic.app.beta190Text
import com.lormusic.app.data.Platform
import com.lormusic.app.data.SignIn
import com.lormusic.app.data.Verification
import com.lormusic.app.ui.components.IosSpinner
import com.lormusic.app.ui.components.SmoothOutlinedTextField
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

private fun Context.browse(url: String) = try { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); true } catch (_: ActivityNotFoundException) { false }

@Composable
private fun signedIn() = beta190Text("Вход выполнен", "Signed in", "Вхід виконано", "Angemeldet", "Zalogowano")

/** Finishes a sign-in when the browser has brought the code back, wherever in the app the listener is. */
@Composable
internal fun SignInWatch() {
    val context = LocalContext.current; remember { Verification.open(context) }; val scope = rememberCoroutineScope()
    val s = Verification.signIn ?: return; val code = s.code; if (code == null || s.name != null) return
    val done = signedIn(); val almost = beta190Text("Остался один шаг", "One step left", "Залишився один крок", "Noch ein Schritt", "Został jeden krok"); val where = beta190Text("Настройки → Аккаунт: выбери имя", "Settings → Account: choose a name", "Налаштування → Акаунт: обери ім'я", "Einstellungen → Konto: Namen wählen", "Ustawienia → Konto: wybierz nazwę"); val failed = beta190Text("Войти не получилось", "Could not sign in", "Увійти не вдалося", "Anmeldung fehlgeschlagen", "Nie udało się zalogować")
    // Not in the effect itself: it ends as soon as the sign-in is gone, and the notice would be lost.
    LaunchedEffect(s.id, code) { scope.launch {
        try { if (Verification.finish(context, code)) Toasts.show(context, done, Verification.me?.name, Toasts.Sign.DONE) else Toasts.show(context, almost, where, Toasts.Sign.NONE) }
        catch (e: CancellationException) { throw e } catch (_: Exception) { Toasts.show(context, failed, null, Toasts.Sign.ERROR); Verification.cancel(context) }
    } }
}

@Composable
private fun Mark(way: Platform, size: androidx.compose.ui.unit.Dp = 22.dp) = Icon(painterResource(when (way) { Platform.TELEGRAM -> R.drawable.ic_telegram_mark; Platform.GOOGLE -> R.drawable.ic_google_mark; Platform.GITHUB -> R.drawable.ic_github_mark }), null, Modifier.size(size), if (way == Platform.GOOGLE) Color.Unspecified else Color.White)

@Composable
private fun WayButton(way: Platform, text: String, on: Boolean, modifier: Modifier = Modifier, tap: () -> Unit) {
    val back = when (way) { Platform.TELEGRAM -> Color(0xFF2090D0); Platform.GOOGLE -> Color.White; Platform.GITHUB -> Color(0xFF24292F) }; val ink = if (way == Platform.GOOGLE) Color(0xFF1F1F1F) else Color.White
    Button(tap, modifier.fillMaxWidth().height(52.dp), on, CircleShape, ButtonDefaults.buttonColors(back, ink, back.copy(alpha = .5f), ink.copy(alpha = .6f)), border = if (way == Platform.TELEGRAM) null else BorderStroke(1.dp, Color(0x55808890))) { Mark(way); Spacer(Modifier.width(10.dp)); Text(text, fontWeight = FontWeight.SemiBold, maxLines = 1) }
}

/** Telegram, Google and GitHub: the way in, and for who is in the way back on another phone. @param go does something on the server and shows what went wrong. */
@Composable
internal fun SignInCard(busy: Boolean, go: (suspend () -> Unit) -> Unit) {
    val context = LocalContext.current; val me = Verification.me; val s = Verification.signIn; val ways = Verification.ways; val done = signedIn()
    LaunchedEffect(Verification.server) { try { Verification.askWays() } catch (e: CancellationException) { throw e } catch (_: Exception) { } }
    if (ways.isNullOrEmpty() && s == null) return
    Surface(Modifier.fillMaxWidth(), RoundedCornerShape(24.dp), MaterialTheme.colorScheme.surfaceContainerLow) {
        Column(Modifier.padding(16.dp), Arrangement.spacedBy(12.dp)) {
            when {
                s != null && s.name != null -> Name(s, busy) { name -> go { if (Verification.finish(context, s.code.orEmpty(), name)) Toasts.show(context, done, name, Toasts.Sign.DONE) } }
                s != null -> Wait(s, busy) { code -> go { if (Verification.finish(context, code)) Toasts.show(context, done, Verification.me?.name, Toasts.Sign.DONE) } }
                else -> {
                    Text(if (me == null) beta190Text("Войти", "Sign in", "Увійти", "Anmelden", "Zaloguj się") else beta190Text("Вход через платформы", "Sign-in platforms", "Вхід через платформи", "Anmeldung über Plattformen", "Logowanie przez platformy"), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    Text(if (me == null) beta190Text("Имя и бейдж вернутся на любой телефон. Сайт узнаёт только имя, пароль остаётся у платформы.", "Name and badge come back on any phone. The site learns the name only; the password stays with the platform.", "Ім'я та бейдж повернуться на будь-який телефон. Сайт дізнається лише ім'я, пароль залишається у платформи.", "Name und Abzeichen kommen auf jedem Telefon zurück. Die Seite erfährt nur den Namen.", "Nazwa i odznaka wrócą na każdym telefonie. Strona pozna tylko nazwę.")
                        else beta190Text("Подключи хотя бы одну, чтобы войти под этим именем на другом телефоне.", "Connect at least one to use this name on another phone.", "Підключи хоча б одну, щоб увійти під цим ім'ям на іншому телефоні.", "Verbinde mindestens eine, um diesen Namen auf einem anderen Telefon zu nutzen.", "Połącz choć jedną, by używać tej nazwy na innym telefonie."), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    for (w in ways.orEmpty()) {
                        val name = me?.links?.get(w)
                        if (name != null) Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                            Surface(shape = CircleShape, color = when (w) { Platform.TELEGRAM -> Color(0xFF2090D0); Platform.GOOGLE -> Color.White; Platform.GITHUB -> Color(0xFF24292F) }) { Box(Modifier.size(40.dp), Alignment.Center) { Mark(w) } }
                            Column(Modifier.weight(1f)) { Text(w.title, fontWeight = FontWeight.SemiBold); if (name.isNotBlank()) Text(name, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium, maxLines = 1) }
                            TextButton({ go { Verification.unlink(context, w) } }, enabled = !busy) { Text(beta190Text("Отключить", "Disconnect", "Відключити", "Trennen", "Odłącz")) }
                        } else WayButton(w, if (me == null) beta190Text("Войти через ${w.title}", "Sign in with ${w.title}", "Увійти через ${w.title}", "Mit ${w.title} anmelden", "Zaloguj przez ${w.title}") else beta190Text("Подключить ${w.title}", "Connect ${w.title}", "Підключити ${w.title}", "${w.title} verbinden", "Połącz ${w.title}"), !busy) { go { val url = Verification.start(context, w); if (!context.browse(url)) { Verification.cancel(context); throw Verification.Refused("no_browser") } } }
                    }
                    if (me != null && me.links.isNotEmpty()) TextButton({ go { Verification.leave(context) } }, Modifier.align(Alignment.CenterHorizontally), !busy, colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)) { Text(beta190Text("Выйти на этом телефоне", "Sign out on this phone", "Вийти на цьому телефоні", "Auf diesem Telefon abmelden", "Wyloguj na tym telefonie")) }
                }
            }
        }
    }
}

/** The platform is open elsewhere. The bot of Telegram gives six digits; the browser comes back by itself. */
@Composable
private fun ColumnScope.Wait(s: SignIn, busy: Boolean, done: (String) -> Unit) {
    val context = LocalContext.current; var code by remember(s.id) { mutableStateOf("") }; val telegram = s.way == Platform.TELEGRAM
    Text(if (telegram) beta190Text("Код из Telegram", "The code from Telegram", "Код із Telegram", "Code aus Telegram", "Kod z Telegrama") else beta190Text("Продолжи в браузере", "Continue in the browser", "Продовж у браузері", "Weiter im Browser", "Kontynuuj w przeglądarce"), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
    Text(if (telegram) beta190Text("Нажми «Запустить» в боте, он пришлёт шесть цифр.", "Press Start in the bot: it sends six digits.", "Натисни «Запустити» в боті, він надішле шість цифр.", "Tippe im Bot auf „Starten“: er schickt sechs Ziffern.", "Naciśnij „Start” w bocie: wyśle sześć cyfr.") else beta190Text("После входа нажми «Открыть AkeHook», и всё закончится само.", "After signing in press “Open AkeHook”; the rest happens by itself.", "Після входу натисни «Відкрити AkeHook», і все завершиться само.", "Tippe danach auf „AkeHook öffnen“, der Rest geschieht von selbst.", "Potem naciśnij „Otwórz AkeHook”, reszta stanie się sama."), color = MaterialTheme.colorScheme.onSurfaceVariant)
    if (telegram) {
        SmoothOutlinedTextField(code, { new -> code = new.filter(Char::isDigit).take(6); if (code.length == 6 && !busy) done(code) }, Modifier.fillMaxWidth(), singleLine = true, label = { Text(beta190Text("Шесть цифр", "Six digits", "Шість цифр", "Sechs Ziffern", "Sześć cyfr")) }, textStyle = MaterialTheme.typography.headlineSmall.copy(textAlign = TextAlign.Center), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), shape = RoundedCornerShape(18.dp))
        Button({ done(code) }, Modifier.fillMaxWidth().height(52.dp), !busy && code.length == 6) { if (busy) IosSpinner(size = 20.dp) else Text(beta190Text("Войти", "Sign in", "Увійти", "Anmelden", "Zaloguj się"), fontWeight = FontWeight.SemiBold) }
    } else if (busy || s.code != null) IosSpinner(Modifier.align(Alignment.CenterHorizontally), size = 24.dp)
    Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
        TextButton({ context.browse(s.url) }) { Text(beta190Text("Открыть ещё раз", "Open again", "Відкрити ще раз", "Nochmals öffnen", "Otwórz ponownie")) }
        TextButton({ Verification.cancel(context) }) { Text(beta190Text("Отмена", "Cancel", "Скасувати", "Abbrechen", "Anuluj")) }
    }
}

@Composable
private fun ColumnScope.Name(s: SignIn, busy: Boolean, done: (String) -> Unit) {
    val context = LocalContext.current; var name by remember(s.id) { mutableStateOf(s.name.orEmpty().take(32)) }
    Text(beta190Text("Как тебя зовут?", "What is your name?", "Як тебе звати?", "Wie heißt du?", "Jak masz na imię?"), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
    SmoothOutlinedTextField(name, { name = it.take(32) }, Modifier.fillMaxWidth(), singleLine = true, label = { Text(beta190Text("Имя", "Name", "Ім'я", "Name", "Nazwa")) }, shape = RoundedCornerShape(18.dp))
    Button({ done(name) }, Modifier.fillMaxWidth().height(52.dp), !busy && name.trim().length >= 2) { if (busy) IosSpinner(size = 20.dp) else Text(beta190Text("Готово", "Done", "Готово", "Fertig", "Gotowe"), fontWeight = FontWeight.SemiBold) }
    TextButton({ Verification.cancel(context) }, Modifier.align(Alignment.CenterHorizontally)) { Text(beta190Text("Отмена", "Cancel", "Скасувати", "Abbrechen", "Anuluj")) }
}
