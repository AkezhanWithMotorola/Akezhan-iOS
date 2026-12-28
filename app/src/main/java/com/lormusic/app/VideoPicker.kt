package com.lormusic.app

import android.Manifest
import android.content.ContentUris
import android.os.Build
import android.provider.MediaStore
import android.content.pm.PackageManager
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
internal fun beta190Text(ru: String, en: String, uk: String, de: String, pl: String): String = beta190Say(com.lormusic.app.model.LocalStrings.current, ru, en, uk, de, pl)

/** The same for those who know the language but do not draw. */
internal fun beta190Say(strings: com.lormusic.app.model.AppStrings, ru: String, en: String, uk: String, de: String, pl: String): String =
    when (strings) {
        com.lormusic.app.model.StringsRu, com.lormusic.app.model.StringsRandom -> ru
        com.lormusic.app.model.StringsUk -> uk
        com.lormusic.app.model.StringsDe -> de
        com.lormusic.app.model.StringsPl -> pl
        com.lormusic.app.model.StringsKk -> com.lormusic.app.model.KazakhNotes[en] ?: en
        else -> en
    }

private data class GalleryVideo(val uri: Uri, val name: String, val duration: Long)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun VideoPicker(close: () -> Unit, choose: (Uri, String) -> Unit) {
    val context = LocalContext.current
    val permissions = remember {
        when {
            Build.VERSION.SDK_INT >= 34 -> arrayOf(Manifest.permission.READ_MEDIA_VIDEO, Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED)
            Build.VERSION.SDK_INT >= 33 -> arrayOf(Manifest.permission.READ_MEDIA_VIDEO)
            else -> arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
        }
    }
    var granted by remember { mutableStateOf(permissions.any { ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED }) }
    val request = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        granted = it.values.any { result -> result }
    }
    var videos by remember { mutableStateOf(emptyList<GalleryVideo>()) }
    var active by remember { mutableStateOf<GalleryVideo?>(null) }
    LaunchedEffect(granted) {
        if (!granted) return@LaunchedEffect
        videos = withContext(Dispatchers.IO) {
            val collection = MediaStore.Video.Media.EXTERNAL_CONTENT_URI
            runCatching {
                context.contentResolver.query(collection, arrayOf("_id", "_display_name", "duration"), null, null, "date_added DESC")?.use { cursor ->
                    buildList {
                        while (cursor.moveToNext()) add(GalleryVideo(ContentUris.withAppendedId(collection, cursor.getLong(0)), cursor.getString(1).orEmpty(), cursor.getLong(2)))
                    }
                }.orEmpty()
            }.getOrDefault(emptyList())
        }
    }
    ModalBottomSheet(onDismissRequest = close) {
        Column(Modifier.fillMaxWidth().heightIn(max = 580.dp).padding(horizontal = 4.dp)) {
            Text(beta190Text("Видео", "Videos", "Відео", "Videos", "Filmy"), style = MaterialTheme.typography.titleLarge)
            if (!granted) TextButton({ request.launch(permissions) }) {
                Text(beta190Text("Разрешить доступ к видео", "Allow video access", "Дозволити доступ до відео", "Videozugriff erlauben", "Zezwól na dostęp do filmów"))
            } else {
                if (videos.isEmpty()) Text(beta190Text("Видео не найдены", "No videos found", "Відео не знайдено", "Keine Videos gefunden", "Nie znaleziono filmów"))
                LazyVerticalGrid(GridCells.Fixed(3), horizontalArrangement = Arrangement.spacedBy(3.dp),
                    verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    items(videos, key = { it.uri.toString() }) { video ->
                        val thumbnail by produceState<android.graphics.Bitmap?>(null, video.uri) {
                            value = withContext(Dispatchers.IO) {
                                runCatching {
                                    if (Build.VERSION.SDK_INT >= 29) context.contentResolver.loadThumbnail(video.uri, android.util.Size(256, 256), null)
                                    else android.media.MediaMetadataRetriever().let { retriever ->
                                        try { retriever.setDataSource(context, video.uri); retriever.getFrameAtTime(0) }
                                        finally { retriever.release() }
                                    }
                                }.getOrNull()
                            }
                        }
                        Surface(Modifier.aspectRatio(1f).clickable { active = video }, color = MaterialTheme.colorScheme.surfaceContainerHigh) {
                            Box {
                                thumbnail?.let { Image(it.asImageBitmap(), video.name, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
                                val seconds = video.duration / 1000
                                Surface(Modifier.align(Alignment.BottomStart).padding(4.dp), color = androidx.compose.ui.graphics.Color.Black.copy(alpha = .65f)) {
                                    Text("%d:%02d".format(seconds / 60, seconds % 60), Modifier.padding(horizontal = 5.dp), color = androidx.compose.ui.graphics.Color.White)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
    active?.let { video ->
        Dialog({ active = null }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
            Surface(Modifier.fillMaxSize()) {
                Column(Modifier.fillMaxSize().safeDrawingPadding()) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        TextButton({ active = null }) { Text("✕") }
                        Text(video.name, Modifier.weight(1f), maxLines = 1)
                        TextButton({ choose(video.uri, video.name) }) { Text("✓") }
                    }
                    VideoConversionPreview(video.uri, false, Modifier.fillMaxWidth().weight(1f))
                }
            }
        }
    }
}
