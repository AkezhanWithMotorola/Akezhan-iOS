package com.lormusic.app.ui.components

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.util.LruCache
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.FlingBehavior
import androidx.compose.foundation.gestures.ScrollScope
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.Collections
import kotlin.math.abs
import kotlin.math.max

private val MinimalistSurfaceTints = listOf(
    Color(0xFF1F1A30),
    Color(0xFF1B1D30),
    Color(0xFF251B2E),
    Color(0xFF1B232B),
    Color(0xFF221D34),
    Color(0xFF1E2033),
    Color(0xFF271D2B)
)

private val MinimalistAccentTints = listOf(
    Color(0xFFB9A2FF),
    Color(0xFFE5B6F7),
    Color(0xFF8CE7DF),
    Color(0xFF9FB8FF),
    Color(0xFFD0A8FF),
    Color(0xFF88D9E6),
    Color(0xFFFFB2D1)
)

@Composable
fun rememberSmoothFlingBehavior(): FlingBehavior {
    val decaySpec = remember {
        exponentialDecay<Float>(
            frictionMultiplier = 0.72f,
            absVelocityThreshold = 0.5f
        )
    }
    return remember(decaySpec) {
        object : FlingBehavior {
            override suspend fun ScrollScope.performFling(initialVelocity: Float): Float {
                if (abs(initialVelocity) <= 1f) return initialVelocity
                var lastValue = 0f
                var velocityLeft = initialVelocity * 1.08f
                AnimationState(
                    initialValue = 0f,
                    initialVelocity = velocityLeft
                ).animateDecay(decaySpec) {
                    val delta = value - lastValue
                    val consumed = scrollBy(delta)
                    lastValue = value
                    velocityLeft = this.velocity
                    if (abs(delta - consumed) > 0.5f) {
                        this.cancelAnimation()
                    }
                }
                return velocityLeft
            }
        }
    }
}

private fun cacheKilobytes() = (Runtime.getRuntime().maxMemory() / 1024 / 4).coerceIn(24L * 1024, 72L * 1024).toInt()

/** A fast scroll asks for dozens of covers at once. Decoding them all together starves the frame of CPU and memory. */
@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
private val artworkDispatcher = Dispatchers.IO.limitedParallelism(if (com.lormusic.app.Strength.weak) 2 else 4)

object ArtworkCache {
    // Limited by memory, not by count: 260 covers of 420 px took up to 180 MB.
    private val bitmapCache = object : LruCache<String, ImageBitmap>(cacheKilobytes()) {
        override fun sizeOf(key: String, value: ImageBitmap) = (value.width * value.height / 256).coerceAtLeast(1)
    }
    private val noCoverKeys: MutableSet<String> = Collections.synchronizedSet(HashSet())

    fun getBitmap(key: String): ImageBitmap? = bitmapCache.get(key)
    fun hasNoCover(key: String): Boolean = noCoverKeys.contains(key)

    fun putBitmap(key: String, bmp: ImageBitmap?) {
        if (bmp != null) {
            bitmapCache.put(key, bmp)
            noCoverKeys.remove(key)
        } else {
            noCoverKeys.add(key)
        }
    }

    fun clearAll() {
        bitmapCache.evictAll()
        noCoverKeys.clear()
    }
}

private fun scaleDownBitmapIfNeeded(source: Bitmap, maxDimPx: Int): Bitmap {
    val w = source.width
    val h = source.height
    val longest = max(w, h)
    if (longest <= maxDimPx || longest <= 0) return source
    val ratio = maxDimPx.toFloat() / longest.toFloat()
    val targetW = (w * ratio).toInt().coerceAtLeast(1)
    val targetH = (h * ratio).toInt().coerceAtLeast(1)
    return runCatching {
        Bitmap.createScaledBitmap(source, targetW, targetH, true)
    }.getOrDefault(source)
}

/** How much smaller a picture can be decoded and still be at least [maxDimPx] on its longest side. A power of two. */
internal fun decodeSample(width: Int, height: Int, maxDimPx: Int): Int {
    var sample = 1
    while (max(width, height) / (sample * 2) >= maxDimPx) sample *= 2
    return sample
}

/** Decodes near the needed size: a 3000 px cover would take 36 MB for a 420 px thumbnail. */
private fun decodeSampled(maxDimPx: Int, decode: (BitmapFactory.Options) -> Bitmap?): Bitmap? {
    val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    decode(options)
    options.inSampleSize = decodeSample(options.outWidth, options.outHeight, maxDimPx)
    options.inJustDecodeBounds = false
    return decode(options)
}

private fun downloadRemoteBitmap(urlStr: String): Bitmap? {
    return runCatching {
        val normalized = if (urlStr.startsWith("//")) "https:$urlStr" else urlStr
        val conn = (URL(normalized).openConnection() as HttpURLConnection).apply {
            instanceFollowRedirects = true
            connectTimeout = 6000
            readTimeout = 6000
            setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/131.0.0.0 Mobile Safari/537.36")
        }
        if (conn.responseCode in 200..299) {
            conn.inputStream.use { BitmapFactory.decodeStream(it) }
        } else null
    }.getOrNull()
}

private const val LIST_ARTWORK = 420
private const val LARGE_ARTWORK = 1200
private val largeArtwork = LruCache<String, ImageBitmap>(4)

internal fun artworkKey(song: com.lormusic.app.model.Song) = artworkKey(song.uri, song.albumArtUri, song.coverColorSeed)
private fun artworkKey(songUri: String?, albumArtUri: String?, seed: Int) = "art_${songUri.orEmpty()}_${albumArtUri.orEmpty()}_$seed"

suspend fun loadSongBitmap(
    context: Context,
    cacheKey: String,
    albumArtUri: String?,
    songUri: String?,
    maxDimPx: Int = LIST_ARTWORK
): ImageBitmap? = withContext(artworkDispatcher) {
    if (maxDimPx == LIST_ARTWORK) ArtworkCache.getBitmap(cacheKey)?.let { return@withContext it }
    val isRemote = (!albumArtUri.isNullOrBlank() && (albumArtUri.startsWith("http") || albumArtUri.startsWith("//"))) ||
        (!songUri.isNullOrBlank() && (songUri.startsWith("yt://") || songUri.startsWith("http")))
    if (!isRemote && ArtworkCache.hasNoCover(cacheKey)) return@withContext null

    var rawBitmap: Bitmap? = null
    val normalizedArtUri = albumArtUri?.trim()?.let {
        if (it.startsWith("//")) "https:$it" else it
    }

    if (!normalizedArtUri.isNullOrBlank() && (
            normalizedArtUri.startsWith("http://") ||
                normalizedArtUri.startsWith("https://") ||
                normalizedArtUri.startsWith("file://") ||
                normalizedArtUri.startsWith("/")
            )
    ) {
        rawBitmap = runCatching {
            when {
                normalizedArtUri.startsWith("http://") || normalizedArtUri.startsWith("https://") -> {
                    downloadRemoteBitmap(normalizedArtUri)
                        ?: if (normalizedArtUri.contains("w544-h544")) {
                            downloadRemoteBitmap(normalizedArtUri.replace("w544-h544", "w226-h226"))
                                ?: downloadRemoteBitmap(normalizedArtUri.replace("w544-h544", "w120-h120"))
                        } else if (normalizedArtUri.contains("maxresdefault")) {
                            downloadRemoteBitmap(normalizedArtUri.replace("maxresdefault", "hqdefault"))
                        } else null
                }
                normalizedArtUri.startsWith("file://") -> {
                    val path = Uri.parse(normalizedArtUri).path ?: normalizedArtUri.removePrefix("file://")
                    decodeSampled(maxDimPx) { BitmapFactory.decodeFile(path, it) }
                }
                else -> decodeSampled(maxDimPx) { BitmapFactory.decodeFile(File(normalizedArtUri).absolutePath, it) }
            }
        }.getOrNull()
    }

    if (rawBitmap == null && !songUri.isNullOrBlank() && songUri.startsWith("yt://")) {
        val videoId = songUri.removePrefix("yt://").substringBefore("?").substringBefore("&").trim()
        if (videoId.isNotEmpty()) {
            rawBitmap = downloadRemoteBitmap("https://i.ytimg.com/vi/$videoId/hqdefault.jpg")
                ?: downloadRemoteBitmap("https://i.ytimg.com/vi/$videoId/mqdefault.jpg")
        }
    }

    if (rawBitmap == null && !songUri.isNullOrBlank() && (songUri.startsWith("content://") || songUri.startsWith("file://"))) {
        rawBitmap = runCatching {
            val retriever = MediaMetadataRetriever()
            try {
                retriever.setDataSource(context, Uri.parse(songUri))
                retriever.embeddedPicture?.let { bytes ->
                    decodeSampled(maxDimPx) { BitmapFactory.decodeByteArray(bytes, 0, bytes.size, it) }
                }
            } finally {
                runCatching { retriever.release() }
            }
        }.getOrNull()
    }

    if (rawBitmap == null && !normalizedArtUri.isNullOrBlank() && normalizedArtUri.startsWith("content://")) {
        rawBitmap = runCatching {
            decodeSampled(maxDimPx) { options ->
                context.contentResolver.openInputStream(Uri.parse(normalizedArtUri))?.use { BitmapFactory.decodeStream(it, null, options) }
            }
        }.getOrNull()
    }

    val imgBmp = rawBitmap?.let { scaleDownBitmapIfNeeded(it, maxDimPx).asImageBitmap() }
    if (maxDimPx != LIST_ARTWORK) return@withContext imgBmp
    if (imgBmp != null || !isRemote) {
        ArtworkCache.putBitmap(cacheKey, imgBmp)
    }
    imgBmp
}

/** The picture for a cover which takes the width of the screen: the largest there is, and when that is still small, redrawn by [com.lormusic.app.data.CoverUpscaler]. */
private suspend fun loadLarge(context: Context, cacheKey: String, albumArtUri: String?, songUri: String?): ImageBitmap? {
    val remote = listOfNotNull(albumArtUri, songUri).any { it.startsWith("http") || it.startsWith("//") || it.startsWith("yt://") || it.startsWith("sc://") }
    if (sharpCovers) com.lormusic.app.data.CoverUpscaler.kept(context, cacheKey)?.asImageBitmap()?.let { largeArtwork.put(cacheKey, it); return it }
    if (remote && !sharpCovers) return null
    // A song which is only passed by is not worth the work.
    if (remote) kotlinx.coroutines.delay(700)
    // Google keeps its covers larger than it shows them.
    val better = albumArtUri?.takeIf { "googleusercontent" in it || "ggpht" in it }?.replace("w544-h544", "w1200-h1200")?.takeIf { it != albumArtUri }
    val plain = better?.let { loadSongBitmap(context, cacheKey, it, null, LARGE_ARTWORK) } ?: loadSongBitmap(context, cacheKey, albumArtUri, songUri, LARGE_ARTWORK) ?: return null
    if (!sharpCovers || !com.lormusic.app.data.CoverUpscaler.wants(plain.width, plain.height)) return plain.also { largeArtwork.put(cacheKey, it) }
    kotlinx.coroutines.delay(600)
    val drawn = try { com.lormusic.app.data.CoverUpscaler.sharpen(context, cacheKey, plain.asAndroidBitmap())?.asImageBitmap() } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (_: Throwable) { null }
    return (drawn ?: plain).also { largeArtwork.put(cacheKey, it) }
}

/** For whoever draws covers without Compose: what is at hand at once, and [ready] when a better one was loaded; then it is asked for again. */
internal fun coverFor(context: Context, scope: kotlinx.coroutines.CoroutineScope, song: com.lormusic.app.model.Song, side: Int, ready: (Bitmap?) -> Unit): Bitmap? {
    val key = artworkKey(song); val small = ArtworkCache.getBitmap(key); val large = side > LIST_ARTWORK + 60
    val sharp = if (large) largeArtwork.get(key) else null
    if (sharp == null && (small == null && !ArtworkCache.hasNoCover(key) || large)) scope.launch {
        if (small == null) loadSongBitmap(context, key, song.albumArtUri, song.uri)?.let { ready(it.asAndroidBitmap()) }
        if (large && ArtworkCache.getBitmap(key) != null) loadLarge(context, key, song.albumArtUri, song.uri)?.let { ready(it.asAndroidBitmap()) }
    }
    return (sharp ?: small)?.asAndroidBitmap()
}

@Composable
fun SongArtwork(
    seed: Int,
    modifier: Modifier = Modifier,
    albumArtUri: String? = null,
    songUri: String? = null,
    cornerRadius: Dp = 16.dp,
    showEqualizerOverlay: Boolean = false,
    isPlaying: Boolean = false,
    showCenterIcon: Boolean = true,
    /** Loads a sharper picture for a cover which takes the width of the screen. */
    large: Boolean = false
) {
    val context = LocalContext.current
    val cacheKey = remember(songUri, albumArtUri, seed) {
        artworkKey(songUri, albumArtUri, seed)
    }

    var loadedBitmap by remember(cacheKey) { mutableStateOf(ArtworkCache.getBitmap(cacheKey)) }
    val surfaceColor = remember(seed) { MinimalistSurfaceTints[Math.floorMod(seed, MinimalistSurfaceTints.size)] }
    val subtleAccent = remember(seed) { MinimalistAccentTints[Math.floorMod(seed, MinimalistAccentTints.size)] }
    val primaryAccent = MaterialTheme.colorScheme.primary

    LaunchedEffect(cacheKey) {
        if (loadedBitmap == null && !ArtworkCache.hasNoCover(cacheKey)) {
            loadedBitmap = loadSongBitmap(context, cacheKey, albumArtUri, songUri)
        }
        if (large && loadedBitmap != null) {
            val sharp = largeArtwork.get(cacheKey) ?: loadLarge(context, cacheKey, albumArtUri, songUri)
            if (sharp != null) loadedBitmap = sharp
        }
    }

    val shape = RoundedCornerShape(cornerRadius)

    Box(
        modifier = modifier
            .clip(shape)
            .background(
                Brush.linearGradient(
                    listOf(
                        surfaceColor,
                        surfaceColor.copy(alpha = 0.90f)
                    )
                )
            )
            .border(
                width = 0.8.dp,
                color = Color.White.copy(alpha = 0.08f),
                shape = shape
            ),
        contentAlignment = Alignment.Center
    ) {
        val bmp = loadedBitmap
        if (bmp != null) {
            // The sharper one comes softly over the first.
            if (large) androidx.compose.animation.Crossfade(bmp, Modifier.fillMaxSize(), androidx.compose.animation.core.tween(420), label = "sharpCover") { Image(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
            else Image(
                bitmap = bmp,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                // A small cover is a window: the picture lies a little behind its frame.
                modifier = Modifier.fillMaxSize().parallax((-2.5).dp, spare = 1.1f)
            )
        } else {
            DefaultSongCover(seed, Modifier.fillMaxSize(), showNote = showCenterIcon && !showEqualizerOverlay)
        }

        if (showEqualizerOverlay) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.48f)),
                contentAlignment = Alignment.Center
            ) {
                if (isPlaying) {
                    AnimatedEqualizerBars(
                        modifier = Modifier.fillMaxSize(0.42f),
                        color = primaryAccent
                    )
                } else {
                    Icon(
                        imageVector = Icons.Filled.GraphicEq,
                        contentDescription = null,
                        tint = primaryAccent,
                        modifier = Modifier.fillMaxSize(0.44f)
                    )
                }
            }
        }
    }
}
