package com.lormusic.app

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.util.Base64
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream

private data class GalleryImage(val uri: Uri, val name: String)

internal suspend fun decodeThumbnailBitmap(context: Context, uri: Uri, maxSide: Int = 256): Bitmap? =
    withContext(Dispatchers.IO) {
        runCatching {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@runCatching null
            var sample = 1
            while (bounds.outWidth / sample > maxSide * 2 || bounds.outHeight / sample > maxSide * 2) {
                sample *= 2
            }
            val opts = BitmapFactory.Options().apply { inSampleSize = sample }
            context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) }
        }.getOrNull()
    }

internal suspend fun encodeImageToDataUri(context: Context, uri: Uri, maxSide: Int = 1024): String? =
    withContext(Dispatchers.IO) {
        runCatching {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@runCatching null
            var sample = 1
            while (bounds.outWidth / sample > maxSide * 2 || bounds.outHeight / sample > maxSide * 2) {
                sample *= 2
            }
            val opts = BitmapFactory.Options().apply { inSampleSize = sample }
            val raw = context.contentResolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it, null, opts)
            } ?: return@runCatching null
            val scale = minOf(1f, maxSide.toFloat() / maxOf(raw.width, raw.height).coerceAtLeast(1))
            val bmp = if (scale < 1f) {
                Bitmap.createScaledBitmap(raw, (raw.width * scale).toInt().coerceAtLeast(1), (raw.height * scale).toInt().coerceAtLeast(1), true)
                    .also { if (it !== raw) raw.recycle() }
            } else raw
            val out = ByteArrayOutputStream()
            bmp.compress(Bitmap.CompressFormat.JPEG, 82, out)
            bmp.recycle()
            "data:image/jpeg;base64," + Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
        }.getOrNull()
    }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ImagePicker(
    language: String,
    close: () -> Unit,
    choose: (Uri, String) -> Unit
) {
    val context = LocalContext.current
    val permissions = remember {
        when {
            Build.VERSION.SDK_INT >= 34 -> arrayOf(Manifest.permission.READ_MEDIA_IMAGES, Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED)
            Build.VERSION.SDK_INT >= 33 -> arrayOf(Manifest.permission.READ_MEDIA_IMAGES)
            else -> arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
        }
    }
    var granted by remember {
        mutableStateOf(
            if (Build.VERSION.SDK_INT >= 33) {
                ContextCompat.checkSelfPermission(context, Manifest.permission.READ_MEDIA_IMAGES) == PackageManager.PERMISSION_GRANTED
            } else {
                ContextCompat.checkSelfPermission(context, Manifest.permission.READ_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED
            }
        )
    }
    var reloadTick by remember { mutableIntStateOf(0) }
    val request = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { res ->
        granted = res.values.any { it }
        reloadTick++
    }
    val systemPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) choose(uri, "photo.jpg")
    }
    var images by remember { mutableStateOf(emptyList<GalleryImage>()) }
    LaunchedEffect(granted, reloadTick) {
        if (!granted) return@LaunchedEffect
        images = withContext(Dispatchers.IO) {
            val collection = MediaStore.Images.Media.EXTERNAL_CONTENT_URI
            runCatching {
                context.contentResolver.query(collection, arrayOf("_id", "_display_name"), null, null, "date_added DESC")?.use { cursor ->
                    buildList {
                        var count = 0
                        while (cursor.moveToNext() && count < 200) {
                            add(GalleryImage(ContentUris.withAppendedId(collection, cursor.getLong(0)), cursor.getString(1).orEmpty().ifBlank { "photo.jpg" }))
                            count++
                        }
                    }
                }.orEmpty()
            }.getOrDefault(emptyList())
        }
    }

    val titleText = when (language) {
        "ru" -> "Фотографии"
        "kk" -> "Фотосуреттер"
        "uk" -> "Фотографії"
        "de" -> "Fotos"
        "pl" -> "Zdjęcia"
        else -> "Photos"
    }
    val allowText = when (language) {
        "ru" -> "Разрешить доступ к фото"
        "kk" -> "Фотоға рұқсат беру"
        "uk" -> "Дозволити доступ до фото"
        "de" -> "Fotozugriff erlauben"
        "pl" -> "Zezwól na dostęp do zdjęć"
        else -> "Allow photo access"
    }
    val galleryText = when (language) {
        "ru" -> "Галерея"
        "kk" -> "Галерея"
        "uk" -> "Галерея"
        "de" -> "Galerie"
        "pl" -> "Galeria"
        else -> "Gallery"
    }
    val emptyText = when (language) {
        "ru" -> "Фотографии не найдены"
        "kk" -> "Фотосуреттер табылмады"
        "uk" -> "Фотографій не знайдено"
        "de" -> "Keine Fotos gefunden"
        "pl" -> "Nie znaleziono zdjęć"
        else -> "No photos found"
    }

    ModalBottomSheet(onDismissRequest = close) {
        Column(
            Modifier
                .fillMaxWidth()
                .heightIn(max = 560.dp)
                .navigationBarsPadding()
                .padding(horizontal = 8.dp)
        ) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(titleText, style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                TextButton(onClick = { systemPicker.launch("image/*") }) {
                    Text(galleryText)
                }
            }
            if (!granted) {
                Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = { request.launch(permissions) }) {
                            Text(allowText)
                        }
                        TextButton(onClick = { systemPicker.launch("image/*") }) {
                            Text(galleryText)
                        }
                    }
                }
            } else if (images.isEmpty()) {
                Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(emptyText, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        OutlinedButton(onClick = { request.launch(permissions) }) {
                            Text(allowText)
                        }
                    }
                }
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(3),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier.fillMaxWidth().weight(1f, fill = false)
                ) {
                    items(images, key = { it.uri.toString() }) { img ->
                        val thumbnail by produceState<Bitmap?>(null, img.uri) {
                            value = withContext(Dispatchers.IO) {
                                runCatching {
                                    if (Build.VERSION.SDK_INT >= 29) {
                                        context.contentResolver.loadThumbnail(img.uri, android.util.Size(256, 256), null)
                                    } else {
                                        val opts = BitmapFactory.Options().apply { inSampleSize = 4 }
                                        context.contentResolver.openInputStream(img.uri)?.use { BitmapFactory.decodeStream(it, null, opts) }
                                    }
                                }.getOrNull()
                            }
                        }
                        Surface(
                            modifier = Modifier
                                .aspectRatio(1f)
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { choose(img.uri, img.name) },
                            color = MaterialTheme.colorScheme.surfaceContainerHigh
                        ) {
                            thumbnail?.let {
                                Image(it.asImageBitmap(), img.name, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
        }
    }
}
