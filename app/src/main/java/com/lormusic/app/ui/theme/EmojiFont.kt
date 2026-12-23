package com.lormusic.app.ui.theme

import android.content.Context
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.fonts.FontFamily as SystemFamily
import android.graphics.fonts.Font as SystemFont
import android.graphics.fonts.FontStyle as SystemStyle
import android.net.Uri
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.font.AndroidFont
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontLoadingStrategy
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import com.lormusic.app.R
import java.io.File
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** An emoji font which the user picked from the phone. Letters stay as they are, only emoji come from it. */
object EmojiFont {
    /** Before Android 10 an app cannot put its own font behind another one. */
    val supported = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q
    private const val LIMIT = 300L * 1024 * 1024

    var file by mutableStateOf<File?>(null)
        private set

    private fun folder(context: Context) = File(context.filesDir, "emoji")

    fun load(context: Context) {
        if (supported) file = folder(context).listFiles()?.filter { it.extension == "ttf" }?.maxByOrNull { it.name }
    }

    /** Copies the font into the app. False when the file is not a font with color emoji. */
    suspend fun import(context: Context, uri: Uri): Boolean {
        if (!supported) return false
        val next = withContext(Dispatchers.IO) {
            val folder = folder(context).apply { mkdirs() }
            val part = File(folder, "new.part")
            try {
                (context.contentResolver.openInputStream(uri) ?: return@withContext null).use { input ->
                    part.outputStream().use { output ->
                        val buffer = ByteArray(1 shl 16)
                        var total = 0L
                        while (true) {
                            val read = input.read(buffer)
                            if (read < 0) break
                            total += read
                            if (total > LIMIT) throw IOException("The font is too large")
                            output.write(buffer, 0, read)
                        }
                    }
                }
                if (!hasColorGlyphs(part) || !draws(part)) return@withContext null
                // A new name every time: the old file may still be mapped by fonts in use.
                File(folder, "${System.currentTimeMillis()}.ttf").takeIf(part::renameTo)
            } catch (_: IOException) {
                null
            } catch (_: SecurityException) {
                null
            } finally {
                part.delete()
            }
        } ?: return false
        val old = file
        file = next
        old?.delete()
        return true
    }

    fun reset() {
        val old = file
        file = null
        old?.delete()
    }

    /** Reads the table list of the font. */
    internal fun hasColorGlyphs(font: File): Boolean = font.inputStream().buffered().use { input ->
        val head = ByteArray(12)
        if (input.read(head) != 12) return false
        fun number(b: ByteArray, at: Int) = (b[at].toInt() and 255 shl 8) or (b[at + 1].toInt() and 255)
        val kind = String(head, 0, 4, Charsets.ISO_8859_1)
        if (kind != "\u0000\u0001\u0000\u0000" && kind != "OTTO" && kind != "true") return false
        val tables = ByteArray(number(head, 4) * 16)
        var filled = 0
        while (filled < tables.size) {
            val read = input.read(tables, filled, tables.size - filled)
            if (read < 0) return false
            filled += read
        }
        val names = (0 until tables.size / 16).map { String(tables, it * 16, 4, Charsets.ISO_8859_1) }
        "cmap" in names && names.any { it == "CBDT" || it == "COLR" || it == "sbix" }
    }

    @RequiresApi(Build.VERSION_CODES.Q)
    private fun draws(font: File): Boolean = runCatching {
        val family = SystemFamily.Builder(SystemFont.Builder(font).build()).build()
        Paint().apply { typeface = Typeface.CustomFallbackBuilder(family).build() }.hasGlyph("\uD83D\uDE00")
    }.getOrDefault(false)

    /** Inter with [emoji] behind it, for one optical size. */
    @RequiresApi(Build.VERSION_CODES.Q)
    internal fun family(emoji: File, opticalSize: Float): FontFamily =
        FontFamily(listOf(400, 500, 600, 700, 800, 900).map { InterWithEmoji(emoji, it, opticalSize) })

    @RequiresApi(Build.VERSION_CODES.Q)
    private class InterWithEmoji(val emoji: File, val value: Int, val opticalSize: Float) :
        AndroidFont(FontLoadingStrategy.Blocking, Loader, FontVariation.Settings()) {
        override val weight = FontWeight(value)
        override val style = FontStyle.Normal
        override fun equals(other: Any?) = other is InterWithEmoji && other.emoji == emoji && other.value == value && other.opticalSize == opticalSize
        override fun hashCode() = (emoji.hashCode() * 31 + value) * 31 + opticalSize.hashCode()
    }

    @RequiresApi(Build.VERSION_CODES.Q)
    private object Loader : AndroidFont.TypefaceLoader {
        override fun loadBlocking(context: Context, font: AndroidFont): Typeface? {
            font as InterWithEmoji
            // Null leaves the text to the system font instead of breaking the app.
            return runCatching {
                val letters = SystemFont.Builder(context.resources, R.font.inter)
                    .setFontVariationSettings("'wght' ${font.value}, 'opsz' ${font.opticalSize}").setWeight(font.value).build()
                Typeface.CustomFallbackBuilder(SystemFamily.Builder(letters).build())
                    .addCustomFallback(SystemFamily.Builder(SystemFont.Builder(font.emoji).build()).build())
                    .setSystemFallback("sans-serif")
                    .setStyle(SystemStyle(font.value, SystemStyle.FONT_SLANT_UPRIGHT))
                    .build()
            }.getOrNull()
        }

        override suspend fun awaitLoad(context: Context, font: AndroidFont) = loadBlocking(context, font)
    }
}
