package com.lormusic.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.runtime.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import org.jetbrains.skia.FilterTileMode
import org.jetbrains.skia.ImageFilter
import org.jetbrains.skia.Paint
import org.jetbrains.skia.Rect
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.unit.dp

internal class DesktopBackdrop(private val layer: GraphicsLayer) {
    private var origin by mutableStateOf(Offset.Zero)

    fun capture(modifier: Modifier = Modifier): Modifier = modifier
        .onGloballyPositioned { origin = it.positionInRoot() }
        .drawWithContent {
            layer.record { this@drawWithContent.drawContent() }
            drawLayer(layer)
        }

    @Composable
    fun Draw(scope: BoxScope, tint: Color) = with(scope) {
        var target by remember { mutableStateOf(Offset.Zero) }
        val background = MaterialTheme.colorScheme.background
        // Block the original scene. Transparent pixels in the filtered layer must
        // reveal the window color instead of letting the sharp scene show through.
        Box(Modifier.matchParentSize().background(background)
            .onGloballyPositioned { target = it.positionInRoot() }) {
            Spacer(Modifier.matchParentSize().drawBehind {
                val offset = origin - target
                val sigma = 16.dp.toPx()
                val margin = sigma * 3f
                drawIntoCanvas { canvas ->
                    ImageFilter.makeBlur(sigma, sigma, FilterTileMode.DECAL).use { blur ->
                        Paint().use { paint ->
                            paint.imageFilter = blur
                            val native = canvas.nativeCanvas
                            native.saveLayer(Rect.makeLTRB(-margin, -margin, size.width + margin, size.height + margin), paint)
                            try {
                                drawRect(
                                    color = background,
                                    topLeft = Offset(-margin, -margin),
                                    size = androidx.compose.ui.geometry.Size(size.width + 2 * margin, size.height + 2 * margin),
                                )
                                translate(offset.x, offset.y) { drawLayer(layer) }
                            } finally {
                                native.restore()
                            }
                        }
                    }
                }
            })
            Spacer(Modifier.matchParentSize().background(tint))
        }
    }
}

@Composable
internal fun rememberDesktopBackdrop(): DesktopBackdrop {
    val layer = rememberGraphicsLayer()
    return remember(layer) { DesktopBackdrop(layer) }
}
