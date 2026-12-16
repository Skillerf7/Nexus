package com.nexus.intelligence

import com.nexus.core.result.NexusResult

/**
 * Legacy-Regel-Engine (Komplettsatz-Regex).
 *
 * Wird vom Assistant nicht mehr benutzt: Der Agent Core (package `agent`) hat sie mit
 * Intent Recognition, Planner und Tools abgelöst. Die Klasse bleibt bestehen, damit nichts
 * entfernt wird; der Teilstring-Fehltreffer ("Programm" -> RAM) ist hier behoben.
 */
class RuleEngine {

    data class RuleMatch(
        val intent: String,
        val confidence: Float,
        val params: Map<String, String> = emptyMap()
    )

    /**
     * Versucht, die Eingabe einer bekannten Regel zuzuordnen.
     * Gibt null zurück, wenn keine Regel greift → dann KI-Router entscheidet weiter.
     */
    fun match(input: String): RuleMatch? {
        val normalized = input.trim().lowercase()

        return when {
            // Arbeitsspeicher zuerst und nur als ganzes Wort ("Programm" enthält "ram" nur als Teilstring)
            normalized.matches(Regex(".*\\b(ram|arbeitsspeicher)\\b.*")) ->
                RuleMatch("device.memory", 0.9f)

            normalized.matches(Regex(".*\\b(speicher|storage|platz)\\b.*frei.*")) ||
            normalized.matches(Regex("wie viel speicher.*")) ->
                RuleMatch("device.storage", 0.95f)

            normalized.matches(Regex(".*(akku|batterie).*stand.*")) ||
            normalized.matches(Regex("wie voll ist der akku.*")) ->
                RuleMatch("device.battery", 0.95f)

            normalized.matches(Regex("zeig(e)? mir meine projekte.*")) ||
            normalized.matches(Regex("meine projekte")) ->
                RuleMatch("projects.list", 0.9f)

            normalized.matches(Regex("zeig(e)? mir meine notizen.*")) ||
            normalized.matches(Regex("meine notizen")) ->
                RuleMatch("knowledge.notes", 0.9f)

            normalized.matches(Regex("neue notiz.*")) ||
            normalized.matches(Regex("notiz erstellen.*")) ->
                RuleMatch("knowledge.create_note", 0.85f)

            else -> null
        }
    }

    /**
     * Führt eine erkannte Regel aus (hier nur als Platzhalter – echte Ausführung
     * erfolgt über die jeweiligen Module).
     */
    suspend fun execute(match: RuleMatch): NexusResult<String> {
        return when (match.intent) {
            "device.storage" -> NexusResult.success("STORAGE_QUERY")
            "device.battery" -> NexusResult.success("BATTERY_QUERY")
            "device.memory" -> NexusResult.success("MEMORY_QUERY")
            "projects.list" -> NexusResult.success("PROJECTS_LIST")
            "knowledge.notes" -> NexusResult.success("NOTES_LIST")
            "knowledge.create_note" -> NexusResult.success("CREATE_NOTE")
            else -> NexusResult.error("Unbekannte Regel: ${match.intent}")
        }
    }
}
