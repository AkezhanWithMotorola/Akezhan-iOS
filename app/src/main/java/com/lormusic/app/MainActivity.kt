@file:OptIn(androidx.compose.animation.ExperimentalSharedTransitionApi::class)

package com.lormusic.app

import android.Manifest
import android.app.Activity
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import com.lormusic.app.ui.components.backPreviewTransform
import com.lormusic.app.ui.components.PreviewBackHandler as BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.animation.*
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ElectricBolt
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.Alignment
import com.lormusic.app.ui.components.parallax
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.lormusic.app.model.betaText
import com.lormusic.app.model.AppLanguage
import com.lormusic.app.model.LocalStrings
import com.lormusic.app.model.Song
import com.lormusic.app.model.ThemeMode
import com.lormusic.app.model.resolveStrings
import com.lormusic.app.ui.components.LocalPureMaterialYou
import com.lormusic.app.ui.components.*
import com.lormusic.app.ui.components.backdrop.backdrops.rememberLayerBackdrop
import com.lormusic.app.ui.screens.*
import com.lormusic.app.ui.theme.LorMusicTheme
import com.lormusic.app.viewmodel.PlayerViewModel
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.HazeTint
import dev.chrisbanes.haze.hazeEffect

class MainActivity : ComponentActivity() {

    private val playerViewModel: PlayerViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        AppNotices.readIntent(intent)
        enableEdgeToEdge()
        // The picture of the start would be drawn under everything for as long as the app is open.
        window.setBackgroundDrawableResource(R.color.splash_back)
        setContent {
            val themeMode by playerViewModel.themeMode
            val accentColor by playerViewModel.accentColor
            val useDynamicColor by playerViewModel.useDynamicColor
            val darkTheme = when (themeMode) {
                ThemeMode.SYSTEM -> isSystemInDarkTheme()
                ThemeMode.DARK -> true
                ThemeMode.LIGHT -> false
            }

            val playing by playerViewModel.currentSong
            remember { com.lormusic.app.ui.theme.CoverColors.open(this) }
            // The names of the songs are offered while somebody types.
            val library by playerViewModel.allSongs
            LaunchedEffect(library) { kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) { com.lormusic.app.keyboard.Suggest.learn(library.asSequence().flatMap { sequenceOf(it.artist, it.title) }) } }
            LaunchedEffect(playing?.id, playing?.albumArtUri) { com.lormusic.app.ui.theme.CoverColors.follow(this@MainActivity, playing) }
            LorMusicTheme(
                darkTheme = darkTheme,
                dynamicColor = useDynamicColor,
                accentColor = accentColor,
                blueControls = playerViewModel.useLiquidGlass.value && !playerViewModel.pureMaterialYou.value && isLiquidGlassSupported()
            ) {
                com.lormusic.app.keyboard.KeyboardHost(playerViewModel.effectiveAppLanguage.code) {
                    com.lormusic.app.ui.components.SplashHost { com.lormusic.app.ui.components.ParallaxHost { LorMusicMainContent(playerViewModel) } }
                }
            }
        }
    }

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        AppNotices.readIntent(intent)
    }
}

@Composable
fun LorMusicMainContent(playerViewModel: PlayerViewModel) {
    val context = LocalContext.current
    val requiredPermission = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        Manifest.permission.READ_MEDIA_AUDIO
    } else {
        Manifest.permission.READ_EXTERNAL_STORAGE
    }

    var hasStoragePermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, requiredPermission) == PackageManager.PERMISSION_GRANTED
        )
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasStoragePermission = granted
        if (granted) {
            playerViewModel.rescanLocalMusic()
        }
    }

    val deleteIntentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->
        playerViewModel.onDeviceDeletePermissionResult(result.resultCode == Activity.RESULT_OK)
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { _ -> }

    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }

    val bottomDensity = LocalDensity.current
    var bottomControlsHeight by remember { mutableStateOf(0.dp) }
    var settingsCategoryOpen by remember { mutableStateOf(false) }
    com.lormusic.app.ui.components.PlayerBetaPreferences()
    var showLorraine by rememberSaveable { mutableStateOf(false) }
    val lorraineWindow = com.lormusic.app.ui.components.rememberLiquidWindowState(showLorraine)
    var lorraineButton by remember { mutableStateOf<androidx.compose.ui.geometry.Rect?>(null) }
    val updateWindow = com.lormusic.app.ui.components.rememberLiquidWindowState(playerViewModel.showUpdateDialog.value)
    var showTour by rememberSaveable { mutableStateOf(!showcaseSeen(context)) }
    var systemDocument by rememberSaveable { mutableStateOf<com.lormusic.app.ui.components.SystemDocument?>(null) }
    var restoreSystemCategory by rememberSaveable { mutableStateOf(false) }
    var glassRequest by remember { mutableStateOf(false) }
    var selectedTab by remember { mutableStateOf(LorTab.LIBRARY) }
    var showNowPlaying by remember { mutableStateOf(false) }
    val playerWindow = com.lormusic.app.ui.components.rememberPlayerWindowState(showNowPlaying)
    var songForActionsSheet by remember { mutableStateOf<Song?>(null) }
    var pendingTrackVisibility by remember { mutableStateOf<Pair<Song, Boolean>?>(null) }
    var songForTagEditor by remember { mutableStateOf<Song?>(null) }
    var showTagFixSheet by remember { mutableStateOf(false) }
    var showEqualizerSheet by remember { mutableStateOf(false) }
    var showSpeedDialog by remember { mutableStateOf(false) }
    var isBottomLocalSearchActive by remember { mutableStateOf(false) }


    val allSongs by playerViewModel.allSongs
    val localSongsCount by playerViewModel.localSongsCount
    val isScanningLocal by playerViewModel.isScanningLocal
    val favoriteIds by playerViewModel.favoriteIds
    val hiddenSongIds by playerViewModel.hiddenSongIds
    val selectedFilter by playerViewModel.selectedFilter
    val selectedSort by playerViewModel.selectedSort
    val selectedAppIcon by playerViewModel.selectedAppIcon
    val currentSong by playerViewModel.currentSong
    val isPlaying by playerViewModel.isPlaying
    val positionMs by playerViewModel.positionMs
    val durationMs by playerViewModel.durationMs
    val queue by playerViewModel.queue
    val shuffleOn by playerViewModel.shuffleOn
    val repeatMode by playerViewModel.repeatMode
    val playbackSpeed by playerViewModel.playbackSpeed
    val sleepTimerRemainingSec by playerViewModel.sleepTimerRemainingSec
    val themeMode by playerViewModel.themeMode
    val useDynamicColor by playerViewModel.useDynamicColor
    val useSquigglySlider by playerViewModel.useSquigglySlider
    val enableBlur by playerViewModel.enableBlur
    val pureMaterialYou by playerViewModel.pureMaterialYou
    val enablePlayerSwipe by playerViewModel.enablePlayerSwipe
    val hideDemoTracks by playerViewModel.hideDemoTracks
    val currentLyrics by playerViewModel.currentLyrics
    val isLoadingLyrics by playerViewModel.isLoadingLyrics
    val showUpdateDialog by playerViewModel.showUpdateDialog
    val availableUpdateInfo by playerViewModel.availableUpdateInfo
    val updateState by playerViewModel.updateState
    val statusMessage by playerViewModel.statusMessage

    val isYtMusicMode by playerViewModel.isYtMusicMode
    val isSoundCloudMode by playerViewModel.isSoundCloudMode
    val betaAutoHideNavBar by playerViewModel.betaAutoHideNavBar
    var isNavBarHidden by remember { mutableStateOf(false) }

    val hideDistance = with(bottomDensity) { 50.dp.toPx() }
    val showDistance = with(bottomDensity) { 50.dp.toPx() }
    val navBarNestedScrollConnection = remember(betaAutoHideNavBar, hideDistance, showDistance, selectedTab, isYtMusicMode, isSoundCloudMode, settingsCategoryOpen, playerViewModel.selectedArtistProfile.value) {
        object : NestedScrollConnection {
            private var distance = 0f
            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                if (betaAutoHideNavBar && source == NestedScrollSource.UserInput) {
                    val delta = if (available.y > 0) consumed.y + available.y else consumed.y
                    if ((delta > 0 && distance < 0) || (delta < 0 && distance > 0)) distance = 0f
                    distance += delta
                    if (distance < -hideDistance) { isNavBarHidden = true; distance = 0f }
                    else if (distance > showDistance) { isNavBarHidden = false; distance = 0f }
                }
                return Offset.Zero
            }
        }
    }
    LaunchedEffect(betaAutoHideNavBar, selectedTab, isYtMusicMode, isSoundCloudMode, settingsCategoryOpen, playerViewModel.selectedArtistProfile.value) {
        isNavBarHidden = false
    }
    val activeYtTab by playerViewModel.activeYtTab
    val activeScTab by playerViewModel.activeScTab
    val ytRecommendations by playerViewModel.ytRecommendations
    val ytRadioMixes by playerViewModel.ytRadioMixes
    val ytMyWaveSongs by playerViewModel.ytMyWaveSongs
    val ytSearchResults by playerViewModel.ytSearchResults
    val isLoadingYtFeed by playerViewModel.isLoadingYtFeed
    val isSearchingYt by playerViewModel.isSearchingYt
    val downloadingSongIds by playerViewModel.downloadingSongIds
    val savedYtSongs by playerViewModel.savedYtSongs
    val googleAccount by playerViewModel.googleAccount

    // Derived: they go through the whole library, so they are built again only when it changes.
    val playlists by remember(playerViewModel) { derivedStateOf { playerViewModel.getAllPlaylistsWithFavorites() } }
    val playlistsWithHidden by remember(playerViewModel) { derivedStateOf { playlists + listOfNotNull(playerViewModel.hiddenTracksPlaylist()) } }
    val visibleSongs by remember(playerViewModel) {
        derivedStateOf { playerViewModel.allSongs.value.filter { it.id !in playerViewModel.hiddenSongIds.value } }
    }

    var lastBackPressTime by remember { androidx.compose.runtime.mutableLongStateOf(0L) }

    var backProgress by remember { mutableFloatStateOf(0f) }
    var playlistBackdropKey by remember { mutableStateOf<String?>(null) }
    val selectedArtist = playerViewModel.selectedArtistProfile.value

    BackHandler(previewOverride = { backProgress = it }, enabled = (selectedArtist != null || isYtMusicMode || isSoundCloudMode) && !showNowPlaying) {
        if (selectedArtist != null) {
            playerViewModel.closeArtistProfile()
        } else if (isSoundCloudMode) {
            if (activeScTab != ScTab.HOME) {
                playerViewModel.selectScTab(ScTab.HOME)
            } else {
                playerViewModel.exitSoundCloudMode()
            }
        } else if (isYtMusicMode) {
            if (activeYtTab != YtMusicTab.HOME) {
                playerViewModel.selectYtTab(YtMusicTab.HOME)
            } else {
                playerViewModel.exitYtMusicMode()
            }
        }
    }

    val hazeState = remember { HazeState() }
    val windowBackground = MaterialTheme.colorScheme.background
    val paintBackdrop: ContentDrawScope.() -> Unit = remember(windowBackground) {
        {
            drawRect(windowBackground)
            drawContent()
        }
    }
    // A fresh page source prevents the previous section's retained layer
    // from being reused while switching to Settings.
    val appBackdrop = key(selectedTab, isYtMusicMode, isSoundCloudMode, selectedArtist, playlistBackdropKey, activeScTab, activeYtTab) {
        rememberLayerBackdrop(onDraw = paintBackdrop)
    }
    val useLiquidGlass = playerViewModel.useLiquidGlass.value
    val effectiveEnableBlur = enableBlur && !pureMaterialYou
    val effectiveUseLiquidGlass = useLiquidGlass && !pureMaterialYou
    val isGlassActive = effectiveUseLiquidGlass && isLiquidGlassSupported()
    val appLanguage by playerViewModel.appLanguage
    val currentStrings = remember(appLanguage) { resolveStrings(appLanguage) }

    val activity = context as? android.app.Activity

    BackHandler(enabled = selectedArtist == null && !isYtMusicMode && !isSoundCloudMode && !showNowPlaying) {
        val now = System.currentTimeMillis()
        if (now - lastBackPressTime < 2000L) {
            activity?.finish()
        } else {
            lastBackPressTime = now
            android.widget.Toast.makeText(context, currentStrings.pressBackAgainToExit, android.widget.Toast.LENGTH_SHORT).show()
        }
    }

    val snackbarHostState = remember { SnackbarHostState() }
    val banners = remember { com.lormusic.app.ui.components.GlassBannerState() }
    val noticeSwitches = remember { NoticeSwitches.of(context) }
    fun onScreen() = (context as? androidx.activity.ComponentActivity)?.lifecycle?.currentState?.isAtLeast(androidx.lifecycle.Lifecycle.State.STARTED) == true
    LaunchedEffect(playerViewModel) {
        for (id in playerViewModel.achievements.notifications) {
            if (!noticeSwitches.achievements) continue
            val (title, name) = playerViewModel.achievements.notification(id, appLanguage.contentLanguageCode).split(" · ", limit = 2)
            if (onScreen()) {
                banners.show(com.lormusic.app.ui.components.GlassBanner(Icons.Filled.EmojiEvents, listOf(Color(0xFFFFC53D), Color(0xFFFF8A00)), title, name))
                // Several at once would push each other away before anyone reads them.
                kotlinx.coroutines.delay(2600)
            } else AppNotices.achievement(context, id, title, name)
        }
    }
    LaunchedEffect(playerViewModel) {
        AppNotices.schedule(context, noticeSwitches.updates)
        for (update in playerViewModel.updateNotices) {
            val language = appLanguage.contentLanguageCode
            if (onScreen()) banners.show(com.lormusic.app.ui.components.GlassBanner(Icons.Filled.SystemUpdate, listOf(Color(0xFF4FA8FF), Color(0xFF0A6CFF)),
                AppNotices.updateTitle(language), AppNotices.updateText(language, update.versionName)) {
                    com.lormusic.app.ui.components.SoftwareUpdateOrigin.row = null
                    playerViewModel.showUpdateDialog.value = true
                })
            else if (noticeSwitches.firstTime(update.versionName)) AppNotices.update(context, update.versionName)
        }
    }
    LaunchedEffect(AppNotices.updateRequested) {
        if (AppNotices.updateRequested) {
            AppNotices.updateRequested = false
            com.lormusic.app.ui.components.SoftwareUpdateOrigin.row = null
            playerViewModel.checkForUpdates(silent = false)
        }
    }
    LaunchedEffect(statusMessage) {
        statusMessage?.let { msg ->
            snackbarHostState.showSnackbar(msg, duration = SnackbarDuration.Short)
            playerViewModel.clearStatusMessage()
        }
    }

    systemDocument?.let { document ->
        val closeDocument = { systemDocument = null }
        var docBackProgress by remember { mutableFloatStateOf(0f) }
        BackHandler(previewOverride = { docBackProgress = it }, onBack = closeDocument)
        CompositionLocalProvider(
            LocalStrings provides currentStrings,
            LocalMaterialArrows provides playerViewModel.materialArrows.value,
            LocalPureMaterialYou provides pureMaterialYou,
            LocalGlassTint provides playerViewModel.glassTint.value,
            LocalLiquidGlassTransparency provides playerViewModel.glassTransparency.value
        ) {
            com.lormusic.app.ui.components.ModernGlassProviders {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .backPreviewTransform { docBackProgress }
                ) {
                    com.lormusic.app.ui.components.SystemDocumentScreen(
                        document, selectedAppIcon, appLanguage.contentLanguageCode, closeDocument
                    )
                }
            }
        }
        return
    }

    val snowing = playerViewModel.dockSnow.value && isGlassActive
    val newYearMode by remember(context) { com.lormusic.app.ui.components.newYearModePreference(context) }
    val snowMode by remember(context) { com.lormusic.app.ui.components.snowModePreference(context) }
    val snowfall = remember(snowing) { if (snowing) SnowfallState() else null }
    com.lormusic.app.ui.components.ModernGlassProviders(sourceKey=appBackdrop) {
    CompositionLocalProvider(
        com.lormusic.app.ui.components.LocalNewYearMode provides newYearMode,
        com.lormusic.app.ui.components.LocalSnowMode provides (snowMode && !snowing),
        com.lormusic.app.ui.components.LocalBackPreview provides { backProgress = it },
        LocalAppBackdrop provides appBackdrop,
        LocalLiquidGlassEnabled provides isGlassActive,
        LocalBottomControlsHeight provides bottomControlsHeight,
        LocalLiquidGlassTransparency provides playerViewModel.glassTransparency.value,
        LocalGlassTint provides playerViewModel.glassTint.value,
        LocalDockSnow provides playerViewModel.dockSnow.value,
        LocalSnowfall provides snowfall,
        LocalPlayerWindow provides playerWindow,
        LocalPureMaterialYou provides pureMaterialYou,
        LocalMaterialArrows provides playerViewModel.materialArrows.value,
        LocalStrings provides currentStrings
    ) {
    Box(Modifier.fillMaxSize().backPreviewTransform { backProgress }) {
        Surface(
            modifier = Modifier
                .fillMaxSize()
                .then(if (showLorraine) Modifier.clearAndSetSemantics { } else Modifier)
                .nestedScroll(navBarNestedScrollConnection)
                .then(if (updateWindow.settled) Modifier.clearAndSetSemantics { } else Modifier),
            color = MaterialTheme.colorScheme.background
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(MaterialTheme.colorScheme.background)
                ) {
                    val topLevelMode = when {
                        selectedArtist != null -> 3
                        isYtMusicMode -> 1
                        isSoundCloudMode -> 2
                        else -> 0
                    }
                    AnimatedContent(
                        targetState = topLevelMode,
                        transitionSpec = {
                            (fadeIn(tween(260)) + scaleIn(initialScale = 0.97f, animationSpec = tween(260)))
                                .togetherWith(fadeOut(tween(200)) + scaleOut(targetScale = 0.97f, animationSpec = tween(200)))
                        },
                        modifier = Modifier.fillMaxSize(),
                        label = "modeSwitchTransition"
                    ) { mode ->
                        when (mode) {
                            1 -> {
                                YouTubeMusicScreen(
                                    expressiveHeader = playerViewModel.expressiveHeader.value,
                                    activeTab = activeYtTab,
                                    recentlyPlayed = playerViewModel.getRecentlyPlayedSongs(),
                                    recommendations = ytRecommendations,
                                    radioMixes = ytRadioMixes,
                                    myWaveSongs = ytMyWaveSongs,
                                    searchResults = ytSearchResults,
                                    isLoadingFeed = isLoadingYtFeed,
                                    isSearching = isSearchingYt,
                                    downloadingSongIds = downloadingSongIds,
                                    currentSong = currentSong,
                                    isPlaying = isPlaying,
                                    shuffleOn = shuffleOn,
                                    favoriteIds = favoriteIds,
                                    playlists = playlists,
                                    savedYtSongs = savedYtSongs,
                                    googleAccount = googleAccount,
                                    hazeState = hazeState,
                                    enableBlur = effectiveEnableBlur,
                                    useLiquidGlass = effectiveUseLiquidGlass,
                                    betaSeparateHeaderBubbles = playerViewModel.betaSeparateHeaderBubbles.value,
                                    useMyWaveCoverGradient = playerViewModel.useMyWaveCoverGradient.value,
                                    recentsViewMode = playerViewModel.recentsViewMode.value,
                                    onToggleRecentsViewMode = playerViewModel::setRecentsViewMode,
                                    onSelectTab = playerViewModel::selectYtTab,
                                    onPlayQueue = { list, idx, shuffle, ctx ->
                                        playerViewModel.setQueueAndPlay(list, idx, shuffle, ctx)
                                    },
                                    onTogglePlay = playerViewModel::togglePlayPause,
                                    onToggleFavorite = playerViewModel::toggleFavorite,
                                    onDownloadSongWithTags = playerViewModel::downloadYtSongWithTags,
                                    onSearchQuery = playerViewModel::searchYtMusic,
                                    onRefreshFeed = playerViewModel::refreshYtHomeFeed,
                                    onRefreshMyWave = playerViewModel::refreshYtMyWave,
                                    onSignInNativeAccount = { name, email -> playerViewModel.setGoogleAccount(name, email) },
                                    onSignInWithCookie = playerViewModel::signInWithCookie,
                                    onSignOutGoogle = playerViewModel::signOutGoogle,
                                    onSyncGoogleLibrary = playerViewModel::syncGoogleLibrary,
                                    onCreatePlaylist = playerViewModel::createPlaylist,
                                    onDeletePlaylist = playerViewModel::deletePlaylist,
                                    onSongMoreClick = { songForActionsSheet = it },
                                    onSwitchToLocal = {
                                        playerViewModel.exitYtMusicMode()
                                        selectedTab = LorTab.LIBRARY
                                    }
                                )
                            }
                            2 -> {
                                SoundCloudScreen(
                                    expressiveHeader = playerViewModel.expressiveHeader.value,
                                    activeTab = activeScTab,
                                    onSelectTab = { playerViewModel.selectScTab(it) },
                                    charts = playerViewModel.soundCloudCharts.value,
                                    likes = playerViewModel.soundCloudLikes.value,
                                    searchResults = playerViewModel.soundCloudSearchResults.value,
                                    savedSongs = playerViewModel.savedScSongs.value,
                                    currentSong = currentSong,
                                    isPlaying = isPlaying,
                                    shuffleOn = shuffleOn,
                                    isFavorite = playerViewModel::isFavorite,
                                    onToggleFavorite = playerViewModel::toggleFavorite,
                                    onPlayQueue = { list, idx, shuffle, ctx ->
                                        playerViewModel.setQueueAndPlay(list, idx, shuffle, ctx)
                                    },
                                    onSearch = playerViewModel::searchSoundCloud,
                                    onRefreshCharts = playerViewModel::loadSoundCloudCharts,
                                    profile = playerViewModel.soundCloudProfile.value,
                                    onSignInSuccess = playerViewModel::onSoundCloudAuthSuccess,
                                    onSignOut = playerViewModel::signOutSoundCloud,
                                    playlists = playlists,
                                    onAddToPlaylist = playerViewModel::addSongToPlaylist,
                                    onCreateNewPlaylistWithSong = { name, song, isUnified ->
                                        playerViewModel.createPlaylist(name, listOf(song), isUnified = isUnified)
                                    },
                                    onSwitchToLocal = {
                                        playerViewModel.isSoundCloudMode.value = false
                                        selectedTab = LorTab.LIBRARY
                                    },
                                    isLoadingCharts = playerViewModel.isLoadingSoundCloud.value,
                                    isSearching = playerViewModel.isSearchingSoundCloud.value,
                                    hazeState = hazeState,
                                    enableBlur = effectiveEnableBlur,
                                    useLiquidGlass = effectiveUseLiquidGlass,
                                    betaSeparateHeaderBubbles = playerViewModel.betaSeparateHeaderBubbles.value
                                )
                            }
                            3 -> {
                                val currentArtist = selectedArtist
                                if (currentArtist != null) {
                                    val artistData = playerViewModel.currentArtistProfileData.value
                                    // This block runs ten times a second for the progress of the mini player.
                                    val artistSongs by remember(currentArtist) { derivedStateOf { playerViewModel.getArtistSongs(currentArtist) } }
                                    val topTracks by remember(currentArtist) { derivedStateOf { playerViewModel.getArtistTopTracks(currentArtist) } }
                                    val albums by remember(currentArtist) { derivedStateOf { playerViewModel.getArtistAlbums(currentArtist) } }
                                    val singles by remember(currentArtist) { derivedStateOf { playerViewModel.getArtistSingles(currentArtist) } }

                                    val effectiveDur = (if (durationMs > 0) durationMs else currentSong?.durationMs ?: 1L).coerceAtLeast(1L)
                                    val playerProgress = (positionMs.toFloat() / effectiveDur.toFloat()).coerceIn(0f, 1f)

                                    ArtistProfileDialog(
                                        miniPlayerHazeState = hazeState,
                                        artistName = currentArtist,
                                        allArtistSongs = artistSongs,
                                        topTracks = topTracks,
                                        albums = albums,
                                        singlesAndEPs = singles,
                                        currentSong = currentSong,
                                        isPlaying = isPlaying,
                                        shuffleOn = shuffleOn,
                                        isFavorite = playerViewModel::isFavorite,
                                        progress = playerProgress,
                                        initialAvatarUrl = artistData?.avatarUrl,
                                        enableBlur = effectiveEnableBlur,
                                        useLiquidGlass = effectiveUseLiquidGlass,
                                        onDismiss = playerViewModel::closeArtistProfile,
                                        onPlaySongAt = { list, idx -> playerViewModel.setQueueAndPlay(list, idx, false) },
                                        onPlayAll = { list, shuffle -> playerViewModel.setQueueAndPlay(list, 0, shuffle) },
                                        onToggleFavorite = playerViewModel::toggleFavorite,
                                        onSongMoreClick = { songForActionsSheet = it },
                                        onTogglePlay = playerViewModel::togglePlayPause,
                                        onPrevious = playerViewModel::skipPrevious,
                                        onNext = playerViewModel::skipNext,
                                        onOpenPlayer = {
                                            showNowPlaying = true
                                        }
                                    )
                                }
                            }
                            else -> {
                                AnimatedContent(
                                    targetState = selectedTab,
                                    transitionSpec = {
                                        val navOrder = playerViewModel.navTabOrder.value
                                        val forward = navOrder.indexOf(targetState) >= navOrder.indexOf(initialState)
                                        val enterSlide = slideInHorizontally(
                                            animationSpec = tween(260, easing = FastOutSlowInEasing),
                                            initialOffsetX = { if (forward) it / 8 else -it / 8 }
                                        ) + fadeIn(tween(220))
                                        val exitSlide = slideOutHorizontally(
                                            animationSpec = tween(220, easing = FastOutSlowInEasing),
                                            targetOffsetX = { if (forward) -it / 8 else it / 8 }
                                        ) + fadeOut(tween(180))
                                        enterSlide.togetherWith(exitSlide)
                                    },
                                    modifier = Modifier.fillMaxSize(),
                                    label = "tabTransition"
                                ) { tab ->
                                    when (tab) {
                                        LorTab.LIBRARY -> LibraryScreen(
                                            expressiveHeader = playerViewModel.expressiveHeader.value,
                                            songs = allSongs,
                                            currentSong = currentSong,
                                            isPlaying = isPlaying,
                                            shuffleOn = shuffleOn,
                                            favoriteIds = favoriteIds,
                                            hiddenSongIds = hiddenSongIds,
                                            betaTesterJokes = playerViewModel.betaTesterJokes.value,
                                            hideDemoTracks = hideDemoTracks,
                                            enableBlur = effectiveEnableBlur,
                                            useLiquidGlass = effectiveUseLiquidGlass,
                                            betaExpandingSearch = playerViewModel.betaExpandingSearch.value,
                                            onCloseExternalSearch = { isBottomLocalSearchActive = false },
                                            showTopSearchBar = false,
                                            externalSearchActive = isBottomLocalSearchActive,
                                            selectedFilter = selectedFilter,
                                            selectedSort = selectedSort,
                                            hasStoragePermission = hasStoragePermission,
                                            isScanningLocal = isScanningLocal,
                                            hazeState = hazeState,
                                            onSelectFilter = playerViewModel::setLibraryFilter,
                                            onSelectSort = playerViewModel::setSortOption,
                                            onRequestPermissionAndScan = {
                                                if (hasStoragePermission) {
                                                    playerViewModel.rescanLocalMusic()
                                                } else {
                                                    permissionLauncher.launch(requiredPermission)
                                                }
                                            },
                                            onPlayQueue = { list, idx, shuffle, ctx ->
                                                playerViewModel.setQueueAndPlay(list, idx, shuffle, ctx)
                                            },
                                            onToggleFavorite = playerViewModel::toggleFavorite,
                                            onSongMoreClick = { songForActionsSheet = it },
                                            onOpenLorraine = { button -> lorraineButton = button; showLorraine = true },
                                            onOpenTagFix = { showTagFixSheet = true },
                                            onOpenYtMusic = { playerViewModel.enterYtMusicMode() },
                                            onOpenSoundCloud = { playerViewModel.enterSoundCloudMode() }
                                        )

                                        LorTab.PLAYLISTS -> PlaylistsScreen(
                                            onBackdropPage = { playlistBackdropKey = it },
                                            expressiveHeader = playerViewModel.expressiveHeader.value,
                                            playlists = playlistsWithHidden,
                                            onRestoreHiddenSong = { pendingTrackVisibility = it to false },
                                            allSongs = visibleSongs,
                                            currentSong = currentSong,
                                            isPlaying = isPlaying,
                                            shuffleOn = shuffleOn,
                                            favoriteIds = favoriteIds,
                                            topPlayedSong = playerViewModel.topPlayedSong.value,
                                            totalListeningTimeMs = playerViewModel.totalListeningTimeMs.value,
                                            topAlbum = playerViewModel.topAlbum.value,
                                            onPlayQueue = { list, idx, shuffle, ctx ->
                                                playerViewModel.setQueueAndPlay(list, idx, shuffle, ctx)
                                            },
                                            onCreatePlaylist = playerViewModel::createPlaylist,
                                            onCreateUnifiedPlaylist = { name, songs ->
                                                playerViewModel.createPlaylist(name, songs, isUnified = true)
                                            },
                                            onDeletePlaylist = playerViewModel::deletePlaylist,
                                            onAddSongToPlaylist = playerViewModel::addSongToPlaylist,
                                            onAddSongsToPlaylist = playerViewModel::addSongsToPlaylist,
                                            onRemoveSongFromPlaylist = playerViewModel::removeSongFromPlaylist,
                                            onToggleFavorite = playerViewModel::toggleFavorite,
                                            hazeState = hazeState,
                                            enableBlur = effectiveEnableBlur,
                                            useLiquidGlass = effectiveUseLiquidGlass,
                                            onBackToLibrary = { selectedTab = LorTab.LIBRARY }
                                        )

                                        LorTab.RADIO -> {
                                            val queue = playerViewModel.queue.value
                                            com.lormusic.app.ui.screens.RadioScreen(
                                                currentSong = currentSong,
                                                nextSong = queue.getOrNull(queue.indexOfFirst { it.id == currentSong?.id } + 1).takeIf { it?.id != currentSong?.id },
                                                isPlaying = isPlaying,
                                                isStarting = playerViewModel.isRadioStarting.value,
                                                onPrepare = playerViewModel::prepareRadio,
                                                onStart = playerViewModel::startRadio,
                                                onStop = playerViewModel::stopRadio,
                                                onTogglePlay = playerViewModel::togglePlayPause,
                                                onBack = { selectedTab = LorTab.LIBRARY },
                                                expressiveHeader = playerViewModel.expressiveHeader.value,
                                                hazeState = hazeState,
                                                enableBlur = effectiveEnableBlur,
                                                useLiquidGlass = effectiveUseLiquidGlass,
                                            )
                                        }

                                        LorTab.SETTINGS -> {
                                            val visibleTotalSongs = remember(allSongs, hideDemoTracks, hiddenSongIds) {
                                                allSongs.count {
                                                    (!hideDemoTracks || it.isLocal) && !hiddenSongIds.contains(it.id)
                                                }
                                            }
                                            ProfileScreen(
                                                restoreSystemCategory = restoreSystemCategory,
                                                onSystemCategoryRestored = { restoreSystemCategory = false },
                                                onOpenTour = { showTour = true },
                                                onOpenSystemDocument = { document ->
                                                    restoreSystemCategory = true
                                                    systemDocument = document
                                                },
                                                openLiquidGlass = glassRequest,
                                                onLiquidGlassOpened = { glassRequest = false },
                                                expressiveHeader = playerViewModel.expressiveHeader.value,
                                                materialArrows = playerViewModel.materialArrows.value,
                                                onToggleExpressiveHeader = playerViewModel::setExpressiveHeader,
                                                onToggleMaterialArrows = playerViewModel::setMaterialArrows,
                                                expressiveNavigation = playerViewModel.expressiveNavigation.value,
                                                onToggleExpressiveNavigation = playerViewModel::setExpressiveNavigation,
                                                navTabOrder = playerViewModel.navTabOrder.value,
                                                ytNavTabOrder = playerViewModel.ytNavTabOrder.value,
                                                scNavTabOrder = playerViewModel.scNavTabOrder.value,
                                                onUpdateYtNavTabOrder = playerViewModel::setYtNavTabOrder,
                                                onUpdateScNavTabOrder = playerViewModel::setScNavTabOrder,
                                                onUpdateNavTabOrder = playerViewModel::setNavTabOrder,
                                                totalSongsCount = visibleTotalSongs,
                                                localSongsCount = localSongsCount,
                                                favoritesCount = favoriteIds.size,
                                                playlistsCount = playlists.size,
                                                themeMode = themeMode,
                                                accentColor = playerViewModel.accentColor.value,
                                                useDynamicColor = useDynamicColor,
                                                useSquigglySlider = useSquigglySlider,
                                                enableBlur = enableBlur,
                                                pureMaterialYou = pureMaterialYou,
                                                showNavBarLabels = playerViewModel.showNavBarLabels.value,
                                                useLiquidGlass = playerViewModel.useLiquidGlass.value,
                                                glassTransparency = playerViewModel.glassTransparency.value,
                                                onGlassTransparencyChange = playerViewModel::setGlassTransparency,
                                                glassTint = playerViewModel.glassTint.value,
                                                onGlassTintChange = playerViewModel::setGlassTint,
                                                dockSnow = playerViewModel.dockSnow.value,
                                                onDockSnowChange = playerViewModel::setDockSnow,
                                                hazeState = hazeState,
                                                useDynamicPlayerColors = playerViewModel.useDynamicPlayerColors.value,
                                                enableBetaUpdates = playerViewModel.enableBetaUpdates.value,
                                                betaExpandingSearch = playerViewModel.betaExpandingSearch.value,
                                                betaSeparateHeaderBubbles = playerViewModel.betaSeparateHeaderBubbles.value,
                                                betaDynamicPlaybackContext = playerViewModel.betaDynamicPlaybackContext.value,
                                                betaAutoHideNavBar = betaAutoHideNavBar,
                                                betaTesterJokes = playerViewModel.betaTesterJokes.value,
                                                betaTesterJokesUnlocked = playerViewModel.betaTesterJokesUnlocked.value,
                                                onUnlockBetaTesterJokes = playerViewModel::unlockBetaTesterJokes,
                                                onToggleBetaTesterJokes = playerViewModel::setBetaTesterJokes,
                                                betaHideDividers = playerViewModel.betaHideDividers.value,
                                                useAlbumArtGradient = playerViewModel.useAlbumArtGradient.value,
                                                useMyWaveCoverGradient = playerViewModel.useMyWaveCoverGradient.value,
                                                autoTagFixEnabled = playerViewModel.autoTagFixEnabled.value,
                                                appLanguage = appLanguage,
                                                enablePlayerSwipe = enablePlayerSwipe,
                                                hideDemoTracks = hideDemoTracks,
                                                selectedAppIcon = selectedAppIcon,
                                                playbackSpeed = playbackSpeed,
                                                sleepTimerRemainingSec = sleepTimerRemainingSec,
                                                onChangeThemeMode = playerViewModel::setThemeMode,
                                                onChangeAccentColor = playerViewModel::setAccentColor,
                                                onToggleDynamicColor = playerViewModel::setUseDynamicColor,
                                                onToggleSquigglySlider = playerViewModel::setUseSquigglySlider,
                                                onToggleBlur = playerViewModel::setEnableBlur,
                                                onTogglePureMaterialYou = playerViewModel::setPureMaterialYou,
                                                onToggleShowNavBarLabels = playerViewModel::setShowNavBarLabels,
                                                onToggleLiquidGlass = playerViewModel::setUseLiquidGlass,
                                                onToggleDynamicPlayerColors = playerViewModel::setUseDynamicPlayerColors,
                                                onToggleBetaUpdates = playerViewModel::setEnableBetaUpdates,
                                                onToggleBetaExpandingSearch = playerViewModel::setBetaExpandingSearch,
                                                onToggleBetaSeparateHeaderBubbles = playerViewModel::setBetaSeparateHeaderBubbles,
                                                onToggleBetaDynamicPlaybackContext = playerViewModel::setBetaDynamicPlaybackContext,
                                                onToggleBetaAutoHideNavBar = playerViewModel::setBetaAutoHideNavBar,
                                                onToggleBetaHideDividers = playerViewModel::setBetaHideDividers,
                                                onToggleAlbumArtGradient = playerViewModel::setUseAlbumArtGradient,
                                                onToggleMyWaveCoverGradient = playerViewModel::setUseMyWaveCoverGradient,
                                                onToggleAutoTagFix = playerViewModel::setAutoTagFixEnabled,
                                                onSelectLanguage = playerViewModel::setAppLanguage,
                                                onTogglePlayerSwipe = playerViewModel::setEnablePlayerSwipe,
                                                onToggleHideDemoTracks = playerViewModel::setHideDemoTracks,
                                                onSelectAppIcon = playerViewModel::setAppIconOption,
                                                onChangePlaybackSpeed = playerViewModel::setPlaybackSpeed,
                                                onSetSleepTimer = playerViewModel::setSleepTimer,
                                                onRescanLocalMusic = {
                                                    if (hasStoragePermission) {
                                                        playerViewModel.rescanLocalMusic()
                                                    } else {
                                                        permissionLauncher.launch(requiredPermission)
                                                    }
                                                },
                                                onOpenTagFix = { showTagFixSheet = true },
                                                onExportBackup = playerViewModel::exportBackup,
                                                onImportBackup = playerViewModel::importBackup,
                                                onCheckForUpdates = { playerViewModel.checkForUpdates(silent = false) },
                                                onCategoryOpenChange = { settingsCategoryOpen = it },
                                                onBackToLibrary = { selectedTab = LorTab.LIBRARY }
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                Box(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .padding(bottom = bottomControlsHeight + 8.dp)
                ) {
                    SnackbarHost(
                        hostState = snackbarHostState,
                        modifier = Modifier.padding(horizontal = 20.dp),
                        snackbar = { data ->
                            Surface(
                                shape = RoundedCornerShape(24.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerHighest,
                                tonalElevation = 6.dp,
                                shadowElevation = 8.dp,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 18.dp, vertical = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    Icon(
                                        imageVector = if (data.visuals.message.startsWith("Достижение открыто · ")) Icons.Filled.EmojiEvents else Icons.Filled.Info,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(22.dp)
                                    )
                                    Text(
                                        text = data.visuals.message,
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.Medium,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        modifier = Modifier.weight(1f)
                                    )
                                    data.visuals.actionLabel?.let { actionLabel ->
                                        TextButton(
                                            onClick = { data.performAction() },
                                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                                        ) {
                                            Text(
                                                text = actionLabel,
                                                style = MaterialTheme.typography.labelLarge,
                                                fontWeight = FontWeight.Bold,
                                                color = MaterialTheme.colorScheme.primary
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    )
                }

                Box(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .clipToBounds()
                ) {
                    if (effectiveEnableBlur) {
                        val background = MaterialTheme.colorScheme.background
                        Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                            .height(WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + 12.dp)
                            .bottomBackdropBlur(hazeState, background))
                    }

                    val inSettingsCategory = selectedTab == LorTab.SETTINGS && settingsCategoryOpen && !isYtMusicMode && !isSoundCloudMode
                    val dockAvailable = selectedArtist == null && !inSettingsCategory
                    val compactDock = dockAvailable && betaAutoHideNavBar && isNavBarHidden
                    val navBarBottomExtraPadding by animateDpAsState(
                        targetValue = if (!dockAvailable) 16.dp else 0.dp,
                        animationSpec = tween(360, easing = FastOutSlowInEasing),
                        label = "navBarBottomExtraPadding"
                    )

                    val screen = com.lormusic.app.ui.components.screenShape()
                    Column(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .widthIn(max = if (screen.sideBySide) 1100.dp else 640.dp)
                            .fillMaxWidth()
                            .onSizeChanged { size -> bottomControlsHeight = with(bottomDensity) { size.height.toDp() } }
                            .imePadding() // The dock and the player ride on top of the keyboard.
                            .navigationBarsPadding()
                            .padding(bottom = if (selectedArtist != null) 6.dp else navBarBottomExtraPadding)
                    ) {
                        AnimatedVisibility(
                            visible = downloadingSongIds.isNotEmpty(),
                            enter = expandVertically() + fadeIn(),
                            exit = shrinkVertically() + fadeOut()
                        ) {
                            val activeSongId = downloadingSongIds.firstOrNull()
                            val activeSong = activeSongId?.let { id ->
                                playerViewModel.downloadingSongs.value[id]
                                    ?: allSongs.firstOrNull { it.id == id }
                                    ?: savedYtSongs.firstOrNull { it.id == id }
                                    ?: ytSearchResults.firstOrNull { it.id == id }
                                    ?: ytRecommendations.firstOrNull { it.id == id }
                                    ?: currentSong?.takeIf { it.id == id }
                            }
                            val progressFrac = activeSongId?.let { playerViewModel.downloadProgress.value[it] } ?: 0f
                            Surface(
                                shape = RoundedCornerShape(24.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerHighest,
                                tonalElevation = 6.dp,
                                shadowElevation = 8.dp,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 20.dp, vertical = 6.dp)
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 18.dp, vertical = 12.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.Download,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(22.dp)
                                        )
                                        Text(
                                            text = activeSong?.let { "${currentStrings.downloadingSong}: ${it.title}" }
                                                ?: currentStrings.downloadingSong,
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.Medium,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f)
                                        )
                                        if (progressFrac > 0f) {
                                            Text(
                                                text = "${(progressFrac * 100).toInt()}%",
                                                style = MaterialTheme.typography.labelMedium,
                                                fontWeight = FontWeight.Bold,
                                                color = MaterialTheme.colorScheme.primary
                                            )
                                        }
                                    }
                                    Spacer(Modifier.height(8.dp))
                                    WavyLinearProgressIndicator(
                                        progress = if (progressFrac > 0f) progressFrac else null,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(16.dp),
                                        activeColor = MaterialTheme.colorScheme.primary
                                    )
                                }
                            }
                        }
                        // Collapse motion adapted from BitChord's FloatingTabBar, based on
                        // Elyes Mansour's Apache-2.0 compose-floating-tab-bar.
                        SharedTransitionLayout(Modifier.fillMaxWidth()) {
                            AnimatedContent(
                                targetState = compactDock,
                                transitionSpec = { fadeIn() togetherWith fadeOut() },
                                contentAlignment = Alignment.BottomCenter,
                                label = "floatingTabBar"
                            ) { inline ->
                                val visibility = this
                                @Composable
                                fun Modifier.dockBounds(key: String): Modifier =
                                    sharedBounds(rememberSharedContentState(key), visibility)
                                if (inline) {
                                    Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 7.dp),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                        val circle = androidx.compose.foundation.shape.CircleShape
                                        val homePress = io.github.ntvien.liquidglass.rememberGlassInteraction()
                                        val searchPress = io.github.ntvien.liquidglass.rememberGlassInteraction()
                                        IconButton(onClick = {
                                            isNavBarHidden = false
                                            when {
                                                isYtMusicMode && activeYtTab == YtMusicTab.SEARCH -> playerViewModel.selectYtTab(YtMusicTab.HOME)
                                                isSoundCloudMode && activeScTab == ScTab.SEARCH -> playerViewModel.selectScTab(ScTab.HOME)
                                                !isYtMusicMode && !isSoundCloudMode && isBottomLocalSearchActive -> isBottomLocalSearchActive = false
                                            }
                                        },
                                            modifier = Modifier.size(48.dp).dockBounds("tabs").snowDrift("tabs", homePress).liquidGlassBubble(circle, hazeState, effectiveEnableBlur, effectiveUseLiquidGlass, dock = true, interaction = homePress)) {
                                            val icon = when {
                                                isYtMusicMode -> if (activeYtTab == YtMusicTab.SEARCH) Icons.Filled.Home else activeYtTab.filled
                                                isSoundCloudMode -> if (activeScTab == ScTab.SEARCH) Icons.Filled.Home else activeScTab.filled
                                                isBottomLocalSearchActive -> Icons.Filled.Home
                                                else -> selectedTab.filled
                                            }
                                            Icon(icon, if (icon == Icons.Filled.Home) YtMusicTab.HOME.getDisplayName(currentStrings)
                                                else currentStrings.actions, tint = MaterialTheme.colorScheme.onSurface)
                                        }
                                        Row(Modifier.weight(1f).height(48.dp).dockBounds("accessory").miniPlayerBar().snowDrift("player").liquidGlassBubble(
                                            RoundedCornerShape(24.dp), hazeState, effectiveEnableBlur, effectiveUseLiquidGlass, dock = true
                                        ).padding(start = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                                            currentSong?.let { song ->
                                                SongArtwork(song.coverColorSeed, Modifier.size(34.dp).miniPlayerCover(), song.albumArtUri,
                                                    song.uri, cornerRadius = 7.dp)
                                                TextButton(onClick = { showNowPlaying = true }, modifier = Modifier.weight(1f),
                                                    contentPadding = PaddingValues(horizontal = 8.dp)) {
                                                    Column(Modifier.fillMaxWidth()) {
                                                        Text(song.title, maxLines = 1, overflow = TextOverflow.Ellipsis, color = MaterialTheme.colorScheme.onSurface)
                                                        Text(song.artist, maxLines = 1, overflow = TextOverflow.Ellipsis,
                                                            color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelSmall)
                                                    }
                                                }
                                                IconButton(playerViewModel::togglePlayPause, Modifier.size(40.dp)) {
                                                    Icon(if (isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow, null,
                                                        tint = MaterialTheme.colorScheme.onSurface)
                                                }

                                            }
                                        }
                                        IconButton(onClick = {
                                            isNavBarHidden = false
                                            when {
                                                isYtMusicMode -> playerViewModel.selectYtTab(YtMusicTab.SEARCH)
                                                isSoundCloudMode -> playerViewModel.selectScTab(ScTab.SEARCH)
                                                else -> {
                                                    selectedTab = LorTab.LIBRARY
                                                    isBottomLocalSearchActive = true
                                                }
                                            }
                                        }, modifier = Modifier.size(48.dp).snowDrift("search", searchPress).liquidGlassBubble(circle, hazeState, effectiveEnableBlur, effectiveUseLiquidGlass, dock = true, interaction = searchPress)) {
                                            Icon(Icons.Filled.Search, currentStrings.searchTitle, tint = MaterialTheme.colorScheme.onSurface)
                                        }
                                    }
                                } else {
                                    @Composable
                                    fun Player() {
                                        androidx.compose.animation.AnimatedVisibility(
                                            visible = currentSong != null,
                                            enter = fadeIn(tween(220)) + slideInVertically { it / 2 },
                                            exit = fadeOut(tween(180)) + slideOutVertically { it / 2 }
                                        ) {
                                            currentSong?.let { song ->
                                                val effectiveDur = (if (durationMs > 0) durationMs else song.durationMs).coerceAtLeast(1L)
                                                Box(Modifier.fillMaxWidth().dockBounds("accessory")) { MiniPlayer(
                                                    song = song,
                                                    isPlaying = isPlaying,
                                                    isFavorite = playerViewModel.isFavorite(song.id),
                                                    progress = (positionMs.toFloat() / effectiveDur.toFloat()).coerceIn(0f, 1f),
                                                    hazeState = hazeState,
                                                    enableBlur = effectiveEnableBlur,
                                                    useLiquidGlass = effectiveUseLiquidGlass,
                                                    enableSwipe = enablePlayerSwipe,
                                                    onTogglePlay = playerViewModel::togglePlayPause,
                                                    onPrevious = playerViewModel::skipPrevious,
                                                    onNext = playerViewModel::skipNext,
                                                    onToggleFavorite = { playerViewModel.toggleFavorite(song) },
                                                    onOpen = { showNowPlaying = true }
                                                ) }
                                            }
                                        }

                                    }
                                    @Composable
                                    fun Tabs() {
                                        androidx.compose.animation.AnimatedVisibility(
                                            visible = dockAvailable,
                                            modifier = Modifier.dockBounds("tabs"),
                                            enter = expandVertically(tween(360, easing = FastOutSlowInEasing), expandFrom = Alignment.Top, clip = false) +
                                                slideInVertically(tween(360, easing = FastOutSlowInEasing)) { it / 3 } + fadeIn(tween(260)),
                                            exit = shrinkVertically(tween(360, easing = FastOutSlowInEasing), shrinkTowards = Alignment.Top, clip = false) +
                                                slideOutVertically(tween(360, easing = FastOutSlowInEasing)) { it / 3 } + fadeOut(tween(240))
                                        ) {
                                            if (isYtMusicMode) {
                                                YtMusicBottomNavBar(
                                                    tabOrder = playerViewModel.ytNavTabOrder.value,
                                                    useExpressive = playerViewModel.expressiveNavigation.value,
                                                    selected = activeYtTab,
                                                    onSelect = { tab ->
                                                        playerViewModel.selectYtTab(tab)
                                                    },
                                                    hazeState = hazeState,
                                                    enableBlur = effectiveEnableBlur,
                                                    useLiquidGlass = effectiveUseLiquidGlass,
                                                    showBottomSearchButton = true,
                                                    showLabels = playerViewModel.showNavBarLabels.value
                                                )
                                            } else if (isSoundCloudMode) {
                                                ScMusicBottomNavBar(
                                                    tabOrder = playerViewModel.scNavTabOrder.value,
                                                    useExpressive = playerViewModel.expressiveNavigation.value,
                                                    selected = activeScTab,
                                                    onSelect = { tab: com.lormusic.app.ui.components.ScTab ->
                                                        playerViewModel.selectScTab(tab)
                                                    },
                                                    hazeState = hazeState,
                                                    enableBlur = effectiveEnableBlur,
                                                    useLiquidGlass = effectiveUseLiquidGlass,
                                                    showBottomSearchButton = true,
                                                    showLabels = playerViewModel.showNavBarLabels.value
                                                )
                                            } else {
                                                LorBottomNavBar(
                                                    useExpressive = playerViewModel.expressiveNavigation.value,
                                                    tabOrder = playerViewModel.navTabOrder.value,
                                                    selected = selectedTab,
                                                    onSelect = { tab ->
                                                        selectedTab = tab
                                                    },
                                                    hazeState = hazeState,
                                                    enableBlur = effectiveEnableBlur,
                                                    useLiquidGlass = effectiveUseLiquidGlass,
                                                    showBottomSearchButton = true,
                                                    showLabels = playerViewModel.showNavBarLabels.value,
                                                    isLocalSearchActive = isBottomLocalSearchActive && selectedTab == LorTab.LIBRARY,
                                                    onToggleLocalSearch = {
                                                        if (selectedTab != LorTab.LIBRARY) {
                                                            selectedTab = LorTab.LIBRARY
                                                            isBottomLocalSearchActive = true
                                                        } else {
                                                            isBottomLocalSearchActive = !isBottomLocalSearchActive
                                                        }
                                                    }
                                                )
                                            }
                                        }
                                    }
                                    // On its side the device has width to spare and little height: the player stands beside the tabs.
                                    if (screen.sideBySide && currentSong != null && dockAvailable) Row(verticalAlignment = Alignment.CenterVertically) {
                                        Box(Modifier.weight(1f)) { Player() }
                                        Box(Modifier.weight(1f)) { Tabs() }
                                    } else Column {
                                        Player()
                                        Tabs()
                                    }
                                }
                            }
                        }
                    }
                }

                com.lormusic.app.ui.components.NewYearGarland(Modifier.align(Alignment.TopCenter))
                com.lormusic.app.ui.components.LightSnowfall(Modifier.matchParentSize().parallax(14.dp, spare = 1.08f))
                snowfall?.let { SnowfallOverlay(it, Modifier.matchParentSize(), running = !showNowPlaying && !showTour && !lorraineWindow.settled && !updateWindow.settled) }

                com.lormusic.app.ui.components.PlayerWindow(playerWindow, showNowPlaying && currentSong != null, currentSong,
                    onBack = { showNowPlaying = false }) {
                    currentSong?.let { song ->
                        Surface(modifier = Modifier.fillMaxSize()) {
                            NowPlayingScreen(
                                song = song,
                                isPlaying = isPlaying,
                                isFavorite = playerViewModel.isFavorite(song.id),
                                positionMs = positionMs,
                                durationMs = durationMs,
                                shuffleOn = shuffleOn,
                                repeatMode = repeatMode,
                                playbackSpeed = playbackSpeed,
                                sleepTimerRemainingSec = sleepTimerRemainingSec,
                                queue = queue,
                                lyrics = currentLyrics,
                                isLoadingLyrics = isLoadingLyrics,
                                useSquigglySlider = useSquigglySlider,
                                useAlbumArtGradient = playerViewModel.useAlbumArtGradient.value,
                                enableSwipe = enablePlayerSwipe,
                                betaDynamicPlaybackContext = playerViewModel.betaDynamicPlaybackContext.value,
                                playbackContext = playerViewModel.currentPlaybackContext.value,
                                useDynamicPlayerColors = playerViewModel.useDynamicPlayerColors.value,
                                enableBlur = effectiveEnableBlur,
                                useLiquidGlass = effectiveUseLiquidGlass,
                                playlists = playlists,
                                isDownloading = downloadingSongIds.contains(song.id),
                                downloadProgressFraction = playerViewModel.downloadProgress.value[song.id] ?: 0f,
                                onAddToPlaylist = { plId, targetSong -> playerViewModel.addSongToPlaylist(plId, targetSong) },
                                onRemoveFromPlaylist = { plId, songId -> playerViewModel.removeSongFromPlaylist(plId, songId) },
                                onCreatePlaylist = { name -> playerViewModel.createPlaylist(name, listOf(song)) },
                                onDownloadTrack = {
                                    if (song.isRemoteSc || song.id.startsWith("sc_") || song.uri.startsWith("sc://")) {
                                        playerViewModel.downloadScSongWithTags(song)
                                    } else {
                                        playerViewModel.downloadYtSongWithTags(song)
                                    }
                                },
                                onTogglePlay = playerViewModel::togglePlayPause,
                                onNext = playerViewModel::skipNext,
                                onPrevious = playerViewModel::skipPrevious,
                                onSwipePrevious = { playerViewModel.skipPrevious(restart = false) },
                                onSeek = playerViewModel::seekTo,
                                onToggleShuffle = playerViewModel::toggleShuffle,
                                onCycleRepeat = playerViewModel::cycleRepeatMode,
                                onToggleFavorite = { playerViewModel.toggleFavorite(song) },
                                onCycleSpeed = {
                                    val speeds = listOf(0.75f, 1.0f, 1.25f, 1.5f, 2.0f)
                                    val nextIdx = (speeds.indexOf(playbackSpeed) + 1) % speeds.size
                                    playerViewModel.setPlaybackSpeed(speeds[nextIdx])
                                },
                                onSelectSleepTimer = playerViewModel::setSleepTimer,
                                onPlayFromQueue = { idx ->
                                    playerViewModel.setQueueAndPlay(queue, idx, false)
                                },
                                onRemoveFromQueue = playerViewModel::removeQueueItemAt,
                                onRefreshLyrics = { playerViewModel.loadLyricsFor(song) },
                                onLyricsShown = { playerViewModel.timeWordsOf(song) },
                                onTranslateLyrics = {
                                    val target = when (appLanguage) {
                                        AppLanguage.KK -> "kk"
                                        AppLanguage.UK -> "uk"
                                        AppLanguage.EN -> "en"
                                        AppLanguage.PL -> "pl"
                                        AppLanguage.DE -> "de"
                                        AppLanguage.SYSTEM -> java.util.Locale.getDefault().language
                                            .takeIf { it in setOf("ru", "kk", "en", "uk", "pl", "de") } ?: "ru"
                                        else -> "ru"
                                    }
                                    playerViewModel.translateCurrentLyrics(target)
                                },
                                onOpenSongActions = { songForActionsSheet = song },
                                onOpenTagEditor = { songForTagEditor = song },
                                onOpenArtistProfile = { artist -> showNowPlaying = false; playerViewModel.openArtistProfile(artist) },
                                onSelectAudioDevice = playerViewModel::setPreferredAudioDevice,
                                onClose = { showNowPlaying = false }
                            )
                        }
                    }
                }


            }
        }

        songForActionsSheet?.let { targetSong ->
            SongActionsBottomSheet(
                song = targetSong,
                isFavorite = playerViewModel.isFavorite(targetSong.id),
                isHidden = hiddenSongIds.contains(targetSong.id),
                playlists = playlists,
                onDismiss = { songForActionsSheet = null },
                onPlayNow = { playerViewModel.playSong(targetSong) },
                onPlayNext = { playerViewModel.playNextInQueue(targetSong) },
                onToggleFavorite = { playerViewModel.toggleFavorite(targetSong) },
                onOpenTagEditor = { songForTagEditor = targetSong },
                onOpenArtistProfile = { artist ->
                    songForActionsSheet = null
                    playerViewModel.openArtistProfile(artist)
                },
                onDownloadSong = {
                    if (targetSong.isRemoteSc || targetSong.id.startsWith("sc_") || targetSong.uri.startsWith("sc://")) {
                        playerViewModel.downloadScSongWithTags(targetSong)
                    } else {
                        playerViewModel.downloadYtSongWithTags(targetSong)
                    }
                },
                onToggleHidden = { pendingTrackVisibility = targetSong to (targetSong.id !in hiddenSongIds) },
                onDeleteFromDevice = {
                    playerViewModel.deleteSongFromDevice(targetSong) { intentSender ->
                        deleteIntentLauncher.launch(IntentSenderRequest.Builder(intentSender).build())
                    }
                },
                onAddToPlaylist = { playlistId ->
                    playerViewModel.addSongToPlaylist(playlistId, targetSong)
                },
                onCreateNewPlaylistWithSong = { name ->
                    playerViewModel.createPlaylist(name, listOf(targetSong))
                },
                onCreateUnifiedPlaylistWithSong = { name ->
                    playerViewModel.createPlaylist(name, listOf(targetSong), isUnified = true)
                },
                onOpenEqualizer = {
                    songForActionsSheet = null
                    showEqualizerSheet = true
                },
                onOpenSpeedDialog = {
                    songForActionsSheet = null
                    showSpeedDialog = true
                }
            )
        }

        pendingTrackVisibility?.let { (song, hide) ->
            val strings = if (currentStrings === com.lormusic.app.model.StringsRandom) {
                com.lormusic.app.model.StringsRu
            } else {
                currentStrings
            }
            com.lormusic.app.ui.components.IosAlertDialog(
                title = strings.betaText(if (hide) "hideTrackTitle" else "restoreTrackTitle"),
                message = song.title + "\n" + if (hide) strings.hideSubtitle else strings.unhideSubtitle,
                confirmLabel = strings.betaText(if (hide) "hide" else "restoreTrackAction"),
                cancelLabel = strings.cancel,
                destructive = hide,
                inScene = !showNowPlaying,
                onConfirm = {
                    pendingTrackVisibility = null
                    playerViewModel.setSongHidden(song, hide)
                },
                onDismiss = { pendingTrackVisibility = null },
            )
        }

        if (showEqualizerSheet) {
            com.lormusic.app.ui.components.EqualizerSheet(
                onDismiss = { showEqualizerSheet = false }
            )
        }

        if (showSpeedDialog) {
            com.lormusic.app.ui.components.PlaybackSpeedAutoUpdaterDialog(
                currentSpeed = playbackSpeed,
                enableBlur = enableBlur,
                onSelectSpeed = { playerViewModel.setPlaybackSpeed(it) },
                onDismiss = { showSpeedDialog = false }
            )
        }

        songForTagEditor?.let { editSong ->
            TagEditorSheet(
                song = editSong,
                onDismiss = { songForTagEditor = null },
                onSave = { override ->
                    playerViewModel.saveSongTagOverride(override)
                    songForTagEditor = null
                }
            )
        }

        if (showTagFixSheet) {
            TagFixModalSheet(
                songs = allSongs,
                onDismiss = { showTagFixSheet = false },
                onApplyProposals = { proposals ->
                    playerViewModel.applyTagFixProposals(proposals)
                    showTagFixSheet = false
                }
            )
        }

        if (playerViewModel.showAutoTagFixPrompt.value && playerViewModel.autoTagFixDetectedSongs.value.isNotEmpty()) {
            val brokenCount = playerViewModel.autoTagFixDetectedSongs.value.size
            com.lormusic.app.ui.components.IosAlertDialog(
                title = currentStrings.autoTagFixPromptTitle,
                message = currentStrings.autoTagFixPromptMessage.format(brokenCount),
                confirmLabel = currentStrings.fixNow,
                cancelLabel = currentStrings.remindLaterBtn,
                onConfirm = {
                    playerViewModel.dismissAutoTagFixPrompt()
                    showTagFixSheet = true
                },
                onDismiss = { playerViewModel.dismissAutoTagFixPrompt() },
            )
        }

        val showClassicRemovedNotice by playerViewModel.showClassicRemovedNotice
        if (showClassicRemovedNotice) {
            com.lormusic.app.ui.components.IosAlertDialog(
                title = currentStrings.classicRemovedTitle,
                message = currentStrings.classicRemovedMessage,
                confirmLabel = currentStrings.classicRemovedConfirm,
                onConfirm = { playerViewModel.dismissClassicRemovedNotice() },
                onDismiss = { playerViewModel.dismissClassicRemovedNotice() },
            )
        }

        val isOnboardingCompleted by playerViewModel.isOnboardingCompleted
        if (!isOnboardingCompleted) {
            com.lormusic.app.ui.screens.OnboardingScreen(
                themeMode = themeMode,
                useDynamicColor = useDynamicColor,
                pureMaterialYou = pureMaterialYou,
                enableBlur = enableBlur,
                useLiquidGlass = playerViewModel.useLiquidGlass.value,
                showNavBarLabels = playerViewModel.showNavBarLabels.value,
                useAlbumArtGradient = playerViewModel.useAlbumArtGradient.value,
                useDynamicPlayerColors = playerViewModel.useDynamicPlayerColors.value,
                betaDynamicPlaybackContext = playerViewModel.betaDynamicPlaybackContext.value,
                onChangeThemeMode = playerViewModel::setThemeMode,
                onToggleDynamicColor = playerViewModel::setUseDynamicColor,
                onTogglePureMaterialYou = playerViewModel::setPureMaterialYou,
                onToggleBlur = playerViewModel::setEnableBlur,
                onToggleLiquidGlass = playerViewModel::setUseLiquidGlass,
                onToggleShowNavBarLabels = playerViewModel::setShowNavBarLabels,
                onToggleAlbumArtGradient = playerViewModel::setUseAlbumArtGradient,
                onToggleDynamicPlayerColors = playerViewModel::setUseDynamicPlayerColors,
                onToggleBetaDynamicPlaybackContext = playerViewModel::setBetaDynamicPlaybackContext,
                onOpenEqualizer = { showEqualizerSheet = true },
                onFinishOnboarding = { _ ->
                    playerViewModel.setOnboardingCompleted(true)
                }
            )
        }

        if (isOnboardingCompleted && showTour) PhoneShowcase {
            markShowcaseSeen(context)
            showTour = false
        }

        // Grows out of its button in the header. It has its own glass scene, so the page's one is hidden from it.
        com.lormusic.app.ui.components.LiquidWindow(updateWindow, showUpdateDialog, com.lormusic.app.ui.components.SoftwareUpdateOrigin.row,
            onBack = playerViewModel::dismissUpdateDialog) {
            CompositionLocalProvider(LocalAppBackdrop provides null, LocalSnowfall provides null) {
                com.lormusic.app.ui.components.SoftwareUpdateScreen(
                    state = updateState,
                    info = availableUpdateInfo,
                    icon = selectedAppIcon,
                    language = appLanguage,
                    beta = playerViewModel.enableBetaUpdates.value,
                    onBeta = playerViewModel::setEnableBetaUpdates,
                    onDownload = { availableUpdateInfo?.let(playerViewModel::startDownloadingUpdate) },
                    onInstall = playerViewModel::installDownloadedUpdate,
                    onRetry = { playerViewModel.checkForUpdates(silent = false) },
                    onDocument = { systemDocument = it },
                    onBack = playerViewModel::dismissUpdateDialog,
                )
            }
        }

        com.lormusic.app.ui.components.LiquidWindow(lorraineWindow, showLorraine, lorraineButton, onBack = { showLorraine = false },
            cover = { lorraineButton?.let { com.lormusic.app.ui.screens.LorraineCapsuleIcons(it) } }) {
            CompositionLocalProvider(
                LocalAppBackdrop provides null,
                LocalLiquidGlassEnabled provides false,
                LocalSnowfall provides null,
            ) {
                LorraineScreen(
                    language = appLanguage.contentLanguageCode,
                    enableBlur = effectiveEnableBlur,
                    useGlass = isGlassActive,
                    transparency = playerViewModel.glassTransparency.value,
                    materialArrows = playerViewModel.materialArrows.value,
                    close = { showLorraine = false },
                    glass = { glassRequest = true; selectedTab = LorTab.SETTINGS },
                    act = { action, argument -> playerViewModel.obey(action, argument, appLanguage.contentLanguageCode) },
                    playlist = { artist ->
                        val search = artist.trim().replace("рамштайн", "rammstein", ignoreCase = true)
                        val local = if (search.isBlank()) emptyList() else (playerViewModel.allSongs.value + playerViewModel.savedYtSongs.value + playerViewModel.savedScSongs.value).distinctBy { it.id }.filter {
                            it.artist.replace("рамштайн", "rammstein", ignoreCase = true).contains(search, ignoreCase = true)
                        }.take(100)
                        val songs = if (local.isEmpty() && search.isNotBlank()) {
                            com.lormusic.app.data.YouTubeMusicRepository.searchYtMusic(search, 25)
                                .filter { it.artist.contains(search, ignoreCase = true) }
                        } else local
                        if (songs.isNotEmpty()) playerViewModel.createPlaylist(artist, songs)
                        songs.size
                    }
                )
            }
        }
        com.lormusic.app.ui.components.GlassBannerHost(banners,
            glass = !showNowPlaying && !playerWindow.visible && !lorraineWindow.visible && !updateWindow.visible && isOnboardingCompleted && !showTour,
            now = beta190Text("сейчас", "now", "зараз", "jetzt", "teraz"))
    }
    }
    }
}
