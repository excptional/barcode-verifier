package com.example.barcodeverifier.domain

import java.util.EnumSet
import kotlin.math.min

class HintInput(
    val viewW: Float,
    val viewH: Float,
    val codes: List<FloatArray>,      // corner quads of currently decoded codes
    val quality: FrameQuality,
    val gyroRadPerSec: Float,
    val candidateCount: Int,          // barcode-like regions found (0 when no candidate detector)
    val msSinceAnyCode: Long
)

/** Turns raw measurements into the set of conditions that are currently true. */
object HintRules {
    fun evaluate(i: HintInput): Set<Hint> {
        val out = EnumSet.noneOf(Hint::class.java)
        val q = i.quality
        val dark = q.meanLuma < Config.DARK_LUMA
        if (dark) out.add(Hint.TOO_DARK)
        if (i.gyroRadPerSec > Config.FAST_MOTION_RAD_S) out.add(Hint.HOLD_STEADY)

        if (i.codes.isEmpty()) {
            if (!dark && q.sharpness < Config.BLUR_SHARPNESS) out.add(Hint.HOLD_STEADY)
            if (q.glareFraction > Config.GLARE_FRACTION) out.add(Hint.GLARE)
            if (i.msSinceAnyCode > Config.NOTHING_FOUND_MS) out.add(Hint.POINT_AT_CODES)
            if (i.msSinceAnyCode > Config.ROTATE_AFTER_MS) out.add(Hint.ROTATE)
        } else if (min(i.viewW, i.viewH) > 0f) {
            val ref = min(i.viewW, i.viewH)
            val margin = ref * Config.EDGE_MARGIN_REL
            var minW = Float.MAX_VALUE
            var tooBig = false
            var skewed = false
            for (c in i.codes) {
                val w = Geometry.width(c)
                if (w < minW) minW = w
                if (w / ref > Config.MAX_CODE_REL_WIDTH ||
                    Geometry.touchesEdge(c, i.viewW, i.viewH, margin)
                ) tooBig = true
                if (Geometry.skewRatio(c) > Config.SKEW_RATIO) skewed = true
            }
            if (minW / ref < Config.MIN_CODE_REL_WIDTH) out.add(Hint.MOVE_CLOSER)
            if (tooBig) out.add(Hint.MOVE_BACK)
            if (skewed) out.add(Hint.SKEWED)
        }
        if (i.candidateCount > i.codes.size) {
            if (i.codes.isEmpty() && q.sharpness >= Config.BLUR_SHARPNESS &&
                i.msSinceAnyCode >= 1500L
            ) out.add(Hint.SCREEN_MOIRE)
            else out.add(Hint.UNREADABLE)
        }
        return out
    }
}

/**
 * Shows one hint at a time: a condition must persist for [debounceMs] before it is shown,
 * a shown hint stays at least [minDisplayMs], and it clears immediately when the cause is gone.
 */
class HintEngine(
    private val debounceMs: Long = Config.DEBOUNCE_MS,
    private val minDisplayMs: Long = Config.MIN_DISPLAY_MS
) {
    private val firstSeen = HashMap<Hint, Long>()
    private var shown: Hint? = null
    private var shownAt = 0L

    fun update(active: Set<Hint>, nowMs: Long): Hint? {
        firstSeen.keys.retainAll(active)
        for (h in active) if (!firstSeen.containsKey(h)) firstSeen[h] = nowMs

        val current = shown
        if (current != null && current !in active) {   // problem solved: clear at once
            shown = null
        } else if (current != null && nowMs - shownAt < minDisplayMs) {
            return current
        }

        val candidate = active
            .filter { nowMs - (firstSeen[it] ?: nowMs) >= debounceMs }
            .minByOrNull { it.priority }

        if (candidate != shown) {
            shown = candidate
            shownAt = nowMs
        }
        return shown
    }

    fun reset() { firstSeen.clear(); shown = null }
}
