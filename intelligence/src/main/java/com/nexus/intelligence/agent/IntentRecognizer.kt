package com.nexus.intelligence.agent

/**
 * Austauschbare Intent-Erkennung.
 *
 * Eine Implementierung liefert eine geordnete Liste von Absichten (mehrere bei zusammengesetzten
 * Aufträgen wie "Akku und Speicher") oder eine leere Liste, wenn nichts erkannt wurde.
 *
 * Heute: [RuleBasedIntentRecognizer]. Später kann eine LLM-basierte Implementierung
 * (Intent.source = LLM) vor oder hinter den Regeln in [CompositeIntentRecognizer] eingehängt werden,
 * ohne dass Planner, Router oder Execution Engine geändert werden müssen.
 */
interface IntentRecognizer {
    suspend fun recognize(input: String, context: AgentContext): List<Intent>
}

/** Fragt die Recognizer der Reihe nach; der erste mit nicht-leerem Ergebnis gewinnt. */
class CompositeIntentRecognizer(private val recognizers: List<IntentRecognizer>) : IntentRecognizer {
    override suspend fun recognize(input: String, context: AgentContext): List<Intent> {
        for (recognizer in recognizers) {
            val result = recognizer.recognize(input, context)
            if (result.isNotEmpty()) return result
        }
        return emptyList()
    }
}
