package com.lormusic.app.keyboard

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** The signs of the browser and of the keyboard, drawn with lines in a field of 24 by 24. */
enum class Sign(lines: String, solid: String = "", private val width: Float = 1.9f) {
    BACK("M15,4.6L7.6,12L15,19.4", width = 2.1f), FORWARD("M9,4.6L16.4,12L9,19.4", width = 2.1f), UP("M4.8,15.6L12,8.4L19.2,15.6", width = 2.1f), DOWN("M4.8,8.4L12,15.6L19.2,8.4", width = 2.1f),
    SHARE("M12,2.9V14.6M8,6.7L12,2.700L16,6.700M8.800,9.400H7A2,2 0 0 0 5,11.400V18.900A2,2 0 0 0 7,20.900H17A2,2 0 0 0 19,18.900V11.400A2,2 0 0 0 17,9.400H15.200"),
    BOOK("M12,6.8C9.8,5 6.500,4.500 2.800,4.900V18.200C6.500,17.800 9.800,18.300 12,20.100C14.200,18.300 17.500,17.800 21.200,18.200V4.900C17.500,4.500 14.200,5 12,6.800ZM12,6.800V20.100"),
    TABS("M10.600,7.900H18.200A2.700,2.700 0 0 1 20.900,10.600V18.200A2.700,2.700 0 0 1 18.200,20.900H10.600A2.700,2.700 0 0 1 7.900,18.200V10.600A2.700,2.700 0 0 1 10.600,7.900ZM4.700,15.900A2.700,2.700 0 0 1 3.100,13.400V5.800A2.700,2.700 0 0 1 5.800,3.100H13.400A2.700,2.700 0 0 1 15.900,4.700"),
    MENU("M3.500,6.500H20.500M3.500,12H20.500M3.500,17.500H13"), RELOAD("M18.700,8.700A7.700,7.700 0 1 0 19.700,12.600M19.100,3.700V8.900H13.900"),
    CROSS("M5.500,5.500L18.500,18.500M18.500,5.500L5.500,18.500", width = 2.1f), CHECK("M4.800,12.900L9.900,18.200L19.400,5.900", width = 2.3f), PLUS("M12,4.500V19.500M4.500,12H19.500", width = 2.1f),
    SHIFT("M12,3.900L3.700,12.500H8.200V19.100H15.800V12.500H20.300Z"), SHIFTED("M12,3.900L3.700,12.500H8.200V19.100H15.800V12.500H20.300Z", "M12,3.900L3.700,12.500H8.200V19.100H15.800V12.500H20.300Z"),
    LOCKED("M12,2.500L3.700,10.700H8.200V16.200H15.800V10.700H20.300ZM8.200,20.400H15.800", "M12,2.500L3.700,10.700H8.200V16.200H15.800V10.700H20.300Z"),
    DELETE("M9.200,5.300H19.200A2.200,2.200 0 0 1 21.400,7.500V16.500A2.200,2.200 0 0 1 19.200,18.700H9.200L2.600,12ZM11.300,9.300L16.700,14.700M16.700,9.300L11.300,14.700", width = 1.7f), RETURN("M20,6.200V11.400A2.200,2.200 0 0 1 17.800,13.600H4.500M8.800,9.300L4.400,13.600L8.800,17.900"), GO("M3.800,12H20M13.400,5.400L20,12L13.400,18.600", width = 2.2f),
    SMILE("M12,2.900A9.100,9.100 0 1 1 11.990,2.900ZM7.700,14.200C8.700,16.600 10.300,17.500 12,17.500C13.700,17.500 15.300,16.600 16.300,14.200Z", "M8.900,7.700A1.200,1.500 0 1 1 8.890,7.700ZM15.100,7.700A1.200,1.500 0 1 1 15.090,7.700Z", 1.6f),
    GLOBE("M12,2.900A9.100,9.100 0 1 1 11.990,2.900ZM12,2.900C6.900,7.900 6.900,16.100 12,21.100C17.100,16.100 17.100,7.900 12,2.900ZM12,2.900V21.100M3,12H21M4.700,7.200C8.900,9 15.100,9 19.300,7.200M4.700,16.800C8.900,15 15.100,15 19.300,16.800", width = 1.4f),
    MIC("M12,3A3.100,3.100 0 0 1 15.100,6.100V11.400A3.100,3.100 0 0 1 8.900,11.400V6.100A3.100,3.100 0 0 1 12,3ZM5.900,10.800V11.600A6.100,6.100 0 0 0 18.100,11.600V10.800M12,17.700V21M8.700,21H15.300", width = 1.7f),
    KEY("M12,2.800A4.700,4.700 0 0 1 14,11.700V13.400L12.400,15L14,16.600L12.400,18.200L14,19.400L12,21.400L10,19.400V11.700A4.700,4.700 0 0 1 12,2.800Z", "", 1.7f), SEARCH("M10.500,3.500A7,7 0 1 1 10.490,3.500ZM15.700,15.700L20.700,20.700", width = 2.1f),
    COPY("M10,8H18A2,2 0 0 1 20,10V19A2,2 0 0 1 18,21H10A2,2 0 0 1 8,19V10A2,2 0 0 1 10,8ZM5.500,16A2,2 0 0 1 4,14V5A2,2 0 0 1 6,3H14A2,2 0 0 1 16,4.500"), STAR("M12,3.300L14.700,8.900L20.800,9.700L16.300,13.900L17.500,20L12,17L6.500,20L7.700,13.900L3.200,9.700L9.300,8.900Z", width = 1.7f),
    SCREEN("M4.500,4.500H19.500A1.800,1.800 0 0 1 21.300,6.300V15.200A1.800,1.800 0 0 1 19.500,17H4.500A1.800,1.800 0 0 1 2.700,15.200V6.300A1.800,1.800 0 0 1 4.500,4.500ZM8.500,20.500H15.500M12,17V20.500"), OUT("M13.500,4H20V10.500M20,4L11.500,12.500M10,5.500H6A2,2 0 0 0 4,7.500V18A2,2 0 0 0 6,20H16.500A2,2 0 0 0 18.500,18V14"),
    LETTERS("M2.500,18.500L7.300,6L12.100,18.500M4.200,14.300H10.400M14.500,18.500L18,9.500L21.500,18.500M15.700,15.500H20.300"), BIN("M4.500,6.500H19.500M9.500,6.300V4.300H14.500V6.300M6.500,6.500L7.300,19A1.900,1.900 0 0 0 9.200,20.800H14.800A1.900,1.900 0 0 0 16.700,19L17.500,6.500M10,10.500V16.800M14,10.500V16.800");

    private val stroke by lazy { PathParser().parsePathString(lines).toPath() }
    private val fill = solid.takeIf { it.isNotEmpty() }?.let { s -> lazy { PathParser().parsePathString(s).toPath() } }

    internal fun draw(scope: DrawScope, at: Offset, side: Float, color: Color) = with(scope) {
        withTransform({ translate(at.x - side / 2, at.y - side / 2); scale(side / 24f, side / 24f, Offset.Zero) }) {
            fill?.value?.let { drawPath(it, color, style = Fill) }; drawPath(stroke, color, style = Stroke(width, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
    }
}

@Composable
fun SignView(sign: Sign, description: String?, modifier: Modifier = Modifier, size: Dp = 24.dp, color: Color = LocalContentColor.current) =
    Canvas(modifier.size(size).then(if (description != null) Modifier.semantics { contentDescription = description } else Modifier)) { sign.draw(this, center, this.size.minDimension, color) }
