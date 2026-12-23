package com.lormusic.app.ui.components

import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Density
import com.lormusic.app.data.LiquidGeometry

/**
 * Bends a moving window like jelly: the end near the element it comes from is narrower and clings to it, the far end
 * runs ahead. [window] and [origin] are in the pixels of this element; [progress] is 1 for the open window.
 */
@Composable
fun Modifier.jellyWarp(settled: () -> Boolean, progress: () -> Float, window: Density.(Size) -> Rect, origin: () -> Rect?): Modifier {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return this
    val shader = remember { RuntimeShader(WARP) }
    return graphicsLayer {
        renderEffect = if (settled()) null else warp(shader, window(size), origin(), LiquidGeometry.jelly(progress()))
    }
}

/** Fades without a layer of its own: inside the warped layer such a layer makes the glass next to it disappear. */
internal fun Modifier.dissolve(alpha: () -> Float): Modifier = drawWithContent {
    val seen = alpha()
    if (seen <= 0f) return@drawWithContent
    if (seen >= 1f) return@drawWithContent drawContent()
    drawContext.canvas.saveLayer(Rect(Offset.Zero, size), Paint().apply { this.alpha = seen })
    drawContent()
    drawContext.canvas.restore()
}

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
private fun warp(shader: RuntimeShader, box: Rect, origin: Rect?, amount: Float): androidx.compose.ui.graphics.RenderEffect? {
    if (amount < .004f || box.width < 1f || box.height < 1f) return null
    val from = origin?.center ?: box.center
    shader.setFloatUniform("box", box.left, box.top, box.right, box.bottom)
    shader.setFloatUniform("away",
        ((box.center.x - from.x) / (box.width / 2f)).coerceIn(-1f, 1f), if (box.center.y >= from.y) 1f else -1f)
    shader.setFloatUniform("amount", amount)
    return RenderEffect.createRuntimeShaderEffect(shader, "content").asComposeRenderEffect()
}

private const val WARP = """
uniform shader content;
uniform float4 box;
uniform float2 away;
uniform float amount;
half4 main(float2 p) {
    float down = clamp((p.y - box.y) / (box.w - box.y), 0.0, 1.0);
    float near = away.y > 0.0 ? 1.0 - down : down;
    near = near * near * (3.0 - 2.0 * near) * amount;
    float middle = (box.x + box.z) * 0.5;
    float shifted = middle - away.x * near * 0.5 * (box.z - box.x);
    return content.eval(float2(middle + (p.x - shifted) / (1.0 - near), p.y));
}
"""
