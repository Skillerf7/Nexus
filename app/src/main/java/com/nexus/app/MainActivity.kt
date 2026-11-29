package com.nexus.app

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.os.Bundle
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.sp
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import com.nexus.app.navigation.NexusNavHost
import com.nexus.app.navigation.Routes
import com.nexus.settings.SettingsRepository
import com.nexus.ui.theme.NexusTheme

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val assistLaunch = isAssistIntent(intent)
        setContent {
            val settings = remember { SettingsRepository(applicationContext) }
            val darkTheme by settings.darkTheme.collectAsState(initial = true)
            var crashText by remember { mutableStateOf(CrashReporter.read(applicationContext)) }
            NexusTheme(darkTheme = darkTheme) {
                crashText?.let { text ->
                    AlertDialog(
                        onDismissRequest = {
                            CrashReporter.clear(applicationContext)
                            crashText = null
                        },
                        title = { Text("Letzter Absturz") },
                        text = {
                            Text(
                                text.take(3000),
                                fontSize = 10.sp,
                                modifier = Modifier.verticalScroll(rememberScrollState())
                            )
                        },
                        confirmButton = {
                            TextButton(onClick = {
                                val cm = getSystemService(ClipboardManager::class.java)
                                cm.setPrimaryClip(ClipData.newPlainText("NEXUS Absturz", text))
                            }) { Text("Kopieren") }
                        },
                        dismissButton = {
                            TextButton(onClick = {
                                CrashReporter.clear(applicationContext)
                                crashText = null
                            }) { Text("Schließen") }
                        }
                    )
                }
                Surface(modifier = Modifier.fillMaxSize()) {
                    NexusNavHost(
                        startRoute = if (assistLaunch) Routes.ASSISTANT else Routes.DASHBOARD,
                        assistantAutoListen = assistLaunch
                    )
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (isAssistIntent(intent)) recreate()
    }

    private fun isAssistIntent(intent: Intent?): Boolean =
        intent?.action == Intent.ACTION_ASSIST || intent?.action == ACTION_ASSIST_START

    companion object {
        const val ACTION_ASSIST_START = "com.nexus.app.ACTION_ASSIST_START"
    }
}
