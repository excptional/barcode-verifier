package com.example.barcodeverifier.ui

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.barcodeverifier.AppContainer
import com.example.barcodeverifier.data.BatchEntity
import com.example.barcodeverifier.data.SettingsState
import com.example.barcodeverifier.data.ScanQuality
import kotlinx.coroutines.launch

private fun displayName(ctx: Context, uri: Uri): String =
    ctx.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
        if (it.moveToFirst()) it.getString(0) else null
    } ?: "Imported batch"

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BatchListScreen(container: AppContainer, onScan: (Long) -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val batches by container.repo.batches.collectAsStateWithLifecycle(initialValue = emptyList())
    val settings by container.settings.state.collectAsStateWithLifecycle()
    val snack = remember { SnackbarHostState() }
    var showSettings by remember { mutableStateOf(false) }
    var showEditor by remember { mutableStateOf(false) }
    var editingBatch by remember { mutableStateOf<BatchEntity?>(null) }
    var editorName by remember { mutableStateOf("") }
    var editorCodes by remember { mutableStateOf("") }
    var editorError by remember { mutableStateOf<String?>(null) }
    var editorLoading by remember { mutableStateOf(false) }
    var isSaving by remember { mutableStateOf(false) }
    var toDelete by remember { mutableStateOf<BatchEntity?>(null) }

    fun openEditor(batch: BatchEntity?) {
        editingBatch = batch
        editorError = null
        showEditor = true
        if (batch == null) {
            editorName = ""
            editorCodes = ""
            editorLoading = false
        } else {
            editorLoading = true
            scope.launch {
                try {
                    editorName = batch.name
                    editorCodes = container.repo.codes(batch.id).joinToString("\n")
                } catch (e: Exception) {
                    editorError = e.message ?: "Could not load batch"
                } finally {
                    editorLoading = false
                }
            }
        }
    }

    BackHandler(enabled = showEditor) {
        if (!isSaving) showEditor = false
    }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            try {
                val name = displayName(ctx, uri).substringBeforeLast('.')
                val stream = ctx.contentResolver.openInputStream(uri) ?: error("Cannot open file")
                stream.use { container.repo.importBatch(name, it) }
                snack.showSnackbar("Imported \"$name\"")
            } catch (e: Exception) {
                snack.showSnackbar("Import failed: ${e.message}")
            }
        }
    }

    if (showEditor) {
        BatchEditorScreen(
            isEditing = editingBatch != null,
            name = editorName,
            codes = editorCodes,
            error = editorError,
            isLoading = editorLoading,
            isSaving = isSaving,
            onNameChange = { editorName = it },
            onCodesChange = { editorCodes = it },
            onBack = { if (!isSaving) showEditor = false },
            onSave = {
                scope.launch {
                    isSaving = true
                    editorError = null
                    try {
                        val existing = editingBatch
                        if (existing == null) {
                            container.repo.createBatch(editorName, editorCodes)
                            showEditor = false
                            snack.showSnackbar("Batch created")
                        } else {
                            container.repo.updateBatch(existing.id, editorName, editorCodes)
                            showEditor = false
                            snack.showSnackbar("Batch updated")
                        }
                        showEditor = false
                    } catch (e: Exception) {
                        editorError = e.message ?: "Could not save batch"
                    } finally {
                        isSaving = false
                    }
                }
            }
        )
    } else {
        Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Barcode verifier", style = MaterialTheme.typography.titleLarge) },
                actions = { TextButton(onClick = { showSettings = true }) { Text("Settings") } }
            )
        },
        snackbarHost = { SnackbarHost(snack) }
    ) { padding ->
        LazyColumn(
            Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(start = 16.dp, top = 8.dp, end = 16.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
                    elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
                ) {
                    Column(
                        Modifier.padding(20.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                "Your scan library",
                                style = MaterialTheme.typography.headlineSmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                            Text(
                                "Organize barcode lists and start a verification scan.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.78f)
                            )
                        }
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            SummaryStat(
                                label = "BATCHES",
                                value = batches.size.toString(),
                                modifier = Modifier.weight(1f)
                            )
                            SummaryStat(
                                label = "CODES",
                                value = batches.sumOf { it.codeCount }.toString(),
                                modifier = Modifier.weight(1f)
                            )
                        }
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Button(
                                onClick = { openEditor(null) },
                                modifier = Modifier.weight(1f),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 12.dp)
                            ) { Text("＋  Create batch") }
                            androidx.compose.material3.OutlinedButton(
                                onClick = {
                                    picker.launch(arrayOf("text/*", "application/csv", "application/octet-stream"))
                                },
                                modifier = Modifier.weight(1f),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 12.dp)
                            ) { Text("Import file") }
                        }
                    }
                }
            }

            item {
                Row(
                    Modifier.fillMaxWidth().padding(top = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("Your batches", style = MaterialTheme.typography.titleLarge)
                    Text(
                        "${batches.size} total",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            if (batches.isEmpty()) {
                item {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
                    ) {
                        Column(
                            Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 32.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            BarcodeEmptyIllustration()
                            Text("Your library is empty", style = MaterialTheme.typography.titleLarge)
                            Text(
                                "Create your first batch by typing barcode values, or import a CSV or text file.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Row(
                                Modifier.fillMaxWidth().padding(top = 8.dp),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Button(
                                    onClick = { openEditor(null) },
                                    modifier = Modifier.weight(1f),
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 12.dp)
                                ) { Text("Create batch") }
                                androidx.compose.material3.OutlinedButton(
                                    onClick = {
                                        picker.launch(arrayOf("text/*", "application/csv", "application/octet-stream"))
                                    },
                                    modifier = Modifier.weight(1f),
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 12.dp)
                                ) { Text("Import file") }
                            }
                        }
                    }
                }
            } else {
                items(batches, key = { it.id }) { b ->
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
                    ) {
                        Column(
                            Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            Row(
                                Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Text(
                                        b.name,
                                        style = MaterialTheme.typography.titleMedium,
                                        maxLines = 2
                                    )
                                    Text(
                                        "${b.codeCount} codes ready to verify",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Button(
                                    onClick = { onScan(b.id) },
                                    contentPadding = PaddingValues(horizontal = 22.dp, vertical = 10.dp)
                                ) { Text("Scan  ›") }
                            }
                            androidx.compose.material3.HorizontalDivider(
                                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
                            )
                            Row(
                                Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.End,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                TextButton(onClick = { openEditor(b) }) { Text("Edit batch") }
                                TextButton(onClick = { toDelete = b }) {
                                    Text("Delete", color = MaterialTheme.colorScheme.error)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
    }

    toDelete?.let { b ->
        AlertDialog(
            onDismissRequest = { toDelete = null },
            title = { Text("Delete batch?") },
            text = { Text("\"${b.name}\" and its code list will be removed from this phone.") },
            confirmButton = {
                TextButton(onClick = { scope.launch { container.repo.deleteBatch(b.id) }; toDelete = null }) { Text("Delete") }
            },
            dismissButton = { TextButton(onClick = { toDelete = null }) { Text("Cancel") } }
        )
    }

    if (showSettings) {
        SettingsDialog(settings, container, onClose = { showSettings = false })
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun BatchEditorScreen(
    isEditing: Boolean,
    name: String,
    codes: String,
    error: String?,
    isLoading: Boolean,
    isSaving: Boolean,
    onNameChange: (String) -> Unit,
    onCodesChange: (String) -> Unit,
    onBack: () -> Unit,
    onSave: () -> Unit
) {
    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = onBack, enabled = !isSaving) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back"
                        )
                    }
                },
                title = {
                    Text(
                        if (isEditing) "Edit batch" else "Create batch",
                        style = MaterialTheme.typography.titleLarge
                    )
                },
                actions = {
                    TextButton(onClick = onSave, enabled = !isLoading && !isSaving) {
                        if (isSaving) {
                            androidx.compose.material3.CircularProgressIndicator(
                                modifier = Modifier.padding(4.dp),
                                strokeWidth = 2.dp
                            )
                        } else {
                            Text(if (isEditing) "Save" else "Create")
                        }
                    }
                }
            )
        }
    ) { padding ->
        if (isLoading) {
            Column(
                Modifier.fillMaxSize().padding(padding),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                androidx.compose.material3.CircularProgressIndicator()
                Text(
                    "Loading batch…",
                    modifier = Modifier.padding(top = 14.dp),
                    style = MaterialTheme.typography.bodyMedium
                )
            }
        } else {
            Column(
                Modifier.fillMaxSize().padding(padding).padding(horizontal = 20.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                if (isSaving) {
                    androidx.compose.material3.LinearProgressIndicator(Modifier.fillMaxWidth())
                }
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        if (isEditing) "Update your barcode list" else "Build a barcode list",
                        style = MaterialTheme.typography.headlineSmall
                    )
                    Text(
                        "Add a clear name, then enter one code per line. Blank lines and duplicates are skipped.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                OutlinedTextField(
                    value = name,
                    onValueChange = onNameChange,
                    label = { Text("Batch name") },
                    singleLine = true,
                    enabled = !isSaving,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = codes,
                    onValueChange = onCodesChange,
                    label = { Text("Barcode values") },
                    placeholder = { Text("0123456789012\\nABC123…") },
                    minLines = 12,
                    maxLines = 18,
                    enabled = !isSaving,
                    modifier = Modifier.fillMaxWidth().weight(1f)
                )
                if (error != null) {
                    Text(error, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
                }
                Text(
                    "Your list stays on this device.",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun BarcodeEmptyIllustration() {
    val accent = MaterialTheme.colorScheme.primary
    Canvas(Modifier.size(76.dp)) {
        drawRoundRect(
            color = accent.copy(alpha = 0.12f),
            cornerRadius = CornerRadius(20.dp.toPx())
        )
        val barXs = listOf(22f, 29f, 37f, 43f, 52f, 58f).map { it * density }
        val top = 24.dp.toPx()
        val bottom = 52.dp.toPx()
        barXs.forEachIndexed { index, x ->
            val inset = if (index % 2 == 0) 0f else 4.dp.toPx()
            drawLine(
                color = accent,
                start = Offset(x, top + inset),
                end = Offset(x, bottom - inset),
                strokeWidth = if (index % 2 == 0) 2.5.dp.toPx() else 1.5.dp.toPx(),
                cap = androidx.compose.ui.graphics.StrokeCap.Round
            )
        }
    }
}

@Composable
private fun SummaryStat(label: String, value: String, modifier: Modifier = Modifier) {
    Column(
        modifier
            .background(
                MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.08f),
                RoundedCornerShape(14.dp)
            )
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Text(
            label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.72f)
        )
        Text(
            value,
            style = MaterialTheme.typography.headlineSmall,
            color = MaterialTheme.colorScheme.onPrimaryContainer
        )
    }
}

@Composable
private fun SettingsDialog(s: SettingsState, container: AppContainer, onClose: () -> Unit) {
    @Composable
    fun row(label: String, value: Boolean, hint: String? = null, set: (Boolean) -> Unit) {
        Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(label)
                if (hint != null) Text(hint, style = MaterialTheme.typography.bodySmall)
            }
            Switch(checked = value, onCheckedChange = set)
        }
    }
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("Settings") },
        text = {
            Column(Modifier.heightIn(max = 460.dp).verticalScroll(rememberScrollState())) {
                row("Match GS1 by GTIN + serial", s.bySerial, "Off = exact full-string match. Applies to the next scan.") { v ->
                    container.settings.update { it.copy(bySerial = v) }
                }
                row("Sound", s.sound) { v -> container.settings.update { it.copy(sound = v) } }
                row("Vibration", s.haptics) { v -> container.settings.update { it.copy(haptics = v) } }
                row("Show code labels", s.showLabels) { v -> container.settings.update { it.copy(showLabels = v) } }
                Text("Scan quality", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    ScanQuality.entries.forEach { quality ->
                        FilterChip(
                            selected = s.scanQuality == quality,
                            onClick = { container.settings.update { it.copy(scanQuality = quality) } },
                            label = { Text(quality.label.substringBefore(" (")) }
                        )
                    }
                }
                row("Debug overlay", s.debug, "Resolution, fps, ML Kit latency, candidates and scan stats") { v ->
                    container.settings.update { it.copy(debug = v) }
                }
                row("All formats", s.allFormats, "Compare ML Kit's full barcode format set") { v ->
                    container.settings.update { it.copy(allFormats = v) }
                }
            }
        },
        confirmButton = { TextButton(onClick = onClose) { Text("Close") } }
    )
}
