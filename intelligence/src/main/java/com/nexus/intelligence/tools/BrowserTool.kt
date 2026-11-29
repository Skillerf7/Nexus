package com.nexus.intelligence.tools

import com.nexus.browser.BrowserOpener
import com.nexus.browser.ResearchController
import com.nexus.core.result.NexusResult
import com.nexus.intelligence.agent.ActionRisk
import com.nexus.intelligence.agent.FailureKind
import com.nexus.intelligence.agent.ParamSpec
import com.nexus.intelligence.agent.Tool
import com.nexus.intelligence.agent.ToolActionSpec
import com.nexus.intelligence.agent.ToolCall
import com.nexus.intelligence.agent.ToolResult
import com.nexus.localai.LocalAiEngine

/** Sichtbare Browser-Bedienung (Brave). Fehlt Brave oder die Bedienungshilfe, wird das ehrlich gemeldet. */
class BrowserTool(
    private val opener: BrowserOpener,
    private val research: ResearchController,
    private val localAi: LocalAiEngine
) : Tool {

    override val id = "browser"
    override val displayName = "Browser (Brave)"

    override val actions = listOf(
        ToolActionSpec(
            "open", "Brave öffnen", params = listOf(ParamSpec("url", "Webadresse (https://…)", required = false)),
            risk = ActionRisk.WRITE, examples = listOf("Öffne Brave")
        ),
        ToolActionSpec(
            "open_search", "Eine Suche sichtbar in Brave öffnen (ohne Seiten zu lesen)",
            params = listOf(ParamSpec("query", "Suchbegriff", question = "Wonach soll ich suchen?")),
            risk = ActionRisk.WRITE
        ),
        ToolActionSpec(
            "research", "Im Internet recherchieren: Brave sichtbar bedienen, Quellen lesen, zusammenfassen",
            params = listOf(ParamSpec("query", "Suchbegriff", question = "Wonach soll ich recherchieren?")),
            risk = ActionRisk.WRITE, examples = listOf("Suche im Internet nach lokalen KI-Modellen"),
            timeoutMs = 180_000L
        )
    )

    override suspend fun execute(call: ToolCall): ToolResult = when (call.action) {
        "open" -> open(call.params["url"]?.takeIf { it.isNotBlank() } ?: "https://search.brave.com", "Brave geöffnet.")
        "open_search" -> {
            val q = call.params["query"].orEmpty()
            open(opener.searchUrl(q), "Die Suche nach „$q“ ist in Brave geöffnet. (Gelesen habe ich die Ergebnisse nicht.)")
        }
        "research" -> research(call.params["query"].orEmpty())
        else -> ToolResult.Failure(FailureKind.UNAVAILABLE, "Unbekannte Browser-Aktion: ${call.action}")
    }

    private fun open(url: String, ok: String): ToolResult = when (val r = opener.open(url)) {
        is NexusResult.Success -> ToolResult.Success(ok)
        is NexusResult.Error -> ToolResult.Failure(
            if (r.code == "BRAVE_MISSING") FailureKind.UNAVAILABLE else FailureKind.EXECUTION_ERROR, r.message, r.cause
        )
        NexusResult.Loading -> ToolResult.Failure(FailureKind.EXECUTION_ERROR, "Öffnen nicht abgeschlossen.")
    }

    private suspend fun research(query: String): ToolResult =
        when (val r = research.research(query, maxSources = 2, summarizer = ::summarizeLocally)) {
            is NexusResult.Success -> {
                val o = r.data
                val sources = o.sources.joinToString("\n") { "• ${it.title}\n  ${it.url ?: "URL nicht lesbar"}" }
                ToolResult.Success(
                    "Recherche zu „$query“:\n${o.summary}\n\nQuellen (gespeichert):\n$sources",
                    mapOf("session" to o.sessionId.toString(), "sources" to o.sources.size.toString(), "local_ai" to o.usedLocalAi.toString())
                )
            }
            is NexusResult.Error -> ToolResult.Failure(
                when (r.code) {
                    "BRAVE_MISSING" -> FailureKind.UNAVAILABLE
                    "ACCESSIBILITY_OFF" -> FailureKind.PERMISSION_MISSING
                    else -> FailureKind.EXECUTION_ERROR
                },
                r.message, r.cause, permission = if (r.code == "ACCESSIBILITY_OFF") "Bedienungshilfe" else null
            )
            NexusResult.Loading -> ToolResult.Failure(FailureKind.EXECUTION_ERROR, "Recherche nicht abgeschlossen.")
        }

    /** Nutzt die lokale KI nur, wenn ein Modell wirklich bereit ist; sonst null (extraktive Zusammenfassung). */
    private suspend fun summarizeLocally(prompt: String): String? {
        if (localAi.status() !is LocalAiEngine.EngineStatus.Ready) return null
        val out = StringBuilder()
        var failed = false
        localAi.generate(LocalAiEngine.GenerationRequest(prompt, maxTokens = 400)).collect { chunk ->
            when (chunk) {
                is NexusResult.Success -> out.append(chunk.data.text)
                is NexusResult.Error -> failed = true
                NexusResult.Loading -> Unit
            }
        }
        return if (failed || out.isBlank()) null else out.toString().trim()
    }
}
