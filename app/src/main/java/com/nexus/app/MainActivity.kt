package com.nexus.app

import android.content.Intent
import android.os.Bundle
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
            NexusTheme(darkTheme = darkTheme) {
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
