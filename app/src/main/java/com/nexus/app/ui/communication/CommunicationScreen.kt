package com.nexus.app.ui.communication
import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.nexus.app.NexusApplication
import com.nexus.intelligence.agent.ToolCall
import com.nexus.intelligence.agent.ToolResult
import kotlinx.coroutines.launch

@Composable
fun CommunicationScreen() {
    val context = LocalContext.current
    val app = context.applicationContext as NexusApplication
    val scope = rememberCoroutineScope()
    var status by remember { mutableStateOf("") }
    var contactsGranted by remember {
        mutableStateOf(ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED)
    }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { contactsGranted = it }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Kommunikation", style = MaterialTheme.typography.headlineSmall)
        Text("WhatsApp und Kontakte über den Agenten. Senden immer erst nach Bestätigung im Assistenten.", style = MaterialTheme.typography.bodyMedium)
        if (!contactsGranted) {
            OutlinedButton(onClick = { launcher.launch(Manifest.permission.READ_CONTACTS) }) { Text("Kontakte erlauben") }
        } else Text("Kontakte: erlaubt")
        OutlinedButton(onClick = {
            scope.launch {
                val tool = app.toolRegistry.find("whatsapp")
                status = if (tool == null) "WhatsApp-Tool nicht registriert."
                else when (val r = tool.execute(ToolCall("whatsapp", "status", emptyMap()))) {
                    is ToolResult.Success -> r.message
                    is ToolResult.Failure -> r.message
                }
            }
        }) { Text("WhatsApp-Status prüfen") }
        OutlinedButton(onClick = {
            scope.launch {
                val tool = app.toolRegistry.find("whatsapp")
                status = if (tool == null) "WhatsApp-Tool nicht registriert."
                else when (val r = tool.execute(ToolCall("whatsapp", "recent_incoming", emptyMap()))) {
                    is ToolResult.Success -> r.message
                    is ToolResult.Failure -> r.message
                }
            }
        }) { Text("Eingehende WhatsApp-Summaries") }
        OutlinedButton(onClick = {
            scope.launch {
                val tool = app.toolRegistry.find("gmail")
                status = if (tool == null) "Gmail-Tool nicht registriert."
                else when (val r = tool.execute(ToolCall("gmail", "status", emptyMap()))) {
                    is ToolResult.Success -> r.message
                    is ToolResult.Failure -> r.message
                }
            }
        }) { Text("Gmail-Status") }
        if (status.isNotBlank()) Text(status, style = MaterialTheme.typography.bodySmall)
        Text("Hinweis: Notification-Zugriff für WhatsApp-Eingänge unter Systemeinstellungen → Benachrichtigungszugriff aktivieren.", style = MaterialTheme.typography.bodySmall)
    }
}
