package com.lormusic.app.voids

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.lormusic.app.beta190Text
import com.lormusic.app.browser.WebKit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/** The page «Void Linux» of the settings. */
@Composable
internal fun VoidSettings() {
    val context = LocalContext.current; val fits = remember { VoidLinux.fits(context) }
    var on by remember { mutableStateOf(VoidLinux.isWanted(context)) }; var kit by remember { mutableStateOf(WebKit.isOn(context)) }
    val none = beta190Text("Для этого телефона образа нет: нужен 64-битный процессор", "There is no image for this phone: it needs a 64-bit processor", "Для цього телефону образу немає: потрібен 64-бітний процесор", "Für dieses Handy gibt es kein Abbild: es braucht 64 Bit", "Nie ma obrazu dla tego telefonu: potrzebny procesor 64-bitowy")
    // Only while somebody looks at it.
    val told by produceState("", VoidLinux.state) { while (VoidLinux.state is VoidLinux.State.On) { value = withContext(Dispatchers.IO) { VoidLinux.tells() }?.let { " · ${size(it.optLong("got"))} ↓ ${size(it.optLong("sent"))} ↑\n${it.optString("kernel")}" }.orEmpty(); delay(2000) }; value = "" }
    Column(Modifier.clip(RoundedCornerShape(24.dp))) {
        Line(beta190Text("Контейнер", "Container", "Контейнер", "Container", "Kontener"), if (fits) line(VoidLinux.state) + told else none, on && fits, fits) { on = it; VoidLinux.set(context, it) }
        Line(beta190Text("WebKit в браузере", "WebKit in the browser", "WebKit у браузері", "WebKit im Browser", "WebKit w przeglądarce"), if (WebKit.fits()) beta190Text("Страницы рисует движок Safari. Вход в аккаунты остаётся на WebView", "The engine of Safari draws the pages. Sign-ins stay with the WebView", "Сторінки малює рушій Safari. Вхід в акаунти лишається на WebView", "Safaris Engine zeichnet die Seiten. Anmeldungen bleiben beim WebView", "Strony rysuje silnik Safari. Logowanie zostaje w WebView") else beta190Text("Нужен Android 12 и 64-битный процессор", "Needs Android 12 and a 64-bit processor", "Потрібен Android 12 і 64-бітний процесор", "Braucht Android 12 und 64 Bit", "Wymaga Androida 12 i 64 bitów"), kit && WebKit.fits(), WebKit.fits()) { kit = it; WebKit.set(context, it) }
    }
}

private fun size(b: Long) = if (b >= 1 shl 20) "%.1f MB".format(b / 1048576.0) else "${b / 1024} KB"

@Composable
private fun line(s: VoidLinux.State): String = when (s) {
    VoidLinux.State.Off -> beta190Text("Выключен", "Off", "Вимкнено", "Aus", "Wyłączony")
    is VoidLinux.State.Unpacking -> beta190Text("Распаковывается", "Unpacking", "Розпаковується", "Wird entpackt", "Rozpakowuje się") + " ${(s.part * 100).toInt()}%"
    VoidLinux.State.Starting -> beta190Text("Запускается", "Starting", "Запускається", "Startet", "Uruchamia się")
    is VoidLinux.State.On -> beta190Text("Вся сеть идёт через Void", "The whole network goes through Void", "Уся мережа йде через Void", "Das ganze Netz geht durch Void", "Cała sieć idzie przez Void")
    is VoidLinux.State.Failed -> beta190Text("Не запустился, приложение ходит в сеть само", "It did not start, the app uses the network by itself", "Не запустився, застосунок виходить у мережу сам", "Nicht gestartet, die App geht selbst ins Netz", "Nie uruchomił się, aplikacja łączy się sama")
}

@Composable
private fun Line(title: String, says: String, on: Boolean, can: Boolean, turn: (Boolean) -> Unit) = ListItem(
    colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
    headlineContent = { Text(title) }, supportingContent = { Text(says) }, trailingContent = { Switch(on, null, enabled = can) },
    modifier = Modifier.toggleable(on, enabled = can, role = Role.Switch, onValueChange = turn))
