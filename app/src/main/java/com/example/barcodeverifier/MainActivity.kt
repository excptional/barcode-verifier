package com.example.barcodeverifier

import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import com.example.barcodeverifier.data.SessionSummary
import com.example.barcodeverifier.ui.BatchListScreen
import com.example.barcodeverifier.ui.ScanScreen
import com.example.barcodeverifier.ui.SummaryScreen

sealed interface Screen {
    data object Batches : Screen
    /** [token] makes every visit a fresh scan session. */
    data class Scan(val batchId: Long, val token: Long) : Screen
    data class Summary(val summary: SessionSummary) : Screen
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        val container = (application as BarcodeApp).container
        setContent {
            MaterialTheme(
                colorScheme = darkColorScheme(
                    primary = Color(0xFF60A5FA),
                    onPrimary = Color(0xFF082548),
                    primaryContainer = Color(0xFF1E3A5F),
                    onPrimaryContainer = Color(0xFFD6E9FF),
                    secondary = Color(0xFF93C5FD),
                    onSecondary = Color(0xFF102A43),
                    secondaryContainer = Color(0xFF1D4ED8),
                    onSecondaryContainer = Color(0xFFDBEAFE),
                    tertiary = Color(0xFF7DD3FC),
                    onTertiary = Color(0xFF082F49)
                )
            ) {
                Surface(Modifier.fillMaxSize()) { AppRoot(container) }
            }
        }
    }
}

@Composable
private fun AppRoot(container: AppContainer) {
    var screen by remember { mutableStateOf<Screen>(Screen.Batches) }
    BackHandler(enabled = screen !is Screen.Batches) { screen = Screen.Batches }

    when (val s = screen) {
        Screen.Batches -> BatchListScreen(
            container = container,
            onScan = { id -> screen = Screen.Scan(id, System.nanoTime()) }
        )
        is Screen.Scan -> ScanScreen(
            container = container,
            batchId = s.batchId,
            sessionToken = s.token,
            onBack = { screen = Screen.Batches }
        )
        is Screen.Summary -> SummaryScreen(
            summary = s.summary,
            onDone = { screen = Screen.Batches }
        )
    }
}
