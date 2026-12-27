package com.lormusic.app.ui.screens

import com.lormusic.app.ui.components.SmoothTextField
import com.lormusic.app.ui.components.SmoothOutlinedTextField
import com.lormusic.app.ui.components.topBackdropBlur
import com.lormusic.app.ui.components.LocalBottomControlsHeight
import com.lormusic.app.ui.components.BetaTesterJoke
import com.lormusic.app.ui.components.BetaTesterJokeDialog
import com.lormusic.app.ui.components.BetaTesterJokeIcon
import com.lormusic.app.ui.components.headerGlassStyle
import io.github.ntvien.liquidglass.component.LiquidMenuDivider
import io.github.ntvien.liquidglass.component.LiquidMenuItem
import io.github.ntvien.liquidglass.component.LiquidMenuButton

import com.lormusic.app.ui.components.AnchoredBubbleMenu
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.animateContentSize
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.runtime.saveable.rememberSaveable
import com.lormusic.app.Haptic
import com.lormusic.app.haptic
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.lormusic.app.ui.components.ExpressiveHeaderBackground
import com.lormusic.app.ui.components.ExpressiveSearchTitle
import com.lormusic.app.ui.components.expressiveColors
import com.lormusic.app.data.AlphaNumericComparator
import com.lormusic.app.model.LibraryFilter
import com.lormusic.app.model.LocalStrings
import com.lormusic.app.model.Song
import com.lormusic.app.model.PlaybackContext
import com.lormusic.app.model.PlaybackContextType
import com.lormusic.app.model.SortOption
import com.lormusic.app.ui.components.ExpressiveLoadingIndicator
import com.lormusic.app.ui.components.SongRow
import com.lormusic.app.ui.components.appBackdropSource
import com.lormusic.app.ui.components.isLiquidGlassSupported
import com.lormusic.app.ui.components.liquidGlass
import com.lormusic.app.ui.components.liquidGlassBubble
import com.lormusic.app.ui.components.rememberSmoothFlingBehavior
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.HazeTint
import dev.chrisbanes.haze.hazeEffect
import dev.chrisbanes.haze.hazeSource

private const val HIDDEN_FOLDER_NAME = "__hidden__"

@Composable
fun LibraryScreen(
    songs: List<Song>,
    currentSong: Song?,
    isPlaying: Boolean,
    shuffleOn: Boolean = false,
    favoriteIds: Set<String>,
    hiddenSongIds: Set<String> = emptySet(),
    betaTesterJokes: Boolean = false,
    hideDemoTracks: Boolean = false,
    enableBlur: Boolean = true,
    useLiquidGlass: Boolean = false,
    classicLibraryDesign: Boolean = false,
    expressiveHeader: Boolean = false,
    betaExpandingSearch: Boolean = true,
    onCloseExternalSearch: () -> Unit = {},
    showTopSearchBar: Boolean = true,
    externalSearchActive: Boolean = false,
    selectedFilter: LibraryFilter,
    selectedSort: SortOption,
    hasStoragePermission: Boolean,
    isScanningLocal: Boolean,
    hazeState: HazeState,
    onSelectFilter: (LibraryFilter) -> Unit,
    onSelectSort: (SortOption) -> Unit,
    onRequestPermissionAndScan: () -> Unit,
    showBackupNotice: Boolean = false,
    onDismissBackupNotice: () -> Unit = {},
    onExportBackup: () -> Unit = {},
    onOpenLorraine: (androidx.compose.ui.geometry.Rect) -> Unit = {},
    onOpenTagFix: () -> Unit,
    onOpenYtMusic: () -> Unit = {},
    onOpenSoundCloud: () -> Unit = {},
    onPlayQueue: (List<Song>, Int, Boolean, PlaybackContext?) -> Unit = { _, _, _, _ -> },
    onToggleFavorite: (Song) -> Unit,
    onSongMoreClick: (Song) -> Unit,
    onSuggestions: (Boolean) -> Unit = {}
) {
    val strings = LocalStrings.current
    val view = LocalView.current
    val awards = com.lormusic.app.Achievements.of(view.context)
    var selectedFolder by remember { mutableStateOf<String?>(null) }
    var showSortMenu by remember { mutableStateOf(false) }
    var showMoreMenu by remember { mutableStateOf(false) }
    var converter by rememberSaveable { mutableStateOf(false) }
    if (converter) com.lormusic.app.ConverterDialog { converter = false }
    var activeJoke by remember { mutableStateOf<BetaTesterJoke?>(null) }
    var showMathNotes by rememberSaveable { mutableStateOf(false) }
    val converterTitle = com.lormusic.app.beta190Text("Видео в аудио", "Video to audio", "Відео в аудіо", "Video zu Audio", "Wideo na audio")
    val mathTitle = com.lormusic.app.mathNotesTitle()
    if (betaTesterJokes && showMathNotes) com.lormusic.app.MathNotes { showMathNotes = false }
    if (betaTesterJokes) {
        activeJoke?.let { BetaTesterJokeDialog(it, onDismiss = { activeJoke = null }) }
    }
    var isTopSearchExpanded by rememberSaveable { mutableStateOf(false) }
    var searchQuery by rememberSaveable { mutableStateOf("") }
    LaunchedEffect(searchQuery) { if (searchQuery.trim().equals("кириешки",true)) awards.award(31) }

    val isSearchVisible = if (showTopSearchBar) isTopSearchExpanded else externalSearchActive || (betaExpandingSearch && isTopSearchExpanded)
    LaunchedEffect(isSearchVisible) {
        if (!isSearchVisible) {
            searchQuery = ""
        }
    }

    val searchFocus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    fun closeSearch() {
        isTopSearchExpanded = false
        onCloseExternalSearch()
        searchQuery = ""
        keyboard?.hide()
    }
    BackHandler(enabled = isSearchVisible) { closeSearch() }
    DisposableEffect(Unit) { onDispose { keyboard?.hide() } }

    val density = LocalDensity.current
    val imeVisible = WindowInsets.ime.getBottom(density) > 0
    var keyboardWasShown by remember { mutableStateOf(false) }
    LaunchedEffect(imeVisible, isSearchVisible, betaExpandingSearch) {
        if (!isSearchVisible || !betaExpandingSearch) keyboardWasShown = false
        else if (imeVisible) keyboardWasShown = true
        else if (keyboardWasShown) closeSearch()
    }
    var headerHeightDp by remember { mutableStateOf(175.dp) }

    val baseSongsPool = remember(songs, hideDemoTracks) {
        if (hideDemoTracks) songs.filter { it.isLocal } else songs
    }

    val availableFolders = remember(baseSongsPool, hiddenSongIds) {
        val normalFolders = baseSongsPool
            .filter { !hiddenSongIds.contains(it.id) }
            .map { it.folderName }
            .distinct()
            .sorted()
        if (baseSongsPool.any { hiddenSongIds.contains(it.id) }) {
            normalFolders + HIDDEN_FOLDER_NAME
        } else {
            normalFolders
        }
    }

    val visibleFilters = remember(hideDemoTracks, hiddenSongIds) {
        LibraryFilter.entries.filter { filter ->
            when (filter) {
                LibraryFilter.DEMO -> false
                LibraryFilter.HIDDEN -> true
                else -> true
            }
        }
    }

    // Sorted apart from the filters: a like or a typed letter must not sort the whole library again.
    // All sorts are stable, so filtering afterwards gives the same order.
    val recent = selectedFilter == LibraryFilter.RECENT
    val sortedPool = remember(baseSongsPool, selectedSort, recent) {
        val alphaComparator = AlphaNumericComparator()
        val pool = if (recent) baseSongsPool.sortedByDescending { it.dateAddedSec } else baseSongsPool
        when (selectedSort) {
            SortOption.TITLE_ASC -> if (recent) pool else pool.sortedWith { a, b -> alphaComparator.compare(a.title, b.title) }
            SortOption.TITLE_DESC -> pool.sortedWith { a, b -> alphaComparator.compare(b.title, a.title) }
            SortOption.DATE_DESC -> pool.sortedByDescending { it.dateAddedSec }
            SortOption.ARTIST -> pool.sortedWith { a, b -> alphaComparator.compare(a.artist, b.artist) }
            SortOption.DURATION -> pool.sortedByDescending { it.durationMs }
        }
    }
    val filteredSongs = remember(
        sortedPool,
        if (selectedFilter == LibraryFilter.FAVORITES) favoriteIds else null,
        hiddenSongIds,
        selectedFilter,
        selectedFolder,
        searchQuery
    ) {
        val hidden = { song: Song -> hiddenSongIds.contains(song.id) }
        val base = when (selectedFilter) {
            LibraryFilter.ALL, LibraryFilter.RECENT -> sortedPool.filterNot(hidden)
            LibraryFilter.FAVORITES -> sortedPool.filter { !hidden(it) && favoriteIds.contains(it.id) }
            LibraryFilter.FOLDERS -> {
                when (val targetFolder = selectedFolder ?: availableFolders.firstOrNull()) {
                    null -> sortedPool.filterNot(hidden)
                    HIDDEN_FOLDER_NAME -> sortedPool.filter(hidden)
                    else -> sortedPool.filter { !hidden(it) && it.folderName == targetFolder }
                }
            }
            LibraryFilter.LOCAL -> sortedPool.filter { !hidden(it) && it.isLocal }
            LibraryFilter.DEMO -> sortedPool.filter { !hidden(it) && !it.isLocal }
            LibraryFilter.HIDDEN -> sortedPool.filter(hidden)
        }
        if (searchQuery.isBlank()) {
            base
        } else {
            val q = searchQuery.trim()
            base.filter {
                it.title.contains(q, ignoreCase = true) ||
                    it.artist.contains(q, ignoreCase = true) ||
                    it.album.contains(q, ignoreCase = true) ||
                    it.folderName.contains(q, ignoreCase = true)
            }
        }
    }

    val baseSurface = MaterialTheme.colorScheme.surface
    val topHeaderShape = RoundedCornerShape(bottomStart = 28.dp, bottomEnd = 28.dp)
    val smoothFling = rememberSmoothFlingBehavior()

    val chrome = expressiveColors()
    val bubbleModifier: @Composable (CornerBasedShape) -> Modifier = { shape ->
        if (expressiveHeader) Modifier.background(chrome.surfaceContainer.copy(alpha = .96f), shape)
            .border(1.dp, chrome.outlineVariant, shape)
        else Modifier.liquidGlassBubble(shape, hazeState, enableBlur, useLiquidGlass)
    }

    Box(modifier = Modifier.fillMaxSize()) {

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .hazeSource(state = hazeState)
                .appBackdropSource()
        ) {
            if (filteredSongs.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(top = headerHeightDp, bottom = LocalBottomControlsHeight.current + 16.dp, start = 32.dp, end = 32.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(
                            imageVector = if (selectedFilter == LibraryFilter.HIDDEN) Icons.Filled.VisibilityOff else Icons.Filled.MusicOff,
                            contentDescription = null,
                            modifier = Modifier.size(44.dp),
                            tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.4f)
                        )
                        Spacer(Modifier.height(10.dp))
                        Text(
                            text = when {
                                searchQuery.isNotBlank() -> "«$searchQuery» — ${strings.emptyTrackList}"
                                selectedFilter == LibraryFilter.HIDDEN -> strings.noTracksInHidden
                                selectedFilter == LibraryFilter.FAVORITES -> strings.noTracksInFavorites
                                selectedFilter == LibraryFilter.LOCAL -> strings.noTracksLocal
                                else -> strings.emptyTrackList
                            },
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.65f)
                        )
                    }
                }
            } else {
                LazyColumn(
                    flingBehavior = smoothFling,
                    contentPadding = PaddingValues(
                        start = 12.dp,
                        end = 12.dp,
                        top = headerHeightDp + 12.dp,
                        bottom = LocalBottomControlsHeight.current + 16.dp
                    ),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    if (!hasStoragePermission) {
                        item(key = "perm_card") {
                            ElevatedCard(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 4.dp, vertical = 4.dp),
                                shape = RoundedCornerShape(20.dp)
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.FolderOpen,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary
                                    )
                                    Spacer(Modifier.width(10.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = strings.deviceMusicTitle,
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.Bold
                                        )
                                        Text(
                                            text = strings.deviceMusicPermissionDesc,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f)
                                        )
                                    }
                                    FilledTonalButton(onClick = onRequestPermissionAndScan) {
                                        Text(strings.grantPermission)
                                    }
                                }
                            }
                        }
                    }

                    if (searchQuery.isBlank() && selectedFilter == LibraryFilter.ALL) item(key = "for_you") {
                        LaunchedEffect(Unit) { kotlinx.coroutines.delay(1200); onSuggestions(false) }
                        com.lormusic.app.ui.components.SuggestionShelves(com.lormusic.app.service.Suggestions.shelves, com.lormusic.app.service.Suggestions.filling, currentSong,
                            { list, index, title -> onPlayQueue(list, index, false, PlaybackContext(PlaybackContextType.RADIO, title)) }, onSongMoreClick, { onSuggestions(true) }, Modifier.padding(bottom = 10.dp))
                    }
                    itemsIndexed(
                        items = filteredSongs,
                        key = { _, s -> s.id },
                        contentType = { _, _ -> "song_row" }
                    ) { index, song ->
                        SongRow(
                            song = song,
                            isCurrentSong = currentSong?.id == song.id,
                            isPlaying = isPlaying,
                            isFavorite = favoriteIds.contains(song.id),
                            onClick = { if (searchQuery.isNotBlank()) awards.selectSearchResult(filteredSongs[index]); val ctx = if (selectedFilter == LibraryFilter.FAVORITES) PlaybackContext(PlaybackContextType.FAVORITES) else null; onPlayQueue(filteredSongs, index, false, ctx) },
                            onToggleFavorite = { onToggleFavorite(song) },
                            onMoreClick = { onSongMoreClick(song) }
                        )
                    }
                }
            }
        }

        Box(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .onGloballyPositioned { coords ->
                    headerHeightDp = with(density) { coords.size.height.toDp() }
                }
        ) {
            val topScrimColor = MaterialTheme.colorScheme.background
            if (expressiveHeader) {
                ExpressiveHeaderBackground(Modifier.matchParentSize())
            } else if (enableBlur) {
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .topBackdropBlur(hazeState, topScrimColor)
                )
            } else {
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .background(
                            Brush.verticalGradient(
                                listOf(
                                    topScrimColor.copy(alpha = 0.96f),
                                    topScrimColor.copy(alpha = 0.78f),
                                    topScrimColor.copy(alpha = 0.42f),
                                    Color.Transparent
                                )
                            )
                        )
                )
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = 14.dp, vertical = 8.dp)
            ) {
                @Composable
                fun MoreMenuDropdown() {
                    MaterialTheme(
                        shapes = MaterialTheme.shapes.copy(
                            extraSmall = RoundedCornerShape(22.dp)
                        )
                    ) {
                        AnchoredBubbleMenu(
                            expanded = showMoreMenu,
                            onDismissRequest = { showMoreMenu = false },
                            shape = RoundedCornerShape(24.dp)
                        ) {
                            DropdownMenuItem(
                                text = { Text(strings.playAll) },
                                leadingIcon = { Icon(Icons.Filled.PlayArrow, contentDescription = null) },
                                onClick = {
                                    showMoreMenu = false
                                    val ctx = if (selectedFilter == LibraryFilter.FAVORITES) PlaybackContext(PlaybackContextType.FAVORITES) else null
                                    onPlayQueue(filteredSongs, 0, false, ctx)
                                },
                                enabled = filteredSongs.isNotEmpty()
                            )
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        text = strings.shuffleAll,
                                        color = if (shuffleOn) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                        fontWeight = if (shuffleOn) FontWeight.Bold else FontWeight.Normal
                                    )
                                },
                                leadingIcon = {
                                    Icon(
                                        imageVector = Icons.Filled.Shuffle,
                                        contentDescription = null,
                                        tint = if (shuffleOn) MaterialTheme.colorScheme.primary else LocalContentColor.current
                                    )
                                },
                                trailingIcon = if (shuffleOn) {
                                    {
                                        Icon(
                                            imageVector = Icons.Filled.Check,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                } else null,
                                onClick = {
                                    showMoreMenu = false
                                    val ctx = if (selectedFilter == LibraryFilter.FAVORITES) PlaybackContext(PlaybackContextType.FAVORITES) else null
                                    onPlayQueue(filteredSongs, 0, true, ctx)
                                },
                                enabled = filteredSongs.isNotEmpty()
                            )
                            DropdownMenuItem(
                                text = { Text(strings.rescan) },
                                leadingIcon = { Icon(Icons.Filled.Refresh, contentDescription = null) },
                                onClick = {
                                    showMoreMenu = false
                                    onRequestPermissionAndScan()
                                },
                                enabled = !isScanningLocal
                            )
                            DropdownMenuItem(
                                text = { Text("TagFix") },
                                leadingIcon = { Icon(Icons.Filled.AutoFixHigh, contentDescription = null) },
                                onClick = { showMoreMenu = false; onOpenTagFix() }
                            )
                            DropdownMenuItem(
                                text = { Text(converterTitle) },
                                leadingIcon = { Icon(Icons.Filled.MusicNote, contentDescription = null) },
                                onClick = { showMoreMenu = false; converter = true }
                            )
                            if (betaTesterJokes) {
                                HorizontalDivider()
                                DropdownMenuItem(text = { Text(mathTitle) }, onClick = { showMoreMenu = false; showMathNotes = true })

                                BetaTesterJoke.entries.forEach { joke ->
                                    DropdownMenuItem(
                                        text = { Text(joke.label) },
                                        leadingIcon = { BetaTesterJokeIcon(joke) },
                                        onClick = {
                                            showMoreMenu = false
                                            if (joke == BetaTesterJoke.DOORS) awards.award(28)
                                            activeJoke = joke
                                        },
                                    )
                                }
                            }
                        }
                    }
                }

                @Composable
                fun MoreButtonBubble() {
                    if (useLiquidGlass && !com.lormusic.app.ui.components.LocalPureMaterialYou.current && com.lormusic.app.ui.components.isLiquidGlassSupported()) {
                        LiquidMenuButton(
                            items = buildList {
                                add(LiquidMenuItem(strings.playAll, Icons.Filled.PlayArrow, enabled = filteredSongs.isNotEmpty()) {
                                    val context = if (selectedFilter == LibraryFilter.FAVORITES) {
                                        PlaybackContext(PlaybackContextType.FAVORITES)
                                    } else null
                                    onPlayQueue(filteredSongs, 0, false, context)
                                })
                                add(LiquidMenuItem(strings.shuffleAll, Icons.Filled.Shuffle, enabled = filteredSongs.isNotEmpty()) {
                                    val context = if (selectedFilter == LibraryFilter.FAVORITES) {
                                        PlaybackContext(PlaybackContextType.FAVORITES)
                                    } else null
                                    onPlayQueue(filteredSongs, 0, true, context)
                                })
                                add(LiquidMenuDivider)
                                add(LiquidMenuItem(strings.rescan, Icons.Filled.Refresh, enabled = !isScanningLocal) {
                                    onRequestPermissionAndScan()
                                })
                                add(LiquidMenuItem("TagFix", Icons.Filled.AutoFixHigh) { onOpenTagFix() })
                                add(LiquidMenuItem(converterTitle, Icons.Filled.MusicNote) { converter = true })
                                if (betaTesterJokes) {
                                    add(LiquidMenuDivider)
                                    add(LiquidMenuItem(mathTitle, Icons.Filled.Calculate) { showMathNotes = true })

                                    BetaTesterJoke.entries.forEach { joke ->
                                        add(LiquidMenuItem(joke.label, iconContent = { BetaTesterJokeIcon(joke, it) }) {
                                            if (joke == BetaTesterJoke.DOORS) awards.award(28)
                                            activeJoke = joke
                                        })
                                    }
                                }
                            },
                            contentDescription = strings.actions,
                            style = headerGlassStyle(enableBlur),
                            modifier = Modifier.size(44.dp, 38.dp),
                            drawTriggerGlass = false,
                        ) {
                            Icon(
                                Icons.Filled.MoreVert,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        return
                    }

                    Box(
                        modifier = Modifier
                            .size(44.dp, 38.dp)
                            .clip(CircleShape)
                            .clickable {
                                view.haptic(Haptic.TAP)
                                showMoreMenu = true
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Filled.MoreVert,
                            contentDescription = strings.actions,
                            tint = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.size(20.dp)
                        )
                        MoreMenuDropdown()
                    }
                }

                @Composable
                fun SortButtonBubble() {
                    if(useLiquidGlass && !com.lormusic.app.ui.components.LocalPureMaterialYou.current && com.lormusic.app.ui.components.isLiquidGlassSupported()) {
                        LiquidMenuButton(
                            items=SortOption.entries.map { option -> LiquidMenuItem(option.getDisplayName(strings),if(option==selectedSort)Icons.Filled.Check else null){onSelectSort(option)} },
                            contentDescription = strings.sorting, style = headerGlassStyle(enableBlur), modifier = Modifier.size(48.dp)
                        ){Box(Modifier.fillMaxSize(),contentAlignment=Alignment.Center){Icon(Icons.AutoMirrored.Filled.Sort,null)}}
                        return
                    }

                    val sortShape = RoundedCornerShape(topStart = 26.dp, topEnd = 16.dp, bottomEnd = 26.dp, bottomStart = 16.dp)
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .then(if (expressiveHeader) Modifier.background(chrome.primaryContainer, sortShape) else bubbleModifier(CircleShape))
                            .clip(if (expressiveHeader) sortShape else CircleShape)
                            .clickable {
                                view.haptic(Haptic.TAP)
                                showSortMenu = true
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.Sort,
                            contentDescription = strings.sorting,
                            tint = if (expressiveHeader) chrome.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.size(20.dp)
                        )

                        MaterialTheme(
                            shapes = MaterialTheme.shapes.copy(
                                extraSmall = RoundedCornerShape(22.dp)
                            )
                        ) {
                            AnchoredBubbleMenu(
                                expanded = showSortMenu,
                                onDismissRequest = { showSortMenu = false },
                                shape = RoundedCornerShape(24.dp)
                            ) {
                                SortOption.entries.forEach { option ->
                                    DropdownMenuItem(
                                        text = { Text(option.getDisplayName(strings)) },
                                        leadingIcon = {
                                            if (selectedSort == option) {
                                                Icon(Icons.Filled.Check, contentDescription = null)
                                            }
                                        },
                                        onClick = {
                                            onSelectSort(option)
                                            showSortMenu = false
                                        }
                                    )
                                }
                            }
                        }
                    }
                }

                @Composable
                fun ServiceButtons() {
                    val shape = RoundedCornerShape(22.dp)
                    Row(
                        Modifier.height(36.dp).then(bubbleModifier(shape)).clip(shape),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(Modifier.size(44.dp, 36.dp).clickable(onClick = onOpenYtMusic), contentAlignment = Alignment.Center) {
                            Icon(Icons.Filled.PlayCircle, "YouTube Music", Modifier.size(23.dp))
                        }
                        VerticalDivider(Modifier.height(18.dp))
                        Box(Modifier.size(44.dp, 36.dp).clickable(onClick = onOpenSoundCloud), contentAlignment = Alignment.Center) {
                            Icon(androidx.compose.ui.res.painterResource(com.lormusic.app.R.drawable.ic_soundcloud), "SoundCloud", Modifier.size(24.dp))
                        }
                    }
                }

                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    val stackShape = RoundedCornerShape(22.dp)
                    var stackBounds by remember { mutableStateOf(androidx.compose.ui.geometry.Rect.Zero) }
                    val stackPress = io.github.ntvien.liquidglass.rememberGlassInteraction(stretchCards = true)
                    Column(Modifier.width(44.dp).onGloballyPositioned { stackBounds = it.boundsInRoot() }
                        .then(if (expressiveHeader) bubbleModifier(stackShape)
                            else Modifier.liquidGlassBubble(stackShape, hazeState, enableBlur, useLiquidGlass, interaction = stackPress))
                        .clip(stackShape),
                        horizontalAlignment = Alignment.CenterHorizontally) {
                        MoreButtonBubble()
                        // The capsule itself lights up under the finger; a ripple would be a square inside it.
                        Box(Modifier.size(44.dp, 38.dp).clickable(remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                            indication = null) { onOpenLorraine(stackBounds) }, contentAlignment = Alignment.Center) {
                            Icon(androidx.compose.ui.res.painterResource(com.lormusic.app.R.drawable.ic_lorraine), "Lorraine", Modifier.size(22.dp))
                        }
                    }
                    Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        val searchShape = RoundedCornerShape(22.dp)
                        BoxWithConstraints(
                            Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 8.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            val bubbleWidth by animateDpAsState(
                                if (betaExpandingSearch && isSearchVisible) maxWidth else 136.dp.coerceAtMost(maxWidth),
                                animationSpec = tween(260),
                                label = "searchBubbleWidth"
                            )
                            Box(
                                modifier = Modifier
                                    .then(
                                        if (betaExpandingSearch) Modifier.width(bubbleWidth)
                                        else Modifier.wrapContentWidth()
                                    )
                                    .height(38.dp)
                                    .clip(searchShape)
                                    .then(bubbleModifier(searchShape))
                                    .clickable(enabled = showTopSearchBar && betaExpandingSearch && !isSearchVisible) {
                                        isTopSearchExpanded = true
                                    }
                                    .padding(horizontal = if (betaExpandingSearch) 14.dp else 20.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                val isExpandedSearch = betaExpandingSearch && isSearchVisible
                                Box(
                                    modifier = Modifier.fillMaxSize(),
                                    contentAlignment = Alignment.Center
                                ) {
                                    androidx.compose.animation.AnimatedVisibility(
                                        visible = !isExpandedSearch,
                                        enter = fadeIn(tween(180, delayMillis = 70)),
                                        exit = fadeOut(tween(110))
                                    ) {
                                        Text(
                                            strings.navLibrary,
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.ExtraBold,
                                            maxLines = 1
                                        )
                                    }
                                    androidx.compose.animation.AnimatedVisibility(
                                        visible = isExpandedSearch,
                                        enter = fadeIn(tween(180, delayMillis = 70)),
                                        exit = fadeOut(tween(110))
                                    ) {
                                        LaunchedEffect(Unit) {
                                            searchFocus.requestFocus()
                                            keyboard?.show()
                                        }
                                        SmoothTextField(
                                            value = searchQuery,
                                            onValueChange = { searchQuery = it },
                                            singleLine = true,
                                            textStyle = MaterialTheme.typography.bodyLarge.copy(textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                                                color = MaterialTheme.colorScheme.onSurface
                                            ),
                                            cursorColor = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .focusRequester(searchFocus),
                                            decorationBox = { inner ->
                                                Row(verticalAlignment = Alignment.CenterVertically) {
                                                    Spacer(Modifier.width(32.dp))
                                                    Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                                                        if (searchQuery.isEmpty()) {
                                                            Text(
                                                                strings.searchTitle,
                                                                modifier = Modifier.fillMaxWidth(),
                                                                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                                maxLines = 1
                                                            )
                                                        }
                                                        inner()
                                                    }
                                                    IconButton(
                                                        onClick = {
                                                            if (searchQuery.isNotEmpty()) searchQuery = ""
                                                            else closeSearch()
                                                        },
                                                        modifier = Modifier.size(32.dp)
                                                    ) {
                                                        Icon(
                                                            Icons.Filled.Close,
                                                            strings.clear,
                                                            modifier = Modifier.size(18.dp)
                                                        )
                                                    }
                                                }
                                            }
                                        )
                                    }
                                }
                            }
                        }

                        if (!isSearchVisible) ServiceButtons()
                    }
                    SortButtonBubble()
                }

                AnimatedVisibility(visible = isSearchVisible && !betaExpandingSearch) {
                    Column {
                        Spacer(Modifier.height(14.dp))
                        SmoothOutlinedTextField(
                            value = searchQuery,
                            onValueChange = { searchQuery = it },
                            placeholder = { Text(strings.searchPlaceholder, modifier = Modifier.fillMaxWidth(), textAlign = androidx.compose.ui.text.style.TextAlign.Center) },
            textStyle = MaterialTheme.typography.bodyLarge.copy(textAlign = androidx.compose.ui.text.style.TextAlign.Center),
                            leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                            trailingIcon = {
                                if (searchQuery.isNotEmpty()) {
                                    IconButton(onClick = { searchQuery = "" }) {
                                        Icon(Icons.Filled.Clear, contentDescription = strings.clear)
                                    }
                                }
                            },
                            singleLine = true,
                            shape = RoundedCornerShape(18.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .then(bubbleModifier(RoundedCornerShape(18.dp)))
                        )
                    }
                }
            }
        }
    }
}

/** The icons of the header capsule, for the glass that grows out of it to dissolve. */
@Composable
internal fun LorraineCapsuleIcons(bounds: androidx.compose.ui.geometry.Rect) {
    val tint = MaterialTheme.colorScheme.onSurface
    val size = with(LocalDensity.current) { androidx.compose.ui.unit.DpSize(bounds.width.toDp(), bounds.height.toDp()) }
    Box(Modifier.size(size)) {
        Icon(Icons.Filled.MoreVert, null, Modifier.align(Alignment.TopCenter).padding(top = (size.height - 38.dp - 22.dp) / 2).size(22.dp), tint)
        Icon(androidx.compose.ui.res.painterResource(com.lormusic.app.R.drawable.ic_lorraine), null,
            Modifier.align(Alignment.BottomCenter).padding(bottom = 8.dp).size(22.dp), tint)
    }
}
