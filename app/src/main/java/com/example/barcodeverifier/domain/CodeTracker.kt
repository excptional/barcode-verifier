package com.example.barcodeverifier.domain

/**
 * Keeps overlay marks stable: smooths corner positions between frames, holds a mark for a short
 * time after its last detection (hides missed frames), then fades it out.
 * Pure Kotlin, single-threaded use.
 */
class CodeTracker(
    private val holdMs: Long = Config.HOLD_MS,
    private val fadeMs: Long = Config.FADE_MS,
    private val smoothing: Float = Config.SMOOTHING
) {
    private class Track(
        val id: String,
        val raw: String,
        val corners: FloatArray,
        val isLinear: Boolean,
        var status: Status,
        var lastSeen: Long
    )

    private val tracks = LinkedHashMap<String, Track>()

    fun update(detections: List<StatusDetection>, nowMs: Long): List<TrackedCode> {
        for (d in detections) {
            val t = tracks[d.id]
            if (t == null) {
                // A new value at a position replaces the stale overlay there immediately.
                // This also handles ML Kit switching between raw and raw#index IDs when it
                // intermittently sees multiple copies of the same barcode.
                val overlappingIds = tracks.values
                    .filter { Geometry.overlapsSameRegion(it.corners, d.corners) }
                    .map { it.id }
                overlappingIds.forEach(tracks::remove)

                tracks[d.id] = Track(
                    d.id,
                    d.raw,
                    d.corners.copyOf(),
                    d.isLinear,
                    d.status,
                    nowMs
                )
            } else {
                val factor = if (t.isLinear) Config.LINEAR_BARCODE_SMOOTHING else smoothing
                for (i in 0 until 8) t.corners[i] += (d.corners[i] - t.corners[i]) * factor
                t.status = d.status
                t.lastSeen = nowMs
            }
        }
        val out = ArrayList<TrackedCode>(tracks.size)
        val it = tracks.values.iterator()
        while (it.hasNext()) {
            val t = it.next()
            val age = nowMs - t.lastSeen
            if (age > holdMs + fadeMs) { it.remove(); continue }
            val alpha = if (age <= holdMs) 1f else 1f - (age - holdMs).toFloat() / fadeMs
            out.add(TrackedCode(t.id, t.raw, t.corners.copyOf(), t.status, alpha))
        }
        return out
    }

    fun clear() = tracks.clear()
}
