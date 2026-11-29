package com.nexus.intelligence.agent

enum class PlanOrigin { RULES, LLM }

/**
 * Ein Schritt eines Plans.
 * @param dependsOn Ids früherer Schritte; schlägt einer davon fehl, wird dieser Schritt übersprungen.
 */
data class PlanStep(
    val id: String,
    val description: String,
    val call: ToolCall,
    val dependsOn: List<String> = emptyList()
)

data class Plan(
    val goal: String,
    val steps: List<PlanStep>,
    val origin: PlanOrigin = PlanOrigin.RULES,
    /** Ursprüngliche Benutzereingabe (für das Protokoll). */
    val request: String = ""
)

sealed interface PlanningResult {
    /** [warnings]: Teile der Eingabe, die nicht geplant werden konnten (z. B. nicht verfügbare Funktionen). */
    data class Planned(val plan: Plan, val warnings: List<String> = emptyList()) : PlanningResult

    /** Ein Pflichtparameter fehlt; [question] wird dem Benutzer gestellt. */
    data class NeedsInput(
        val intents: List<Intent>,
        val intentIndex: Int,
        val missingParam: String,
        val question: String
    ) : PlanningResult

    data class Unsupported(val reason: String) : PlanningResult
}

/**
 * Austauschbarer Planner. [RuleBasedPlanner] arbeitet ohne KI. Ein LLM-gestützter Planner
 * implementiert dieselbe Schnittstelle und liefert denselben [Plan]-Typ; der Agent Core prüft
 * jeden Plan unabhängig von seiner Herkunft mit [PlanValidator], bevor er ausgeführt wird.
 */
interface Planner {
    suspend fun plan(intents: List<Intent>, context: AgentContext): PlanningResult
}

/** Probiert die Planner der Reihe nach; "Unsupported" gibt den Weg zum nächsten Planner frei. */
class CompositePlanner(private val planners: List<Planner>) : Planner {
    override suspend fun plan(intents: List<Intent>, context: AgentContext): PlanningResult {
        var last: PlanningResult = PlanningResult.Unsupported("Kein Planner verfügbar.")
        for (planner in planners) {
            val result = planner.plan(intents, context)
            if (result !is PlanningResult.Unsupported) return result
            last = result
        }
        return last
    }
}

/** Prüft jeden Plan (egal von welchem Planner) gegen die registrierten Tools. */
object PlanValidator {

    /** Leere Liste = Plan ist ausführbar. */
    fun validate(plan: Plan, registry: ToolRegistry): List<String> {
        val errors = ArrayList<String>()
        if (plan.steps.isEmpty()) errors.add("Der Plan enthält keine Schritte.")

        val seen = HashSet<String>()
        for (step in plan.steps) {
            if (step.id.isBlank()) errors.add("Ein Schritt hat keine Id.")
            if (!seen.add(step.id)) errors.add("Doppelte Schritt-Id: ${step.id}")
        }

        val earlier = HashSet<String>()
        for (step in plan.steps) {
            for (dep in step.dependsOn) {
                if (dep !in earlier) {
                    errors.add("Schritt ${step.id} hängt von „$dep“ ab, das nicht davor liegt.")
                }
            }
            for (ref in StepReferences.referencedStepIds(step.call)) {
                if (ref !in earlier) errors.add("Schritt ${step.id} verweist auf „$ref“, das nicht davor liegt.")
                if (ref !in step.dependsOn) errors.add("Schritt ${step.id} verweist auf „$ref“, ohne davon abhängig zu sein.")
            }
            val tool = registry.find(step.call.tool)
            if (tool == null) {
                errors.add("Schritt ${step.id}: Tool „${step.call.tool}“ ist nicht registriert.")
            } else {
                val spec = tool.actions.firstOrNull { it.name == step.call.action }
                if (spec == null) {
                    errors.add("Schritt ${step.id}: Aktion „${step.call.action}“ existiert nicht.")
                } else {
                    val declared = spec.params.map { it.name }.toSet()
                    step.call.params.keys.filter { it !in declared }.forEach {
                        errors.add("Schritt ${step.id}: unbekannter Parameter „$it“.")
                    }
                    spec.params.filter { it.required && step.call.params[it.name].isNullOrBlank() }.forEach {
                        errors.add("Schritt ${step.id}: Pflichtparameter „${it.name}“ fehlt.")
                    }
                }
            }
            earlier.add(step.id)
        }
        return errors
    }
}
