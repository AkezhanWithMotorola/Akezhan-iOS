package com.lormusic.app.checkers

import androidx.compose.runtime.Composable
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import com.lormusic.app.R
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.sin

/** The pieces of the cat, cut out of one picture of 1024 by 1024; all numbers below are places in it. */
internal class CatPieces(val body: ImageBitmap, val head: ImageBitmap, val pompom: ImageBitmap, val bell: ImageBitmap, val arm: ImageBitmap)

@Composable
internal fun catPieces() = CatPieces(ImageBitmap.imageResource(R.drawable.cat_body), ImageBitmap.imageResource(R.drawable.cat_head), ImageBitmap.imageResource(R.drawable.cat_pompom), ImageBitmap.imageResource(R.drawable.cat_bell), ImageBitmap.imageResource(R.drawable.cat_arm))

/**
 * How the cat holds itself at one moment. @property time seconds since it is there. @property look where it looks, from -1 to 1 both ways. @property lids 0 open, 1 closed. @property smile the eyes become two arcs.
 * @property wide the pupils: 1 as they are, less when it is frightened. @property tilt of the head in degrees. @property down how far the head hangs. @property hop jumps for joy. @property ring seconds since the bell was touched.
 */
internal class CatPose(val time: Float, val look: Offset = Offset.Zero, val lids: Float = 0f, val smile: Float = 0f, val wide: Float = 1f, val tilt: Float = 0f, val down: Float = 0f, val hop: Float = 0f, val ring: Float = 9f, val tap: Float = 0f)

internal object Cat {
    const val TOP = 49f; const val BOTTOM = 975f
    val SHOULDER = Offset(600f, 742f); private val NECK = Offset(512f, 612f)
    private val EYES = listOf(Offset(395.4f, 411.8f), Offset(628.3f, 411.8f)); private const val WIDE = 51f; private const val HIGH = 49.4f
    /** Where the pads of the paw are, in the picture of the arm. */
    private const val PAW = 204f; private const val WRIST = 146f; private const val SLEEVE = 62f
    private val FUR = Color(0xFF7F7363); private val LINE = Color(0xFF231A15)

    private fun DrawScope.put(i: ImageBitmap, x: Float, y: Float) = translate(x, y) { drawImage(i, filterQuality = FilterQuality.Medium) }

    /** The cat without its right leg, in its own measure. */
    fun DrawScope.cat(p: CatPieces, pose: CatPose) {
        val breath = sin(pose.time * 2 * PI / 3.4).toFloat()
        translate(0f, -pose.hop) {
            scale(1f - breath * .0025f, 1f + breath * .006f, Offset(512f, BOTTOM)) { put(p.body, 270f, 555f) }
            // The bell swings on after every jolt.
            val swing = 24f * exp(-pose.ring * 1.9f) * sin(pose.ring * 13f) + breath * .8f
            rotate(swing, Offset(574f, 647f)) { put(p.bell, 547f, 642f) }
            translate(0f, breath * 2.2f + pose.down) { rotate(pose.tilt, NECK) {
                put(p.head, 191f, 49f); eyes(pose)
                rotate(-pose.tilt * .9f + sin(pose.time * 1.7f) * 1.6f + swing * .22f, Offset(688f, 226f)) { put(p.pompom, 650f, 223f) }
            } }
        }
    }

    private fun DrawScope.eyes(pose: CatPose) {
        for (centre in EYES) {
            val hole = Path().apply { addOval(Rect(centre.x - WIDE, centre.y - HIGH, centre.x + WIDE, centre.y + HIGH)) }
            clipPath(hole) {
                val at = centre + Offset(2f + pose.look.x * 15f, 1f + pose.look.y * 11f); val w = 36f * pose.wide; val h = 39.5f * pose.wide
                drawOval(Brush.verticalGradient(listOf(Color(0xFF17110F), Color(0xFF1B1310), Color(0xFF3A2A22)), at.y - h, at.y + h), Offset(at.x - w, at.y - h), Size(w * 2, h * 2))
                drawCircle(Color(0xFFFBF7F0), 8.4f, at + Offset(-14f, -18f)); drawCircle(Color.White.copy(alpha = .35f), 4f, at + Offset(13f, 17f))
                val shut = maxOf(pose.lids, pose.smile)
                if (shut > .01f) {
                    val edge = centre.y - HIGH - 6 + (2 * HIGH + 12) * shut
                    val lid = Path().apply { moveTo(centre.x - WIDE - 4, centre.y - HIGH - 8); lineTo(centre.x + WIDE + 4, centre.y - HIGH - 8); lineTo(centre.x + WIDE + 4, edge - 10); quadraticTo(centre.x, edge + 12, centre.x - WIDE - 4, edge - 10); close() }
                    drawPath(lid, Brush.verticalGradient(listOf(Color(0xFF6A5E50), FUR, Color(0xFFA08F78)), centre.y - HIGH, centre.y + HIGH)); if (pose.smile < .5f) drawPath(lid, LINE, style = Stroke(6f))
                }
            }
            if (pose.smile > .35f) {
                val a = ((pose.smile - .35f) / .65f).coerceIn(0f, 1f)
                drawPath(Path().apply { moveTo(centre.x - 38, centre.y + 14); quadraticTo(centre.x, centre.y - 42, centre.x + 38, centre.y + 14) }, LINE.copy(alpha = a), style = Stroke(11f, cap = StrokeCap.Round))
            }
        }
    }

    /**
     * The leg, from the shoulder to [to], as long as it has to be: its middle is stretched, the paw stays as it is. It is drawn after the board, because it reaches over it.
     * @param from the shoulder on the screen. @param unit how large one point of the picture is there. @param reach 0 at rest, 1 stretched out to [to].
     */
    fun DrawScope.arm(p: CatPieces, from: Offset, to: Offset, unit: Float, reach: Float, tap: Float = 0f) {
        val rest = from + Offset(2f, 191f - tap) * unit; val end = Offset(rest.x + (to.x - rest.x) * reach, rest.y + (to.y - rest.y) * reach); val way = end - from
        val turned = atan2(way.y, way.x) * 180f / PI.toFloat() - 90f; val long = hypot(way.x, way.y) / unit
        val above = SHOULDER.y - 725f; val left = SHOULDER.x - 542f
        // From the shoulder to the pads there are so many points; what is missing goes into the middle.
        val middle = (long - (PAW - above) + (WRIST - SLEEVE)).coerceAtLeast(18f); val w = p.arm.width
        translate(from.x, from.y) { rotate(turned - .6f * (1 - reach), Offset.Zero) { scale(unit, unit, Offset.Zero) { translate(-left, -above) {
            fun part(y0: Float, y1: Float, at: Float, high: Float) = drawImage(p.arm, IntOffset(0, y0.toInt()), IntSize(w, (y1 - y0).toInt()), IntOffset(0, at.toInt()), IntSize(w, high.toInt() + 1), filterQuality = FilterQuality.Medium)
            part(0f, SLEEVE, 0f, SLEEVE); part(SLEEVE, WRIST, SLEEVE, middle); part(WRIST, p.arm.height.toFloat(), SLEEVE + middle.toInt(), p.arm.height - WRIST - 1)
        } } } }
    }

    /** Closed for a moment every few seconds, sometimes twice. */
    fun blink(time: Float): Float {
        val round = (time / 3.7f).toInt(); val at = time - round * 3.7f - (round * 37 % 17) / 10f
        fun one(x: Float) = (1 - abs(x - .09f) / .09f).coerceIn(0f, 1f)
        return maxOf(one(at), if (round % 3 == 1) one(at - .28f) else 0f)
    }
}
