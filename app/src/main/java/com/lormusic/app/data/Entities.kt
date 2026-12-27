package com.lormusic.app.data

/** Signs which a site has written the way of HTML: `&#x27;`, `&#39;`, `&apos;`. Some have written them so twice. */
internal object Entities {
    private val written = Regex("&(?:#[xX]([0-9a-fA-F]{1,6})|#(\\d{1,7})|([a-zA-Z]{2,8}));")
    private val names = mapOf("amp" to "&", "lt" to "<", "gt" to ">", "quot" to "\"", "apos" to "'", "nbsp" to " ", "rsquo" to "’", "lsquo" to "‘", "rdquo" to "”", "ldquo" to "“", "laquo" to "«", "raquo" to "»",
        "ndash" to "–", "mdash" to "—", "hellip" to "…", "eacute" to "é", "egrave" to "è", "agrave" to "à", "ccedil" to "ç", "ouml" to "ö", "uuml" to "ü", "auml" to "ä", "szlig" to "ß", "ntilde" to "ñ", "copy" to "©", "zwj" to "", "zwnj" to "")

    fun read(text: String): String {
        if ('&' !in text) return text
        val once = written.replace(text) { m ->
            val (hex, number, name) = m.destructured
            val code = if (hex.isNotEmpty()) hex.toIntOrNull(16) else number.toIntOrNull()
            when {
                name.isNotEmpty() -> names[name] ?: names[name.lowercase()] ?: m.value
                code == null || !Character.isValidCodePoint(code) || code in 0xD800..0xDFFF || code < 32 && code != 10 -> ""
                code == 160 -> " "
                else -> String(Character.toChars(code))
            }
        }
        // It gets shorter every time, so it comes to an end.
        return if (once.length < text.length && '&' in once && written.containsMatchIn(once)) read(once) else once
    }
}
