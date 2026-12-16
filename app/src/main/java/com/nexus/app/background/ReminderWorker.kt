package com.nexus.app.background
import android.content.Context
import androidx.work.*
import com.nexus.app.notifications.NexusNotifier
import com.nexus.database.NexusDatabase
import com.nexus.intelligence.context.PersonalContextEngine
import java.util.concurrent.TimeUnit

class ReminderWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result {
        val id = inputData.getLong(ReminderScheduler.KEY_ID, -1L)
        val title = inputData.getString(ReminderScheduler.KEY_TITLE) ?: "Erinnerung"
        val body = inputData.getString(ReminderScheduler.KEY_BODY).orEmpty()
        val recurrence = inputData.getString(ReminderScheduler.KEY_RECURRENCE) ?: "none"
        NexusNotifier(applicationContext).notifyReminder(id.toInt().coerceAtLeast(1), title, body.ifBlank { "Fällig" })
        val engine = PersonalContextEngine(NexusDatabase.getInstance(applicationContext).personalContextDao())
        if (id > 0) { engine.markReminderFired(id); engine.recordEvent("reminder_fired", title.take(80)) }
        if (recurrence == "daily" || recurrence == "weekly") {
            val delay = if (recurrence == "daily") TimeUnit.DAYS.toMillis(1) else TimeUnit.DAYS.toMillis(7)
            val data = workDataOf(ReminderScheduler.KEY_ID to id, ReminderScheduler.KEY_TITLE to title, ReminderScheduler.KEY_BODY to body, ReminderScheduler.KEY_RECURRENCE to recurrence)
            val next = OneTimeWorkRequestBuilder<ReminderWorker>().setInitialDelay(delay, TimeUnit.MILLISECONDS).setInputData(data).build()
            WorkManager.getInstance(applicationContext).enqueue(next)
            engine.getReminder(id)?.let {
                engine.upsertReminder(it.copy(status = "scheduled", triggerAt = System.currentTimeMillis() + delay, workRequestId = next.id.toString(), updatedAt = System.currentTimeMillis()))
            }
        }
        return Result.success()
    }
}
