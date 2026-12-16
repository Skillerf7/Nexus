package com.nexus.app.notifications
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.nexus.app.MainActivity

class NexusNotifier(private val context: Context) {
    init { ensureChannels() }
    fun notifyReminder(id: Int, title: String, body: String) = show(CHANNEL_REMINDERS, id, title, body.take(240))
    fun notifyTask(id: Int, title: String, body: String) = show(CHANNEL_TASKS, id, title, body.take(240))
    private fun show(channel: String, id: Int, title: String, body: String) {
        val open = PendingIntent.getActivity(context, id, Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val n = NotificationCompat.Builder(context, channel).setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle(title).setContentText(body).setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setContentIntent(open).setAutoCancel(true).build()
        try { NotificationManagerCompat.from(context).notify(id, n) } catch (_: SecurityException) {}
    }
    private fun ensureChannels() {
        if (Build.VERSION.SDK_INT < 26) return
        val mgr = context.getSystemService(NotificationManager::class.java) ?: return
        listOf(
            NotificationChannel(CHANNEL_REMINDERS, "Erinnerungen", NotificationManager.IMPORTANCE_DEFAULT),
            NotificationChannel(CHANNEL_TASKS, "Aufgaben", NotificationManager.IMPORTANCE_DEFAULT),
            NotificationChannel(CHANNEL_SYSTEM, "System", NotificationManager.IMPORTANCE_LOW)
        ).forEach { mgr.createNotificationChannel(it) }
    }
    companion object {
        const val CHANNEL_REMINDERS = "nexus_reminders"
        const val CHANNEL_TASKS = "nexus_tasks"
        const val CHANNEL_SYSTEM = "nexus_system"
    }
}
