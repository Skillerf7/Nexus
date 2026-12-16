package com.nexus.app.background
import android.content.Context
import androidx.work.*
import com.nexus.intelligence.tools.ReminderScheduleBridge
import java.util.*
import java.util.concurrent.TimeUnit

class ReminderScheduler(private val context: Context) : ReminderScheduleBridge {
    override fun schedule(reminderId: Long, title: String, body: String, triggerAt: Long, recurrence: String): String? {
        val delay = (triggerAt - System.currentTimeMillis()).coerceAtLeast(0L)
        val data = workDataOf(KEY_ID to reminderId, KEY_TITLE to title, KEY_BODY to body, KEY_RECURRENCE to recurrence)
        val unique = "nexus_reminder_$reminderId"
        val req = OneTimeWorkRequestBuilder<ReminderWorker>().setInitialDelay(delay, TimeUnit.MILLISECONDS).setInputData(data).addTag(unique).build()
        WorkManager.getInstance(context).enqueueUniqueWork(unique, ExistingWorkPolicy.REPLACE, req)
        return req.id.toString()
    }
    override fun cancel(workRequestId: String) {
        try { WorkManager.getInstance(context).cancelWorkById(UUID.fromString(workRequestId)) } catch (_: Exception) {}
    }
    override fun scheduleDailyBriefingAtHour(hourOfDay: Int) {
        val hour = hourOfDay.coerceIn(0, 23)
        val delay = millisUntilNextHour(hour)
        val req = OneTimeWorkRequestBuilder<DailyBriefingWorker>().setInitialDelay(delay, TimeUnit.MILLISECONDS)
            .setInputData(workDataOf(KEY_HOUR to hour)).addTag(TAG_DAILY).build()
        WorkManager.getInstance(context).enqueueUniqueWork(TAG_DAILY, ExistingWorkPolicy.REPLACE, req)
    }
    override fun cancelDailyBriefing() { WorkManager.getInstance(context).cancelUniqueWork(TAG_DAILY) }
    fun scheduleDueTaskScan() {
        val req = PeriodicWorkRequestBuilder<DueTaskWorker>(6, TimeUnit.HOURS).addTag(TAG_DUE).build()
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(TAG_DUE, ExistingPeriodicWorkPolicy.KEEP, req)
    }
    companion object {
        const val KEY_ID = "reminder_id"; const val KEY_TITLE = "title"; const val KEY_BODY = "body"
        const val KEY_RECURRENCE = "recurrence"; const val KEY_HOUR = "hour"
        const val TAG_DAILY = "nexus_daily_briefing"; const val TAG_DUE = "nexus_due_tasks"
        fun millisUntilNextHour(hour: Int): Long {
            val cal = Calendar.getInstance(TimeZone.getDefault())
            val now = cal.timeInMillis
            cal.set(Calendar.HOUR_OF_DAY, hour); cal.set(Calendar.MINUTE, 0); cal.set(Calendar.SECOND, 0); cal.set(Calendar.MILLISECOND, 0)
            if (cal.timeInMillis <= now) cal.add(Calendar.DAY_OF_YEAR, 1)
            return cal.timeInMillis - now
        }
    }
}
