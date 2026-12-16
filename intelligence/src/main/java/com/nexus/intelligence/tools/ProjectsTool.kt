package com.nexus.intelligence.tools

import com.nexus.database.entity.ProjectEntity
import com.nexus.intelligence.agent.ActionRisk
import com.nexus.intelligence.agent.FailureKind
import com.nexus.intelligence.agent.ParamSpec
import com.nexus.intelligence.agent.Tool
import com.nexus.intelligence.agent.ToolActionSpec
import com.nexus.intelligence.agent.ToolCall
import com.nexus.intelligence.agent.ToolResult
import com.nexus.projects.ProjectRepository
import kotlinx.coroutines.flow.first

/** Projekte und Aufgaben lesen und anlegen – über das vorhandene [ProjectRepository]. Löschen ist bewusst nicht enthalten. */
class ProjectsTool(private val repository: ProjectRepository) : Tool {

    override val id = "projects"
    override val displayName = "Projekte"

    override val actions = listOf(
        ToolActionSpec("list", "Aktive Projekte mit Fortschritt auflisten", examples = listOf("Zeig mir meine Projekte")),
        ToolActionSpec(
            "create", "Ein neues Projekt anlegen",
            params = listOf(ParamSpec("name", "Projektname", question = "Wie soll das Projekt heißen?")),
            risk = ActionRisk.WRITE,
            examples = listOf("Lege ein neues Projekt Hausumbau an")
        ),
        ToolActionSpec("open_tasks", "Offene Aufgaben auflisten", examples = listOf("Welche Aufgaben sind noch offen?")),
        ToolActionSpec(
            "add_task", "Einem Projekt eine Aufgabe hinzufügen",
            params = listOf(
                ParamSpec("title", "Aufgabentext", question = "Wie soll die Aufgabe heißen?"),
                ParamSpec("project", "Name des Projekts", question = "Zu welchem Projekt soll die Aufgabe gehören?")
            ),
            risk = ActionRisk.WRITE,
            examples = listOf("Füge Aufgabe Fliesen bestellen zu Projekt Hausumbau hinzu")
        )
    )

    override suspend fun execute(call: ToolCall): ToolResult = when (call.action) {
        "list" -> repository.getActiveProjects().first().toToolResult { projects ->
            if (projects.isEmpty()) {
                ToolResult.Success("Du hast noch keine aktiven Projekte.", mapOf("count" to "0"))
            } else {
                val shown = projects.take(MAX_LISTED)
                val lines = shown.joinToString("\n") { "• ${it.name} (${formatPercent(it.progress)})" }
                val more = if (projects.size > shown.size) "\n… und ${projects.size - shown.size} weitere" else ""
                ToolResult.Success(
                    "Du hast ${projects.size} aktive Projekte:\n$lines$more",
                    mapOf("count" to projects.size.toString())
                )
            }
        }

        "create" -> {
            val name = call.params["name"].orEmpty()
            repository.createProject(name).toToolResult { projectId ->
                ToolResult.Success("Projekt „$name“ angelegt.", mapOf("id" to projectId.toString()))
            }
        }

        "open_tasks" -> {
            val names = repository.getActiveProjects().first().getOrNull().orEmpty().associate { it.id to it.name }
            repository.getOpenTasks().first().toToolResult { tasks ->
                if (tasks.isEmpty()) {
                    ToolResult.Success("Keine offenen Aufgaben.", mapOf("count" to "0"))
                } else {
                    val shown = tasks.take(MAX_LISTED)
                    val lines = shown.joinToString("\n") {
                        val project = names[it.projectId]?.let { name -> " ($name)" } ?: ""
                        "• ${it.title}$project"
                    }
                    val more = if (tasks.size > shown.size) "\n… und ${tasks.size - shown.size} weitere" else ""
                    ToolResult.Success(
                        "${tasks.size} offene Aufgaben:\n$lines$more",
                        mapOf("count" to tasks.size.toString())
                    )
                }
            }
        }

        "add_task" -> addTask(call.params["project"].orEmpty(), call.params["title"].orEmpty())

        else -> ToolResult.Failure(FailureKind.UNAVAILABLE, "Unbekannte Projekt-Aktion: ${call.action}")
    }

    private suspend fun addTask(projectQuery: String, title: String): ToolResult {
        val projects = repository.getActiveProjects().first().getOrNull()
            ?: return ToolResult.Failure(FailureKind.EXECUTION_ERROR, "Die Projekte konnten nicht geladen werden.")

        val project = findProject(projects, projectQuery)
            ?: return ToolResult.Failure(
                FailureKind.NOT_FOUND,
                if (projects.isEmpty()) {
                    "Es gibt kein aktives Projekt „$projectQuery“. Du hast noch keine Projekte."
                } else {
                    "Es gibt kein eindeutiges aktives Projekt „$projectQuery“. Vorhanden: " +
                        projects.take(MAX_LISTED).joinToString { it.name }
                }
            )

        return repository.createTask(project.id, title).toToolResult { taskId ->
            ToolResult.Success(
                "Aufgabe „$title“ zu „${project.name}“ hinzugefügt.",
                mapOf("id" to taskId.toString(), "projectId" to project.id.toString())
            )
        }
    }

    /** Exakter Name (ohne Groß-/Kleinschreibung), sonst genau ein Teiltreffer. */
    private fun findProject(projects: List<ProjectEntity>, query: String): ProjectEntity? {
        val exact = projects.firstOrNull { it.name.equals(query, ignoreCase = true) }
        if (exact != null) return exact
        return projects.filter { it.name.contains(query, ignoreCase = true) }.singleOrNull()
    }

    private companion object {
        const val MAX_LISTED = 10
    }
}
