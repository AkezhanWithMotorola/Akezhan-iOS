package com.lormusic.app.viewmodel

import android.app.Application
import android.app.RecoverableSecurityException
import android.content.ComponentName
import android.content.Intent
import android.content.IntentSender
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import androidx.compose.runtime.mutableStateOf
import java.io.File
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import com.lormusic.app.BuildConfig
import com.lormusic.app.data.*
import com.lormusic.app.model.*
import com.lormusic.app.service.PlaybackService
import com.lormusic.app.model.betaText
import com.lormusic.app.service.SharedPlayerHolder
import com.lormusic.app.ui.components.ScTab
import com.lormusic.app.ui.components.YtMusicTab
import com.lormusic.app.service.toMediaItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** How many seconds the sleep timer was given. There is one timer in the app. */
internal val sleepFrom get() = sleepSpan.intValue
private val sleepSpan = androidx.compose.runtime.mutableIntStateOf(0)

class PlayerViewModel(application: Application) : AndroidViewModel(application) {
    internal val achievements = com.lormusic.app.Achievements.of(application)
    private var pendingAchievementPlay = true
    private var lastSkipTime = 0L
    private var skipStreak = 0
    private fun countSkip() {
        val now = android.os.SystemClock.elapsedRealtime()
        skipStreak = if (now - lastSkipTime < 10000) skipStreak + 1 else 1
        lastSkipTime = now
        if (skipStreak >= 5) achievements.award(34)
    }
    private fun creditPlayback() {
        val song = currentSong.value ?: return
        if (!pendingAchievementPlay || !exoPlayer.isPlaying || exoPlayer.currentMediaItem?.mediaId != song.id) return
        pendingAchievementPlay = false
        achievements.played(song,currentPlaybackContext.value?.takeIf { it.type == PlaybackContextType.PLAYLIST }?.title)
    }

    private val prefs = PreferencesRepository(application)
    /** One at a time, in order, and not cancelled with the screen: the last seconds still have to reach the disk. */
    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    private val statsScope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + Dispatchers.IO.limitedParallelism(1))
    private val exoPlayer: com.lormusic.app.service.Deck = SharedPlayerHolder.getOrCreate(application)

    private var rawAllSongs: List<Song> = emptyList()
    val tagOverrides = mutableStateOf(prefs.getTagOverrides())
    val allSongs = mutableStateOf<List<Song>>(emptyList())
    val localSongsCount = mutableStateOf(0)
    val isScanningLocal = mutableStateOf(false)
    val localFavoriteIds = mutableStateOf(prefs.getLocalFavoriteIds())
    val ytFavoriteIds = mutableStateOf(prefs.getYtFavoriteIds())
    val favoriteIds = mutableStateOf(localFavoriteIds.value)
    val topPlayedSong = mutableStateOf(prefs.getTopPlayedSong())
    val totalListeningTimeMs = mutableStateOf(prefs.getTotalListeningTimeMs())
    val topAlbum = mutableStateOf(prefs.getTopAlbum())
    val hiddenSongIds = mutableStateOf(prefs.getHiddenSongIds())
    private val hiddenRemoteTracks = mutableStateOf(prefs.getHiddenRemoteTracks())
    val betaTesterJokesUnlocked = mutableStateOf(prefs.areBetaTesterJokesUnlocked())
    val betaTesterJokes = mutableStateOf(prefs.getBetaTesterJokes())

    fun unlockBetaTesterJokes(password: String): Boolean {
        if (betaTesterJokesUnlocked.value) return true
        if (!com.lormusic.app.data.BetaTesterAccess.matches(password)) return false
        prefs.unlockBetaTesterJokes()
        achievements.award(38)
        betaTesterJokes.value = true
        betaTesterJokesUnlocked.value = true
        return true
    }

    fun setBetaTesterJokes(enabled: Boolean) {
        if (!betaTesterJokesUnlocked.value) return
        prefs.saveBetaTesterJokes(enabled)
        betaTesterJokes.value = enabled
    }
    val customPlaylists = mutableStateOf<List<Playlist>>(emptyList())
    val recentlyPlayedIds = mutableStateOf(prefs.getRecentlyPlayedIds())
    private var pendingDeleteSong: Song? = null

    val currentSong = mutableStateOf<Song?>(null)
    val isPlaying = mutableStateOf(false)
    val positionMs = mutableStateOf(0L)
    val durationMs = mutableStateOf(0L)
    val queue = mutableStateOf<List<Song>>(emptyList())
    val shuffleOn = mutableStateOf(false)
    val repeatMode = mutableStateOf(RepeatMode.OFF)
    val playbackSpeed = mutableStateOf(prefs.getPlaybackSpeed())
    val statusMessage = mutableStateOf<String?>(null)

    val currentLyrics = mutableStateOf<List<LyricLine>>(emptyList())
    val isLoadingLyrics = mutableStateOf(false)
    private var lyricsJob: Job? = null
    private var wordsJob: Job? = null
    /** The song whose words are wanted as soon as those of another one are done. */
    private var wordsNext: Song? = null

    val sleepTimerRemainingSec = mutableStateOf<Int?>(null)
    val sleepTimerTotalSec get() = sleepFrom
    private var sleepTimerJob: Job? = null

    val themeMode = mutableStateOf(prefs.getThemeMode())
    val accentColor = mutableStateOf(prefs.getAccentColor())
    val useDynamicColor = mutableStateOf(prefs.getUseDynamicColor())
    val useSquigglySlider = mutableStateOf(prefs.getUseSquigglySlider())
    val enableBlur = mutableStateOf(prefs.getEnableBlur())
    val useLiquidGlass = mutableStateOf(prefs.getUseLiquidGlass())
    val effectiveAppLanguage: AppLanguage
        get() = if (appLanguage.value == AppLanguage.SYSTEM)
            AppLanguage.fromCode(java.util.Locale.getDefault().language).takeUnless { it == AppLanguage.SYSTEM } ?: AppLanguage.RU
        else if(appLanguage.value==AppLanguage.RANDOM)AppLanguage.RU else appLanguage.value
    val glassTransparency = mutableStateOf(prefs.getGlassTransparency())
    fun setGlassTransparency(percent: Int) {
        val bounded = percent.coerceIn(0, 100)
        if (bounded == 0 && useLiquidGlass.value) achievements.award(22)
        glassTransparency.value = bounded
        prefs.saveGlassTransparency(bounded)
    }
    val glassTint = mutableStateOf(prefs.getGlassTint())
    fun setGlassTint(tint: com.lormusic.app.data.GlassTint) { prefs.saveGlassTint(tint); glassTint.value = tint }
    /** The interface written in Swift instead of the usual one. */
    val iosSwifter = mutableStateOf(prefs.getIosSwifter())
    fun setIosSwifter(enabled: Boolean) { prefs.saveIosSwifter(enabled); iosSwifter.value = enabled }
    val dockSnow = mutableStateOf(prefs.getDockSnow())
    fun setDockSnow(enabled: Boolean) { prefs.saveDockSnow(enabled); dockSnow.value = enabled }
    val enableBetaUpdates = mutableStateOf(prefs.getEnableBetaUpdates())
    val expressiveHeader = mutableStateOf(prefs.getExpressiveHeader())
    fun setExpressiveHeader(enabled: Boolean) { prefs.saveExpressiveHeader(enabled); expressiveHeader.value = enabled }
    val materialArrows = mutableStateOf(prefs.getMaterialArrows())
    fun setMaterialArrows(enabled: Boolean) { prefs.saveMaterialArrows(enabled); materialArrows.value = enabled }
    val expressiveNavigation = mutableStateOf(prefs.getExpressiveNavigation())
    fun setExpressiveNavigation(enabled: Boolean) {
        prefs.saveExpressiveNavigation(enabled)
        expressiveNavigation.value = enabled
    }
    val ytNavTabOrder = mutableStateOf(prefs.getYtNavTabOrder())
    val scNavTabOrder = mutableStateOf(prefs.getScNavTabOrder())
    fun setYtNavTabOrder(order: List<YtMusicTab>) { val normalized=com.lormusic.app.ui.components.normalizeYtTabOrder(order);if(ytNavTabOrder.value != normalized) achievements.award(27);ytNavTabOrder.value=normalized;prefs.saveYtNavTabOrder(normalized) }
    fun setScNavTabOrder(order: List<ScTab>) { val normalized=com.lormusic.app.ui.components.normalizeScTabOrder(order);if(scNavTabOrder.value != normalized) achievements.award(27);scNavTabOrder.value=normalized;prefs.saveScNavTabOrder(normalized) }
    val navTabOrder = mutableStateOf(prefs.getNavTabOrder())
    fun setNavTabOrder(order: List<com.lormusic.app.ui.components.LorTab>) {
        val normalized = com.lormusic.app.ui.components.normalizeLorTabOrder(order)
        if (navTabOrder.value != normalized) achievements.award(27)
        navTabOrder.value = normalized
        prefs.saveNavTabOrder(normalized)
    }
    val betaExpandingSearch = mutableStateOf(prefs.getBetaExpandingSearch())
    fun setBetaExpandingSearch(enabled: Boolean) {
        prefs.saveBetaExpandingSearch(enabled)
        betaExpandingSearch.value = true
    }

    val betaSeparateHeaderBubbles = mutableStateOf(prefs.getBetaSeparateHeaderBubbles())
    val betaDynamicPlaybackContext = mutableStateOf(prefs.getBetaDynamicPlaybackContext())
    val betaAutoHideNavBar = mutableStateOf(prefs.getBetaAutoHideNavBar())
    val betaCategorizedSettings = mutableStateOf(prefs.getBetaCategorizedSettings())
    val betaHideDividers = mutableStateOf(prefs.getBetaHideDividers())
    val isOnboardingCompleted = mutableStateOf(prefs.isOnboardingCompleted())
    val preferredAudioDevice = mutableStateOf<android.media.AudioDeviceInfo?>(null)
    val currentPlaybackContext = mutableStateOf<PlaybackContext?>(null)
    val useAlbumArtGradient = mutableStateOf(prefs.getUseAlbumArtGradient())
    val useMyWaveCoverGradient = mutableStateOf(prefs.getUseMyWaveCoverGradient())
    val useDynamicPlayerColors = mutableStateOf(prefs.getUseDynamicPlayerColors())
    val pureMaterialYou = mutableStateOf(prefs.getPureMaterialYou())
    val showNavBarLabels = mutableStateOf(prefs.getShowNavBarLabels())
    val autoTagFixEnabled = mutableStateOf<Boolean>(prefs.getAutoTagFixEnabled())
    val appLanguage = mutableStateOf(prefs.getAppLanguage())
    val recentsViewMode = mutableStateOf(prefs.getRecentsViewMode())
    val autoTagFixDetectedSongs = mutableStateOf<List<Song>>(emptyList())
    val showAutoTagFixPrompt = mutableStateOf(false)
    val enablePlayerSwipe = mutableStateOf(prefs.getEnablePlayerSwipe())
    val hideDemoTracks = mutableStateOf(prefs.getHideDemoTracks())
    val selectedSort = mutableStateOf(prefs.getSortOption())
    val selectedFilter = mutableStateOf(prefs.getLibraryFilter())
    val selectedAppIcon = mutableStateOf(prefs.getAppIconOption())

    val isYtMusicMode = mutableStateOf(false)
    val activeYtTab = mutableStateOf(YtMusicTab.HOME)
    val ytRecommendations = mutableStateOf<List<Song>>(emptyList())
    val ytRadioMixes = mutableStateOf<List<Pair<String, List<Song>>>>(emptyList())
    val ytMyWaveSongs = mutableStateOf<List<Song>>(emptyList())
    val ytSearchResults = mutableStateOf<List<Song>>(emptyList())
    val isLoadingYtFeed = mutableStateOf(false)
    val isSearchingYt = mutableStateOf(false)
    val downloadingSongIds = mutableStateOf<Set<String>>(emptySet())
    val downloadingSongs = mutableStateOf<Map<String, Song>>(emptyMap())
    val downloadProgress = mutableStateOf<Map<String, Float>>(emptyMap())
    val savedYtSongs = mutableStateOf(loadCleanSavedYtSongs())
    val ytMusicCookie = mutableStateOf(prefs.getYtMusicCookie())
    val googleAccount = mutableStateOf<GoogleAccountProfile?>(loadInitialGoogleProfile())
    private var ytSearchJob: Job? = null

    val isSoundCloudMode = mutableStateOf(false)
    val activeScTab = mutableStateOf(com.lormusic.app.ui.components.ScTab.HOME)
    val scFavoriteIds = mutableStateOf(prefs.getScFavoriteIds())
    val unifiedFavoriteIds = mutableStateOf(prefs.getUnifiedFavoriteIds())
    val savedScSongs = mutableStateOf(prefs.getSavedScSongs())
    val soundCloudProfile = mutableStateOf<SoundCloudUserProfile?>(prefs.getScProfile())
    val soundCloudAuthToken = mutableStateOf<String?>(prefs.getScAuthToken())
    val soundCloudSearchResults = mutableStateOf<List<Song>>(emptyList())
    val soundCloudCharts = mutableStateOf<List<Song>>(emptyList())
    val soundCloudLikes = mutableStateOf<List<Song>>(emptyList())
    val isLoadingSoundCloud = mutableStateOf(false)
    val isSearchingSoundCloud = mutableStateOf(false)
    private var scSearchJob: Job? = null

    val updateManager = UpdateManager(application)
    val updateState = mutableStateOf<UpdateState>(UpdateState.Idle)
    val showUpdateDialog = mutableStateOf(false)
    val updateNotices = kotlinx.coroutines.channels.Channel<AppUpdateInfo>(kotlinx.coroutines.channels.Channel.CONFLATED)
    val availableUpdateInfo = mutableStateOf<AppUpdateInfo?>(null)

    private fun isLegacyPreviewSong(song: Song): Boolean {
        return song.id.startsWith("yt_dz_") ||
            song.id.startsWith("yt_it_") ||
            song.uri.contains("dzcdn.net", ignoreCase = true) ||
            song.uri.contains("mzstatic.com", ignoreCase = true) ||
            song.uri.contains("itunes.apple.com", ignoreCase = true)
    }

    private fun loadCleanSavedYtSongs(): List<Song> {
        val raw = prefs.getSavedYtSongs()
        val cleaned = raw
            .filterNot { isLegacyPreviewSong(it) }
            .map { song ->
                if (song.id.startsWith("yt_v_") && !song.isLocal) {
                    song.copy(uri = "yt://${song.id.removePrefix("yt_v_")}")
                } else {
                    song
                }
            }
        if (cleaned != raw) {
            prefs.saveYtSongs(cleaned)
        }
        return cleaned
    }

    val classicLibraryDesign = mutableStateOf(false)
    val showClassicRemovedNotice = mutableStateOf(prefs.getClassicLibraryDesign() && !prefs.hasSeenClassicRemovedNotice())
    val selectedArtistProfile = mutableStateOf<String?>(null)
    val currentArtistProfileData = mutableStateOf<com.lormusic.app.data.ArtistProfileData?>(null)
    val isArtistProfileLoading = mutableStateOf(false)

    private fun loadInitialGoogleProfile(): GoogleAccountProfile? {
        val cookie = prefs.getYtMusicCookie()
        if (!YouTubeMusicRepository.hasValidAuthCookie(cookie)) {
            prefs.saveGoogleAccount(null, null, null)
            return null
        }
        val name = prefs.getGoogleAccountName()
        val email = prefs.getGoogleAccountEmail()
        val avatar = prefs.getGoogleAccountAvatar()
        return if (!name.isNullOrBlank() && !email.isNullOrBlank()) {
            GoogleAccountProfile(displayName = name, email = email, avatarUrl = avatar)
        } else null
    }

    private val playerListener = object : Player.Listener {
        override fun onIsPlayingChanged(playing: Boolean) {
            if (com.lormusic.app.service.ExternalPlaybackSession.active) return
            isPlaying.value = playing
            if (playing) creditPlayback()
        }

        /** AutoMix moved a song or added one: the queue on screen follows. */
        override fun onTimelineChanged(timeline: androidx.media3.common.Timeline, reason: Int) {
            if (reason != Player.TIMELINE_CHANGE_REASON_PLAYLIST_CHANGED || com.lormusic.app.service.ExternalPlaybackSession.active) return
            // The radio also takes out what is no music.
            if (com.lormusic.app.service.RadioStation.on) {
                val known = queue.value.associateBy { it.id }
                queue.value = List(exoPlayer.mediaItemCount) { exoPlayer.getMediaItemAt(it).mediaId }.mapNotNull { known[it] ?: com.lormusic.app.service.Recommended.taken[it] }
            } else queue.value = com.lormusic.app.service.inOrder(queue.value, List(exoPlayer.mediaItemCount) { exoPlayer.getMediaItemAt(it).mediaId }, com.lormusic.app.service.Recommended.taken::get) { it.id }
        }

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            if (com.lormusic.app.service.ExternalPlaybackSession.active) return
            val mediaId = mediaItem?.mediaId ?: return
            val found = queue.value.find { it.id == mediaId }
                ?: allSongs.value.find { it.id == mediaId }
                ?: ytRecommendations.value.find { it.id == mediaId }
                ?: ytMyWaveSongs.value.find { it.id == mediaId }
                ?: ytSearchResults.value.find { it.id == mediaId }
            if (found != null) {
                val withTags = found.withOverride(tagOverrides.value[found.id])
                currentSong.value = withTags
                pendingAchievementPlay = true
                creditPlayback()
                durationMs.value = exoPlayer.duration.takeIf { it > 0 } ?: withTags.durationMs
                positionMs.value = exoPlayer.currentPosition.coerceAtLeast(0L)
                if (!com.lormusic.app.service.Breaks.isOne(withTags.id)) prefs.saveLastPlayedSongId(withTags.id)
                recordRecentlyPlayed(withTags)
                recordSongPlay(withTags)
                loadLyricsFor(withTags)
                followSong(withTags)
                com.lormusic.app.data.EqualizerManager.initAudioSession(exoPlayer.audioSessionId, prefs)
            }
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            if (com.lormusic.app.service.ExternalPlaybackSession.active) return
            if (playbackState == Player.STATE_READY) {
                val dur = exoPlayer.duration
                if (dur > 0) {
                    durationMs.value = dur
                }
            } else if (playbackState == Player.STATE_ENDED) {
                if (repeatMode.value == RepeatMode.OFF && exoPlayer.currentMediaItemIndex >= queue.value.lastIndex) {
                    isPlaying.value = false
                    positionMs.value = 0L
                }
            }
        }

        override fun onPlayerError(error: PlaybackException) {
            if (com.lormusic.app.service.ExternalPlaybackSession.active) return
            // The player has helped itself where it could.
            when (com.lormusic.app.service.Rescue.stepAfter(error)) {
                com.lormusic.app.service.Step.OTHER_KIND, com.lormusic.app.service.Step.AGAIN -> return
                com.lormusic.app.service.Step.WAIT -> {
                    isPlaying.value = false
                    statusMessage.value = effectiveAppLanguage.say("Нет сети. Музыка продолжится, когда она появится", "No network. The music goes on when it is back", "Немає мережі. Музика продовжиться, коли вона з’явиться",
                        "Kein Netz. Die Musik läuft weiter, sobald es wieder da ist", "Brak sieci. Muzyka wróci razem z nią")
                    return
                }
                com.lormusic.app.service.Step.SKIP -> {
                    statusMessage.value = effectiveAppLanguage.say("SoundCloud не отдаёт этот трек, включаю следующий", "SoundCloud does not give this track, playing the next one", "SoundCloud не віддає цей трек, вмикаю наступний",
                        "SoundCloud gibt diesen Titel nicht her, weiter mit dem nächsten", "SoundCloud nie udostępnia tego utworu, włączam następny")
                    return
                }
                com.lormusic.app.service.Step.GIVE_UP -> Unit
            }
            statusMessage.value = when (effectiveAppLanguage) {
                AppLanguage.EN -> "Failed to play track: ${error.localizedMessage ?: "source error"}"
                AppLanguage.UK -> "Не вдалося відтворити трек: ${error.localizedMessage ?: "помилка джерела"}"
                AppLanguage.DE -> "Titel konnte nicht abgespielt werden: ${error.localizedMessage ?: "Quellfehler"}"
                AppLanguage.PL -> "Nie udało się odtworzyć utworu: ${error.localizedMessage ?: "błąd źródła"}"
                else -> "Не удалось воспроизвести трек: ${error.localizedMessage ?: "ошибка источника"}"
            }
            isPlaying.value = false
        }
    }

    init {
        prefs.getYtWebClientVersion()?.takeIf { it.isNotBlank() }?.let { YouTubeMusicRepository.currentClientVersion = it }
        YouTubeMusicRepository.currentLanguage = appLanguage.value.contentLanguageCode
        remember()
        exoPlayer.addListener(playerListener)
        com.lormusic.app.service.Recommended.songs = { allSongs.value.filter { it.isLocal && it.id !in hiddenSongIds.value } }
        com.lormusic.app.service.Recommended.plays = prefs::getSongPlayCounts
        com.lormusic.app.service.Recommended.loved = ::isFavorite
        if (!com.lormusic.app.service.ExternalPlaybackSession.active) exoPlayer.setPlaybackSpeed(playbackSpeed.value)
        com.lormusic.app.data.EqualizerManager.initAudioSession(exoPlayer.audioSessionId, prefs)
        startPlaybackServiceIfNeeded()

        viewModelScope.launch {
            val context = getApplication<Application>()
            val scannedLocal = withContext(Dispatchers.IO) {
                LocalMusicScanner.scanDeviceMusic(context)
            }
            if (scannedLocal.size >= 1000) achievements.award(11)
            localSongsCount.value = scannedLocal.size
            val combinedRaw = withContext(Dispatchers.Default) {
                val comparator = AlphaNumericComparator()
                scannedLocal.sortedWith { a, b -> comparator.compare(a.title, b.title) }
            }
            rawAllSongs = combinedRaw
            val overrides = tagOverrides.value
            val combined = combinedRaw.map { it.withOverride(overrides[it.id]) }
            achievements.installation()
            if (combined.isEmpty() && savedYtSongs.value.isEmpty() && savedScSongs.value.isEmpty() && androidx.core.content.ContextCompat.checkSelfPermission(context, if (android.os.Build.VERSION.SDK_INT >= 33) android.Manifest.permission.READ_MEDIA_AUDIO else android.Manifest.permission.READ_EXTERNAL_STORAGE) == android.content.pm.PackageManager.PERMISSION_GRANTED) achievements.award(33)
            allSongs.value = combined
            rebuildPlaylists(combined)
            com.lormusic.app.service.PlayerMemory.know(combined)

            val lastId = prefs.getLastPlayedSongId()
            val initialSong = combined.find { it.id == lastId } ?: combined.firstOrNull()
            if (currentSong.value == null && initialSong != null) {
                currentSong.value = initialSong
                durationMs.value = initialSong.durationMs
                queue.value = combined
                loadLyricsFor(initialSong)
            }

            val existingCookie = ytMusicCookie.value
            if (!existingCookie.isNullOrBlank() && YouTubeMusicRepository.hasValidAuthCookie(existingCookie)) {
                syncGoogleLibrary()
            } else {
                // Loading WebView blocks the main thread; without its folder there are no cookies to find.
                val cmCookie = if (!java.io.File(context.applicationInfo.dataDir, "app_webview").exists()) null else runCatching {
                    val cm = android.webkit.CookieManager.getInstance()
                    com.lormusic.app.data.mergeYouTubeSessionCookies(
                        cm.getCookie("https://music.youtube.com"), cm.getCookie("https://www.youtube.com"), cm.getCookie("https://youtube.com"))
                }.getOrNull()
                if (!cmCookie.isNullOrBlank() && YouTubeMusicRepository.hasValidAuthCookie(cmCookie)) {
                    ytMusicCookie.value = cmCookie
                    prefs.saveYtMusicCookie(cmCookie)
                    syncGoogleLibrary()
                }
            }

            val existingScToken = soundCloudAuthToken.value
            if (!existingScToken.isNullOrBlank()) {
                val prof = prefs.getScProfile()
                if (existingScToken == "guest" || prof?.username == "Гость") {
                    soundCloudAuthToken.value = null
                    soundCloudProfile.value = null
                    prefs.saveScAuthToken(null)
                    prefs.saveScProfile(null)
                    SoundCloudRepository.currentAuthToken = null
                    SoundCloudRepository.currentProfile = null
                } else {
                    SoundCloudRepository.currentAuthToken = existingScToken
                    if (prof != null) {
                        SoundCloudRepository.currentProfile = prof
                        soundCloudProfile.value = prof
                    }
                }
            }

            if (autoTagFixEnabled.value) {
                checkBrokenTracksForAutoTagFix()
            }

            delay(2000)
            checkForUpdates(silent = true)
        }

        viewModelScope.launch {
            var last = android.os.SystemClock.elapsedRealtime(); var heard = 0L
            while (true) {
                // In the pocket nobody looks at the place in the song: once in two seconds is enough for the statistics, and the phone may sleep.
                com.lormusic.app.Strength.pause(100, away = 2000)
                val now = android.os.SystemClock.elapsedRealtime(); val since = now - last; last = now
                if (exoPlayer.isPlaying && !com.lormusic.app.service.ExternalPlaybackSession.active) {
                    positionMs.value = exoPlayer.currentPosition.coerceAtLeast(0L)
                    val realDur = exoPlayer.duration
                    if (realDur > 0 && realDur != durationMs.value) {
                        durationMs.value = realDur
                    }
                    heard += since.coerceAtMost(3000)
                    if (heard >= 1000L) {
                        unsavedListeningMs += heard; heard = 0L
                        if (unsavedListeningMs >= 30_000L) saveListeningTime()
                    }
                } else if (unsavedListeningMs > 0L) saveListeningTime()
            }
        }
    }

    /**
     * The music may be playing already when this page is made: it was swiped away, and the player went on. Then the page shows what is played.
     * After the whole app was closed it shows where the listener stopped; nothing is loaded before they ask for it.
     */
    private fun remember() {
        val memory = com.lormusic.app.service.PlayerMemory
        val now = memory.playing(exoPlayer)
        val state = now ?: memory.last(getApplication()) ?: return
        val songs = state.queue.map { it.withOverride(tagOverrides.value[it.id]) }
        memory.know(songs); memory.know(state.context, state.shuffle)
        if (now == null && !com.lormusic.app.service.ExternalPlaybackSession.active) {
            exoPlayer.setMediaItems(songs.map { it.toMediaItem() }, state.index, state.position)
            exoPlayer.repeatMode = state.repeat
        }
        queue.value = songs
        currentPlaybackContext.value = state.context
        shuffleOn.value = state.shuffle
        repeatMode.value = when (state.repeat) { Player.REPEAT_MODE_ONE -> RepeatMode.ONE; Player.REPEAT_MODE_ALL -> RepeatMode.ALL; else -> RepeatMode.OFF }
        val song = songs[state.index]
        currentSong.value = song
        isPlaying.value = now != null && exoPlayer.isPlaying
        durationMs.value = exoPlayer.duration.takeIf { it > 0 } ?: song.durationMs
        positionMs.value = state.position
        loadLyricsFor(song)
    }

    fun getRecentlyPlayedSongs(): List<Song> {
        if (googleAccount.value == null) {
            return emptyList()
        }
        val pool = (savedYtSongs.value + ytRecommendations.value + ytMyWaveSongs.value)
            .filterNot { isLegacyPreviewSong(it) || it.isLocal }
            .distinctBy { it.id }
            .associateBy { it.id }
        return recentlyPlayedIds.value
            .mapNotNull { pool[it] }
            .filterNot { it.isLocal }
            .take(22)
    }

    private var unsavedListeningMs = 0L

    /** Every save rewrites the whole settings file, so listening time is saved twice a minute and on pause. */
    private fun saveListeningTime() {
        val add = unsavedListeningMs
        unsavedListeningMs = 0L
        statsScope.launch {
            prefs.addListeningTimeMs(add)
            val total = prefs.getTotalListeningTimeMs()
            withContext(Dispatchers.Main) { totalListeningTimeMs.value = total }
        }
    }

    fun recordSongPlay(song: Song) {
        // A piece of radio is no song.
        if (com.lormusic.app.service.Breaks.isOne(song.id)) return
        statsScope.launch {
            prefs.recordSongPlay(song.id, song.title, song.artist, song.album)
            val top = prefs.getTopPlayedSong()
            val album = prefs.getTopAlbum()
            withContext(Dispatchers.Main) {
                topPlayedSong.value = top
                topAlbum.value = album
            }
        }
    }

    private fun recordRecentlyPlayed(song: Song) {
        if (com.lormusic.app.service.Breaks.isOne(song.id)) return
        if (!song.isLocal && (song.isRemoteYt || song.id.startsWith("yt_"))) {
            prefs.addRecentlyPlayedId(song.id)
            recentlyPlayedIds.value = prefs.getRecentlyPlayedIds()
            val updatedSaved = (listOf(song) + savedYtSongs.value)
                .distinctBy { it.id }
                .take(60)
            savedYtSongs.value = updatedSaved
            // Sixty songs as text: not on the thread which draws, just when the next song begins.
            statsScope.launch { prefs.saveYtSongs(updatedSaved) }
        }
    }

    fun saveSongTagOverride(override: SongTagOverride) {
        achievements.award(14)
        val updatedMap = tagOverrides.value.toMutableMap()
        updatedMap[override.songId] = override
        prefs.saveTagOverrides(updatedMap)
        tagOverrides.value = updatedMap
        applyTagOverridesToState(updatedMap)
        statusMessage.value = when (effectiveAppLanguage) {
            AppLanguage.EN -> "Tags for «${override.title}» saved"
            AppLanguage.UK -> "Теги треку «${override.title}» збережено"
            AppLanguage.DE -> "Tags für „${override.title}“ gespeichert"
            AppLanguage.PL -> "Zapisano tagi utworu «${override.title}»"
            else -> "Теги трека «${override.title}» сохранены"
        }
    }

    fun applyTagFixProposals(proposals: List<TagFixProposal>) {
        if (proposals.isEmpty()) return
        val updatedMap = tagOverrides.value.toMutableMap()
        proposals.forEach { p ->
            val existing = updatedMap[p.originalSong.id]
            val merged = SongTagOverride(
                songId = p.originalSong.id,
                title = p.proposedTitle,
                artist = p.proposedArtist,
                album = p.proposedAlbum,
                genre = p.proposedGenre.ifBlank { existing?.genre ?: p.originalSong.genre },
                year = p.proposedYear.ifBlank { existing?.year ?: p.originalSong.year },
                trackNumber = existing?.trackNumber ?: p.originalSong.trackNumber,
                albumArtUri = p.proposedCoverUri ?: existing?.albumArtUri ?: p.originalSong.albumArtUri,
                customLyrics = existing?.customLyrics ?: p.originalSong.customLyrics
            )
            updatedMap[p.originalSong.id] = merged
        }
        prefs.saveTagOverrides(updatedMap)
        tagOverrides.value = updatedMap
        applyTagOverridesToState(updatedMap)
        statusMessage.value = when (effectiveAppLanguage) {
            AppLanguage.EN -> "TagFix successfully updated tags and artwork (${proposals.size} tracks)"
            AppLanguage.UK -> "TagFix успішно оновив теги та обкладинки (${proposals.size} треків)"
            AppLanguage.DE -> "TagFix hat Tags und Cover aktualisiert (${proposals.size} Titel)"
            AppLanguage.PL -> "TagFix pomyślnie zaktualizował tagi i okładki (${proposals.size} utworów)"
            else -> "TagFix успешно обновил теги и обложки (${proposals.size} треков)"
        }
    }

    private fun applyTagOverridesToState(overrides: Map<String, SongTagOverride>) {
        val comparator = AlphaNumericComparator()
        val updatedAll = rawAllSongs
            .map { it.withOverride(overrides[it.id]) }
            .sortedWith { a, b -> comparator.compare(a.title, b.title) }
        allSongs.value = updatedAll
        queue.value = queue.value.map { it.withOverride(overrides[it.id]) }
        currentSong.value = currentSong.value?.let { cur ->
            val updatedCur = cur.withOverride(overrides[cur.id])
            loadLyricsFor(updatedCur)
            updatedCur
        }
        rebuildPlaylists(updatedAll)
    }

    fun setAppIconOption(option: AppIconOption) {
        if (option != selectedAppIcon.value) achievements.count("icons",5,25)
        if (option == AppIconOption.VINYL) achievements.award(26)
        selectedAppIcon.value = option
        prefs.saveAppIconOption(option)

        try {
            val app = getApplication<Application>()
            val pm = app.packageManager
            val pkg = app.packageName

            val targetComponent = ComponentName(pkg, option.aliasClassName)
            pm.setComponentEnabledSetting(
                targetComponent,
                PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
                PackageManager.DONT_KILL_APP
            )

            AppIconOption.entries.filter { it != option }.forEach { other ->
                val comp = ComponentName(pkg, other.aliasClassName)
                pm.setComponentEnabledSetting(
                    comp,
                    PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                    PackageManager.DONT_KILL_APP
                )
            }
            val currentStrings = resolveStrings(appLanguage.value)
            statusMessage.value = when (effectiveAppLanguage) {
                AppLanguage.EN -> "Icon changed to «${option.getDisplayName(currentStrings)}»"
                AppLanguage.UK -> "Іконку змінено на «${option.getDisplayName(currentStrings)}»"
                AppLanguage.DE -> "Symbol zu „${option.getDisplayName(currentStrings)}“ geändert"
                AppLanguage.PL -> "Zmieniono ikonę na «${option.getDisplayName(currentStrings)}»"
                else -> "Иконка изменена на «${option.getDisplayName(currentStrings)}»"
            }
        } catch (_: Exception) {
            val currentStrings = resolveStrings(appLanguage.value)
            statusMessage.value = when (effectiveAppLanguage) {
                AppLanguage.EN -> "Icon selected: «${option.getDisplayName(currentStrings)}»"
                AppLanguage.UK -> "Обрано іконку: «${option.getDisplayName(currentStrings)}»"
                AppLanguage.DE -> "Symbol ausgewählt: „${option.getDisplayName(currentStrings)}“"
                AppLanguage.PL -> "Wybrano ikonę: «${option.getDisplayName(currentStrings)}»"
                else -> "Выбрана иконка «${option.getDisplayName(currentStrings)}»"
            }
        }
    }

    fun enterYtMusicMode() {
        isYtMusicMode.value = true
        activeYtTab.value = YtMusicTab.HOME
        if (googleAccount.value != null || YouTubeMusicRepository.hasValidAuthCookie(ytMusicCookie.value)) {
            syncGoogleLibrary()
        } else {
            ytRecommendations.value = emptyList()
            ytRadioMixes.value = emptyList()
            ytMyWaveSongs.value = emptyList()
            ytSearchResults.value = emptyList()
        }
    }

    fun exitYtMusicMode() {
        isYtMusicMode.value = false
    }

    fun enterSoundCloudMode() {
        isSoundCloudMode.value = true
        activeScTab.value = com.lormusic.app.ui.components.ScTab.HOME
        if (soundCloudCharts.value.isEmpty()) {
            loadSoundCloudCharts()
        }
    }

    fun exitSoundCloudMode() {
        isSoundCloudMode.value = false
    }

    fun selectScTab(tab: com.lormusic.app.ui.components.ScTab) {
        activeScTab.value = tab
        if (tab == com.lormusic.app.ui.components.ScTab.CHARTS && soundCloudCharts.value.isEmpty()) {
            loadSoundCloudCharts()
        }
    }

    fun selectYtTab(tab: YtMusicTab) {
        activeYtTab.value = tab
        if (tab == YtMusicTab.MY_WAVE &&
            ytMyWaveSongs.value.isEmpty() &&
            googleAccount.value != null &&
            YouTubeMusicRepository.hasValidAuthCookie(ytMusicCookie.value)
        ) {
            refreshYtMyWave(null)
        }
    }

    /** The rows which were made for this listener, and before there are any what YouTube Music gives. */
    private fun mixesOf(recs: List<Song>, radio: List<Song>): List<Pair<String, List<Song>>> = com.lormusic.app.service.Suggestions.shelves.map { it.title(effectiveAppLanguage) to it.songs } + listOfNotNull(
        if (recs.isEmpty()) null else effectiveAppLanguage.say("Микс для тебя", "Mix for You", "Мікс для тебе", "Mix für dich", "Miks dla Ciebie") to recs.take(20),
        if (radio.isEmpty()) null else effectiveAppLanguage.say("Радио YouTube Music", "YouTube Music Radio", "Радіо YouTube Music", "YouTube-Music-Radio", "Radio YouTube Music") to radio.take(20))

    /** Makes the rows «Для тебя»: they stay for half a day, or until somebody asks for new ones. */
    fun refreshSuggestions(force: Boolean = false) {
        if (com.lormusic.app.service.Suggestions.filling) return
        viewModelScope.launch {
            val (taste, lately) = withContext(Dispatchers.IO) {
                val played = prefs.getPlayedSongs(); val recent = prefs.getRecentlyPlayedIds(); val place = recent.withIndex().associate { it.value to it.index }
                val most = kotlin.math.ln(1f + (played.values.maxOfOrNull { it.third } ?: 1))
                // How often, how lately, and whether it is loved.
                val all = played.map { (id, song) -> com.lormusic.app.service.Taste(song.first, song.second, .55f * kotlin.math.ln(1f + song.third) / most + .3f * (1f - (place[id] ?: 40) / 40f).coerceIn(0f, 1f) + if (isFavorite(id)) .15f else 0f, id) }
                val loved = allSongs.value.filter { it.id !in played && isFavorite(it.id) }.map { com.lormusic.app.service.Taste(it.title, it.artist, .2f, it.id) }
                (all + loved) to recent.take(10).mapNotNull { id -> played[id]?.let { com.lormusic.app.service.Taste(it.first, it.second, 0f, id) } }
            }
            if (com.lormusic.app.service.Suggestions.fill(getApplication(), taste, lately, force) && isYtMusicMode.value) ytRadioMixes.value = mixesOf(ytRecommendations.value, emptyList())
        }
    }

    private var following: Job? = null
    /** Songs which the player has put behind the queue by itself. */
    private val added = HashSet<String>()

    /** Finds what fits after [song], and when nothing is left in the queue the music goes on with it. */
    private fun followSong(song: Song) {
        following?.cancel()
        if (com.lormusic.app.service.RadioStation.on || com.lormusic.app.service.Breaks.isOne(song.id)) return
        following = viewModelScope.launch {
            // Whoever skips through the songs asks for nothing.
            delay(2500)
            com.lormusic.app.service.Suggestions.follow(song, queue.value)
            if (currentSong.value?.id == song.id) goOn()
        }
    }

    private fun goOn() {
        val app = getApplication<Application>()
        if (!com.lormusic.app.service.Suggestions.goesOn(app) || repeatMode.value != RepeatMode.OFF || exoPlayer.hasNextMediaItem() || com.lormusic.app.service.RadioStation.on || com.lormusic.app.service.ExternalPlaybackSession.active) return
        val there = queue.value.mapTo(HashSet()) { it.id }
        val more = com.lormusic.app.service.Suggestions.after.filter { it.id !in there && it.id !in hiddenSongIds.value }.take(10); if (more.isEmpty()) return
        added += more.map { it.id }
        com.lormusic.app.service.PlayerMemory.know(more)
        queue.value = queue.value + more
        exoPlayer.addMediaItems(more.map { it.toMediaItem() })
    }

    /** Whether the music goes on by itself when the queue is over. Switched off, what is not heard yet leaves the queue. */
    fun setGoesOn(on: Boolean) {
        com.lormusic.app.service.Suggestions.goOn(getApplication(), on)
        if (on) { goOn(); return }
        for (i in exoPlayer.mediaItemCount - 1 downTo exoPlayer.currentMediaItemIndex + 1) if (exoPlayer.getMediaItemAt(i).mediaId in added) { exoPlayer.removeMediaItem(i); queue.value = queue.value.toMutableList().also { if (i in it.indices) it.removeAt(i) } }
        added.clear()
    }

    /** The favourite song on the page of the account. */
    fun putInProfile(song: Song) {
        val app = getApplication<Application>(); val language = effectiveAppLanguage
        viewModelScope.launch {
            try {
                com.lormusic.app.data.Verification.track(app, com.lormusic.app.data.ProfileTrack(song.id, song.title, song.artist, song.albumArtUri?.takeIf { it.startsWith("https://") }))
                com.lormusic.app.Toasts.done(app, language.say("В профиле", "In your profile", "У профілі", "Im Profil", "W profilu"), song.title)
            } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (_: Exception) { com.lormusic.app.Toasts.error(app, language.say("Сервер не отвечает", "The server does not answer", "Сервер не відповідає", "Der Server antwortet nicht", "Serwer nie odpowiada")) }
        }
    }

    /** Plays one of the songs which fit after the current one, right after it. */
    fun playAfter(song: Song) = playNextInQueue(song)

    fun refreshYtHomeFeed() {
        refreshSuggestions()
        val cookie = ytMusicCookie.value
        if (googleAccount.value == null) {
            ytRecommendations.value = emptyList()
            ytRadioMixes.value = emptyList()
            return
        }
        if (isLoadingYtFeed.value) return
        viewModelScope.launch {
            isLoadingYtFeed.value = true
            val seedSongs = getRecentlyPlayedSongs() + allSongs.value.filter { favoriteIds.value.contains(it.id) }
            val (recs, radioTracks) = YouTubeMusicRepository.loadPersonalizedHomeFeed(seedSongs, cookie)
            ytRecommendations.value = recs
            ytRadioMixes.value = mixesOf(recs, radioTracks)
            if (ytMyWaveSongs.value.isEmpty() && recs.isNotEmpty()) {
                ytMyWaveSongs.value = (recs + radioTracks).distinctBy { it.id }.shuffled()
            }
            isLoadingYtFeed.value = false
        }
    }

    fun refreshYtMyWave(moodQuery: String?) {
        val cookie = ytMusicCookie.value
        viewModelScope.launch {
            val seedSongs = getRecentlyPlayedSongs() + allSongs.value.filter { favoriteIds.value.contains(it.id) }
            val wave = if (!moodQuery.isNullOrBlank()) {
                val r1 = YouTubeMusicRepository.searchYtMusic(moodQuery, limit = 35, cookie = cookie)
                val r2 = if (r1.size < 50) YouTubeMusicRepository.searchYtMusic("$moodQuery hits radio", limit = 35, cookie = cookie) else emptyList()
                (r1 + r2).distinctBy { it.id }.take(50)
            } else {
                // What fits the taste goes first; the queries by mood only fill it up.
                val own = com.lormusic.app.service.Suggestions.shelves.filter { it.kind != com.lormusic.app.service.Shelf.Kind.LIKE }.flatMap { it.songs }.distinctBy { it.id }.shuffled()
                if (own.size >= 30) own else (own + YouTubeMusicRepository.loadMyWaveTracks(seedSongs, YouTubeMusicRepository.WaveMood.FOR_YOU, cookie = cookie)).distinctBy { it.id }
            }
            ytMyWaveSongs.value = wave.take(50)
        }
    }

    fun searchYtMusic(query: String) {
        if (query.trim().equals("кириешки",true)) achievements.award(31)
        ytSearchJob?.cancel()
        val cookie = ytMusicCookie.value
        if (query.isBlank()) {
            ytSearchResults.value = emptyList()
            isSearchingYt.value = false
            return
        }
        ytSearchJob = viewModelScope.launch {
            delay(280)
            isSearchingYt.value = true
            val results = YouTubeMusicRepository.searchYtMusic(query, cookie = cookie)
            ytSearchResults.value = results
            isSearchingYt.value = false
        }
    }

    fun downloadYtSongWithTags(song: Song) {
        if (downloadingSongIds.value.contains(song.id)) return
        viewModelScope.launch {
            downloadingSongIds.value = downloadingSongIds.value + song.id
            downloadingSongs.value = downloadingSongs.value + (song.id to song)
            downloadProgress.value = downloadProgress.value + (song.id to 0f)
            val result = YouTubeMusicRepository.downloadTrackToPhoneWithTags(getApplication(), song) { frac ->
                downloadProgress.value = downloadProgress.value + (song.id to frac)
            }
            downloadingSongIds.value = downloadingSongIds.value - song.id
            downloadingSongs.value = downloadingSongs.value - song.id
            downloadProgress.value = downloadProgress.value - song.id

            if (result != null) {
                val (downloaded, override) = result
                val updatedOverrides = tagOverrides.value.toMutableMap()
                updatedOverrides[override.songId] = override
                prefs.saveTagOverrides(updatedOverrides)
                tagOverrides.value = updatedOverrides

                rawAllSongs = listOf(downloaded) + rawAllSongs.filterNot { it.id == downloaded.id }
                applyTagOverridesToState(updatedOverrides)
                localSongsCount.value = allSongs.value.count { it.isLocal }

                val updatedSaved = listOf(downloaded) + savedYtSongs.value.filterNot { it.id == song.id || it.id == downloaded.id }
                savedYtSongs.value = updatedSaved
                prefs.saveYtSongs(updatedSaved)
                if (autoTagFixEnabled.value) {
                    checkBrokenTracksForAutoTagFix()
                }
                statusMessage.value = when (effectiveAppLanguage) {
                    AppLanguage.EN -> "Track «${downloaded.title}» downloaded locally with tags and artwork!"
                    AppLanguage.UK -> "Трек «${downloaded.title}» завантажено локально з тегами та обкладинкою!"
                    AppLanguage.DE -> "„${downloaded.title}“ mit Tags und Cover auf dem Gerät gespeichert!"
                    AppLanguage.PL -> "Utwór «${downloaded.title}» pobrano lokalnie z tagami i okładką!"
                    else -> "Трек «${downloaded.title}» скачан локально со всеми тегами и обложкой!"
                }
            } else {
                statusMessage.value = when (effectiveAppLanguage) {
                    AppLanguage.EN -> "Failed to download track «${song.title}»"
                    AppLanguage.UK -> "Не вдалося завантажити трек «${song.title}»"
                    AppLanguage.DE -> "„${song.title}“ konnte nicht heruntergeladen werden"
                    AppLanguage.PL -> "Nie udało się pobrać utworu «${song.title}»"
                    else -> "Не удалось скачать трек «${song.title}»"
                }
            }
        }
    }

    fun downloadScSongWithTags(song: Song) {
        if (downloadingSongIds.value.contains(song.id)) return
        viewModelScope.launch {
            downloadingSongIds.value = downloadingSongIds.value + song.id
            downloadingSongs.value = downloadingSongs.value + (song.id to song)
            downloadProgress.value = downloadProgress.value + (song.id to 0f)
            val result = SoundCloudRepository.downloadTrackToPhoneWithTags(getApplication(), song) { frac ->
                downloadProgress.value = downloadProgress.value + (song.id to frac)
            }
            downloadingSongIds.value = downloadingSongIds.value - song.id
            downloadingSongs.value = downloadingSongs.value - song.id
            downloadProgress.value = downloadProgress.value - song.id

            if (result != null) {
                val (downloaded, override) = result
                val updatedOverrides = tagOverrides.value.toMutableMap()
                updatedOverrides[override.songId] = override
                prefs.saveTagOverrides(updatedOverrides)
                tagOverrides.value = updatedOverrides

                rawAllSongs = listOf(downloaded) + rawAllSongs.filterNot { it.id == downloaded.id }
                applyTagOverridesToState(updatedOverrides)
                localSongsCount.value = allSongs.value.count { it.isLocal }

                val updatedSaved = listOf(downloaded) + savedScSongs.value.filterNot { it.id == song.id || it.id == downloaded.id }
                savedScSongs.value = updatedSaved
                prefs.saveScSongs(updatedSaved)
                if (autoTagFixEnabled.value) {
                    checkBrokenTracksForAutoTagFix()
                }
                statusMessage.value = when (effectiveAppLanguage) {
                    AppLanguage.EN -> "Track «${downloaded.title}» downloaded locally from SoundCloud with tags and artwork!"
                    AppLanguage.UK -> "Трек «${downloaded.title}» завантажено локально з SoundCloud з тегами та обкладинкою!"
                    AppLanguage.DE -> "„${downloaded.title}“ von SoundCloud mit Tags und Cover gespeichert!"
                    AppLanguage.PL -> "Utwór «${downloaded.title}» pobrano z SoundCloud z tagami i okładką!"
                    else -> "Трек «${downloaded.title}» скачан локально из SoundCloud со всеми тегами и обложкой!"
                }
            } else {
                statusMessage.value = when (effectiveAppLanguage) {
                    AppLanguage.EN -> "Failed to download track «${song.title}» from SoundCloud"
                    AppLanguage.UK -> "Не вдалося завантажити трек «${song.title}» з SoundCloud"
                    AppLanguage.DE -> "„${song.title}“ konnte nicht von SoundCloud heruntergeladen werden"
                    AppLanguage.PL -> "Nie udało się pobrać utworu «${song.title}» z SoundCloud"
                    else -> "Не удалось скачать трек «${song.title}» из SoundCloud"
                }
            }
        }
    }

    fun signInWithCookie(cookie: String) {
        viewModelScope.launch {
            isLoadingYtFeed.value = true
            val syncData = YouTubeMusicRepository.syncAuthenticatedAccount(cookie)
            val profile = syncData.profile
            if (profile == null) {
                isLoadingYtFeed.value = false
                YouTubeMusicRepository.updateSessionMetadata(ytMusicCookie.value.orEmpty())
                statusMessage.value = com.lormusic.app.model.resolveStrings(appLanguage.value)
                    .betaText("authFailed")
                return@launch
            }
            ytMusicCookie.value = cookie
            prefs.saveYtMusicCookie(cookie)
            achievements.award(16)
            if (!soundCloudAuthToken.value.isNullOrBlank()) achievements.award(18)
            prefs.saveYtWebClientVersion(YouTubeMusicRepository.currentClientVersion)
            googleAccount.value = profile
            prefs.saveGoogleAccount(profile.displayName, profile.email, profile.avatarUrl)

            val unfavorited = prefs.getUnfavoritedSongIds()
            val filteredLiked = syncData.likedSongs.filterNot {
                unfavorited.contains(it.id) || unfavorited.contains(it.id.removePrefix("yt_"))
            }
            val newSaved = (syncData.historySongs + filteredLiked + savedYtSongs.value)
                .distinctBy { it.id }
                .take(120)
            savedYtSongs.value = newSaved
            prefs.saveYtSongs(newSaved)

            if (syncData.historySongs.isNotEmpty()) {
                syncData.historySongs.take(20).reversed().forEach { s ->
                    prefs.addRecentlyPlayedId(s.id)
                }
                recentlyPlayedIds.value = prefs.getRecentlyPlayedIds()
            }

            if (filteredLiked.isNotEmpty()) {
                val updatedFavs = ytFavoriteIds.value.toMutableSet()
                filteredLiked.forEach { updatedFavs.add(it.id) }
                ytFavoriteIds.value = updatedFavs
                prefs.saveYtFavoriteIds(updatedFavs)
            }

            if (syncData.homeRecommendations.isNotEmpty() || syncData.likedSongs.isNotEmpty()) {
                val recs = syncData.homeRecommendations.ifEmpty { syncData.likedSongs }
                val radioPool = (syncData.likedSongs + syncData.homeRecommendations).distinctBy { it.id }
                ytRecommendations.value = recs
                ytRadioMixes.value = mixesOf(recs, radioPool)
                ytMyWaveSongs.value = radioPool.shuffled()
            } else {
                isLoadingYtFeed.value = false
                refreshYtHomeFeed()
            }
            isLoadingYtFeed.value = false
            rebuildPlaylists(allSongs.value)
        }
    }

    fun signOutGoogle() {
        googleAccount.value = null
        ytMusicCookie.value = null
        ytRecommendations.value = emptyList()
        ytRadioMixes.value = emptyList()
        ytMyWaveSongs.value = emptyList()
        ytSearchResults.value = emptyList()
        savedYtSongs.value = emptyList()
        prefs.saveGoogleAccount(null, null, null)
        prefs.saveYtMusicCookie(null)
        prefs.saveYtSongs(emptyList())
        try {
            android.webkit.CookieManager.getInstance().removeAllCookies(null)
        } catch (_: Exception) {
        }
        statusMessage.value = when (effectiveAppLanguage) {
            AppLanguage.EN -> "Signed out of Google / YouTube Music"
            AppLanguage.UK -> "Ви вийшли з облікового запису Google / YouTube Music"
            AppLanguage.DE -> "Von Google / YouTube Music abgemeldet"
            AppLanguage.PL -> "Wylogowano z Google / YouTube Music"
            else -> "Вы вышли из аккаунта Google / YouTube Music"
        }
    }

    fun syncGoogleLibrary() {
        var cookie = ytMusicCookie.value
        if (cookie.isNullOrBlank() || !YouTubeMusicRepository.hasValidAuthCookie(cookie)) {
            val cmCookie = runCatching {
                val cm = android.webkit.CookieManager.getInstance()
                listOf(
                    "https://music.youtube.com",
                    "https://www.youtube.com",
                    "https://youtube.com",
                    "https://accounts.google.com"
                ).mapNotNull { runCatching { cm.getCookie(it) }.getOrNull() }
                    .flatMap { it.split(";") }
                    .map { it.trim() }
                    .filter { it.isNotEmpty() }
                    .distinct()
                    .joinToString("; ")
            }.getOrNull()
            if (!cmCookie.isNullOrBlank() && YouTubeMusicRepository.hasValidAuthCookie(cmCookie)) {
                cookie = cmCookie
                ytMusicCookie.value = cmCookie
                prefs.saveYtMusicCookie(cmCookie)
            }
        }
        if (!cookie.isNullOrBlank() && YouTubeMusicRepository.hasValidAuthCookie(cookie)) {
            signInWithCookie(cookie)
        } else {
            refreshYtHomeFeed()
            refreshYtMyWave(null)
        }
    }

    fun loadLyricsFor(song: Song) {
        lyricsJob?.cancel()
        lyricsJob = viewModelScope.launch {
            isLoadingLyrics.value = true
            currentLyrics.value = emptyList()
            if (com.lormusic.app.service.Breaks.isOne(song.id)) { isLoadingLyrics.value = false; return@launch }
            val lines = LyricsRepository.getLyricsForSong(getApplication(), song)
            currentLyrics.value = lines
            isLoadingLyrics.value = false
            withContext(Dispatchers.Default) { com.lormusic.app.data.Explicit.hear(song.id, lines.asSequence().map { it.content }) }
        }
    }

    /** Asked for when the lyrics are on the screen: looking for the words takes a while and some battery. */
    fun timeWordsOf(song: Song) {
        val lines = currentLyrics.value
        if (!com.lormusic.app.data.LyricWords.wants(lines)) return
        // It can take as long as the song. What was begun is finished and kept, or a slow phone would never get to the end of any song.
        if (wordsJob?.isActive == true) { wordsNext = song; return }
        val item = (0 until exoPlayer.mediaItemCount).map { exoPlayer.getMediaItemAt(it) }.firstOrNull { it.mediaId == song.id } ?: return
        wordsJob = viewModelScope.launch {
            val timed = com.lormusic.app.data.LyricWords.time(getApplication(), song, item, lines)
            // Another song or a translation may have come meanwhile.
            if (timed != null && currentLyrics.value === lines) currentLyrics.value = timed
            val next = wordsNext; wordsNext = null; wordsJob = null
            if (next != null && next.id == currentSong.value?.id) timeWordsOf(next)
        }
    }

    fun translateCurrentLyrics(targetLang: String) {
        val current = currentLyrics.value
        if (current.isEmpty()) return
        viewModelScope.launch(Dispatchers.IO) {
            val hasTrans = current.any { it.isTranslation }
            if (hasTrans) {
                currentLyrics.value = current.filter { !it.isTranslation }
                return@launch
            }
            val translated = LyricsRepository.translateLyricLines(current, targetLang)
            currentLyrics.value = translated
        }
    }

    fun rescanLocalMusic() {
        if (isScanningLocal.value) return
        viewModelScope.launch {
            isScanningLocal.value = true
            val context = getApplication<Application>()
            val readyDemos = rawAllSongs.filter { !it.isLocal }.ifEmpty {
                withContext(Dispatchers.IO) {
                    DemoSynthGenerator.ensureDemoTracksReady(context, SampleData.songs)
                }
            }
            val scannedLocal = withContext(Dispatchers.IO) {
                LocalMusicScanner.scanDeviceMusic(context)
            }
            if (scannedLocal.size >= 1000) achievements.award(11)
            localSongsCount.value = scannedLocal.size
            val combinedRaw = withContext(Dispatchers.Default) {
                val comparator = AlphaNumericComparator()
                (scannedLocal + readyDemos).sortedWith { a, b -> comparator.compare(a.title, b.title) }
            }
            rawAllSongs = combinedRaw
            applyTagOverridesToState(tagOverrides.value)
            isScanningLocal.value = false
            if (autoTagFixEnabled.value) {
                checkBrokenTracksForAutoTagFix()
            }
            statusMessage.value = when (effectiveAppLanguage) {
                AppLanguage.EN -> if (scannedLocal.isEmpty()) "No local audio files found on device" else "Found local tracks: ${scannedLocal.size}"
                AppLanguage.UK -> if (scannedLocal.isEmpty()) "Локальні аудіофайли не знайдено на пристрої" else "Знайдено локальних треків: ${scannedLocal.size}"
                AppLanguage.DE -> if (scannedLocal.isEmpty()) "Keine lokalen Audiodateien gefunden" else "Lokale Titel gefunden: ${scannedLocal.size}"
                AppLanguage.PL -> if (scannedLocal.isEmpty()) "Nie znaleziono lokalnych plików audio na urządzeniu" else "Znaleziono lokalnych utworów: ${scannedLocal.size}"
                else -> if (scannedLocal.isEmpty()) "Локальные аудиофайлы не найдены на устройстве" else "Найдено локальных треков: ${scannedLocal.size}"
            }
        }
    }

    private fun rebuildPlaylists(songsPool: List<Song>) {
        val songMap = (songsPool + savedYtSongs.value + savedScSongs.value).associateBy { it.id }
        val saved = prefs.getCustomPlaylists()
        if (saved == null) {
            val initial = SampleData.playlists.map { pl ->
                pl.copy(songs = pl.songs.map { s -> songMap[s.id] ?: s })
            }
            customPlaylists.value = initial
            persistPlaylists(initial)
        } else {
            customPlaylists.value = saved.map { sp ->
                Playlist(
                    id = sp.id,
                    name = sp.name,
                    songs = sp.songIds.mapNotNull { songMap[it] },
                    coverColorSeed = sp.coverColorSeed,
                    isUnified = sp.isUnified
                )
            }
        }
    }

    private fun persistPlaylists(playlists: List<Playlist>) {
        if (playlists.any { p -> p.songs.any { it.isRemoteSc } && p.songs.any { it.isRemoteYt } }) achievements.award(20)
        prefs.saveCustomPlaylists(
            playlists.map { pl ->
                StoredPlaylistData(
                    id = pl.id,
                    name = pl.name,
                    songIds = pl.songs.map { it.id },
                    coverColorSeed = pl.coverColorSeed,
                    isUnified = pl.isUnified
                )
            }
        )
    }

    fun getAllPlaylistsWithFavorites(): List<Playlist> {
        val pool = (allSongs.value + savedYtSongs.value + savedScSongs.value + queue.value + listOfNotNull(currentSong.value)).distinctBy { it.id }
        val strings = resolveStrings(appLanguage.value)
        val favSongs = pool.filter { localFavoriteIds.value.contains(it.id) }
        val favPlaylist = Playlist(
            id = "sys_favorites",
            name = strings.favorites,
            songs = favSongs,
            coverColorSeed = 777,
            isSystem = true,
            isUnified = false
        )
        val unifiedFavSongs = pool.filter {
            unifiedFavoriteIds.value.contains(it.id)
        }
        val unifiedFavPlaylist = Playlist(
            id = "sys_unified_favorites",
            name = strings.unifiedFavorites,
            songs = unifiedFavSongs,
            coverColorSeed = 888,
            isSystem = true,
            isUnified = true
        )
        return listOf(favPlaylist, unifiedFavPlaylist) + customPlaylists.value
    }

    fun hiddenTracksPlaylist(): Playlist? {
        val ids = hiddenSongIds.value
        if (ids.isEmpty()) return null
        val tracks = (allSongs.value + savedYtSongs.value + savedScSongs.value +
            customPlaylists.value.flatMap { it.songs } + queue.value +
            listOfNotNull(currentSong.value) + hiddenRemoteTracks.value)
            .filter { it.id in ids }
            .distinctBy { it.id }
        return Playlist(
            id = com.lormusic.app.model.HIDDEN_TRACKS_PLAYLIST_ID,
            name = resolveStrings(appLanguage.value).hiddenTracksPlaylist,
            songs = tracks,
            isSystem = true,
        )
    }

    fun isFavorite(songId: String): Boolean {
        return when {
            songId.startsWith("yt_") -> ytFavoriteIds.value.contains(songId)
            songId.startsWith("sc_") -> scFavoriteIds.value.contains(songId)
            else -> localFavoriteIds.value.contains(songId)
        }
    }

    fun setSongHidden(song: Song, nowHidden: Boolean) {
        val hidden = hiddenSongIds.value
        if (nowHidden == hidden.contains(song.id)) return
        val updated = if (nowHidden) hidden + song.id else hidden - song.id
        val remoteTracks = hiddenRemoteTracks.value.filter { it.id in updated && it.id != song.id }
        val nextRemoteTracks = if (nowHidden && !song.isLocal) remoteTracks + song else remoteTracks
        hiddenSongIds.value = updated
        hiddenRemoteTracks.value = nextRemoteTracks
        prefs.saveHiddenTracks(updated, nextRemoteTracks)

        if (nowHidden && selectedFilter.value != LibraryFilter.HIDDEN) {
            val idxInQueue = queue.value.indexOfFirst { it.id == song.id }
            if (idxInQueue >= 0 && currentSong.value?.id != song.id) {
                removeQueueItemAt(idxInQueue)
            }
        }

        statusMessage.value = if (nowHidden) {
            when (effectiveAppLanguage) {
                AppLanguage.EN -> "Track «${song.title}» hidden from stream"
                AppLanguage.UK -> "Трек «${song.title}» приховано з потоку"
                AppLanguage.DE -> "„${song.title}“ aus dem Stream ausgeblendet"
                AppLanguage.PL -> "Utwór «${song.title}» ukryto ze strumienia"
                else -> "Трек «${song.title}» скрыт из потока"
            }
        } else {
            when (effectiveAppLanguage) {
                AppLanguage.EN -> "Track «${song.title}» restored to stream"
                AppLanguage.UK -> "Трек «${song.title}» повернено до потоку"
                AppLanguage.DE -> "„${song.title}“ wieder im Stream eingeblendet"
                AppLanguage.PL -> "Utwór «${song.title}» przywrócono do strumienia"
                else -> "Трек «${song.title}» возвращён в основной поток"
            }
        }
    }

    fun deleteSongFromDevice(song: Song, onNeedIntentSender: (IntentSender) -> Unit) {
        val context = getApplication<Application>()
        viewModelScope.launch {
            try {
                var deleted = false
                if (!song.filePath.isNullOrBlank()) {
                    val file = File(song.filePath)
                    if (file.exists() && file.delete()) {
                        deleted = true
                    }
                }
                if (song.uri.startsWith("content://")) {
                    val uri = Uri.parse(song.uri)
                    val rows = withContext(Dispatchers.IO) {
                        context.contentResolver.delete(uri, null, null)
                    }
                    if (rows > 0) {
                        deleted = true
                    }
                } else if (song.uri.startsWith("file://")) {
                    val path = Uri.parse(song.uri).path
                    if (!path.isNullOrBlank() && File(path).delete()) {
                        deleted = true
                    }
                }

                if (deleted) {
                    finalizeSongDeletionFromState(song)
                } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && song.uri.startsWith("content://")) {
                    pendingDeleteSong = song
                    val pi = MediaStore.createDeleteRequest(
                        context.contentResolver,
                        listOf(Uri.parse(song.uri))
                    )
                    onNeedIntentSender(pi.intentSender)
                } else {
                    finalizeSongDeletionFromState(song)
                }
            } catch (secEx: SecurityException) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && song.uri.startsWith("content://")) {
                    runCatching {
                        pendingDeleteSong = song
                        val pi = MediaStore.createDeleteRequest(
                            context.contentResolver,
                            listOf(Uri.parse(song.uri))
                        )
                        onNeedIntentSender(pi.intentSender)
                    }.onFailure {
                        statusMessage.value = when (effectiveAppLanguage) {
                            AppLanguage.EN -> "Failed to request file deletion"
                            AppLanguage.UK -> "Не вдалося запросити видалення файлу"
                            AppLanguage.DE -> "Dateilöschung konnte nicht angefordert werden"
                            AppLanguage.PL -> "Nie udało się zażądać usunięcia pliku"
                            else -> "Не удалось запросить удаление файла"
                        }
                    }
                } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && secEx is RecoverableSecurityException) {
                    pendingDeleteSong = song
                    onNeedIntentSender(secEx.userAction.actionIntent.intentSender)
                } else {
                    statusMessage.value = when (effectiveAppLanguage) {
                        AppLanguage.EN -> "Permission denied to delete file"
                        AppLanguage.UK -> "Немає прав для видалення файлу з пристрою"
                        AppLanguage.DE -> "Keine Berechtigung zum Löschen der Datei"
                        AppLanguage.PL -> "Brak uprawnień do usunięcia pliku"
                        else -> "Нет прав для удаления файла с устройства"
                    }
                }
            } catch (_: Exception) {
                statusMessage.value = when (effectiveAppLanguage) {
                    AppLanguage.EN -> "Error deleting file from device"
                    AppLanguage.UK -> "Помилка при видаленні файлу з пристрою"
                    AppLanguage.DE -> "Fehler beim Löschen der Datei vom Gerät"
                    AppLanguage.PL -> "Błąd podczas usuwania pliku z urządzenia"
                    else -> "Ошибка при удалении файла с устройства"
                }
            }
        }
    }

    fun onDeviceDeletePermissionResult(granted: Boolean) {
        val song = pendingDeleteSong ?: return
        pendingDeleteSong = null
        if (granted) {
            finalizeSongDeletionFromState(song)
        } else {
            statusMessage.value = when (effectiveAppLanguage) {
                AppLanguage.EN -> "File deletion cancelled"
                AppLanguage.UK -> "Видалення файлу скасовано"
                AppLanguage.DE -> "Dateilöschung abgebrochen"
                AppLanguage.PL -> "Anulowano usuwanie pliku"
                else -> "Удаление файла отменено"
            }
        }
    }

    private fun finalizeSongDeletionFromState(song: Song) {
        rawAllSongs = rawAllSongs.filterNot { it.id == song.id }
        allSongs.value = allSongs.value.filterNot { it.id == song.id }
        localSongsCount.value = allSongs.value.count { it.isLocal }

        val qIdx = queue.value.indexOfFirst { it.id == song.id }
        if (qIdx >= 0) {
            removeQueueItemAt(qIdx)
        }
        if (currentSong.value?.id == song.id) {
            currentSong.value = queue.value.firstOrNull() ?: allSongs.value.firstOrNull()
        }
        rebuildPlaylists(allSongs.value)
        statusMessage.value = when (effectiveAppLanguage) {
            AppLanguage.EN -> "Track «${song.title}» deleted from device"
            AppLanguage.UK -> "Трек «${song.title}» видалено з пристрою"
            AppLanguage.DE -> "„${song.title}“ vom Gerät gelöscht"
            AppLanguage.PL -> "Utwór «${song.title}» usunięto z urządzenia"
            else -> "Трек «${song.title}» удалён с устройства"
        }
    }

    fun toggleFavorite(song: Song) {
        val isYt = song.isRemoteYt || song.id.startsWith("yt_")
        val isSc = song.isRemoteSc || song.id.startsWith("sc_")
        val currentFavs = when {
            isYt -> ytFavoriteIds.value
            isSc -> scFavoriteIds.value
            else -> localFavoriteIds.value
        }
        val updated = currentFavs.toMutableSet()
        val cookie = ytMusicCookie.value
        val added = if (updated.contains(song.id)) {
            updated.remove(song.id)
            prefs.addUnfavoritedSongId(song.id)
            if (isYt) {
                prefs.addUnfavoritedSongId(song.id.removePrefix("yt_"))
                if (!cookie.isNullOrBlank()) {
                    viewModelScope.launch(Dispatchers.IO) {
                        YouTubeMusicRepository.removeLikeFromYtMusic(song.id, cookie)
                    }
                }
            } else if (isSc) {
                soundCloudLikes.value = soundCloudLikes.value.filterNot { it.id == song.id }
            }
            false
        } else {
            updated.add(song.id)
            achievements.favorite(song.id)
            prefs.removeUnfavoritedSongId(song.id)
            if (isYt) {
                prefs.removeUnfavoritedSongId(song.id.removePrefix("yt_"))
                if (!cookie.isNullOrBlank()) {
                    viewModelScope.launch(Dispatchers.IO) {
                        YouTubeMusicRepository.likeYtMusicVideo(song.id, cookie)
                    }
                }
                val saved = (listOf(song) + savedYtSongs.value).distinctBy { it.id }
                savedYtSongs.value = saved
                prefs.saveYtSongs(saved)
            } else if (isSc) {
                val saved = (listOf(song) + savedScSongs.value).distinctBy { it.id }
                savedScSongs.value = saved
                prefs.saveScSongs(saved)
                soundCloudLikes.value = (listOf(song) + soundCloudLikes.value).distinctBy { it.id }
            }
            true
        }
        when {
            isYt -> {
                ytFavoriteIds.value = updated
                prefs.saveYtFavoriteIds(updated)
            }
            isSc -> {
                scFavoriteIds.value = updated
                prefs.saveScFavoriteIds(updated)
            }
            else -> {
                localFavoriteIds.value = updated
                favoriteIds.value = updated
                prefs.saveLocalFavoriteIds(updated)
            }
        }
        statusMessage.value = when (effectiveAppLanguage) {
            AppLanguage.EN -> if (added) "Added to Favorites" else "Removed from Favorites"
            AppLanguage.UK -> if (added) "Додано до Улюбленого" else "Вилучено з Улюбленого"
            AppLanguage.DE -> if (added) "Zu Favoriten hinzugefügt" else "Aus Favoriten entfernt"
            AppLanguage.PL -> if (added) "Dodano do Ulubionych" else "Usunięto z Ulubionych"
            else -> if (added) "Добавлено в «Мне нравится»" else "Удалено из «Мне нравится»"
        }
    }

    fun createPlaylist(name: String, initialSongs: List<Song> = emptyList(), isUnified: Boolean = false) {
        val cleanName = name.trim()
        if (cleanName.isEmpty()) return
        val ytTracks = initialSongs.filter { it.isRemoteYt || it.id.startsWith("yt_") }
        val scTracks = initialSongs.filter { it.isRemoteSc || it.id.startsWith("sc_") }
        if (ytTracks.isNotEmpty()) {
            savedYtSongs.value = (ytTracks + savedYtSongs.value).distinctBy { it.id }
            prefs.saveYtSongs(savedYtSongs.value)
        }
        if (scTracks.isNotEmpty()) {
            savedScSongs.value = (scTracks + savedScSongs.value).distinctBy { it.id }
            prefs.saveScSongs(savedScSongs.value)
        }
        val newPlaylist = Playlist(
            id = if (isUnified) "pl_uni_${System.currentTimeMillis()}" else "pl_${System.currentTimeMillis()}",
            name = cleanName,
            songs = initialSongs,
            coverColorSeed = cleanName.hashCode(),
            isUnified = isUnified
        )
        achievements.award(12)
        achievements.count("playlists",5,13)
        val updated = customPlaylists.value + newPlaylist
        customPlaylists.value = updated
        persistPlaylists(updated)
        statusMessage.value = when (effectiveAppLanguage) {
            AppLanguage.EN -> "${if (isUnified) "Unified playlist" else "Playlist"} «$cleanName» created"
            AppLanguage.UK -> "${if (isUnified) "Спільний плейліст" else "Плейліст"} «$cleanName» створено"
            AppLanguage.DE -> "${if (isUnified) "Gemeinsame Playlist" else "Playlist"} „$cleanName“ erstellt"
            AppLanguage.PL -> "${if (isUnified) "Wspólna playlista" else "Playlista"} «$cleanName» utworzona"
            else -> "${if (isUnified) "Общий плейлист" else "Плейлист"} «$cleanName» создан"
        }
    }

    fun deletePlaylist(playlistId: String) {
        val updated = customPlaylists.value.filterNot { it.id == playlistId }
        customPlaylists.value = updated
        persistPlaylists(updated)
        statusMessage.value = when (effectiveAppLanguage) {
            AppLanguage.EN -> "Playlist deleted"
            AppLanguage.UK -> "Плейліст видалено"
            AppLanguage.DE -> "Playlist gelöscht"
            AppLanguage.PL -> "Playlista usunięta"
            else -> "Плейлист удалён"
        }
    }

    fun addSongToPlaylist(playlistId: String, song: Song) {
        if (playlistId == "sys_unified_favorites") {
            val current = unifiedFavoriteIds.value.toMutableSet()
            if (current.contains(song.id)) {
                current.remove(song.id)
                unifiedFavoriteIds.value = current
                prefs.saveUnifiedFavoriteIds(current)
                statusMessage.value = when (effectiveAppLanguage) {
                    AppLanguage.EN -> "Removed from Unified Favorites"
                    AppLanguage.UK -> "Вилучено із загального обраного"
                    AppLanguage.DE -> "Aus gemeinsamen Favoriten entfernt"
                    AppLanguage.PL -> "Usunięto ze wspólnych ulubionych"
                    else -> "Удалено из общего избранного"
                }
            } else {
                current.add(song.id)
                unifiedFavoriteIds.value = current
                prefs.saveUnifiedFavoriteIds(current)
                if (song.isRemoteYt || song.id.startsWith("yt_")) {
                    val saved = (listOf(song) + savedYtSongs.value).distinctBy { it.id }
                    savedYtSongs.value = saved
                    prefs.saveYtSongs(saved)
                } else if (song.isRemoteSc || song.id.startsWith("sc_")) {
                    val saved = (listOf(song) + savedScSongs.value).distinctBy { it.id }
                    savedScSongs.value = saved
                    prefs.saveScSongs(saved)
                }
                statusMessage.value = when (effectiveAppLanguage) {
                    AppLanguage.EN -> "Added to Unified Favorites"
                    AppLanguage.UK -> "Додано до загального обраного"
                    AppLanguage.DE -> "Zu gemeinsamen Favoriten hinzugefügt"
                    AppLanguage.PL -> "Dodano do wspólnych ulubionych"
                    else -> "Добавлено в общее избранное"
                }
            }
            return
        }
        if (playlistId == "sys_favorites") {
            if (!isFavorite(song.id)) toggleFavorite(song)
            return
        }
        if (song.isRemoteYt || song.id.startsWith("yt_")) {
            val saved = (listOf(song) + savedYtSongs.value).distinctBy { it.id }
            savedYtSongs.value = saved
            prefs.saveYtSongs(saved)
        } else if (song.isRemoteSc || song.id.startsWith("sc_")) {
            val saved = (listOf(song) + savedScSongs.value).distinctBy { it.id }
            savedScSongs.value = saved
            prefs.saveScSongs(saved)
        }
        val updated = customPlaylists.value.map { pl ->
            if (pl.id == playlistId) {
                if (pl.songs.any { it.id == song.id }) {
                    statusMessage.value = when (effectiveAppLanguage) {
                        AppLanguage.EN -> "Track is already in playlist «${pl.name}»"
                        AppLanguage.UK -> "Трек уже є в плейлісті «${pl.name}»"
                        AppLanguage.DE -> "Der Titel ist bereits in der Playlist „${pl.name}“"
                        AppLanguage.PL -> "Utwór jest już na playliście «${pl.name}»"
                        else -> "Трек уже есть в плейлисте «${pl.name}»"
                    }
                    pl
                } else {
                    statusMessage.value = when (effectiveAppLanguage) {
                        AppLanguage.EN -> "Added to «${pl.name}»"
                        AppLanguage.UK -> "Додано до «${pl.name}»"
                        AppLanguage.DE -> "Zu „${pl.name}“ hinzugefügt"
                        AppLanguage.PL -> "Dodano do «${pl.name}»"
                        else -> "Добавлено в «${pl.name}»"
                    }
                    pl.copy(songs = pl.songs + song)
                }
            } else pl
        }
        customPlaylists.value = updated
        persistPlaylists(updated)
    }

    fun loadSoundCloudCharts() {
        viewModelScope.launch {
            isLoadingSoundCloud.value = true
            val charts = SoundCloudRepository.fetchCharts(30)
            soundCloudCharts.value = charts
            if (!soundCloudAuthToken.value.isNullOrBlank()) {
                soundCloudLikes.value = SoundCloudRepository.fetchUserLikes(30)
            }
            isLoadingSoundCloud.value = false
        }
    }

    fun searchSoundCloud(query: String) {
        if (query.trim().equals("кириешки",true)) achievements.award(31)
        scSearchJob?.cancel()
        if (query.isBlank()) {
            soundCloudSearchResults.value = emptyList()
            isSearchingSoundCloud.value = false
            return
        }
        scSearchJob = viewModelScope.launch {
            isSearchingSoundCloud.value = true
            val results = SoundCloudRepository.searchSoundCloud(query, limit = 30)
            soundCloudSearchResults.value = results
            isSearchingSoundCloud.value = false
        }
    }

    fun onSoundCloudAuthSuccess(token: String) {
        val clean = SoundCloudRepository.cleanToken(token)
        if (clean.isBlank() || clean == "guest") return
        viewModelScope.launch {
            soundCloudAuthToken.value = clean
            prefs.saveScAuthToken(clean)
            SoundCloudRepository.currentAuthToken = clean
            var profile = SoundCloudRepository.fetchUserProfile(clean)
            if (profile == null) {
                kotlinx.coroutines.delay(600)
                profile = SoundCloudRepository.fetchUserProfile(clean)
            }
            val finalProfile = profile ?: SoundCloudUserProfile(username = "SoundCloud User", avatarUrl = null)
            soundCloudProfile.value = finalProfile
            if (profile != null) { achievements.award(17); if (googleAccount.value != null) achievements.award(18) }
            prefs.saveScProfile(finalProfile)
            soundCloudLikes.value = SoundCloudRepository.fetchUserLikes(40)
            loadSoundCloudCharts()
            statusMessage.value = when (effectiveAppLanguage) {
                AppLanguage.EN -> "Signed in to SoundCloud as ${finalProfile.username}"
                AppLanguage.UK -> "Успішний вхід у SoundCloud як ${finalProfile.username}"
                AppLanguage.DE -> "Bei SoundCloud als ${finalProfile.username} angemeldet"
                AppLanguage.PL -> "Zalogowano do SoundCloud jako ${finalProfile.username}"
                else -> "Вы успешно вошли в SoundCloud как ${finalProfile.username}"
            }
        }
    }

    fun signOutSoundCloud() {
        soundCloudAuthToken.value = null
        soundCloudProfile.value = null
        soundCloudLikes.value = emptyList()
        soundCloudCharts.value = emptyList()
        soundCloudSearchResults.value = emptyList()
        prefs.saveScAuthToken(null)
        prefs.saveScProfile(null)
        SoundCloudRepository.currentAuthToken = null
        SoundCloudRepository.currentProfile = null
        runCatching {
            android.webkit.CookieManager.getInstance().removeAllCookies(null)
            android.webkit.CookieManager.getInstance().flush()
        }
        statusMessage.value = when (effectiveAppLanguage) {
            AppLanguage.EN -> "Signed out of SoundCloud"
            AppLanguage.UK -> "Ви вийшли з SoundCloud"
            AppLanguage.DE -> "Von SoundCloud abgemeldet"
            AppLanguage.PL -> "Wylogowano z SoundCloud"
            else -> "Вы вышли из SoundCloud"
        }
    }

    fun addSongsToPlaylist(playlistId: String, songs: List<Song>) {
        if (songs.isEmpty()) return
        if (playlistId == "sys_favorites") {
            songs.forEach { if (!isFavorite(it.id)) toggleFavorite(it) }
            return
        }
        val ytTracks = songs.filter { it.isRemoteYt || it.id.startsWith("yt_") }
        if (ytTracks.isNotEmpty()) {
            val saved = (ytTracks + savedYtSongs.value).distinctBy { it.id }
            savedYtSongs.value = saved
            prefs.saveYtSongs(saved)
        }
        val updated = customPlaylists.value.map { pl ->
            if (pl.id == playlistId) {
                val existingIds = pl.songs.map { it.id }.toSet()
                val newSongs = songs.filterNot { existingIds.contains(it.id) }
                statusMessage.value = when (effectiveAppLanguage) {
                    AppLanguage.EN -> "Added ${newSongs.size} tracks to «${pl.name}»"
                    AppLanguage.UK -> "Додано ${newSongs.size} треків до «${pl.name}»"
                    AppLanguage.DE -> "${newSongs.size} Titel zu „${pl.name}“ hinzugefügt"
                    AppLanguage.PL -> "Dodano ${newSongs.size} utworów do «${pl.name}»"
                    else -> "Добавлено треков: ${newSongs.size} в «${pl.name}»"
                }
                pl.copy(songs = pl.songs + newSongs)
            } else pl
        }
        customPlaylists.value = updated
        persistPlaylists(updated)
    }

    fun removeSongFromPlaylist(playlistId: String, songId: String) {
        if (playlistId == "sys_unified_favorites") {
            val current = unifiedFavoriteIds.value.toMutableSet()
            current.remove(songId)
            unifiedFavoriteIds.value = current
            prefs.saveUnifiedFavoriteIds(current)
            return
        }
        if (playlistId == "sys_favorites") {
            (allSongs.value + savedYtSongs.value + savedScSongs.value).find { it.id == songId }?.let { toggleFavorite(it) }
            return
        }
        val updated = customPlaylists.value.map { pl ->
            if (pl.id == playlistId) {
                pl.copy(songs = pl.songs.filterNot { it.id == songId })
            } else pl
        }
        customPlaylists.value = updated
        persistPlaylists(updated)
    }

    fun removeQueueItemAt(index: Int) {
        val q = queue.value.toMutableList()
        if (index !in q.indices) return
        q.removeAt(index)
        queue.value = q
        if (index < exoPlayer.mediaItemCount) {
            exoPlayer.removeMediaItem(index)
        }
    }

    fun setQueueAndPlay(songs: List<Song>, startIndex: Int, shuffle: Boolean = false, context: PlaybackContext? = null) {
        if (songs.isEmpty()) return
        com.lormusic.app.service.ExternalPlaybackSession.end(exoPlayer)
        // Something else than the radio was chosen.
        com.lormusic.app.service.RadioStation.stop()
        currentPlaybackContext.value = context
        shuffleOn.value = shuffle
        exoPlayer.shuffleModeEnabled = false

        val effectiveQueue = if (shuffle) {
            val clicked = songs.getOrNull(startIndex) ?: songs.first()
            val remaining = songs.filter { it.id != clicked.id }.shuffled()
            listOf(clicked) + remaining
        } else songs
        val targetIdx = if (shuffle) 0 else startIndex.coerceIn(0, effectiveQueue.lastIndex)

        queue.value = effectiveQueue
        com.lormusic.app.service.PlayerMemory.know(effectiveQueue)
        com.lormusic.app.service.PlayerMemory.know(context, shuffle)
        com.lormusic.app.service.SharedPlayerHolder.chosen.clear()
        val targetSong = effectiveQueue[targetIdx]
        currentSong.value = targetSong
        durationMs.value = targetSong.durationMs
        positionMs.value = 0L
        if (!com.lormusic.app.service.Breaks.isOne(targetSong.id)) prefs.saveLastPlayedSongId(targetSong.id)
        recordRecentlyPlayed(targetSong)
        recordSongPlay(targetSong)
        loadLyricsFor(targetSong)
        followSong(targetSong)

        startPlaybackServiceIfNeeded()

        val mediaItems = effectiveQueue.map { it.toMediaItem() }
        exoPlayer.setMediaItems(mediaItems, targetIdx, 0L)
        exoPlayer.prepare()
        exoPlayer.play()
        isPlaying.value = true
    }

    val isRadioStarting = mutableStateOf(false)

    private var samplers: kotlinx.coroutines.Job? = null

    private fun ownRadioSongs(): List<Song> { val hidden = hiddenSongIds.value; return allSongs.value.filter { it.isLocal && it.id !in hidden && it.durationMs in 60_000L..900_000L } }

    /** Makes the samplers with which the radio begins: whoever looks at its tab may want to turn it on. */
    fun prepareRadio() {
        if (samplers?.isActive == true || com.lormusic.app.service.RadioStation.on || isRadioStarting.value) return
        samplers = viewModelScope.launch {
            val app = getApplication<Application>()
            kotlinx.coroutines.delay(1500)
            val songs = ownRadioSongs(); if (songs.size < 3) return@launch
            val plays = withContext(Dispatchers.IO) { prefs.getSongPlayCounts() }
            val list = com.lormusic.app.service.RadioDirector(app).order(songs, plays, com.lormusic.app.service.Recommended.loved, setOfNotNull(currentSong.value?.id))
            var ready = false
            try { ready = com.lormusic.app.service.SamplerShelf.fill(app, list, done = { com.lormusic.app.service.RadioStation.samplers = it.coerceAtMost(.98f) }) }
            finally { com.lormusic.app.service.RadioStation.samplers = if (ready) 1f else null }
        }
    }

    /** Радио Акежана plays the songs on the phone; when there are too few of them also the saved ones, and what is recommended. */
    fun startRadio() {
        if (isRadioStarting.value) return
        val hidden = hiddenSongIds.value
        fun fits(song: Song) = song.id !in hidden && song.durationMs in 60_000L..900_000L
        val own = ownRadioSongs()
        val songs = (if (own.size >= 8) own else own + (savedYtSongs.value + savedScSongs.value).filter(::fits)).distinctBy { it.id }
        if (songs.size >= 3) { playRadio(songs); return }
        isRadioStarting.value = true
        viewModelScope.launch {
            val more = runCatching { com.lormusic.app.data.YouTubeMusicRepository.loadMyWaveTracks(songs, com.lormusic.app.data.YouTubeMusicRepository.WaveMood.FOR_YOU) }.getOrDefault(emptyList()).filter(::fits)
            isRadioStarting.value = false
            if (songs.size + more.size >= 2) playRadio((songs + more).distinctBy { it.id })
            else statusMessage.value = when (effectiveAppLanguage) {
                AppLanguage.EN -> "The radio needs songs on the phone or the internet"
                AppLanguage.UK -> "Радіо потрібні треки на телефоні або інтернет"
                AppLanguage.DE -> "Das Radio braucht Titel auf dem Handy oder Internet"
                AppLanguage.PL -> "Radio potrzebuje utworów w telefonie albo internetu"
                AppLanguage.KK -> "Радиоға телефондағы тректер немесе интернет керек"
                else -> "Радио нужны треки на телефоне или интернет"
            }
        }
    }

    private fun playRadio(songs: List<Song>) {
        isRadioStarting.value = true
        viewModelScope.launch {
            val app = getApplication<Application>()
            // What is played most and what is loved comes more often; Lorraine goes through the list again when she is connected.
            val plays = withContext(Dispatchers.IO) { prefs.getSongPlayCounts() }
            val list = com.lormusic.app.service.RadioDirector(app).order(songs, plays, com.lormusic.app.service.Recommended.loved, setOfNotNull(currentSong.value?.id)).take(41)
            // Samplers which lie ready are heard first, and the songs in them come in their order; else somebody says hello.
            if ((com.lormusic.app.service.RadioStation.samplers ?: 0f) in .85f.. .99f) kotlinx.coroutines.withTimeoutOrNull(12_000) { samplers?.join() }
            samplers?.cancel(); com.lormusic.app.service.RadioStation.samplers = null
            val ready = withContext(Dispatchers.IO) { com.lormusic.app.service.SamplerShelf(app).take(songs) }
            val row = ready?.second.orEmpty()
            val opening = ready?.first ?: com.lormusic.app.service.RadioHost.opening(app, list.first())
            isRadioStarting.value = false
            if (repeatMode.value != RepeatMode.OFF) { repeatMode.value = RepeatMode.OFF; exoPlayer.repeatMode = Player.REPEAT_MODE_OFF }
            setQueueAndPlay(listOfNotNull(opening) + row + list.filter { song -> row.none { it.id == song.id } }, 0, context = PlaybackContext(PlaybackContextType.RADIO, com.lormusic.app.service.RADIO_NAME))
            com.lormusic.app.service.SharedPlayerHolder.chosen += row.map { it.id }
            com.lormusic.app.service.RadioStation.start(songs)
        }
    }

    fun stopRadio() {
        com.lormusic.app.service.RadioStation.stop()
        exoPlayer.pause()
    }

    fun playSong(song: Song, context: PlaybackContext? = null) {
        val currentQueue = queue.value.ifEmpty { allSongs.value }
        val idx = currentQueue.indexOfFirst { it.id == song.id }
        if (idx >= 0) {
            setQueueAndPlay(currentQueue, idx, context = context ?: currentPlaybackContext.value)
        } else {
            val newQueue = listOf(song) + currentQueue
            setQueueAndPlay(newQueue, 0, context = context)
        }
    }

    fun playNextInQueue(song: Song) {
        com.lormusic.app.service.ExternalPlaybackSession.end(exoPlayer)
        val q = queue.value.toMutableList()
        val current = currentSong.value
        if (current == null || q.isEmpty()) {
            setQueueAndPlay(listOf(song), 0)
            return
        }
        val curIdx = q.indexOfFirst { it.id == current.id }.coerceAtLeast(0)
        val insertIdx = (curIdx + 1).coerceAtMost(q.size)
        q.add(insertIdx, song)
        queue.value = q
        com.lormusic.app.service.PlayerMemory.know(listOf(song))
        com.lormusic.app.service.SharedPlayerHolder.chosen += song.id
        exoPlayer.addMediaItem(insertIdx, song.toMediaItem())
        statusMessage.value = when (effectiveAppLanguage) {
            AppLanguage.EN -> "«${song.title}» will play next"
            AppLanguage.UK -> "«${song.title}» гратиме наступним"
            AppLanguage.DE -> "„${song.title}“ wird als Nächstes abgespielt"
            AppLanguage.PL -> "«${song.title}» zostanie odtworzony jako następny"
            else -> "«${song.title}» сыграет следующим"
        }
    }

    /** The kind of sound which is played right now, as the player reads it from the stream or the file. */
    @androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
    fun playedFormat(): String? = com.lormusic.app.data.AudioFormats.played(exoPlayer.audioFormat)

    fun togglePlayPause() {
        com.lormusic.app.service.ExternalPlaybackSession.end(exoPlayer)
        val song = currentSong.value ?: allSongs.value.firstOrNull() ?: return
        if (exoPlayer.mediaItemCount == 0) {
            val q = queue.value.ifEmpty { allSongs.value }
            val idx = q.indexOfFirst { it.id == song.id }.coerceAtLeast(0)
            setQueueAndPlay(q, idx)
            return
        }
        if (exoPlayer.isPlaying) {
            exoPlayer.pause()
            isPlaying.value = false
        } else {
            startPlaybackServiceIfNeeded()
            if (exoPlayer.playbackState == Player.STATE_ENDED) {
                exoPlayer.seekTo(0L)
            }
            // After a start of the app, or an error, nothing is loaded yet.
            if (exoPlayer.playbackState == Player.STATE_IDLE) exoPlayer.prepare()
            exoPlayer.play()
            isPlaying.value = true
        }
    }

    fun seekTo(ms: Long) {
        com.lormusic.app.service.ExternalPlaybackSession.end(exoPlayer)
        val target = ms.coerceAtLeast(0L)
        exoPlayer.seekTo(target)
        positionMs.value = target
    }

    fun skipNext() {
        com.lormusic.app.service.ExternalPlaybackSession.end(exoPlayer)
        val q = queue.value
        if (q.isEmpty()) return
        val current = currentSong.value
        val idx = if (current != null) q.indexOfFirst { it.id == current.id } else exoPlayer.currentMediaItemIndex
        var nextIdx = if (idx >= 0 && idx < q.lastIndex) idx + 1 else 0
        // Whoever skips a song wants to hear the next one, not what the radio has put between them.
        while (nextIdx in 1 until q.lastIndex && com.lormusic.app.service.Breaks.isOne(q[nextIdx].id)) nextIdx++
        if (nextIdx == 0 && repeatMode.value == RepeatMode.OFF && idx == q.lastIndex) {
            isPlaying.value = false
            positionMs.value = 0L
            seekTo(0L)
        } else {
            if (nextIdx != idx) countSkip()
            if (nextIdx in 0 until exoPlayer.mediaItemCount) {
                exoPlayer.seekToDefaultPosition(nextIdx)
                if (exoPlayer.playbackState == Player.STATE_IDLE) exoPlayer.prepare()
                exoPlayer.play()
            } else {
                setQueueAndPlay(q, nextIdx, shuffle = shuffleOn.value, context = currentPlaybackContext.value)
            }
        }
    }

    /** @param restart whether a track that has played for a while starts over instead. */
    fun skipPrevious(restart: Boolean = true) {
        com.lormusic.app.service.ExternalPlaybackSession.end(exoPlayer)
        if (restart && exoPlayer.currentPosition > 3500L) {
            seekTo(0L)
            return
        }
        val q = queue.value
        if (q.isEmpty()) return
        val current = currentSong.value
        val idx = if (current != null) q.indexOfFirst { it.id == current.id } else exoPlayer.currentMediaItemIndex
        var prevIdx = if (idx > 0) idx - 1 else (if (repeatMode.value == RepeatMode.ALL) q.lastIndex else 0)
        while (prevIdx in 1 until idx && com.lormusic.app.service.Breaks.isOne(q[prevIdx].id)) prevIdx--
        if (prevIdx != idx) countSkip()
        if (prevIdx in 0 until exoPlayer.mediaItemCount) {
            exoPlayer.seekToDefaultPosition(prevIdx)
            if (exoPlayer.playbackState == Player.STATE_IDLE) exoPlayer.prepare()
            exoPlayer.play()
        } else {
            setQueueAndPlay(q, prevIdx, shuffle = shuffleOn.value, context = currentPlaybackContext.value)
        }
    }

    fun toggleShuffle() {
        com.lormusic.app.service.ExternalPlaybackSession.end(exoPlayer)
        val newValue = !shuffleOn.value
        shuffleOn.value = newValue
        com.lormusic.app.service.PlayerMemory.know(currentPlaybackContext.value, newValue)
        exoPlayer.shuffleModeEnabled = false
        val current = currentSong.value
        val curQueue = queue.value
        if (newValue && current != null && curQueue.size > 1) {
            val remaining = curQueue.filter { it.id != current.id }.shuffled()
            val newQueue = listOf(current) + remaining
            queue.value = newQueue
            val mediaItems = newQueue.map { it.toMediaItem() }
            exoPlayer.setMediaItems(mediaItems, 0, exoPlayer.currentPosition)
        }
    }

    /** Carries out an order given to Lorraine and returns what she says about it. */
    suspend fun obey(action: String, argument: String, language: String): String? {
        fun say(line: String, detail: String = "") = com.lormusic.app.commandReply(language, line, detail)
        fun name(song: Song) = "${song.artist} — ${song.title}"
        val playing = currentSong.value
        return when (action) {
            "play" -> {
                val known = (allSongs.value + savedYtSongs.value + savedScSongs.value).distinctBy { it.id }
                val found = com.lormusic.app.bestMatches(argument, known, { it.title }, { it.artist }).ifEmpty {
                    com.lormusic.app.data.YouTubeMusicRepository.searchYtMusic(argument, 20)
                }.take(100)
                if (found.isEmpty()) say("missing", argument) else {
                    setQueueAndPlay(found, 0)
                    say("play", name(found.first()))
                }
            }
            "pause" -> {
                if (isPlaying.value) togglePlayPause()
                say("pause")
            }
            "resume" -> {
                if (playing == null && allSongs.value.isEmpty()) return say("silence")
                if (!isPlaying.value) togglePlayPause()
                say("resume")
            }
            "next", "previous" -> {
                if (queue.value.isEmpty()) return say("silence")
                if (action == "next") skipNext() else skipPrevious(restart = false)
                // The player reports the new track a moment later.
                kotlinx.coroutines.withTimeoutOrNull(1500) { while (currentSong.value?.id == playing?.id) delay(50) }
                currentSong.value?.let { say("play", name(it)) }
            }
            "current" -> playing?.let { say("current", name(it)) } ?: say("silence")
            "favorite" -> when {
                playing == null -> say("silence")
                playing.id in localFavoriteIds.value -> say("liked", name(playing))
                else -> { toggleFavorite(playing); say("favorite", name(playing)) }
            }
            "shuffle" -> { toggleShuffle(); say(if (shuffleOn.value) "shuffled" else "ordered") }
            "sleep" -> {
                val minutes = argument.filter(Char::isDigit).toIntOrNull()?.coerceAtMost(720) ?: return null
                setSleepTimer(minutes.takeIf { it > 0 })
                if (minutes > 0) say("sleep", minutes.toString()) else say("awake")
            }
            "radio" -> if (argument.trim().lowercase() in listOf("off", "stop", "0", "выключи")) { stopRadio(); say("off air") } else { if (!com.lormusic.app.service.RadioStation.on) startRadio(); say("air") }
            "order" -> if (argument.isBlank()) null else {
                com.lormusic.app.service.RadioStation.order(argument)
                if (!com.lormusic.app.service.RadioStation.on) startRadio()
                say("order", argument.trim())
            }
            else -> null
        }
    }

    fun cycleRepeatMode() {
        com.lormusic.app.service.ExternalPlaybackSession.end(exoPlayer)
        val next = when (repeatMode.value) {
            RepeatMode.OFF -> RepeatMode.ALL
            RepeatMode.ALL -> RepeatMode.ONE
            RepeatMode.ONE -> RepeatMode.OFF
        }
        repeatMode.value = next
        exoPlayer.repeatMode = when (next) {
            RepeatMode.OFF -> Player.REPEAT_MODE_OFF
            RepeatMode.ALL -> Player.REPEAT_MODE_ALL
            RepeatMode.ONE -> Player.REPEAT_MODE_ONE
        }
    }

    fun setPreferredAudioDevice(device: android.media.AudioDeviceInfo?) {
        preferredAudioDevice.value = device
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                exoPlayer.setPreferredAudioDevice(device)
            }
        } catch (_: Exception) {}
    }

    fun setPlaybackSpeed(speed: Float) {
        com.lormusic.app.service.ExternalPlaybackSession.end(exoPlayer)
        val clamped = speed.coerceIn(0.5f, 2.0f)
        playbackSpeed.value = clamped
        exoPlayer.setPlaybackSpeed(clamped)
        prefs.savePlaybackSpeed(clamped)
    }

    fun setSleepTimer(minutes: Int?) {
        sleepTimerJob?.cancel()
        if (minutes == null || minutes <= 0) {
            sleepTimerRemainingSec.value = null
            statusMessage.value = when (effectiveAppLanguage) {
                AppLanguage.EN -> "Sleep timer turned off"
                AppLanguage.UK -> "Таймер сну вимкнено"
                AppLanguage.DE -> "Sleep-Timer ausgeschaltet"
                AppLanguage.PL -> "Wyłącznik czasowy wyłączony"
                else -> "Таймер сна выключен"
            }
            return
        }
        val totalSeconds = minutes * 60
        sleepSpan.intValue = totalSeconds
        sleepTimerRemainingSec.value = totalSeconds
        statusMessage.value = when (effectiveAppLanguage) {
            AppLanguage.EN -> "Sleep timer set for $minutes min."
            AppLanguage.UK -> "Таймер сну встановлено на $minutes хв."
            AppLanguage.DE -> "Sleep-Timer auf $minutes Minuten eingestellt"
            AppLanguage.PL -> "Wyłącznik czasowy ustawiony na $minutes min."
            else -> "Таймер сна установлен на $minutes мин."
        }
        sleepTimerJob = viewModelScope.launch {
            var rem = totalSeconds
            while (rem > 0) {
                delay(1000)
                rem--
                sleepTimerRemainingSec.value = rem
            }
            sleepTimerRemainingSec.value = null
            if (exoPlayer.isPlaying && !com.lormusic.app.service.ExternalPlaybackSession.active) {
                exoPlayer.pause()
                isPlaying.value = false
            }
            statusMessage.value = when (effectiveAppLanguage) {
                AppLanguage.EN -> "Playback stopped by sleep timer"
                AppLanguage.UK -> "Відтворення зупинено за таймером сну"
                AppLanguage.DE -> "Wiedergabe durch den Sleep-Timer angehalten"
                AppLanguage.PL -> "Odtwarzanie zatrzymane przez wyłącznik czasowy"
                else -> "Воспроизведение остановлено по таймеру сна"
            }
        }
    }

    fun setThemeMode(mode: ThemeMode) {
        if (mode == ThemeMode.DARK) achievements.award(35)
        themeMode.value = mode
        prefs.saveThemeMode(mode)
    }

    fun setAccentColor(color: AppAccentColor) {
        if (accentColor.value != color) achievements.award(24)
        accentColor.value = color
        prefs.saveAccentColor(color)
        if (useDynamicColor.value) {
            useDynamicColor.value = false
            prefs.saveUseDynamicColor(false)
        }
    }

    fun setUseDynamicColor(enabled: Boolean) {
        useDynamicColor.value = enabled
        prefs.saveUseDynamicColor(enabled)
    }

    fun setUseSquigglySlider(enabled: Boolean) {
        useSquigglySlider.value = enabled
        prefs.saveUseSquigglySlider(enabled)
    }

    fun setEnableBlur(enabled: Boolean) {
        if (!enabled && !useLiquidGlass.value) achievements.award(23)
        enableBlur.value = enabled
        prefs.saveEnableBlur(enabled)
    }

    fun setPureMaterialYou(enabled: Boolean) {
        pureMaterialYou.value = enabled
        prefs.savePureMaterialYou(enabled)
    }

    fun setShowNavBarLabels(show: Boolean) {
        showNavBarLabels.value = show
        prefs.saveShowNavBarLabels(show)
    }

    fun setEnablePlayerSwipe(enabled: Boolean) {
        enablePlayerSwipe.value = enabled
        prefs.saveEnablePlayerSwipe(enabled)
    }

    fun setHideDemoTracks(hide: Boolean) {
        hideDemoTracks.value = hide
        prefs.saveHideDemoTracks(hide)
        if (hide && selectedFilter.value == LibraryFilter.DEMO) {
            setLibraryFilter(LibraryFilter.ALL)
        }
    }

    fun setSortOption(option: SortOption) {
        selectedSort.value = option
        prefs.saveSortOption(option)
    }

    fun setLibraryFilter(filter: LibraryFilter) {
        selectedFilter.value = filter
        prefs.saveLibraryFilter(filter)
    }

    fun clearStatusMessage() {
        statusMessage.value = null
    }

    private fun startPlaybackServiceIfNeeded() {
        if (PlaybackService.started) return
        try {
            val app = getApplication<Application>()
            val intent = Intent(app, PlaybackService::class.java)
            app.startService(intent)
        } catch (_: Exception) {
        }
    }

    fun hasSeenBackupNotice(): Boolean = prefs.hasSeenBackupNotice()

    fun dismissBackupNotice() {
        prefs.setHasSeenBackupNotice(true)
    }

    fun exportBackup(): String = prefs.exportBackupJson()

    fun reloadAllPreferences() {
        themeMode.value = prefs.getThemeMode()
        accentColor.value = prefs.getAccentColor()
        useDynamicColor.value = prefs.getUseDynamicColor()
        useSquigglySlider.value = prefs.getUseSquigglySlider()
        enableBlur.value = prefs.getEnableBlur()
        pureMaterialYou.value = prefs.getPureMaterialYou()
        useLiquidGlass.value = prefs.getUseLiquidGlass()
        glassTransparency.value = prefs.getGlassTransparency()
        glassTint.value = prefs.getGlassTint()
        dockSnow.value = prefs.getDockSnow()
        iosSwifter.value = prefs.getIosSwifter()
        classicLibraryDesign.value = prefs.getClassicLibraryDesign()
        useDynamicPlayerColors.value = prefs.getUseDynamicPlayerColors()
        enableBetaUpdates.value = prefs.getEnableBetaUpdates()
        expressiveHeader.value = prefs.getExpressiveHeader()
        materialArrows.value = prefs.getMaterialArrows()
        expressiveNavigation.value = prefs.getExpressiveNavigation()
        navTabOrder.value = prefs.getNavTabOrder()
        ytNavTabOrder.value=prefs.getYtNavTabOrder();scNavTabOrder.value=prefs.getScNavTabOrder()
        betaExpandingSearch.value = prefs.getBetaExpandingSearch()
        betaAutoHideNavBar.value = prefs.getBetaAutoHideNavBar()
        betaCategorizedSettings.value = prefs.getBetaCategorizedSettings()
        betaHideDividers.value = prefs.getBetaHideDividers()
        betaSeparateHeaderBubbles.value = prefs.getBetaSeparateHeaderBubbles()
        betaDynamicPlaybackContext.value = prefs.getBetaDynamicPlaybackContext()
        useAlbumArtGradient.value = prefs.getUseAlbumArtGradient()
        useMyWaveCoverGradient.value = prefs.getUseMyWaveCoverGradient()
        autoTagFixEnabled.value = prefs.getAutoTagFixEnabled()
        appLanguage.value = prefs.getAppLanguage()
        YouTubeMusicRepository.currentLanguage = appLanguage.value.contentLanguageCode
        enablePlayerSwipe.value = prefs.getEnablePlayerSwipe()
        hideDemoTracks.value = prefs.getHideDemoTracks()
        selectedAppIcon.value = prefs.getAppIconOption()
        playbackSpeed.value = prefs.getPlaybackSpeed()
        showNavBarLabels.value = prefs.getShowNavBarLabels()
        localFavoriteIds.value = prefs.getLocalFavoriteIds()
        ytFavoriteIds.value = prefs.getYtFavoriteIds()
        unifiedFavoriteIds.value = prefs.getUnifiedFavoriteIds()
        favoriteIds.value = localFavoriteIds.value
        totalListeningTimeMs.value = prefs.getTotalListeningTimeMs()
        selectedFilter.value = prefs.getLibraryFilter()
        selectedSort.value = prefs.getSortOption()
        hiddenSongIds.value = prefs.getHiddenSongIds()
        hiddenRemoteTracks.value = prefs.getHiddenRemoteTracks()
        betaTesterJokesUnlocked.value = prefs.areBetaTesterJokesUnlocked()
        betaTesterJokes.value = prefs.getBetaTesterJokes()
        tagOverrides.value = prefs.getTagOverrides()
        savedYtSongs.value = loadCleanSavedYtSongs()
        savedScSongs.value = prefs.getSavedScSongs()
        scFavoriteIds.value = prefs.getScFavoriteIds()
        rebuildPlaylists(allSongs.value)
        rescanLocalMusic()
    }

    fun importBackup(jsonString: String): Boolean {
        val success = prefs.importBackupJson(jsonString)
        if (success) {
            reloadAllPreferences()
            statusMessage.value = when (effectiveAppLanguage) {
                AppLanguage.EN -> "Settings successfully restored!"
                AppLanguage.UK -> "Налаштування успішно відновлено!"
                AppLanguage.DE -> "Einstellungen erfolgreich wiederhergestellt!"
                AppLanguage.PL -> "Ustawienia pomyślnie przywrócone!"
                else -> "Настройки успешно восстановлены!"
            }
        } else {
            statusMessage.value = when (effectiveAppLanguage) {
                AppLanguage.EN -> "Invalid JSON backup format"
                AppLanguage.UK -> "Неправильний формат бекапу JSON"
                AppLanguage.DE -> "Ungültiges JSON-Sicherungsformat"
                AppLanguage.PL -> "Nieprawidłowy format kopii zapasowej JSON"
                else -> "Неверный формат бэкапа JSON"
            }
        }
        return success
    }

    fun setUseLiquidGlass(enabled: Boolean) {
        if (enabled) achievements.award(21)
        if (enabled && glassTransparency.value == 0) achievements.award(22)
        if (!enabled && useLiquidGlass.value && 22 in achievements.unlocked) achievements.award(36)
        if(enabled) { setPureMaterialYou(false); setEnableBlur(true); setExpressiveNavigation(false) }
        useLiquidGlass.value = enabled
        prefs.saveUseLiquidGlass(enabled)
    }

    fun setUseMyWaveCoverGradient(enabled: Boolean) {
        useMyWaveCoverGradient.value = enabled
        prefs.saveUseMyWaveCoverGradient(enabled)
    }

    fun dismissClassicRemovedNotice() {
        showClassicRemovedNotice.value = false
        prefs.setSeenClassicRemovedNotice(true)
        prefs.setClassicLibraryDesign(false)
    }

    fun setClassicLibraryDesign(enabled: Boolean) {
        classicLibraryDesign.value = false
        prefs.setClassicLibraryDesign(false)
    }

    private fun isSingleTrack(song: Song): Boolean {
        val alb = song.album.trim()
        val title = song.title.trim()
        val art = song.artist.trim()
        return alb.isBlank() ||
            alb.equals("Unknown", ignoreCase = true) ||
            alb.equals("YouTube Music", ignoreCase = true) ||
            alb.equals(title, ignoreCase = true) ||
            alb.equals(art, ignoreCase = true) ||
            alb.contains("Single", ignoreCase = true) ||
            alb.contains(" - Single", ignoreCase = true) ||
            alb.contains(" - EP", ignoreCase = true) ||
            alb.contains("(EP)", ignoreCase = true) ||
            alb.equals("EP", ignoreCase = true) ||
            title.contains(" - Single", ignoreCase = true) ||
            title.contains("(Single)", ignoreCase = true)
    }

    fun openArtistProfile(artist: String) {
        val trimmed = artist.trim()
        if (trimmed.isNotBlank()) {
            selectedArtistProfile.value = trimmed
            val localSongs = (allSongs.value + savedYtSongs.value).filter { it.artist.contains(trimmed, ignoreCase = true) }
            val localGrouped = localSongs
                .filter { !isSingleTrack(it) }
                .groupBy { it.album }
                .filter { it.value.size >= 2 || (it.value.size == 1 && !it.key.contains("Single", ignoreCase = true)) }
            val albumSongIds = localGrouped.values.flatten().map { it.id }.toSet()
            val localSingles = localSongs.filter { !albumSongIds.contains(it.id) || isSingleTrack(it) }

            currentArtistProfileData.value = com.lormusic.app.data.ArtistProfileData(
                artistName = trimmed,
                avatarUrl = null,
                topTracks = localSongs.take(20),
                albums = localGrouped,
                singles = localSingles
            )

            isArtistProfileLoading.value = true
            viewModelScope.launch {
                val data = com.lormusic.app.data.YouTubeMusicRepository.fetchArtistProfile(trimmed, cookie = ytMusicCookie.value)
                if (selectedArtistProfile.value == trimmed) {
                    val mergedTopTracks = (data.topTracks + localSongs).distinctBy { it.id }.take(20)
                    val mergedAlbums = mutableMapOf<String, List<Song>>()
                    data.albums.forEach { (name, songs) -> mergedAlbums[name] = songs }
                    localGrouped.forEach { (name, songs) ->
                        val existing = mergedAlbums[name] ?: emptyList()
                        mergedAlbums[name] = (existing + songs).distinctBy { it.id }
                    }
                    val mergedSingles = (data.singles + localSingles).distinctBy { it.title.lowercase() }
                    currentArtistProfileData.value = data.copy(
                        topTracks = if (mergedTopTracks.isNotEmpty()) mergedTopTracks else localSongs.take(20),
                        albums = if (mergedAlbums.isNotEmpty()) mergedAlbums else localGrouped,
                        singles = if (mergedSingles.isNotEmpty()) mergedSingles else localSingles
                    )
                    isArtistProfileLoading.value = false
                }
            }
        }
    }

    /** Puts the songs of a record into the library of YouTube Music here. */
    fun takeAlbum(songs: List<Song>) {
        if (songs.isEmpty()) return
        val saved = (songs + savedYtSongs.value).distinctBy { it.id }
        savedYtSongs.value = saved; prefs.saveYtSongs(saved)
    }

    fun closeArtistProfile() {
        selectedArtistProfile.value = null
        currentArtistProfileData.value = null
        isArtistProfileLoading.value = false
    }

    fun getArtistSongs(artist: String): List<Song> {
        val profileData = currentArtistProfileData.value
        if (profileData != null && profileData.artistName.equals(artist.trim(), ignoreCase = true)) {
            val fromProfile = profileData.topTracks + profileData.albums.values.flatten() + profileData.singles
            if (fromProfile.isNotEmpty()) return fromProfile.distinctBy { it.id }
        }
        val clean = artist.trim()
        val all = allSongs.value + savedYtSongs.value
        return all.filter { it.artist.contains(clean, ignoreCase = true) }
    }

    fun getArtistTopTracks(artist: String): List<Song> {
        val profileData = currentArtistProfileData.value
        if (profileData != null && profileData.artistName.equals(artist.trim(), ignoreCase = true) && profileData.topTracks.isNotEmpty()) {
            return profileData.topTracks
        }
        return getArtistSongs(artist).sortedByDescending { song ->
            val isFav = if (song.id.startsWith("yt_")) ytFavoriteIds.value.contains(song.id) else localFavoriteIds.value.contains(song.id)
            if (isFav) 100 else 0
        }.take(20)
    }

    fun getArtistAlbums(artist: String): Map<String, List<Song>> {
        val profileData = currentArtistProfileData.value
        if (profileData != null && profileData.artistName.equals(artist.trim(), ignoreCase = true) && profileData.albums.isNotEmpty()) {
            return profileData.albums
        }
        return getArtistSongs(artist)
            .filter { !isSingleTrack(it) }
            .groupBy { it.album }
            .filter { it.value.size >= 2 || (it.value.size == 1 && !it.key.contains("Single", ignoreCase = true)) }
    }

    fun getArtistSingles(artist: String): List<Song> {
        val profileData = currentArtistProfileData.value
        if (profileData != null && profileData.artistName.equals(artist.trim(), ignoreCase = true) && profileData.singles.isNotEmpty()) {
            return profileData.singles
        }
        val albumSongIds = getArtistAlbums(artist).values.flatten().map { it.id }.toSet()
        return getArtistSongs(artist).filter { !albumSongIds.contains(it.id) || isSingleTrack(it) }
    }

    fun setGoogleAccount(displayName: String, email: String, avatarUrl: String? = null) {
        val profile = GoogleAccountProfile(displayName = displayName, email = email, avatarUrl = avatarUrl)
        googleAccount.value = profile
        prefs.saveGoogleAccount(displayName, email, avatarUrl)
    }

    fun setEnableBetaUpdates(enabled: Boolean) {
        enableBetaUpdates.value = enabled
        prefs.saveEnableBetaUpdates(enabled)
        checkForUpdates(silent = !showUpdateDialog.value)
    }

    fun setBetaSeparateHeaderBubbles(enabled: Boolean) {
        betaSeparateHeaderBubbles.value = enabled
        prefs.saveBetaSeparateHeaderBubbles(enabled)
    }

    fun setBetaDynamicPlaybackContext(enabled: Boolean) {
        betaDynamicPlaybackContext.value = enabled
        prefs.saveBetaDynamicPlaybackContext(enabled)
    }

    fun setBetaAutoHideNavBar(enabled: Boolean) {
        betaAutoHideNavBar.value = enabled
        prefs.saveBetaAutoHideNavBar(enabled)
    }

    fun setBetaCategorizedSettings(enabled: Boolean) {
        betaCategorizedSettings.value = enabled
        prefs.saveBetaCategorizedSettings(enabled)
    }

    fun setBetaHideDividers(enabled: Boolean) {
        betaHideDividers.value = enabled
        prefs.saveBetaHideDividers(enabled)
    }

    fun setOnboardingCompleted(completed: Boolean) {
        isOnboardingCompleted.value = completed
        prefs.setOnboardingCompleted(completed)
    }

    fun setPlaybackContext(context: PlaybackContext?) {
        currentPlaybackContext.value = context
    }

    fun setUseAlbumArtGradient(enabled: Boolean) {
        useAlbumArtGradient.value = enabled
        prefs.saveUseAlbumArtGradient(enabled)
    }

    fun setUseDynamicPlayerColors(enabled: Boolean) {
        useDynamicPlayerColors.value = enabled
        prefs.saveUseDynamicPlayerColors(enabled)
    }

    fun setAutoTagFixEnabled(enabled: Boolean) {
        autoTagFixEnabled.value = enabled
        prefs.saveAutoTagFix(enabled)
        if (enabled) {
            checkBrokenTracksForAutoTagFix()
        }
    }

    fun setRecentsViewMode(mode: String) {
        recentsViewMode.value = mode
        prefs.saveRecentsViewMode(mode)
    }

    fun setAppLanguage(lang: com.lormusic.app.model.AppLanguage) {
        appLanguage.value = lang
        YouTubeMusicRepository.currentLanguage = lang.contentLanguageCode
        prefs.saveAppLanguage(lang)
    }

    fun dismissAutoTagFixPrompt() {
        showAutoTagFixPrompt.value = false
    }

    fun checkBrokenTracksForAutoTagFix() {
        if (!autoTagFixEnabled.value) return
        val broken = allSongs.value.filter { it.isLocal && TagFixEngine.isBrokenTrack(it) }
        autoTagFixDetectedSongs.value = broken
        if (broken.isNotEmpty()) {
            showAutoTagFixPrompt.value = true
        }
    }

    fun recognizeSongWithShazam(song: Song, onResult: (TagFixProposal?) -> Unit) {
        viewModelScope.launch {
            val proposal = TagFixEngine.recognizeTrackShazam(getApplication(), song)
            onResult(proposal)
        }
    }

    fun checkForUpdates(silent: Boolean = false) {
        viewModelScope.launch {
            // A running download is not lost because someone looks at the page again.
            if (updateState.value is UpdateState.Downloading) {
                if (!silent) showUpdateDialog.value = true
                return@launch
            }
            if (!silent) {
                updateState.value = UpdateState.Checking
                showUpdateDialog.value = true
            }
            val found = updateManager.checkForUpdates(BuildConfig.VERSION_NAME, includeBeta = enableBetaUpdates.value)
            if (updateState.value is UpdateState.Downloading) return@launch
            val ready = (found as? UpdateState.Available)?.let { updateManager.downloaded(it.info) }
            if (found is UpdateState.Available) availableUpdateInfo.value = found.info
            val result = if (ready != null) UpdateState.ReadyToInstall(ready) else found
            updateState.value = result
            // Found on its own: a banner tells about it instead of a page in the way.
            if (silent && found is UpdateState.Available && com.lormusic.app.NoticeSwitches.of(getApplication()).updates) updateNotices.trySend(found.info)
        }
    }

    fun startDownloadingUpdate(info: AppUpdateInfo) {
        viewModelScope.launch {
            updateState.value = UpdateState.Downloading(0f, 0L, 1L)
            val file = updateManager.downloadUpdate(info) { progress, downloaded, total ->
                updateState.value = UpdateState.Downloading(progress, downloaded, total)
            }
            if (file != null && file.exists()) {
                updateState.value = UpdateState.ReadyToInstall(file)
                updateManager.installApk(file)
            } else {
                updateState.value = UpdateState.Error(
                    when (effectiveAppLanguage) {
                        AppLanguage.EN -> "Failed to download update"
                        AppLanguage.UK -> "Не вдалося завантажити оновлення"
                        AppLanguage.DE -> "Update konnte nicht heruntergeladen werden"
                        AppLanguage.PL -> "Nie udało się pobrać aktualizacji"
                        else -> "Не удалось скачать обновление"
                    }
                )
            }
        }
    }

    fun installDownloadedUpdate(file: File) {
        updateManager.installApk(file)
    }

    fun dismissUpdateDialog() {
        showUpdateDialog.value = false
    }

    override fun onCleared() {
        if (unsavedListeningMs > 0L) saveListeningTime()
        exoPlayer.removeListener(playerListener)
        val last = com.lormusic.app.service.Recommended.library
        com.lormusic.app.service.Recommended.songs = { last }
        // The radio may go on without this page; it keeps what was loved until now, not the page.
        val loved = localFavoriteIds.value + ytFavoriteIds.value + scFavoriteIds.value
        com.lormusic.app.service.Recommended.loved = { it in loved }
        super.onCleared()
    }
}
