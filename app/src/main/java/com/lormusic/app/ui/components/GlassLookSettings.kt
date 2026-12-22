package com.lormusic.app.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.lormusic.app.data.GlassTint
import com.lormusic.app.model.LocalStrings
import com.lormusic.app.model.betaText
import io.github.ntvien.liquidglass.GlassBackdrops
import io.github.ntvien.liquidglass.LocalGlassBackdrops
import io.github.ntvien.liquidglass.liquidGlass as sceneLiquidGlass
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sin

/** The iOS "Liquid Glass" page: a picture with live glass over it and one slider from clear to tinted. */
@Composable
fun GlassLookSettings(tint: GlassTint, onTintChange: (GlassTint) -> Unit, transparency: Int) {
    val strings = LocalStrings.current
    val scheme = MaterialTheme.colorScheme
    val title = strings.betaText("glassLook")
    CompositionLocalProvider(
        LocalGlassTint provides tint,
        LocalLiquidGlassTransparency provides transparency,
        LocalPureMaterialYou provides false,
    ) { GlassPicture(strings.betaText("glassLookSample"), strings.searchTitle) }
    Spacer(Modifier.height(20.dp))
    Surface(shape = CircleShape, color = scheme.surfaceContainerLow) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            LookIcon(filled = false)
            Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                // Marks the default look, which the slider also snaps to.
                Box(Modifier.offset(y = 17.dp).size(4.dp).background(scheme.onSurfaceVariant.copy(alpha = .5f), CircleShape))
                AdaptiveGlassSlider(
                    value = tint.level.toFloat(),
                    onValueChange = {
                        val level = it.roundToInt()
                        onTintChange(if (abs(level - GlassTint.DEFAULT_LEVEL) <= 2) GlassTint.DEFAULT else GlassTint.of(level))
                    },
                    valueRange = 0f..100f,
                    modifier = Modifier.fillMaxWidth().semantics {
                        contentDescription = title
                        stateDescription = "${tint.level}%"
                    },
                )
            }
            LookIcon(filled = true)
        }
    }
    Text(
        strings.betaText("glassLookDesc"),
        Modifier.padding(horizontal = 18.dp, vertical = 10.dp),
        style = MaterialTheme.typography.bodySmall,
        color = scheme.onSurfaceVariant,
    )
}

@Composable
private fun LookIcon(filled: Boolean) {
    val color = MaterialTheme.colorScheme.onSurfaceVariant
    Canvas(Modifier.size(24.dp, 20.dp)) {
        val stroke = 1.6.dp.toPx()
        val card = Size(size.width * .72f, size.height * .68f)
        val corner = CornerRadius(4.dp.toPx())
        val back = Offset(stroke / 2f, stroke / 2f)
        val front = Offset(size.width - card.width - stroke / 2f, size.height - card.height - stroke / 2f)
        if (filled) {
            drawRoundRect(color.copy(alpha = .55f), back, card, corner)
            drawRoundRect(color, front, card, CornerRadius(card.height / 2f))
        } else {
            drawRoundRect(color, back, card, corner, style = Stroke(stroke))
            drawRoundRect(color, front, card, CornerRadius(card.height / 2f), style = Stroke(stroke))
        }
    }
}

@Composable
private fun GlassPicture(caption: String, search: String) {
    val page = MaterialTheme.colorScheme.surfaceContainerLowest
    val content = MaterialTheme.colorScheme.onSurface
    val backdrop = rememberLayerBackdrop()
    val scene = remember(backdrop) { NtBackdropAdapter(backdrop).let { GlassBackdrops(it, it, samplesContent = true) } }
    CompositionLocalProvider(LocalGlassBackdrops provides scene) {
        Box(Modifier.fillMaxWidth().aspectRatio(1.1f).clip(RoundedCornerShape(36.dp))) {
            Column(Modifier.fillMaxSize().layerBackdrop(backdrop).background(page)) {
                Spacer(Modifier.fillMaxWidth().weight(1f).drawWithCache {
                    val scenery = Scenery(size)
                    onDrawBehind { scenery.draw(this) }
                })
                Text(
                    caption,
                    Modifier.height(60.dp).padding(start = 18.dp, end = 18.dp, top = 24.dp),
                    fontSize = 21.sp,
                    fontWeight = FontWeight.Bold,
                    color = content,
                    maxLines = 1,
                )
            }
            Row(
                Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(start = 20.dp, end = 20.dp, bottom = 32.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                val style = headerGlassStyle(dock = true)
                Box(Modifier.size(50.dp).sceneLiquidGlass(style, CircleShape), contentAlignment = Alignment.Center) {
                    Canvas(Modifier.size(20.dp, 13.dp)) {
                        listOf(0f, .13f, .26f).forEachIndexed { i, inset ->
                            val y = size.height * i / 2f
                            drawLine(content, Offset(size.width * inset, y), Offset(size.width * (1f - inset), y), 2.dp.toPx())
                        }
                    }
                }
                Row(
                    Modifier.weight(1f).height(50.dp).sceneLiquidGlass(style, CircleShape).padding(horizontal = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(Icons.Filled.Search, null, Modifier.size(22.dp), tint = content)
                    Text(search, color = content.copy(alpha = .75f), fontSize = 16.sp, maxLines = 1)
                }
            }
        }
    }
}

/** Sky, trees and a round glass building, drawn so that the lens has edges and colors to bend. */
private class Scenery(private val size: Size) {
    private val w = size.width
    private val h = size.height
    private val sky = Brush.verticalGradient(listOf(Color(0xFF5FA4DF), Color(0xFFCFE6F6)), endY = h * .75f)
    private val lawn = Brush.verticalGradient(listOf(Color(0xFF6E8F45), Color(0xFF2F4A22)), h * .76f, h)
    private val glazing = Brush.verticalGradient(listOf(Color(0xFF33435A), Color(0xFF2B6CC0), Color(0xFF16202C)), h * .05f, h * .8f)

    /** Curved floor edge, sweeping up from the far left end of the building to the right side. */
    private fun edge(path: Path, level: Float, back: Boolean = false) {
        val left = Offset(w * .36f, h * (.60f + .16f * level))
        val right = Offset(w * 1.02f, h * (-.28f + 1.06f * level))
        val bend = Offset(w * .55f, h * (.12f + .64f * level))
        if (back) { path.lineTo(right.x, right.y); path.quadraticTo(bend.x, bend.y, left.x, left.y) }
        else { path.moveTo(left.x, left.y); path.quadraticTo(bend.x, bend.y, right.x, right.y) }
    }

    private fun band(from: Float, to: Float) = Path().apply { edge(this, from); edge(this, to, back = true); close() }

    private val building = band(0f, 1f)
    private val floors = List(5) { band(it * .21f, it * .21f + .085f) }
    private val path = Path().apply {
        moveTo(w * .02f, h); quadraticTo(w * .2f, h * .84f, w * .3f, h * .79f)
        quadraticTo(w * .3f, h * .9f, w * .34f, h); close()
    }

    fun draw(scope: DrawScope) = with(scope) {
        drawRect(sky)
        for ((x, y, r) in listOf(Triple(.1f, .40f, .07f), Triple(.17f, .36f, .09f), Triple(.25f, .41f, .06f), Triple(.18f, .43f, .08f)))
            drawCircle(Color.White.copy(alpha = .8f), w * r, Offset(w * x, h * y))
        drawPath(building, glazing)
        floors.forEach { drawPath(it, Color(0xFFEDE6D2)) }
        drawRect(lawn, Offset(0f, h * .77f), Size(w, h * .23f))
        drawPath(path, Color(0xFF6B6870))
        for (i in 0..26) {
            val t = i / 26f
            val r = w * (.035f + .02f * abs(sin(i * 2.3f)))
            val near = if (t < .36f) 1.35f else .7f
            drawCircle(lerp(Color(0xFF24401F), Color(0xFF6C9440), abs(sin(i * 1.7f))), r * near,
                Offset(w * t, h * (.77f - (if (t < .36f) .05f else 0f) + .02f * sin(i * 3.1f))))
        }
    }
}
