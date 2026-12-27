package com.lormusic.app.model

enum class AppLanguage(val code: String, val displayName: String) {
    SYSTEM("system", "По умолчанию (Система)"),
    RU("ru", "Русский"),
    KK("kk", "Қазақша"),
    EN("en", "English"),
    UK("uk", "Українська"),
    PL("pl", "Polski"),
    DE("de", "Deutsch"),
    RANDOM("random", "Рандом");

    val contentLanguageCode: String get() = when(this){SYSTEM -> java.util.Locale.getDefault().language; RANDOM -> "ru"; else -> code}

    fun getLabel(strings: AppStrings): String {
        return when (this) {
            SYSTEM -> strings.systemLanguage
            RU -> "Русский"
            KK -> "Қазақша"
            EN -> "English"
            UK -> "Українська"
            PL -> "Polski"
            DE -> "Deutsch"
            RANDOM -> "Рандом"
        }
    }

    companion object {
        fun fromCode(code: String?): AppLanguage {
            return entries.firstOrNull { it.code.equals(code, ignoreCase = true) } ?: SYSTEM
        }
    }
}

/** The words in this language, where no composable can be asked. */
internal fun AppLanguage.say(ru: String, en: String, uk: String, de: String, pl: String): String = when (this) {
    AppLanguage.RU, AppLanguage.RANDOM -> ru
    AppLanguage.UK -> uk
    AppLanguage.DE -> de
    AppLanguage.PL -> pl
    AppLanguage.KK -> KazakhNotes[en] ?: en
    AppLanguage.SYSTEM -> when (contentLanguageCode) { "ru" -> AppLanguage.RU; "uk" -> AppLanguage.UK; "de" -> AppLanguage.DE; "pl" -> AppLanguage.PL; "kk" -> AppLanguage.KK; else -> AppLanguage.EN }.say(ru, en, uk, de, pl)
    AppLanguage.EN -> en
}
