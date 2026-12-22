package com.lormusic.app.data

/** How much body the Liquid Glass has, from nearly clear to a dense tint. */
enum class GlassTint(
    val code: String,
    val darkAlpha: Float,
    val lightAlpha: Float,
    private val blurDp: Float,
) {
    CLEAR("clear", .16f, .18f, 14f),
    DEFAULT("default", .46f, .44f, 24f),
    TINTED("tinted", .74f, .74f, 36f);

    /** [strength] is the 0..1 Liquid Glass power; it adds density on top of the chosen look. */
    fun surfaceAlpha(light: Boolean, strength: Float): Float =
        ((if (light) lightAlpha else darkAlpha) + .12f * strength.coerceIn(0f, 1f)).coerceAtMost(.9f)

    /** Radius before the power multiplier, as expected by GlassStyle.blur. */
    val baseBlurDp: Float get() = blurDp

    /** Final radius, for the surfaces which are not drawn through GlassStyle. */
    fun blurDp(strength: Float): Float = blurDp * (.2f + 1.8f * strength.coerceIn(0f, 1f))

    companion object {
        fun fromCode(code: String?): GlassTint = entries.find { it.code == code } ?: DEFAULT
    }
}
