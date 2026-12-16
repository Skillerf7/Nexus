package com.nexus.app.notifications
import android.app.Notification
import android.content.Context
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import androidx.core.app.NotificationManagerCompat
import com.nexus.database.NexusDatabase
import com.nexus.intelligence.context.IncomingCategory
import com.nexus.intelligence.context.PersonalContextEngine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/** True, wenn der Benutzer NEXUS den Zugriff auf Benachrichtigungen erteilt hat. */
fun hasNotificationAccess(context: Context): Boolean =
    NotificationManagerCompat.getEnabledListenerPackages(context).contains(context.packageName)

/**
 * Erfasst Benachrichtigungen von WhatsApp, Mail-, SMS- und Messenger-Apps. Speichert nur kurze Summaries
 * (7 Tage). Sammel- und Dauerbenachrichtigungen werden übersprungen, damit nichts doppelt gezählt wird.
 * Benutzer muss Notification-Zugriff in den Systemeinstellungen erteilen.
 */
class NexusNotificationListener : NotificationListenerService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        val n = sbn ?: return
        val pkg = n.packageName ?: return
        if (!IncomingCategory.isTracked(pkg)) return
        if (n.isOngoing) return
        if (n.notification.flags and Notification.FLAG_GROUP_SUMMARY != 0) return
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
