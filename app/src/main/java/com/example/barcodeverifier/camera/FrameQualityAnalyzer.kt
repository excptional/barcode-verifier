package com.example.barcodeverifier.camera

import androidx.camera.core.ImageProxy
import com.example.barcodeverifier.domain.FrameQuality

/**
 * Cheap quality metrics from the Y (luma) plane, sampled on a sparse grid so it costs ~1-3 ms
 * at 1080p. No allocations. Must be called BEFORE the ImageProxy is closed.
 */
object FrameQualityAnalyzer {
    private const val STEP = 6

    fun compute(image: ImageProxy): FrameQuality {
        val plane = image.planes[0]
        val buf = plane.buffer
        val rowStride = plane.rowStride
        val pix = plane.pixelStride
        val w = image.width
        val h = image.height

        var sum = 0L
        var glare = 0
        var n = 0
        var lapSum = 0L
        var lapSq = 0L

        var y = STEP
        while (y < h - STEP) {
            var x = STEP
            while (x < w - STEP) {
                val idx = y * rowStride + x * pix
                val c = buf.get(idx).toInt() and 0xFF
                val l = buf.get(idx - pix).toInt() and 0xFF
                val r = buf.get(idx + pix).toInt() and 0xFF
                val u = buf.get(idx - rowStride).toInt() and 0xFF
                val d = buf.get(idx + rowStride).toInt() and 0xFF
                val lap = 4 * c - l - r - u - d
                sum += c
                if (c >= 250) glare++
                lapSum += lap
                lapSq += lap.toLong() * lap
                n++
                x += STEP
            }
            y += STEP
        }
        if (n == 0) return FrameQuality.UNKNOWN
        val mean = lapSum.toDouble() / n
        val variance = (lapSq.toDouble() / n - mean * mean).coerceAtLeast(0.0)
        return FrameQuality(
            meanLuma = sum.toFloat() / n,
            glareFraction = glare.toFloat() / n,
            sharpness = variance.toFloat()
        )
    }
}
