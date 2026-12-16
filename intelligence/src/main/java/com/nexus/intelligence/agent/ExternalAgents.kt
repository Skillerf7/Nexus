package com.nexus.intelligence.agent

import com.nexus.core.result.NexusResult

/**
 * Vorbereitete, OPTIONALE Schnittstelle für externe KI-Spezialisten (Entwicklung, Alternativen, Recherche, Prüfung).
 * Aktuell ist KEIN Anbieter eingebaut. NEXUS bleibt Koordinator und funktioniert vollständig ohne diese Schicht.
 *
 * Regeln, die [ExternalAgentRegistry] erzwingt:
 *  - jeder Agent ist standardmäßig deaktiviert und muss vom Benutzer einzeln aktiviert werden,
 *  - jede Anfrage braucht die ausdrückliche Freigabe der Kosten,
 *  - private Inhalte (Gespräche, Fotos) werden nur mit zusätzlicher ausdrücklicher Freigabe weitergegeben,
 *  - Zugangsdaten gehören in einen verschlüsselten Speicher, nie in den Quellcode (hier nicht enthalten).
 */
enum class ExternalAgentRole { SOFTWARE_DEVELOPMENT, ALTERNATIVE_SOLUTION, RESEARCH, INDEPENDENT_REVIEW }

data class ExternalAgentInfo(
    val id: String,
    val name: String,
    val role: ExternalAgentRole,
    /** Kosten und mögliche Gebühren, verständlich beschrieben – wird vor der Aktivierung angezeigt. */
    val costNote: String
)

data class ExternalAgentRequest(
    val prompt: String,
    val costApproved: Boolean = false,
    val privateContentApproved: Boolean = false,
    val containsPrivateContent: Boolean = false
)

interface ExternalAgent {
    val info: ExternalAgentInfo
    suspend fun ask(request: ExternalAgentRequest): NexusResult<String>
}

/** Speichert, welche externen Agenten der Benutzer aktiviert hat. Standard: keiner. */
fun interface ExternalAgentSettings {
    fun isEnabled(agentId: String): Boolean
}

object AllExternalAgentsDisabled : ExternalAgentSettings {
    override fun isEnabled(agentId: String) = false
}

class ExternalAgentRegistry(private val settings: ExternalAgentSettings = AllExternalAgentsDisabled) {
    private val agents = LinkedHashMap<String, ExternalAgent>()

    fun register(agent: ExternalAgent) {
        require(agents.putIfAbsent(agent.info.id, agent) == null) { "Externer Agent bereits registriert: ${agent.info.id}" }
    }

    fun available(): List<ExternalAgentInfo> = agents.values.map { it.info }

    fun enabled(): List<ExternalAgentInfo> = available().filter { settings.isEnabled(it.id) }

    suspend fun consult(agentId: String, request: ExternalAgentRequest): NexusResult<String> {
        val agent = agents[agentId] ?: return NexusResult.error("Der externe Agent „$agentId“ ist nicht eingerichtet.")
        if (!settings.isEnabled(agentId)) return NexusResult.error("Der externe Agent „${agent.info.name}“ ist deaktiviert.")
        if (!request.costApproved) return NexusResult.error("Für „${agent.info.name}“ fehlt die ausdrückliche Kostenfreigabe: ${agent.info.costNote}")
        if (request.containsPrivateContent && !request.privateContentApproved) {
            return NexusResult.error("Die Anfrage enthält private Inhalte; ohne ausdrückliche Freigabe sende ich sie nicht.")
        }
        return agent.ask(request)
    }
}
