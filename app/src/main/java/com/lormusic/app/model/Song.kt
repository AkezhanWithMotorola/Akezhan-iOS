package com.lormusic.app.model

data class Song(
    val id: String,
    val title: String,
    val artist: String,
    val album: String,
    val durationMs: Long,
    val uri: String,
    val coverColorSeed: Int,
    val albumArtUri: String? = null,
    val isLocal: Boolean = false,
    val filePath: String? = null,
    val folderName: String = "Музыка",
    val dateAddedSec: Long = 0L,
    val genre: String = "",
    val year: String = "",
    val trackNumber: String = "",
    val customLyrics: String? = null,
    val isRemoteYt: Boolean = false,
    val isRemoteSc: Boolean = false
) {
    fun withOverride(ov: SongTagOverride?): Song {
        if (ov == null) return this
        return copy(
            title = ov.title.ifBlank { title },
            artist = ov.artist.ifBlank { artist },
            album = ov.album.ifBlank { album },
            genre = ov.genre.ifBlank { genre },
            year = ov.year.ifBlank { year },
            trackNumber = ov.trackNumber.ifBlank { trackNumber },
            albumArtUri = ov.albumArtUri ?: albumArtUri,
            customLyrics = ov.customLyrics ?: customLyrics
        )
    }
}

data class SongTagOverride(
    val songId: String,
    val title: String,
    val artist: String,
    val album: String,
    val genre: String = "",
    val year: String = "",
    val trackNumber: String = "",
    val albumArtUri: String? = null,
    val customLyrics: String? = null
)

data class TagFixProposal(
    val originalSong: Song,
    val proposedTitle: String,
    val proposedArtist: String,
    val proposedAlbum: String,
    val proposedYear: String = "",
    val proposedGenre: String = "",
    val proposedCoverUri: String? = null,
    val isAudioRecognized: Boolean = false,
    val reason: String = "",
    val isSelected: Boolean = true
)

data class LyricLine(
    val timeStampMs: Long = 0L,
    val content: String = "",
    val isTranslation: Boolean = false,
    val isInstrumental: Boolean = false,
    val timedSpans: List<LyricSpan> = emptyList(),
    /** Sung by the other one of two voices: such lines stand on the right. */
    val second: Boolean = false,
    /** What the choir sings meanwhile, with its own times. */
    val behind: LyricLine? = null
)

data class LyricSpan(val start: Int, val end: Int, val timeMs: Long, val endTimeMs: Long? = null)

const val HIDDEN_TRACKS_PLAYLIST_ID = "sys_hidden_tracks"

data class Playlist(
    val id: String,
    val name: String,
    val songs: List<Song>,
    val coverColorSeed: Int = name.hashCode(),
    val isSystem: Boolean = false,
    val isUnified: Boolean = false
)

data class SoundCloudUserProfile(
    val username: String,
    val avatarUrl: String? = null,
    val permalinkUrl: String? = null,
    val trackCount: Int = 0,
    val likesCount: Int = 0,
    val followersCount: Int = 0,
    val followingsCount: Int = 0
)

data class GoogleAccountProfile(
    val displayName: String,
    val email: String,
    val avatarUrl: String? = null
)

enum class RepeatMode {
    OFF,
    ALL,
    ONE
}

enum class ThemeMode(val label: String) {
    SYSTEM("Системная"),
    DARK("Тёмная"),
    LIGHT("Светлая");

    fun getDisplayName(strings: AppStrings): String {
        return when (this) {
            SYSTEM -> strings.themeSystem
            DARK -> strings.themeDark
            LIGHT -> strings.themeLight
        }
    }
}

enum class AppAccentColor(
    val baseName: String,
    val primaryHex: Long,
    val isDefault: Boolean = false,
    val lightHex: Long? = null,
    val deepHex: Long? = null
) {
    PIXEL_BLUE("Pixel Blue", 0xFF6489D8, isDefault = true),
    SOFT_LAVENDER("Soft Lavender", 0xFFA18BD4),
    SAGE_GREEN("Sage Green", 0xFF719B83),
    PEACH_CORAL("Peach Coral", 0xFFD98B79),
    GOLDEN_SAND("Golden Sand", 0xFFC6A15D),
    DUSTY_TEAL("Dusty Teal", 0xFF5D9EAA),
    DUSTY_ROSE("Dusty Rose", 0xFFC47FA3),
    CHERRY_WINE("Cherry Wine", 0xFFB65D70, lightHex = 0xFFE8A3B2, deepHex = 0xFF713344),
    SMOKY_INDIGO("Smoky Indigo", 0xFF6469AD, lightHex = 0xFFB2B5EF, deepHex = 0xFF393C76),
    BURNT_AMBER("Burnt Amber", 0xFFC48250, lightHex = 0xFFF0B98F, deepHex = 0xFF80502F),
    VELVET_PLUM("Velvet Plum", 0xFF805477, lightHex = 0xFFD5B4D2, deepHex = 0xFF432C46);

    fun getDisplayName(strings: AppStrings): String {
        if (!isDefault) return baseName
        val suffix = when (strings) {
            StringsEn -> "Default"
            StringsUk -> "За замовчуванням"
            StringsDe -> "Standard"
            StringsPl -> "Domyślny"
            else -> "По умолчанию"
        }
        return "$baseName | $suffix"
    }
}

/**
 * The icons of the app; tools/icons/make.py draws them. An icon is an alias of the activity, and the phone remembers which alias was turned on: were a name to go, the app would vanish from the home screen
 * of everybody who had chosen it. So the aliases keep the names of the icons which they had before, and [was] is what the settings call those.
 */
enum class AppIconOption(private val names: List<String>, val was: String, val aliasClassName: String, val tint: Long) {
    HOOK(listOf("Крючок", "Hook", "Гачок", "Haken", "Haczyk", "Қармақ"), "REGULAR", "com.lormusic.app.MainActivityAliasRegular", 0xFF2E86FF),
    NIGHT(listOf("Ночь", "Night", "Ніч", "Nacht", "Noc", "Түн"), "PULSE", "com.lormusic.app.MainActivityAliasPulse", 0xFF6C6BFF),
    FLAT(listOf("Плоская", "Flat", "Пласка", "Flach", "Płaska", "Жазық"), "MINIMAL", "com.lormusic.app.MainActivityAliasMinimal", 0xFFFFC919),
    VINYL(listOf("Винил", "Vinyl", "Вініл", "Vinyl", "Winyl", "Винил"), "OLD", "com.lormusic.app.MainActivityAliasOld", 0xFFF0544A),
    SNOW(listOf("Снег", "Snow", "Сніг", "Schnee", "Śnieg", "Қар"), "WINTER", "com.lormusic.app.MainActivityAliasWinter", 0xFF6FB0F4),
    SUNSET(listOf("Закат", "Sunset", "Захід сонця", "Sonnenuntergang", "Zachód", "Күн батуы"), "VICE_CITY", "com.lormusic.app.MainActivityAliasViceCity", 0xFFE0508C),
    MINT(listOf("Мята", "Mint", "М'ята", "Minze", "Mięta", "Жалбыз"), "MINT", "com.lormusic.app.MainActivityAliasMint", 0xFF35CFA0),
    GLASS(listOf("Стекло", "Glass", "Скло", "Glas", "Szkło", "Шыны"), "IOS_STYLE", "com.lormusic.app.MainActivityAliasIosStyle", 0xFF9C8CFF);

    val label get() = names[0]
    fun getDisplayName(strings: AppStrings): String = names[when (strings) { StringsEn -> 1; StringsUk -> 2; StringsDe -> 3; StringsPl -> 4; StringsKk -> 5; else -> 0 }]

    companion object { fun of(saved: String?) = entries.find { it.name == saved } ?: entries.find { it.was == saved } ?: HOOK }
}

enum class LibraryFilter(val label: String) {
    ALL("Все"),
    FAVORITES("Избранное"),
    RECENT("Недавние"),
    FOLDERS("По папкам"),
    LOCAL("На устройстве"),
    HIDDEN("Скрытые"),
    DEMO("Демо");

    fun getDisplayName(strings: AppStrings): String {
        return when (this) {
            ALL -> when (strings) {
                StringsEn -> "All"
                StringsUk -> "Всі"
                StringsDe -> "Alle"
                StringsPl -> "Wszystkie"
                else -> "Все"
            }
            FAVORITES -> strings.favorites
            RECENT -> strings.recentsTitle
            FOLDERS -> when (strings) {
                StringsEn -> "Folders"
                StringsUk -> "Папки"
                StringsDe -> "Ordner"
                StringsPl -> "Foldery"
                else -> "По папкам"
            }
            LOCAL -> strings.deviceMusicTitle
            HIDDEN -> strings.hiddenFolderName
            DEMO -> "Demo"
        }
    }
}

enum class SortOption(val label: String) {
    TITLE_ASC("По названию (А–Я)"),
    TITLE_DESC("По названию (Я–А)"),
    DATE_DESC("Сначала новые"),
    ARTIST("По исполнителю"),
    DURATION("По длительности");

    fun getDisplayName(strings: AppStrings): String {
        return when (this) {
            TITLE_ASC -> strings.sortOptionTitleAsc
            TITLE_DESC -> strings.sortOptionTitleDesc
            DATE_DESC -> strings.sortOptionDateDesc
            ARTIST -> strings.sortOptionArtist
            DURATION -> strings.sortOptionDuration
        }
    }
}
