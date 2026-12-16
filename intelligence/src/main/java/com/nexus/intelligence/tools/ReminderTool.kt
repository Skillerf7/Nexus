package com.nexus.intelligence.tools
import com.nexus.database.entity.ReminderEntity
import com.nexus.intelligence.agent.*
import com.nexus.intelligence.context.PersonalContextEngine
import java.text.SimpleDateFormat
import java.util.*

interface ReminderScheduleBridge {
    fun schedule(reminderId: Long, title: String, body: String, triggerAt: Long, recurrence: String): String?
    fun cancel(workRequestId: String)
    fun scheduleDailyBriefingAtHour(hourOfDay: Int)
    fun cancelDailyBriefing()
}

class ReminderTool(private val contextEngine: PersonalContextEngine, private val scheduler: ReminderScheduleBridge) : Tool {
    override val id = "reminders"
    override val displayName = "Erinnerungen"
    override val actions = listOf(
        ToolActionSpec("schedule","Planen", listOf(ParamSpec("title","Titel",true), ParamSpec("when","yyyy-MM-dd HH:mm",true), ParamSpec("recurrence","none|daily|weekly",false), ParamSpec("body","Text",false)), ActionRisk.WRITE),
        ToolActionSpec("cancel","Abbrechen", listOf(ParamSpec("key","ID/Key",true)), ActionRisk.WRITE)
    )
    override suspend fun execute(call: ToolCall): ToolResult {
        return when (call.action) {
        "schedule" -> {
            val title = call.params["title"].orEmpty().trim()
            val trigger = parse(call.params["when"].orEmpty()) ?: return ToolResult.Failure(FailureKind.INVALID_PARAMS, "Zeit ungültig")
            if (title.isBlank()) return ToolResult.Failure(FailureKind.INVALID_PARAMS, "Titel fehlt")
            if (trigger <= System.currentTimeMillis()) return ToolResult.Failure(FailureKind.INVALID_PARAMS, "Zeit in der Vergangenheit")
            val recurrence = call.params["recurrence"]?.lowercase()?.takeIf { it in setOf("daily","weekly") } ?: "none"
            val body = call.params["body"].orEmpty().take(PersonalContextEngine.MAX_SUMMARY)
            val dedupe = "rem:${title.lowercase()}|$trigger|$recurrence"
            contextEngine.getReminderByKey(dedupe)?.takeIf { it.status == "scheduled" }?.let {
                return ToolResult.Success("Bereits geplant.", mapOf("id" to it.id.toString()))
            }
            val now = System.currentTimeMillis()
            val entity = ReminderEntity(title = title, body = body, triggerAt = trigger, recurrence = recurrence, status = "scheduled", dedupeKey = dedupe, createdAt = now, updatedAt = now)
            val id = contextEngine.upsertReminder(entity)
            val workId = scheduler.schedule(id, title, body, trigger, recurrence)
            if (workId != null) contextEngine.upsertReminder(entity.copy(id = id, workRequestId = workId, updatedAt = System.currentTimeMillis()))
            contextEngine.recordEvent("reminder_scheduled", title.take(80))
            ToolResult.Success("Erinnerung „$title“ geplant.", mapOf("id" to id.toString()))
        }
        "cancel" -> {
            val key = call.params["key"].orEmpty()
            val rem = key.toLongOrNull()?.let { contextEngine.getReminder(it) } ?: contextEngine.getReminderByKey(key)
                ?: return ToolResult.Failure(FailureKind.NOT_FOUND, "Nicht gefunden")
            rem.workRequestId?.let { scheduler.cancel(it) }
            contextEngine.cancelReminder(rem.id)
            ToolResult.Success("Abgebrochen: ${rem.title}")
        }
        else -> ToolResult.Failure(FailureKind.UNAVAILABLE, "Unbekannt")
    }
    }
    private fun parse(raw: String): Long? = try { SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).apply { timeZone = TimeZone.getDefault() }.parse(raw)?.time } catch (_: Exception) { null }
}
