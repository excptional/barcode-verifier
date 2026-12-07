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
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Info
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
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
import androidx.compose.ui.text.font.FontWeight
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
import com.example.barcodeverifier.data.OrderLoader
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
    onBack: () -> Unit,
    onReceived: (com.example.barcodeverifier.data.SessionSummary) -> Unit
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
                "Camera access is needed to read and verify barcodes. All checking happens on this phone.",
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
                OutlinedButton(onClick = onBack) { Text("Return") }
            }
        }
        return
    }

    ScanContent(container, batchId, sessionToken, onBack, onReceived)
}

@Composable
private fun ScanContent(
    container: AppContainer,
    batchId: Long,
    sessionToken: Long,
    onBack: () -> Unit,
    onReceived: (com.example.barcodeverifier.data.SessionSummary) -> Unit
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

    // Load order product/placement mapping for badges
    val sampleOrder = remember(ui.batchName) {
        val orders = OrderLoader.loadOrders(ctx)
        orders.firstOrNull { ui.batchName.contains(it.orderId, ignoreCase = true) }
    }
    val productMap = remember(sampleOrder) {
        sampleOrder?.boxes?.associateBy { it.barcode } ?: emptyMap()
    }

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

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        // Camera View & Floating Top Suggestion Banner
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .background(Color.Black)
        ) {
            AndroidView(
                factory = { c ->
                    PreviewView(c).apply {
                        scaleType = PreviewView.ScaleType.FILL_CENTER
                        this.controller = camera
                    }
                },
                modifier = Modifier.fillMaxSize().onSizeChanged {
                    controller.setViewSize(it.width.toFloat(), it.height.toFloat())
                }
            )

            OverlayCanvas(ui.tracked, settings.showLabels, productMap)

            // Floating Top Suggestion Banner with ample top margin
            Card(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .statusBarsPadding()
                    .padding(top = 16.dp, start = 16.dp, end = 16.dp)
                    .fillMaxWidth(),
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                elevation = CardDefaults.cardElevation(defaultElevation = 8.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 18.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Info,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(26.dp)
                    )
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        val hint = ui.hint
                        if (hint != null) {
                            Text(
                                text = hint.text,
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 3
                            )
                            if (hint == Hint.TOO_DARK && !torch) {
                                Text(
                                    text = "Tap to enable camera torch",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 2
                                )
                            }
                        } else if (ui.ready) {
                            Text(
                                text = "Scanning: ${ui.batchName}",
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 2
                            )
                            Text(
                                text = "Point camera at shipment barcodes",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2
                            )
                        } else {
                            Text(
                                text = "Preparing camera scanner...",
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 2
                            )
                        }
                    }

                    if (ui.hint == Hint.TOO_DARK && !torch) {
                        Button(
                            onClick = { torch = true },
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary)
                        ) {
                            Text("Torch On", style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
            }

            if (ui.loadError != null) {
                CenterMessage("Could not load batch: ${ui.loadError}")
            }
        }

        // Non-floating Bottom Control Panel (Docked at bottom taking complete width)
        Surface(
            modifier = Modifier.fillMaxWidth(),
            color = MaterialTheme.colorScheme.surfaceVariant,
            shadowElevation = 16.dp
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(20.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // Zoom selector pills
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly
                ) {
                    listOf(1f, 2f, 3f).forEach { ratio ->
                        OutlinedButton(
                            onClick = { zoom = ratio; camera.setZoomRatio(ratio) },
                            modifier = Modifier.weight(1f).padding(horizontal = 4.dp),
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = PaddingValues(vertical = 6.dp)
                        ) {
                            Text(
                                text = "${ratio.toInt()}× Zoom",
                                color = if (zoom == ratio) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }

                // Action Buttons
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = onBack,
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(14.dp),
                        contentPadding = PaddingValues(vertical = 14.dp)
                    ) {
                        Text("Return", color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.Bold)
                    }

                    OutlinedButton(
                        onClick = { torch = !torch },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(14.dp),
                        contentPadding = PaddingValues(vertical = 14.dp)
                    ) {
                        Text(if (torch) "Torch Off" else "Torch On", color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.Bold)
                    }

                    Button(
                        onClick = {
                            val summary = controller.finish()
                            controller.close()
                            onReceived(summary)
                        },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(14.dp),
                        enabled = ui.ready,
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                        contentPadding = PaddingValues(vertical = 14.dp)
                    ) {
                        Text("Received", fontWeight = FontWeight.Bold)
                    }
                }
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
