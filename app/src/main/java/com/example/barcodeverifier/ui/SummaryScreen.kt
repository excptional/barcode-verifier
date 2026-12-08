package com.example.barcodeverifier.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.example.barcodeverifier.AppContainer
import com.example.barcodeverifier.data.OrderLoader
import com.example.barcodeverifier.data.SessionSummary

data class ItemDisplayRow(
    val barcode: String,
    val productName: String,
    val placement: String,
    val isReceived: Boolean
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SummaryScreen(
    container: AppContainer,
    summary: SessionSummary,
    onDone: () -> Unit,
    onNotifyShipper: (sessionId: Long, shipperName: String, shipperCompany: String, initialMessage: String) -> Unit,
    onBack: () -> Unit
) {
    val ctx = LocalContext.current

    // Load order & boxes to determine received vs missing
    val order = remember(summary.batchName) {
        OrderLoader.loadOrders(ctx)
            .firstOrNull { summary.batchName.contains(it.orderId, ignoreCase = true) }
    }
    val shipperName = summary.shipperName ?: order?.shipper?.name ?: "Priya Nair"
    val shipperCompany =
        summary.shipperCompany ?: order?.shipper?.company ?: "Deccan Packaging Supplies"
    val orderIdStr = summary.orderId ?: order?.orderId ?: "ORD-BATCH"

    val allExpectedBoxes = order?.boxes ?: emptyList()
    val verifiedBarcodes = remember(summary.events) {
        summary.events.filter { it.status == "VERIFIED" }.map { it.value }.toSet()
    }

    val itemRows = remember(allExpectedBoxes, verifiedBarcodes) {
        if (allExpectedBoxes.isNotEmpty()) {
            allExpectedBoxes.map { b ->
                val isRec = verifiedBarcodes.contains(b.barcode)
                ItemDisplayRow(
                    barcode = b.barcode,
                    productName = b.product.name,
                    placement = b.product.placement.formatted.ifEmpty { "Aisle: N/A" },
                    isReceived = isRec
                )
            }
        } else {
            // Fallback if not an order from orders_sample.json
            summary.events.map { e ->
                ItemDisplayRow(
                    barcode = e.value,
                    productName = e.value,
                    placement = "Scanned Code",
                    isReceived = e.status == "VERIFIED"
                )
            }
        }
    }

    val receivedCount = itemRows.count { it.isReceived }
    val totalCount = itemRows.size.coerceAtLeast(1)
    val progress = (receivedCount.toFloat() / totalCount).coerceIn(0f, 1f)

    val missingItems = itemRows.filter { !it.isReceived }
    val missingMessageText = buildString {
        append("Hello $shipperName ($shipperCompany),\n\n")
        append("Regarding order $orderIdStr, the verification scan completed with missing items:\n")
        missingItems.forEach { m ->
            append("• ${m.productName}\n")
        }
        append("\nPlease check and arrange re-shipment at your earliest convenience.\nThank you.")
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Scan summary", style = MaterialTheme.typography.titleMedium) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                }
            )
        }
    ) { innerPadding ->
        LazyColumn(
            Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)
                ) {
                    Column(
                        Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            summary.batchName,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            "Order ID: $orderIdStr · Shipper: $shipperName ($shipperCompany)",
                            style = MaterialTheme.typography.bodyMedium
                        )

                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(
                                Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    "Received: $receivedCount / $totalCount items",
                                    style = MaterialTheme.typography.titleMedium
                                )
                                Text(
                                    "${(progress * 100).toInt()}%",
                                    style = MaterialTheme.typography.titleMedium
                                )
                            }
                            LinearProgressIndicator(
                                progress = { progress },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 4.dp),
                                color = MaterialTheme.colorScheme.tertiary
                            )
                        }

                        Button(
                            onClick = {
                                onNotifyShipper(
                                    summary.sessionId,
                                    shipperName,
                                    shipperCompany,
                                    missingMessageText
                                )
                            },
                            modifier = Modifier.fillMaxWidth(),
                            enabled = missingItems.isNotEmpty() || totalCount > 0
                        ) {
                            Text("Notify to Shipper (${missingItems.count()} missing items)")
                        }
                    }
                }
            }

            item {
                Text(
                    "Received Items (${itemRows.count { it.isReceived }})",
                    style = MaterialTheme.typography.titleMedium
                )
            }

            items(itemRows.filter { it.isReceived }) { item ->
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
                ) {
                    Row(
                        Modifier.padding(14.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            Icons.Default.CheckCircle,
                            contentDescription = "Received",
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Column(
                            Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(item.productName, style = MaterialTheme.typography.titleSmall)
                            Text(
                                "Placement: ${item.placement}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            item {
                Text(
                    "Missing Items (${missingItems.size})",
                    style = MaterialTheme.typography.titleMedium
                )
            }

            if (missingItems.isEmpty()) {
                item {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
                    ) {
                        Text(
                            "All items successfully received!",
                            modifier = Modifier.padding(16.dp),
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                }
            } else {
                items(missingItems) { item ->
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.errorContainer.copy(
                                alpha = 0.3f
                            )
                        )
                    ) {
                        Row(
                            Modifier.padding(14.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                Icons.Default.Warning,
                                contentDescription = "Missing",
                                tint = MaterialTheme.colorScheme.error
                            )
                            Column(
                                Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Text(item.productName, style = MaterialTheme.typography.titleSmall)
                            }
                        }
                    }
                }
            }

            item {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp),
                    horizontalArrangement = Arrangement.End
                ) {
                    OutlinedButton(onClick = onDone) { Text("Done / Return Home") }
                }
            }
        }
    }
}
