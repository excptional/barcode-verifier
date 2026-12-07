package com.example.barcodeverifier.ui

import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.example.barcodeverifier.AppContainer
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MessageComposerScreen(
    container: AppContainer,
    sessionId: Long,
    shipperName: String,
    shipperCompany: String,
    initialMessage: String,
    onBack: () -> Unit,
    onSent: () -> Unit
) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var messageBody by remember { mutableStateOf(initialMessage) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Notify Shipper") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                }
            )
        }
    ) { innerPadding ->
        Column(
            Modifier.fillMaxSize().padding(innerPadding).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
            ) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Recipient Shipper (Fixed)", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                    Text("Name: $shipperName", style = MaterialTheme.typography.titleMedium)
                    Text("Company: $shipperCompany", style = MaterialTheme.typography.bodyMedium)
                }
            }

            OutlinedTextField(
                value = messageBody,
                onValueChange = { messageBody = it },
                label = { Text("Message Body (Pre-populated with missing items)") },
                modifier = Modifier.fillMaxWidth().weight(1f),
                minLines = 8
            )

            Button(
                onClick = {
                    scope.launch {
                        container.repo.saveMessage(sessionId, shipperName, shipperCompany, messageBody)
                        Toast.makeText(ctx, "Message sent to shipper successfully!", Toast.LENGTH_LONG).show()
                        onSent()
                    }
                },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Send Message")
            }
        }
    }
}
