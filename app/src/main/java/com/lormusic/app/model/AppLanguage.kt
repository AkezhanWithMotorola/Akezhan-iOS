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
