package com.lormusic.app.ui.screens

import com.lormusic.app.swiftui.Items
import com.lormusic.app.swiftui.SwiftAlert
import kotlinx.coroutines.launch
import com.lormusic.app.ui.components.meltAnchor
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import com.lormusic.app.ui.components.parallax
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.semantics.clearAndSetSemantics
import com.lormusic.app.ui.components.LocalDialogBottomInset

import com.lormusic.app.ui.components.LocalBottomControlsHeight

import com.lormusic.app.ui.components.FullWindowDialog

import com.lormusic.app.ui.components.PhysicsSwitch as Switch

import com.lormusic.app.model.betaText
import android.os.Build
import android.content.Context
import android.content.Intent
import android.os.PowerManager
import com.lormusic.app.ui.components.PreviewBackHandler as BackHandler
import androidx.compose.animation.*
import androidx.compose.animation.core.tween
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.ui.input.pointer.pointerInput
import io.github.ntvien.liquidglass.liquidGlass as systemGlass
import com.kyant.backdrop.backdrops.layerBackdrop as systemLayerBackdrop
import androidx.compose.ui.draw.drawBehind
import com.lormusic.app.beta190Text
import com.lormusic.app.ui.components.blurredCover
import com.lormusic.app.ui.components.classicSlider
import com.lormusic.app.ui.components.savePlayerBetaOption
import androidx.compose.foundation.background
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import com.lormusic.app.R
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.SpatialAudio
import androidx.compose.material.icons.automirrored.filled.Label
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.zIndex
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import androidx.compose.foundation.interaction.MutableInteractionSource
import com.lormusic.app.data.GlassStrength
import com.lormusic.app.model.AppIconOption
import com.lormusic.app.model.LocalStrings
import com.lormusic.app.model.ThemeMode
import com.lormusic.app.ui.components.AppIconVectorPreview
import com.lormusic.app.ui.components.PlaybackSpeedAutoUpdaterDialog
import com.lormusic.app.ui.components.ThemeAutoUpdaterDialog
import com.lormusic.app.ui.components.appBackdropSource
import com.lormusic.app.ui.components.formatDurationShort
import com.lormusic.app.ui.components.liquidGlassBubble
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.hazeSource

enum class SettingsCategory {
    APPEARANCE,
    LIQUID_GLASS,
    VOID,
    NAVIGATION,
    MATERIAL_YOU,
    ACHIEVEMENTS,
    VERIFICATION,
    PLAYBACK,
    BETA,
    SYSTEM
}

@Composable
internal fun ProfileScreen(
    openLiquidGlass: Boolean = false,
    onLiquidGlassOpened: () -> Unit = {},
    totalSongsCount: Int,
    localSongsCount: Int,
    favoritesCount: Int,
    playlistsCount: Int,
    themeMode: ThemeMode,
    accentColor: com.lormusic.app.model.AppAccentColor = com.lormusic.app.model.AppAccentColor.PIXEL_BLUE,
    useDynamicColor: Boolean,
    useSquigglySlider: Boolean,
    expressiveHeader: Boolean = false,
    materialArrows: Boolean = false,
    onToggleExpressiveHeader: (Boolean) -> Unit = {},
    onToggleMaterialArrows: (Boolean) -> Unit = {},
    expressiveNavigation: Boolean = false,
    onToggleExpressiveNavigation: (Boolean) -> Unit = {},
    ytNavTabOrder: List<com.lormusic.app.ui.components.YtMusicTab> = com.lormusic.app.ui.components.DEFAULT_YT_TAB_ORDER,
    scNavTabOrder: List<com.lormusic.app.ui.components.ScTab> = com.lormusic.app.ui.components.DEFAULT_SC_TAB_ORDER,
    onUpdateYtNavTabOrder: (List<com.lormusic.app.ui.components.YtMusicTab>)->Unit = {},
    onUpdateScNavTabOrder: (List<com.lormusic.app.ui.components.ScTab>)->Unit = {},
    navTabOrder: List<com.lormusic.app.ui.components.LorTab> = com.lormusic.app.ui.components.DEFAULT_LOR_TAB_ORDER,
    onUpdateNavTabOrder: (List<com.lormusic.app.ui.components.LorTab>) -> Unit = {},
    enableBlur: Boolean,
    pureMaterialYou: Boolean = false,
    showNavBarLabels: Boolean = false,
    useLiquidGlass: Boolean = false,
    glassTransparency: Int = GlassStrength.DEFAULT_TRANSPARENCY,
    onGlassTransparencyChange: (Int) -> Unit = {},
    glassTint: com.lormusic.app.data.GlassTint = com.lormusic.app.data.GlassTint.DEFAULT,
    onGlassTintChange: (com.lormusic.app.data.GlassTint) -> Unit = {},
    dockSnow: Boolean = true,
    onDockSnowChange: (Boolean) -> Unit = {},
    iosSwifter: Boolean = false,
    onIosSwifterChange: (Boolean) -> Unit = {},
    hazeState: HazeState? = null,
    enableBetaUpdates: Boolean = false,
    betaExpandingSearch: Boolean = true,
    betaSeparateHeaderBubbles: Boolean = false,
    betaDynamicPlaybackContext: Boolean = true,
    betaAutoHideNavBar: Boolean = false,
    betaTesterJokes: Boolean = false,
    betaTesterJokesUnlocked: Boolean = false,
    onUnlockBetaTesterJokes: (String) -> Boolean = { false },
    onToggleBetaTesterJokes: (Boolean) -> Unit = {},
    betaHideDividers: Boolean = false,
    useAlbumArtGradient: Boolean = true,
    useMyWaveCoverGradient: Boolean = false,
    useDynamicPlayerColors: Boolean = true,
    autoTagFixEnabled: Boolean = false,
    classicLibraryDesign: Boolean = false,
    appLanguage: com.lormusic.app.model.AppLanguage = com.lormusic.app.model.AppLanguage.SYSTEM,
    enablePlayerSwipe: Boolean,
    hideDemoTracks: Boolean,
    selectedAppIcon: AppIconOption,
    playbackSpeed: Float,
    sleepTimerRemainingSec: Int?,
    onChangeThemeMode: (ThemeMode) -> Unit,
    onChangeAccentColor: (com.lormusic.app.model.AppAccentColor) -> Unit = {},
    onToggleDynamicColor: (Boolean) -> Unit,
    onToggleSquigglySlider: (Boolean) -> Unit,
    onToggleBlur: (Boolean) -> Unit,
    onTogglePureMaterialYou: (Boolean) -> Unit = {},
    onToggleShowNavBarLabels: (Boolean) -> Unit = {},
    onToggleLiquidGlass: (Boolean) -> Unit = {},
    onToggleBetaUpdates: (Boolean) -> Unit = {},
    onToggleBetaExpandingSearch: (Boolean) -> Unit = {},
    onToggleBetaSeparateHeaderBubbles: (Boolean) -> Unit = {},
    onToggleBetaDynamicPlaybackContext: (Boolean) -> Unit = {},
    onToggleBetaAutoHideNavBar: (Boolean) -> Unit = {},
    onToggleBetaHideDividers: (Boolean) -> Unit = {},
    onToggleAlbumArtGradient: (Boolean) -> Unit = {},
    onToggleMyWaveCoverGradient: (Boolean) -> Unit = {},
    onToggleDynamicPlayerColors: (Boolean) -> Unit = {},
    onToggleAutoTagFix: (Boolean) -> Unit = {},
    onToggleClassicLibraryDesign: (Boolean) -> Unit = {},
    onSelectLanguage: (com.lormusic.app.model.AppLanguage) -> Unit = {},
    onTogglePlayerSwipe: (Boolean) -> Unit,
    onToggleHideDemoTracks: (Boolean) -> Unit,
    onSelectAppIcon: (AppIconOption) -> Unit,
    onChangePlaybackSpeed: (Float) -> Unit,
    onSetSleepTimer: (Int?) -> Unit,
    onRescanLocalMusic: () -> Unit,
    onOpenTagFix: () -> Unit,
    onExportBackup: () -> String = { "" },
    onImportBackup: (String) -> Boolean = { false },
    onCheckForUpdates: () -> Unit = {},
    onCategoryOpenChange: (Boolean) -> Unit = {},
    restoreSystemCategory: Boolean = false,
    onSystemCategoryRestored: () -> Unit = {},
    onOpenSystemDocument: (com.lormusic.app.ui.components.SystemDocument) -> Unit,
    onOpenTour: () -> Unit = {},
    onBackToLibrary: () -> Unit = {}
) {
    val strings = LocalStrings.current
    val context = LocalContext.current
    val awards = com.lormusic.app.Achievements.of(context)
    val prefs = remember(context) { com.lormusic.app.data.PreferencesRepository(context) }
    var aboutClickCount by remember { mutableIntStateOf(0) }
    var logoTaps by remember { mutableIntStateOf(0) }
    var developerMenu by remember { mutableStateOf(false) }
    var penguin by remember { mutableStateOf(false) }
    if (developerMenu) SwiftAlert("Меню разработчика", "🐧", onConfirm = { developerMenu = false; penguin = true; awards.award(37) }, onDismiss = { developerMenu = false }, message = "AkeHook " + com.lormusic.app.BuildConfig.VERSION_NAME, cancelLabel = "Закрыть")
    if (penguin) SwiftAlert("Сочный пингвин 🐧", "Закрыть", onConfirm = { penguin = false }, onDismiss = { penguin = false })
    var easterEggStage by remember { mutableIntStateOf(0) }
    var showThemeDialog by remember { mutableStateOf(false) }
    var showAccentColorDialog by remember { mutableStateOf(false) }
    var showSpeedDialog by remember { mutableStateOf(false) }
    var showSleepDialog by remember { mutableStateOf(false) }
    var showEqualizerSheet by remember { mutableStateOf(false) }
    var showEffectsSheet by remember { mutableStateOf(false) }
    var showLanguageDialog by remember { mutableStateOf(false) }
    var showLiquidGlassWarning by remember { mutableStateOf<String?>(null) }
    val isLiquidGlassSupported = Build.VERSION.SDK_INT >= 33
    var showBackupDialog by remember { mutableStateOf(false) }
    var showBetaTesterPassword by remember { mutableStateOf(false) }
    var activeCategory by rememberSaveable {
        mutableStateOf(if (restoreSystemCategory) SettingsCategory.SYSTEM else null)
    }
    LaunchedEffect(restoreSystemCategory) {
        if (restoreSystemCategory) {
            activeCategory = SettingsCategory.SYSTEM
            onSystemCategoryRestored()
        }
    }
    LaunchedEffect(openLiquidGlass) {
        if (openLiquidGlass) {
            activeCategory = SettingsCategory.LIQUID_GLASS
            onLiquidGlassOpened()
        }
    }

    var showNavigationPreview by rememberSaveable { mutableStateOf(prefs.getShowNavigationPreview()) }
    LaunchedEffect(activeCategory) {
        onCategoryOpenChange(activeCategory != null)
    }
    DisposableEffect(Unit) { onDispose { onCategoryOpenChange(false) } }
    val headerDensity = LocalDensity.current
    var profileHeaderHeight by remember { mutableStateOf(164.dp) }
    val scrollState = rememberScrollState()
    LaunchedEffect(activeCategory) {
        scrollState.scrollTo(0)
    }
    val headerBottom = remember { mutableFloatStateOf(0f) }
    // One icon per page, so that a closing page keeps its own while the next one appears.
    val melts = remember { mutableMapOf<SettingsCategory, com.lormusic.app.ui.components.MeltState>() }
    fun melt(category: SettingsCategory) = melts.getOrPut(category) { com.lormusic.app.ui.components.MeltState(scrollState, headerBottom) }
    fun meltsIcon(category: SettingsCategory?) = category != null && category != SettingsCategory.ACHIEVEMENTS && category != SettingsCategory.VERIFICATION
    activeCategory?.takeIf(::meltsIcon)?.let { com.lormusic.app.ui.components.SettleMelt(melt(it)) }
    var backPreview by remember { mutableFloatStateOf(0f) }
    BackHandler(enabled = activeCategory != null, previewOverride = { backPreview = it }) { activeCategory = null }

    val systemLabels = com.lormusic.app.ui.components.systemLabels(strings)
    val glow = Color(selectedAppIcon.tint)
    val screenWidthPx = with(headerDensity) { androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp.dp.toPx() }
    val previewOffset = Modifier.graphicsLayer {
        translationX = com.lormusic.app.ui.components.backPreviewTranslation(
            backPreview, screenWidthPx, minOf(screenWidthPx * .22f, 86.dp.toPx())
        )
    }
    Box(modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        val systemBackdrop = com.kyant.backdrop.backdrops.rememberLayerBackdrop()
        val systemHaze = remember { HazeState() }
        val systemBackdrops = remember(systemBackdrop) {
            val source = com.lormusic.app.ui.components.NtBackdropAdapter(systemBackdrop)
            io.github.ntvien.liquidglass.GlassBackdrops(source, source, samplesContent = true)
        }
        if (activeCategory == SettingsCategory.SYSTEM) {
            Box(Modifier.matchParentSize().then(previewOffset)
                .background(MaterialTheme.colorScheme.background)
                .then(if (useLiquidGlass && !pureMaterialYou && com.lormusic.app.ui.components.isLiquidGlassSupported())
                    Modifier.systemLayerBackdrop(systemBackdrop) else Modifier)
                .then(if (enableBlur && !pureMaterialYou) Modifier.then(if (hazeState != null) Modifier.hazeSource(hazeState, zIndex = -1f) else Modifier) else Modifier)
                .drawBehind {
                    drawRect(androidx.compose.ui.graphics.Brush.radialGradient(
                        colors = listOf(glow.copy(alpha = .58f), glow.copy(alpha = .21f), Color.Transparent),
                        center = androidx.compose.ui.geometry.Offset(size.width * .52f, size.height * .25f),
                        radius = maxOf(1f, size.width * 1.05f, size.height * .72f)
                    ))
                })
        }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(if (activeCategory == SettingsCategory.SYSTEM) Color.Transparent else MaterialTheme.colorScheme.background)
                .then(if (hazeState != null) Modifier.hazeSource(state = hazeState) else Modifier)
                .then(if ((showLanguageDialog || showSleepDialog || showThemeDialog || showAccentColorDialog || showSpeedDialog || showEqualizerSheet || showEffectsSheet || easterEggStage > 0) && enableBlur && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) Modifier.blur(24.dp) else Modifier)
                .appBackdropSource()

        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(scrollState)
                    .padding(start = 20.dp, end = 20.dp, top = profileHeaderHeight, bottom = LocalBottomControlsHeight.current + 16.dp)
            ) {
                @Composable
                fun BetaBadge() {
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = MaterialTheme.colorScheme.primaryContainer,
                        modifier = Modifier.wrapContentSize()
                    ) {
                        Text(
                            text = "BETA",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.ExtraBold,
                            color = MaterialTheme.colorScheme.primary,
                            maxLines = 1,
                            softWrap = false,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                }

                @Composable
                fun BetaHeadline(title: String) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = title,
                            style = MaterialTheme.typography.bodyLarge,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        BetaBadge()
                    }
                }

                @Composable
                fun SettingsDivider() {
                    if (!betaHideDividers) {
                        HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    }
                }

                val currentAppVersion = "${com.lormusic.app.BuildConfig.VERSION_NAME} | ${systemLabels.build} ${com.lormusic.app.BuildConfig.VERSION_CODE}"
                val powerManager = remember { context.getSystemService(Context.POWER_SERVICE) as? PowerManager }
                val isIgnoringBattery = remember(context) {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                        powerManager?.isIgnoringBatteryOptimizations(context.packageName) == true
                    } else true
                }

                val waveGradTitle = when (strings) {
                    com.lormusic.app.model.StringsEn -> "Live 'Flow' cover gradient"
                    com.lormusic.app.model.StringsUk -> "Живий градієнт «Потоку»"
                    com.lormusic.app.model.StringsDe -> "Lebendiger Farbverlauf für Flow"
                    com.lormusic.app.model.StringsPl -> "Żywy gradient «Strumienia»"
                    com.lormusic.app.model.StringsKk -> "«Ағын» тірі градиенті"
                    else -> "Живой градиент «Потока»"
                }
                val waveGradDesc = when (strings) {
                    com.lormusic.app.model.StringsEn -> "Powerful moving gradient and Play button color from wave track covers"
                    com.lormusic.app.model.StringsUk -> "Потужний рухомий градієнт та колір кнопки Play з обкладинок треків хвилі"
                    com.lormusic.app.model.StringsDe -> "Animierter Hintergrund und Play-Farbe aus den Covers deiner Welle"
                    com.lormusic.app.model.StringsPl -> "Dynamiczny ruchomy gradient i kolor przycisku Play z okładek utworów fali"
                    else -> "Мощный движущийся градиент и цвет кнопки Play из обложек треков волны"
                }

                @Composable
                fun AppIconSelectorContent() {
                    com.lormusic.app.ui.components.AppIconCarousel(
                        strings, selectedAppIcon, onSelectAppIcon
                    )
                }

                @Composable
                fun AppearanceContent(includeIconSelector: Boolean) {
                    if (includeIconSelector) {
                        AppIconSelectorContent()
                        Spacer(Modifier.height(20.dp))
                    }
                    Spacer(Modifier.height(8.dp))
                    Surface(
                        shape = RoundedCornerShape(24.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow
                    ) {
                        Column {
                            ListItem(
                                colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                                headlineContent = { Text(strings.betaSeparateHeaderBubblesTitle) },
                                supportingContent = { Text(strings.betaSeparateHeaderBubblesDesc) },
                                leadingContent = { Icon(Icons.Filled.BubbleChart, contentDescription = null) },
                                trailingContent = {
                                    Switch(
                                        checked = betaSeparateHeaderBubbles,
                                        onCheckedChange = onToggleBetaSeparateHeaderBubbles
                                    )
                                }
                            )
                            SettingsDivider()
                            val newYearMode by remember(context) { com.lormusic.app.ui.components.newYearModePreference(context) }
                            ListItem(
                                colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                                headlineContent = { Text(beta190Text("Новогодний режим", "New Year mode", "Новорічний режим", "Neujahrsmodus", "Tryb noworoczny")) },
                                supportingContent = { Text(beta190Text("Гирлянда вверху экрана", "A garland along the top of the screen", "Гірлянда вгорі екрана", "Lichterkette am oberen Rand", "Lampki u góry ekranu")) },
                                leadingContent = { Icon(Icons.Filled.AutoAwesome, contentDescription = null) },
                                trailingContent = { Switch(checked = newYearMode, onCheckedChange = { com.lormusic.app.ui.components.setNewYearMode(context, it) }) }
                            )
                            SettingsDivider()
                            val snowMode by remember(context) { com.lormusic.app.ui.components.snowModePreference(context) }
                            ListItem(
                                colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                                headlineContent = { Text(beta190Text("Снегопад", "Snowfall", "Снігопад", "Schneefall", "Opad śniegu")) },
                                supportingContent = { Text(beta190Text("Лёгкий снег поверх экрана и без Liquid Glass", "Gentle snow over the screen, even without Liquid Glass", "Легкий сніг поверх екрана й без Liquid Glass", "Leichter Schnee, auch ohne Liquid Glass", "Lekki śnieg na ekranie, także bez Liquid Glass")) },
                                leadingContent = { Icon(Icons.Filled.AcUnit, contentDescription = null) },
                                trailingContent = { Switch(checked = snowMode, onCheckedChange = { com.lormusic.app.ui.components.setSnowMode(context, it) }) }
                            )
                            SettingsDivider()
                            ListItem(
                                colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                                headlineContent = { Text(strings.themeModeTitle) },
                                supportingContent = { Text(themeMode.getDisplayName(strings)) },
                                leadingContent = { Icon(Icons.Filled.Palette, contentDescription = null) },
                                modifier = Modifier.clickable { showThemeDialog = true }
                            )
                            SettingsDivider()
                            ListItem(
                                colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                                headlineContent = { Text(beta190Text("Клавиатура iOS", "iOS keyboard", "Клавіатура iOS", "iOS-Tastatur", "Klawiatura iOS")) },
                                supportingContent = { Text(beta190Text("Своя клавиатура внутри приложения. Удержи глобус, чтобы открыть системную", "The app has its own keyboard. Hold the globe for the system one", "Власна клавіатура в застосунку. Утримуй глобус, щоб відкрити системну", "Eigene Tastatur in der App. Halte den Globus für die des Systems", "Własna klawiatura w aplikacji. Przytrzymaj globus, by otworzyć systemową")) },
                                leadingContent = { Icon(Icons.Filled.Keyboard, contentDescription = null) },
                                trailingContent = { Switch(checked = com.lormusic.app.keyboard.Keyboard.on, onCheckedChange = { com.lormusic.app.keyboard.Keyboard.turn(context, it) }) }
                            )
                            SettingsDivider()
                            remember { com.lormusic.app.ui.theme.CoverColors.open(context) }
                            ListItem(
                                colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                                headlineContent = { Text(beta190Text("Цвета с обложки", "Colors from the cover", "Кольори з обкладинки", "Farben vom Cover", "Kolory z okładki")) },
                                supportingContent = { Text(beta190Text("Всё приложение красится под песню, которая играет", "The whole app takes the color of the song that plays", "Увесь застосунок фарбується під пісню, що грає", "Die ganze App nimmt die Farbe des laufenden Songs an", "Cała aplikacja przybiera kolor granego utworu")) },
                                leadingContent = { Icon(Icons.Filled.FormatPaint, contentDescription = null) },
                                trailingContent = { Switch(checked = com.lormusic.app.ui.theme.CoverColors.on, onCheckedChange = { com.lormusic.app.ui.theme.CoverColors.turn(context, it) }) }
                            )
                            SettingsDivider()
                            ListItem(
                                colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                                headlineContent = { Text(strings.betaText("accentColor")) },
                                supportingContent = {
                                    Text(
                                        if (useDynamicColor) strings.materialYouTitle
                                        else accentColor.getDisplayName(strings)
                                    )
                                },
                                leadingContent = { Icon(Icons.Filled.ColorLens, contentDescription = null) },
                                trailingContent = {
                                    if (useDynamicColor) {
                                        com.lormusic.app.ui.components.DynamicWallpaperSwatchPreview()
                                    } else {
                                        com.lormusic.app.ui.components.AccentColorSwatchPreview(accent = accentColor)
                                    }
                                },
                                modifier = Modifier.clickable { showAccentColorDialog = true }
                            )
                            SettingsDivider()
                            ListItem(
                                colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                                headlineContent = { Text(strings.blurEffectTitle) },
                                supportingContent = { Text(strings.blurEffectDesc) },
                                leadingContent = { Icon(Icons.Filled.BlurOn, contentDescription = null) },
                                trailingContent = {
                                    Switch(
                                        checked = enableBlur,
                                        onCheckedChange = onToggleBlur
                                    )
                                }
                            )
                            SettingsDivider()
                            ListItem(
                                colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                                headlineContent = { Text(beta190Text("Использовать размытую обложку как фон", "Use blurred artwork as background", "Використовувати розмиту обкладинку як фон", "Unscharfes Cover als Hintergrund verwenden", "Użyj rozmytej okładki jako tła"), fontWeight = FontWeight.SemiBold) },
                                supportingContent = { Text(beta190Text("Использовать размытую обложку текущего трека в качестве фона.", "Use blurred artwork from the current track as the background.", "Використовувати розмиту обкладинку поточного треку як фон.", "Das verschwommene Cover des aktuellen Titels als Hintergrund verwenden.", "Użyj rozmytej okładki bieżącego utworu jako tła.")) },
                                leadingContent = { Icon(Icons.Filled.Image, null) },
                                trailingContent = { Switch(blurredCover, { savePlayerBetaOption(context, "blurred_cover", it) }, enabled = Build.VERSION.SDK_INT >= 31) }
                            )
                            SettingsDivider()
                            ListItem(
                                colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                                headlineContent = { Text(beta190Text("Живые обложки", "Animated artwork", "Живі обкладинки", "Animierte Cover", "Animowane okładki"), fontWeight = FontWeight.SemiBold) },
                                supportingContent = { Text(beta190Text("Обложка движется, если у альбома в Apple Music есть видео. Расходует интернет", "The cover moves when the album has a video in Apple Music. Uses the internet", "Обкладинка рухається, якщо альбом має відео в Apple Music. Витрачає інтернет", "Das Cover bewegt sich, wenn das Album in Apple Music ein Video hat. Verbraucht Internetdaten", "Okładka się porusza, jeśli album ma wideo w Apple Music. Zużywa internet")) },
                                leadingContent = { Icon(Icons.Filled.Movie, null) },
                                trailingContent = { Switch(com.lormusic.app.ui.components.animatedCovers, { savePlayerBetaOption(context, "animated_covers", it) }) }
                            )
                            SettingsDivider()
                            ListItem(
                                colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                                headlineContent = { Text(beta190Text("Чёткие обложки", "Sharp artwork", "Чіткі обкладинки", "Scharfe Cover", "Ostre okładki"), fontWeight = FontWeight.SemiBold) },
                                supportingContent = { Text(beta190Text("Нейросеть на телефоне увеличивает маленькие обложки в плеере", "A network on the phone enlarges small covers in the player", "Нейромережа на телефоні збільшує малі обкладинки в плеєрі", "Ein neuronales Netz auf dem Handy vergrößert kleine Cover im Player", "Sieć neuronowa w telefonie powiększa małe okładki w odtwarzaczu")) },
                                leadingContent = { Icon(Icons.Filled.HighQuality, null) },
                                trailingContent = { Switch(com.lormusic.app.ui.components.sharpCovers, { savePlayerBetaOption(context, "sharp_covers", it) }) }
                            )
                            SettingsDivider()
                            ListItem(
                                colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                                headlineContent = { Text(text = waveGradTitle) },
                                supportingContent = { Text(waveGradDesc) },
                                leadingContent = { Icon(Icons.Filled.AutoAwesome, contentDescription = null) },
                                trailingContent = {
                                    Switch(
                                        checked = useMyWaveCoverGradient,
                                        onCheckedChange = onToggleMyWaveCoverGradient
                                    )
                                }
                            )
                        }
                    }
                }

                @Composable
                fun MaterialYouContent() {
                    Spacer(Modifier.height(8.dp))
                    Surface(shape = RoundedCornerShape(24.dp), color = MaterialTheme.colorScheme.surfaceContainerLow) {
                        Column {
                            ListItem(
                                colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                                headlineContent = { Text(strings.pureMaterialYouTitle) },
                                supportingContent = { Text(strings.pureMaterialYouDesc) },
                                leadingContent = { Icon(Icons.Filled.ColorLens, contentDescription = null) },
                                trailingContent = {
                                    Switch(
                                        checked = pureMaterialYou,
                                        onCheckedChange = onTogglePureMaterialYou
                                    )
                                }
                            )
                            SettingsDivider()

                            ListItem(
                                colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                                headlineContent = { Text(strings.betaText("expressiveHeader")) },
                                supportingContent = { Text(strings.betaText("expressiveHeaderDesc")) },
                                leadingContent = { Icon(Icons.Filled.ViewHeadline, null) },
                                trailingContent = { Switch(checked = expressiveHeader, onCheckedChange = onToggleExpressiveHeader) }
                            )
                            SettingsDivider()
                            ListItem(
                                colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                                headlineContent = { Text(strings.betaText("expressiveNav")) },
                                supportingContent = { Text(strings.betaText("expressiveNavDesc")) },
                                leadingContent = { Icon(Icons.Filled.AutoAwesome, null) },
                                trailingContent = { Switch(checked = expressiveNavigation, onCheckedChange = onToggleExpressiveNavigation) }
                            )
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(MaterialTheme.colorScheme.surfaceContainerLow)
                                    .padding(horizontal = 16.dp, vertical = 4.dp)
                            ) {
                                Row(
                                    Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(strings.betaText("preview"), style = MaterialTheme.typography.labelLarge)
                                    TextButton(onClick = {
                                        showNavigationPreview = !showNavigationPreview
                                        prefs.saveShowNavigationPreview(showNavigationPreview)
                                    }) {
                                        Icon(if (showNavigationPreview) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore, null)
                                        Spacer(Modifier.width(4.dp))
                                        Text(if (showNavigationPreview) strings.betaText("hide") else strings.betaText("show"))
                                    }
                                }
                                AnimatedVisibility(visible = showNavigationPreview) {
                                    val cardBg = MaterialTheme.colorScheme.surfaceContainerLow
                                    com.lormusic.app.ui.components.NavigationBarPreview(
                                        useExpressive = expressiveNavigation,
                                        tabOrder = navTabOrder,
                                        backgroundColor = cardBg,
                                        enableBlur = enableBlur && !pureMaterialYou,
                                        useLiquidGlass = useLiquidGlass && !pureMaterialYou,
                                        showLabels = showNavBarLabels,
                                        showSearchButton = true
                                    )
                                }
                            }
                            SettingsDivider()
                            ListItem(
                                colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                                headlineContent = { Text(strings.betaText("materialArrows")) },
                                supportingContent = { Text(strings.betaText("materialArrowsDesc")) },
                                leadingContent = { com.lormusic.app.ui.components.IosBackChevron() },
                                trailingContent = { Switch(checked = materialArrows, onCheckedChange = onToggleMaterialArrows) }
                            )
                        }
                    }
                }

                @Composable
                fun NavigationContent() {
                    val predictiveBack = remember { com.lormusic.app.ui.components.predictiveBackPreference(context) }
                    Surface(shape = RoundedCornerShape(24.dp), color = MaterialTheme.colorScheme.surfaceContainerLow) {
                        Column {
                            ListItem(
                        colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                        headlineContent = { Text("Predictive Back") },
                        supportingContent = { Text(beta190Text("Предпросмотр перехода во время жеста «Назад»", "Preview the transition during the back gesture", "Попередній перегляд переходу під час жесту «Назад»", "Vorschau des Übergangs bei der Zurück-Geste", "Podgląd przejścia podczas gestu Wstecz")) },
                        leadingContent = { Icon(Icons.Filled.ChevronLeft, null) },
                        trailingContent = {
                            Switch(predictiveBack.value, { enabled ->
                                predictiveBack.value = enabled
                                com.lormusic.app.ui.components.backPreferences(context).edit().putBoolean("enabled", enabled).apply()
                            }, enabled = Build.VERSION.SDK_INT >= 34)
                        }
                    )
                            SettingsDivider()
                            ListItem(
                                colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                                headlineContent = { Text(strings.betaAutoHideNavBarTitle) },
                                supportingContent = { Text(strings.betaAutoHideNavBarDesc) },
                                leadingContent = { Icon(Icons.Filled.VisibilityOff, contentDescription = null) },
                                trailingContent = {
                                    Switch(
                                        checked = betaAutoHideNavBar,
                                        onCheckedChange = onToggleBetaAutoHideNavBar
                                    )
                                }
                            )
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(strings.betaText("preview"), style = MaterialTheme.typography.labelLarge)
                        TextButton(onClick = {
                            showNavigationPreview = !showNavigationPreview
                            prefs.saveShowNavigationPreview(showNavigationPreview)
                        }) {
                            Icon(if (showNavigationPreview) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore, null)
                            Spacer(Modifier.width(4.dp))
                            Text(if (showNavigationPreview) strings.betaText("hide") else strings.betaText("show"))
                        }
                    }
                    AnimatedVisibility(visible = showNavigationPreview) {
                        com.lormusic.app.ui.components.NavigationBarPreview(
                            useExpressive = expressiveNavigation,
                            tabOrder = navTabOrder,
                            enableBlur = enableBlur && !pureMaterialYou,
                            useLiquidGlass = useLiquidGlass && !pureMaterialYou,
                            showLabels = showNavBarLabels,
                            showSearchButton = true
                        )
                    }
                    Spacer(Modifier.height(12.dp))

                    Surface(
                        shape = RoundedCornerShape(24.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow
                    ) {
                        Column {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 14.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = strings.betaText("navTabOrder"),
                                            style = MaterialTheme.typography.bodyLarge,
                                            fontWeight = FontWeight.Medium
                                        )
                                        Text(
                                            text = strings.betaText("navTabOrderDesc"),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    if (navTabOrder != com.lormusic.app.ui.components.DEFAULT_LOR_TAB_ORDER) {
                                        TextButton(
                                            onClick = {
                                                onUpdateNavTabOrder(com.lormusic.app.ui.components.DEFAULT_LOR_TAB_ORDER)
                                            }
                                        ) {
                                            Text(strings.betaText("resetOrder"))
                                        }
                                    }
                                }
                                Spacer(Modifier.height(10.dp))
                                var pickedTab by remember { mutableStateOf<com.lormusic.app.ui.components.LorTab?>(null) }
                                var orderWidth by remember { mutableIntStateOf(0) }
                                val currentOrder by rememberUpdatedState(navTabOrder)
                                val updateOrder by rememberUpdatedState(onUpdateNavTabOrder)
                                var fingerX by remember { mutableFloatStateOf(0f) }
                                Row(
                                    modifier = Modifier.fillMaxWidth()
                                        .onSizeChanged { orderWidth = it.width }
                                        .pointerInput(Unit) {
                                            detectDragGesturesAfterLongPress(
                                                onDragStart = { point ->
                                                    fingerX = point.x
                                                    val index = (point.x / (orderWidth.toFloat() / currentOrder.size)).toInt().coerceIn(0, currentOrder.lastIndex)
                                                    pickedTab = currentOrder[index]
                                                },
                                                onDragEnd = { pickedTab = null },
                                                onDragCancel = { pickedTab = null }
                                            ) { change, delta ->
                                                change.consume()
                                                fingerX += delta.x
                                                val target = (fingerX / (orderWidth.toFloat() / currentOrder.size)).toInt().coerceIn(0, currentOrder.lastIndex)
                                                val from = currentOrder.indexOf(pickedTab)
                                                if (from >= 0 && from != target) {
                                                    val next = currentOrder.toMutableList()
                                                    next.add(target, next.removeAt(from))
                                                    updateOrder(next)
                                                }
                                            }
                                        },
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    navTabOrder.forEachIndexed { index, tab ->
                                        val isPicked = pickedTab == tab
                                        val itemShape = RoundedCornerShape(18.dp)
                                        Surface(
                                            shape = itemShape,
                                            color = if (isPicked) MaterialTheme.colorScheme.primaryContainer
                                            else MaterialTheme.colorScheme.surfaceContainerHigh,
                                            modifier = Modifier
                                                .weight(1f)
                                                .zIndex(if (isPicked) 1f else 0f)
                                                .graphicsLayer {
                                                    if (isPicked) {
                                                        translationX = fingerX - (index + .5f) * orderWidth / navTabOrder.size
                                                        scaleX = 1.04f
                                                        scaleY = 1.04f
                                                    }
                                                }
                                                .border(
                                                    width = if (isPicked) 2.dp else 1.dp,
                                                    color = if (isPicked) MaterialTheme.colorScheme.primary
                                                    else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f),
                                                    shape = itemShape
                                                )
                                                .clip(itemShape)

                                        ) {
                                            Column(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(horizontal = 8.dp, vertical = 12.dp),
                                                horizontalAlignment = Alignment.CenterHorizontally
                                            ) {
                                                Box(
                                                    modifier = Modifier
                                                        .size(20.dp)
                                                        .clip(CircleShape)
                                                        .background(
                                                            if (isPicked) MaterialTheme.colorScheme.primary
                                                            else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.1f)
                                                        ),
                                                    contentAlignment = Alignment.Center
                                                ) {
                                                    Text(
                                                        text = "${index + 1}",
                                                        style = MaterialTheme.typography.labelSmall,
                                                        fontWeight = FontWeight.Bold,
                                                        color = if (isPicked) MaterialTheme.colorScheme.onPrimary
                                                        else MaterialTheme.colorScheme.onSurfaceVariant
                                                    )
                                                }
                                                Spacer(Modifier.height(6.dp))
                                                Icon(
                                                    imageVector = tab.filled,
                                                    contentDescription = tab.getDisplayName(strings),
                                                    tint = if (isPicked) MaterialTheme.colorScheme.onPrimaryContainer
                                                    else MaterialTheme.colorScheme.primary,
                                                    modifier = Modifier.size(22.dp)
                                                )
                                                Spacer(Modifier.height(4.dp))
                                                Text(
                                                    text = tab.getDisplayName(strings),
                                                    style = MaterialTheme.typography.labelMedium,
                                                    fontWeight = if (isPicked) FontWeight.Bold else FontWeight.SemiBold,
                                                    color = if (isPicked) MaterialTheme.colorScheme.onPrimaryContainer
                                                    else MaterialTheme.colorScheme.onSurface,
                                                    maxLines = 1,
                                                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                            SettingsDivider()

                            ListItem(
                                colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                                headlineContent = { Text(strings.showNavBarLabelsTitle) },
                                supportingContent = { Text(strings.showNavBarLabelsDesc) },
                                leadingContent = { Icon(Icons.AutoMirrored.Filled.Label, contentDescription = null) },
                                trailingContent = {
                                    Switch(
                                        checked = showNavBarLabels,
                                        onCheckedChange = onToggleShowNavBarLabels
                                    )
                                }
                            )

                        }
                    }
                    Spacer(Modifier.height(16.dp))
                    Surface(shape=RoundedCornerShape(24.dp),color=MaterialTheme.colorScheme.surfaceContainerLow){
                        Column {
                            com.lormusic.app.ui.components.ServiceNavOrderEditor("YouTube Music",ytNavTabOrder,com.lormusic.app.ui.components.DEFAULT_YT_TAB_ORDER,{it.getDisplayName(strings)},{it.filled},onUpdateYtNavTabOrder)
                            SettingsDivider()
                            com.lormusic.app.ui.components.ServiceNavOrderEditor("SoundCloud",scNavTabOrder,com.lormusic.app.ui.components.DEFAULT_SC_TAB_ORDER,{it.getDisplayName(strings)},{it.filled},onUpdateScNavTabOrder)
                        }
                    }
                }

                @Composable
                fun PlaybackContent() {
                    Spacer(Modifier.height(8.dp))
                    Surface(
                        shape = RoundedCornerShape(24.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow
                    ) {
                        Column {
                            val mixPrefs = remember { com.lormusic.app.service.autoMixPreferences(context) }
                            var mixEnabled by remember { mutableStateOf(mixPrefs.getBoolean("enabled", false)) }
                            ListItem(
                                colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                                headlineContent = { Text("AutoMix") },
                                supportingContent = { Text(beta190Text("Сводит треки по ритму, как диджей. Работает прямо на телефоне", "Mixes tracks beat to beat, like a DJ. Runs on the phone itself", "Зводить треки за ритмом, як діджей. Працює прямо на телефоні", "Mischt Titel im Takt wie ein DJ. Läuft direkt auf dem Handy", "Łączy utwory w rytmie, jak DJ. Działa na samym telefonie")) },
                                leadingContent = { Icon(Icons.Filled.GraphicEq, null) },
                                trailingContent = { Switch(mixEnabled, {
                                    mixEnabled = it
                                    mixPrefs.edit().putBoolean("enabled", it).apply()
                                }) }
                            )
                            if (mixEnabled) {
                                var pick by remember { mutableStateOf(mixPrefs.getBoolean("pick", true)) }
                                SettingsDivider()
                                ListItem(
                                    colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                                    headlineContent = { Text(beta190Text("Подбирать следующий трек", "Choose the next track", "Підбирати наступний трек", "Nächsten Titel aussuchen", "Dobieraj następny utwór")) },
                                    supportingContent = { Text(beta190Text("Из очереди: та же или близкая тональность и самый близкий BPM. Треки из сети — только по Wi-Fi", "From the queue: the same key or a close one and the nearest BPM. Tracks from the network only on Wi-Fi", "Із черги: та сама або близька тональність і найближчий BPM. Треки з мережі — лише через Wi-Fi", "Aus der Warteschlange: gleiche oder nahe Tonart und die nächsten BPM. Titel aus dem Netz nur über WLAN", "Z kolejki: ta sama lub bliska tonacja i najbliższe BPM. Utwory z sieci tylko przez Wi-Fi")) },
                                    leadingContent = { Icon(Icons.Filled.AutoAwesome, null) },
                                    trailingContent = { Switch(pick, { pick = it; mixPrefs.edit().putBoolean("pick", it).apply() }) }
                                )
                                if (pick) {
                                    var recommend by remember { mutableStateOf(mixPrefs.getBoolean("recommend", true)) }
                                    SettingsDivider()
                                    ListItem(
                                        colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                                        headlineContent = { Text(beta190Text("Рекомендованные треки", "Recommended songs", "Рекомендовані треки", "Empfohlene Titel", "Polecane utwory")) },
                                        supportingContent = { Text(beta190Text("Если в очереди ничего не подходит по BPM, AutoMix возьмёт похожий трек с телефона, а по Wi-Fi — из YouTube Music или SoundCloud", "When nothing in the queue fits by BPM, AutoMix takes a similar song from the phone, and on Wi-Fi from YouTube Music or SoundCloud", "Якщо в черзі нічого не підходить за BPM, AutoMix візьме схожий трек із телефона, а через Wi-Fi — з YouTube Music або SoundCloud", "Wenn nichts in der Warteschlange zu den BPM passt, nimmt AutoMix einen ähnlichen Titel vom Handy, im WLAN auch von YouTube Music oder SoundCloud", "Gdy nic w kolejce nie pasuje do BPM, AutoMix weźmie podobny utwór z telefonu, a przez Wi-Fi z YouTube Music lub SoundCloud")) },
                                        leadingContent = { Icon(Icons.Filled.QueueMusic, null) },
                                        trailingContent = { Switch(recommend, { recommend = it; mixPrefs.edit().putBoolean("recommend", it).apply() }) }
                                    )
                                }
                            }
                            if (com.lormusic.app.data.LyricWords.possible(context)) {
                                val words = com.lormusic.app.data.LyricWords
                                var on by remember { mutableStateOf(words.enabled(context)) }
                                LaunchedEffect(Unit) { words.refresh(context) }
                                SettingsDivider()
                                ListItem(
                                    colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                                    headlineContent = { Text(beta190Text("Текст слово в слово", "Lyrics word by word", "Текст слово в слово", "Songtext Wort für Wort", "Tekst słowo po słowie")) },
                                    supportingContent = {
                                        val size = "${words.megabytes} MB"
                                        Text(when {
                                            on && words.state == com.lormusic.app.data.LyricWords.State.LOADING -> beta190Text("Загружаю модель", "Loading the model", "Завантажую модель", "Modell wird geladen", "Pobieram model") + " · ${(words.loaded * 100).toInt()}%"
                                            on && words.state == com.lormusic.app.data.LyricWords.State.FAILED -> beta190Text("Модель не загрузилась. Нажми, чтобы попробовать ещё раз", "The model did not load. Tap to try again", "Модель не завантажилася. Натисни, щоб спробувати ще раз", "Das Modell wurde nicht geladen. Zum Wiederholen tippen", "Model się nie pobrał. Dotknij, aby spróbować ponownie")
                                            else -> beta190Text("ИИ на телефоне слушает песню и находит время каждого слова, если его нет ни на одном сайте", "AI on the phone listens to the song and finds the time of every word when no site has it", "ШІ на телефоні слухає пісню і знаходить час кожного слова, якщо його немає на жодному сайті", "KI auf dem Handy hört den Song und findet die Zeit jedes Wortes, wenn keine Seite sie hat", "AI w telefonie słucha utworu i znajduje czas każdego słowa, gdy nie ma go żadna strona") + if (on) "" else " · $size"
                                        })
                                    },
                                    leadingContent = { Icon(Icons.Filled.AutoAwesome, null) },
                                    trailingContent = { Switch(on, { on = it; words.enable(context, it) }) },
                                    modifier = Modifier.clickable(enabled = on && words.state == com.lormusic.app.data.LyricWords.State.FAILED) { words.enable(context, true) }
                                )
                            }
                            SettingsDivider()
                            LyricLibraryItem()
                            SettingsDivider()
                            var goesOn by remember { mutableStateOf(com.lormusic.app.service.Suggestions.goesOn(context)) }
                            ListItem(
                                colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                                headlineContent = { Text(beta190Text("Музыка не кончается", "The music goes on", "Музика не закінчується", "Die Musik geht weiter", "Muzyka się nie kończy")) },
                                supportingContent = { Text(beta190Text("Когда очередь кончится, играют похожие треки. Для подбора названия песен уходят в ListenBrainz и YouTube Music, без имени и аккаунта.", "After the queue similar songs play. To find them, song names go to ListenBrainz and YouTube Music, without your name or account.", "Коли черга закінчиться, грають схожі треки. Для добору назви пісень ідуть у ListenBrainz і YouTube Music, без імені та акаунта.", "Nach der Warteschlange laufen ähnliche Titel. Dafür gehen Titelnamen an ListenBrainz und YouTube Music, ohne Namen und Konto.", "Po kolejce grają podobne utwory. Do ich znalezienia nazwy utworów trafiają do ListenBrainz i YouTube Music, bez nazwy i konta.")) },
                                leadingContent = { Icon(Icons.Filled.QueueMusic, null) },
                                trailingContent = { Switch(goesOn, { goesOn = it; com.lormusic.app.service.Suggestions.goOn(context, it) }) }
                            )
                            SettingsDivider()
                            ListItem(
                                colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                                headlineContent = { Text(beta190Text("Кнопки плеера", "Player buttons", "Кнопки плеєра", "Player-Tasten", "Przyciski odtwarzacza")) },
                                supportingContent = { Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    for (ios in listOf(true, false)) FilterChip(com.lormusic.app.ui.components.PlayerButtons.ios(context) == ios, { com.lormusic.app.ui.components.PlayerButtons.ios(context, ios) }, { Text(if (ios) "iOS" else "Material") },
                                        leadingIcon = { com.lormusic.app.ui.components.SkipIcon(true, null, Modifier.size(20.dp), ios = ios) })
                                } },
                                leadingContent = { com.lormusic.app.ui.components.SkipIcon(true, null, Modifier.size(24.dp)) }
                            )
                            SettingsDivider()
                            ListItem(
                                colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                                headlineContent = { Text(strings.betaDynamicPlaybackContextTitle) },
                                supportingContent = { Text(strings.betaDynamicPlaybackContextDesc) },
                                leadingContent = { Icon(Icons.Filled.AutoAwesome, contentDescription = null) },
                                trailingContent = {
                                    Switch(
                                        checked = betaDynamicPlaybackContext,
                                        onCheckedChange = onToggleBetaDynamicPlaybackContext
                                    )
                                }
                            )
                            SettingsDivider()
                            ListItem(
                                colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                                headlineContent = { Text(strings.equalizerTitle) },
                                supportingContent = { Text(if (prefs.getEqualizerEnabled()) strings.equalizerStatusEnabled else strings.equalizerStatusDisabled) },
                                leadingContent = { Icon(Icons.Filled.GraphicEq, contentDescription = null) },
                                modifier = Modifier.clickable { showEqualizerSheet = true }
                            )
                            SettingsDivider()
                            ListItem(
                                colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                                headlineContent = { Text(beta190Text("Звук и эффекты", "Sound and effects", "Звук та ефекти", "Klang und Effekte", "Dźwięk i efekty")) },
                                supportingContent = { Text(beta190Text("Улучшение звука, реверберация, хорус и другое", "Better sound, reverb, chorus and more", "Покращення звуку, реверберація, хорус та інше", "Besserer Klang, Hall, Chorus und mehr", "Lepszy dźwięk, pogłos, chorus i więcej")) },
                                leadingContent = { Icon(Icons.Outlined.SpatialAudio, null) },
                                modifier = Modifier.clickable { showEffectsSheet = true }
                            )
                            SettingsDivider()
                            ListItem(
                                colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                                headlineContent = { Text(strings.playerSwipeTitle) },
                                supportingContent = { Text(strings.playerSwipeDesc) },
                                leadingContent = { Icon(Icons.Filled.Swipe, contentDescription = null) },
                                trailingContent = {
                                    Switch(
                                        checked = enablePlayerSwipe,
                                        onCheckedChange = onTogglePlayerSwipe
                                    )
                                }
                            )
                            SettingsDivider()
                            ListItem(
                                colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                                headlineContent = { Text(strings.dynamicPlayerColorsTitle) },
                                supportingContent = { Text(strings.dynamicPlayerColorsDesc) },
                                leadingContent = { Icon(Icons.Filled.InvertColors, contentDescription = null) },
                                trailingContent = {
                                    Switch(
                                        checked = useDynamicPlayerColors,
                                        onCheckedChange = onToggleDynamicPlayerColors
                                    )
                                }
                            )
                            SettingsDivider()
                            ListItem(
                                colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                                headlineContent = { Text(beta190Text("Стиль ползунка трека", "Track slider style", "Стиль повзунка треку", "Stil des Wiedergabereglers", "Styl suwaka utworu")) },
                                supportingContent = { Text(beta190Text("Выберите оформление дорожки воспроизведения", "Choose a playback slider style", "Виберіть оформлення доріжки відтворення", "Wähle einen Stil für den Wiedergaberegler", "Wybierz styl suwaka odtwarzania")) },
                                leadingContent = { Icon(Icons.Filled.Waves, null) }
                            )
                            val sliderStyles = listOf("Material 3 Expressive",
                                beta190Text("Волнистый", "Wavy", "Хвилястий", "Wellig", "Falisty"),
                                beta190Text("Классический", "Classic", "Класичний", "Klassisch", "Klasyczny"))
                            val selectedStyle = if (classicSlider) 2 else if (useSquigglySlider) 1 else 0
                            sliderStyles.forEachIndexed { index, label ->
                                val styling = MaterialTheme.colorScheme
                                Surface(
                                    onClick = {
                                        savePlayerBetaOption(context, "classic_slider", index == 2)
                                        onToggleSquigglySlider(index == 1)
                                    },
                                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 3.dp),
                                    shape = RoundedCornerShape(18.dp),
                                    border = androidx.compose.foundation.BorderStroke(
                                        if (index == selectedStyle) 2.dp else 1.dp,
                                        if (index == selectedStyle) styling.primary else styling.outlineVariant
                                    ),
                                    color = styling.surfaceContainerLow
                                ) {
                                    Row(Modifier.padding(horizontal = 12.dp, vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
                                        Column(Modifier.weight(1f)) {
                                            Text(label, fontWeight = FontWeight.SemiBold)
                                            if (index == 0) Slider(.47f, {}, enabled = false)
                                            else com.lormusic.app.ui.components.SquigglySlider(
                                                { .47f }, 0f..1f, index == 1, {}, {}, enabled = false, classic = index == 2
                                            )
                                        }
                                        RadioButton(selected = index == selectedStyle, onClick = null, modifier = Modifier.padding(start = 12.dp))
                                    }
                                }
                            }
                            SettingsDivider()
                            ListItem(
                                colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                                headlineContent = { Text(strings.sleepTimerTitle) },
                                supportingContent = {
                                    val status = sleepTimerRemainingSec?.let {
                                        formatDurationShort(it * 1000L)
                                    } ?: strings.sleepTimerOff
                                    Text(status)
                                },
                                leadingContent = { Icon(Icons.Filled.Bedtime, contentDescription = null) },
                                modifier = Modifier.clickable { showSleepDialog = true }
                            )
                            SettingsDivider()
                            ListItem(
                                colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                                headlineContent = { Text(strings.backgroundPlaybackTitle) },
                                supportingContent = { Text(strings.backgroundPlaybackDesc) },
                                leadingContent = { Icon(Icons.Filled.ElectricBolt, contentDescription = null) },
                                trailingContent = {
                                    Icon(
                                        if (isIgnoringBattery) Icons.Filled.Check else Icons.Filled.ChevronRight,
                                        contentDescription = null,
                                        tint = if (isIgnoringBattery) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f)
                                    )
                                },
                                modifier = Modifier.clickable {
                                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                                        try {
                                            val intent = Intent(android.provider.Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
                                            context.startActivity(intent)
                                        } catch (_: Exception) {
                                            val intent = Intent(android.provider.Settings.ACTION_SETTINGS)
                                            context.startActivity(intent)
                                        }
                                    }
                                }
                            )
                        }
                    }
                }

                @Composable
                fun LiquidGlassContent() {
                    com.lormusic.app.ui.components.GlassLookSettings(glassTint, onGlassTintChange, glassTransparency)
                    Spacer(Modifier.height(20.dp))
                    Surface(shape=RoundedCornerShape(24.dp),color=MaterialTheme.colorScheme.surfaceContainerLow) { Column {
                            ListItem(
                                colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                                headlineContent = { Text(strings.liquidGlassTitle) },
                                supportingContent = {
                                    Text(
                                        if (isLiquidGlassSupported) {
                                            strings.liquidGlassDescSupported
                                        } else {
                                            "${strings.liquidGlassUnavailableTitle}. Android ${Build.VERSION.RELEASE}"
                                        }
                                    )
                                },
                                leadingContent = { Icon(Icons.Filled.AutoFixNormal, contentDescription = null) },
                                trailingContent = {
                                    Switch(
                                        checked = useLiquidGlass,
                                        onCheckedChange = { checked ->
                                            if (!isLiquidGlassSupported) {
                                                showLiquidGlassWarning = "${strings.liquidGlassUnavailableTitle}. Android ${Build.VERSION.RELEASE}"
                                            } else {
                                                onToggleLiquidGlass(checked)
                                            }
                                        }
                                    )
                                }
                            )
                            SettingsDivider()
                            val joinedNav by remember(context) { com.lormusic.app.ui.components.liquidGlassJoinedNavPreference(context) }
                            ListItem(
                                colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                                headlineContent = { Text(beta190Text("Поиск внутри дока", "Search inside the dock", "Пошук усередині дока", "Suche im Dock", "Wyszukiwanie w docku")) },
                                supportingContent = { Text(beta190Text("Кнопка поиска становится вкладкой дока", "The search button becomes a dock tab", "Кнопка пошуку стає вкладкою дока", "Die Suche wird ein Tab im Dock", "Przycisk wyszukiwania staje się kartą docka")) },
                                leadingContent = { Icon(Icons.Filled.Search, contentDescription = null) },
                                trailingContent = { Switch(checked = joinedNav, onCheckedChange = { com.lormusic.app.ui.components.setLiquidGlassJoinedNav(context, it) }) }
                            )
                    } }
                    Spacer(Modifier.height(12.dp))
                    com.lormusic.app.ui.components.GlassTransparencySettings(
                        percent = glassTransparency,
                        onPercentChange = onGlassTransparencyChange,
                        tint = glassTint,
                        snow = dockSnow,
                        onSnowChange = onDockSnowChange,
                        tabOrder = navTabOrder,
                        showLabels = showNavBarLabels,
                        showSearchButton = true
                    )
                    Spacer(Modifier.height(12.dp))
                }

                @Composable
                fun BetaContent() {
                    Spacer(Modifier.height(8.dp))
                    Surface(
                        shape = RoundedCornerShape(24.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow
                    ) {
                        Column {
                            if (betaTesterJokesUnlocked) {
                                ListItem(
                                    colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                                    headlineContent = { Text("приколы для бета тестеров") },
                                    supportingContent = { Text("сурге лох лорванс топ") },
                                    leadingContent = {
                                        Icon(painterResource(R.drawable.ic_beta_clawd), contentDescription = null)
                                    },
                                    trailingContent = {
                                        Switch(checked = betaTesterJokes, onCheckedChange = onToggleBetaTesterJokes)
                                    },
                                )
                            } else {
                                val accessStrings = if (strings === com.lormusic.app.model.StringsRandom) {
                                    com.lormusic.app.model.StringsRu
                                } else {
                                    strings
                                }
                                ListItem(
                                    colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                                    headlineContent = { Text(accessStrings.betaText("betaJokesAccess")) },
                                    leadingContent = { Icon(Icons.Filled.Lock, contentDescription = null) },
                                    trailingContent = {
                                        Switch(checked = false, onCheckedChange = { showBetaTesterPassword = true })
                                    },
                                    modifier = Modifier.clickable { showBetaTesterPassword = true },
                                )
                            }
                            SettingsDivider()

                            ListItem(
                                colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                                headlineContent = { BetaHeadline(strings.betaHideDividersTitle) },
                                supportingContent = { Text(strings.betaHideDividersDesc) },
                                leadingContent = { Icon(Icons.Filled.LineWeight, contentDescription = null) },
                                trailingContent = {
                                    Switch(
                                        checked = betaHideDividers,
                                        onCheckedChange = onToggleBetaHideDividers
                                    )
                                }
                            )
                        }
                    }
                }

                @Composable
                fun SystemContent() {
                    var updateRow by remember { mutableStateOf<androidx.compose.ui.layout.LayoutCoordinates?>(null, neverEqualPolicy()) }
                    var confirmGithub by rememberSaveable { mutableStateOf(false) }
                    val repository = com.lormusic.app.ui.components.APP_REPOSITORY
                    var page by rememberSaveable { mutableStateOf<String?>(null) }
                    page?.let { com.lormusic.app.browser.PageDialog(it) { page = null } }
                    val scheme = MaterialTheme.colorScheme
                    val tint = androidx.compose.ui.graphics.lerp(scheme.primary, glow, .55f)
                    val card = androidx.compose.ui.graphics.lerp(scheme.surfaceContainer, glow, .10f).copy(alpha = .85f)

                    if (confirmGithub) SwiftAlert(
                        title = systemLabels.openGithub,
                        message = repository,
                        confirmLabel = systemLabels.open,
                        cancelLabel = systemLabels.cancel,
                        onConfirm = {
                            confirmGithub = false
                            page = repository
                        },
                        onDismiss = { confirmGithub = false },
                    )

                    @Composable
                    fun Entry(title: String, icon: androidx.compose.ui.graphics.vector.ImageVector, detail: String? = null, githubMark: Boolean = false, action: () -> Unit) {
                        ListItem(
                            headlineContent = { Text(title, fontWeight = FontWeight.SemiBold) },
                            supportingContent = detail?.let { { Text(it) } },
                            leadingContent = {
                                if (githubMark) Icon(painterResource(R.drawable.ic_github_mark), null, tint = tint)
                                else Icon(icon, null, tint = tint)
                            },
                            trailingContent = { Icon(Icons.Filled.ChevronRight, null) },
                            colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                            modifier = Modifier.clickable(onClick = action)
                        )
                    }

                    val systemShape = RoundedCornerShape(24.dp)
                    val glassCards = useLiquidGlass && !pureMaterialYou && com.lormusic.app.ui.components.isLiquidGlassSupported()
                    @Composable
                    fun cardChrome(): Modifier = when {
                        glassCards -> Modifier.systemGlass(
                            style = com.lormusic.app.ui.components.headerGlassStyle(enableBlur).copy(surface = card.copy(alpha = .22f), fallbackSurface = card.copy(alpha = .38f)),
                            shape = systemShape,
                            interaction = io.github.ntvien.liquidglass.rememberGlassInteraction(stretchCards = true)
                        )
                        enableBlur && !pureMaterialYou -> Modifier.liquidGlassBubble(systemShape, systemHaze, true, false)
                        else -> Modifier
                    }
                    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        Column(
                            Modifier.fillMaxWidth().padding(vertical = 32.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            AppIconVectorPreview(selectedAppIcon, size = 112.dp, cornerRadius = 27.dp, modifier = Modifier.parallax(8.dp, lean = 12f).meltAnchor(melt(SettingsCategory.SYSTEM)).clickable {
                                logoTaps++
                                if (logoTaps == 10) awards.award(32)
                                if (logoTaps == 12) { developerMenu = true; awards.award(39); logoTaps = 0 }
                            })
                            Spacer(Modifier.height(14.dp))
                            Text("AkeHook", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                            Text(currentAppVersion, color = scheme.onSurfaceVariant, modifier = Modifier.clickable {
                                aboutClickCount++
                                if (aboutClickCount == 10 || aboutClickCount == 20) {
                                    playScreamSound()
                                    easterEggStage = if (aboutClickCount == 10) 1 else 2
                                }
                            })
                        }
                        Surface(modifier = cardChrome().onGloballyPositioned { updateRow = it }, shape = systemShape, color = if (glassCards || enableBlur && !pureMaterialYou) Color.Transparent else card) {
                            Entry(com.lormusic.app.beta190Text("Обновление ПО", "Software Update", "Оновлення ПЗ", "Softwareupdate", "Uaktualnienia"), Icons.Filled.Sync) {
                                com.lormusic.app.ui.components.SoftwareUpdateOrigin.row = updateRow?.takeIf { it.isAttached }?.boundsInRoot()
                                onCheckForUpdates()
                            }
                        }
                        Surface(modifier = cardChrome(), shape = systemShape, color = if (glassCards || enableBlur && !pureMaterialYou) Color.Transparent else card) {
                            Column {
                                Entry(strings.languageTitle, Icons.Filled.Language, appLanguage.getLabel(strings)) { showLanguageDialog = true }
                                SettingsDivider()
                                Entry(strings.backupTitle, Icons.Filled.Backup, strings.backupDesc) { showBackupDialog = true }
                            }
                        }
                        Surface(modifier = cardChrome(), shape = systemShape, color = if (glassCards || enableBlur && !pureMaterialYou) Color.Transparent else card) {
                            Column { com.lormusic.app.ui.components.NoticeSettings { SettingsDivider() } }
                        }
                        Surface(modifier = cardChrome(), shape = systemShape, color = if (glassCards || enableBlur && !pureMaterialYou) Color.Transparent else card) {
                            Column {
                                Entry("GitHub", Icons.Filled.Code, systemLabels.source, githubMark = true) { confirmGithub = true }
                                SettingsDivider()
                                Entry(systemLabels.license, Icons.Filled.Balance, "GNU General Public License v3.0") { onOpenSystemDocument(com.lormusic.app.ui.components.SystemDocument.LICENSE) }
                                SettingsDivider()
                                Entry(com.lormusic.app.beta190Text("Тур по новинкам", "Tour of what's new", "Тур новинками", "Tour der Neuheiten", "Przegląd nowości"),
                                    Icons.Filled.PhoneIphone, com.lormusic.app.beta190Text("Показать ещё раз", "Show it again", "Показати ще раз", "Noch einmal zeigen", "Pokaż jeszcze raz")) { onOpenTour() }
                                SettingsDivider()
                                Entry(systemLabels.history, Icons.Filled.Description, systemLabels.whatsNew) { onOpenSystemDocument(com.lormusic.app.ui.components.SystemDocument.CHANGELOG) }
                            }
                        }
                    }
                }

                @Composable
                fun SettingsCategories() {
                            Column {
                                ProfileCard { activeCategory = SettingsCategory.VERIFICATION }
                                Spacer(Modifier.height(16.dp))
                                var playing by rememberSaveable { mutableStateOf(false) }
                                com.lormusic.app.checkers.CheckersCard { playing = true }
                                if (playing) com.lormusic.app.checkers.CheckersDialog { playing = false }
                                Spacer(Modifier.height(16.dp))
                                Surface(
                                    shape = RoundedCornerShape(24.dp),
                                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column {
                                        val primary = MaterialTheme.colorScheme.primary
                                        val secondary = MaterialTheme.colorScheme.secondary
                                        val tertiary = MaterialTheme.colorScheme.tertiary
                                        val badgeShape = RoundedCornerShape(
                                            topStart = 20.dp,
                                            topEnd = 16.dp,
                                            bottomEnd = 20.dp,
                                            bottomStart = 18.dp
                                        )
                                        @Composable
                                        fun CategoryIconBadge(
                                            icon: androidx.compose.ui.graphics.vector.ImageVector,
                                            tintA: Color,
                                            tintB: Color
                                        ) {
                                            val richA = if (tintA.luminance() > 0.42f) {
                                                androidx.compose.ui.graphics.lerp(tintA, Color(0xFF171B24), 0.44f)
                                            } else tintA
                                            val richB = if (tintB.luminance() > 0.42f) {
                                                androidx.compose.ui.graphics.lerp(tintB, Color(0xFF171B24), 0.44f)
                                            } else tintB
                                            Box(
                                                modifier = Modifier
                                                    .size(44.dp)
                                                    .clip(badgeShape)
                                                    .background(
                                                        androidx.compose.ui.graphics.Brush.linearGradient(
                                                            listOf(richA, richB)
                                                        )
                                                    ),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Icon(
                                                    imageVector = icon,
                                                    contentDescription = null,
                                                    tint = Color.White,
                                                    modifier = Modifier.size(22.dp)
                                                )
                                            }
                                        }

                                        ListItem(
                                colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                                            headlineContent = { Text(strings.settingsCategoryAppearance, fontWeight = FontWeight.SemiBold) },
                                            supportingContent = { Text(strings.settingsCategoryAppearanceDesc) },
                                            leadingContent = {
                                                CategoryIconBadge(
                                                    icon = Icons.Filled.Palette,
                                                    tintA = primary.copy(alpha = 0.92f),
                                                    tintB = androidx.compose.ui.graphics.lerp(primary, secondary, 0.35f)
                                                )
                                            },
                                            trailingContent = { Icon(Icons.Filled.ChevronRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f)) },
                                            modifier = Modifier.clickable { activeCategory = SettingsCategory.APPEARANCE }
                                        )
                                        SettingsDivider()
                                        ListItem(
                                            colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                                            headlineContent = { Text("iOS-свифтер", fontWeight = FontWeight.SemiBold) },
                                            supportingContent = { Text(beta190Text("Если включишь, будет нативный интерфейс iOS исключительно без Material 3", "Switched on, there is a native iOS interface, entirely without Material 3", "Якщо ввімкнеш, буде нативний інтерфейс iOS винятково без Material 3", "Eingeschaltet gibt es eine native iOS-Oberfläche, ganz ohne Material 3", "Po włączeniu będzie natywny interfejs iOS, całkowicie bez Material 3")) },
                                            leadingContent = { CategoryIconBadge(Icons.Filled.PhoneIphone, Color(0xFFE8752A), Color(0xFFD9235B)) },
                                            trailingContent = { Switch(checked = iosSwifter, onCheckedChange = null) },
                                            modifier = Modifier.toggleable(iosSwifter, role = androidx.compose.ui.semantics.Role.Switch, onValueChange = onIosSwifterChange)
                                        )
                                        SettingsDivider()
                                        ListItem(
                                            colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                                            headlineContent = { Text("Void Linux", fontWeight = FontWeight.SemiBold) },
                                            supportingContent = { Text(beta190Text("Контейнер внутри приложения: через него приложение ходит в сеть", "A container inside the app: the way of the app into the network", "Контейнер усередині застосунку: через нього застосунок виходить у мережу", "Ein Container in der App: durch ihn geht die App ins Netz", "Kontener w aplikacji: przez niego aplikacja łączy się z siecią")) },
                                            leadingContent = { CategoryIconBadge(Icons.Filled.Terminal, Color(0xFF478061), Color(0xFF2B6E4F)) },
                                            trailingContent = { Icon(Icons.Filled.ChevronRight, null, tint = MaterialTheme.colorScheme.onSurface.copy(alpha = .5f)) },
                                            modifier = Modifier.clickable { activeCategory = SettingsCategory.VOID }
                                        )
                                        SettingsDivider()
                                        ListItem(
                                            colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                                            headlineContent = { Text("Liquid Glass", fontWeight = FontWeight.SemiBold) },
                                            supportingContent = { Text(strings.betaText("glassCategoryDesc")) },
                                            leadingContent = {
                                                Image(
                                                    painter = androidx.compose.ui.res.painterResource(com.lormusic.app.R.drawable.ic_liquid_glass_settings),
                                                    contentDescription = null,
                                                    modifier = Modifier.size(44.dp),
                                                    colorFilter = androidx.compose.ui.graphics.ColorFilter.tint(primary, androidx.compose.ui.graphics.BlendMode.Modulate)
                                                )
                                            },
                                            trailingContent = { Icon(Icons.Filled.ChevronRight, null, tint = MaterialTheme.colorScheme.onSurface.copy(alpha = .5f)) },
                                            modifier = Modifier.clickable { activeCategory = SettingsCategory.LIQUID_GLASS }
                                        )
                                        SettingsDivider()
                                        ListItem(
                                colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                                            headlineContent = { Text(strings.betaText("materialDesign"), fontWeight = FontWeight.SemiBold) },
                                            supportingContent = { Text(strings.betaText("materialDesignDesc")) },
                                            leadingContent = {
                                                CategoryIconBadge(
                                                    icon = Icons.Filled.Layers,
                                                    tintA = androidx.compose.ui.graphics.lerp(primary, Color(0xFF3E8ED0), 0.25f),
                                                    tintB = androidx.compose.ui.graphics.lerp(primary, tertiary, 0.45f)
                                                )
                                            },
                                            trailingContent = { Icon(Icons.Filled.ChevronRight, null, tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f)) },
                                            modifier = Modifier.clickable { activeCategory = SettingsCategory.MATERIAL_YOU }
                                        )
                                        SettingsDivider()
                                        ListItem(
                                colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                                            headlineContent = { Text(strings.settingsCategoryNavigation, fontWeight = FontWeight.SemiBold) },
                                            supportingContent = { Text(strings.settingsCategoryNavigationDesc) },
                                            leadingContent = {
                                                CategoryIconBadge(
                                                    icon = Icons.Filled.Navigation,
                                                    tintA = androidx.compose.ui.graphics.lerp(primary, Color(0xFF4CA9B8), 0.32f),
                                                    tintB = androidx.compose.ui.graphics.lerp(secondary, Color(0xFF2D8C9E), 0.35f)
                                                )
                                            },
                                            trailingContent = { Icon(Icons.Filled.ChevronRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f)) },
                                            modifier = Modifier.clickable { activeCategory = SettingsCategory.NAVIGATION }
                                        )
                                        SettingsDivider()
                                        ListItem(
                                colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                                            headlineContent = { Text(strings.settingsCategoryPlayback, fontWeight = FontWeight.SemiBold) },
                                            supportingContent = { Text(strings.settingsCategoryPlaybackDesc) },
                                            leadingContent = {
                                                CategoryIconBadge(
                                                    icon = Icons.Filled.MusicNote,
                                                    tintA = androidx.compose.ui.graphics.lerp(primary, Color(0xFFB36CC4), 0.32f),
                                                    tintB = androidx.compose.ui.graphics.lerp(tertiary, primary, 0.4f)
                                                )
                                            },
                                            trailingContent = { Icon(Icons.Filled.ChevronRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f)) },
                                            modifier = Modifier.clickable { activeCategory = SettingsCategory.PLAYBACK }
                                        )
                                        SettingsDivider()
                                        ListItem(
                                            colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                                            headlineContent = { Text(beta190Text("Достижения", "Achievements", "Досягнення", "Erfolge", "Osiągnięcia"), fontWeight = FontWeight.SemiBold) },
                                            supportingContent = { Text(beta190Text("Награды и статистика прослушивания", "Awards and listening statistics", "Нагороди й статистика прослуховування", "Erfolge und Hörstatistik", "Nagrody i statystyki słuchania")) },
                                            leadingContent = {
                                                CategoryIconBadge(Icons.Filled.EmojiEvents, primary, androidx.compose.ui.graphics.lerp(primary, secondary, .35f))
                                            },
                                            trailingContent = { Icon(Icons.Filled.ChevronRight, null, tint = MaterialTheme.colorScheme.onSurface.copy(alpha = .5f)) },
                                            modifier = Modifier.clickable { activeCategory = SettingsCategory.ACHIEVEMENTS }
                                        )
                                        SettingsDivider()
                                        ListItem(
                                colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                                            headlineContent = { BetaHeadline(strings.settingsCategoryBeta) },
                                            supportingContent = { Text(strings.settingsCategoryBetaDesc) },
                                            leadingContent = {
                                                CategoryIconBadge(
                                                    icon = Icons.Filled.Science,
                                                    tintA = androidx.compose.ui.graphics.lerp(primary, Color(0xFF8B6CC4), 0.38f),
                                                    tintB = androidx.compose.ui.graphics.lerp(secondary, tertiary, 0.4f)
                                                )
                                            },
                                            trailingContent = { Icon(Icons.Filled.ChevronRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f)) },
                                            modifier = Modifier.clickable { activeCategory = SettingsCategory.BETA }
                                        )
                                        SettingsDivider()
                                        ListItem(
                                colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                                            headlineContent = { Text(strings.settingsCategorySystem, fontWeight = FontWeight.SemiBold) },
                                            supportingContent = { Text(strings.settingsCategorySystemDesc) },
                                            leadingContent = {
                                                CategoryIconBadge(
                                                    icon = Icons.Filled.Sync,
                                                    tintA = androidx.compose.ui.graphics.lerp(primary, Color(0xFF3E78D0), 0.3f),
                                                    tintB = primary.copy(alpha = 0.85f)
                                                )
                                            },
                                            trailingContent = { Icon(Icons.Filled.ChevronRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f)) },
                                            modifier = Modifier.clickable { activeCategory = SettingsCategory.SYSTEM }
                                        )
                                    }
                                }
                            }
                }

                Box(Modifier.fillMaxWidth()) {
                    if (backPreview > 0f && activeCategory != null) {
                        Box(Modifier.fillMaxWidth().clearAndSetSemantics {}.drawWithContent {
                            val reveal = com.lormusic.app.ui.components.backPreviewTranslation(
                                backPreview, screenWidthPx, minOf(screenWidthPx * .22f, 86.dp.toPx())
                            )
                            clipRect(right = (reveal - 20.dp.toPx()).coerceIn(0f, size.width)) { this@drawWithContent.drawContent() }
                        }) { SettingsCategories() }
                    }
                    AnimatedContent(
                        modifier = Modifier.then(if (activeCategory != null) previewOffset else Modifier).background(
                            if (backPreview > 0f && activeCategory != SettingsCategory.SYSTEM)
                                MaterialTheme.colorScheme.background else Color.Transparent
                        ),
                        targetState = activeCategory,
                        transitionSpec = {
                            if (backPreview > 1f || targetState == SettingsCategory.SYSTEM || initialState == SettingsCategory.SYSTEM) {
                                EnterTransition.None togetherWith ExitTransition.None
                            } else if (targetState != null && initialState == null) {
                                (slideInHorizontally(animationSpec = tween(280)) { width -> (width * 0.25f).toInt() } + fadeIn(animationSpec = tween(240)))
                                    .togetherWith(slideOutHorizontally(animationSpec = tween(240)) { width -> -(width * 0.2f).toInt() } + fadeOut(animationSpec = tween(180)))
                            } else if (targetState == null && initialState != null) {
                                (slideInHorizontally(animationSpec = tween(280)) { width -> -(width * 0.2f).toInt() } + fadeIn(animationSpec = tween(240)))
                                    .togetherWith(slideOutHorizontally(animationSpec = tween(240)) { width -> (width * 0.25f).toInt() } + fadeOut(animationSpec = tween(180)))
                            } else {
                                (fadeIn(animationSpec = tween(220))).togetherWith(fadeOut(animationSpec = tween(180)))
                            }
                        },
                        label = "settingsCategoryAnimation"
                    ) { category ->
                        if (category == null) {
                            SettingsCategories()
                        } else {
                            Column {
                                if (meltsIcon(category) && category != SettingsCategory.SYSTEM) {
                                    Box(Modifier.align(Alignment.CenterHorizontally).padding(top = 14.dp, bottom = 26.dp)
                                        .meltAnchor(melt(category)).size(88.dp))
                                }
                                when (category) {
                                    SettingsCategory.LIQUID_GLASS -> LiquidGlassContent()
                                    SettingsCategory.VOID -> com.lormusic.app.voids.VoidSettings()
                                    SettingsCategory.APPEARANCE -> AppearanceContent(includeIconSelector = true)
                                    SettingsCategory.MATERIAL_YOU -> MaterialYouContent()
                                    SettingsCategory.NAVIGATION -> NavigationContent()
                                    SettingsCategory.PLAYBACK -> PlaybackContent()
                                    SettingsCategory.ACHIEVEMENTS -> com.lormusic.app.AchievementSettings(awards, appLanguage.contentLanguageCode)
                                    SettingsCategory.VERIFICATION -> VerificationContent()
                                    SettingsCategory.BETA -> BetaContent()
                                    SettingsCategory.SYSTEM -> CompositionLocalProvider(
                                        io.github.ntvien.liquidglass.LocalGlassBackdrops provides systemBackdrops
                                    ) { SystemContent() }
                                }
                            }
                        }
                    }

                }

                Spacer(Modifier.height(210.dp))
            }
        }
        Box(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .then(if (activeCategory != null) previewOffset else Modifier)
                .fillMaxWidth()
                .clipToBounds()
                .onSizeChanged { size ->
                    profileHeaderHeight = with(headerDensity) { size.height.toDp() }
                    headerBottom.floatValue = size.height.toFloat()
                }
        ) {
            val title = if (activeCategory != null) when (activeCategory) {
                SettingsCategory.LIQUID_GLASS -> "Liquid Glass"
                SettingsCategory.VOID -> "Void Linux"
                SettingsCategory.APPEARANCE -> strings.settingsCategoryAppearance
                SettingsCategory.MATERIAL_YOU -> strings.betaText("materialDesign")
                SettingsCategory.NAVIGATION -> strings.settingsCategoryNavigation
                SettingsCategory.PLAYBACK -> strings.settingsCategoryPlayback
                SettingsCategory.ACHIEVEMENTS -> beta190Text("Достижения", "Achievements", "Досягнення", "Erfolge", "Osiągnięcia")
                SettingsCategory.VERIFICATION -> beta190Text("Аккаунт", "Account", "Акаунт", "Konto", "Konto")
                SettingsCategory.BETA -> strings.settingsCategoryBeta
                SettingsCategory.SYSTEM -> strings.settingsCategorySystem
                null -> strings.navSettings
            } else strings.navSettings
            val categoryIcon = activeCategory?.let(::settingsCategoryIcon) ?: Icons.Filled.MoreVert
            val plainHeader = activeCategory == SettingsCategory.SYSTEM
            if (expressiveHeader && activeCategory == null) {
                com.lormusic.app.ui.components.ExpressiveScreenHeader(
                    title = title,
                    onBack = { if (activeCategory != null) activeCategory = null else onBackToLibrary() },
                    onAction = { showBackupDialog = true }
                )
            } else {
                val headerBackdrop = if (plainHeader) systemBackdrops else io.github.ntvien.liquidglass.LocalGlassBackdrops.current
                CompositionLocalProvider(io.github.ntvien.liquidglass.LocalGlassBackdrops provides headerBackdrop) {
                com.lormusic.app.ui.components.LegacyScreenHeader(
                    title = title,
                    onBack = { if (activeCategory != null) activeCategory = null else onBackToLibrary() },
                    onAction = { showBackupDialog = true },
                    hazeState = hazeState, scrolledUnder = { scrollState.value / with(headerDensity) { 36.dp.toPx() } }, enableBlur = enableBlur,
                    useLiquidGlass = useLiquidGlass, plainHeader = plainHeader, actionIcon = categoryIcon,
                    buttonTint = if (plainHeader) glow else null,
                    titleAlpha = { activeCategory?.takeIf(::meltsIcon)?.let { melt(it).titleAlpha } ?: 1f }
                )
                }
            }
        }
        AnimatedContent(
            targetState = activeCategory,
            modifier = Modifier.matchParentSize().then(if (activeCategory != null) previewOffset else Modifier),
            transitionSpec = {
                if (backPreview > 1f || targetState == SettingsCategory.SYSTEM || initialState == SettingsCategory.SYSTEM) {
                    EnterTransition.None togetherWith ExitTransition.None
                } else fadeIn(tween(240)) togetherWith fadeOut(tween(180))
            },
            label = "settingsIconAnimation"
        ) { category ->
            if (category == SettingsCategory.SYSTEM) {
                com.lormusic.app.ui.components.MeltingIcon(melt(category), 112.dp, 27.dp, glow) {
                    AppIconVectorPreview(selectedAppIcon, size = 112.dp, cornerRadius = 0.dp)
                }
            } else if (category != null && meltsIcon(category)) {
                val from = MaterialTheme.colorScheme.primary
                val to = androidx.compose.ui.graphics.lerp(from, MaterialTheme.colorScheme.tertiary, .55f)
                com.lormusic.app.ui.components.MeltingIcon(melt(category), 88.dp, 26.dp, from) {
                    Box(Modifier.fillMaxSize().background(androidx.compose.ui.graphics.Brush.linearGradient(listOf(from, to))),
                        contentAlignment = Alignment.Center) {
                        Icon(settingsCategoryIcon(category), null, Modifier.size(42.dp), tint = MaterialTheme.colorScheme.onPrimary)
                    }
                }
            }
        }
    }
    if (showThemeDialog) {
        ThemeAutoUpdaterDialog(
            currentTheme = themeMode,
            enableBlur = enableBlur,
            onSelectTheme = { onChangeThemeMode(it) },
            onDismiss = { showThemeDialog = false }
        )
    }
    if (showAccentColorDialog) {
        com.lormusic.app.ui.components.AccentColorAutoUpdaterDialog(
            currentAccent = accentColor,
            useDynamicColor = useDynamicColor,
            enableBlur = enableBlur,
            onSelectDynamicColor = { onToggleDynamicColor(true) },
            onSelectAccent = { onChangeAccentColor(it) },
            onDismiss = { showAccentColorDialog = false }
        )
    }
    if (showSpeedDialog) {
        PlaybackSpeedAutoUpdaterDialog(
            currentSpeed = playbackSpeed,
            enableBlur = enableBlur,
            onSelectSpeed = { onChangePlaybackSpeed(it) },
            onDismiss = { showSpeedDialog = false }
        )
    }
    if (showSleepDialog) {
        com.lormusic.app.swiftui.SwiftSleepTimer(sleepTimerRemainingSec, onSetSleepTimer) { showSleepDialog = false }
    }
    if (showLiquidGlassWarning != null) {
        SwiftAlert(
            title = strings.liquidGlassUnavailableTitle,
            message = showLiquidGlassWarning.orEmpty(),
            confirmLabel = strings.understood,
            onConfirm = { showLiquidGlassWarning = null },
            onDismiss = { showLiquidGlassWarning = null },
        )
    }
    if (showLanguageDialog) {
        FullWindowDialog(
            onDismissRequest = { showLanguageDialog = false },
            properties = DialogProperties(
                usePlatformDefaultWidth = false,
                decorFitsSystemWindows = false,
                dismissOnBackPress = true,
                dismissOnClickOutside = true
            )
        ) {
            val surfaceContainerHigh = MaterialTheme.colorScheme.surfaceContainerHigh
            val outlineVariant = MaterialTheme.colorScheme.outlineVariant
            val backdropColor = if (enableBlur) Color.Black.copy(alpha = 0.55f) else Color.Black.copy(alpha = 0.75f)
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(backdropColor)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) { showLanguageDialog = false },
                contentAlignment = Alignment.BottomCenter
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 16.dp, end = 16.dp, bottom = 16.dp)
                        .padding(bottom = LocalDialogBottomInset.current)
                        .clip(RoundedCornerShape(28.dp))
                        .background(if (enableBlur) surfaceContainerHigh.copy(alpha = 0.96f) else surfaceContainerHigh)
                        .border(1.dp, if (enableBlur) Color.White.copy(alpha = 0.18f) else outlineVariant.copy(alpha = 0.35f), RoundedCornerShape(28.dp))
                        .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {}
                        .padding(20.dp)
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Language,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(24.dp)
                            )
                            Spacer(Modifier.width(10.dp))
                            Text(
                                text = strings.languageTitle,
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                        com.lormusic.app.model.AppLanguage.entries.forEach { lang ->
                            val isSelected = appLanguage == lang
                            val itemBg = if (isSelected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f) else Color.Transparent
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(16.dp))
                                    .background(itemBg)
                                    .clickable {
                                        onSelectLanguage(lang)
                                        showLanguageDialog = false
                                    }
                                    .padding(horizontal = 12.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                RadioButton(
                                    selected = isSelected,
                                    onClick = {
                                        onSelectLanguage(lang)
                                        showLanguageDialog = false
                                    }
                                )
                                Spacer(Modifier.width(10.dp))
                                com.lormusic.app.ui.components.LanguageFlag(lang)
                                Spacer(Modifier.width(12.dp))
                                Text(
                                    text = lang.getLabel(strings),
                                    style = MaterialTheme.typography.bodyLarge,
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                                    color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                        FilledTonalButton(
                            onClick = { showLanguageDialog = false },
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(16.dp)
                        ) {
                            Text(strings.close)
                        }
                    }
                }
            }
        }
    }
    if (easterEggStage == 1) {
        FullWindowDialog(
            onDismissRequest = { easterEggStage = 0 },
            properties = DialogProperties(
                usePlatformDefaultWidth = false,
                decorFitsSystemWindows = false,
                dismissOnBackPress = true,
                dismissOnClickOutside = true
            )
        ) {
            val surfaceContainerHigh = MaterialTheme.colorScheme.surfaceContainerHigh
            val outlineVariant = MaterialTheme.colorScheme.outlineVariant
            val backdropColor = if (enableBlur) Color.Black.copy(alpha = 0.55f) else Color.Black.copy(alpha = 0.75f)
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(backdropColor)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) { easterEggStage = 0 },
                contentAlignment = Alignment.BottomCenter
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 16.dp, end = 16.dp, bottom = 16.dp)
                        .padding(bottom = LocalDialogBottomInset.current)
                        .clip(RoundedCornerShape(28.dp))
                        .background(if (enableBlur) surfaceContainerHigh.copy(alpha = 0.96f) else surfaceContainerHigh)
                        .border(1.dp, if (enableBlur) Color.White.copy(alpha = 0.18f) else outlineVariant.copy(alpha = 0.35f), RoundedCornerShape(28.dp))
                        .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {}
                        .padding(20.dp)
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = strings.easterEgg1Title,
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.ExtraBold,
                            color = MaterialTheme.colorScheme.error
                        )
                        Spacer(Modifier.height(12.dp))
                        Image(
                            painter = painterResource(id = R.drawable.easter_cat_1),
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(220.dp)
                                .clip(RoundedCornerShape(20.dp))
                        )
                        Spacer(Modifier.height(12.dp))
                        Text(
                            text = strings.easterEgg1Text,
                            style = MaterialTheme.typography.bodyMedium,
                            textAlign = TextAlign.Center
                        )
                        Spacer(Modifier.height(14.dp))
                        Button(
                            onClick = { easterEggStage = 0 },
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(strings.easterEgg1Button)
                        }
                    }
                }
            }
        }
    } else if (easterEggStage == 2) {
        FullWindowDialog(
            onDismissRequest = { easterEggStage = 0 },
            properties = DialogProperties(
                usePlatformDefaultWidth = false,
                decorFitsSystemWindows = false,
                dismissOnBackPress = true,
                dismissOnClickOutside = true
            )
        ) {
            val surfaceContainerHigh = MaterialTheme.colorScheme.surfaceContainerHigh
            val outlineVariant = MaterialTheme.colorScheme.outlineVariant
            val backdropColor = if (enableBlur) Color.Black.copy(alpha = 0.55f) else Color.Black.copy(alpha = 0.75f)
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(backdropColor)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) { easterEggStage = 0 },
                contentAlignment = Alignment.BottomCenter
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 16.dp, end = 16.dp, bottom = 16.dp)
                        .padding(bottom = LocalDialogBottomInset.current)
                        .clip(RoundedCornerShape(28.dp))
                        .background(if (enableBlur) surfaceContainerHigh.copy(alpha = 0.96f) else surfaceContainerHigh)
                        .border(1.dp, if (enableBlur) Color.White.copy(alpha = 0.18f) else outlineVariant.copy(alpha = 0.35f), RoundedCornerShape(28.dp))
                        .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {}
                        .padding(20.dp)
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = strings.easterEgg2Title,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Spacer(Modifier.height(12.dp))
                        Image(
                            painter = painterResource(id = R.drawable.easter_cat_2),
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(220.dp)
                                .clip(RoundedCornerShape(20.dp))
                        )
                        Spacer(Modifier.height(14.dp))
                        Text(
                            text = strings.easterEgg2Text,
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.Black,
                            color = MaterialTheme.colorScheme.error,
                            textAlign = TextAlign.Center
                        )
                        Spacer(Modifier.height(14.dp))
                        Button(
                            onClick = { easterEggStage = 0 },
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(strings.easterEgg2Button)
                        }
                    }
                }
            }
        }
    }
    if (showBetaTesterPassword && !betaTesterJokesUnlocked) {
        BetaTesterPasswordDialog(
            onUnlock = onUnlockBetaTesterJokes,
            onDismiss = { showBetaTesterPassword = false },
        )
    }
    if (showBackupDialog) {
        com.lormusic.app.ui.components.BackupDialogs(
            onExport = onExportBackup, onImport = onImportBackup,
            onDismiss = { showBackupDialog = false }
        )
    }
    if (showEffectsSheet) com.lormusic.app.ui.components.EffectsSheet { showEffectsSheet = false }
    if (showEqualizerSheet) {
        com.lormusic.app.ui.components.EqualizerSheet(
            onDismiss = { showEqualizerSheet = false }
        )
    }
}

private fun playScreamSound() {
    try {
        val sampleRate = 44100
        val durationMs = 600
        val numSamples = sampleRate * durationMs / 1000
        val buffer = ShortArray(numSamples)
        for (i in 0 until numSamples) {
            val t = i.toDouble() / sampleRate
            val progress = i.toDouble() / numSamples
            val freq = 800.0 + progress * 2400.0 + kotlin.math.sin(t * 150.0) * 180.0
            val angle = 2.0 * Math.PI * freq * t
            val amplitude = 32767.0 * (1.0 - progress * 0.15)
            val sample = (kotlin.math.sin(angle) * amplitude * 0.85).toInt().toShort()
            buffer[i] = sample
        }
        val track = android.media.AudioTrack.Builder()
            .setAudioAttributes(
                android.media.AudioAttributes.Builder()
                    .setUsage(android.media.AudioAttributes.USAGE_MEDIA)
                    .setContentType(android.media.AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()
            )
            .setAudioFormat(
                android.media.AudioFormat.Builder()
                    .setEncoding(android.media.AudioFormat.ENCODING_PCM_16BIT)
                    .setSampleRate(sampleRate)
                    .setChannelMask(android.media.AudioFormat.CHANNEL_OUT_MONO)
                    .build()
            )
            .setBufferSizeInBytes(buffer.size * 2)
            .setTransferMode(android.media.AudioTrack.MODE_STATIC)
            .build()
        track.write(buffer, 0, buffer.size)
        track.play()
    } catch (_: Exception) {
    }
}


@Composable
private fun BetaTesterPasswordDialog(onUnlock: (String) -> Boolean, onDismiss: () -> Unit) {
    val localStrings = LocalStrings.current
    val strings = if (localStrings === com.lormusic.app.model.StringsRandom) {
        com.lormusic.app.model.StringsRu
    } else {
        localStrings
    }
    var password by remember { mutableStateOf("") }
    var rejected by remember { mutableStateOf(false) }

    fun submit() {
        if (password.isEmpty()) return
        if (onUnlock(password)) onDismiss() else rejected = true
    }

    SwiftAlert(
        title = strings.betaText("betaJokesPasswordTitle"),
        confirmLabel = strings.betaText("betaJokesUnlock"),
        cancelLabel = strings.cancel,
        confirmEnabled = password.isNotEmpty(),
        onConfirm = { submit() },
        onDismiss = onDismiss,
        items = listOfNotNull(
            Items.field(strings.betaText("betaJokesPasswordLabel"), password, secret = true, wrong = rejected) { password = it; rejected = false },
            if (rejected) Items.wrong(strings.betaText("betaJokesPasswordError")) else null,
        ),
    )
}

private fun settingsCategoryIcon(category: SettingsCategory) = when (category) {
    SettingsCategory.APPEARANCE -> Icons.Filled.Palette
    SettingsCategory.LIQUID_GLASS -> Icons.Filled.Layers
    SettingsCategory.VOID -> Icons.Filled.Terminal
    SettingsCategory.MATERIAL_YOU -> Icons.Filled.ColorLens
    SettingsCategory.NAVIGATION -> Icons.Filled.Navigation
    SettingsCategory.PLAYBACK -> Icons.Filled.MusicNote
    SettingsCategory.ACHIEVEMENTS -> Icons.Filled.EmojiEvents
    SettingsCategory.VERIFICATION -> Icons.Filled.Verified
    SettingsCategory.BETA -> Icons.Filled.Science
    SettingsCategory.SYSTEM -> Icons.Filled.Sync
}

/** How many lyrics are on the phone, and the way to add one's own. */
@Composable
private fun LyricLibraryItem() {
    val context = LocalContext.current; val scope = rememberCoroutineScope(); val library = com.lormusic.app.data.LyricLibrary
    var added by remember { mutableStateOf<Int?>(null) }
    LaunchedEffect(Unit) { kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { library.count(context) } }
    val pick = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.OpenMultipleDocuments()) { files ->
        if (files.isNotEmpty()) scope.launch { added = library.add(context, files) }
    }
    ListItem(
        colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        headlineContent = { Text(beta190Text("Библиотека текстов", "Lyrics library", "Бібліотека текстів", "Songtext-Bibliothek", "Biblioteka tekstów")) },
        supportingContent = {
            Text(beta190Text("Работает без интернета. Нажми, чтобы добавить свои файлы .lrc", "Works without the internet. Tap to add your own .lrc files", "Працює без інтернету. Натисни, щоб додати свої файли .lrc", "Funktioniert ohne Internet. Zum Hinzufügen eigener .lrc-Dateien tippen", "Działa bez internetu. Dotknij, aby dodać własne pliki .lrc") + " · " +
                beta190Text("сохранено", "saved", "збережено", "gespeichert", "zapisano") + " ${library.size}" + (added?.let { " · " + beta190Text("добавлено", "added", "додано", "hinzugefügt", "dodano") + " $it" } ?: ""))
        },
        leadingContent = { Icon(Icons.Filled.LibraryMusic, null) },
        modifier = Modifier.clickable { pick.launch(arrayOf("*/*")) }
    )
}
