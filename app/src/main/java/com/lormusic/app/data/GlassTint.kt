package com.lormusic.app.data

/** Opacity and blur of one kind of glass. */
data class GlassBody(private val darkAlpha: Float, private val lightAlpha: Float, val baseBlurDp: Float) {
    /** [strength] is the 0..1 Liquid Glass power; it adds density on top of the chosen look. */
    fun surfaceAlpha(light: Boolean, strength: Float): Float =
        ((if (light) lightAlpha else darkAlpha) + .12f * strength.coerceIn(0f, 1f)).coerceAtMost(.9f)

    /** Final radius. GlassStyle applies the same multiplier to [baseBlurDp] itself. */
    fun blurDp(strength: Float): Float = baseBlurDp * (.2f + 1.8f * strength.coerceIn(0f, 1f))

    internal fun towards(end: GlassBody, t: Float) = GlassBody(
        darkAlpha + (end.darkAlpha - darkAlpha) * t,
        lightAlpha + (end.lightAlpha - lightAlpha) * t,
        baseBlurDp + (end.baseBlurDp - baseBlurDp) * t,
    )
}

/**
 * How much body the Liquid Glass has: 0 is nearly clear, 100 is a dense tint. The dock follows iOS 26 beta 4 and
 * stays clear enough to see artwork through it; headers sit on scrolling text and need more body.
 */
@ConsistentCopyVisibility
data class GlassTint private constructor(val level: Int) {
    val dock: GlassBody = between(DOCK)
    val header: GlassBody = between(HEADER)

    fun body(dock: Boolean) = if (dock) this.dock else header

    private fun between(stops: List<GlassBody>): GlassBody {
        val at = level / 50f
        return if (at < 1f) stops[0].towards(stops[1], at) else stops[1].towards(stops[2], at - 1f)
    }

    companion object {
        const val DEFAULT_LEVEL = 50
        // Clear, default, tinted. Declared before the instances which read them.
        private val DOCK = listOf(GlassBody(.07f, .08f, 3f), GlassBody(.28f, .28f, 11f), GlassBody(.62f, .62f, 26f))
        private val HEADER = listOf(GlassBody(.16f, .18f, 14f), GlassBody(.46f, .44f, 24f), GlassBody(.74f, .74f, 36f))
        val DEFAULT = of(DEFAULT_LEVEL)

        fun of(level: Int) = GlassTint(level.coerceIn(0, 100))
    }
}
