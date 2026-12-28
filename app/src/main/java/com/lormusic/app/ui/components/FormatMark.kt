package com.lormusic.app.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lormusic.app.beta190Text
import com.lormusic.app.data.AudioFormats
import com.lormusic.app.model.Song

/** Small marks for the formats which Apple Music has of this album. A touch tells what they mean, and what is really played now. */
@Composable
internal fun FormatMark(song: Song, played: () -> String?, color: Color) {
    val context = LocalContext.current
    LaunchedEffect(song.id) { AudioFormats.learn(context, song) }
    val all = AudioFormats.of(song).orEmpty(); val short = all.filter { it != "Apple Digital Master" }.ifEmpty { all }.take(2)
    var told by remember(song.id) { mutableStateOf(false) }
    AnimatedVisibility(short.isNotEmpty(), enter = fadeIn() + expandHorizontally()) {
        Row(Modifier.padding(start = 10.dp).clip(RoundedCornerShape(6.dp)).clickable { told = true }, Arrangement.spacedBy(5.dp), Alignment.CenterVertically) {
            for (name in short) Text(name, fontSize = 9.5.sp, lineHeight = 12.sp, fontWeight = FontWeight.Bold, color = color, maxLines = 1,
                modifier = Modifier.border(1.dp, color.copy(alpha = color.alpha * .5f), RoundedCornerShape(5.dp)).padding(horizontal = 5.dp, vertical = 2.dp))
        }
    }
    if (told) {
        val now = remember { played() }
        IosAlertDialog(
            title = beta190Text("Форматы", "Formats", "Формати", "Formate", "Formaty"), confirmLabel = "OK", onConfirm = { told = false }, onDismiss = { told = false },
            message = listOfNotNull(
                beta190Text("В Apple Music этот альбом есть в: ", "Apple Music has this album in: ", "В Apple Music цей альбом є в: ", "Apple Music hat dieses Album in: ", "Apple Music ma ten album w: ") + all.joinToString(", ") + ".",
                now?.let { beta190Text("Сейчас играет: ", "Playing now: ", "Зараз грає: ", "Jetzt läuft: ", "Teraz gra: ") + it + "." },
            ).joinToString("\n\n"),
        )
    }
}
