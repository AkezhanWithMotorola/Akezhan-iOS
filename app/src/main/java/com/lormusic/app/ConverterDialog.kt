package com.lormusic.app

import com.lormusic.app.ui.components.SmoothOutlinedTextField
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.*
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel

internal class ConversionJob(application: android.app.Application) : AndroidViewModel(application) {
    var busy by mutableStateOf(false)
        private set
    var status by mutableStateOf("")
    fun start(src: Uri, dest: Uri, tags: Map<String,String>, cover: Uri?, format: AudioExport, bitrate: Int) {
        if (busy) return
        busy = true
        status = ""
        viewModelScope.launch {
            try {
                withContext(Dispatchers.IO) { convertVideo(getApplication(), src, dest, tags, cover, format, bitrate) }
                status = "Аудиофайл сохранён"
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                status = e.localizedMessage ?: "Ошибка конвертации"
            } finally {
                busy = false
            }
        }
    }
}

@Composable
fun ConverterDialog(close: () -> Unit) {
    val context = LocalContext.current
    val job: ConversionJob = viewModel()
    var source by rememberSaveable { mutableStateOf<Uri?>(null) }
    val fields = listOf("INAM" to beta190Text("Название", "Title", "Назва", "Titel", "Tytuł"), "IART" to beta190Text("Исполнитель", "Artist", "Виконавець", "Interpret", "Wykonawca"), "IPRD" to beta190Text("Альбом", "Album", "Альбом", "Album", "Album"), "IGNR" to beta190Text("Жанр", "Genre", "Жанр", "Genre", "Gatunek"), "ICRD" to beta190Text("Год", "Year", "Рік", "Jahr", "Rok"), "ITRK" to beta190Text("Номер трека", "Track number", "Номер треку", "Titelnummer", "Numer utworu"), "ICMT" to beta190Text("Комментарий", "Comment", "Коментар", "Kommentar", "Komentarz"), "ICOP" to beta190Text("Авторские права", "Copyright", "Авторські права", "Urheberrecht", "Prawa autorskie"), "AART" to beta190Text("Исполнитель альбома", "Album artist", "Виконавець альбому", "Albuminterpret", "Wykonawca albumu"), "COMP" to beta190Text("Композитор", "Composer", "Композитор", "Komponist", "Kompozytor"), "LYRI" to beta190Text("Текст песни", "Lyrics", "Текст пісні", "Liedtext", "Tekst utworu"))
    var values by rememberSaveable { mutableStateOf(Array(fields.size) { "" }) }
    val busy = job.busy
    val status = job.status
    var cover by rememberSaveable { mutableStateOf<Uri?>(null) }
    val pickCover = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { if (it != null) cover = it }
    var showVideoPicker by rememberSaveable { mutableStateOf(false) }
    var format by rememberSaveable { mutableStateOf(AudioExport.WAV) }
    var bitrate by rememberSaveable { mutableIntStateOf(160) }
    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(format.mime)) { dest ->
        val src = source
        if (src != null && dest != null) {
            val tags = fields.mapIndexed { i, field -> field.first to values[i] }.toMap()
            job.start(src, dest, tags, cover, format, bitrate * 1000)
        }
    }
    androidx.compose.ui.window.Dialog(onDismissRequest = { if (!busy) close() },
        properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize()) {
            Column(Modifier.fillMaxSize().safeDrawingPadding().imePadding().padding(16.dp)) {
                Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                    Text(beta190Text("Видео в аудио", "Video to audio", "Відео в аудіо", "Video zu Audio", "Wideo na audio"), Modifier.weight(1f), style = MaterialTheme.typography.headlineSmall)
                    TextButton(close, enabled = !busy) { Text(beta190Text("Закрыть", "Close", "Закрити", "Schließen", "Zamknij")) }
                }
                Column(Modifier.weight(1f).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedButton(onClick = { showVideoPicker = true }, enabled = !busy) {
                        Text(if (source == null) beta190Text("Выбрать видео", "Choose video", "Вибрати відео", "Video auswählen", "Wybierz wideo") else beta190Text("Заменить видео", "Replace video", "Замінити відео", "Video ersetzen", "Zmień wideo"))
                    }
                    source?.let { uri ->
                        VideoConversionPreview(uri, busy)
                        Text(beta190Text("Формат аудио", "Audio format", "Формат аудіо", "Audioformat", "Format audio"), style = MaterialTheme.typography.titleMedium)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilterChip(format == AudioExport.WAV, { format = AudioExport.WAV }, { Text("WAV · PCM") }, enabled = !busy)
                            FilterChip(format == AudioExport.AAC, { format = AudioExport.AAC }, { Text("M4A · AAC") }, enabled = !busy)
                        }
                        if (format == AudioExport.AAC) {
                            Text(beta190Text("Битрейт", "Bitrate", "Бітрейт", "Bitrate", "Szybkość transmisji"))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                listOf(96, 160, 256).forEach { rate ->
                                    FilterChip(bitrate == rate, { bitrate = rate }, { Text("$rate кбит/с") }, enabled = !busy)
                                }
                            }
                        }
                        run {
                            Text(beta190Text("Теги", "Tags", "Теги", "Tags", "Tagi"), style = MaterialTheme.typography.titleMedium)
                            TextButton({ pickCover.launch(arrayOf("image/*")) }, enabled = !busy) {
                                Text(if (cover == null) beta190Text("Добавить обложку", "Add artwork", "Додати обкладинку", "Cover hinzufügen", "Dodaj okładkę") else beta190Text("Заменить обложку", "Replace artwork", "Замінити обкладинку", "Cover ersetzen", "Zmień okładkę"))
                            }
                            fields.forEachIndexed { i, field ->
                                SmoothOutlinedTextField(values[i], { text -> values = values.copyOf().also { it[i] = text } },
                                    modifier = Modifier.fillMaxWidth(), label = { Text(field.second) }, enabled = !busy)
                            }
                        }
                    }
                    if (status.isNotEmpty()) Text(status)
                }
                if (showVideoPicker) VideoPicker({ showVideoPicker = false }) { uri, name ->
                    source = uri
                    cover = null
                    values = Array(fields.size) { index -> if (index == 0) name.substringBeforeLast('.') else "" }
                    job.status = ""
                    showVideoPicker = false
                }
                if (busy) Box(Modifier.fillMaxWidth(), androidx.compose.ui.Alignment.Center) { com.lormusic.app.ui.components.IosSpinner() }
                Button({ save.launch(values[0].ifBlank { "Audio" } + "." + format.extension) },
                    modifier = Modifier.fillMaxWidth(), enabled = source != null && !busy) {
                    Text(beta190Text("Сохранить", "Save", "Зберегти", "Speichern", "Zapisz") + " .${format.extension}")
                }
            }
        }
    }
}

@Composable
internal fun VideoConversionPreview(uri: Uri, busy: Boolean, modifier: Modifier = Modifier.fillMaxWidth().height(200.dp)) {
    val context = LocalContext.current
    key(uri) {
        val video = remember { android.widget.VideoView(context) }
        DisposableEffect(video) {
            video.setMediaController(android.widget.MediaController(context).apply { setAnchorView(video) })
            video.setVideoURI(uri)
            onDispose { video.stopPlayback() }
        }
        val lifecycle = androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle
        DisposableEffect(lifecycle, video) {
            val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
                if (event == androidx.lifecycle.Lifecycle.Event.ON_STOP) video.pause()
            }
            lifecycle.addObserver(observer)
            onDispose { lifecycle.removeObserver(observer) }
        }
        LaunchedEffect(busy) { if (busy) video.pause() }
        androidx.compose.ui.viewinterop.AndroidView(factory = { video },
            modifier = modifier)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TextButton({ video.start() }, enabled = !busy) { Text(beta190Text("Воспроизвести", "Play", "Відтворити", "Abspielen", "Odtwórz")) }
            TextButton({ video.pause() }, enabled = !busy) { Text(beta190Text("Пауза", "Pause", "Пауза", "Pause", "Wstrzymaj")) }
        }
    }
}
