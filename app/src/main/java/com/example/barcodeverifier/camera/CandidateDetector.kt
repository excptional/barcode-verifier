package com.example.barcodeverifier.camera

import androidx.camera.core.ImageProxy

/**
 * Extension point for "found something barcode-like but could not decode it".
 * ML Kit only reports successfully decoded codes, so unreadable codes need a separate detector
 * (a small TFLite model trained on your packaging, or an OpenCV heuristic for linear codes).
 * Return the number of barcode-like regions in the frame. Must not close the image.
 */
interface CandidateDetector {
    fun countCandidates(image: ImageProxy): Int
}

object NoOpCandidateDetector : CandidateDetector {
    override fun countCandidates(image: ImageProxy): Int = 0
}
