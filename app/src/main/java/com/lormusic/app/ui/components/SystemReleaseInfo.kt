package com.lormusic.app.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCopy

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.background
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.Alignment
import androidx.compose.ui.text.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.lormusic.app.model.AppIconOption
import com.lormusic.app.model.LyricLine
import com.lormusic.app.data.LyricsRepository
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.lormusic.app.BuildConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import java.net.HttpURLConnection
import java.net.URL

internal const val APP_REPOSITORY = "https://github.com/AkezhanWithMotorola/Akezhan-iOS"

internal enum class SystemDocument { LICENSE, CHANGELOG }

@Composable
internal fun SystemDocumentScreen(document: SystemDocument, icon: AppIconOption, language: String, close: () -> Unit) {
    val context = LocalContext.current
    val labels = systemLabels(com.lormusic.app.model.LocalStrings.current)
    var message by remember(document, labels) { mutableStateOf(labels.loading) }
    LaunchedEffect(document, labels) {
        message = try {
            withContext(Dispatchers.IO) {
                when (document) {
                    SystemDocument.LICENSE -> context.assets.open("gpl-3.0.txt").bufferedReader().use { it.readText().removePrefix("\uFEFF") }
                    SystemDocument.CHANGELOG -> (
                        runCatching {
                            context.assets.open("release-${BuildConfig.VERSION_NAME}.md").bufferedReader().use { it.readText() }
                        }.getOrNull() ?: findReleaseNotes(BuildConfig.VERSION_NAME)
                    )?.takeIf { it.isNotBlank() }?.let { original ->
                        if (language == "en") original else {
                            val lines = original.lines()
                            val translated = LyricsRepository.translateLyricLines(lines.mapIndexedNotNull { index, line ->
                                if (line.isBlank()) null else LyricLine(index.toLong(), line)
                            }, language).filter { it.isTranslation }.associateBy { it.timeStampMs.toInt() }
                            lines.mapIndexed { index, line -> translated[index]?.content ?: line }.joinToString("\n")
                        }
                    } ?: labels.missing.format(BuildConfig.VERSION_NAME)
                }
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            if (document == SystemDocument.CHANGELOG) labels.historyError else labels.licenseError
        }
    }
    val changelog = document == SystemDocument.CHANGELOG
    val background = MaterialTheme.colorScheme.background
    val glow = when (icon) {
        AppIconOption.REGULAR -> Color(0xFF5489F2)
        AppIconOption.PULSE -> Color(0xFF415DFF)
        AppIconOption.MINIMAL -> Color(0xFF71B9F6)
        AppIconOption.OLD -> Color(0xFF8B62DE)
        AppIconOption.WINTER -> Color(0xFF729FED)
        AppIconOption.VICE_CITY -> Color(0xFFCD478F)
        AppIconOption.MINT -> Color(0xFF58C88C)
        AppIconOption.IOS_STYLE -> Color(0xFF69A8FF)
    }
    val progress = remember(document) { androidx.compose.animation.core.Animatable(0f) }
    LaunchedEffect(document) { progress.animateTo(1f, androidx.compose.animation.core.tween(240)) }
        Surface(Modifier.fillMaxSize().graphicsLayer {
            alpha = progress.value
            translationX = (1f - progress.value) * 20.dp.toPx()
        }, color = background) {
            Column(Modifier.fillMaxSize().then(if (changelog) Modifier.background(
                Brush.verticalGradient(listOf(glow.copy(alpha = .32f), Color.Transparent))
            ) else Modifier).safeDrawingPadding().padding(horizontal = 22.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    IconButton(close, Modifier.liquidGlassBubble(androidx.compose.foundation.shape.CircleShape)) {
                        IosBackChevron()
                    }
                    if (changelog && message !in listOf(labels.loading, labels.historyError, labels.missing.format(BuildConfig.VERSION_NAME))) {
                        Surface(
                            onClick = {
                                context.getSystemService(android.content.ClipboardManager::class.java)
                                    .setPrimaryClip(android.content.ClipData.newPlainText(labels.history, message))
                            },
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.18f)),
                            modifier = Modifier.size(42.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Filled.ContentCopy,
                                    contentDescription = when (language) {
                                        "ru" -> "Скопировать"
                                        "kk" -> "Көшіру"
                                        "uk" -> "Скопіювати"
                                        "de" -> "Kopieren"
                                        "pl" -> "Kopiuj"
                                        else -> "Copy"
                                    },
                                    tint = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    }
                }
                LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp),
                    contentPadding = PaddingValues(vertical = 16.dp)) {
                    if (changelog) item {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                            AppIconVectorPreview(icon, size = 66.dp)
                            Column { Text("AkeHook", style = MaterialTheme.typography.headlineMedium); Text(BuildConfig.VERSION_NAME) }
                        }
                        Spacer(Modifier.height(18.dp))
                        Text(labels.history, style = MaterialTheme.typography.headlineMedium)
                        Text(labels.whatsNew, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    } else item { Text("GNU GPL v3.0", style = MaterialTheme.typography.headlineMedium) }
                    items(if (changelog) message.lines().filter { it.isNotBlank() } else message.split("\n\n")) { line ->
                        if (!changelog) Text(line, fontFamily = FontFamily.Monospace)
                        else {
                            val heading = line.startsWith("#")
                            val text = line.trimStart('#').trimStart().replace(Regex("^[-*] "), "• ")
                            Text(buildAnnotatedString {
                                text.split("**").forEachIndexed { i, span ->
                                    if (i % 2 == 1) withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(span) }
                                    else append(span)
                                }
                            }, style = if (heading) MaterialTheme.typography.titleLarge else MaterialTheme.typography.bodyLarge)
                        }
                    }
                }
            }
        }
}

private fun findReleaseNotes(version: String): String? {
    fun normalized(value: String) = value.trim().lowercase().removePrefix("lormusic").removePrefix("akehook")
        .trim().removePrefix("v").replace(Regex("[ _-]+"), "-")
    var page = 1
    while (true) {
        val connection = (URL("https://api.github.com/repos/AkezhanWithMotorola/Akezhan-iOS/releases?per_page=100&page=$page")
            .openConnection() as HttpURLConnection).apply {
            connectTimeout = 8000
            readTimeout = 8000
            setRequestProperty("Accept", "application/vnd.github+json")
            setRequestProperty("User-Agent", "AkeHook-Android/$version")
        }
        try {
            check(connection.responseCode == 200)
            val releases = JSONArray(connection.inputStream.bufferedReader().use { it.readText() })
            for (index in 0 until releases.length()) {
                val release = releases.getJSONObject(index)
                if (release.optBoolean("draft")) continue
                if (normalized(release.optString("tag_name")) == normalized(version) || normalized(release.optString("name")) == normalized(version)) {
                    return release.optString("body", "").takeUnless { it == "null" }.orEmpty()
                }
            }
            if (releases.length() < 100) return null
            page++
        } finally {
            connection.disconnect()
        }
    }
}

internal data class SystemLabels(
    val openGithub: String, val cancel: String, val open: String, val openError: String,
    val source: String, val license: String, val history: String, val whatsNew: String,
    val loading: String, val missing: String, val noNotes: String, val historyError: String,
    val licenseError: String, val close: String, val build: String,
)

internal fun systemLabels(strings: com.lormusic.app.model.AppStrings): SystemLabels = when (strings) {
    com.lormusic.app.model.StringsEn -> SystemLabels(
        "Open GitHub?", "Cancel", "Open", "Could not open GitHub", "App source code", "License",
        "Changelog", "What’s new in this version", "Loading…", "Version %s is not available on GitHub.",
        "This GitHub release has no notes.", "Could not load the changelog from GitHub.", "Could not open the license.", "Close", "Build"
    )
    com.lormusic.app.model.StringsUk -> SystemLabels(
        "Перейти на GitHub?", "Скасувати", "Перейти", "Не вдалося відкрити GitHub", "Вихідний код застосунку", "Ліцензія",
        "Історія змін", "Що нового в цій версії", "Завантаження…", "Версія %s відсутня на GitHub.",
        "Цей випуск на GitHub не має опису.", "Не вдалося завантажити історію змін із GitHub.", "Не вдалося відкрити ліцензію.", "Закрити", "Збірка"
    )
    com.lormusic.app.model.StringsDe -> SystemLabels(
        "GitHub öffnen?", "Abbrechen", "Öffnen", "GitHub konnte nicht geöffnet werden", "Quellcode der App", "Lizenz",
        "Änderungsverlauf", "Neues in dieser Version", "Wird geladen…", "Version %s ist auf GitHub nicht verfügbar.",
        "Für diese GitHub-Veröffentlichung gibt es keine Versionshinweise.", "Der Änderungsverlauf konnte nicht von GitHub geladen werden.", "Die Lizenz konnte nicht geöffnet werden.", "Schließen", "Build"
    )
    com.lormusic.app.model.StringsPl -> SystemLabels(
        "Otworzyć GitHub?", "Anuluj", "Otwórz", "Nie udało się otworzyć GitHuba", "Kod źródłowy aplikacji", "Licencja",
        "Historia zmian", "Co nowego w tej wersji", "Wczytywanie…", "Wersja %s nie jest dostępna w serwisie GitHub.",
        "To wydanie w serwisie GitHub nie ma opisu.", "Nie udało się pobrać historii zmian z GitHuba.", "Nie udało się otworzyć licencji.", "Zamknij", "Kompilacja"
    )
    com.lormusic.app.model.StringsKk -> SystemLabels(
        "GitHub-қа өтеміз бе?", "Бас тарту", "Өту", "GitHub ашылмады", "Қолданбаның бастапқы коды", "Лицензия",
        "Өзгерістер тарихы", "Бұл нұсқадағы жаңалықтар", "Жүктелуде…", "%s нұсқасы GitHub-та жоқ.",
        "GitHub-тағы бұл шығарылымның сипаттамасы жоқ.", "Өзгерістер тарихын GitHub-тан жүктеу мүмкін болмады.", "Лицензия мәтіні ашылмады.", "Жабу", "Құрастырма"
    )
    else -> SystemLabels(
        "Перейти на GitHub?", "Отмена", "Перейти", "Не удалось открыть GitHub", "Исходный код приложения", "Лицензия",
        "История изменений", "Что нового в этой версии", "Загрузка…", "Версия %s отсутствует на GitHub.",
        "На GitHub опубликован релиз без описания.", "Не удалось загрузить историю изменений с GitHub.", "Не удалось открыть текст лицензии.", "Закрыть", "Сборка"
    )
}
