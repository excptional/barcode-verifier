package com.example.barcodeverifier.ui

import android.os.SystemClock
import com.example.barcodeverifier.AppContainer
import android.util.Log
import com.example.barcodeverifier.camera.Feedback
import com.example.barcodeverifier.camera.FrameDiagnostics
import com.example.barcodeverifier.camera.MotionMonitor
import com.example.barcodeverifier.data.EventRow
import com.example.barcodeverifier.data.OrderLoader
import com.example.barcodeverifier.data.SessionSummary
import com.example.barcodeverifier.domain.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class Counters(
    val detected: Int = 0,
    val verified: Int = 0,
    val invalid: Int = 0,
    val duplicate: Int = 0,
    val expired: Int = 0
)

data class DebugInfo(
    val fps: Int,
    val luma: Float,
    val sharpness: Float,
    val glare: Float,
    val gyro: Float,
    val width: Int,
    val height: Int,
    val rotation: Int,
    val mlKitMs: Long,
    val decodedCount: Int,
    val candidateCount: Int,
    val pixelsPerModule: Float?,
    val scanStats: List<String>
)

data class ScanUiState(
    val ready: Boolean = false,
    val loadError: String? = null,
    val batchName: String = "",
    val tracked: List<TrackedCode> = emptyList(),
    val counters: Counters = Counters(),
    val hint: Hint? = null,
    val debug: DebugInfo? = null
)

/**
 * Owns the live verification pipeline for one scanning session:
 * detections -> verify -> track -> hints -> UI state.
 * onFrame() runs on the camera analysis thread; everything is guarded by [lock].
 */
class ScanController(private val container: AppContainer, private val batchId: Long) {
    private class BarcodeInstance(val id: String, var cx: Float, var cy: Float, var lastSeen: Long)
    private val instanceTracker = HashMap<String, MutableList<BarcodeInstance>>()
    private var nextInstanceSeq = 0L

    private val lock = Any()
    @Volatile private var closed = false
    private var verifier: Verifier? = null
    private var batchName = ""
    private val tracker = CodeTracker()
    private val hints = HintEngine()
    private val statusByKey = HashMap<String, Status>()
    private val counts = IntArray(Status.entries.size)
    private val events = ArrayList<EventRow>()
    private val startedAt = System.currentTimeMillis()
    private val sessionStartElapsed = SystemClock.elapsedRealtime()
    private val firstSeen = LinkedHashMap<String, Long>()
    private var firstDecodeElapsed: Long? = null
    private var totalFrames = 0L
    private var lastAnyCodeMs = SystemClock.elapsedRealtime()
    private var frames = 0
    private var fps = 0
    private var fpsWindowStart = SystemClock.elapsedRealtime()

    @Volatile private var viewW = 0f
    @Volatile private var viewH = 0f

    val motion = MotionMonitor(container.app)
    val feedback = Feedback(container.app, container.settings)

    private val _ui = MutableStateFlow(ScanUiState())
    val ui: StateFlow<ScanUiState> = _ui.asStateFlow()

    fun setViewSize(w: Float, h: Float) { viewW = w; viewH = h }

    suspend fun load() {
        try {
            val batch = container.repo.batch(batchId)
            if (batch == null) {
                _ui.update { it.copy(loadError = "Batch not found") }
                return
            }
            val codes = container.repo.codes(batchId)
            val bySerial = container.settings.state.value.bySerial
            val v = withContext(Dispatchers.Default) { Verifier(codes, bySerial) }
            synchronized(lock) {
                if (closed) return
                verifier = v
                batchName = batch.name
                lastAnyCodeMs = SystemClock.elapsedRealtime()
            }
            _ui.update { it.copy(ready = true, batchName = batch.name) }
        } catch (e: Exception) {
            _ui.update { it.copy(loadError = e.message ?: "Could not load batch") }
        }
    }

    private enum class Kind { NONE, GOOD, BAD }

    /** Updates counters/events when a code's status is new or changes. */
    private fun record(key: String, raw: String, status: Status): Kind {
        val old = statusByKey[key]
        if (old == status) return Kind.NONE
        if (old == Status.DUPLICATE && status == Status.VERIFIED) return Kind.NONE  // never downgrade
        if (old != null) counts[old.ordinal]--
        statusByKey[key] = status
        counts[status.ordinal]++
        events.add(EventRow(raw, status.name, System.currentTimeMillis()))
        return if (status == Status.VERIFIED) Kind.GOOD else Kind.BAD
    }

    fun onFrame(dets: List<RawDetection>, quality: FrameQuality, candidateCount: Int, diagnostics: FrameDiagnostics) {
        val now = SystemClock.elapsedRealtime()
        var feedbackKind = Kind.NONE
        synchronized(lock) {
            if (closed) return
            val v = verifier ?: return
            val visibleDets = if (viewW > 0f && viewH > 0f) {
                dets.filter { detection ->
                    val centerX = Geometry.centerX(detection.corners)
                    val centerY = Geometry.centerY(detection.corners)
                    centerX in 0f..viewW && centerY in 0f..viewH
                }
            } else dets
            val out = ArrayList<StatusDetection>(visibleDets.size)

            // Clean up stale instances older than 1 second
            val instIt = instanceTracker.values.iterator()
            while (instIt.hasNext()) {
                val list = instIt.next()
                list.removeIf { now - it.lastSeen > 1000 }
                if (list.isEmpty()) instIt.remove()
            }

            // Group by raw value to handle multiple identical barcodes stably across frames
            for ((raw, group) in visibleDets.groupBy { it.raw }) {
                val verdict = v.evaluate(raw)
                val activeInstances = instanceTracker.getOrPut(raw) { ArrayList() }
                
                val assignedIds = arrayOfNulls<String>(group.size)
                val usedInstanceIndices = BooleanArray(activeInstances.size)

                // Match current detections to active instances by minimum distance
                for (i in group.indices) {
                    val d = group[i]
                    val dcx = Geometry.centerX(d.corners)
                    val dcy = Geometry.centerY(d.corners)
                    
                    var bestDist = Float.MAX_VALUE
                    var bestInstIdx = -1
                    
                    for (j in activeInstances.indices) {
                        if (usedInstanceIndices[j]) continue
                        val inst = activeInstances[j]
                        val dist = kotlin.math.hypot(dcx - inst.cx, dcy - inst.cy)
                        if (dist < bestDist && dist < 250f) {
                            bestDist = dist
                            bestInstIdx = j
                        }
                    }
                    
                    if (bestInstIdx != -1) {
                        usedInstanceIndices[bestInstIdx] = true
                        val inst = activeInstances[bestInstIdx]
                        inst.cx = dcx
                        inst.cy = dcy
                        inst.lastSeen = now
                        assignedIds[i] = inst.id
                    }
                }

                // Assign new stable IDs for unmatched detections
                for (i in group.indices) {
                    if (assignedIds[i] == null) {
                        val newId = if (group.size == 1 && activeInstances.isEmpty()) {
                            raw
                        } else {
                            "$raw#${nextInstanceSeq++}"
                        }
                        val dcx = Geometry.centerX(group[i].corners)
                        val dcy = Geometry.centerY(group[i].corners)
                        activeInstances.add(BarcodeInstance(newId, dcx, dcy, now))
                        assignedIds[i] = newId
                    }
                }

                val multi = group.size > 1
                for (i in group.indices) {
                    val d = group[i]
                    val id = assignedIds[i] ?: raw
                    val status = if (multi && verdict.status == Status.VERIFIED) Status.DUPLICATE else verdict.status
                    out.add(StatusDetection(id, raw, d.corners, status, d.isLinear))
                    val k = record(verdict.key, raw, status)
                    if (k == Kind.BAD) feedbackKind = Kind.BAD
                    else if (k == Kind.GOOD && feedbackKind == Kind.NONE) feedbackKind = Kind.GOOD
                }
            }

            if (visibleDets.isNotEmpty()) {
                lastAnyCodeMs = now
                if (firstDecodeElapsed == null) firstDecodeElapsed = now
                visibleDets.forEach { firstSeen.putIfAbsent(it.raw, now) }
            }
            val tracked = tracker.update(out, now)

            val active = HintRules.evaluate(
                HintInput(
                    viewW = viewW,
                    viewH = viewH,
                    codes = visibleDets.map { it.corners },
                    quality = quality,
                    gyroRadPerSec = motion.magnitude,
                    candidateCount = candidateCount,
                    msSinceAnyCode = now - lastAnyCodeMs
                )
            )
            val hint = hints.update(active, now)

            frames++
            totalFrames++
            if (now - fpsWindowStart >= 1000) {
                fps = frames; frames = 0; fpsWindowStart = now
            }

            val counters = Counters(
                detected = visibleDets.size,
                verified = counts[Status.VERIFIED.ordinal],
                invalid = counts[Status.INVALID.ordinal],
                duplicate = counts[Status.DUPLICATE.ordinal],
                expired = counts[Status.EXPIRED.ordinal]
            )
            val stats = firstSeen.entries.map { (value, seen) ->
                val elapsed = ((seen - sessionStartElapsed) / 1000).coerceAtLeast(0)
                "%02d:%02d  %s".format(elapsed / 60, elapsed % 60, value)
            }
            val debug = DebugInfo(
                fps, quality.meanLuma, quality.sharpness, quality.glareFraction, motion.magnitude,
                diagnostics.width, diagnostics.height, diagnostics.rotation, diagnostics.mlKitMs,
                diagnostics.decodedCount, diagnostics.candidateCount, diagnostics.pixelsPerModule, stats
            )
            _ui.update { it.copy(tracked = tracked, hint = hint, counters = counters, debug = debug) }

            // Keep feedback serialized with close() so a late frame cannot use a released ToneGenerator.
            when (feedbackKind) {
                Kind.GOOD -> feedback.good()
                Kind.BAD -> feedback.bad()
                Kind.NONE -> Unit
            }
        }
    }

    /** Builds the summary and saves the session in the background (survives leaving the screen). */
    fun finish(): SessionSummary {
        val summary = synchronized(lock) {
            val sampleOrder = OrderLoader.loadOrders(container.app)
                .firstOrNull { batchName.contains(it.orderId, ignoreCase = true) }
            SessionSummary(
                batchId = batchId,
                batchName = batchName.ifEmpty { "Batch $batchId" },
                orderId = sampleOrder?.orderId,
                shipperName = sampleOrder?.shipper?.name,
                shipperCompany = sampleOrder?.shipper?.company,
                startedAt = startedAt,
                endedAt = System.currentTimeMillis(),
                verified = counts[Status.VERIFIED.ordinal],
                invalid = counts[Status.INVALID.ordinal],
                duplicate = counts[Status.DUPLICATE.ordinal],
                expired = counts[Status.EXPIRED.ordinal],
                totalExpected = sampleOrder?.boxes?.size ?: counts[Status.VERIFIED.ordinal],
                events = events.toList()
            ).also {
                val elapsed = (SystemClock.elapsedRealtime() - sessionStartElapsed).coerceAtLeast(1L)
                val firstDecodeMs = firstDecodeElapsed?.minus(sessionStartElapsed)?.toString() ?: "none"
                val avgFps = totalFrames * 1000.0 / elapsed
                Log.i(
                    "BarcodeScanStats",
                    "finish uniqueDecoded=${firstSeen.size} timeToFirstDecodeMs=$firstDecodeMs " +
                        "averageFps=%.1f".format(avgFps)
                )
            }
        }
        container.appScope.launch {
            try {
                container.repo.saveSession(batchId, summary)
            } catch (e: Exception) {
                Log.e("ScanController", "Failed to save session for batch $batchId", e)
            }
        }
        return summary
    }

    fun close() {
        synchronized(lock) {
            if (closed) return
            closed = true
            motion.stop()
            feedback.release()
        }
    }
}
