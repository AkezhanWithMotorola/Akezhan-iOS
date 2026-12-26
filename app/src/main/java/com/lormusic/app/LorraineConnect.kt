package com.lormusic.app

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.lormusic.app.ui.components.IosPromptDialog
import com.lormusic.app.ui.components.IosSpinner
import com.lormusic.app.ui.components.SmoothOutlinedTextField
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

@Composable
internal fun failureText(failure: Throwable?): String = when ((failure as? LorraineFailure)?.reason) {
    LorraineFailure.Reason.KEY -> beta190Text("Ключ не подошёл. Проверь его и подключи снова.", "The key was refused. Check it and connect again.", "Ключ не підійшов. Перевір його та підключи знову.", "Der Schlüssel wurde abgelehnt. Prüfe ihn und verbinde erneut.", "Klucz odrzucony. Sprawdź go i połącz ponownie.")
    LorraineFailure.Reason.BUSY -> beta190Text("Лимит запросов исчерпан. Попробуй чуть позже.", "The request limit is reached. Try again a little later.", "Ліміт запитів вичерпано. Спробуй трохи пізніше.", "Das Anfragelimit ist erreicht. Versuche es später.", "Limit zapytań wyczerpany. Spróbuj później.")
    LorraineFailure.Reason.PICTURE -> beta190Text("Эта модель не умеет смотреть фото. Подключи другой сервис.", "This model cannot see photos. Connect another service.", "Ця модель не вміє дивитися фото. Підключи інший сервіс.", "Dieses Modell kann keine Fotos sehen. Verbinde einen anderen Dienst.", "Ten model nie widzi zdjęć. Połącz inną usługę.")
    LorraineFailure.Reason.MODEL -> beta190Text("Модель не найдена. Оставь поле модели пустым.", "The model was not found. Leave the model field empty.", "Модель не знайдено. Залиш поле моделі порожнім.", "Modell nicht gefunden. Lass das Modellfeld leer.", "Nie znaleziono modelu. Zostaw pole modelu puste.")
    else -> beta190Text("Сервер не отвечает. Проверь интернет или подключи свой ключ.", "The server does not answer. Check the internet or connect your own key.", "Сервер не відповідає. Перевір інтернет або підключи свій ключ.", "Der Server antwortet nicht. Prüfe das Internet oder verbinde deinen Schlüssel.", "Serwer nie odpowiada. Sprawdź internet lub połącz własny klucz.")
}

@Composable
internal fun connectionLabel() = beta190Text("Подключение ИИ", "AI connection", "Підключення ШІ", "KI-Verbindung", "Połączenie AI")

/** Asks for a key of a free service, tries it and only then remembers it. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun LorraineConnectDialog(links: LorraineLinks, close: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val own = links.own
    var service by remember { mutableStateOf(LorraineService.entries.firstOrNull { it.base == own?.base } ?: LorraineService.GROQ) }
    var key by remember { mutableStateOf("") }
    var model by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var failure by remember { mutableStateOf<Throwable?>(null) }
    IosPromptDialog(
        title = connectionLabel(),
        confirmLabel = beta190Text("Подключить", "Connect", "Підключити", "Verbinden", "Połącz"),
        cancelLabel = beta190Text("Закрыть", "Close", "Закрити", "Schließen", "Zamknij"),
        confirmEnabled = key.isNotBlank() && !busy,
        onDismiss = close,
        inScene = false,
        onConfirm = {
            busy = true
            failure = null
            scope.launch {
                try {
                    links.save(connectLorraine(service, key.trim(), model.trim()))
                    close()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    failure = e
                } finally {
                    busy = false
                }
            }
        },
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
                if (own != null) beta190Text("Сейчас: %s", "Now: %s", "Зараз: %s", "Jetzt: %s", "Teraz: %s").replace("%s", (LorraineService.entries.firstOrNull { it.base == own.base }?.label ?: "") + " · " + own.model)
                else if (BuildConfig.LORRAINE_ENDPOINT.isNotBlank()) beta190Text("Сейчас: сервер LorMusic. Со своим ключом ответы не зависят от него.", "Now: the LorMusic server. With your own key the answers do not depend on it.", "Зараз: сервер LorMusic. Зі своїм ключем відповіді від нього не залежать.", "Jetzt: LorMusic-Server. Mit eigenem Schlüssel bist du unabhängig davon.", "Teraz: serwer LorMusic. Z własnym kluczem odpowiedzi od niego nie zależą.")
                else beta190Text("Lorraine нужен ключ ИИ-сервиса.", "Lorraine needs a key of an AI service.", "Lorraine потрібен ключ ШІ-сервісу.", "Lorraine braucht den Schlüssel eines KI-Dienstes.", "Lorraine potrzebuje klucza usługi AI."),
                style = MaterialTheme.typography.bodyMedium)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                LorraineService.entries.forEach { FilterChip(service == it, { service = it; failure = null }, { Text(it.label) }, enabled = !busy) }
            }
            SmoothOutlinedTextField(key, { key = it.take(400); failure = null }, Modifier.fillMaxWidth(), enabled = !busy, singleLine = true,
                label = { Text(beta190Text("Ключ API", "API key", "Ключ API", "API-Schlüssel", "Klucz API")) }, isError = failure != null,
                visualTransformation = PasswordVisualTransformation(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password))
            var page by remember { mutableStateOf<String?>(null) }
            page?.let { com.lormusic.app.browser.PageDialog(it) { page = null } }
            TextButton({ page = service.keys }, contentPadding = PaddingValues(0.dp)) {
                Text(beta190Text("Получить ключ %s", "Get a %s key", "Отримати ключ %s", "%s-Schlüssel holen", "Zdobądź klucz %s").replace("%s", service.label))
            }
            SmoothOutlinedTextField(model, { model = it.take(120); failure = null }, Modifier.fillMaxWidth(), enabled = !busy, singleLine = true,
                label = { Text(beta190Text("Модель (необязательно)", "Model (optional)", "Модель (необов'язково)", "Modell (optional)", "Model (opcjonalnie)")) })
            Text(beta190Text("Вопросы и фото уходят выбранному сервису. Ключ хранится зашифрованным только на этом телефоне.", "Questions and photos go to the chosen service. The key stays encrypted on this phone only.", "Запитання й фото надходять обраному сервісу. Ключ зберігається зашифрованим лише на цьому телефоні.", "Fragen und Fotos gehen an den gewählten Dienst. Der Schlüssel bleibt verschlüsselt nur auf diesem Telefon.", "Pytania i zdjęcia trafiają do wybranej usługi. Klucz pozostaje zaszyfrowany tylko na tym telefonie."),
                style = MaterialTheme.typography.bodySmall)
            if (failure != null) Text(failureText(failure), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
            if (busy) IosSpinner()
            if (own != null) TextButton({ links.save(null) }, enabled = !busy, contentPadding = PaddingValues(0.dp)) {
                Text(beta190Text("Отключить свой ключ", "Remove my key", "Відключити свій ключ", "Meinen Schlüssel entfernen", "Usuń mój klucz"), color = MaterialTheme.colorScheme.error)
            }
        }
    }
}
