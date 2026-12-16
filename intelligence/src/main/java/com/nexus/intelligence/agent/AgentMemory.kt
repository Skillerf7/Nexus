package com.nexus.intelligence.agent

import com.nexus.core.logging.NexusLogger
import com.nexus.database.dao.ConversationDao
import com.nexus.database.entity.ConversationEntity
import com.nexus.database.entity.MessageEntity
import kotlinx.coroutines.flow.first

/**
 * Gedächtnis des Agenten (getrennt von Recognizer, Planner und Engine).
 * Hält den Gesprächsverlauf und eine eventuell offene Rückfrage.
 */
interface AgentMemory {
    suspend fun context(): AgentContext
    suspend fun recordTurn(turn: ConversationTurn)
    suspend fun setPending(pending: PendingInput?)
}

/** Reines Kurzzeitgedächtnis im Arbeitsspeicher (wird auch in den Tests benutzt). */
class InMemoryAgentMemory(private val maxTurns: Int = 20) : AgentMemory {

    private val turns = ArrayList<ConversationTurn>()
    private var pending: PendingInput? = null

    override suspend fun context(): AgentContext = AgentContext(turns.toList(), pending)

    override suspend fun recordTurn(turn: ConversationTurn) {
        turns.add(turn)
        while (turns.size > maxTurns) turns.removeAt(0)
    }

    override suspend fun setPending(pending: PendingInput?) {
        this.pending = pending
    }
}

/**
 * Kurzzeitgedächtnis mit Speicherung des Gesprächs in der vorhandenen Room-Tabelle
 * (ConversationEntity / MessageEntity). Datenbankfehler werden geloggt und stören den Agenten nicht.
 * Offene Rückfragen werden bewusst nicht gespeichert.
 */
class PersistentAgentMemory(
    private val dao: ConversationDao,
    private val maxTurns: Int = 20,
    private val clock: () -> Long = { System.currentTimeMillis() }
) : AgentMemory {

    private val delegate = InMemoryAgentMemory(maxTurns)
    private var conversationId: Long? = null
    private var loaded = false

    override suspend fun context(): AgentContext {
        ensureLoaded()
        return delegate.context()
    }

    override suspend fun recordTurn(turn: ConversationTurn) {
        ensureLoaded()
        delegate.recordTurn(turn)
        try {
            val id = conversationId ?: createConversation()
            dao.insertMessage(
                MessageEntity(
                    conversationId = id,
                    role = if (turn.role == TurnRole.USER) ROLE_USER else ROLE_ASSISTANT,
                    content = turn.text,
                    timestamp = turn.timestamp
                )
            )
        } catch (e: Exception) {
            NexusLogger.w("Gespräch konnte nicht gespeichert werden: ${e.message}")
        }
    }

    override suspend fun setPending(pending: PendingInput?) {
        delegate.setPending(pending)
    }

    private suspend fun ensureLoaded() {
        if (loaded) return
        loaded = true
        try {
            val existing = dao.getActiveConversations().first().firstOrNull() ?: return
            conversationId = existing.id
            dao.getMessages(existing.id).first().takeLast(maxTurns).forEach { message ->
                val role = if (message.role == ROLE_USER) TurnRole.USER else TurnRole.ASSISTANT
                delegate.recordTurn(ConversationTurn(role, message.content, message.timestamp))
            }
        } catch (e: Exception) {
            NexusLogger.w("Gespräch konnte nicht geladen werden: ${e.message}")
        }
    }

    private suspend fun createConversation(): Long {
        val now = clock()
        val id = dao.insertConversation(
            ConversationEntity(title = "Assistant", createdAt = now, updatedAt = now)
        )
        conversationId = id
        return id
    }

    private companion object {
        const val ROLE_USER = "user"
        const val ROLE_ASSISTANT = "assistant"
    }
}
