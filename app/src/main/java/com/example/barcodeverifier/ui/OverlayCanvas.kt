package com.example.barcodeverifier.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.barcodeverifier.domain.Geometry
import com.example.barcodeverifier.domain.Status
import com.example.barcodeverifier.domain.TrackedCode

private val Green = Color(0xFF2ECC71)
private val Red = Color(0xFFE74C3C)
private val Amber = Color(0xFFF5A623)

fun statusColor(s: Status): Color = when (s) {
    Status.VERIFIED -> Green
    Status.INVALID -> Red
    Status.DUPLICATE, Status.EXPIRED -> Amber
}

/**
 * Draws one outline + badge per tracked code, directly in PreviewView coordinates.
 * Icons differ in SHAPE as well as colour (tick / cross / "!" / clock) for colour-blind users.
 */
@Composable
fun OverlayCanvas(tracked: List<TrackedCode>, showLabels: Boolean, modifier: Modifier = Modifier) {
    val measurer = rememberTextMeasurer()
    Canvas(modifier.fillMaxSize()) {
        for (t in tracked) {
            val c = t.corners
            val color = statusColor(t.status)
            val a = t.alpha

            val path = Path().apply {
                moveTo(c[0], c[1]); lineTo(c[2], c[3]); lineTo(c[4], c[5]); lineTo(c[6], c[7]); close()
            }
            drawPath(path, color.copy(alpha = 0.10f * a))
            drawPath(path, color.copy(alpha = a), style = Stroke(width = 2.dp.toPx(), join = StrokeJoin.Round))

            val cx = Geometry.centerX(c)
            val cy = Geometry.centerY(c)
            val r = 16.dp.toPx()
            drawCircle(color.copy(alpha = 0.92f * a), radius = r, center = Offset(cx, cy))
            drawIcon(t.status, cx, cy, r, Color.White.copy(alpha = a))

            if (showLabels) {
                val label = if (t.raw.length > 8) "…" + t.raw.takeLast(8) else t.raw
                drawText(
                    measurer, label,
                    topLeft = Offset(Geometry.minX(c), Geometry.maxY(c) + 4.dp.toPx()),
                    style = TextStyle(color = Color.White.copy(alpha = a), fontSize = 12.sp, background = Color.Black.copy(alpha = 0.55f * a))
                )
            }
        }
    }
}

private fun DrawScope.drawIcon(status: Status, cx: Float, cy: Float, r: Float, color: Color) {
    val w = (r * 0.13f).coerceAtLeast(1.8.dp.toPx())
    fun line(x1: Float, y1: Float, x2: Float, y2: Float) =
        drawLine(color, Offset(x1, y1), Offset(x2, y2), strokeWidth = w, cap = StrokeCap.Round)
    when (status) {
        Status.VERIFIED -> {                       // tick
            line(cx - 0.45f * r, cy + 0.02f * r, cx - 0.1f * r, cy + 0.38f * r)
            line(cx - 0.1f * r, cy + 0.38f * r, cx + 0.5f * r, cy - 0.38f * r)
        }
        Status.INVALID -> {                        // cross
            line(cx - 0.38f * r, cy - 0.38f * r, cx + 0.38f * r, cy + 0.38f * r)
            line(cx + 0.38f * r, cy - 0.38f * r, cx - 0.38f * r, cy + 0.38f * r)
        }
        Status.DUPLICATE -> {                      // "!"
            line(cx, cy - 0.5f * r, cx, cy + 0.1f * r)
            drawCircle(color, radius = w * 0.7f, center = Offset(cx, cy + 0.45f * r))
        }
        Status.EXPIRED -> {                        // clock hands
            line(cx, cy, cx, cy - 0.5f * r)
            line(cx, cy, cx + 0.38f * r, cy)
        }
    }
}
