package com.example.barcodeverifier.domain

import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/** Helpers for a barcode quad stored as x0,y0,x1,y1,x2,y2,x3,y3 (TL,TR,BR,BL). */
object Geometry {
    fun minX(c: FloatArray) = min(min(c[0], c[2]), min(c[4], c[6]))
    fun maxX(c: FloatArray) = max(max(c[0], c[2]), max(c[4], c[6]))
    fun minY(c: FloatArray) = min(min(c[1], c[3]), min(c[5], c[7]))
    fun maxY(c: FloatArray) = max(max(c[1], c[3]), max(c[5], c[7]))
    fun width(c: FloatArray) = maxX(c) - minX(c)
    fun height(c: FloatArray) = maxY(c) - minY(c)
    fun overlapsSameRegion(a: FloatArray, b: FloatArray, minOverlap: Float = 0.55f): Boolean {
        val intersectionWidth = (min(maxX(a), maxX(b)) - max(minX(a), minX(b))).coerceAtLeast(0f)
        val intersectionHeight = (min(maxY(a), maxY(b)) - max(minY(a), minY(b))).coerceAtLeast(0f)
        val intersection = intersectionWidth * intersectionHeight
        val smallerArea = min(width(a) * height(a), width(b) * height(b))
        return smallerArea > 0f && intersection / smallerArea >= minOverlap
    }
    fun centerX(c: FloatArray) = (c[0] + c[2] + c[4] + c[6]) / 4f
    fun centerY(c: FloatArray) = (c[1] + c[3] + c[5] + c[7]) / 4f

    private fun edge(c: FloatArray, a: Int, b: Int) =
        hypot(c[2 * a] - c[2 * b], c[2 * a + 1] - c[2 * b + 1])

    private fun ratio(a: Float, b: Float): Float {
        val lo = min(a, b)
        val hi = max(a, b)
        return if (lo <= 0.0001f) 1f else hi / lo
    }

    /** 1.0 = fronto-parallel; larger = more perspective skew (opposite edges differ in length). */
    fun skewRatio(c: FloatArray): Float =
        max(ratio(edge(c, 0, 1), edge(c, 3, 2)), ratio(edge(c, 0, 3), edge(c, 1, 2)))

    /** True if any corner lies within [margin] px of (or outside) the view edge. */
    fun touchesEdge(c: FloatArray, viewW: Float, viewH: Float, margin: Float): Boolean {
        for (i in 0 until 4) {
            val x = c[2 * i]
            val y = c[2 * i + 1]
            if (x < margin || y < margin || x > viewW - margin || y > viewH - margin) return true
        }
        return false
    }
}
