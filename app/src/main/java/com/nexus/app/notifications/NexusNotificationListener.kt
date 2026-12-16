package com.nexus.app.notifications
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import com.nexus.database.NexusDatabase
import com.nexus.intelligence.context.PersonalContextEngine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Erfasst zugängliche Benachrichtigungen (z. B. WhatsApp). Speichert nur kurze Summaries.
 * Benutzer muss Notification-Zugriff in den Systemeinstellungen erteilen.
 */
class NexusNotificationListener : NotificationListenerService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        val n = sbn ?: return
        val pkg = n.packageName ?: return
        if (!pkg.contains("whatsapp", ignoreCase = true) && pkg != "com.nexus.app") return
        val extras = n.notification.extras ?: return
        val title = extras.getCharSequence("android.title")?.toString().orEmpty()
        val text = extras.getCharSequence("android.text")?.toString().orEmpty()
        if (title.isBlank() && text.isBlank()) return
        scope.launch {
            try {
                val engine = PersonalContextEngine(NexusDatabase.getInstance(applicationContext).personalContextDao())
                engine.recordIncoming(pkg, title, text)
            } catch (_: Exception) {}
        }
    }
}
