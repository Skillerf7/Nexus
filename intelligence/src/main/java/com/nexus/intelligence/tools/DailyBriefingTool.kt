package com.nexus.intelligence.tools
import com.nexus.intelligence.agent.*
import com.nexus.intelligence.context.PersonalContextEngine
import com.nexus.projects.ProjectRepository
import java.text.SimpleDateFormat
import java.util.*

class DailyBriefingTool(
    private val repository: ProjectRepository,
    private val contextEngine: PersonalContextEngine,
    private val calendarToday: suspend () -> String = { "Kalender nicht geprüft." },
    private val gmailStatus: suspend () -> String = { "Gmail nicht angebunden." }
) : Tool {
    override val id = "daily"
    override val displayName = "Tagesassistent"
    override val actions = listOf(ToolActionSpec("compose","Tagesübersicht", risk = ActionRisk.READ))
    override suspend fun execute(call: ToolCall): ToolResult {
        if (call.action != "compose") return ToolResult.Failure(FailureKind.UNAVAILABLE, "Unbekannt")
        val day = SimpleDateFormat("EEEE, dd.MM.yyyy", Locale.GERMAN).format(Date())
        val tasks = repository.listOpenTasksOnce()
        val due = repository.dueTasksUntil(System.currentTimeMillis())
        val events = contextEngine.recentEvents(8)
        val cal = try { calendarToday() } catch (_: Exception) { "Kalender: Fehler" }
        val mail = try { gmailStatus() } catch (_: Exception) { "Gmail: Fehler" }
        val sb = StringBuilder("Tagesübersicht – $day\n\nFällig: ${due.size}\n")
        if (due.isEmpty()) sb.append("• keine\n") else due.take(10).forEach { sb.append("• ${it.title}\n") }
        sb.append("\nOffen: ${tasks.size}\n"); tasks.take(10).forEach { sb.append("• ${it.title}\n") }
        sb.append("\nKalender:\n$cal\n\nE-Mail: $mail\n\nKontext:\n")
        if (events.isEmpty()) sb.append("• keine\n") else events.take(5).forEach { sb.append("• [${it.type}] ${it.summary}\n") }
        contextEngine.recordEvent("daily_briefing", "Übersicht erstellt")
        return ToolResult.Success(sb.toString().trim())
    }
}
