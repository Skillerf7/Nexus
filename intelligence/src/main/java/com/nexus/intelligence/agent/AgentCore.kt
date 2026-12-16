package com.nexus.intelligence.agent

import com.nexus.core.logging.NexusLogger
import com.nexus.localai.LocalAiEngine
import kotlinx.coroutines.CancellationException

/**
 * Zentrale Agentensteuerung – unabhängig von jeder Oberfläche.
 *
 * Ablauf einer Eingabe:
 *   Memory (Kontext) -> IntentRecognizer -> Planner -> PlanValidator -> ExecutionEngine (-> ToolRouter -> Tools)
 *   -> ResponseComposer -> Memory
 *
 * Jede Komponente ist über eine Schnittstelle austauschbar. Eine spätere LLM-Anbindung ersetzt
 * oder ergänzt [IntentRecognizer] bzw. [Planner] (siehe CompositeIntentRecognizer / CompositePlanner),
 * der Rest bleibt unverändert, weil jeder Plan unabhängig von seiner Herkunft validiert wird.
 */
class AgentCore(
    private val recognizer: IntentRecognizer,
    private val planner: Planner,
    private val engine: ExecutionEngine,
    private val registry: ToolRegistry,
    private val memory: AgentMemory,
    private val localAi: LocalAiEngine? = null,
    /** Erzeugt pro Auftrag einen frischen Protokoll-Listener (z. B. Room). */
    private val recorderFactory: (() -> ExecutionListener)? = null,
    private val clock: () -> Long = { System.currentTimeMillis() }
) {

    /** Bisheriger Gesprächsverlauf (für die Anzeige beim Öffnen des Assistants). */
    suspend fun history(): List<ConversationTurn> = memory.context().recentTurns

    suspend fun handle(
        userInput: String,
        listener: ExecutionListener? = null,
        confirmation: ConfirmationHandler? = null
    ): AgentResponse {
        val input = userInput.trim()
        if (input.isEmpty()) {
            return AgentResponse("Schreib mir bitte, was ich tun soll.", AgentResponse.Kind.NOT_UNDERSTOOD)
        }

        val context = memory.context()
        memory.recordTurn(ConversationTurn(TurnRole.USER, input, clock()))
        val response = process(input, context, listener, confirmation)
        memory.recordTurn(ConversationTurn(TurnRole.ASSISTANT, response.text, clock()))
        return response
    }

    /**
     * Führt eine einzelne, von der Oberfläche ausgelöste Tool-Aktion aus (z. B. Foto-Analyse nach dem Anhängen).
     * Auch hier läuft alles über Validator, ExecutionEngine und ToolRouter, wird protokolliert und im Verlauf vermerkt.
     */
    suspend fun runTool(
        userText: String,
        call: ToolCall,
        description: String,
        listener: ExecutionListener? = null,
        confirmation: ConfirmationHandler? = null
    ): AgentResponse {
        memory.recordTurn(ConversationTurn(TurnRole.USER, userText, clock()))
        val plan = Plan(
            goal = description,
            steps = listOf(PlanStep(id = "ui.run", description = description, call = call)),
            request = userText
        )
        val response = executePlan(PlanningResult.Planned(plan), userText, listener, confirmation)
        memory.recordTurn(ConversationTurn(TurnRole.ASSISTANT, response.text, clock()))
        return response
    }

    private suspend fun process(
        input: String,
        context: AgentContext,
        listener: ExecutionListener?,
        confirmation: ConfirmationHandler?
    ): AgentResponse {
        val pending = context.pending
        val intents: List<Intent>

        if (pending != null) {
            if (isCancelWord(input)) {
                memory.setPending(null)
                return AgentResponse("Okay, abgebrochen.", AgentResponse.Kind.CANCELLED)
            }
            val fresh = recognizer.recognize(input, context.copy(pending = null))
            memory.setPending(null)
            intents = if (fresh.isNotEmpty()) {
                fresh
            } else {
                val answer = input.trim().trimEnd('.', '!', '?', ',')
                pending.intents.mapIndexed { index, intent ->
                    if (index == pending.intentIndex) {
                        intent.copy(params = intent.params + (pending.missingParam to answer))
                    } else {
                        intent
                    }
                }
            }
        } else {
            intents = recognizer.recognize(input, context)
        }

        if (intents.isEmpty()) return notUnderstood(input, context)

        val planning = try {
            planner.plan(intents, context)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            NexusLogger.e(e, "Planner-Fehler")
            return AgentResponse("Beim Planen ist ein Fehler aufgetreten: ${e.message}", AgentResponse.Kind.ERROR)
        }

        return when (planning) {
            is PlanningResult.Unsupported ->
                AgentResponse(planning.reason, AgentResponse.Kind.UNSUPPORTED)

            is PlanningResult.NeedsInput -> {
                memory.setPending(
                    PendingInput(planning.intents, planning.intentIndex, planning.missingParam, planning.question)
                )
                AgentResponse(planning.question, AgentResponse.Kind.NEEDS_INPUT)
            }

            is PlanningResult.Planned -> executePlan(planning, input, listener, confirmation)
        }
    }

    private suspend fun executePlan(
        planning: PlanningResult.Planned,
        input: String,
        listener: ExecutionListener?,
        confirmation: ConfirmationHandler?
    ): AgentResponse {
        val plan = planning.plan.copy(request = input)

        val errors = PlanValidator.validate(plan, registry)
        if (errors.isNotEmpty()) {
            NexusLogger.e("Ungültiger Plan (${plan.origin}): ${errors.joinToString("; ")}")
            return AgentResponse(
                "Ich konnte daraus keinen gültigen Plan erstellen: ${errors.first()}",
                AgentResponse.Kind.ERROR
            )
        }

        val listeners = listOfNotNull(recorderFactory?.invoke(), listener)
        val combined: ExecutionListener? = when (listeners.size) {
            0 -> null
            1 -> listeners[0]
            else -> CompositeExecutionListener(listeners)
        }

        val report = engine.execute(plan, combined, confirmation)
        return AgentResponse(
            text = ResponseComposer.compose(report, planning.warnings),
            kind = AgentResponse.Kind.ANSWER,
            report = report
        )
    }

    /**
     * Keine Regel und kein Intent passt. Ist ein lokales Modell wirklich bereit, antwortet es – klar als Modellantwort
     * gekennzeichnet (kann falsch sein, hat keinen Internetzugriff). Sonst die ehrliche „nicht verstanden“-Antwort.
     */
    private suspend fun notUnderstood(input: String, context: AgentContext): AgentResponse {
        val ready = try { localAi?.status() as? LocalAiEngine.EngineStatus.Ready } catch (e: CancellationException) { throw e } catch (e: Exception) { null }
        if (localAi != null && ready != null) {
            // Verlauf nur aus früheren Modell-Dialogen: Regelantworten („nicht verstanden“, Toolausgaben) würden ein kleines
            // Modell dazu bringen, genau diese Sätze nachzusprechen.
            val turns = context.recentTurns
            val lines = ArrayList<String>()
            var i = 0
            while (i < turns.size - 1) {
                val u = turns[i]
                val a = turns[i + 1]
                if (u.role == TurnRole.USER && a.role == TurnRole.ASSISTANT && a.text.startsWith(MODEL_LABEL)) {
                    lines.add("Nutzer: " + u.text.take(300))
                    lines.add("NEXUS: " + a.text.substringAfter("):\n\n", a.text).take(300))
                    i += 2
                } else {
                    i++
                }
            }
            val history = lines.takeLast(6).joinToString("\n")
            val prompt = (if (history.isNotBlank()) "Bisheriges Gespräch:\n$history\n\n" else "") + "Nutzer: $input\nNEXUS:"
            val answer = LocalModelText.collect(
                localAi,
                LocalAiEngine.GenerationRequest(
                    prompt, maxTokens = 300, temperature = 0.4f, system = MODEL_SYSTEM_PROMPT,
                    stopSequences = listOf("\nNutzer:", "\nNEXUS:")
                ),
                timeoutMs = 120_000
            )?.trim()?.removePrefix("NEXUS:")?.trim()
            if (!answer.isNullOrBlank()) {
                return AgentResponse(
                    "$MODEL_LABEL „${ready.model.name}“ (kann Fehler enthalten, kein Internetzugriff):\n\n$answer",
                    AgentResponse.Kind.ANSWER
                )
            }
        }
        return notUnderstoodPlain()
    }

    private suspend fun notUnderstoodPlain(): AgentResponse {
        val aiLine = try {
            when (val status = localAi?.status()) {
                null -> ""
                is LocalAiEngine.EngineStatus.NoBackend -> "Die lokale KI ist noch nicht verfügbar: ${status.reason}."
                LocalAiEngine.EngineStatus.NoModelLoaded -> "Es ist kein lokales KI-Modell geladen."
                is LocalAiEngine.EngineStatus.Ready ->
                    "Ein lokales Modell ist geladen, hat aber keine brauchbare Antwort geliefert."
                is LocalAiEngine.EngineStatus.Failed -> "Die lokale KI meldet einen Fehler: ${status.reason}."
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            ""
        }
        val text = "Das habe ich nicht verstanden. Schreib „Hilfe“, dann zeige ich dir, was ich kann." +
            if (aiLine.isNotEmpty()) "\n\n$aiLine" else ""
        return AgentResponse(text, AgentResponse.Kind.NOT_UNDERSTOOD)
    }

    private fun isCancelWord(input: String): Boolean {
        val normalized = input.trim().lowercase().trimEnd('.', '!', '?')
        return normalized in CANCEL_WORDS
    }

    private companion object {
        const val MODEL_LABEL = "Antwort des lokalen Modells"
        const val MODEL_SYSTEM_PROMPT =
            "Du bist NEXUS, ein lokaler Assistent auf dem Smartphone. Antworte knapp und auf Deutsch. " +
                "Du hast hier keinen Zugriff auf das Internet oder auf Gerätedaten. Wenn du etwas nicht sicher weißt, sag das offen."
        val CANCEL_WORDS = setOf("abbrechen", "abbruch", "stopp", "stop", "vergiss es", "lass es", "egal", "nein")
    }
}
