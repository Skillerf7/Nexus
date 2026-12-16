package com.nexus.intelligence.tools
import com.nexus.intelligence.agent.*
import com.nexus.intelligence.context.PersonalContextEngine
import com.nexus.projects.ProjectRepository
import java.text.SimpleDateFormat
import java.util.*

class TasksTool(private val repository: ProjectRepository, private val contextEngine: PersonalContextEngine) : Tool {
    override val id = "tasks"
    override val displayName = "Aufgaben"
    override val actions = listOf(
        ToolActionSpec("create","Anlegen", listOf(ParamSpec("title","Titel",true), ParamSpec("priority","0-3",false), ParamSpec("due","yyyy-MM-dd",false), ParamSpec("recurrence","none|daily|weekly",false), ParamSpec("project","Projekt",false)), ActionRisk.WRITE),
        ToolActionSpec("list_open","Offen", emptyList(), ActionRisk.READ),
        ToolActionSpec("list_due","Fällig", emptyList(), ActionRisk.READ),
        ToolActionSpec("complete","Erledigen", listOf(ParamSpec("title","Titel",true)), ActionRisk.WRITE)
    )
    override suspend fun execute(call: ToolCall): ToolResult {
        return when (call.action) {
        "create" -> {
            val title = call.params["title"].orEmpty().trim()
            if (title.isBlank()) ToolResult.Failure(FailureKind.INVALID_PARAMS, "Titel fehlt")
            else {
                val projectId = call.params["project"]?.takeIf { it.isNotBlank() }?.let {
                    repository.findActiveProjectId(it) ?: return ToolResult.Failure(FailureKind.NOT_FOUND, "Projekt fehlt")
                } ?: repository.ensureProject(contextEngine.getPreference(PersonalContextEngine.PREF_PERSONAL_PROJECT) ?: "Persönlich")
                val priority = call.params["priority"]?.toIntOrNull()?.coerceIn(0,3) ?: 0
                val due = call.params["due"]?.takeIf { it.isNotBlank() }?.let { try { SimpleDateFormat("yyyy-MM-dd", Locale.US).parse(it)?.time } catch (_: Exception) { null } }
                val rec = call.params["recurrence"]?.lowercase()?.takeIf { it in setOf("daily","weekly","monthly") } ?: "none"
                repository.createTaskDetailed(projectId, title, priority, due, rec).toToolResult { id ->
                    contextEngine.recordEvent("task_created", title.take(80))
                    ToolResult.Success("Aufgabe „$title“ angelegt.", mapOf("id" to id.toString()))
                }
            }
        }
        "list_open" -> {
            val tasks = repository.listOpenTasksOnce()
            if (tasks.isEmpty()) ToolResult.Success("Keine offenen Aufgaben.", mapOf("count" to "0"))
            else ToolResult.Success(tasks.take(30).joinToString("\n") { "• ${it.title}" }, mapOf("count" to tasks.size.toString()))
        }
        "list_due" -> {
            val tasks = repository.dueTasksUntil(System.currentTimeMillis())
            if (tasks.isEmpty()) ToolResult.Success("Keine fälligen Aufgaben.", mapOf("count" to "0"))
            else ToolResult.Success(tasks.joinToString("\n") { "• ${it.title}" })
        }
        "complete" -> {
            val task = repository.findOpenTask(call.params["title"].orEmpty()) ?: return ToolResult.Failure(FailureKind.NOT_FOUND, "Nicht gefunden")
            repository.completeTask(task.id).toToolResult {
                contextEngine.recordEvent("task_done", task.title.take(80))
                ToolResult.Success("Erledigt: ${task.title}")
            }
        }
        else -> ToolResult.Failure(FailureKind.UNAVAILABLE, "Unbekannt")
    }
    }
}
