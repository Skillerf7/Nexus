package com.nexus.app.ui.network

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.nexus.core.result.NexusResult
import com.nexus.network.NetworkDiagnostics
import kotlinx.coroutines.launch

@Composable
fun NetworkScreen() {
    val context = LocalContext.current
    val diag = remember { NetworkDiagnostics(context) }
    val scope = rememberCoroutineScope()

    var info by remember { mutableStateOf<NetworkDiagnostics.ConnectionInfo?>(null) }
    var pingResult by remember { mutableStateOf<String?>(null) }
    var loading by remember { mutableStateOf(true) }

    fun refresh() {
        scope.launch {
            loading = true
            val r = diag.getConnectionInfo()
            if (r is NexusResult.Success) info = r.data
            loading = false
        }
    }

    LaunchedEffect(Unit) { refresh() }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp)
    ) {
        Text("Network Lab", style = MaterialTheme.typography.headlineMedium, color = MaterialTheme.colorScheme.primary)
        Text("Diagnose – nur eigene Verbindung", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(modifier = Modifier.height(16.dp))

        Card(modifier = Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
            Column(modifier = Modifier.padding(16.dp)) {
                if (loading) Text("Lade…")
                info?.let { i ->
                    Text("Verbunden: ${if (i.isConnected) "Ja" else "Nein"}")
                    Text("Transport: ${i.transport}")
                    Text("Internet: ${if (i.hasInternet) "Ja" else "Nein / nicht validiert"}")
                    i.wifiSsid?.let { Text("SSID: $it") }
                    i.linkSpeedMbps?.let { Text("Link Speed: $it Mbps") }
                    i.rssi?.let { Text("RSSI: $it dBm") }
                }
            }
        }

        Spacer(modifier = Modifier.height(12.dp))
        Button(onClick = { refresh() }, modifier = Modifier.fillMaxWidth()) {
            Text("Aktualisieren")
        }
        Spacer(modifier = Modifier.height(8.dp))
        Button(
            onClick = {
                scope.launch {
                    pingResult = "Pinge…"
                    when (val r = diag.pingHost()) {
                        is NexusResult.Success -> pingResult = "Latenz zu 8.8.8.8: ${r.data} ms"
                        is NexusResult.Error -> pingResult = r.message
                        else -> {}
                    }
                }
            },
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("Ping 8.8.8.8")
        }
        pingResult?.let {
            Spacer(modifier = Modifier.height(8.dp))
            Text(it, style = MaterialTheme.typography.bodyMedium)
        }
    }
}
