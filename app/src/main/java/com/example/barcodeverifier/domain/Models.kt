package com.example.barcodeverifier.domain

enum class Status { VERIFIED, INVALID, DUPLICATE, EXPIRED }

/** Live guidance hints. Lower priority number = more important. */
enum class Hint(val text: String, val priority: Int) {
    TOO_DARK("Too dark - turn on the torch", 1),
    HOLD_STEADY("Hold steady", 2),
    GLARE("Tilt the phone to reduce glare", 3),
    MOVE_CLOSER("Move closer", 4),
    MOVE_BACK("Move back a little", 4),
    SKEWED("Hold the phone parallel to the pack", 5),
    UNREADABLE("Some codes are not readable yet", 5),
    SCREEN_MOIRE("Reduce screen moire: change distance or angle", 6),
    POINT_AT_CODES("Point at the barcodes", 8),
    ROTATE("Try rotating the phone or moving closer", 9)
}

/** Cheap per-frame image metrics computed from the luma (Y) plane. */
data class FrameQuality(
    val meanLuma: Float,
    val glareFraction: Float,
    val sharpness: Float
) {
    companion object {
        val UNKNOWN = FrameQuality(meanLuma = 128f, glareFraction = 0f, sharpness = 1000f)
    }
}

/** Estimates linear barcode module pitch from its rendered width and payload. */
object PixelsPerModule {
    fun estimatedModules(payload: String, format: Int): Int = when (format) {
        32, 512 -> 95 // EAN-13 and UPC-A
        64 -> 67 // EAN-8
        1024 -> 51 // UPC-E
        1 -> (payload.length + 3) * 11 // Code 128: data symbols plus start/check/stop
        2 -> (payload.length + 2) * 13 // Code 39: payload plus start/stop and inter-character gaps
        else -> (payload.length * 11).coerceAtLeast(1)
    }

    fun estimate(widthPx: Float, payload: String, format: Int): Float? {
        if (widthPx <= 0f || payload.isEmpty()) return null
        return widthPx / estimatedModules(payload, format)
    }
}

/** A decoded barcode in view coordinates. corners = x0,y0,x1,y1,x2,y2,x3,y3 (TL,TR,BR,BL). */
class RawDetection(
    val raw: String,
    val corners: FloatArray,
    val isLinear: Boolean = false
)

/** A detection that has been verified and given a stable id for tracking. */
class StatusDetection(
    val id: String,
    val raw: String,
    val corners: FloatArray,
    val status: Status,
    val isLinear: Boolean = false
)

/** Immutable snapshot of a tracked code, ready to draw. */
class TrackedCode(
    val id: String,
    val raw: String,
    val corners: FloatArray,
    val status: Status,
    val alpha: Float
)

/** All tunable thresholds in one place. Tune on real packaging with the debug overlay. */
object Config {
    // Tracker
    const val HOLD_MS = 400L
    const val FADE_MS = 200L
    const val SMOOTHING = 0.85f         // High responsiveness to eliminate delay/lag
    const val LINEAR_BARCODE_SMOOTHING = 0.75f

    // Hint engine
    const val DEBOUNCE_MS = 700L
    const val MIN_DISPLAY_MS = 1500L

    // Hint rules
    const val DARK_LUMA = 60f
    const val BLUR_SHARPNESS = 30f      // Laplacian variance below this = blurry
    const val FAST_MOTION_RAD_S = 2.0f  // gyroscope magnitude
    const val GLARE_FRACTION = 0.03f    // share of near-white pixels
    const val MIN_CODE_REL_WIDTH = 0.045f
    const val MAX_CODE_REL_WIDTH = 0.60f
    const val EDGE_MARGIN_REL = 0.01f
    const val SKEW_RATIO = 1.4f
    const val NOTHING_FOUND_MS = 2000L
    const val ROTATE_AFTER_MS = 4500L
}
