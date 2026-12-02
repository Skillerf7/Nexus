package com.nexus.app.ui.settings

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.nexus.app.NexusApplication
import com.nexus.localai.LocalAiEngine
import com.nexus.localai.model.ModelDescriptor
import com.nexus.localai.model.ModelStatus
import com.nexus.localai.model.RamEstimator
import com.nexus.localai.runtime.ActivationState
import com.nexus.localai.runtime.JniLlama
import kotlinx.coroutines.launch

/** KI-Verwaltung: Modellordner (SAF), gefundene GGUF-Modelle, Aktivierung, Laufzeit-Einstellungen. */
@Composable
fun AiModelsSection(app: NexusApplication) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val registry = app.modelRegistry
    val engine = app.localAi
    val state by registry.state.collectAsState()
    val activation by engine.activation.collectAsState()
    val stats by engine.lastStats.collectAsState()
    var engineStatus by remember { mutableStateOf<LocalAiEngine.EngineStatus?>(null) }
    var settingsTick by remember { mutableStateOf(0) }
    val cfg = remember(settingsTick) { app.engineSettings() }

    LaunchedEffect(activation, state.activeModelId) { engineStatus = engine.status() }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) {
            // Dauerhafte Leseberechtigung nur für diesen Ordner (kein pauschaler Speicherzugriff).
            context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            registry.setFolder(uri.toString())
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(vertical = 8.dp)) {
        Text(
            if (JniLlama.isAvailable) "Lokale KI-Runtime (llama.cpp): in diesem Build enthalten."
            else "Lokale KI-Runtime nicht verfügbar: ${JniLlama.unavailableReason}. Modelle können gesucht, aber nicht geladen werden.",
            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        val st = engineStatus
        Text(
            when (st) {
                is LocalAiEngine.EngineStatus.Ready -> "Aktives Modell: ${st.model.name}" +
                    (st.model.quantization?.let { " ($it)" } ?: "") + " · Kontext ${st.model.contextLength ?: "?"}"
                LocalAiEngine.EngineStatus.NoModelLoaded -> "Kein Modell aktiv – NEXUS arbeitet regelbasiert."
                is LocalAiEngine.EngineStatus.Failed -> "Letzter Aktivierungsfehler: ${st.reason}"
                is LocalAiEngine.EngineStatus.NoBackend -> "Kein KI-Backend: ${st.reason}"
                null -> "Status wird gelesen …"
            },
            style = MaterialTheme.typography.bodyLarge
        )
        stats?.let {
            Text(
                "Letzte Messung: ${it.tokens} Tokens in ${it.millis / 1000.0} s (${"%.1f".format(it.tokensPerSecond)} Tokens/s)",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        when (val a = activation) {
            is ActivationState.Working -> {
                Text("${a.step} …", style = MaterialTheme.typography.bodyMedium)
                val p = a.progress
                if (p != null) LinearProgressIndicator(progress = { p }, modifier = Modifier.fillMaxWidth())
                else LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }
            is ActivationState.Failed -> Text(a.message, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
            ActivationState.Idle -> Unit
        }

        Spacer(Modifier.height(4.dp))
        Text("Modellordner", style = MaterialTheme.typography.titleSmall)
        Text(
            state.folderUri?.let { Uri2Label.of(it) } ?: "Noch kein Ordner gewählt. Wähle den Ordner, in dem deine .gguf-Dateien liegen (z. B. „KI“).",
            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { picker.launch(null) }) { Text(if (state.folderUri == null) "Ordner wählen" else "Ordner wechseln") }
            if (state.folderUri != null) {
                OutlinedButton(onClick = { registry.rescan() }, enabled = !state.scanning) { Text("Neu scannen") }
                TextButton(onClick = { registry.clearFolder() }) { Text("Ordner entfernen") }
            }
        }
        if (state.scanning) {
            Text("Scanne … ${state.scanProgress ?: ""}", style = MaterialTheme.typography.bodySmall)
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            TextButton(onClick = { registry.cancelScan() }) { Text("Scan abbrechen") }
        }
        state.lastError?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium) }
        if (state.hiddenCount > 0) {
            TextButton(onClick = { registry.rescan(showHidden = true) }) { Text("${state.hiddenCount} entfernte Einträge wieder anzeigen") }
        }

        if (state.folderUri != null && !state.scanning && state.models.isEmpty() && !state.permissionMissing) {
            Text("Im Ordner wurden keine Modelle gefunden (gesucht wird bis zu 3 Ebenen tief nach .gguf).", style = MaterialTheme.typography.bodyMedium)
        }

        state.models.forEach { m ->
            ModelRow(
                m = m, active = m.id == state.activeModelId && st is LocalAiEngine.EngineStatus.Ready,
                contextTokens = cfg.contextTokens, busy = activation is ActivationState.Working,
                onActivate = { scope.launch { engine.loadModel(m.id) } },
                onUnload = { scope.launch { engine.unloadModel() } },
                onRemove = { registry.removeEntry(m.id) }
            )
        }

        Spacer(Modifier.height(4.dp))
        Text("Einstellungen", style = MaterialTheme.typography.titleSmall)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Kontextlänge: ${cfg.contextTokens} Tokens", modifier = Modifier.weight(1f))
            OutlinedButton(onClick = { app.setContextTokens(cfg.contextTokens / 2); settingsTick++ }) { Text("−") }
            Spacer(Modifier.padding(horizontal = 4.dp))
            OutlinedButton(onClick = { app.setContextTokens(cfg.contextTokens * 2); settingsTick++ }) { Text("+") }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("CPU-Threads: ${cfg.threads}", modifier = Modifier.weight(1f))
            OutlinedButton(onClick = { app.setThreads(cfg.threads - 1); settingsTick++ }) { Text("−") }
            Spacer(Modifier.padding(horizontal = 4.dp))
            OutlinedButton(onClick = { app.setThreads(cfg.threads + 1); settingsTick++ }) { Text("+") }
        }
        Text(
            "Änderungen gelten ab dem nächsten Aktivieren eines Modells. Mehr Kontext braucht mehr Arbeitsspeicher.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text("Aktives Modell beim App-Start laden")
                Text("Standardmäßig aus – das Laden dauert und belegt Arbeitsspeicher.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Switch(checked = state.autoload, onCheckedChange = { registry.setAutoload(it) })
        }
    }
}

@Composable
private fun ModelRow(
    m: ModelDescriptor, active: Boolean, contextTokens: Int, busy: Boolean,
    onActivate: () -> Unit, onUnload: () -> Unit, onRemove: () -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
        Text((if (active) "● " else "") + m.displayName, style = MaterialTheme.typography.bodyLarge)
        Text(m.fileName, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        val facts = listOfNotNull(
            "${m.sizeBytes / (1024 * 1024)} MB",
            m.parameterLabel?.let { "Größe $it" },
            m.quantization?.let { "Quant. $it" },
            m.architecture?.let { "Arch. $it" },
            m.contextLength?.let { "max. Kontext $it" }
        )
        Text(facts.joinToString(" · "), style = MaterialTheme.typography.bodySmall)
        if (m.isLoadable) {
            Text(
                "Geschätzter Speicherbedarf bei Kontext $contextTokens: ca. ${RamEstimator.estimateBytes(m, contextTokens) / (1024 * 1024)} MB (grobe Schätzung)",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Text(statusLabel(m), style = MaterialTheme.typography.bodySmall,
            color = if (m.isLoadable) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error)
        m.statusDetail?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
        if (m.duplicateOf != null) Text("Mögliches Duplikat einer anderen Datei im Ordner.", style = MaterialTheme.typography.bodySmall)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (active) OutlinedButton(onClick = onUnload, enabled = !busy) { Text("Entladen") }
            else if (m.isLoadable) OutlinedButton(onClick = onActivate, enabled = !busy) { Text("Aktivieren") }
            TextButton(onClick = onRemove, enabled = !busy) { Text("Aus Liste entfernen") }
        }
    }
}

private fun statusLabel(m: ModelDescriptor) = when (m.status) {
    ModelStatus.COMPATIBLE -> "Kompatibel (Header geprüft)"
    ModelStatus.NEEDS_CHECK -> "Unbekannte Architektur – Laden wird versucht"
    ModelStatus.UNSUPPORTED -> "Nicht unterstützt"
    ModelStatus.CORRUPT -> "Beschädigt / kein gültiges Modell"
    ModelStatus.INCOMPLETE -> "Unvollständig"
    ModelStatus.PERMISSION_MISSING -> "Berechtigung fehlt"
}

private object Uri2Label {
    /** Lesbare Kurzform der Baum-URI (die Dokument-ID enthält meist den Ordnernamen). */
    fun of(uri: String): String = android.net.Uri.decode(uri).substringAfterLast(':').ifBlank { uri }
}
