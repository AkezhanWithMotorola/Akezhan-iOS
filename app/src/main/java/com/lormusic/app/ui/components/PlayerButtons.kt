package com.lormusic.app.ui.components

import android.content.Context
import androidx.compose.foundation.Canvas
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.defaultMinSize

/** Whether "next" and "previous" are the two arrows of iOS or the arrow with a bar of Material. */
internal object PlayerButtons {
    private var known by mutableStateOf<Boolean?>(null)
    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences("player_buttons", Context.MODE_PRIVATE)
    fun ios(context: Context) = known ?: prefs(context).getBoolean("ios", true).also { known = it }
    fun ios(context: Context, on: Boolean) { known = on; prefs(context).edit().putBoolean("ios", on).apply() }
}

@Composable
internal fun SkipIcon(next: Boolean, label: String?, modifier: Modifier = Modifier, tint: Color = LocalContentColor.current, ios: Boolean = PlayerButtons.ios(LocalContext.current)) {
    if (!ios) { Icon(if (next) Icons.Filled.SkipNext else Icons.Filled.SkipPrevious, label, modifier, tint); return }
    val shape = remember { Path() }
    // One path for both arrows: where they touch a tint which is not solid must not double.
    Canvas(modifier.defaultMinSize(24.dp, 24.dp).semantics { if (label != null) { contentDescription = label; role = Role.Image } }) {
        val s = minOf(size.width, size.height); val x = (size.width - s) / 2; val y = size.height / 2; val h = s * .25f; val round = s * .10f
        shape.rewind(); for (from in floatArrayOf(.12f, .49f)) { shape.moveTo(x + s * from, y - h); shape.lineTo(x + s * (from + .37f), y); shape.lineTo(x + s * from, y + h); shape.close() }
        val both = tint.copy(alpha = 1f)
        scale(if (next) 1f else -1f, 1f) {
            drawContext.canvas.saveLayer(androidx.compose.ui.geometry.Rect(androidx.compose.ui.geometry.Offset.Zero, size), androidx.compose.ui.graphics.Paint().apply { alpha = tint.alpha })
            drawPath(shape, both); drawPath(shape, both, style = Stroke(round, cap = StrokeCap.Round, join = StrokeJoin.Round)); drawContext.canvas.restore()
        }
    }
}
