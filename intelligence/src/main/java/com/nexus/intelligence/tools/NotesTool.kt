package com.nexus.intelligence.tools

import com.nexus.database.entity.NoteEntity
import com.nexus.intelligence.agent.FailureKind
import com.nexus.intelligence.agent.ParamSpec
import com.nexus.intelligence.agent.Tool
import com.nexus.intelligence.agent.ToolActionSpec
import com.nexus.intelligence.agent.ToolCall
import com.nexus.intelligence.agent.ToolResult
import com.nexus.intelligence.agent.ActionRisk
import com.nexus.knowledge.NoteRepository
import kotlinx.coroutines.flow.first

/** Notizen lesen, suchen und anlegen – über das vorhandene [NoteRepository]. Löschen ist bewusst nicht enthalten. */
class NotesTool(private val repository: NoteRepository) : Tool {

    override val id = "notes"
    override val displayName = "Notizen"

    override val actions = listOf(
        ToolActionSpec("list", "Deine Notizen auflisten", examples = listOf("Zeig mir meine Notizen")),
        ToolActionSpec(
            "create", "Eine neue Notiz speichern",
            params = listOf(
                ParamSpec("title", "Titel bzw. Text der Notiz", question = "Was soll in der Notiz stehen?"),
                ParamSpec("content", "Ausführlicher Inhalt", required = false)
            ),
            risk = ActionRisk.WRITE,
            examples = listOf("Neue Notiz: Milch kaufen")
        ),
        ToolActionSpec(
            "search", "Notizen durchsuchen",
            params = listOf(ParamSpec("query", "Suchbegriff", question = "Wonach soll ich in den Notizen suchen?")),
            examples = listOf("Suche in meinen Notizen nach Milch")
        )
    )

    override suspend fun execute(call: ToolCall): ToolResult = when (call.action) {
        "list" -> repository.getActiveNotes().first().toToolResult { notes ->
            if (notes.isEmpty()) {
                ToolResult.Success("Du hast noch keine Notizen.", mapOf("count" to "0"))
            } else {
                ToolResult.Success(listText("Du hast ${notes.size} Notizen:", notes), mapOf("count" to notes.size.toString()))
            }
        }

        "search" -> {
            val query = call.params["query"].orEmpty()
            repository.search(query).first().toToolResult { notes ->
                if (notes.isEmpty()) {
                    ToolResult.Success("Keine Notiz gefunden für „$query“.", mapOf("count" to "0"))
                } else {
                    ToolResult.Success(
                        listText("${notes.size} Treffer für „$query“:", notes),
                        mapOf("count" to notes.size.toString())
                    )
                }
            }
        }

        "create" -> {
            val title = call.params["title"].orEmpty()
            val content = call.params["content"].orEmpty()
            repository.createNote(title, content).toToolResult { noteId ->
                ToolResult.Success("Notiz „$title“ gespeichert.", mapOf("id" to noteId.toString()))
            }
        }

        else -> ToolResult.Failure(FailureKind.UNAVAILABLE, "Unbekannte Notizen-Aktion: ${call.action}")
    }

    private fun listText(header: String, notes: List<NoteEntity>): String {
        val shown = notes.take(MAX_LISTED)
        val lines = shown.joinToString("\n") { "• " + it.title.ifBlank { "Ohne Titel" } }
        val more = if (notes.size > shown.size) "\n… und ${notes.size - shown.size} weitere" else ""
        return "$header\n$lines$more"
    }

    private companion object {
        const val MAX_LISTED = 10
    }
}
