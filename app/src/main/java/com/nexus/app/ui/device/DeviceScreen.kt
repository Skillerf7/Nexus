package com.nexus.app.ui.device

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.nexus.core.result.NexusResult
import com.nexus.device.DeviceInfoProvider
import com.nexus.ui.theme.NexusCyan
import com.nexus.ui.theme.NexusSuccess
import com.nexus.ui.theme.NexusWarning

@Composable
fun DeviceScreen() {
    val context = LocalContext.current
    val provider = remember { DeviceInfoProvider(context) }

    var deviceInfo by remember { mutableStateOf<DeviceInfoProvider.DeviceInfo?>(null) }
    var batteryInfo by remember { mutableStateOf<DeviceInfoProvider.BatteryInfo?>(null) }
    var memoryInfo by remember { mutableStateOf<DeviceInfoProvider.MemoryInfo?>(null) }
    var storageInfo by remember { mutableStateOf<DeviceInfoProvider.StorageInfo?>(null) }
    var sensors by remember { mutableStateOf<List<DeviceInfoProvider.SensorInfo>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        loading = true
        val d = provider.getDeviceInfo()
        val b = provider.getBatteryInfo()
        val m = provider.getMemoryInfo()
        val s = provider.getStorageInfo()
        val sens = provider.getAvailableSensors()

        if (d is NexusResult.Success) deviceInfo = d.data
        if (b is NexusResult.Success) batteryInfo = b.data
        if (m is NexusResult.Success) memoryInfo = m.data
        if (s is NexusResult.Success) storageInfo = s.data
        if (sens is NexusResult.Success) sensors = sens.data

        if (d is NexusResult.Error) error = d.message
        loading = false
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            text = "Device Control",
            style = MaterialTheme.typography.headlineMedium,
            color = MaterialTheme.colorScheme.primary
        )

        if (loading) {
            CircularProgressIndicator(modifier = Modifier.align(Alignment.CenterHorizontally))
        }

        error?.let {
            Text(text = it, color = MaterialTheme.colorScheme.error)
        }

        // Device Info Card
        deviceInfo?.let { info ->
            InfoCard(title = "Gerät") {
                InfoRow("Modell", info.model)
                InfoRow("Hersteller", info.manufacturer)
                InfoRow("Android", "${info.androidVersion} (API ${info.apiLevel})")
                info.securityPatch?.let { InfoRow("Security Patch", it) }
                info.hardware?.let { InfoRow("Hardware", it) }
            }
        }

        // Battery Card
        batteryInfo?.let { bat ->
            InfoCard(title = "Akku") {
                InfoRow("Ladestand", "${bat.level}%")
                LinearProgressIndicator(
                    progress = { bat.level / 100f },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(8.dp)
                        .padding(vertical = 4.dp),
                    color = when {
                        bat.level > 50 -> NexusSuccess
                        bat.level > 20 -> NexusWarning
                        else -> MaterialTheme.colorScheme.error
                    }
                )
                InfoRow("Status", bat.status)
                InfoRow("Gesundheit", bat.health)
                InfoRow("Quelle", bat.plugged)
                bat.temperatureC?.let { InfoRow("Temperatur", "%.1f °C".format(it)) }
                bat.voltageMv?.let { InfoRow("Spannung", "$it mV") }
                bat.technology?.let { InfoRow("Technologie", it) }
            }
        }

        // Memory Card
        memoryInfo?.let { mem ->
            val usedPct = if (mem.totalMb > 0) {
                ((mem.totalMb - mem.availableMb).toFloat() / mem.totalMb)
            } else 0f
            InfoCard(title = "Arbeitsspeicher") {
                InfoRow("Gesamt", "${mem.totalMb} MB")
                InfoRow("Verfügbar", "${mem.availableMb} MB")
                InfoRow("Schwellenwert", "${mem.thresholdMb} MB")
                LinearProgressIndicator(
                    progress = { usedPct },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(8.dp)
                        .padding(vertical = 4.dp),
                    color = if (mem.lowMemory) MaterialTheme.colorScheme.error else NexusCyan
                )
                if (mem.lowMemory) {
                    Text(
                        "⚠ Niedriger Speicher",
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.labelMedium
                    )
                }
            }
        }

        // Storage Card
        storageInfo?.let { stor ->
            val usedPct = if (stor.totalMb > 0) stor.usedMb.toFloat() / stor.totalMb else 0f
            InfoCard(title = "Speicherplatz") {
                InfoRow("Gesamt", "${stor.totalMb} MB")
                InfoRow("Belegt", "${stor.usedMb} MB")
                InfoRow("Frei", "${stor.availableMb} MB")
                LinearProgressIndicator(
                    progress = { usedPct },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(8.dp)
                        .padding(vertical = 4.dp),
                    color = NexusCyan
                )
            }
        }

        // Sensors Card
        if (sensors.isNotEmpty()) {
            InfoCard(title = "Sensoren (${sensors.size})") {
                sensors.take(12).forEach { s ->
                    InfoRow(s.name.take(32), s.vendor ?: "—")
                }
                if (sensors.size > 12) {
                    Text(
                        text = "… und ${sensors.size - 12} weitere",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(24.dp))
        Text(
            text = "Echte Systemwerte – keine Simulation",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun InfoCard(
    title: String,
    content: @Composable () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant
        )
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.primary
            )
            Spacer(modifier = Modifier.height(8.dp))
            content()
        }
    }
}

@Composable
private fun InfoRow(label: String, value: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium
        )
    }
}
