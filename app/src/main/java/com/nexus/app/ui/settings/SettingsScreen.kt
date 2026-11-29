package com.nexus.app.ui.settings

import android.Manifest
import android.content.Intent
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.TextButton
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.nexus.app.NexusApplication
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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.nexus.settings.SettingsRepository
import kotlinx.coroutines.launch

@Composable
fun SettingsScreen() {
    val context = LocalContext.current
    val repo = remember { SettingsRepository(context) }
    val scope = rememberCoroutineScope()

    val darkTheme by repo.darkTheme.collectAsState(initial = true)
    val app = remember { context.applicationContext as NexusApplication }
    val briefingEnabled by repo.briefingEnabled.collectAsState(initial = false)
    val briefingHour by repo.briefingHour.collectAsState(initial = 7)
    val briefingLocation by repo.briefingLocation.collectAsState(initial = "")
    val speakReplies by repo.speakReplies.collectAsState(initial = false)
    var locationDraft by remember { mutableStateOf("") }
    var refreshTick by remember { mutableIntStateOf(0) }
    var showAccessibilityInfo by remember { mutableStateOf(false) }
    LaunchedEffect(briefingLocation) { locationDraft = briefingLocation }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { refreshTick++ }

    val micLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { refreshTick++ }
    val locationLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { refreshTick++ }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp)
    ) {
        Text(
            text = "Settings",
            style = MaterialTheme.typography.headlineMedium,
            color = MaterialTheme.colorScheme.primary
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = "NEXUS Konfiguration",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(modifier = Modifier.height(20.dp))

        SettingsSection(title = "Darstellung") {
            SettingsSwitchRow(
                title = "Dunkles Design",
                subtitle = "Premium Dark (Standard)",
                checked = darkTheme,
                onCheckedChange = { enabled ->
                    scope.launch { repo.setDarkTheme(enabled) }
                }
            )
        }

        Spacer(modifier = Modifier.height(16.dp))

        SettingsSection(title = "KI & Modelle") {
            Text(
                text = "Ein lokales Sprachmodell (Chat-KI) ist noch nicht eingebunden – NEXUS arbeitet regelbasiert.\n" +
                    "Die Foto-Analyse läuft bereits lokal (Objekterkennung + Farbanalyse, ohne Cloud).\n" +
                    "Externe KI-Dienste sind nicht eingebunden und standardmäßig aus. Es entstehen keine API-Kosten.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(vertical = 8.dp)
            )
        }

        Spacer(modifier = Modifier.height(16.dp))

        SettingsSection(title = "Berechtigungen – was NEXUS gerade darf") {
            // refreshTick sorgt dafür, dass der Status nach Rückkehr aus den Systemeinstellungen neu gelesen wird
            val statuses = remember(refreshTick) { app.permissions.list("com.nexus.browser.NexusAccessibilityService") }
            statuses.forEach { st ->
                Column(modifier = Modifier.padding(vertical = 6.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = (if (st.granted) "● AN  " else "○ AUS  ") + st.title,
                            style = MaterialTheme.typography.bodyLarge,
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedButton(onClick = {
                            when (st.id) {
                                "microphone" -> if (st.granted) context.startActivity(appSettingsIntent(context)) else micLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                "location" -> if (st.granted) context.startActivity(appSettingsIntent(context)) else locationLauncher.launch(Manifest.permission.ACCESS_COARSE_LOCATION)
                                "accessibility" -> showAccessibilityInfo = true
                                "assistant" -> context.startActivity(Intent(Settings.ACTION_VOICE_INPUT_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                            }
                        }) { Text(if (st.granted) "Verwalten" else "Aktivieren") }
                    }
                    Text(st.explanation, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Text(
                "Aufruf über Seitentaste/Geste: Wähle NEXUS unter „Digitaler Assistent“. Welche Geste das auslöst, legt One UI fest " +
                    "(auf Samsung meist: Einstellungen → Erweiterte Funktionen → Seitentaste). Ein Aktivierungswort wie „Hey NEXUS“ ist noch nicht eingebaut.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 8.dp)
            )
        }

        Spacer(modifier = Modifier.height(16.dp))

        SettingsSection(title = "Wetterbegrüßung") {
            SettingsSwitchRow(
                title = "Beim ersten Öffnen des Assistants täglich begrüßen",
                subtitle = "Standardmäßig aus. Kein Hintergrunddienst – nur beim App-Start, einmal pro Tag.",
                checked = briefingEnabled,
                onCheckedChange = { enabled -> scope.launch { repo.setBriefingEnabled(enabled) } }
            )
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 8.dp)) {
                Text("Frühestens ab ${briefingHour} Uhr", modifier = Modifier.weight(1f))
                OutlinedButton(onClick = { scope.launch { repo.setBriefingHour((briefingHour + 23) % 24) } }) { Text("−") }
                Spacer(Modifier.padding(horizontal = 4.dp))
                OutlinedButton(onClick = { scope.launch { repo.setBriefingHour((briefingHour + 1) % 24) } }) { Text("+") }
            }
            OutlinedTextField(
                value = locationDraft,
                onValueChange = { locationDraft = it },
                label = { Text("Ort (leer = gespeicherter Standardort)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp)
            )
            TextButton(onClick = { scope.launch { repo.setBriefingLocation(locationDraft) } }) { Text("Ort übernehmen") }
            Text(
                "Wetterdaten: Open-Meteo.com (kostenlos, ohne Konto). Dabei wird nur der Ortsname bzw. die Koordinate übertragen.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        Spacer(modifier = Modifier.height(16.dp))

        SettingsSection(title = "Sprachausgabe") {
            SettingsSwitchRow(
                title = "Antworten vorlesen",
                subtitle = "Nutzt die Sprachausgabe von Android. Standardmäßig aus.",
                checked = speakReplies,
                onCheckedChange = { enabled -> scope.launch { repo.setSpeakReplies(enabled) } }
            )
        }

        Spacer(modifier = Modifier.height(16.dp))

        SettingsSection(title = "Datenschutz") {
            Text(
                text = "• Alle Daten bleiben lokal auf dem Gerät\n" +
                        "• Fotos werden nie an externe Dienste gesendet\n" +
                        "• Keine automatische Cloud-KI\n" +
                        "• Keine versteckte Telemetrie\n" +
                        "• Export und Löschung jederzeit möglich (folgt)",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(vertical = 8.dp)
            )
        }

        Spacer(modifier = Modifier.height(16.dp))

        SettingsSection(title = "Über NEXUS") {
            Text(
                text = "Version 0.5.0 – LifeContext, Kleiderschrank, Browser-Agent\n" +
                        "Zielgerät: Samsung Galaxy S22+\n" +
                        "Architektur: Modular, offline-first",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(vertical = 8.dp)
            )
        }
    }

    if (showAccessibilityInfo) {
        AlertDialog(
            onDismissRequest = { showAccessibilityInfo = false },
            title = { Text("Browser-Steuerung aktivieren?") },
            text = {
                Text(
                    "Damit NEXUS Brave sichtbar lesen und Suchergebnisse öffnen kann, brauchst du die Bedienungshilfe " +
                        "„NEXUS Browser-Steuerung“. Sie ist auf Brave beschränkt, liest keine Passwörter, umgeht keine " +
                        "Captchas oder Anmeldungen und tut nichts im Hintergrund. Du schaltest sie unter Einstellungen → " +
                        "Bedienungshilfen → Installierte Apps selbst ein und kannst sie dort jederzeit ausschalten. " +
                        "Falls Android die Option ausgraut („Eingeschränkte Einstellung“): App-Info von NEXUS → ⋮ → " +
                        "Eingeschränkte Einstellungen zulassen."
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    showAccessibilityInfo = false
                    context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                }) { Text("Einstellungen öffnen") }
            },
            dismissButton = { TextButton(onClick = { showAccessibilityInfo = false }) { Text("Abbrechen") } }
        )
    }
}

private fun appSettingsIntent(context: android.content.Context) =
    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, android.net.Uri.parse("package:${context.packageName}"))
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

@Composable
private fun SettingsSection(
    title: String,
    content: @Composable () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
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
private fun SettingsSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(text = title, style = MaterialTheme.typography.bodyLarge)
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
