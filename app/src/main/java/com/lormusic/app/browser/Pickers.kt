package com.lormusic.app.browser

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lormusic.app.Haptic
import com.lormusic.app.beta190Text
import com.lormusic.app.haptic
import com.lormusic.app.keyboard.Sign
import com.lormusic.app.keyboard.SignView
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth
import java.time.format.TextStyle
import java.util.Locale
import kotlin.math.abs

internal val IOS_BLUE = Color(0xFF0088FF)

/** Colors of the cards of iOS, for day and night. */
internal class Card(val night: Boolean) {
    val back = if (night) Color(0xFF262626) else Color.White; val ink = if (night) Color.White else Color(0xFF1B1B1B); val soft = if (night) Color(0x99FFFFFF) else Color(0x80000000); val faint = if (night) Color(0x59FFFFFF) else Color(0x4D000000)
    val fill = if (night) Color(0x1FFFFFFF) else Color(0x0D000000); val line = if (night) Color(0x1FFFFFFF) else Color(0x1A000000)
}
@Composable internal fun card(): Card { val night = MaterialTheme.colorScheme.background.luminance() < .5f; return remember(night) { Card(night) } }

/** "Reset" and the blue check under both pickers. */
@Composable
private fun Ends(c: Card, reset: () -> Unit, done: () -> Unit) = Row(Modifier.fillMaxWidth().padding(start = 22.dp, end = 17.dp, bottom = 11.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
    Box(Modifier.height(48.dp).clip(CircleShape).background(c.fill).clickable(onClick = reset).padding(horizontal = 18.dp), Alignment.Center) { Text(beta190Text("Сбросить", "Reset", "Скинути", "Zurücksetzen", "Resetuj"), color = c.ink, fontSize = 15.sp, fontWeight = FontWeight.Medium) }
    Box(Modifier.size(48.dp).clip(CircleShape).background(IOS_BLUE).clickable(onClick = done), Alignment.Center) { SignView(Sign.CHECK, beta190Text("Готово", "Done", "Готово", "Fertig", "Gotowe"), size = 22.dp, color = Color.White) }
}

@Composable
private fun CardBox(c: Card, modifier: Modifier = Modifier, inside: @Composable ColumnScope.() -> Unit) = Column(modifier.widthIn(max = 353.dp).fillMaxWidth().shadow(28.dp, RoundedCornerShape(32.dp), ambientColor = Color(0x33000000), spotColor = Color(0x33000000)).clip(RoundedCornerShape(32.dp)).background(c.back).border(1.dp, c.line, RoundedCornerShape(32.dp)), content = inside)

/** Drums side by side, as for the time. @param drums the words on each. @param at which one stands in the middle of each, to begin with. */
@Composable
internal fun WheelCard(drums: List<List<String>>, at: List<Int>, names: List<String>, reset: () -> Unit, done: (List<Int>) -> Unit, modifier: Modifier = Modifier) {
    val c = card(); val now = remember(at) { at.toMutableStateList() }
    CardBox(c, modifier) {
        Box(Modifier.fillMaxWidth().height(PITCH * 7).padding(top = 6.dp), Alignment.Center) {
            Box(Modifier.fillMaxWidth().padding(horizontal = 12.dp).height(34.dp).background(c.fill, RoundedCornerShape(17.dp)))
            Row(Modifier.fillMaxSize(), Arrangement.Center) { drums.forEachIndexed { i, d -> Drum(d, at[i], names[i], c, Modifier.width(if (drums.size > 2) 104.dp else 78.dp)) { now[i] = it } } }
        }
        Spacer(Modifier.height(6.dp)); Ends(c, reset) { done(now.toList()) }
    }
}
private val PITCH = 34.dp

@Composable
private fun Drum(words: List<String>, at: Int, name: String, c: Card, modifier: Modifier, pick: (Int) -> Unit) {
    val list = rememberLazyListState(at); val view = LocalView.current; val tell by rememberUpdatedState(pick); val scope = rememberCoroutineScope()
    LaunchedEffect(at) { if (list.firstVisibleItemIndex != at) list.animateScrollToItem(at) }
    // Which one is in the middle, with its share of the way to the next.
    val place = remember { derivedStateOf { list.layoutInfo.visibleItemsInfo.firstOrNull { it.index == list.firstVisibleItemIndex }?.let { list.firstVisibleItemIndex + list.firstVisibleItemScrollOffset / it.size.toFloat() } ?: at.toFloat() } }
    LaunchedEffect(list) { var first = true; snapshotFlow { kotlin.math.round(place.value).toInt() }.distinctUntilChanged().collect { if (!first) view.haptic(Haptic.TICK); first = false; tell(it.coerceIn(words.indices)) } }
    LazyColumn(modifier.fillMaxHeight().semantics { contentDescription = name; val n = kotlin.math.round(place.value).toInt().coerceIn(words.indices); stateDescription = words[n]; progressBarRangeInfo = ProgressBarRangeInfo(n.toFloat(), 0f..words.lastIndex.toFloat().coerceAtLeast(1f), 0); setProgress { v -> scope.launch { list.scrollToItem(v.toInt().coerceIn(words.indices)) }; true } },
        list, PaddingValues(vertical = PITCH * 3 - 3.dp), flingBehavior = rememberSnapFlingBehavior(list)) {
        items(words.size) { i ->
            Box(Modifier.height(PITCH).fillMaxWidth().graphicsLayer { val d = i - place.value; val far = abs(d); rotationX = (-d * 21f).coerceIn(-80f, 80f); val s = (1 - far * .13f).coerceAtLeast(.45f); scaleX = s; scaleY = s; translationY = -d * far * 2.6.dp.toPx(); alpha = if (far < .5f) 1f else (.62f - far * .14f).coerceIn(.1f, 1f); cameraDistance = 14 * density }, Alignment.Center) {
                Text(words[i], color = c.ink, fontSize = 23.sp, maxLines = 1, textAlign = TextAlign.Center)
            }
        }
    }
}

/** The calendar, and under it the time when [time] is asked for. Null for what is not chosen yet. */
@Composable
internal fun DateCard(date: LocalDate?, time: LocalTime?, withTime: Boolean, least: LocalDate?, most: LocalDate?, reset: () -> Unit, done: (LocalDate, LocalTime) -> Unit, modifier: Modifier = Modifier) {
    val c = card(); val today = remember { LocalDate.now() }; var picked by remember { mutableStateOf(date ?: today.let { if (least != null && it < least) least else if (most != null && it > most) most else it }) }
    var month by remember { mutableStateOf(YearMonth.from(picked)) }; var years by remember { mutableStateOf(false) }; var clock by remember { mutableStateOf(time ?: LocalTime.of(10, 0)) }; var hours by remember { mutableStateOf(false) }
    val tongue = Locale.forLanguageTag(beta190Text("ru", "en", "uk", "de", "pl")); fun ok(d: LocalDate) = (least == null || d >= least) && (most == null || d <= most)
    if (hours) { WheelCard(listOf(List(24) { "%02d".format(it) }, List(60) { "%02d".format(it) }), listOf(clock.hour, clock.minute), listOf(beta190Text("Часы", "Hours", "Години", "Stunden", "Godziny"), beta190Text("Минуты", "Minutes", "Хвилини", "Minuten", "Minuty")), { clock = LocalTime.of(10, 0); hours = false }, { clock = LocalTime.of(it[0], it[1]); hours = false }, modifier); return }
    if (years) { val all = remember { ((least?.year ?: 1900)..(most?.year ?: 2100)).toList() }; val months = remember(tongue) { java.time.Month.entries.map { it.getDisplayName(TextStyle.FULL_STANDALONE, tongue).replaceFirstChar(Char::uppercase) } }
        WheelCard(listOf(months, all.map { "$it" }), listOf(month.monthValue - 1, all.indexOf(month.year).coerceAtLeast(0)), listOf(beta190Text("Месяц", "Month", "Місяць", "Monat", "Miesiąc"), beta190Text("Год", "Year", "Рік", "Jahr", "Rok")), { month = YearMonth.now(); years = false }, { month = YearMonth.of(all[it[1]], it[0] + 1); years = false }, modifier); return }
    CardBox(c, modifier) {
        Row(Modifier.fillMaxWidth().padding(start = 18.dp, end = 8.dp, top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Row(Modifier.clip(CircleShape).clickable { years = true }.padding(vertical = 8.dp, horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) { Text("${month.month.getDisplayName(TextStyle.FULL_STANDALONE, tongue).replaceFirstChar(Char::uppercase)} ${month.year}", color = c.ink, fontSize = 17.sp, fontWeight = FontWeight.SemiBold); Spacer(Modifier.width(5.dp)); SignView(Sign.FORWARD, null, size = 13.dp, color = IOS_BLUE) }
            Spacer(Modifier.weight(1f))
            for ((sign, by) in listOf(Sign.BACK to -1L, Sign.FORWARD to 1L)) Box(Modifier.size(44.dp).clip(CircleShape).clickable { month = month.plusMonths(by) }, Alignment.Center) { SignView(sign, if (by < 0) beta190Text("Предыдущий месяц", "Previous month", "Попередній місяць", "Voriger Monat", "Poprzedni miesiąc") else beta190Text("Следующий месяц", "Next month", "Наступний місяць", "Nächster Monat", "Następny miesiąc"), size = 20.dp, color = c.ink) }
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp)) { for (d in DayOfWeek.entries) Text(d.getDisplayName(TextStyle.SHORT_STANDALONE, tongue).uppercase(), Modifier.weight(1f), color = c.faint, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center) }
        AnimatedContent(month, transitionSpec = { val on = if (targetState > initialState) 1 else -1; (slideInHorizontally { it / 3 * on } + fadeIn()).togetherWith(slideOutHorizontally { -it / 3 * on } + fadeOut()) }, label = "month") { m ->
            val lead = m.atDay(1).dayOfWeek.value - 1
            Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp).height(264.dp), Arrangement.SpaceEvenly) { for (w in 0..5) { if (w * 7 - lead + 1 > m.lengthOfMonth()) continue
                Row(Modifier.fillMaxWidth()) { for (i in 0..6) { val n = w * 7 + i - lead + 1; Box(Modifier.weight(1f).height(42.dp), Alignment.Center) { if (n in 1..m.lengthOfMonth()) { val d = m.atDay(n); val on = d == picked
                    Box(Modifier.size(42.dp).clip(CircleShape).background(if (on) IOS_BLUE.copy(alpha = if (d == today) 1f else .16f) else Color.Transparent).clickable(ok(d)) { picked = d }.semantics { selected = on }, Alignment.Center) { Text("$n", color = if (on && d == today) Color.White else if (on || d == today) IOS_BLUE else if (ok(d)) c.ink else c.faint, fontSize = 19.sp, fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal) } } } } } } }
        }
        if (withTime) Row(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 6.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) { Text(beta190Text("Время", "Time", "Час", "Uhrzeit", "Godzina"), color = c.ink, fontSize = 17.sp); Box(Modifier.clip(RoundedCornerShape(10.dp)).background(c.fill).clickable { hours = true }.padding(horizontal = 12.dp, vertical = 7.dp)) { Text("%02d:%02d".format(clock.hour, clock.minute), color = c.ink, fontSize = 17.sp) } }
        Spacer(Modifier.height(4.dp)); Ends(c, reset) { done(picked, clock) }
    }
}
