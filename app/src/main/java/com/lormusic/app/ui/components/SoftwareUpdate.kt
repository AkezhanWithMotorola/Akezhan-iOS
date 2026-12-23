package com.lormusic.app.ui.components

import android.text.format.Formatter
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.*
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lormusic.app.AppNotices
import com.lormusic.app.BuildConfig
import com.lormusic.app.Haptic
import com.lormusic.app.NoticeSwitches
import com.lormusic.app.beta190Text
import com.lormusic.app.haptic
import com.lormusic.app.data.AppUpdateInfo
import com.lormusic.app.data.UpdateState
import com.lormusic.app.model.AppIconOption
import com.lormusic.app.model.AppLanguage
import java.io.File

/** The row which opens the page; the window grows out of it. Null when a banner or a notification did. */
internal object SoftwareUpdateOrigin { var row by mutableStateOf<Rect?>(null) }

/** Colors of the page: grouped settings of iOS, or those of the theme when the user prefers Material You. */
private class Ink(val page: Color, val card: Color, val text: Color, val faint: Color, val line: Color, val blue: Color, val onBlue: Color)

@Composable
private fun ink(): Ink {
    val scheme = MaterialTheme.colorScheme
    return when {
        LocalPureMaterialYou.current -> Ink(scheme.surfaceContainerLow, scheme.surfaceContainerHighest, scheme.onSurface, scheme.onSurfaceVariant, scheme.outlineVariant, scheme.primary, scheme.onPrimary)
        scheme.background.luminance() > .5f -> Ink(Color(0xFFF2F2F7), Color.White, Color.Black, Color(0xFF8A8A8E), Color(0x1F3C3C43), Color(0xFF0088FF), Color.White)
        else -> Ink(Color.Black, Color(0xFF1C1C1E), Color.White, Color(0xFF98989F), Color(0x33545458), Color(0xFF0091FF), Color.White)
    }
}

private enum class Page { MAIN, AUTOMATIC, BETA }

/** What the page shows for a state; downloading and waiting to install look like the offer itself. */
internal enum class UpdateFace { CHECKING, OFFER, CURRENT, FAILED }

internal fun updateFace(state: UpdateState, info: AppUpdateInfo?) = when (state) {
    UpdateState.Checking -> UpdateFace.CHECKING
    UpdateState.UpToDate -> UpdateFace.CURRENT
    UpdateState.Idle -> if (info != null) UpdateFace.OFFER else UpdateFace.CURRENT
    is UpdateState.Error -> if (info != null) UpdateFace.OFFER else UpdateFace.FAILED
    else -> if (info != null) UpdateFace.OFFER else UpdateFace.FAILED
}

/** "Software Update" of iOS 27 for LorMusic. */
@Composable
internal fun SoftwareUpdateScreen(
    state: UpdateState,
    info: AppUpdateInfo?,
    icon: AppIconOption,
    language: AppLanguage,
    beta: Boolean,
    onBeta: (Boolean) -> Unit,
    onDownload: () -> Unit,
    onInstall: (File) -> Unit,
    onRetry: () -> Unit,
    onDocument: (SystemDocument) -> Unit,
    onBack: () -> Unit,
) {
    val ink = ink()
    val switches = NoticeSwitches.of(LocalContext.current)
    val view = LocalView.current
    var page by rememberSaveable { mutableStateOf(Page.MAIN) }
    val automatic = beta190Text("Автообновление", "Automatic Updates", "Автооновлення", "Automatische Updates", "Automatyczne uaktualnienia")
    val betaTitle = beta190Text("Бета-версии", "Beta Updates", "Бета-версії", "Beta-Updates", "Uaktualnienia beta")
    val on = beta190Text("Вкл.", "On", "Увімк.", "Ein", "Wł.")
    val off = beta190Text("Выкл.", "Off", "Вимк.", "Aus", "Wył.")
    if (page != Page.MAIN) PreviewBackHandler(previewOverride = {}) { page = Page.MAIN }

    Column(Modifier.fillMaxSize().background(ink.page).statusBarsPadding()) {
        Box(Modifier.fillMaxWidth().padding(horizontal = 16.dp).height(60.dp), Alignment.Center) {
            Text(
                when (page) {
                    Page.MAIN -> beta190Text("Обновление ПО", "Software Update", "Оновлення ПЗ", "Softwareupdate", "Uaktualnienia")
                    Page.AUTOMATIC -> automatic
                    Page.BETA -> betaTitle
                },
                Modifier.padding(horizontal = 52.dp).semantics { heading() }, ink.text, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
            Box(
                Modifier.align(Alignment.CenterStart).size(44.dp)
                    .shadow(6.dp, CircleShape, ambientColor = Color.Black.copy(alpha = .10f), spotColor = Color.Black.copy(alpha = .10f))
                    .background(ink.card, CircleShape).border(.5.dp, ink.line, CircleShape).clip(CircleShape)
                    .clickable(role = Role.Button) { view.haptic(Haptic.TAP); if (page == Page.MAIN) onBack() else page = Page.MAIN },
                Alignment.Center,
            ) { IosBackChevron(Modifier.offset(x = (-1).dp), ink.text) }
        }
        AnimatedContent(page, Modifier.fillMaxSize().clipToBounds(), {
            val inward = targetState != Page.MAIN
            (slideInHorizontally(spring(.95f, 380f)) { if (inward) it else -it / 4 } + fadeIn(tween(180)))
                .togetherWith(slideOutHorizontally(spring(1f, 380f)) { if (inward) -it / 4 else it } + fadeOut(tween(180)))
        }, label = "updatePage") { shown ->
            when (shown) {
                Page.MAIN -> Main(ink, state, info, icon, language, onDownload, onInstall, onRetry, onDocument) { offer ->
                    Group(ink, if (offer) 26.dp else 28.dp) {
                        Row(ink, automatic, value = if (switches.updates) on else off) { page = Page.AUTOMATIC }
                        // Like in Settings, the channel is offered here only together with an update.
                        if (offer) {
                            Line(ink)
                            Row(ink, betaTitle, if (beta) beta190Text("Предварительные версии", "Pre-release versions", "Попередні версії", "Vorabversionen", "Wersje wstępne") else off) { page = Page.BETA }
                        }
                    }
                }
                Page.AUTOMATIC -> Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
                    Spacer(Modifier.height(12.dp))
                    Group(ink) { Choice(ink, automatic, switches.updates) { switches.updates(it); AppNotices.schedule(view.context, it) } }
                    Note(ink, beta190Text(
                        "LorMusic раз в день ищет новую версию и сообщает о ней. Перед установкой Android всегда спрашивает разрешение.",
                        "LorMusic looks for a new version once a day and tells you about it. Android always asks before it installs.",
                        "LorMusic раз на день шукає нову версію і повідомляє про неї. Перед установленням Android завжди питає дозвіл.",
                        "LorMusic sucht einmal täglich nach einer neuen Version und meldet sie. Vor der Installation fragt Android immer nach.",
                        "LorMusic raz dziennie szuka nowej wersji i o niej informuje. Przed instalacją Android zawsze pyta o zgodę."))
                    Spacer(Modifier.height(22.dp))
                    Group(ink) { Row(ink, betaTitle, value = if (beta) on else off) { page = Page.BETA } }
                }
                Page.BETA -> Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
                    Spacer(Modifier.height(12.dp))
                    Group(ink) { Choice(ink, betaTitle, beta, onBeta) }
                    Note(ink, beta190Text(
                        "Предварительные версии выходят раньше, но в них могут быть ошибки.", "Pre-release versions come first but may contain errors.",
                        "Попередні версії виходять раніше, але можуть містити помилки.", "Vorabversionen erscheinen früher, können aber Fehler enthalten.",
                        "Wersje wstępne ukazują się wcześniej, ale mogą zawierać błędy."))
                }
            }
        }
    }
}

@Composable
private fun Main(
    ink: Ink, state: UpdateState, info: AppUpdateInfo?, icon: AppIconOption, language: AppLanguage,
    onDownload: () -> Unit, onInstall: (File) -> Unit, onRetry: () -> Unit, onDocument: (SystemDocument) -> Unit,
    options: @Composable (offer: Boolean) -> Unit,
) {
    val face = updateFace(state, info)
    val view = LocalView.current
    LaunchedEffect(state is UpdateState.ReadyToInstall) { if (state is UpdateState.ReadyToInstall) view.haptic(Haptic.SUCCESS) }
    if (face == UpdateFace.OFFER) return Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
        Spacer(Modifier.height(12.dp))
        options(true)
        Spacer(Modifier.height(14.dp))
        Offer(ink, state, info!!, icon, language, onDownload, onInstall)
        val terms = "GNU GPL v3.0"
        Text(buildAnnotatedString {
            append(beta190Text("Обновляя приложение, ты принимаешь условия", "By updating, you agree to the", "Оновлюючи застосунок, ти приймаєш умови", "Mit dem Update akzeptierst du die", "Uaktualniając, akceptujesz warunki"))
            append(" ")
            withLink(LinkAnnotation.Clickable("terms", TextLinkStyles(SpanStyle(ink.blue))) { onDocument(SystemDocument.LICENSE) }) { append(terms) }
            append(".")
        }, Modifier.padding(horizontal = 16.dp, vertical = 10.dp), ink.faint, fontSize = 13.sp, lineHeight = 18.sp)
        Spacer(Modifier.navigationBarsPadding().height(24.dp))
    }
    Box(Modifier.fillMaxSize()) {
        Column(Modifier.padding(horizontal = 16.dp)) { Spacer(Modifier.height(12.dp)); options(false) }
        AnimatedContent(face, Modifier.align(Alignment.Center).padding(horizontal = 32.dp).padding(bottom = 60.dp),
            { fadeIn(tween(260)) togetherWith fadeOut(tween(160)) }, Alignment.Center, label = "updateFace") { shown ->
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                when (shown) {
                    UpdateFace.CHECKING -> {
                        IosSpinner(size = 32.dp, color = ink.faint)
                        Spacer(Modifier.height(16.dp))
                        Text(beta190Text("Проверка обновлений…", "Checking for updates…", "Перевірка оновлень…", "Suche nach Updates …", "Szukanie uaktualnień…"), color = ink.faint, fontSize = 17.sp)
                    }
                    UpdateFace.FAILED -> {
                        Text(beta190Text("Не удалось проверить обновления", "Could not check for updates", "Не вдалося перевірити оновлення", "Suche fehlgeschlagen", "Nie udało się sprawdzić uaktualnień"),
                            color = ink.text, fontSize = 20.sp, lineHeight = 25.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
                        Spacer(Modifier.height(4.dp))
                        Text(beta190Text("Проверь подключение и попробуй ещё раз.", "Check your connection and try again.", "Перевір з'єднання та спробуй ще раз.", "Prüfe die Verbindung und versuche es erneut.", "Sprawdź połączenie i spróbuj ponownie."),
                            color = ink.faint, fontSize = 17.sp, lineHeight = 22.sp, textAlign = TextAlign.Center)
                        Spacer(Modifier.height(18.dp))
                        Link(ink, beta190Text("Повторить", "Try Again", "Повторити", "Erneut versuchen", "Spróbuj ponownie"), action = onRetry)
                    }
                    else -> {
                        Tick()
                        Spacer(Modifier.height(18.dp))
                        Text(beta190Text("Установлена последняя версия LorMusic", "LorMusic is up to date", "Встановлено останню версію LorMusic", "LorMusic ist auf dem neuesten Stand", "LorMusic jest aktualny"),
                            color = ink.text, fontSize = 20.sp, lineHeight = 25.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
                        Text("LorMusic ${BuildConfig.VERSION_NAME}", color = ink.faint, fontSize = 19.sp, lineHeight = 26.sp)
                        Spacer(Modifier.height(18.dp))
                        Link(ink, beta190Text("Подробнее", "More Details", "Докладніше", "Weitere Details", "Więcej szczegółów")) { onDocument(SystemDocument.CHANGELOG) }
                    }
                }
            }
        }
    }
}

@Composable
private fun Offer(ink: Ink, state: UpdateState, info: AppUpdateInfo, icon: AppIconOption, language: AppLanguage, onDownload: () -> Unit, onInstall: (File) -> Unit) {
    val context = LocalContext.current
    val switches = NoticeSwitches.of(context)
    val code = language.contentLanguageCode
    val notes by produceState(info.changelog, info.changelog, code) {
        if (code != "en") value = runCatching { translateChangelog(info.changelog, code) }.getOrDefault(info.changelog)
    }
    var whole by rememberSaveable(info.versionName) { mutableStateOf(false) }
    Group(ink, 26.dp) {
        Column(Modifier.padding(start = 14.dp, end = 14.dp, top = 14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                AppIconVectorPreview(icon, size = 58.dp, cornerRadius = 14.dp)
                Spacer(Modifier.width(12.dp))
                Column {
                    Text("LorMusic ${info.versionName}", color = ink.text, fontSize = 18.sp, lineHeight = 23.sp, fontWeight = FontWeight.Bold)
                    if (info.size > 0) Text(Formatter.formatShortFileSize(context, info.size), color = ink.text, fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.Medium)
                }
            }
            Spacer(Modifier.height(12.dp))
            // The unfolded text is as long as the release notes; folded it ends inside a line, so that one sees there is more.
            Box(Modifier.fillMaxWidth().animateContentSize(spring(.9f, 300f)).then(if (whole) Modifier else Modifier.heightIn(max = 258.dp)).clipToBounds()) {
                CompositionLocalProvider(LocalContentColor provides ink.text) {
                    MarkdownText(notes, if (whole) Modifier else Modifier.wrapContentHeight(Alignment.Top, unbounded = true))
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        Line(ink, 0.dp)
        Column(Modifier.fillMaxWidth().padding(14.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            when (state) {
                is UpdateState.Downloading -> Loading(ink, state)
                is UpdateState.ReadyToInstall -> Pill(ink, beta190Text("Установить сейчас", "Install Now", "Встановити зараз", "Jetzt installieren", "Zainstaluj teraz")) { onInstall(state.apkFile) }
                else -> {
                    if (state is UpdateState.Error) Text(beta190Text("Не удалось скачать обновление", "Could not download the update", "Не вдалося завантажити оновлення", "Update konnte nicht geladen werden", "Nie udało się pobrać uaktualnienia"),
                        Modifier.padding(bottom = 10.dp), ink.faint, fontSize = 15.sp, textAlign = TextAlign.Center)
                    Pill(ink, beta190Text("Обновить сейчас", "Update Now", "Оновити зараз", "Jetzt aktualisieren", "Uaktualnij teraz"), onDownload)
                    Spacer(Modifier.height(12.dp))
                    val waiting = switches.tonight == info.versionName
                    Link(ink, if (waiting) beta190Text("Скачается этой ночью", "Will download tonight", "Завантажиться цієї ночі", "Wird heute Nacht geladen", "Pobierze się tej nocy")
                        else beta190Text("Обновить ночью", "Update Tonight", "Оновити вночі", "Heute Nacht aktualisieren", "Uaktualnij w nocy"), ticked = waiting) {
                        AppNotices.tonight(context, if (waiting) null else info.versionName)
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
            Link(ink, if (whole) beta190Text("Свернуть", "Show less", "Згорнути", "Weniger anzeigen", "Zwiń")
                else beta190Text("Подробнее", "Learn More", "Докладніше", "Weitere Infos", "Więcej informacji")) { whole = !whole }
        }
    }
}

@Composable
private fun Loading(ink: Ink, state: UpdateState.Downloading) {
    val context = LocalContext.current
    val done by animateFloatAsState(state.progress.coerceIn(0f, 1f), tween(200), label = "download")
    Column(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 6.dp)) {
        Box(Modifier.fillMaxWidth().height(6.dp).clip(CircleShape).background(ink.line)
            .drawBehind { drawRoundRect(ink.blue, Offset.Zero, Size(maxOf(size.width * done, size.height), size.height), CornerRadius(size.height / 2f)) }
            .progressSemantics(state.progress.coerceIn(0f, 1f)))
        Spacer(Modifier.height(8.dp))
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
            Text(beta190Text("Загрузка…", "Downloading…", "Завантаження…", "Wird geladen …", "Pobieranie…"), color = ink.faint, fontSize = 15.sp)
            if (state.totalBytes > 1) Text(
                "${Formatter.formatShortFileSize(context, state.downloadedBytes)} / ${Formatter.formatShortFileSize(context, state.totalBytes)}", color = ink.faint, fontSize = 15.sp)
        }
    }
}

/** The grey circle with a white tick. */
@Composable
private fun Tick() = Canvas(Modifier.size(58.dp)) {
    drawCircle(Color(0xFF86868B))
    val unit = size.minDimension
    val mark = Path().apply {
        moveTo(unit * .30f, unit * .53f)
        lineTo(unit * .43f, unit * .68f)
        lineTo(unit * .71f, unit * .31f)
    }
    drawPath(mark, Color.White, style = Stroke(unit * .07f, cap = StrokeCap.Round, join = StrokeJoin.Round))
}

@Composable
private fun Group(ink: Ink, corner: androidx.compose.ui.unit.Dp = 26.dp, content: @Composable ColumnScope.() -> Unit) =
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(corner)).background(ink.card), content = content)

@Composable
private fun Line(ink: Ink, inset: androidx.compose.ui.unit.Dp = 18.dp) =
    Box(Modifier.fillMaxWidth().padding(horizontal = inset).height(1.dp).background(ink.line))

@Composable
private fun Row(ink: Ink, title: String, about: String? = null, value: String? = null, action: () -> Unit) {
    val view = LocalView.current
    Row(Modifier.fillMaxWidth().clickable(role = Role.Button) { view.haptic(Haptic.TAP); action() }
        .heightIn(min = 54.dp).padding(horizontal = 18.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, color = ink.text, fontSize = 17.sp, lineHeight = 23.sp, fontWeight = FontWeight.Medium)
            about?.let { Text(it, color = ink.faint, fontSize = 16.sp, lineHeight = 22.sp) }
        }
        value?.let { Text(it, color = ink.faint, fontSize = 17.sp) }
        Spacer(Modifier.width(12.dp))
        Canvas(Modifier.size(7.dp, 13.dp)) {
            drawPath(Path().apply { moveTo(0f, 0f); lineTo(size.width, size.height / 2f); lineTo(0f, size.height) },
                ink.faint.copy(alpha = .6f), style = Stroke(2.2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
    }
}

@Composable
private fun Choice(ink: Ink, title: String, on: Boolean, change: (Boolean) -> Unit) =
    Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(start = 18.dp, end = 14.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, Modifier.weight(1f), ink.text, fontSize = 17.sp, fontWeight = FontWeight.Medium)
        PhysicsSwitch(on, change)
    }

@Composable
private fun Note(ink: Ink, text: String) = Text(text, Modifier.padding(horizontal = 18.dp, vertical = 8.dp), ink.faint, fontSize = 13.sp, lineHeight = 18.sp)

@Composable
private fun Pill(ink: Ink, label: String, action: () -> Unit) {
    val view = LocalView.current
    val touch = remember { MutableInteractionSource() }
    val pressed by touch.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) 1.03f else 1f, spring(.5f, 420f), label = "pill")
    Box(Modifier.fillMaxWidth().graphicsLayer { scaleX = scale; scaleY = scale }.heightIn(min = 52.dp).clip(CircleShape).background(ink.blue)
        .clickable(touch, LocalIndication.current, role = Role.Button) { view.haptic(Haptic.FIRM); action() }.padding(horizontal = 16.dp, vertical = 13.dp), Alignment.Center) {
        Text(label, color = ink.onBlue, fontSize = 17.sp, lineHeight = 22.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
    }
}

@Composable
private fun Link(ink: Ink, label: String, ticked: Boolean = false, action: () -> Unit) {
    val view = LocalView.current
    Text(if (ticked) "$label ✓" else label, Modifier.clip(CircleShape)
        .clickable(role = Role.Button) { view.haptic(if (ticked) Haptic.OFF else Haptic.TAP); action() }.padding(horizontal = 20.dp, vertical = 12.dp),
        ink.blue, fontSize = 17.sp, fontWeight = FontWeight.Medium, textAlign = TextAlign.Center)
}
