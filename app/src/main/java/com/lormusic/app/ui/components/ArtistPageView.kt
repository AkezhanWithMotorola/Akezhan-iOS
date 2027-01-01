package com.lormusic.app.ui.components

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lormusic.app.Toasts
import com.lormusic.app.beta190Text
import com.lormusic.app.data.*
import com.lormusic.app.data.LiquidGeometry.smooth
import com.lormusic.app.model.LocalStrings
import com.lormusic.app.model.Song
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.hazeSource
import kotlinx.coroutines.launch

/** The artists with a star. */
internal object StarredArtists {
    private var known by mutableStateOf<Set<String>?>(null)
    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences("starred_artists", Context.MODE_PRIVATE)
    fun all(context: Context): Set<String> = known ?: prefs(context).getStringSet("names", null).orEmpty().toSet().also { known = it }
    fun has(context: Context, name: String) = SameSong.plain(name) in all(context)
    /** Without the disk: false until somebody has asked with [all]. */
    fun known(name: String) = known?.contains(SameSong.plain(name)) == true
    fun turn(context: Context, name: String): Boolean {
        val key = SameSong.plain(name); val now = all(context); val on = key !in now
        known = (if (on) now + key else now - key).also { prefs(context).edit().putStringSet("names", it).apply() }
        return on
    }
}

/** The colours of the page: the ground is the lower edge of the photo, nearly black, and the accent stands out from it. */
internal object ArtistColours {
    val ground = Color(0xFF14161B)

    /** @param pixels some of the lower part of the picture. */
    fun ground(pixels: IntArray): Color {
        if (pixels.isEmpty()) return ground
        var r = 0L; var g = 0L; var b = 0L
        for (p in pixels) { r += p shr 16 and 255; g += p shr 8 and 255; b += p and 255 }
        val n = pixels.size; val hsv = FloatArray(3)
        hsv(r.toFloat() / n / 255, g.toFloat() / n / 255, b.toFloat() / n / 255, hsv)
        return Color.hsv(hsv[0], (hsv[1] * .8f).coerceAtMost(.5f), .13f)
    }

    private fun hsv(r: Float, g: Float, b: Float, out: FloatArray) {
        val most = maxOf(r, g, b); val span = most - minOf(r, g, b)
        out[0] = if (span == 0f) 0f else (60 * when (most) { r -> (g - b) / span; g -> 2 + (b - r) / span; else -> 4 + (r - g) / span }).let { if (it < 0) it + 360 else it }
        out[1] = if (most == 0f) 0f else span / most; out[2] = most
    }

    fun contrast(a: Color, b: Color): Float { val x = a.luminance() + .05f; val y = b.luminance() + .05f; return if (x > y) x / y else y / x }

    /** The colour of the artist, lightened until it can be read on the ground. */
    fun accent(wanted: Color, ground: Color): Color { var c = wanted; var i = 0; while (contrast(c, ground) < 3.6f && i++ < 12) c = lerp(c, Color.White, .12f); return c }

    fun lower(b: Bitmap): IntArray { val from = b.height * 7 / 10; val step = (b.width / 24).coerceAtLeast(1); return buildList { for (y in from until b.height step step) for (x in 0 until b.width step step) add(b.getPixel(x, y)) }.toIntArray() }
}

/** The songs of the artist in the order of Apple Music, as far as they can be played here, and after them the others; with the album and the year of the shop. */
internal fun ranked(songs: List<Song>, tops: List<AppleTop>): List<Pair<Song, AppleTop?>> {
    val left = songs.toMutableList(); val out = ArrayList<Pair<Song, AppleTop?>>()
    for (t in tops) { val i = left.indexOfFirst { SameSong.title(it.title, t.title) }; if (i >= 0) out += left.removeAt(i) to t }
    return out + left.map { it to null }
}

@Composable
private fun picture(url: String?, wide: Int): ImageBitmap? {
    val context = LocalContext.current; var shown by remember(url) { mutableStateOf<ImageBitmap?>(null) }
    LaunchedEffect(url) { if (!url.isNullOrBlank()) shown = loadSongBitmap(context, "page_${url}_$wide", url, null, wide) }
    return shown
}

private class PageInk(val ground: Color, val accent: Color) { val text = Color.White; val dim = Color.White.copy(alpha = .62f); val line = Color.White.copy(alpha = .13f); val card = lerp(ground, Color.White, .11f) }

/** The page of an artist as Apple Music of iOS 26 shows it: the photo, the logo of the artist in place of the name, the newest release, songs, albums, concerts and who is like them. */
@Composable
internal fun ArtistPageView(
    artist: String, page: ArtistPage?, avatar: String?, songs: List<Song>, tops: List<Song>, albums: Map<String, List<Song>>, singles: List<Song>, current: Song?, playing: Boolean, haze: HazeState?, blur: Boolean, glass: Boolean,
    back: () -> Unit, play: (List<Song>, Int) -> Unit, all: (List<Song>, Boolean) -> Unit, more: (Song) -> Unit, album: (String, List<Song>) -> Unit, take: suspend (AppleRelease) -> Int, other: (String) -> Unit,
) {
    val context = LocalContext.current; val strings = LocalStrings.current; val scope = rememberCoroutineScope(); val density = LocalDensity.current
    val window = LocalWindowInfo.current.containerSize; val wide = with(density) { window.width.toDp() }; val high = with(density) { window.height.toDp() }
    val photoHigh = minOf(wide * 1.02f, high * .6f)
    val photo = picture(page?.picture?.url(1200, 1200) ?: avatar, 1200)
    var ground by remember(artist) { mutableStateOf(ArtistColours.ground) }
    LaunchedEffect(photo) { photo?.let { p -> ground = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) { runCatching { ArtistColours.ground(ArtistColours.lower(p.asAndroidBitmap())) }.getOrDefault(ArtistColours.ground) } } }
    val base by animateColorAsState(ground, tween(600), label = "ground")
    val wanted = page?.colour?.let { Color(it) } ?: MaterialTheme.colorScheme.primary
    val accent by animateColorAsState(ArtistColours.accent(wanted, ground), tween(600), label = "accent")
    val ink = PageInk(base, accent)
    val list = rememberLazyListState(); var about by remember { mutableStateOf(false) }; var web by remember { mutableStateOf<String?>(null) }; var whole by remember(artist) { mutableStateOf(false) }
    val rows = remember(tops, songs, page) { ranked(tops.ifEmpty { songs }.filter { it.uri.isNotBlank() }, page?.tops.orEmpty()) }
    LaunchedEffect(rows) { for ((song, top) in rows) if (top != null) Explicit.mark(song.id, top.explicit) }
    val playable = remember(rows) { rows.map { it.first } }
    val top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val gone by remember { derivedStateOf { if (list.firstVisibleItemIndex > 0) 1f else list.layoutInfo.visibleItemsInfo.firstOrNull()?.let { smooth(.52f, .68f, -it.offset / it.size.toFloat().coerceAtLeast(1f)) } ?: 0f } }

    CompositionLocalProvider(LocalContentColor provides ink.text) {
        Box(Modifier.fillMaxSize().background(base)) {
            LazyColumn(Modifier.fillMaxSize().then(if (haze != null) Modifier.hazeSource(haze) else Modifier).appBackdropSource().background(base), list, PaddingValues(bottom = if (current != null) LocalBottomControlsHeight.current + 16.dp else 40.dp)) {
                item(key = "hero") {
                    Box(Modifier.fillMaxWidth()) {
                        Photo(photo, page?.film, base, photoHigh, artist) { if (list.firstVisibleItemIndex == 0) list.firstVisibleItemScrollOffset.toFloat() else 0f }
                        Column(Modifier.fillMaxWidth().padding(top = photoHigh * .79f), horizontalAlignment = Alignment.CenterHorizontally) {
                            page?.concerts?.firstOrNull()?.let { c -> ConcertPill(c) { web = c.page.ifBlank { page.page } }; Spacer(Modifier.height(12.dp)) }
                            Logo(page, artist, wide)
                            Spacer(Modifier.height(18.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(24.dp), verticalAlignment = Alignment.CenterVertically) {
                                RoundSign(beta190Text("Об исполнителе", "About the artist", "Про виконавця", "Über den Künstler", "O wykonawcy"), ink, { about = true }) { Text("i", color = ink.accent, fontSize = 23.sp, fontWeight = FontWeight.Bold, fontFamily = androidx.compose.ui.text.font.FontFamily.Serif) }
                                Box(Modifier.size(72.dp).clip(CircleShape).background(if (playable.isEmpty()) ink.accent.copy(alpha = .45f) else ink.accent).clickable(playable.isNotEmpty()) { all(playable, false) }.semantics { contentDescription = strings.artistPlayAll }, Alignment.Center) {
                                    Icon(Icons.Rounded.PlayArrow, null, Modifier.size(44.dp), tint = base)
                                }
                                val on = StarredArtists.has(context, artist)
                                val added = beta190Text("Добавлено в любимые исполнители", "Added to favourite artists", "Додано до улюблених виконавців", "Zu Lieblingskünstlern hinzugefügt", "Dodano do ulubionych wykonawców"); val taken = beta190Text("Убрано из любимых исполнителей", "Removed from favourite artists", "Прибрано з улюблених виконавців", "Aus Lieblingskünstlern entfernt", "Usunięto z ulubionych wykonawców")
                                RoundSign(beta190Text("Любимый исполнитель", "Favourite artist", "Улюблений виконавець", "Lieblingskünstler", "Ulubiony wykonawca"), ink, { val now = StarredArtists.turn(context, artist); Toasts.show(context, if (now) added else taken, artist, if (now) Toasts.Sign.HEART else Toasts.Sign.DONE) }) {
                                    AnimatedContent(on, transitionSpec = { (scaleIn(spring(.5f, 500f), .4f) + fadeIn()) togetherWith (scaleOut(targetScale = .4f) + fadeOut()) }, label = "star") { Icon(if (it) Icons.Filled.Star else Icons.Filled.StarBorder, null, Modifier.size(24.dp), tint = ink.accent) }
                                }
                            }
                            Spacer(Modifier.height(26.dp))
                        }
                    }
                }
                page?.release?.let { r -> item(key = "release") { ReleaseCard(r, ink, glass && blur, { album(r.title.removeSuffix(" - Single").removeSuffix(" - EP"), listOf(placeholder(r, artist))) }) { take(r) } } }
                if (rows.isNotEmpty()) {
                    item(key = "songs") { Heading(beta190Text("Популярные песни", "Top Songs", "Популярні пісні", "Topsongs", "Najpopularniejsze utwory"), ink, rows.size > 5, whole) { whole = !whole } }
                    if (whole) itemsIndexed(rows, key = { i, r -> "song_${i}_${r.first.id}" }) { i, r -> SongLine(r.first, r.second, ink, current?.id == r.first.id, playing, i < rows.lastIndex, Modifier.animateItem().padding(horizontal = 20.dp), { play(playable, i) }) { more(r.first) } }
                    else item(key = "song_columns") {
                        val columns = rows.take(20).withIndex().toList().chunked(5); val one = minOf(wide - 40.dp, 420.dp)
                        LazyRow(contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                            itemsIndexed(columns) { _, column -> Column(Modifier.width(one)) { for ((i, r) in column) SongLine(r.first, r.second, ink, current?.id == r.first.id, playing, i != column.last().index, Modifier, { play(playable, i) }) { more(r.first) } } }
                        }
                    }
                }
                if (albums.isNotEmpty()) item(key = "albums") {
                    Heading(strings.artistAlbums, ink)
                    LazyRow(contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        items(albums.entries.toList(), key = { it.key }) { (name, inside) -> val first = inside.firstOrNull(); Record(name, first?.year?.take(4).orEmpty().ifBlank { if (inside.size > 1) "${inside.size} ${strings.statsTracks.lowercase()}" else "" }, first, ink) { album(name, inside) } }
                    }
                }
                if (singles.isNotEmpty()) item(key = "singles") {
                    Heading(strings.artistSinglesAndEPs, ink)
                    LazyRow(contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        itemsIndexed(singles, key = { i, s -> "${i}_${s.id}" }) { i, song -> Record(song.title, song.year.take(4), song, ink) { play(singles, i) } }
                    }
                }
                page?.concerts?.takeIf { it.isNotEmpty() }?.let { dates ->
                    item(key = "concerts") { Heading(beta190Text("Ближайшие концерты", "Upcoming Concerts", "Найближчі концерти", "Bevorstehende Konzerte", "Nadchodzące koncerty"), ink) }
                    items(dates.take(6), key = { "concert_${it.page}_${it.day}_${it.city}" }) { c -> ConcertLine(c, ink) { web = c.page.ifBlank { page.page } } }
                }
                page?.friends?.takeIf { it.isNotEmpty() }?.let { friends -> item(key = "friends") {
                    Heading(beta190Text("Похожие исполнители", "Similar Artists", "Схожі виконавці", "Ähnliche Künstler", "Podobni wykonawcy"), ink)
                    LazyRow(contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        items(friends, key = { it.id.ifBlank { it.name } }) { f ->
                            Column(Modifier.width(112.dp).clip(RoundedCornerShape(16.dp)).clickable { other(f.name) }, horizontalAlignment = Alignment.CenterHorizontally) {
                                SongArtwork(f.name.hashCode(), Modifier.size(112.dp).clip(CircleShape), f.picture?.url(400, 400), cornerRadius = 56.dp)
                                Text(f.name, Modifier.padding(top = 8.dp, bottom = 4.dp), color = ink.text, fontSize = 14.sp, textAlign = TextAlign.Center, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                } }
            }
            // The bar on top: it takes the colour of the page once the photo has gone.
            Box(Modifier.fillMaxWidth().height(top + 78.dp).graphicsLayer { alpha = gone }.background(Brush.verticalGradient(.72f to base, 1f to base.copy(alpha = 0f))))
            Row(Modifier.fillMaxWidth().padding(top = top + 6.dp, start = 16.dp, end = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(44.dp).clip(CircleShape).liquidGlassBubble(CircleShape, haze, blur, glass).clickable(onClick = back).semantics { contentDescription = strings.back }, Alignment.Center) { IosBackChevron(Modifier.padding(end = 2.dp), Color.White) }
                Text(page?.name?.ifBlank { null } ?: artist, Modifier.weight(1f).padding(horizontal = 12.dp).graphicsLayer { alpha = gone }, color = ink.text, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center, maxLines = 1, overflow = TextOverflow.Ellipsis)
                val pill = RoundedCornerShape(22.dp)
                Row(Modifier.height(44.dp).clip(pill).liquidGlassBubble(pill, haze, blur, glass), verticalAlignment = Alignment.CenterVertically) {
                    val share = beta190Text("Поделиться", "Share", "Поділитися", "Teilen", "Udostępnij")
                    Box(Modifier.size(50.dp, 44.dp).clickable { share(context, artist, page) }.semantics { contentDescription = share }, Alignment.Center) { Icon(Icons.Filled.IosShare, null, Modifier.size(21.dp), tint = Color.White) }
                    AlbumMenu(buildList {
                        if (playable.isNotEmpty()) add(AlbumAction(strings.shuffle, Icons.Filled.Shuffle) { all(playable, true) })
                        page?.page?.ifBlank { null }?.let { p -> add(AlbumAction(beta190Text("Страница в Apple Music", "Page in Apple Music", "Сторінка в Apple Music", "Seite in Apple Music", "Strona w Apple Music"), Icons.Filled.Public) { web = p }) }
                        add(AlbumAction(share, Icons.Filled.IosShare) { share(context, artist, page) })
                    }, Modifier.size(50.dp, 44.dp))
                }
            }
        }
        if (about) AboutSheet(page, artist, songs.size, albums.size, ink) { about = false }
        web?.let { com.lormusic.app.browser.PageDialog(it) { web = null } }
    }
}

private fun placeholder(r: AppleRelease, artist: String) = Song(id = "yt_alb_${r.title.hashCode()}", title = r.title, artist = artist, album = r.title, durationMs = 0, uri = "", coverColorSeed = r.title.hashCode(), albumArtUri = r.picture?.url(600, 600), isLocal = false, isRemoteYt = true)

private fun share(context: Context, artist: String, page: ArtistPage?) {
    val text = listOfNotNull(artist, page?.page?.ifBlank { null } ?: "https://music.youtube.com/search?q=${android.net.Uri.encode(artist)}").joinToString("\n")
    runCatching { context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text), null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
}

/** The photo runs into the page: its lower part grows soft, then dark. It moves if there is a film of it, and follows the finger more slowly than the page. */
@Composable
private fun Photo(photo: ImageBitmap?, film: String?, ground: Color, high: Dp, artist: String, scrolled: () -> Float) {
    val seen by animateFloatAsState(if (photo != null) 1f else 0f, tween(500), label = "photo")
    Box(Modifier.fillMaxWidth().height(high * 1.24f).clipToBoundsBelow().graphicsLayer { translationY = scrolled() * .42f }) {
        if (photo == null) DefaultCover(artist, Modifier.fillMaxWidth().height(high))
        photo?.let {
            Image(it, null, Modifier.fillMaxWidth().height(high * 1.12f).graphicsLayer { alpha = seen }, Alignment.TopCenter, ContentScale.Crop)
            if (film != null && animatedCovers) ArtistFilm(film, Modifier.fillMaxWidth().height(high * 1.12f))
            Image(it, null, Modifier.fillMaxWidth().height(high * 1.12f).graphicsLayer { alpha = seen; compositingStrategy = CompositingStrategy.Offscreen }.drawWithContent { drawContent(); drawRect(Brush.verticalGradient(.62f to Color.Transparent, .84f to Color.Black), blendMode = BlendMode.DstIn) }.blur(26.dp), Alignment.TopCenter, ContentScale.Crop)
        }
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0f to Color.Black.copy(alpha = .22f), .16f to Color.Transparent, .5f to Color.Transparent, .7f to ground.copy(alpha = .56f), .9f to ground, 1f to ground)))
    }
}

private fun Modifier.clipToBoundsBelow() = this.then(Modifier.graphicsLayer { clip = true })

@Composable
private fun DefaultCover(artist: String, modifier: Modifier) = SongArtwork(kotlin.math.abs(artist.hashCode()), modifier, null, null, cornerRadius = 0.dp)

/** The logo as the artist gave it to Apple, never recoloured, with room around it; the name in letters when there is none or as long as it is on its way. */
@Composable
private fun Logo(page: ArtistPage?, artist: String, wide: Dp) {
    val name = page?.name?.ifBlank { null } ?: artist
    val logo = page?.logo; val picture = picture(logo?.url(1000, format = "png"), 1000)
    val width = minOf(wide * .68f, 380.dp)
    Box(Modifier.fillMaxWidth().padding(horizontal = 20.dp).heightIn(min = 56.dp).semantics { heading(); contentDescription = name }, Alignment.Center) {
        AnimatedContent(picture, transitionSpec = { fadeIn(tween(450)) togetherWith fadeOut(tween(200)) }, contentAlignment = Alignment.Center, label = "logo") { shown ->
            if (shown != null) { val high = minOf(width / (shown.width.toFloat() / shown.height), 118.dp); Image(shown, null, Modifier.size(width, high), contentScale = ContentScale.Fit) }
            else Text(name, color = Color.White, fontSize = if (name.length > 18) 32.sp else 42.sp, lineHeight = if (name.length > 18) 36.sp else 46.sp, fontWeight = FontWeight.ExtraBold, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun RoundSign(label: String, ink: PageInk, tap: () -> Unit, inside: @Composable BoxScope.() -> Unit) =
    Box(Modifier.size(48.dp).clip(CircleShape).background(Color.White.copy(alpha = .06f)).border(1.dp, Color.White.copy(alpha = .1f), CircleShape).clickable(onClick = tap).semantics { contentDescription = label }, Alignment.Center, content = inside)

/** "20 Aug" out of 2027-08-20, in the words of the phone. */
internal fun concertDay(day: String): String = runCatching { java.text.SimpleDateFormat("d MMM", java.util.Locale.getDefault()).format(java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.ROOT).parse(day)!!) }.getOrDefault("")

@Composable
private fun ConcertPill(c: AppleConcert, tap: () -> Unit) {
    val shape = RoundedCornerShape(8.dp)
    Row(Modifier.clip(shape).background(Color.Black.copy(alpha = .38f)).border(1.dp, Color.White.copy(alpha = .16f), shape).clickable(onClick = tap).padding(horizontal = 10.dp, vertical = 5.dp), Arrangement.spacedBy(6.dp), Alignment.CenterVertically) {
        Icon(Icons.Filled.ConfirmationNumber, null, Modifier.size(15.dp), tint = Color.White)
        Text(listOf(concertDay(c.day), c.city).filter { it.isNotBlank() }.joinToString(" • "), color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
    }
}

@Composable
private fun ReleaseCard(r: AppleRelease, ink: PageInk, soft: Boolean, open: () -> Unit, take: suspend () -> Int) {
    val shape = RoundedCornerShape(26.dp); val scope = rememberCoroutineScope(); val context = LocalContext.current; var taking by remember(r.title) { mutableStateOf(false) }; var taken by remember(r.title) { mutableStateOf(false) }
    val done = beta190Text("Добавлено в медиатеку", "Added to library", "Додано до медіатеки", "Zur Mediathek hinzugefügt", "Dodano do biblioteki"); val not = beta190Text("Не удалось найти песни этого релиза", "Could not find the songs of this release", "Не вдалося знайти пісні цього релізу", "Songs dieser Veröffentlichung konnten nicht gefunden werden", "Nie udało się znaleźć utworów tego wydania")
    Row(Modifier.padding(horizontal = 18.dp).fillMaxWidth().widthIn(max = 640.dp).clip(shape).background(Brush.verticalGradient(listOf(lerp(ink.card, Color.White, if (soft) .05f else .02f), ink.card))).border(1.dp, Color.White.copy(alpha = .12f), shape).clickable(onClick = open).padding(11.dp), verticalAlignment = Alignment.CenterVertically) {
        SongArtwork(r.title.hashCode(), Modifier.size(88.dp), r.picture?.url(500, 500), cornerRadius = 12.dp)
        Column(Modifier.weight(1f).padding(horizontal = 12.dp), Arrangement.spacedBy(2.dp)) {
            if (r.date.isNotBlank()) Text(r.date, color = ink.dim, fontSize = 13.5.sp, maxLines = 1)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(r.title, Modifier.weight(1f, false), color = ink.text, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                if (r.explicit) ExplicitMark(15.dp, ink.dim)
            }
            if (r.songs.isNotBlank()) Text(r.songs, color = ink.dim, fontSize = 13.5.sp, maxLines = 1)
        }
        Box(Modifier.size(38.dp).clip(CircleShape).background(Color.White.copy(alpha = .12f)).clickable(!taking && !taken) { taking = true; scope.launch { val n = try { take() } finally { taking = false }; taken = n > 0; if (n > 0) Toasts.done(context, done, r.title) else Toasts.error(context, not) } }.semantics { contentDescription = done }, Alignment.Center) {
            if (taking) ExpressiveLoadingIndicator(size = 22.dp) else Icon(if (taken) Icons.Filled.Check else Icons.Filled.Add, null, Modifier.size(21.dp), tint = Color.White)
        }
    }
}

@Composable
private fun Heading(text: String, ink: PageInk, opens: Boolean = false, open: Boolean = false, tap: () -> Unit = {}) {
    val turned by animateFloatAsState(if (open) 90f else 0f, label = "chevron")
    Row(Modifier.padding(start = 14.dp, end = 14.dp, top = 26.dp, bottom = 8.dp).clip(RoundedCornerShape(10.dp)).then(if (opens) Modifier.clickable(onClick = tap) else Modifier).padding(horizontal = 6.dp, vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(text, Modifier.semantics { heading() }, color = ink.text, fontSize = 21.sp, fontWeight = FontWeight.Bold)
        if (opens) Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, Modifier.size(24.dp).graphicsLayer { rotationZ = turned }, tint = ink.dim)
    }
}

@Composable
private fun SongLine(song: Song, top: AppleTop?, ink: PageInk, here: Boolean, playing: Boolean, line: Boolean, modifier: Modifier, tap: () -> Unit, more: () -> Unit) {
    val under = remember(song.id, top) { listOf(top?.album?.ifBlank { null } ?: song.album.takeUnless { it.isBlank() || it == "YouTube Music" || it == "SoundCloud" } ?: song.artist, top?.year?.ifBlank { null } ?: song.year.take(4)).filter { it.isNotBlank() }.joinToString(" · ") }
    Row(modifier.fillMaxWidth().clickable(onClick = tap).drawWithContent { drawContent(); if (line) drawLine(ink.line, Offset(60.dp.toPx(), size.height), Offset(size.width, size.height), 1f) }.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(48.dp), Alignment.Center) {
            SongArtwork(song.coverColorSeed, Modifier.fillMaxSize(), song.albumArtUri, song.uri, cornerRadius = 8.dp)
            if (here) Box(Modifier.fillMaxSize().clip(RoundedCornerShape(8.dp)).background(Color.Black.copy(alpha = .45f)), Alignment.Center) { if (playing) AnimatedEqualizerBars(Modifier.size(20.dp), Color.White) else Icon(Icons.Filled.Pause, null, Modifier.size(20.dp), tint = Color.White) }
        }
        Column(Modifier.weight(1f).padding(start = 12.dp, end = 4.dp), Arrangement.spacedBy(1.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) { Text(song.title, Modifier.weight(1f, false), color = if (here) ink.accent else ink.text, fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis); ExplicitBadge(song, 14.dp, ink.dim) }
            Text(under, color = ink.dim, fontSize = 13.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Box(Modifier.size(40.dp).clip(CircleShape).clickable(onClick = more).semantics { contentDescription = "…" }, Alignment.Center) { Icon(Icons.Filled.MoreHoriz, null, Modifier.size(20.dp), tint = ink.dim) }
    }
}

@Composable
private fun Record(name: String, under: String, song: Song?, ink: PageInk, tap: () -> Unit) = Column(Modifier.width(150.dp).clip(RoundedCornerShape(14.dp)).clickable(onClick = tap)) {
    SongArtwork(song?.coverColorSeed ?: name.hashCode(), Modifier.size(150.dp), song?.albumArtUri, song?.uri, cornerRadius = 12.dp)
    Text(name, Modifier.padding(top = 7.dp), color = ink.text, fontSize = 14.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    Text(under, color = ink.dim, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
}

@Composable
private fun ConcertLine(c: AppleConcert, ink: PageInk, tap: () -> Unit) = Row(Modifier.padding(horizontal = 14.dp).fillMaxWidth().clip(RoundedCornerShape(16.dp)).clickable(onClick = tap).padding(horizontal = 6.dp, vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
    val day = concertDay(c.day).split(' ', limit = 2)
    Column(Modifier.size(48.dp).clip(RoundedCornerShape(10.dp)).background(ink.card), Arrangement.Center, Alignment.CenterHorizontally) {
        Text(day.getOrElse(1) { "" }.trimEnd('.').uppercase(), color = ink.accent, fontSize = 10.sp, lineHeight = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1); Text(day[0], color = ink.text, fontSize = 20.sp, lineHeight = 22.sp, fontWeight = FontWeight.SemiBold)
    }
    Column(Modifier.weight(1f).padding(start = 12.dp)) { Text(c.city, color = ink.text, fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis); Text(c.where, color = ink.dim, fontSize = 13.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis) }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AboutSheet(page: ArtistPage?, artist: String, songs: Int, albums: Int, ink: PageInk, close: () -> Unit) {
    ModalBottomSheet(close, sheetState = rememberModalBottomSheetState(false), containerColor = ink.card, contentColor = ink.text, shape = RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp)) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 22.dp).navigationBarsPadding().padding(bottom = 24.dp), Arrangement.spacedBy(12.dp)) {
            Text(page?.name?.ifBlank { null } ?: artist, fontSize = 26.sp, fontWeight = FontWeight.Bold)
            Text("$songs ${LocalStrings.current.statsTracks.lowercase()} · $albums ${LocalStrings.current.artistAlbums.lowercase()}", color = ink.dim, fontSize = 14.sp)
            Text(page?.about?.ifBlank { null } ?: beta190Text("Биографии этого исполнителя пока нет.", "There is no biography of this artist yet.", "Біографії цього виконавця поки немає.", "Zu diesem Künstler gibt es noch keine Biografie.", "Nie ma jeszcze biografii tego wykonawcy."), fontSize = 16.sp, lineHeight = 23.sp)
            if (!page?.about.isNullOrBlank()) Text("Apple Music", color = ink.dim, fontSize = 13.sp)
        }
    }
}
