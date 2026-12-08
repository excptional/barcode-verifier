package com.example.barcodeverifier

import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.barcodeverifier.data.AppThemeMode
import com.example.barcodeverifier.data.SessionSummary
import com.example.barcodeverifier.ui.AuthScreen
import com.example.barcodeverifier.ui.HomeScreen
import com.example.barcodeverifier.ui.MessageComposerScreen
import com.example.barcodeverifier.ui.SearchOrderScreen as OrderSearchScreen
import com.example.barcodeverifier.ui.ScanHistoryScreen
import com.example.barcodeverifier.ui.ScanScreen
import com.example.barcodeverifier.ui.SettingsScreen
import com.example.barcodeverifier.ui.SummaryScreen
import kotlinx.coroutines.launch

sealed interface Screen {
    data object Home : Screen
    data object OrderSearch : Screen
    data class Scan(val batchId: Long, val token: Long) : Screen
    data class Summary(val summary: SessionSummary) : Screen
    data object History : Screen
    data object Settings : Screen
    data class MessageComposer(val sessionId: Long, val shipperName: String, val shipperCompany: String, val initialMessage: String) : Screen
}

private val halfordsTypography = Typography().let { defaults ->
    defaults.copy(
        headlineLarge = defaults.headlineLarge.copy(fontFamily = FontFamily.Default, fontWeight = FontWeight.Bold),
        headlineMedium = defaults.headlineMedium.copy(fontFamily = FontFamily.Default, fontWeight = FontWeight.Bold),
        headlineSmall = defaults.headlineSmall.copy(fontFamily = FontFamily.Default, fontWeight = FontWeight.Bold),
        titleLarge = defaults.titleLarge.copy(fontFamily = FontFamily.Default, fontWeight = FontWeight.SemiBold),
        titleMedium = defaults.titleMedium.copy(fontFamily = FontFamily.Default, fontWeight = FontWeight.SemiBold),
        titleSmall = defaults.titleSmall.copy(fontFamily = FontFamily.Default, fontWeight = FontWeight.SemiBold),
        bodyLarge = defaults.bodyLarge.copy(fontFamily = FontFamily.Default),
        bodyMedium = defaults.bodyMedium.copy(fontFamily = FontFamily.Default),
        bodySmall = defaults.bodySmall.copy(fontFamily = FontFamily.Default),
        labelLarge = defaults.labelLarge.copy(fontFamily = FontFamily.Default, fontWeight = FontWeight.Medium),
        labelMedium = defaults.labelMedium.copy(fontFamily = FontFamily.Default),
        labelSmall = defaults.labelSmall.copy(fontFamily = FontFamily.Default)
    )
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        val container = (application as BarcodeApp).container
        setContent {
            val settings by container.settings.state.collectAsStateWithLifecycle()
            val isDark = when (settings.themeMode) {
                AppThemeMode.DARK -> true
                AppThemeMode.LIGHT -> false
                AppThemeMode.SYSTEM -> isSystemInDarkTheme()
            }

            // Neutral surfaces keep orange reserved for primary actions and small status accents.
            val colorScheme = if (isDark) {
                darkColorScheme(
                    primary = Color(0xFFF2F2F2),
                    onPrimary = Color(0xFF171717),
                    tertiary = Color(0xFFF29931),
                    onTertiary = Color(0xFF24180B),
                    primaryContainer = Color(0xFF303030),
                    onPrimaryContainer = Color(0xFFF2F2F2),
                    secondary = Color(0xFFC5C5C5),
                    onSecondary = Color(0xFF202020),
                    secondaryContainer = Color(0xFF353535),
                    onSecondaryContainer = Color(0xFFE8E8E8),
                    background = Color(0xFF101010),
                    onBackground = Color(0xFFF5F5F5),
                    surface = Color(0xFF181818),
                    onSurface = Color(0xFFF5F5F5),
                    surfaceVariant = Color(0xFF222222),
                    onSurfaceVariant = Color(0xFFB8B8B8),
                    outline = Color(0xFF484848),
                    outlineVariant = Color(0xFF333333)
                )
            } else {
                lightColorScheme(
                    primary = Color(0xFF242424),
                    onPrimary = Color(0xFFFFFFFF),
                    tertiary = Color(0xFFF29931),
                    onTertiary = Color(0xFF24180B),
                    primaryContainer = Color(0xFFF1F1F1),
                    onPrimaryContainer = Color(0xFF252525),
                    secondary = Color(0xFF5B5B5B),
                    onSecondary = Color(0xFFFFFFFF),
                    secondaryContainer = Color(0xFFEAEAEA),
                    onSecondaryContainer = Color(0xFF252525),
                    background = Color(0xFFFFFFFF),
                    onBackground = Color(0xFF202020),
                    surface = Color(0xFFFFFFFF),
                    onSurface = Color(0xFF202020),
                    surfaceVariant = Color(0xFFF6F6F6),
                    onSurfaceVariant = Color(0xFF666666),
                    outline = Color(0xFFDADADA),
                    outlineVariant = Color(0xFFE7E7E7)
                )
            }

            MaterialTheme(
                colorScheme = colorScheme,
                typography = halfordsTypography
            ) {
                Surface(Modifier.fillMaxSize()) { AppRoot(container) }
            }
        }
    }
}

@Composable
private fun AppRoot(container: AppContainer) {
    val isLoggedIn by container.auth.isLoggedIn.collectAsStateWithLifecycle()
    var screen by remember { mutableStateOf<Screen>(Screen.Home) }

    if (!isLoggedIn) {
        AuthScreen(authManager = container.auth)
        return
    }

    BackHandler(enabled = screen !is Screen.Home) {
        screen = Screen.Home
    }

    when (val s = screen) {
        Screen.Home -> HomeScreen(
            container = container,
            authManager = container.auth,
            onNavigateToOrderSearch = { screen = Screen.OrderSearch },
            onOpenHistory = { screen = Screen.History },
            onOpenSettings = { screen = Screen.Settings }
        )
        Screen.OrderSearch -> OrderSearchScreen(
            container = container,
            onBack = { screen = Screen.Home },
            onStartScan = { batchId: Long -> screen = Screen.Scan(batchId, System.nanoTime()) }
        )
        is Screen.Scan -> ScanScreen(
            container = container,
            batchId = s.batchId,
            sessionToken = s.token,
            onBack = { screen = Screen.Home },
            onReceived = { summary -> screen = Screen.Summary(summary) }
        )
        is Screen.Summary -> SummaryScreen(
            container = container,
            summary = s.summary,
            onDone = { screen = Screen.Home },
            onNotifyShipper = { sessionId, name, company, msg ->
                screen = Screen.MessageComposer(sessionId, name, company, msg)
            },
            onBack = { screen = Screen.Home }
        )
        Screen.History -> ScanHistoryScreen(
            container = container,
            onBack = { screen = Screen.Home },
            onSelectSession = { sessionId ->
                container.appScope.launch {
                    val summary = container.repo.getSessionSummary(sessionId)
                    if (summary != null) {
                        screen = Screen.Summary(summary)
                    }
                }
            }
        )
        Screen.Settings -> SettingsScreen(
            container = container,
            onBack = { screen = Screen.Home }
        )
        is Screen.MessageComposer -> MessageComposerScreen(
            container = container,
            sessionId = s.sessionId,
            shipperName = s.shipperName,
            shipperCompany = s.shipperCompany,
            initialMessage = s.initialMessage,
            onBack = { screen = Screen.Home },
            onSent = { screen = Screen.Home }
        )
    }
}
