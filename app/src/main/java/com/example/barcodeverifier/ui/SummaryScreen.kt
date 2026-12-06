package com.example.barcodeverifier.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.example.barcodeverifier.data.SessionSummary
import com.example.barcodeverifier.domain.Status

@Composable
fun SummaryScreen(summary: SessionSummary, onDone: () -> Unit) {
    val ctx = LocalContext.current
    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
        if (uri != null) {
            ctx.contentResolver.openOutputStream(uri)?.use { it.write(summary.toCsv().toByteArray()) }
        }
    }
    Column(Modifier.fillMaxSize().statusBarsPadding().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Session summary", style = MaterialTheme.typography.headlineSmall)
        Text(summary.batchName, style = MaterialTheme.typography.titleMedium)
        Text(
            "${summary.verified} verified · ${summary.invalid} invalid · " +
                "${summary.duplicate} duplicate · ${summary.expired} expired",
            style = MaterialTheme.typography.titleMedium
        )
        Text("Events (${summary.events.size})", style = MaterialTheme.typography.labelLarge)
        LazyColumn(Modifier.weight(1f).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            itemsIndexed(summary.events) { _, e ->
                val color = statusColor(runCatching { Status.valueOf(e.status) }.getOrDefault(Status.INVALID))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(e.status, color = color, style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(end = 4.dp))
                    Text(e.value, style = MaterialTheme.typography.bodySmall, maxLines = 1)
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            OutlinedButton(onClick = { export.launch("scan-session-${summary.startedAt}.csv") }) { Text("Export CSV") }
            Button(onClick = onDone) { Text("Done") }
        }
    }
}
