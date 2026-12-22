package com.lormusic.app.ui.components

import com.lormusic.app.model.LocalStrings

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.lormusic.app.data.TagFixEngine
import com.lormusic.app.model.Song
import com.lormusic.app.model.SongTagOverride
import com.lormusic.app.model.TagFixProposal
import com.lormusic.app.ui.components.PreviewBackHandler as BackHandler
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TagEditorSheet(
    song: Song,
    onDismiss: () -> Unit,
    onSave: (SongTagOverride) -> Unit
) {
    val context = LocalContext.current
    val strings = LocalStrings.current
    val scope = rememberCoroutineScope()

    var title by remember(song.id) { mutableStateOf(song.title) }
    var artist by remember(song.id) { mutableStateOf(song.artist) }
    var album by remember(song.id) { mutableStateOf(song.album) }
    var genre by remember(song.id) { mutableStateOf(song.genre.ifBlank { "Indie / Pop" }) }
    var year by remember(song.id) { mutableStateOf(song.year.ifBlank { "2026" }) }
    var trackNumber by remember(song.id) { mutableStateOf(song.trackNumber.ifBlank { "1" }) }
    var customLyrics by remember(song.id) { mutableStateOf(song.customLyrics.orEmpty()) }
    var coverUri by remember(song.id) { mutableStateOf(song.albumArtUri) }
    var isSearchingOnline by remember { mutableStateOf(false) }
    var backProgress by remember { mutableFloatStateOf(0f) }

    BackHandler(previewOverride = { backProgress = it }) {
        onDismiss()
    }

    val imagePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { pickedUri ->
        if (pickedUri != null) {
            scope.launch {
                val savedUri = TagFixEngine.copyPickedCoverToDisk(context, song.id, pickedUri)
                if (savedUri != null) {
                    coverUri = savedUri
                }
            }
        }
    }

    Surface(
        modifier = Modifier
            .fillMaxSize()
            .backPreviewTransform { backProgress },
        color = MaterialTheme.colorScheme.background
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    onClick = onDismiss,
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.18f)),
                    modifier = Modifier.size(42.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Filled.ChevronLeft,
                            contentDescription = strings.back,
                            tint = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
                Text(
                    text = strings.tagEditorTitle,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .weight(1f)
                        .padding(horizontal = 12.dp),
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center
                )
                Spacer(Modifier.size(42.dp))
            }

            Spacer(Modifier.height(10.dp))

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .verticalScroll(rememberScrollState()),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                SongArtwork(
                    seed = song.coverColorSeed,
                    albumArtUri = coverUri,
                    songUri = song.uri,
                    cornerRadius = 22.dp,
                    modifier = Modifier.size(104.dp)
                )
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilledTonalButton(
                        onClick = { imagePickerLauncher.launch("image/*") },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Icon(Icons.Filled.Image, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(strings.coverFromGallery)
                    }
                    OutlinedButton(
                        onClick = {
                            if (!isSearchingOnline) {
                                isSearchingOnline = true
                                scope.launch {
                                    val found = TagFixEngine.analyzeSingleSong(
                                        context,
                                        song.copy(title = title, artist = artist, album = album)
                                    )
                                    title = found.proposedTitle
                                    artist = found.proposedArtist
                                    album = found.proposedAlbum
                                    if (found.proposedYear.isNotBlank()) year = found.proposedYear
                                    if (found.proposedGenre.isNotBlank()) genre = found.proposedGenre
                                    if (!found.proposedCoverUri.isNullOrBlank()) coverUri = found.proposedCoverUri
                                    isSearchingOnline = false
                                }
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        if (isSearchingOnline) {
                            ExpressiveLoadingIndicator(size = 20.dp)
                        } else {
                            Icon(Icons.Filled.AutoFixHigh, contentDescription = null, modifier = Modifier.size(18.dp))
                        }
                        Spacer(Modifier.width(6.dp))
                        Text(strings.autoSearchTags)
                    }
                    Spacer(Modifier.height(6.dp))
                    FilledTonalButton(
                        onClick = {
                            if (!isSearchingOnline) {
                                isSearchingOnline = true
                                scope.launch {
                                    val found = TagFixEngine.recognizeTrackShazam(context, song)
                                    title = found.proposedTitle
                                    artist = found.proposedArtist
                                    album = found.proposedAlbum
                                    if (found.proposedYear.isNotBlank()) year = found.proposedYear
                                    if (found.proposedGenre.isNotBlank()) genre = found.proposedGenre
                                    if (!found.proposedCoverUri.isNullOrBlank()) coverUri = found.proposedCoverUri
                                    isSearchingOnline = false
                                }
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Icon(Icons.Filled.Hearing, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(strings.recognizeViaShazam)
                    }
                }
            }

            Spacer(Modifier.height(14.dp))

            SmoothOutlinedTextField(
                value = title,
                onValueChange = { title = it },
                label = { Text(strings.trackTitleField) },
                leadingIcon = { Icon(Icons.Filled.MusicNote, contentDescription = null) },
                singleLine = true,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(10.dp))

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .verticalScroll(rememberScrollState()),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {

            SmoothOutlinedTextField(
                value = artist,
                onValueChange = { artist = it },
                label = { Text(strings.artistField) },
                leadingIcon = { Icon(Icons.Filled.Person, contentDescription = null) },
                singleLine = true,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(10.dp))

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .verticalScroll(rememberScrollState()),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {

            SmoothOutlinedTextField(
                value = album,
                onValueChange = { album = it },
                label = { Text(strings.albumField) },
                leadingIcon = { Icon(Icons.Filled.Album, contentDescription = null) },
                singleLine = true,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(10.dp))

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .verticalScroll(rememberScrollState()),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                SmoothOutlinedTextField(
                    value = genre,
                    onValueChange = { genre = it },
                    label = { Text(strings.genreField) },
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.weight(1.3f)
                )
                SmoothOutlinedTextField(
                    value = year,
                    onValueChange = { year = it },
                    label = { Text(strings.yearField) },
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.weight(0.9f)
                )
                SmoothOutlinedTextField(
                    value = trackNumber,
                    onValueChange = { trackNumber = it },
                    label = { Text("№") },
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.weight(0.7f)
                )
            }

            Spacer(Modifier.height(10.dp))

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .verticalScroll(rememberScrollState()),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {

            SmoothOutlinedTextField(
                value = customLyrics,
                onValueChange = { customLyrics = it },
                label = { Text(strings.lyricsField) },
                minLines = 3,
                maxLines = 5,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth()
            )

            Spacer(Modifier.height(16.dp))
            }

            Spacer(Modifier.height(12.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = onDismiss,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp),
                    shape = CircleShape
                ) {
                    Text(strings.cancel)
                }
                Button(
                    onClick = {
                        onSave(
                            SongTagOverride(
                                songId = song.id,
                                title = title.trim().ifBlank { song.title },
                                artist = artist.trim().ifBlank { song.artist },
                                album = album.trim().ifBlank { song.album },
                                genre = genre.trim(),
                                year = year.trim(),
                                trackNumber = trackNumber.trim(),
                                albumArtUri = coverUri,
                                customLyrics = customLyrics.trim().takeIf { it.isNotBlank() }
                            )
                        )
                        onDismiss()
                    },
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp),
                    shape = CircleShape
                ) {
                    Icon(Icons.Filled.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(strings.save)
                }
            }
        }
    }
}
}
}
}

}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TagFixModalSheet(
    songs: List<Song>,
    onDismiss: () -> Unit,
    onApplyProposals: (List<TagFixProposal>) -> Unit
) {
    val context = LocalContext.current
    val strings = LocalStrings.current
    val scope = rememberCoroutineScope()

    val problematicIds = remember(songs) {
        songs.filter { TagFixEngine.isProblematicSong(it) }.map { it.id }.toSet()
    }
    var selectedIds by remember(songs) {
        mutableStateOf(if (problematicIds.isNotEmpty()) problematicIds else songs.take(10).map { it.id }.toSet())
    }

    var isAnalyzing by remember { mutableStateOf(false) }
    var recognizingSongId by remember { mutableStateOf<String?>(null) }
    var progressCurrent by remember { mutableIntStateOf(0) }
    var progressTotal by remember { mutableIntStateOf(0) }
    var proposals by remember { mutableStateOf<List<TagFixProposal>?>(null) }
    var searchQuery by remember { mutableStateOf("") }
    var sortProblematicFirst by remember { mutableStateOf(true) }
    var backProgress by remember { mutableFloatStateOf(0f) }

    BackHandler(previewOverride = { backProgress = it }) {
        if (proposals != null && !isAnalyzing) {
            proposals = null
        } else {
            onDismiss()
        }
    }

    val filteredSongs = remember(songs, searchQuery, sortProblematicFirst, problematicIds) {
        val q = searchQuery.trim().lowercase()
        val base = if (q.isEmpty()) songs else {
            songs.filter {
                it.title.lowercase().contains(q) || it.artist.lowercase().contains(q)
            }
        }
        if (sortProblematicFirst) {
            base.sortedWith(
                compareByDescending<Song> { problematicIds.contains(it.id) }
                    .thenBy { it.title.lowercase() }
            )
        } else {
            base.sortedBy { it.title.lowercase() }
        }
    }

    Surface(
        modifier = Modifier
            .fillMaxSize()
            .backPreviewTransform { backProgress },
        color = MaterialTheme.colorScheme.background
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    onClick = {
                        if (proposals != null && !isAnalyzing) proposals = null else onDismiss()
                    },
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.18f)),
                    modifier = Modifier.size(42.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Filled.ChevronLeft,
                            contentDescription = strings.back,
                            tint = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
                Text(
                    text = if (proposals == null) "TagFix" else strings.tagFixConfirmTitle,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .weight(1f)
                        .padding(horizontal = 12.dp),
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center
                )
                Surface(
                    onClick = { sortProblematicFirst = !sortProblematicFirst },
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.18f)),
                    modifier = Modifier.size(42.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.Sort,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }

            Spacer(Modifier.height(12.dp))

            when {
                isAnalyzing -> {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(260.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            ExpressiveLoadingIndicator(size = 64.dp)
                            Spacer(Modifier.height(14.dp))
                            Text(
                                text = strings.tagFixProgressFormat.format(progressCurrent, progressTotal),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = strings.tagFixShazamHint,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.65f)
                            )
                        }
                    }
                }

                proposals != null -> {
                    val currentProposals = proposals!!
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        itemsIndexed(currentProposals) { idx, prop ->
                            Surface(
                                shape = RoundedCornerShape(20.dp),
                                color = if (prop.isAudioRecognized) {
                                    MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.38f)
                                } else {
                                    MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        val updated = currentProposals.toMutableList()
                                        updated[idx] = prop.copy(isSelected = !prop.isSelected)
                                        proposals = updated
                                    }
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    SongArtwork(
                                        seed = prop.originalSong.coverColorSeed,
                                        albumArtUri = prop.proposedCoverUri,
                                        songUri = prop.originalSong.uri,
                                        cornerRadius = 14.dp,
                                        modifier = Modifier.size(56.dp)
                                    )
                                    Spacer(Modifier.width(12.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        if (prop.isAudioRecognized) {
                                            Surface(
                                                color = MaterialTheme.colorScheme.primary,
                                                shape = RoundedCornerShape(8.dp)
                                            ) {
                                                Text(
                                                    text = strings.tagFixShazamMatchTitle,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onPrimary,
                                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                                )
                                            }
                                            Spacer(Modifier.height(4.dp))
                                        }
                                        Text(
                                            text = strings.tagFixWasFormat.format(prop.originalSong.title, prop.originalSong.artist),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = prop.proposedTitle,
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.ExtraBold,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = "${prop.proposedArtist} • ${prop.proposedAlbum}",
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.primary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    IconButton(
                                        onClick = {
                                            if (recognizingSongId == null) {
                                                recognizingSongId = prop.originalSong.id
                                                scope.launch {
                                                    val shazamRes = TagFixEngine.recognizeTrackShazam(context, prop.originalSong)
                                                    val updated = currentProposals.toMutableList()
                                                    updated[idx] = shazamRes.copy(isSelected = true)
                                                    proposals = updated
                                                    recognizingSongId = null
                                                }
                                            }
                                        }
                                    ) {
                                        if (recognizingSongId == prop.originalSong.id) {
                                            ExpressiveLoadingIndicator(size = 20.dp)
                                        } else {
                                            Icon(
                                                imageVector = Icons.Filled.Hearing,
                                                contentDescription = strings.recognizeViaShazam,
                                                tint = MaterialTheme.colorScheme.primary
                                            )
                                        }
                                    }
                                    Checkbox(
                                        checked = prop.isSelected,
                                        onCheckedChange = { checked ->
                                            val updated = currentProposals.toMutableList()
                                            updated[idx] = prop.copy(isSelected = checked)
                                            proposals = updated
                                        }
                                    )
                                }
                            }
                        }
                    }

                    Spacer(Modifier.height(12.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedButton(
                            onClick = { proposals = null },
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(16.dp)
                        ) {
                            Text(strings.back)
                        }
                        val confirmed = currentProposals.filter { it.isSelected }
                        Button(
                            onClick = {
                                onApplyProposals(confirmed)
                                onDismiss()
                            },
                            enabled = confirmed.isNotEmpty(),
                            modifier = Modifier.weight(1.3f),
                            shape = RoundedCornerShape(16.dp)
                        ) {
                            Icon(Icons.Filled.DoneAll, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(strings.tagFixConfirmCount.format(confirmed.size))
                        }
                    }
                }

                else -> {
                    SmoothOutlinedTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        placeholder = { Text(strings.searchPlaceholder) },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Filled.Search,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
                            )
                        },
                        trailingIcon = {
                            if (searchQuery.isNotEmpty()) {
                                IconButton(onClick = { searchQuery = "" }) {
                                    Icon(Icons.Filled.Close, contentDescription = null)
                                }
                            }
                        },
                        singleLine = true,
                        shape = RoundedCornerShape(24.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedContainerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                            unfocusedContainerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
                            focusedBorderColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.3f),
                            unfocusedBorderColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.15f)
                        ),
                        modifier = Modifier.fillMaxWidth()
                    )

                    Spacer(Modifier.height(10.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)
                    ) {
                        FilterChip(
                            selected = selectedIds == problematicIds && problematicIds.isNotEmpty(),
                            onClick = { selectedIds = problematicIds },
                            label = { Text(strings.tagFixProblematicTab.format(problematicIds.size)) },
                            shape = CircleShape
                        )
                        FilterChip(
                            selected = selectedIds.size == songs.size,
                            onClick = { selectedIds = songs.map { it.id }.toSet() },
                            label = { Text(strings.tagFixAllTab.format(songs.size)) },
                            shape = CircleShape
                        )
                        FilterChip(
                            selected = selectedIds.isEmpty(),
                            onClick = { selectedIds = emptySet() },
                            label = { Text(strings.reset) },
                            shape = CircleShape
                        )
                    }

                    Spacer(Modifier.height(8.dp))

                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        items(filteredSongs, key = { it.id }) { song ->
                            val isSelected = selectedIds.contains(song.id)
                            val isRandom = TagFixEngine.isRandomOrUnnamed(song)
                            val isProb = problematicIds.contains(song.id)

                            Surface(
                                shape = RoundedCornerShape(18.dp),
                                color = if (isSelected) {
                                    MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f)
                                } else {
                                    MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        val next = selectedIds.toMutableSet()
                                        if (isSelected) next.remove(song.id) else next.add(song.id)
                                        selectedIds = next
                                    }
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    SongArtwork(
                                        seed = song.coverColorSeed,
                                        albumArtUri = song.albumArtUri,
                                        songUri = song.uri,
                                        cornerRadius = 12.dp,
                                        modifier = Modifier.size(44.dp)
                                    )
                                    Spacer(Modifier.width(10.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = song.title,
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        val hint = when {
                                            isRandom -> strings.tagFixRandomNameHint
                                            isProb -> strings.tagFixNeedsCleaningHint.format(song.artist)
                                            else -> song.artist
                                        }
                                        Text(
                                            text = hint,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = if (isRandom) MaterialTheme.colorScheme.primary
                                            else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.65f),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    IconButton(
                                        onClick = {
                                            if (recognizingSongId == null) {
                                                recognizingSongId = song.id
                                                scope.launch {
                                                    val shazamRes = TagFixEngine.recognizeTrackShazam(context, song)
                                                    proposals = listOf(shazamRes.copy(isSelected = true))
                                                    recognizingSongId = null
                                                }
                                            }
                                        }
                                    ) {
                                        if (recognizingSongId == song.id) {
                                            ExpressiveLoadingIndicator(size = 20.dp)
                                        } else {
                                            Icon(
                                                imageVector = Icons.Filled.Hearing,
                                                contentDescription = strings.recognizeViaShazam,
                                                tint = MaterialTheme.colorScheme.primary
                                            )
                                        }
                                    }
                                    Checkbox(
                                        checked = isSelected,
                                        onCheckedChange = { checked ->
                                            val next = selectedIds.toMutableSet()
                                            if (checked) next.add(song.id) else next.remove(song.id)
                                            selectedIds = next
                                        }
                                    )
                                }
                            }
                        }
                    }

                    Spacer(Modifier.height(12.dp))

                    Button(
                        onClick = {
                            val targetSongs = songs.filter { selectedIds.contains(it.id) }
                            if (targetSongs.isNotEmpty()) {
                                isAnalyzing = true
                                progressCurrent = 0
                                progressTotal = targetSongs.size
                                scope.launch {
                                    val analyzed = TagFixEngine.analyzeSongs(context, targetSongs) { cur, tot ->
                                        progressCurrent = cur
                                        progressTotal = tot
                                    }
                                    proposals = analyzed
                                    isAnalyzing = false
                                }
                            }
                        },
                        enabled = selectedIds.isNotEmpty(),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp),
                        shape = RoundedCornerShape(25.dp)
                    ) {
                        Icon(Icons.Filled.AutoFixHigh, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text(strings.tagFixFixSelected.format(selectedIds.size))
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
        }
    }
}
