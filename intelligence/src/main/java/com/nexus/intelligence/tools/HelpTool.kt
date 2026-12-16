package com.nexus.intelligence.tools

import com.nexus.intelligence.agent.FailureKind
import com.nexus.intelligence.agent.Tool
import com.nexus.intelligence.agent.ToolActionSpec
import com.nexus.intelligence.agent.ToolCall
import com.nexus.intelligence.agent.ToolRegistry
import com.nexus.intelligence.agent.ToolResult

/** Listet die tatsächlich registrierten Tools und Aktionen auf – die Hilfe kann nie veraltet sein. */
class HelpTool(private val registry: ToolRegistry) : Tool {

    override val id = "agent"
    override val displayName = "Hilfe"

    override val actions = listOf(
        ToolActionSpec("help", "Zeigt, was der Assistant kann", examples = listOf("Hilfe"))
    )

    override suspend fun execute(call: ToolCall): ToolResult {
        if (call.action != "help") {
            return ToolResult.Failure(FailureKind.UNAVAILABLE, "Unbekannte Hilfe-Aktion: ${call.action}")
        }
        val sections = registry.all().filter { it.id != id }.map { tool ->
            val lines = tool.actions.joinToString("\n") { action ->
                val example = action.examples.firstOrNull()?.let { " – z. B. „$it“" } ?: ""
                "  • ${action.description}$example"
            }
            "${tool.displayName}:\n$lines"
        }
        val text = "Das kann ich gerade:\n\n" + sections.joinToString("\n\n") +
            "\n\nNoch nicht verfügbar: Wetter, Internetrecherche, Kleidungsempfehlung."
        return ToolResult.Success(text)
    }
}
