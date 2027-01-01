package com.lormusic.app

import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import com.lormusic.app.swiftui.Items
import com.lormusic.app.swiftui.SwiftAlert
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
    var page by remember { mutableStateOf<String?>(null) }
    SwiftAlert(
        title = connectionLabel(),
        confirmLabel = beta190Text("Подключить", "Connect", "Підключити", "Verbinden", "Połącz"),
        cancelLabel = beta190Text("Закрыть", "Close", "Закрити", "Schließen", "Zamknij"),
        confirmEnabled = key.isNotBlank(),
        onDismiss = close,
        busy = busy,
        stays = false,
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
        message = if (own != null) beta190Text("Сейчас: %s", "Now: %s", "Зараз: %s", "Jetzt: %s", "Teraz: %s").replace("%s", (LorraineService.entries.firstOrNull { it.base == own.base }?.label ?: "") + " · " + own.model)
                else if (BuildConfig.LORRAINE_ENDPOINT.isNotBlank()) beta190Text("Сейчас: сервер LorMusic. Со своим ключом ответы не зависят от него.", "Now: the LorMusic server. With your own key the answers do not depend on it.", "Зараз: сервер LorMusic. Зі своїм ключем відповіді від нього не залежать.", "Jetzt: LorMusic-Server. Mit eigenem Schlüssel bist du unabhängig davon.", "Teraz: serwer LorMusic. Z własnym kluczem odpowiedzi od niego nie zależą.")
                else beta190Text("Lorraine нужен ключ ИИ-сервиса.", "Lorraine needs a key of an AI service.", "Lorraine потрібен ключ ШІ-сервісу.", "Lorraine braucht den Schlüssel eines KI-Dienstes.", "Lorraine potrzebuje klucza usługi AI."),
        items = listOfNotNull(
            Items.choice("", LorraineService.entries.map { it.label }, service.label) { name -> service = LorraineService.entries.first { it.label == name }; failure = null },
            Items.field(beta190Text("Ключ API", "API key", "Ключ API", "API-Schlüssel", "Klucz API"), key, secret = true, wrong = failure != null) { key = it.take(400); failure = null },
            Items.button(beta190Text("Получить ключ %s", "Get a %s key", "Отримати ключ %s", "%s-Schlüssel holen", "Zdobądź klucz %s").replace("%s", service.label)) { page = service.keys },
            Items.field(beta190Text("Модель (необязательно)", "Model (optional)", "Модель (необов'язково)", "Modell (optional)", "Model (opcjonalnie)"), model) { model = it.take(120); failure = null },
            Items.note(beta190Text("Вопросы и фото уходят выбранному сервису. Ключ хранится зашифрованным только на этом телефоне.", "Questions and photos go to the chosen service. The key stays encrypted on this phone only.", "Запитання й фото надходять обраному сервісу. Ключ зберігається зашифрованим лише на цьому телефоні.", "Fragen und Fotos gehen an den gewählten Dienst. Der Schlüssel bleibt verschlüsselt nur auf diesem Telefon.", "Pytania i zdjęcia trafiają do wybranej usługi. Klucz pozostaje zaszyfrowany tylko na tym telefonie.")),
            if (failure != null) Items.wrong(failureText(failure)) else null,
            if (busy) Items.busy() else null,
            if (own != null) Items.button(beta190Text("Отключить свой ключ", "Remove my key", "Відключити свій ключ", "Meinen Schlüssel entfernen", "Usuń mój klucz"), red = true) { links.save(null) } else null,
        ),
    )
    page?.let { com.lormusic.app.browser.PageDialog(it) { page = null } }
}
