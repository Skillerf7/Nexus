package com.nexus.intelligence.gmail
import com.nexus.core.result.NexusResult

data class GmailMessageMeta(val id: String, val threadId: String, val from: String, val subject: String, val snippet: String, val internalDate: Long, val labelIds: List<String> = emptyList())
data class GmailDraftRequest(val to: String, val subject: String, val body: String)

interface GmailAuthStore {
    suspend fun loadAccessToken(): String?
    suspend fun loadRefreshToken(): String?
    suspend fun saveTokens(access: String, refresh: String?, expiresAtEpochMs: Long)
    suspend fun clear()
}

interface GmailClient {
    suspend fun isAuthenticated(): Boolean
    suspend fun listInbox(max: Int = 20): NexusResult<List<GmailMessageMeta>>
    suspend fun createDraft(request: GmailDraftRequest): NexusResult<String>
    suspend fun sendDraft(draftId: String): NexusResult<Unit>
}

class UnavailableGmailClient : GmailClient {
    override suspend fun isAuthenticated() = false
    override suspend fun listInbox(max: Int) = NexusResult.error("Gmail nicht angebunden. OAuth-Client konfigurieren (docs/GMAIL_OAUTH.md).")
    override suspend fun createDraft(request: GmailDraftRequest) = NexusResult.error("Gmail nicht angebunden.")
    override suspend fun sendDraft(draftId: String) = NexusResult.error("Gmail nicht angebunden.")
}

class InMemoryGmailAuthStore : GmailAuthStore {
    private var access: String? = null; private var refresh: String? = null; private var exp = 0L
    override suspend fun loadAccessToken() = access?.takeIf { System.currentTimeMillis() < exp }
    override suspend fun loadRefreshToken() = refresh
    override suspend fun saveTokens(access: String, refresh: String?, expiresAtEpochMs: Long) { this.access = access; this.refresh = refresh; this.exp = expiresAtEpochMs }
    override suspend fun clear() { access = null; refresh = null; exp = 0 }
}

enum class MailImportance(val label: String) {
    CRITICAL("KRITISCH"), IMPORTANT("WICHTIG"), NORMAL("NORMAL"), LOW("UNWICHTIG"), SPAM("SPAMVERDACHT");
    companion object {
        fun assess(from: String, subject: String, snippet: String): MailImportance {
            val blob = "$from $subject $snippet".lowercase()
            if (listOf("gewonnen", "lottery", "viagra").any { it in blob }) return SPAM
            if (listOf("sofort", "urgent", "asap", "kündigung", "mahnung").any { it in blob }) return CRITICAL
            if (listOf("termin", "rechnung", "zahlung", "vertrag", "wichtig").any { it in blob }) return IMPORTANT
            if (subject.isBlank() && snippet.length < 20) return LOW
            return NORMAL
        }
    }
}
