package com.example.barcodeverifier.ui

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings as AndroidSettings
import android.util.Size
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.resolutionselector.AspectRatioStrategy
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.view.CameraController
import androidx.camera.view.LifecycleCameraController
import androidx.camera.view.PreviewView
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.barcodeverifier.AppContainer
import com.example.barcodeverifier.camera.BarcodeFrameAnalyzer
import com.example.barcodeverifier.data.ScanQuality
import com.example.barcodeverifier.domain.Hint
import com.example.barcodeverifier.domain.Status
import java.util.concurrent.Executors

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

@Composable
fun ScanScreen(
    container: AppContainer,
    batchId: Long,
    sessionToken: Long,
    onBack: () -> Unit
) {
    val ctx = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    fun hasPermission() =
        ContextCompat.checkSelfPermission(ctx, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED

    var granted by remember { mutableStateOf(hasPermission()) }
    var asked by remember { mutableStateOf(false) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        granted = ok; asked = true
    }

    // Re-check when returning from system settings.
    DisposableEffect(lifecycleOwner) {
        val obs = LifecycleEventObserver { _, e -> if (e == Lifecycle.Event.ON_RESUME) granted = hasPermission() }
        lifecycleOwner.lifecycle.addObserver(obs)
        onDispose { lifecycleOwner.lifecycle.removeObserver(obs) }
    }
    LaunchedEffect(Unit) { if (!granted) launcher.launch(Manifest.permission.CAMERA) }

    if (!granted) {
        val activity = ctx.findActivity()
        val permanentlyDenied = asked && activity != null &&
            !ActivityCompat.shouldShowRequestPermissionRationale(activity, Manifest.permission.CAMERA)
        Column(
            Modifier.fillMaxSize().padding(24.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                "Camera access is needed to read and verify barcodes. Nothing is uploaded; " +
                    "all checking happens on this phone.",
                style = MaterialTheme.typography.bodyLarge
            )
            Row(Modifier.padding(top = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                if (permanentlyDenied) {
                    Button(onClick = {
                        ctx.startActivity(
                            Intent(AndroidSettings.ACTION_APPLICATION_DETAILS_SETTINGS)
                                .setData(Uri.fromParts("package", ctx.packageName, null))
                        )
                    }) { Text("Open settings") }
                } else {
                    Button(onClick = { launcher.launch(Manifest.permission.CAMERA) }) { Text("Grant camera access") }
                }
                OutlinedButton(onClick = onBack) { Text("Back") }
            }
        }
        return
    }

    ScanContent(container, batchId, sessionToken, onBack)
}

@Composable
private fun ScanContent(
    container: AppContainer,
    batchId: Long,
    sessionToken: Long,
    onBack: () -> Unit
) {
    val ctx = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val controller = remember(batchId, sessionToken) { ScanController(container, batchId) }
    val camera = remember { LifecycleCameraController(ctx) }
    val executor = remember { Executors.newSingleThreadExecutor() }
    val ui by controller.ui.collectAsStateWithLifecycle()
    val settings by container.settings.state.collectAsStateWithLifecycle()
    val analyzer = remember(controller, settings.allFormats) {
        BarcodeFrameAnalyzer(executor, settings.allFormats) { d, q, c, metrics ->
            controller.onFrame(d, q, c, metrics)
        }
    }
    var torch by remember { mutableStateOf(false) }
    var zoom by remember { mutableStateOf(1f) }
    var showScanStats by remember { mutableStateOf(false) }

    DisposableEffect(controller, analyzer, settings.scanQuality) {
        camera.setEnabledUseCases(CameraController.IMAGE_ANALYSIS)
        camera.imageAnalysisBackpressureStrategy = ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST
        camera.setPinchToZoomEnabled(true)
        camera.setTapToFocusEnabled(true)
        val target = Size(settings.scanQuality.width, settings.scanQuality.height)
        val resolution = ResolutionSelector.Builder()
            .setAspectRatioStrategy(AspectRatioStrategy.RATIO_16_9_FALLBACK_AUTO_STRATEGY)
            .setResolutionStrategy(
                ResolutionStrategy(
                    target,
                    if (settings.scanQuality == ScanQuality.MAX)
                        ResolutionStrategy.FALLBACK_RULE_CLOSEST_LOWER_THEN_HIGHER
                    else ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER
                )
            )
            .build()
        camera.imageAnalysisResolutionSelector = resolution
        camera.previewResolutionSelector = resolution
        camera.setImageAnalysisAnalyzer(executor, analyzer)
        camera.bindToLifecycle(lifecycleOwner)
        controller.motion.start()
        onDispose {
            controller.close()
            camera.clearImageAnalysisAnalyzer()
            camera.unbind()
            analyzer.close()
        }
    }
    LaunchedEffect(controller) { controller.load() }
    LaunchedEffect(torch) { camera.enableTorch(torch) }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        AndroidView(
            factory = { c ->
                PreviewView(c).apply {
                    this.controller = camera
                    scaleType = PreviewView.ScaleType.FILL_CENTER
                }
            },
            modifier = Modifier.fillMaxSize().onSizeChanged {
                controller.setViewSize(it.width.toFloat(), it.height.toFloat())
            }
        )

        OverlayCanvas(ui.tracked, settings.showLabels)

        // Keep the scan guidance pill from the original design, positioned at the top.
        Column(
            Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            val hint = ui.hint
            if (hint != null) {
                Row(
                    Modifier.background(Color(0xCC000000), RoundedCornerShape(24.dp))
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(hint.text, color = Color.White, style = MaterialTheme.typography.titleSmall)
                }
                if (hint == Hint.TOO_DARK && !torch) {
                    androidx.compose.material3.TextButton(onClick = { torch = true }) { Text("Torch on") }
                }
            } else if (ui.ready) {
                Text(
                    "Scanning barcodes",
                    color = Color.White,
                    style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier.background(Color(0xCC000000), RoundedCornerShape(24.dp))
                        .padding(horizontal = 16.dp, vertical = 8.dp)
                )
            } else if (ui.loadError == null) {
                Text(
                    "Preparing scanner…",
                    color = Color.White,
                    style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier.background(Color(0xCC000000), RoundedCornerShape(24.dp))
                        .padding(horizontal = 16.dp, vertical = 8.dp)
                )
            }
            val d = ui.debug
            if (settings.debug && d != null) {
                Column(
                    Modifier.background(Color(0xCC000000), RoundedCornerShape(8.dp)).padding(8.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        "${d.width}×${d.height} rot ${d.rotation}°  fps ${d.fps}  ML ${d.mlKitMs} ms",
                        color = Color(0xFFB8C4CF), style = MaterialTheme.typography.labelSmall
                    )
                    Text(
                        "decoded ${d.decodedCount}  candidates ${d.candidateCount}" +
                            (d.pixelsPerModule?.let { "  module ~${"%.1f".format(it)} view px" } ?: ""),
                        color = Color(0xFFB8C4CF), style = MaterialTheme.typography.labelSmall
                    )
                    Text(
                        "luma ${"%.0f".format(d.luma)}  sharp ${"%.0f".format(d.sharpness)}  " +
                            "glare ${"%.1f".format(d.glare * 100)}%  gyro ${"%.2f".format(d.gyro)}",
                        color = Color(0xFFB8C4CF), style = MaterialTheme.typography.labelSmall
                    )
                    androidx.compose.material3.TextButton(
                        onClick = { showScanStats = true },
                        contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp)
                    ) {
                        Text("Unique decoded: ${d.scanStats.size} · View scan stats")
                    }
                }
            }
        }

        if (ui.loadError != null) {
            CenterMessage("Could not load batch: ${ui.loadError}")
        }

        Column(
            Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(1f, 2f, 3f).forEach { ratio ->
                    OutlinedButton(
                        onClick = { zoom = ratio; camera.setZoomRatio(ratio) },
                        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                    ) {
                        Text(
                            "${ratio.toInt()}×",
                            color = if (zoom == ratio) Color(0xFF80CBC4) else Color.White
                        )
                    }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedButton(onClick = onBack) { Text("Cancel", color = Color.White) }
                OutlinedButton(onClick = { torch = !torch }) { Text(if (torch) "Torch off" else "Torch", color = Color.White) }
                Button(onClick = {
                    controller.finish()
                    onBack()
                }, enabled = ui.ready) { Text("Finish") }
            }
        }
    }

    if (showScanStats) {
        val stats = ui.debug?.scanStats.orEmpty()
        AlertDialog(
            onDismissRequest = { showScanStats = false },
            title = { Text("Scan stats · ${stats.size} unique codes") },
            text = {
                Column(
                    Modifier.fillMaxWidth().heightIn(max = 360.dp).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (stats.isEmpty()) Text("No barcode has decoded yet.")
                    stats.forEach { Text(it, style = MaterialTheme.typography.bodySmall) }
                }
            },
            confirmButton = {
                androidx.compose.material3.TextButton(onClick = { showScanStats = false }) { Text("Close") }
            }
        )
    }
}

@Composable
private fun BoxScope.CenterMessage(text: String) {
    Text(
        text, color = Color.White,
        modifier = Modifier.align(Alignment.Center).background(Color(0xCC000000), RoundedCornerShape(12.dp)).padding(16.dp)
    )
}
