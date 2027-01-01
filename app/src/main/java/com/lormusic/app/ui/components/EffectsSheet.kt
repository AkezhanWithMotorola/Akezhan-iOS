package com.lormusic.app.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.SpatialAudio
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.lormusic.app.Haptic
import com.lormusic.app.beta190Text
import com.lormusic.app.haptic
import com.lormusic.app.service.Effect
import com.lormusic.app.service.SoundTuning
import com.lormusic.app.ui.components.PhysicsSwitch as Switch

@Composable
internal fun effectName(effect: Effect) = when (effect) {
    Effect.NONE -> beta190Text("Без эффекта", "No effect", "Без ефекту", "Kein Effekt", "Bez efektu")
    Effect.ROOM -> beta190Text("Комната", "Room", "Кімната", "Raum", "Pokój")
    Effect.HALL -> beta190Text("Концертный зал", "Concert hall", "Концертний зал", "Konzertsaal", "Sala koncertowa")
    Effect.CHORUS -> beta190Text("Хорус", "Chorus", "Хорус", "Chorus", "Chorus")
    Effect.FLANGER -> beta190Text("Флэнжер", "Flanger", "Фленжер", "Flanger", "Flanger")
    Effect.VIBRATO -> beta190Text("Вибрато", "Vibrato", "Вібрато", "Vibrato", "Vibrato")
    Effect.UNDERWATER -> beta190Text("Под водой", "Under water", "Під водою", "Unter Wasser", "Pod wodą")
}

/** What the second slider moves: a room has a size, everything that turns has a speed. */
@Composable
private fun sizeName(effect: Effect) = if (effect == Effect.ROOM || effect == Effect.HALL) beta190Text("Размер", "Size", "Розмір", "Größe", "Rozmiar")
    else beta190Text("Скорость", "Speed", "Швидкість", "Tempo", "Szybkość")

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun EffectsSheet(onDismiss: () -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss, shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp), containerColor = MaterialTheme.colorScheme.surfaceContainerHigh) { EffectsPanel() }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun EffectsPanel() {
    val context = LocalContext.current; val view = LocalView.current
    var choice by remember { SoundTuning.start(context); mutableStateOf(SoundTuning.effect) }
    var highs by remember { mutableStateOf(SoundTuning.highs) }
    fun choose(new: com.lormusic.app.service.EffectChoice) { choice = new; SoundTuning.choose(new) }
    Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 20.dp, vertical = 6.dp).verticalScroll(rememberScrollState())) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(Modifier.size(42.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primaryContainer), Alignment.Center) {
                Icon(Icons.Outlined.SpatialAudio, null, Modifier.size(24.dp), MaterialTheme.colorScheme.primary)
            }
            Column {
                Text(beta190Text("Звук и эффекты", "Sound and effects", "Звук та ефекти", "Klang und Effekte", "Dźwięk i efekty"), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Text(effectName(choice.effect), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Spacer(Modifier.height(16.dp))
        Surface(shape = RoundedCornerShape(22.dp), color = MaterialTheme.colorScheme.surfaceContainerLowest) {
            Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Column(Modifier.weight(1f)) {
                    Text(beta190Text("Улучшение звука", "Better sound", "Покращення звуку", "Besserer Klang", "Lepszy dźwięk"), style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
                    Text(beta190Text("ИИ возвращает высокие частоты, которые срезало сжатие MP3 и AAC", "AI gives back the high notes which MP3 and AAC cut off", "ШІ повертає високі частоти, які зрізало стиснення MP3 та AAC", "KI bringt die Höhen zurück, die MP3 und AAC abgeschnitten haben", "AI przywraca wysokie tony, które obcięły MP3 i AAC"),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Switch(highs, { highs = it; SoundTuning.giveHighs(it) })
            }
        }
        Spacer(Modifier.height(14.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Effect.entries.forEach { effect ->
                FilterChip(selected = choice.effect == effect, onClick = { view.haptic(Haptic.TAP); choose(choice.copy(effect = effect)) }, label = { Text(effectName(effect)) }, shape = RoundedCornerShape(14.dp))
            }
        }
        AnimatedVisibility(choice.effect != Effect.NONE) {
            Surface(Modifier.fillMaxWidth().padding(top = 10.dp), shape = RoundedCornerShape(22.dp), color = MaterialTheme.colorScheme.surfaceContainerLowest) {
                Column(Modifier.padding(14.dp)) {
                    Knob(beta190Text("Сила", "Strength", "Сила", "Stärke", "Siła"), choice.amount) { choose(choice.copy(amount = it)) }
                    Spacer(Modifier.height(8.dp))
                    Knob(sizeName(choice.effect), choice.size) { choose(choice.copy(size = it)) }
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        var own by remember { mutableStateOf(SoundTuning.wantsOwn()) }
        Surface(shape = RoundedCornerShape(22.dp), color = MaterialTheme.colorScheme.surfaceContainerLowest) {
            Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Column(Modifier.weight(1f)) {
                    Text(beta190Text("Свой проигрыватель", "Own player", "Власний програвач", "Eigener Player", "Własny odtwarzacz"), style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
                    Text(if (own != SoundTuning.own) beta190Text("Изменится, когда приложение запустится заново", "Changes when the app starts again", "Зміниться, коли застосунок запуститься знову", "Ändert sich beim nächsten Start der App", "Zmieni się po ponownym uruchomieniu aplikacji")
                        else beta190Text("Звуковая шина на Swift. Если выключить, играет Media3", "A sound bus in Swift. Switched off, Media3 plays", "Звукова шина на Swift. Якщо вимкнути, грає Media3", "Ein Klangbus in Swift. Ausgeschaltet spielt Media3", "Szyna dźwięku w Swift. Po wyłączeniu gra Media3"),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Switch(own, { own = it; SoundTuning.giveOwn(it); view.haptic(Haptic.TAP) })
            }
        }
        Spacer(Modifier.height(16.dp))
    }
}

@Composable
private fun Knob(name: String, value: Float, onChange: (Float) -> Unit) {
    Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
        Text(name, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
        Text("${(value * 100).toInt()}%", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
    }
    // Every new value builds the effect anew, so it is done in steps of five hundredths.
    AdaptiveGlassSlider(value = value, onValueChange = { val v = Math.round(it * 20) / 20f; if (v != value) onChange(v) }, valueRange = 0f..1f, steps = 19, modifier = Modifier.fillMaxWidth())
}
