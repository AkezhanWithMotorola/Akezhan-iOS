package com.lormusic.app.ui.components

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.EmojiEmotions
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Keyboard
import androidx.compose.material.icons.filled.ScreenRotation
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material.icons.filled.Vibration
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import com.lormusic.app.AppNotices
import com.lormusic.app.KeyClicks
import com.lormusic.app.NoticeSwitches
import com.lormusic.app.beta190Text
import com.lormusic.app.ui.theme.EmojiFont
import kotlinx.coroutines.launch

/** Rows for the System page: notices, Lorraine's sounds and the emoji font. */
@Composable
internal fun NoticeSettings(divider: @Composable () -> Unit) {
    val context = LocalContext.current
    val switches = remember { NoticeSwitches.of(context) }
    Toggle(Icons.Filled.EmojiEvents, beta190Text("Уведомления о достижениях", "Achievement notifications", "Сповіщення про досягнення", "Mitteilungen über Erfolge", "Powiadomienia o osiągnięciach"),
        null, switches.achievements, switches::achievements)
    divider()
    Toggle(Icons.Filled.SystemUpdate, beta190Text("Уведомления об обновлениях", "Update notifications", "Сповіщення про оновлення", "Mitteilungen über Updates", "Powiadomienia o aktualizacjach"),
        beta190Text("Проверять новую версию раз в день", "Check for a new version once a day", "Перевіряти нову версію раз на день", "Einmal täglich nach einer neuen Version suchen", "Sprawdzaj nową wersję raz dziennie"),
        switches.updates) { switches.updates(it); AppNotices.schedule(context, it) }
    divider()
    Toggle(Icons.Filled.GraphicEq, beta190Text("Звуки Lorraine", "Lorraine sounds", "Звуки Lorraine", "Lorraine-Klänge", "Dźwięki Lorraine"),
        null, switches.sounds, switches::sounds)
    divider()
    Toggle(Icons.Filled.Keyboard, beta190Text("Звуки клавиатуры", "Keyboard sounds", "Звуки клавіатури", "Tastaturtöne", "Dźwięki klawiatury"),
        beta190Text("Щелчки при вводе в LorMusic. Выключи звук самой клавиатуры, иначе будут слышны оба", "Clicks while you type in LorMusic. Turn off the sound of your keyboard, or you will hear both", "Клацання під час введення в LorMusic. Вимкни звук самої клавіатури, інакше буде чути обидва", "Klicks beim Tippen in LorMusic. Schalte den Ton deiner Tastatur aus, sonst hörst du beide", "Kliknięcia podczas pisania w LorMusic. Wyłącz dźwięk klawiatury, inaczej usłyszysz oba"),
        switches.keys) { switches.keys(it); if (it) KeyClicks.prepare(context) }
    divider()
    Toggle(Icons.Filled.Vibration, beta190Text("Тактильный отклик", "Haptics", "Тактильний відгук", "Haptik", "Haptyka"),
        beta190Text("Кнопки, тумблеры и ползунки отвечают на касание", "Buttons, switches and sliders answer the touch", "Кнопки, перемикачі та повзунки відповідають на дотик", "Tasten, Schalter und Regler antworten auf Berührung", "Przyciski, przełączniki i suwaki odpowiadają na dotyk"),
        switches.haptics, switches::haptics)
    if (remember { hasTilt(context) }) {
        divider()
        Toggle(Icons.Filled.ScreenRotation, beta190Text("Параллакс", "Parallax", "Паралакс", "Parallaxe", "Paralaksa"),
            beta190Text("Обложки сдвигаются при наклоне телефона", "Covers move when you tilt the phone", "Обкладинки зсуваються при нахилі телефону", "Cover bewegen sich beim Neigen des Telefons", "Okładki przesuwają się przy przechylaniu telefonu"),
            switches.parallax, switches::parallax)
    }
    if (EmojiFont.supported) {
        divider()
        EmojiRow()
    }
}

@Composable
private fun Toggle(icon: ImageVector, title: String, about: String?, on: Boolean, change: (Boolean) -> Unit) = ListItem(
    colors = ListItemDefaults.colors(containerColor = Color.Transparent),
    headlineContent = { Text(title) },
    supportingContent = about?.let { { Text(it) } },
    leadingContent = { Icon(icon, null) },
    trailingContent = { PhysicsSwitch(on, change) },
)

@Composable
private fun EmojiRow() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    val wrong = beta190Text("В этом файле нет цветных эмодзи", "This file has no color emoji", "У цьому файлі немає кольорових емодзі", "Diese Datei enthält keine farbigen Emojis", "Ten plik nie zawiera kolorowych emoji")
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            busy = true
            val done = try { EmojiFont.import(context, uri) } finally { busy = false }
            if (!done) Toast.makeText(context, wrong, Toast.LENGTH_LONG).show()
        }
    }
    val custom = EmojiFont.file != null
    ListItem(
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        headlineContent = { Text(beta190Text("Шрифт эмодзи", "Emoji font", "Шрифт емодзі", "Emoji-Schrift", "Czcionka emoji") + "  😀🎧❤️🔥") },
        supportingContent = { Text(if (custom) beta190Text("Свой файл · нажми, чтобы заменить", "Your file · tap to replace", "Власний файл · натисни, щоб замінити", "Eigene Datei · zum Ersetzen tippen", "Własny plik · dotknij, aby zmienić")
            else beta190Text("Системный · выбери файл .ttf", "System · choose a .ttf file", "Системний · вибери файл .ttf", "System · .ttf-Datei wählen", "Systemowa · wybierz plik .ttf")) },
        leadingContent = { Icon(Icons.Filled.EmojiEmotions, null) },
        trailingContent = {
            if (busy) IosSpinner()
            else if (custom) TextButton({ EmojiFont.reset() }) { Text(beta190Text("Сбросить", "Reset", "Скинути", "Zurücksetzen", "Resetuj")) }
        },
        modifier = Modifier.clickable(enabled = !busy) { picker.launch(arrayOf("font/*", "application/x-font-ttf", "application/octet-stream", "*/*")) },
    )
}
