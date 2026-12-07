package com.example.barcodeverifier.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.barcodeverifier.data.SampleBox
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
 * Draws professional, highly visible outlines and badges for tracked codes,
 * displaying Product Name and Placement Details (Aisle, Shelf, Bin) prominently.
 */
@Composable
fun OverlayCanvas(
    tracked: List<TrackedCode>,
    showLabels: Boolean,
    productMap: Map<String, SampleBox> = emptyMap(),
    modifier: Modifier = Modifier
) {
    val measurer = rememberTextMeasurer()
    Canvas(modifier.fillMaxSize()) {
        for (t in tracked) {
            val c = t.corners
            val color = statusColor(t.status)
            val a = t.alpha

            val path = Path().apply {
                moveTo(c[0], c[1]); lineTo(c[2], c[3]); lineTo(c[4], c[5]); lineTo(c[6], c[7]); close()
            }
            drawPath(path, color.copy(alpha = 0.25f * a))
            drawPath(path, color.copy(alpha = a), style = Stroke(width = 3.5.dp.toPx(), join = StrokeJoin.Round))

            val cx = Geometry.centerX(c)
            val cy = Geometry.centerY(c)
            val r = 20.dp.toPx()
            drawCircle(Color(0xFF0F172A).copy(alpha = 0.95f * a), radius = r, center = Offset(cx, cy))
            drawCircle(color.copy(alpha = a), radius = r, center = Offset(cx, cy), style = Stroke(width = 2.5.dp.toPx()))
            drawIcon(t.status, cx, cy, r * 0.75f, color.copy(alpha = a))

            val boxInfo = productMap[t.raw]
            val productName = boxInfo?.product?.name ?: if (t.raw.length > 14) t.raw.take(14) + "…" else t.raw
            val placement = boxInfo?.product?.placement
            val placementStr = buildString {
                if (placement != null) {
                    if (!placement.aisle.isNullOrBlank()) append("Aisle: ${placement.aisle}")
                    if (!placement.shelf.isNullOrBlank()) {
                        if (isNotEmpty()) append(" · ")
                        append("Shelf: ${placement.shelf}")
                    }
                    if (!placement.bin.isNullOrBlank()) {
                        if (isNotEmpty()) append(" · ")
                        append("Bin: ${placement.bin}")
                    }
                }
            }.trim().ifEmpty { "Code: ${t.raw}" }

            if (showLabels || boxInfo != null) {
                val titleLayout = measurer.measure(
                    text = productName,
                    style = TextStyle(color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                )
                val subtitleLayout = measurer.measure(
                    text = "📍 $placementStr",
                    style = TextStyle(color = Color(0xFF67E8F9), fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                )

                val padding = 10.dp.toPx()
                val badgeWidth = maxOf(titleLayout.size.width, subtitleLayout.size.width) + padding * 2
                val badgeHeight = titleLayout.size.height + subtitleLayout.size.height + padding * 2 + 4.dp.toPx()

                val minX = Geometry.minX(c)
                val maxY = Geometry.maxY(c)
                val badgeLeft = minX.coerceIn(12.dp.toPx(), size.width - badgeWidth - 12.dp.toPx())
                val badgeTop = (maxY + 8.dp.toPx()).coerceIn(12.dp.toPx(), size.height - badgeHeight - 12.dp.toPx())

                // High visibility background card for placement badge
                drawRoundRect(
                    color = Color(0xFF0F172A).copy(alpha = 0.95f * a),
                    topLeft = Offset(badgeLeft, badgeTop),
                    size = Size(badgeWidth, badgeHeight),
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(14.dp.toPx())
                )
                drawRoundRect(
                    color = color.copy(alpha = a),
                    topLeft = Offset(badgeLeft, badgeTop),
                    size = Size(badgeWidth, badgeHeight),
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(14.dp.toPx()),
                    style = Stroke(width = 2.dp.toPx())
                )

                drawText(
                    titleLayout,
                    topLeft = Offset(badgeLeft + padding, badgeTop + padding)
                )
                drawText(
                    subtitleLayout,
                    topLeft = Offset(badgeLeft + padding, badgeTop + padding + titleLayout.size.height + 4.dp.toPx())
                )
            }
        }
    }
}

private fun DrawScope.drawIcon(status: Status, cx: Float, cy: Float, r: Float, color: Color) {
    val w = (r * 0.16f).coerceAtLeast(2.2.dp.toPx())
    fun line(x1: Float, y1: Float, x2: Float, y2: Float) =
        drawLine(color, Offset(x1, y1), Offset(x2, y2), strokeWidth = w, cap = StrokeCap.Round)
    when (status) {
        Status.VERIFIED -> {
            line(cx - 0.45f * r, cy + 0.02f * r, cx - 0.1f * r, cy + 0.38f * r)
            line(cx - 0.1f * r, cy + 0.38f * r, cx + 0.5f * r, cy - 0.38f * r)
        }
        Status.INVALID -> {
            line(cx - 0.38f * r, cy - 0.38f * r, cx + 0.38f * r, cy + 0.38f * r)
            line(cx + 0.38f * r, cy - 0.38f * r, cx - 0.38f * r, cy + 0.38f * r)
        }
        Status.DUPLICATE -> {
            line(cx, cy - 0.5f * r, cx, cy + 0.1f * r)
            drawCircle(color, radius = w * 0.7f, center = Offset(cx, cy + 0.45f * r))
        }
        Status.EXPIRED -> {
            line(cx, cy, cx, cy - 0.5f * r)
            line(cx, cy, cx + 0.38f * r, cy)
        }
    }
}
