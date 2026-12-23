package com.lormusic.app.data

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import kotlin.math.PI
import kotlin.math.sin

/** Plain rectangle, so that the motion math runs in unit tests. */
data class Box4(val left: Float, val top: Float, val right: Float, val bottom: Float) {
    val width get() = right - left
    val height get() = bottom - top
}

/** Shapes and distances behind the liquid transitions. */
object LiquidGeometry {
    /**
     * Path of a cover between its places in the mini player and in the full one. It goes down ahead of the side
     * movement, so on the way it draws an arc instead of a straight line.
     */
    fun flight(small: Rect, large: Rect, progress: Float): Rect {
        val t = progress.coerceIn(0f, 1.05f)
        fun mix(a: Float, b: Float, k: Float) = a + (b - a) * k
        val side = mix(small.width, large.width, t)
        val across = t + .22f * t * (1f - t)
        return Rect(
            Offset(
                mix(small.center.x, large.center.x, across) - side / 2f,
                mix(small.center.y, large.center.y, t) - side / 2f,
            ), Size(side, side))
    }

    fun smooth(from: Float, to: Float, x: Float): Float {
        val t = ((x - from) / (to - from)).coerceIn(0f, 1f)
        return t * t * (3f - 2f * t)
    }

    private fun mix(a: Float, b: Float, t: Float) = a + (b - a) * t

    /**
     * Glass on its way from [origin] to the whole [width] x [height] window. The sides facing the free space run
     * ahead and the others lag, so the slab stretches like a drop; on the way it keeps [margin] from the edges.
     */
    fun morph(origin: Box4, width: Float, height: Float, progress: Float, margin: Float): Box4 {
        if (progress <= 0f) return origin
        val lead = .13f * sin(PI.toFloat() * progress.coerceIn(0f, 1f))
        val right = width - origin.right > origin.left
        val down = height - origin.bottom > origin.top
        fun t(ahead: Boolean) = progress + if (ahead) lead else -lead
        val free = Box4(
            mix(origin.left, 0f, t(!right)), mix(origin.top, 0f, t(!down)),
            mix(origin.right, width, t(right)), mix(origin.bottom, height, t(down)),
        )
        // The edges push back until the slab is about to fill the window; nothing jumps at either end.
        val push = margin * smooth(.04f, .25f, progress) * (1f - smooth(.55f, 1f, progress))
        return pushOffEdges(free, width, height, push)
    }

    /** Moves [box] away from the edges it is closer to than [margin]; what is too large to move gets narrower. */
    fun pushOffEdges(box: Box4, width: Float, height: Float, margin: Float): Box4 {
        if (margin <= 0f) return box
        val (l, r) = push(box.left, box.right, width, margin)
        val (t, b) = push(box.top, box.bottom, height, margin)
        return Box4(l, t, r, b)
    }

    private fun push(start: Float, end: Float, size: Float, margin: Float): Pair<Float, Float> {
        if (end - start >= size - 2 * margin) return maxOf(start, margin) to minOf(end, size - margin)
        val shift = (margin - start).coerceAtLeast(0f) - (end - (size - margin)).coerceAtLeast(0f)
        return start + shift to end + shift
    }

    /** How strongly a window bends at [progress] of its way; none at either end. */
    fun jelly(progress: Float): Float {
        val p = progress.coerceIn(0f, 1f)
        return .36f * sin(PI.toFloat() * p) * smooth(0f, .12f, p)
    }

    /**
     * Glass of a banner under the status bar of [status] px. It starts as a thin strip on the left, dips a little and
     * unfolds to the whole width; on the way out it shrinks to the strip again and slips under the status bar.
     */
    fun banner(width: Float, status: Float, height: Float, margin: Float, enter: Float, leave: Float): Box4 {
        val full = width - 2 * margin
        val out = 1f - leave.coerceIn(0f, 1f)
        // The height runs ahead of the width, and the width overshoots only as far as half of the margin.
        val tall = mix(.1f, 1f, smooth(0f, .75f, enter)) * mix(.08f, 1f, out)
        val wide = minOf(mix(.1f, 1f, enter) * mix(.1f, 1f, out * out), 1f + margin / full)
        val rest = status + margin * .7f
        val dip = height * .28f * sin(PI.toFloat() * enter.coerceIn(0f, 1f))
        val top = mix(status - height * .1f, mix(status - height * .1f, rest, smooth(0f, .5f, enter)) + dip, out)
        val left = margin + margin * 1.4f * (1f - enter.coerceIn(0f, 1f)) - full * (wide - 1f).coerceAtLeast(0f) / 2f
        return Box4(left, top, left + full * wide, top + height * tall)
    }

    /** One frame of an icon that melts into the camera at the top of the screen. */
    data class Melt(
        val centerX: Float, val centerY: Float, val size: Float,
        /** 0 = the icon's own corners, 1 = a circle. */ val roundness: Float,
        val darkness: Float,
        /** Radius of the drop hanging from the camera; 0 while they do not touch yet. */ val dropRadius: Float,
        /** 1 = thick neck between drop and icon, 0 = none. */ val neck: Float,
    )

    fun melt(progress: Float, startX: Float, startY: Float, startSize: Float, holeX: Float, holeY: Float, holeRadius: Float): Melt {
        val p = progress.coerceIn(0f, 1f)
        val shrink = 1f - .62f * smooth(0f, .8f, p) - .38f * smooth(.8f, 1f, p)
        val touching = smooth(.38f, .55f, p)
        return Melt(
            mix(startX, holeX, smooth(.1f, 1f, p)), mix(startY, holeY, p), startSize * shrink,
            roundness = smooth(0f, .35f, p),
            darkness = smooth(.35f, .85f, p),
            dropRadius = holeRadius * touching * (1f - smooth(.94f, 1f, p)),
            neck = touching,
        )
    }
}
