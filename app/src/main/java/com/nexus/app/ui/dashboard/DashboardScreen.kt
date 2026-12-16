package com.nexus.app.ui.dashboard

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
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.nexus.app.navigation.Routes
import com.nexus.core.result.NexusResult
import com.nexus.database.NexusDatabase
import com.nexus.device.DeviceInfoProvider
import com.nexus.knowledge.NoteRepository
import com.nexus.projects.ProjectRepository
import com.nexus.ui.theme.NexusCyan
import com.nexus.ui.theme.NexusSuccess
import com.nexus.ui.theme.NexusWarning

@Composable
fun DashboardScreen(onNavigate: (String) -> Unit = {}) {
    val context = LocalContext.current
    val provider = remember { DeviceInfoProvider(context) }
    val db = remember { NexusDatabase.getInstance(context) }
    val noteRepo = remember { NoteRepository(db.noteDao()) }
    val projectRepo = remember { ProjectRepository(db.projectDao()) }

    var batteryLevel by remember { mutableStateOf<Int?>(null) }
    var availableRam by remember { mutableStateOf<Long?>(null) }
    var totalRam by remember { mutableStateOf<Long?>(null) }
    var availableStorage by remember { mutableStateOf<Long?>(null) }
    var totalStorage by remember { mutableStateOf<Long?>(null) }

    // Flows nur einmal erzeugen, sonst wird bei jeder Recomposition neu abonniert
    val notesFlow = remember { noteRepo.getActiveNotes() }
    val tasksFlow = remember { projectRepo.getOpenTasks() }
    val notesState by notesFlow.collectAsState(initial = NexusResult.Loading)
    val tasksState by tasksFlow.collectAsState(initial = NexusResult.Loading)

    LaunchedEffect(Unit) {
        val b = provider.getBatteryInfo()
        val m = provider.getMemoryInfo()
        val s = provider.getStorageInfo()
        if (b is NexusResult.Success) batteryLevel = b.data.level
        if (m is NexusResult.Success) {
            availableRam = m.data.availableMb
            totalRam = m.data.totalMb
        }
        if (s is NexusResult.Success) {
            availableStorage = s.data.availableMb
            totalStorage = s.data.totalMb
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            text = "NEXUS",
            style = MaterialTheme.typography.headlineLarge,
            color = MaterialTheme.colorScheme.primary
        )
        Text(
            text = "Personal Intelligence Platform",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        Spacer(modifier = Modifier.height(4.dp))

        batteryLevel?.let { level ->
            StatusCard(
                title = "Akku",
                value = "$level %",
                progress = level / 100f,
                progressColor = when {
                    level > 50 -> NexusSuccess
                    level > 20 -> NexusWarning
                    else -> MaterialTheme.colorScheme.error
                }
            )
        }

        if (availableRam != null && totalRam != null) {
            val used = (totalRam!! - availableRam!!).toFloat() / totalRam!!
            StatusCard(
                title = "Arbeitsspeicher",
                value = "${availableRam} MB frei / ${totalRam} MB",
                progress = used,
                progressColor = NexusCyan
            )
        }

        if (availableStorage != null && totalStorage != null) {
            val used = (totalStorage!! - availableStorage!!).toFloat() / totalStorage!!
            StatusCard(
                title = "Speicherplatz",
                value = "${availableStorage} MB frei / ${totalStorage} MB",
                progress = used,
                progressColor = NexusCyan
            )
        }

        // Zugang zu Bereichen, die nicht in der Bottom-Bar sind
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            OutlinedButton(onClick = { onNavigate(Routes.KNOWLEDGE) }, modifier = Modifier.weight(1f)) {
                Text("Notizen")
            }
            OutlinedButton(onClick = { onNavigate(Routes.NETWORK) }, modifier = Modifier.weight(1f)) {
                Text("Network Lab")
            }
            OutlinedButton(onClick = { onNavigate(Routes.CLOTHING) }, modifier = Modifier.weight(1f)) {
                Text("Kleiderschrank")
            }
        }

        // Open Tasks
        when (val ts = tasksState) {
            is NexusResult.Success -> {
                if (ts.data.isNotEmpty()) {
                    InfoListCard(
                        title = "Offene Aufgaben (${ts.data.size})",
                        items = ts.data.take(5).map { it.title }
                    )
                }
            }
            else -> {}
        }

        // Recent Notes
        when (val ns = notesState) {
            is NexusResult.Success -> {
                if (ns.data.isNotEmpty()) {
                    InfoListCard(
                        title = "Letzte Notizen",
                        items = ns.data.take(5).map { it.title.ifBlank { "Ohne Titel" } }
                    )
                }
            }
            else -> {}
        }
    }
}

@Composable
private fun StatusCard(
    title: String,
    value: String,
    progress: Float,
    progressColor: androidx.compose.ui.graphics.Color
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(text = title, style = MaterialTheme.typography.titleMedium)
            Spacer(modifier = Modifier.height(4.dp))
            Text(text = value, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.primary)
            Spacer(modifier = Modifier.height(8.dp))
            LinearProgressIndicator(
                progress = { progress.coerceIn(0f, 1f) },
                modifier = Modifier.fillMaxWidth().height(6.dp),
                color = progressColor
            )
        }
    }
}

@Composable
private fun InfoListCard(title: String, items: List<String>) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(text = title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
            Spacer(modifier = Modifier.height(8.dp))
            items.forEach { item ->
                Text(
                    text = "• $item",
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(vertical = 2.dp)
                )
            }
        }
    }
}
