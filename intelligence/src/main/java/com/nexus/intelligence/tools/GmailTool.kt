package com.nexus.intelligence.tools
import com.nexus.core.result.NexusResult
import com.nexus.intelligence.agent.*
import com.nexus.intelligence.gmail.*

class GmailTool(private val client: GmailClient) : Tool {
    override val id = "gmail"
    override val displayName = "Gmail"
    override val actions = listOf(
        ToolActionSpec("status","Status", emptyList(), ActionRisk.READ),
        ToolActionSpec("inbox","Inbox", listOf(ParamSpec("max","Anzahl",false)), ActionRisk.READ),
        ToolActionSpec("draft","Entwurf", listOf(ParamSpec("to","An",true), ParamSpec("subject","Betreff",true), ParamSpec("body","Text",true)), ActionRisk.WRITE),
        ToolActionSpec("send_draft","Senden", listOf(ParamSpec("draftId","ID",true)), ActionRisk.EXTERNAL_SEND)
    )
    override suspend fun execute(call: ToolCall): ToolResult = when (call.action) {
        "status" -> ToolResult.Success(if (client.isAuthenticated()) "Gmail OAuth aktiv." else "Gmail nicht angebunden (docs/GMAIL_OAUTH.md).")
        "inbox" -> when (val r = client.listInbox(call.params["max"]?.toIntOrNull()?.coerceIn(1, 50) ?: 15)) {
            is NexusResult.Success -> if (r.data.isEmpty()) ToolResult.Success("Inbox leer.") else ToolResult.Success(r.data.joinToString("\n") { m ->
                "• [${MailImportance.assess(m.from, m.subject, m.snippet).label}] ${m.from} – ${m.subject}"
            })
            is NexusResult.Error -> ToolResult.Failure(FailureKind.UNAVAILABLE, r.message)
            else -> ToolResult.Failure(FailureKind.EXECUTION_ERROR, "Gmail nicht bereit.")
        }
        "draft" -> {
            val to = call.params["to"].orEmpty(); val subject = call.params["subject"].orEmpty(); val body = call.params["body"].orEmpty()
            if (to.isBlank() || subject.isBlank() || body.isBlank()) ToolResult.Failure(FailureKind.INVALID_PARAMS, "Pflichtfelder fehlen")
            else when (val r = client.createDraft(GmailDraftRequest(to, subject, body))) {
                is NexusResult.Success -> ToolResult.Success("Entwurf ${r.data}", mapOf("draftId" to r.data))
                is NexusResult.Error -> ToolResult.Failure(FailureKind.UNAVAILABLE, r.message)
                else -> ToolResult.Failure(FailureKind.EXECUTION_ERROR, "Fehler")
            }
        }
        "send_draft" -> {
            val id = call.params["draftId"].orEmpty()
            if (id.isBlank()) ToolResult.Failure(FailureKind.INVALID_PARAMS, "draftId fehlt")
            else when (val r = client.sendDraft(id)) {
                is NexusResult.Success -> ToolResult.Success("Gesendet: $id")
                is NexusResult.Error -> ToolResult.Failure(FailureKind.UNAVAILABLE, r.message)
                else -> ToolResult.Failure(FailureKind.EXECUTION_ERROR, "Fehler")
            }
        }
        else -> ToolResult.Failure(FailureKind.UNAVAILABLE, "Unbekannt")
    }
}
