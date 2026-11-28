package com.nexus.intelligence.agent

/**
 * Gemeinsame Datentypen des Agent Core.
 *
 * Der Agent Core kennt keine UI und kein Android-Framework. Alle Komponenten
 * (Intent Recognition, Planner, Memory, Tool Router, Execution Engine) sprechen
 * ausschließlich über die Typen in dieser Datei und in Tool.kt miteinander.
 */

/** Woher eine Absicht oder ein Plan stammt. Später kommt LLM dazu, ohne dass sich Typen ändern. */
enum class IntentSource { RULES, LLM }

/**
 * Erkannte Absicht des Benutzers.
 * @param name stabiler technischer Name, z. B. "device.battery" oder "notes.create"
 * @param params aus der Eingabe extrahierte Parameter (nur deklarierte Namen)
 */
data class Intent(
    val name: String,
    val params: Map<String, String> = emptyMap(),
    val confidence: Float = 1f,
    val source: IntentSource = IntentSource.RULES
)

enum class TurnRole { USER, ASSISTANT }

data class ConversationTurn(
    val role: TurnRole,
    val text: String,
    val timestamp: Long
)

/**
 * Rückfrage des Agenten, auf die die nächste Benutzereingabe antwortet.
 * @param intents alle Absichten der ursprünglichen Eingabe
 * @param intentIndex Index der Absicht, der ein Parameter fehlt
 */
data class PendingInput(
    val intents: List<Intent>,
    val intentIndex: Int,
    val missingParam: String,
    val question: String
)

/** Kontext, den Recognizer und Planner bekommen. Liefert [AgentMemory]. */
data class AgentContext(
    val recentTurns: List<ConversationTurn> = emptyList(),
    val pending: PendingInput? = null
)

/** Antwort des Agent Core an die Oberfläche. */
data class AgentResponse(
    val text: String,
    val kind: Kind,
    val report: ExecutionReport? = null
) {
    enum class Kind {
        /** Plan wurde ausgeführt (auch bei teilweisen Fehlern, siehe [report]). */
        ANSWER,
        /** Dem Agenten fehlt ein Parameter; die Antwort ist eine Rückfrage. */
        NEEDS_INPUT,
        /** Eingabe wurde nicht verstanden. */
        NOT_UNDERSTOOD,
        /** Absicht erkannt, Funktion aber (noch) nicht verfügbar. */
        UNSUPPORTED,
        /** Plan war ungültig oder ein interner Fehler trat auf. */
        ERROR,
        /** Rückfrage wurde vom Benutzer abgebrochen. */
        CANCELLED
    }
}
