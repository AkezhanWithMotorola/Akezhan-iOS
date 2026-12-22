package com.lormusic.app.ui.components

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.SweepGradient
import com.lormusic.app.data.LiquidGeometry.smooth
import kotlin.math.PI
import kotlin.math.sin

internal const val SHOWCASE_SCENES = 4

private const val W = PHONE_SCREEN_WIDTH.toFloat()
private const val H = PHONE_SCREEN_HEIGHT.toFloat()

/** Draws the moving pictures on the screen of the showcase phone. One instance belongs to one thread. */
internal class ShowcasePainter {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val path = Path()
    private var canvas = Canvas()

    fun paint(into: Bitmap, scene: Int, time: Float) = paint(Canvas(into), scene, time)

    fun paint(into: Canvas, scene: Int, time: Float) {
        canvas = into
        val t = time.coerceAtLeast(0f)
        when (scene) {
            0 -> carousel(t)
            1 -> album(t)
            2 -> fold(t)
            else -> glass(t)
        }
        // A picture arrives out of the dark, like a screen being switched.
        val dark = if (scene == 0) 0f else 1f - smooth(0f, .3f, t)
        if (dark > 0f) box(0f, 0f, W, H, 0f, argb(dark, 0x000000))
    }

    private fun argb(alpha: Float, rgb: Int) = ((alpha.coerceIn(0f, 1f) * 255).toInt() shl 24) or (rgb and 0xFFFFFF)
    private fun mix(a: Float, b: Float, t: Float) = a + (b - a) * t

    private fun box(l: Float, t: Float, r: Float, b: Float, corner: Float, color: Int) {
        paint.shader = null
        paint.style = Paint.Style.FILL
        paint.color = color
        canvas.drawRoundRect(l, t, r, b, corner, corner, paint)
    }

    private fun fade(l: Float, t: Float, r: Float, b: Float, corner: Float, from: Int, to: Int, slanted: Boolean = false) {
        paint.style = Paint.Style.FILL
        paint.color = -1
        paint.shader = LinearGradient(l, t, if (slanted) r else l, b, from, to, Shader.TileMode.CLAMP)
        canvas.drawRoundRect(l, t, r, b, corner, corner, paint)
        paint.shader = null
    }

    /** Four invented covers: sunset, waves, moon, prism. */
    private fun cover(kind: Int, l: Float, t: Float, r: Float, b: Float, corner: Float) {
        val w = r - l
        val h = b - t
        canvas.save()
        path.rewind()
        path.addRoundRect(RectF(l, t, r, b), corner, corner, Path.Direction.CW)
        canvas.clipPath(path)
        val (top, bottom) = COVERS[kind % COVERS.size]
        fade(l, t, r, b, 0f, top, bottom, slanted = kind == 3)
        paint.style = Paint.Style.FILL
        when (kind % COVERS.size) {
            0 -> {
                paint.color = 0xFFFFE9B0.toInt()
                canvas.drawCircle(l + w * .5f, t + h * .48f, w * .24f, paint)
                for (i in 0..5) box(l, t + h * (.5f + i * .035f), r, t + h * (.508f + i * .042f), 0f, bottom)
                hill(l, t + h * .74f, r, b, .06f, 0f, 0xFF3A1150.toInt())
            }
            1 -> for (i in 0..5) hill(l, t + h * (.3f + i * .13f), r, b, .035f, i * 1.3f, argb(.32f, 0xCFFBFF))
            2 -> {
                paint.color = 0xFFF4F1E6.toInt()
                canvas.drawCircle(l + w * .6f, t + h * .36f, w * .17f, paint)
                paint.color = top
                canvas.drawCircle(l + w * .52f, t + h * .32f, w * .155f, paint)
                hill(l, t + h * .66f, r, b, .07f, .6f, 0xFF1B2450.toInt())
                hill(l, t + h * .8f, r, b, .05f, 2.4f, 0xFF0B1030.toInt())
            }
            else -> {
                path.rewind()
                path.moveTo(l + w * .5f, t + h * .24f)
                path.lineTo(l + w * .8f, t + h * .74f)
                path.lineTo(l + w * .2f, t + h * .74f)
                path.close()
                paint.color = argb(.85f, 0xFFFFFF)
                canvas.drawPath(path, paint)
                for ((i, color) in intArrayOf(0xFF5C7A, 0xFFB84D, 0x6BE38A, 0x55B7FF).withIndex())
                    box(l + w * (.5f + i * .02f), t + h * (.5f + i * .05f), r, t + h * (.54f + i * .05f), 0f, argb(.8f, color))
            }
        }
        canvas.restore()
    }

    private fun hill(l: Float, t: Float, r: Float, b: Float, height: Float, phase: Float, color: Int) {
        val wave = Path()
        wave.moveTo(l, b)
        for (i in 0..24) wave.lineTo(l + (r - l) * i / 24f, t + sin(i / 24f * 2f * PI.toFloat() * 1.4f + phase) * (r - l) * height)
        wave.lineTo(r, b)
        wave.close()
        paint.color = color
        canvas.drawPath(wave, paint)
    }

    private fun play(x: Float, y: Float, size: Float, color: Int) {
        path.rewind()
        path.moveTo(x - size * .4f, y - size * .5f)
        path.lineTo(x + size * .5f, y)
        path.lineTo(x - size * .4f, y + size * .5f)
        path.close()
        paint.color = color
        canvas.drawPath(path, paint)
    }

    private fun pane(l: Float, t: Float, r: Float, b: Float, alpha: Float = 1f) {
        val corner = minOf(r - l, b - t) / 2f
        val round = minOf(corner, 34f)
        fade(l, t, r, b, round, argb(.30f * alpha, 0xFFFFFF), argb(.14f * alpha, 0xFFFFFF))
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 2f
        paint.color = argb(.55f * alpha, 0xFFFFFF)
        canvas.drawRoundRect(l + 1, t + 1, r - 1, b - 1, round, round, paint)
        paint.style = Paint.Style.FILL
    }

    private fun finger(x: Float, y: Float, alpha: Float) {
        paint.color = argb(.28f * alpha, 0xFFFFFF)
        canvas.drawCircle(x, y, 34f, paint)
        paint.color = argb(.6f * alpha, 0xFFFFFF)
        canvas.drawCircle(x, y, 20f, paint)
    }

    private fun controls(alpha: Float, title: Float) {
        box(36f, 640f, 36f + title, 662f, 11f, argb(.95f * alpha, 0xFFFFFF))
        box(36f, 676f, 36f + title * .62f, 692f, 8f, argb(.5f * alpha, 0xFFFFFF))
        box(36f, 726f, W - 36f, 731f, 3f, argb(.25f * alpha, 0xFFFFFF))
        box(36f, 726f, 170f, 731f, 3f, argb(.95f * alpha, 0xFFFFFF))
        box(W / 2 - 44f, 770f, W / 2 + 44f, 842f, 30f, argb(alpha, 0xFFFFFF))
        play(W / 2, 806f, 30f, argb(alpha, 0x101018))
        for (side in intArrayOf(-1, 1)) {
            paint.color = argb(.16f * alpha, 0xFFFFFF)
            canvas.drawCircle(W / 2 + side * 104f, 806f, 30f, paint)
            canvas.save()
            canvas.scale(side.toFloat(), 1f, W / 2 + side * 104f, 806f)
            play(W / 2 + side * 104f, 806f, 20f, argb(.9f * alpha, 0xFFFFFF))
            canvas.restore()
        }
    }

    private fun backdrop(at: Float) {
        val low = at.toInt()
        for ((kind, alpha) in listOf(low to 1f, low + 1 to at - low)) {
            val (top, bottom) = COVERS[kind % COVERS.size]
            fade(0f, 0f, W, H, 0f, argb(alpha, top), argb(alpha, bottom))
        }
        fade(0f, 0f, W, H, 0f, argb(.35f, 0x000000), argb(.72f, 0x000000))
    }

    private fun carousel(t: Float) {
        // Two swipes, each with a finger under it.
        val at = smooth(.7f, 1.4f, t) + smooth(2f, 2.7f, t)
        backdrop(at)
        for (kind in 0..3) {
            val away = kind - at
            if (kotlin.math.abs(away) > 1.4f) continue
            val side = 360f * mix(1f, .85f, kotlin.math.abs(away).coerceAtMost(1f)) / 2f
            val x = W / 2 + away * 366f
            cover(kind, x - side, 390f - side, x + side, 390f + side, 34f)
        }
        val part = at % 1f
        controls(1f - .75f * sin(part * PI.toFloat()), 210f + 40f * (at.toInt() % 2))
        for (start in floatArrayOf(.6f, 1.9f)) {
            val go = (t - start) / .8f
            if (go in 0f..1f) finger(mix(W * .78f, W * .2f, smooth(0f, 1f, go)), 470f, sin(go * PI.toFloat()))
        }
    }

    private fun album(t: Float) {
        box(0f, 0f, W, H, 0f, 0xFF06060E.toInt())
        val scroll = 250f * smooth(1.5f, 2.8f, t)
        val grow = 1.05f + .05f * smooth(0f, 3f, t)
        cover(2, W / 2 - W * grow * .75f, -60f - scroll * .55f, W / 2 + W * grow * .75f, 640f - scroll * .55f, 0f)
        fade(0f, 300f - scroll, W, 520f - scroll, 0f, 0x0006060E, 0xFF06060E.toInt())
        box(0f, 519f - scroll, W, H, 0f, 0xFF06060E.toInt())
        val seen = smooth(.2f, .7f, t)
        box(W / 2 - 100f, 486f - scroll, W / 2 + 100f, 512f - scroll, 13f, argb(seen, 0xFFFFFF))
        box(W / 2 - 66f, 526f - scroll, W / 2 + 66f, 544f - scroll, 9f, argb(.6f * seen, 0xFFFFFF))
        for (side in 0..1) {
            val l = 20f + side * 201f
            pane(l, 566f - scroll, l + 191f, 624f - scroll, seen)
            box(l + 80f, 588f - scroll, l + 140f, 602f - scroll, 7f, argb(seen, 0xFFFFFF))
            play(l + 60f, 595f - scroll, 20f, argb(seen, 0xFFFFFF))
        }
        for (i in 0..9) {
            val y = 668f + i * 58f - scroll
            val row = smooth(.4f + i * .08f, .9f + i * .08f, t)
            box(24f, y - 8f, 38f, y + 8f, 5f, argb(.35f * row, 0xFFFFFF))
            box(56f, y - 9f, 56f + 120f + (i * 53) % 120, y + 9f, 9f, argb(.9f * row, 0xFFFFFF))
            for (dot in 0..2) { paint.color = argb(.8f * row, 0xFFFFFF); canvas.drawCircle(376f + dot * 11f, y, 3.2f, paint) }
            box(56f, y + 28f, W - 24f, y + 29f, 0f, argb(.14f * row, 0xFFFFFF))
        }
    }

    private fun fold(t: Float) {
        // 1 is the full player, 0 the mini one; it folds, waits and opens again.
        val p = 1f - smooth(.7f, 1.6f, t) + smooth(2.4f, 3.2f, t)
        fade(0f, 0f, W, H, 0f, 0xFF171B33.toInt(), 0xFF0B0B16.toInt())
        for (i in 0..11) {
            val l = 24f + i % 2 * 198f
            val y = 110f + i / 2 * 214f
            cover(i + 1, l, y, l + 186f, y + 186f, 26f)
        }
        val l = mix(20f, 0f, p)
        val top = mix(812f, 0f, p)
        val r = mix(W - 20f, W, p)
        val b = mix(888f, H, p)
        canvas.save()
        path.rewind()
        path.addRoundRect(RectF(l, top, r, b), 38f, 38f, Path.Direction.CW)
        canvas.clipPath(path)
        fade(0f, top, W, b, 0f, 0xFF4A3A63.toInt(), 0xFF1C1730.toInt())
        controls(smooth(.55f, 1f, p), 230f)
        val bar = 1f - smooth(0f, .3f, p)
        box(98f, 834f, 230f, 848f, 7f, argb(bar, 0xFFFFFF))
        box(98f, 857f, 190f, 868f, 6f, argb(.5f * bar, 0xFFFFFF))
        play(W - 62f, 850f, 24f, argb(bar, 0xFFFFFF))
        canvas.restore()
        val side = mix(52f, 360f, p) / 2f
        val x = mix(60f, W / 2, p + .22f * p * (1f - p))
        val y = mix(850f, 390f, p)
        cover(0, x - side, y - side, x + side, y + side, mix(14f, 34f, p))
        val go = (t - .45f) / .9f
        if (go in 0f..1f) finger(mix(10f, W * .5f, smooth(0f, 1f, go)), 480f, sin(go * PI.toFloat()))
    }

    private fun glass(t: Float) {
        fade(0f, 0f, W, H, 0f, 0xFF2B59C3.toInt(), 0xFF7B2D8B.toInt(), slanted = true)
        for (i in 0..5) {
            paint.color = argb(.2f, COVERS[i % 4].first)
            canvas.drawCircle(W * (.15f + (i * 37 % 80) / 100f), H * (.1f + i * .16f), 90f + i * 14f, paint)
        }
        // A window flows out of the round button and back.
        val p = smooth(.5f, 1.3f, t) * (1f - smooth(2.5f, 3.2f, t))
        val stretch = sin(p * PI.toFloat()) * 46f
        val l = mix(W - 84f, 34f, p) + stretch * .3f
        val r = mix(W - 24f, W - 34f, p)
        val top = mix(96f, 150f, p) - stretch * .2f
        val b = mix(156f, 640f, p) + stretch
        pane(l, top, r, b)
        paint.style = Paint.Style.STROKE
        paint.shader = SweepGradient((l + r) / 2f, (top + b) / 2f, RAINBOW, null)
        paint.color = -1
        paint.alpha = (190 * sin(p * PI.toFloat())).toInt().coerceIn(0, 255)
        paint.strokeWidth = 5f
        canvas.drawRoundRect(l, top, r, b, 34f, 34f, paint)
        paint.shader = null
        paint.style = Paint.Style.FILL
        val inside = smooth(.7f, 1f, p)
        for (i in 0..4) box(66f, 200f + i * 76f, 66f + 170f + (i * 61) % 110, 222f + i * 76f, 11f, argb(.85f * inside, 0xFFFFFF))
        // Dock with a drift of snow which grows.
        pane(24f, 806f, W - 24f, 884f)
        for (i in 0..3) { paint.color = argb(if (i == 1) 1f else .6f, 0xFFFFFF); canvas.drawCircle(82f + i * 89f, 845f, 15f, paint) }
        val drift = 14f * smooth(0f, 3f, t)
        path.rewind()
        path.moveTo(50f, 808f)
        for (i in 0..30) {
            val k = i / 30f
            path.lineTo(mix(50f, W - 50f, k), 808f - drift * sin(k * PI.toFloat()) * (1f + .3f * sin(k * 19f)))
        }
        path.close()
        paint.color = argb(.95f, 0xFFFFFF)
        canvas.drawPath(path, paint)
        for (i in 0..34) {
            val fall = ((i * 71 % 100) / 100f + t * (.16f + (i % 5) * .03f)) % 1f
            paint.color = argb(.85f, 0xFFFFFF)
            canvas.drawCircle((i * 137 % 432) + 8f * sin(t * 2f + i), fall * 800f, 2f + i % 3, paint)
        }
    }

    private companion object {
        val RAINBOW = longArrayOf(0xFFFF5C7A, 0xFFFFB84D, 0xFF6BE38A, 0xFF55B7FF, 0xFFC77DFF, 0xFFFF5C7A).map { it.toInt() }.toIntArray()
        val COVERS = listOf(
            0xFFFF7A59.toInt() to 0xFF7A2A7E.toInt(),
            0xFF1C8FB8.toInt() to 0xFF0A2F6B.toInt(),
            0xFF39427E.toInt() to 0xFF141A3C.toInt(),
            0xFF2A2A38.toInt() to 0xFF6A4BC0.toInt(),
        )
    }
}
