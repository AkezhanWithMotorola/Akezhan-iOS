package com.lormusic.app.ui.theme

import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.material3.Typography
import java.io.File
import androidx.compose.ui.text.EmojiSupportMatch
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.lormusic.app.R

/** One variable file covers every weight. Like SF Pro, large text uses a tighter optical size than body text. */
@OptIn(ExperimentalTextApi::class)
private fun interFamily(opticalSize: Float) = FontFamily(
    listOf(400, 500, 600, 700, 800, 900).map { weight ->
        Font(
            R.font.inter,
            weight = FontWeight(weight),
            variationSettings = FontVariation.Settings(
                FontVariation.weight(weight),
                FontVariation.Setting("opsz", opticalSize),
            ),
        )
    }
)

private val PlainText = interFamily(14f)
private val PlainDisplay = interFamily(32f)

private val Base = Typography()

val LorTypography = typography(PlainText, PlainDisplay)

/** The same styles with emoji from the user's [emoji] font. */
@RequiresApi(Build.VERSION_CODES.Q)
fun lorTypography(emoji: File): Typography = typography(EmojiFont.family(emoji, 14f), EmojiFont.family(emoji, 32f)).withoutEmojiCompat()

private fun typography(InterText: FontFamily, InterDisplay: FontFamily) = Typography(
    displayLarge = TextStyle(fontFamily = InterDisplay, fontWeight = FontWeight.Black, fontSize = 40.sp, lineHeight = 46.sp),
    displayMedium = Base.displayMedium.copy(fontFamily = InterDisplay),
    displaySmall = Base.displaySmall.copy(fontFamily = InterDisplay),
    headlineLarge = TextStyle(fontFamily = InterDisplay, fontWeight = FontWeight.ExtraBold, fontSize = 30.sp, lineHeight = 36.sp),
    headlineMedium = TextStyle(fontFamily = InterDisplay, fontWeight = FontWeight.Bold, fontSize = 24.sp, lineHeight = 30.sp),
    headlineSmall = Base.headlineSmall.copy(fontFamily = InterDisplay),
    titleLarge = TextStyle(fontFamily = InterDisplay, fontWeight = FontWeight.Bold, fontSize = 20.sp, lineHeight = 26.sp),
    titleMedium = TextStyle(fontFamily = InterText, fontWeight = FontWeight.SemiBold, fontSize = 16.sp, lineHeight = 22.sp),
    titleSmall = Base.titleSmall.copy(fontFamily = InterText),
    bodyLarge = TextStyle(fontFamily = InterText, fontWeight = FontWeight.Normal, fontSize = 16.sp, lineHeight = 24.sp),
    bodyMedium = TextStyle(fontFamily = InterText, fontWeight = FontWeight.Normal, fontSize = 14.sp, lineHeight = 20.sp),
    bodySmall = Base.bodySmall.copy(fontFamily = InterText, letterSpacing = 0.sp),
    labelLarge = TextStyle(fontFamily = InterText, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, lineHeight = 18.sp),
    labelMedium = TextStyle(fontFamily = InterText, fontWeight = FontWeight.Medium, fontSize = 12.sp, lineHeight = 16.sp),
    labelSmall = Base.labelSmall.copy(fontFamily = InterText, letterSpacing = 0.sp),
)

/** EmojiCompat would draw the newest emoji with its own font. */
private fun Typography.withoutEmojiCompat(): Typography {
    fun TextStyle.own() = copy(platformStyle = PlatformTextStyle(emojiSupportMatch = EmojiSupportMatch.None))
    return copy(
        displayLarge = displayLarge.own(),
        displayMedium = displayMedium.own(),
        displaySmall = displaySmall.own(),
        headlineLarge = headlineLarge.own(),
        headlineMedium = headlineMedium.own(),
        headlineSmall = headlineSmall.own(),
        titleLarge = titleLarge.own(),
        titleMedium = titleMedium.own(),
        titleSmall = titleSmall.own(),
        bodyLarge = bodyLarge.own(),
        bodyMedium = bodyMedium.own(),
        bodySmall = bodySmall.own(),
        labelLarge = labelLarge.own(),
        labelMedium = labelMedium.own(),
        labelSmall = labelSmall.own(),
    )
}
