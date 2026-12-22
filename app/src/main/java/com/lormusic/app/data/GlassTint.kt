package com.lormusic.app.data

/** Opacity and blur of one kind of glass. */
class GlassBody(private val darkAlpha: Float, private val lightAlpha: Float, val baseBlurDp: Float) {
    /** [strength] is the 0..1 Liquid Glass power; it adds density on top of the chosen look. */
    fun surfaceAlpha(light: Boolean, strength: Float): Float =
        ((if (light) lightAlpha else darkAlpha) + .12f * strength.coerceIn(0f, 1f)).coerceAtMost(.9f)

    /** Final radius. GlassStyle applies the same multiplier to [baseBlurDp] itself. */
    fun blurDp(strength: Float): Float = baseBlurDp * (.2f + 1.8f * strength.coerceIn(0f, 1f))
}

/**
 * How much body the Liquid Glass has, from nearly clear to a dense tint. The dock follows iOS 26 beta 4 and
 * stays clear enough to see artwork through it; headers sit on scrolling text and need more body.
 */
enum class GlassTint(val code: String, val dock: GlassBody, val header: GlassBody) {
    CLEAR("clear", GlassBody(.07f, .08f, 3f), GlassBody(.16f, .18f, 14f)),
    DEFAULT("default", GlassBody(.28f, .28f, 11f), GlassBody(.46f, .44f, 24f)),
    TINTED("tinted", GlassBody(.62f, .62f, 26f), GlassBody(.74f, .74f, 36f));

    fun body(dock: Boolean) = if (dock) this.dock else header

    companion object {
        fun fromCode(code: String?): GlassTint = entries.find { it.code == code } ?: DEFAULT
    }
}
