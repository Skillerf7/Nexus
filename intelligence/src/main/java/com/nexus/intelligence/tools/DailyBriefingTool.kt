package com.nexus.intelligence.tools
import com.nexus.intelligence.agent.*
import com.nexus.intelligence.context.InboxDigest
import com.nexus.intelligence.context.PersonalContextEngine
import com.nexus.projects.ProjectRepository
import java.text.SimpleDateFormat
import java.util.*

/**
 * Tagesassistent. „compose“ ist die volle Übersicht (Begrüßung, neue Nachrichten, Aufgaben, Kalender),
 * „inbox“ nur das, was seit gestern an WhatsApp-, SMS- und Mail-Meldungen eingegangen ist.
 * Nachrichten kommen aus dem Benachrichtigungszugriff; ohne den sieht NEXUS sie nicht und sagt das auch.
 */
class DailyBriefingTool(
    private val repository: ProjectRepository,
    private val contextEngine: PersonalContextEngine,
    private val calendarToday: suspend () -> String = { "Kalender nicht geprüft." },
    private val hasNotificationAccess: () -> Boolean = { true },
    private val clock: () -> Long = { System.currentTimeMillis() }
) : Tool {
    override val id = "daily"
    override val displayName = "Tagesassistent"
    override val actions = listOf(
        ToolActionSpec("compose", "Tagesübersicht", risk = ActionRisk.READ),
        ToolActionSpec("inbox", "Neue Nachrichten und Mails", risk = ActionRisk.READ)
    )

    override suspend fun execute(call: ToolCall): ToolResult = when (call.action) {
        "compose" -> ToolResult.Success(compose())
        "inbox" -> {
            contextEngine.recordEvent("inbox_check", "Neues geprüft")
            ToolResult.Success("Neu eingegangen:\n" + inboxSection(clock()))
        }
        else -> ToolResult.Failure(FailureKind.UNAVAILABLE, "Unbekannt")
    }

    private suspend fun compose(): String {
        val now = clock()
        val day = SimpleDateFormat("EEEE, dd.MM.yyyy", Locale.GERMAN).format(Date(now))
        val tasks = repository.listOpenTasksOnce()
        val due = repository.dueTasksUntil(now)
        val events = contextEngine.recentEvents(8).filter { it.type != "daily_briefing" && it.type != "inbox_check" }
        val cal = try { calendarToday() } catch (_: Exception) { "Kalender: Fehler" }
        val sb = StringBuilder("${greeting(now)}! Heute ist $day.\n\n")
        sb.append("Neu eingegangen:\n").append(inboxSection(now)).append("\n\n")
        sb.append("Fällig: ${due.size}\n")
        if (due.isEmpty()) sb.append("• keine\n") else due.take(10).forEach { sb.append("• ${it.title}\n") }
        sb.append("\nOffen: ${tasks.size}\n"); tasks.take(10).forEach { sb.append("• ${it.title}\n") }
        sb.append("\nKalender:\n$cal")
        if (events.isNotEmpty()) {
            sb.append("\n\nKontext:\n")
            events.take(5).forEach { sb.append("• [${it.type}] ${it.summary}\n") }
        }
        contextEngine.recordEvent("daily_briefing", "Übersicht erstellt")
        return sb.toString().trim()
    }

    private suspend fun inboxSection(now: Long): String {
        if (!hasNotificationAccess()) {
            return "Ich sehe keine neuen WhatsApp-, SMS- oder Mail-Meldungen, weil NEXUS noch keinen Zugriff auf Benachrichtigungen hat. " +
                "Aktiviere ihn in den Android-Einstellungen unter „Zugriff auf Benachrichtigungen“."
        }
        return try {
            InboxDigest.format(contextEngine.recentIncoming(200), now)
                ?: "Keine neuen Nachrichten oder Mails in den letzten 24 Stunden."
        } catch (_: Exception) {
            "Die erfassten Nachrichten konnten nicht gelesen werden."
        }
    }

    private fun greeting(now: Long): String {
        val hour = Calendar.getInstance().apply { timeInMillis = now }.get(Calendar.HOUR_OF_DAY)
        return when (hour) {
            in 5..10 -> "Guten Morgen"
            in 11..17 -> "Guten Tag"
            else -> "Guten Abend"
        }
    }
}
