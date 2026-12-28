package com.lormusic.app.swiftui

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.*
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.constrainHeight
import androidx.compose.ui.unit.constrainWidth
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

/** "As much as there is": the largest size of a view which stretches. */
internal const val WIDE = 1 shl 20
internal fun plus(a: Int, b: Int) = minOf(WIDE, a + b)

/**
 * HStack and VStack: those which can stretch least choose their size first, the others share what is left, spacers come last.
 * How far somebody stretches is the difference between the largest and the smallest size it names.
 */
internal class StackPolicy(private val across: Boolean, private val gap: Dp, private val align: Float) : MeasurePolicy {
    private fun Constraints.main() = if (across) maxWidth else maxHeight
    private fun Constraints.cross() = if (across) maxHeight else maxWidth
    private val Placeable.main get() = if (across) width else height
    private val Placeable.cross get() = if (across) height else width
    private fun box(main: Int, cross: Int) = if (across) Constraints(maxWidth = main, maxHeight = cross) else Constraints(maxWidth = cross, maxHeight = main)
    private fun gaps(all: List<IntrinsicMeasurable>, px: Int) = px * (all.count { it.parentData !== SPACE }.coerceAtLeast(1) - 1)

    override fun MeasureScope.measure(measurables: List<Measurable>, constraints: Constraints): MeasureResult {
        val px = gap.roundToPx(); val cross = constraints.cross(); val whole = constraints.main()
        val got = arrayOfNulls<Placeable>(measurables.size)
        var left = if (whole == Constraints.Infinity) Constraints.Infinity else (whole - gaps(measurables, px)).coerceAtLeast(0)
        // Dividers and spacers of a VStack: what stretches across takes the width of the others.
        if (whole == Constraints.Infinity) measurables.forEachIndexed { i, m -> got[i] = m.measure(box(Constraints.Infinity, cross)) }
        else {
            val bend = IntArray(measurables.size) { i ->
                val m = measurables[i]
                if (m.parentData === SPACE) Int.MAX_VALUE
                else if (measurables.size == 1) 0
                else if (across) m.maxIntrinsicWidth(cross) - m.minIntrinsicWidth(cross) else m.maxIntrinsicHeight(cross) - m.minIntrinsicHeight(cross)
            }
            val order = measurables.indices.sortedBy { bend[it] }
            order.forEachIndexed { n, i ->
                // An equal share, but never less height than the thing needs while there is enough of it: a line of large letters over small ones would be cut.
                val share = (left / (order.size - n)).let { if (across || bend[i] >= WIDE / 2) it else maxOf(it, minOf(left, measurables[i].minIntrinsicHeight(cross))) }
                val p = measurables[i].measure(box(if (bend[i] < WIDE / 2 && order.drop(n + 1).all { measurables[it].parentData === SPACE }) left else share, cross))
                got[i] = p; left = (left - p.main).coerceAtLeast(0)
            }
        }
        val wide = (got.maxOfOrNull { it!!.cross } ?: 0).let { if (across) constraints.constrainHeight(it) else constraints.constrainWidth(it) }
        val long = got.sumOf { it!!.main } + gaps(measurables, px)
        val main = if (across) constraints.constrainWidth(long) else constraints.constrainHeight(long)
        return layout(if (across) main else wide, if (across) wide else main) {
            var at = 0; var before = false
            got.forEachIndexed { i, p ->
                p!!; val space = measurables[i].parentData === SPACE
                if (!space) { if (before) at += px; before = true }
                val c = ((wide - p.cross) * align).roundToInt()
                if (across) p.placeRelative(at, c) else p.placeRelative(c, at)
                at += p.main
            }
        }
    }

    private fun long(all: List<IntrinsicMeasurable>, px: Int, f: (IntrinsicMeasurable) -> Int) = all.fold(gaps(all, px)) { s, m -> plus(s, f(m)) }
    private fun wide(all: List<IntrinsicMeasurable>, f: (IntrinsicMeasurable) -> Int) = all.maxOfOrNull(f) ?: 0
    override fun IntrinsicMeasureScope.minIntrinsicWidth(measurables: List<IntrinsicMeasurable>, height: Int) = if (across) long(measurables, gap.roundToPx()) { it.minIntrinsicWidth(height) } else wide(measurables) { it.minIntrinsicWidth(Constraints.Infinity) }
    override fun IntrinsicMeasureScope.maxIntrinsicWidth(measurables: List<IntrinsicMeasurable>, height: Int) = if (across) long(measurables, gap.roundToPx()) { it.maxIntrinsicWidth(height) } else wide(measurables) { it.maxIntrinsicWidth(Constraints.Infinity) }
    override fun IntrinsicMeasureScope.minIntrinsicHeight(measurables: List<IntrinsicMeasurable>, width: Int) = if (across) wide(measurables) { it.minIntrinsicHeight(Constraints.Infinity) } else long(measurables, gap.roundToPx()) { it.minIntrinsicHeight(width) }
    override fun IntrinsicMeasureScope.maxIntrinsicHeight(measurables: List<IntrinsicMeasurable>, width: Int) = if (across) wide(measurables) { it.maxIntrinsicHeight(Constraints.Infinity) } else long(measurables, gap.roundToPx()) { it.maxIntrinsicHeight(width) }
}

@Composable
internal fun Stack(across: Boolean, gap: Dp, align: Float, modifier: Modifier, content: @Composable () -> Unit) = Layout(content, modifier, androidx.compose.runtime.remember(across, gap, align) { StackPolicy(across, gap, align) })

/** Tells the stack around it that this is a Spacer. */
internal object SPACE : ParentDataModifier { override fun androidx.compose.ui.unit.Density.modifyParentData(parentData: Any?): Any = SPACE }

/** .frame(…): offers the view within it a size and keeps its own. */
internal class Frame(private val w: Dp?, private val h: Dp?, private val minW: Dp?, private val maxW: Dp?, private val minH: Dp?, private val maxH: Dp?, private val x: Float, private val y: Float) : LayoutModifier {
    private fun androidx.compose.ui.unit.Density.px(d: Dp?) = d?.let { if (it.value.isInfinite()) WIDE else it.roundToPx().coerceIn(0, WIDE) }
    private fun size(offered: Int, exact: Int?, min: Int?, max: Int?): Int = when {
        exact != null -> exact
        offered == Constraints.Infinity -> max?.takeIf { it < WIDE } ?: Constraints.Infinity
        max != null -> minOf(offered, max).coerceAtLeast(min ?: 0)
        else -> offered.coerceAtLeast(min ?: 0)
    }
    private fun own(offered: Int, child: Int, exact: Int?, min: Int?, max: Int?): Int = when {
        exact != null -> exact
        max != null && offered != Constraints.Infinity -> minOf(offered, max).coerceAtLeast(min ?: 0)
        else -> child.coerceAtLeast(min ?: 0)
    }
    override fun MeasureScope.measure(measurable: Measurable, constraints: Constraints): MeasureResult {
        val p = measurable.measure(Constraints(maxWidth = size(constraints.maxWidth, px(w), px(minW), px(maxW)), maxHeight = size(constraints.maxHeight, px(h), px(minH), px(maxH))))
        val a = own(constraints.maxWidth, p.width, px(w), px(minW), px(maxW)); val b = own(constraints.maxHeight, p.height, px(h), px(minH), px(maxH))
        return layout(a, b) { p.placeRelative(((a - p.width) * x).roundToInt(), ((b - p.height) * y).roundToInt()) }
    }
    override fun IntrinsicMeasureScope.minIntrinsicWidth(measurable: IntrinsicMeasurable, height: Int) = px(w) ?: if (maxW != null) px(minW) ?: minOf(measurable.minIntrinsicWidth(height), px(maxW)!!) else measurable.minIntrinsicWidth(height).coerceAtLeast(px(minW) ?: 0)
    override fun IntrinsicMeasureScope.maxIntrinsicWidth(measurable: IntrinsicMeasurable, height: Int) = px(w) ?: px(maxW) ?: measurable.maxIntrinsicWidth(height).coerceAtLeast(px(minW) ?: 0)
    override fun IntrinsicMeasureScope.minIntrinsicHeight(measurable: IntrinsicMeasurable, width: Int) = px(h) ?: if (maxH != null) px(minH) ?: minOf(measurable.minIntrinsicHeight(width), px(maxH)!!) else measurable.minIntrinsicHeight(width).coerceAtLeast(px(minH) ?: 0)
    override fun IntrinsicMeasureScope.maxIntrinsicHeight(measurable: IntrinsicMeasurable, width: Int) = px(h) ?: px(maxH) ?: measurable.maxIntrinsicHeight(width).coerceAtLeast(px(minH) ?: 0)
}

/** Takes all there is, as shapes and lists do; also answers for those which cannot be asked for their size. */
internal class Stretch(private val wide: Boolean = true, private val high: Boolean = true, private val least: Dp = 10.dp) : LayoutModifier {
    override fun MeasureScope.measure(measurable: Measurable, constraints: Constraints): MeasureResult {
        val w = if (wide) if (constraints.hasBoundedWidth) constraints.maxWidth else least.roundToPx() else null; val h = if (high) if (constraints.hasBoundedHeight) constraints.maxHeight else least.roundToPx() else null
        val p = measurable.measure(Constraints(w ?: 0, w ?: constraints.maxWidth, h ?: 0, h ?: constraints.maxHeight))
        return layout(p.width, p.height) { p.place(0, 0) }
    }
    override fun IntrinsicMeasureScope.minIntrinsicWidth(measurable: IntrinsicMeasurable, height: Int) = if (wide) 0 else measurable.minIntrinsicWidth(height)
    override fun IntrinsicMeasureScope.maxIntrinsicWidth(measurable: IntrinsicMeasurable, height: Int) = if (wide) WIDE else measurable.maxIntrinsicWidth(height)
    override fun IntrinsicMeasureScope.minIntrinsicHeight(measurable: IntrinsicMeasurable, width: Int) = if (high) 0 else measurable.minIntrinsicHeight(width)
    override fun IntrinsicMeasureScope.maxIntrinsicHeight(measurable: IntrinsicMeasurable, width: Int) = if (high) WIDE else measurable.maxIntrinsicHeight(width)
}
