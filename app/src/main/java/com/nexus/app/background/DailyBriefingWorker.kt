package com.nexus.app.background
import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.nexus.app.notifications.NexusNotifier
import com.nexus.app.notifications.hasNotificationAccess
import com.nexus.database.NexusDatabase
import com.nexus.intelligence.agent.ToolCall
import com.nexus.intelligence.agent.ToolResult
import com.nexus.intelligence.context.PersonalContextEngine
import com.nexus.intelligence.tools.DailyBriefingTool
import com.nexus.projects.ProjectRepository

class DailyBriefingWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result {
        return try {
        val db = NexusDatabase.getInstance(applicationContext)
        val engine = PersonalContextEngine(db.personalContextDao())
        if (engine.getPreference(PersonalContextEngine.PREF_DAILY_BRIEFING_ENABLED) == "false") return Result.success()
        val tool = DailyBriefingTool(ProjectRepository(db.projectDao()), engine, hasNotificationAccess = { hasNotificationAccess(applicationContext) })
        val text = when (val r = tool.execute(ToolCall("daily", "compose", emptyMap()))) {
            is ToolResult.Success -> r.message.take(240)
            is ToolResult.Failure -> r.message.take(240)
        }
        NexusNotifier(applicationContext).notifyReminder(3001, "NEXUS Tagesübersicht", text)
        val hour = inputData.getInt(ReminderScheduler.KEY_HOUR, engine.getPreference(PersonalContextEngine.PREF_DAILY_BRIEFING_HOUR)?.toIntOrNull() ?: 8)
        ReminderScheduler(applicationContext).scheduleDailyBriefingAtHour(hour)
        Result.success()
    } catch (_: Exception) { Result.retry() }
    }
}
