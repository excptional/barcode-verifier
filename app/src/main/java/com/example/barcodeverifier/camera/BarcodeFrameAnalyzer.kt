package com.example.barcodeverifier.camera

import android.graphics.Matrix
import android.os.SystemClock
import android.util.Log
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.view.CameraController
import androidx.camera.mlkit.vision.MlKitAnalyzer
import com.example.barcodeverifier.domain.FrameQuality
import com.example.barcodeverifier.domain.PixelsPerModule
import com.example.barcodeverifier.domain.RawDetection
import com.google.mlkit.vision.barcode.BarcodeScannerOptions
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.barcode.common.Barcode
import java.util.concurrent.Executor

data class FrameDiagnostics(
    val width: Int = 0,
    val height: Int = 0,
    val rotation: Int = 0,
    val mlKitMs: Long = 0,
    val decodedCount: Int = 0,
    val candidateCount: Int = 0,
    val pixelsPerModule: Float? = null
)

/**
 * CameraX MlKitAnalyzer maps results to PreviewView coordinates; diagnostics are derived from
 * the same ML Kit result so there is no second image pass for potential barcodes.
 */
class BarcodeFrameAnalyzer(
    executor: Executor,
    allFormats: Boolean = true,
    private val onFrame: (List<RawDetection>, FrameQuality, Int, FrameDiagnostics) -> Unit
) : ImageAnalysis.Analyzer {
    private val scanner = BarcodeScanning.getClient(
        BarcodeScannerOptions.Builder().apply {
            if (allFormats) setBarcodeFormats(Barcode.FORMAT_ALL_FORMATS)
            else setBarcodeFormats(
                Barcode.FORMAT_DATA_MATRIX,
                Barcode.FORMAT_CODE_128,
                Barcode.FORMAT_QR_CODE,
                Barcode.FORMAT_EAN_13
            )
            enableAllPotentialBarcodes()
        }.build()
    )

    @Volatile private var quality = FrameQuality.UNKNOWN
    @Volatile private var frameWidth = 0
    @Volatile private var frameHeight = 0
    @Volatile private var frameRotation = 0
    @Volatile private var frameStartedAt = 0L
    private var frameNumber = 0

    private val inner = MlKitAnalyzer(
        listOf(scanner),
        CameraController.COORDINATE_SYSTEM_VIEW_REFERENCED,
        executor
    ) { result ->
        val elapsed = (SystemClock.elapsedRealtimeNanos() - frameStartedAt) / 1_000_000
        val throwable = result.getThrowable(scanner)
        if (throwable != null) {
            Log.e("BarcodeFrameAnalyzer", "ML Kit scanner error", throwable)
        }
        val list = result.getValue(scanner).orEmpty()
        Log.d("BarcodeFrameAnalyzer", "MlKitAnalyzer result: found ${list.size} barcodes in ${elapsed}ms")
        val out = ArrayList<RawDetection>(list.size)
        var potentialCount = 0
        var linearPpm: Float? = null
        for (b in list) {
            val raw = b.rawValue ?: b.displayValue
            if (raw.isNullOrBlank()) {
                potentialCount++
                continue
            }
            val c = FloatArray(8)
            val points = b.cornerPoints
            val bounds = b.boundingBox
            val isLinear = b.format in LINEAR_FORMATS

            if (isLinear && bounds != null) {
                val left = bounds.left.toFloat()
                val top = bounds.top.toFloat()
                val right = bounds.right.toFloat()
                val bottom = bounds.bottom.toFloat()
                val w = right - left
                val minH = (w * 0.30f).coerceAtLeast(36f)
                val cy = (top + bottom) / 2f
                val stableTop = cy - minH / 2f
                val stableBottom = cy + minH / 2f

                c[0] = left; c[1] = stableTop
                c[2] = right; c[3] = stableTop
                c[4] = right; c[5] = stableBottom
                c[6] = left; c[7] = stableBottom
            } else if (points != null && points.size >= 4) {
                for (i in 0 until 4) {
                    c[2 * i] = points[i].x.toFloat()
                    c[2 * i + 1] = points[i].y.toFloat()
                }
            } else if (bounds != null) {
                c[0] = bounds.left.toFloat()
                c[1] = bounds.top.toFloat()
                c[2] = bounds.right.toFloat()
                c[3] = bounds.top.toFloat()
                c[4] = bounds.right.toFloat()
                c[5] = bounds.bottom.toFloat()
                c[6] = bounds.left.toFloat()
                c[7] = bounds.bottom.toFloat()
            } else continue

            out.add(RawDetection(raw, c, isLinear))
            if (isLinear && linearPpm == null && bounds != null) {
                linearPpm = PixelsPerModule.estimate(bounds.width().toFloat(), raw, b.format)
            }
        }
        onFrame(
            out, quality, potentialCount,
            FrameDiagnostics(
                width = frameWidth,
                height = frameHeight,
                rotation = frameRotation,
                mlKitMs = elapsed,
                decodedCount = out.size,
                candidateCount = potentialCount,
                pixelsPerModule = linearPpm
            )
        )
    }

    override fun analyze(image: ImageProxy) {
        frameWidth = image.width
        frameHeight = image.height
        frameRotation = image.imageInfo.rotationDegrees
        frameNumber++
        if (frameNumber % 30 == 0) {
            Log.d("BarcodeFrameAnalyzer", "Analyzing frame #$frameNumber: ${image.width}x${image.height}")
        }
        if (frameNumber % QUALITY_SAMPLE_EVERY == 1) quality = FrameQualityAnalyzer.compute(image)
        frameStartedAt = SystemClock.elapsedRealtimeNanos()
        inner.analyze(image)
    }

    override fun getTargetCoordinateSystem(): Int = inner.targetCoordinateSystem
    override fun updateTransform(matrix: Matrix?) = inner.updateTransform(matrix)
    fun close() = scanner.close()

    companion object {
        private const val QUALITY_SAMPLE_EVERY = 3
        private val LINEAR_FORMATS = setOf(
            Barcode.FORMAT_CODE_128, Barcode.FORMAT_CODE_39, Barcode.FORMAT_CODE_93,
            Barcode.FORMAT_CODABAR, Barcode.FORMAT_EAN_13, Barcode.FORMAT_EAN_8,
            Barcode.FORMAT_ITF, Barcode.FORMAT_UPC_A, Barcode.FORMAT_UPC_E
        )
    }
}
