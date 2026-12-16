package com.nexus.intelligence.agent

import com.nexus.core.logging.NexusLogger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

enum class StepState { PENDING, RUNNING, SUCCEEDED, FAILED, SKIPPED, CANCELLED }

enum class PlanState { COMPLETED, PARTIALLY_COMPLETED, FAILED, CANCELLED }

/** Ergebnis eines Schritts: Status, Eingabe (über step.call), Ergebnis und Zeitstempel. */
data class StepOutcome(
    val step: PlanStep,
    val state: StepState,
    val result: ToolResult? = null,
    val startedAt: Long? = null,
    val finishedAt: Long? = null
)

data class ExecutionReport(
    val plan: Plan,
    val outcomes: List<StepOutcome>,
    val state: PlanState
)

/** Wird vor Aktionen mit Risiko DESTRUCTIVE gefragt. Ohne Handler werden solche Aktionen nie ausgeführt. */
fun interface ConfirmationHandler {
    suspend fun confirm(step: PlanStep, spec: ToolActionSpec): Boolean
}

/**
 * Beobachter der Ausführung (UI-Status, Datenbankprotokoll). Fehler eines Listeners
 * brechen die Ausführung nicht ab.
 */
interface ExecutionListener {
    suspend fun onPlanStarted(plan: Plan) {}
    suspend fun onStepStarted(step: PlanStep) {}
    suspend fun onStepFinished(outcome: StepOutcome) {}
    suspend fun onPlanFinished(report: ExecutionReport) {}
}

class CompositeExecutionListener(private val listeners: List<ExecutionListener>) : ExecutionListener {
    override suspend fun onPlanStarted(plan: Plan) = listeners.forEach { it.onPlanStarted(plan) }
    override suspend fun onStepStarted(step: PlanStep) = listeners.forEach { it.onStepStarted(step) }
    override suspend fun onStepFinished(outcome: StepOutcome) = listeners.forEach { it.onStepFinished(outcome) }
    override suspend fun onPlanFinished(report: ExecutionReport) = listeners.forEach { it.onPlanFinished(report) }
}

/**
 * Führt Pläne Schritt für Schritt aus. Jeder Schritt läuft über den [ToolRouter].
 *
 *  - Abhängigkeiten: Schlägt ein Schritt fehl, werden abhängige Schritte übersprungen.
 *  - Abbruch: Wird die aufrufende Coroutine abgebrochen, werden laufender und restliche Schritte
 *    als CANCELLED markiert, der Listener bekommt den Abschlussbericht, dann wird weitergeworfen.
 *  - Bestätigung: DESTRUCTIVE-Aktionen laufen nur nach ausdrücklicher Bestätigung.
 *  - Ehrlichkeit: Ein Schritt gilt nur als SUCCEEDED, wenn das Tool Success gemeldet hat.
 */
class ExecutionEngine(
    private val router: ToolRouter,
    private val clock: () -> Long = { System.currentTimeMillis() }
) {

    suspend fun execute(
        plan: Plan,
        listener: ExecutionListener? = null,
        confirmation: ConfirmationHandler? = null
    ): ExecutionReport {
        val outcomes = LinkedHashMap<String, StepOutcome>()
        plan.steps.forEach { outcomes[it.id] = StepOutcome(it, StepState.PENDING) }

        safeNotify { listener?.onPlanStarted(plan) }

        try {
            for (step in plan.steps) {
                val failedDependency = step.dependsOn.firstOrNull { outcomes[it]?.state != StepState.SUCCEEDED }
                if (failedDependency != null) {
                    val outcome = StepOutcome(
                        step = step,
                        state = StepState.SKIPPED,
                        result = ToolResult.Failure(
                            FailureKind.UNAVAILABLE,
                            "Übersprungen, weil der vorherige Schritt („$failedDependency“) nicht erfolgreich war."
                        ),
                        finishedAt = clock()
                    )
                    outcomes[step.id] = outcome
                    safeNotify { listener?.onStepFinished(outcome) }
                    continue
                }

                val startedAt = clock()
                outcomes[step.id] = StepOutcome(step, StepState.RUNNING, startedAt = startedAt)
                safeNotify { listener?.onStepStarted(step) }

                val result = runStep(step, confirmation, outcomes)
                val state = if (result is ToolResult.Success) StepState.SUCCEEDED else StepState.FAILED
                val outcome = StepOutcome(step, state, result, startedAt, clock())
                outcomes[step.id] = outcome
                NexusLogger.d("Schritt %s: %s", step.id, state.name)
                safeNotify { listener?.onStepFinished(outcome) }
            }
        } catch (e: CancellationException) {
            val cancelled = outcomes.values.map {
                if (it.state == StepState.RUNNING || it.state == StepState.PENDING) {
                    it.copy(state = StepState.CANCELLED, finishedAt = clock())
                } else {
                    it
                }
            }
            val report = ExecutionReport(plan, cancelled, PlanState.CANCELLED)
            withContext(NonCancellable) {
                safeNotify { listener?.onPlanFinished(report) }
            }
            throw e
        }

        val finalOutcomes = plan.steps.map { outcomes.getValue(it.id) }
        val report = ExecutionReport(plan, finalOutcomes, stateOf(finalOutcomes))
        safeNotify { listener?.onPlanFinished(report) }
        return report
    }

    private suspend fun runStep(
        step: PlanStep,
        confirmation: ConfirmationHandler?,
        outcomes: Map<String, StepOutcome>
    ): ToolResult {
        val resolved = when (val r = StepReferences.resolve(step.call, outcomes)) {
            is StepReferences.Resolved -> r.call
            is StepReferences.Unresolvable -> return ToolResult.Failure(FailureKind.INVALID_PARAMS, r.message)
        }
        return when (val routed = router.route(resolved)) {
            is RouteResult.Rejected -> routed.failure
            is RouteResult.Routed -> {
                if (routed.spec.risk == ActionRisk.DESTRUCTIVE || routed.spec.risk == ActionRisk.EXTERNAL_SEND) {
                    val confirmed = confirmation?.confirm(step, routed.spec) ?: false
                    if (!confirmed) {
                        return ToolResult.Failure(
                            FailureKind.CONFIRMATION_REQUIRED,
                            "„${step.description}“ wurde nicht ausgeführt: Dafür ist eine Bestätigung nötig."
                        )
                    }
                }
                val timeoutMs = routed.spec.timeoutMs
                val result = withTimeoutOrNull(timeoutMs) { router.execute(routed) }
                result ?: ToolResult.Failure(
                    FailureKind.EXECUTION_ERROR,
                    "„${step.description}“ hat nicht rechtzeitig geantwortet (Zeitlimit ${timeoutMs / 1000} s)."
                )
            }
        }
    }

    private fun stateOf(outcomes: List<StepOutcome>): PlanState {
        if (outcomes.isEmpty()) return PlanState.FAILED
        val succeeded = outcomes.count { it.state == StepState.SUCCEEDED }
        return when {
            succeeded == outcomes.size -> PlanState.COMPLETED
            succeeded == 0 -> PlanState.FAILED
            else -> PlanState.PARTIALLY_COMPLETED
        }
    }

    private suspend fun safeNotify(block: suspend () -> Unit) {
        try {
            block()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            NexusLogger.w("Execution-Listener-Fehler: ${e.message}")
        }
    }
}

/**
 * Datenfluss zwischen Plan-Schritten. Ein Parameterwert darf Platzhalter der Form
 * `{{schrittId.schlüssel}}` enthalten. Sie werden aus [ToolResult.Success.data] eines früheren,
 * erfolgreichen Schritts ersetzt. Fehlt der Wert, wird der Schritt NICHT mit leerem Wert ausgeführt.
 */
object StepReferences {

    sealed interface Resolution
    data class Resolved(val call: ToolCall) : Resolution
    data class Unresolvable(val message: String) : Resolution

    private val PLACEHOLDER = Regex("""\{\{\s*([^{}\s]+)\.([^.{}\s]+)\s*\}\}""")

    /** Ids der Schritte, auf die die Parameter dieses Aufrufs verweisen. */
    fun referencedStepIds(call: ToolCall): Set<String> =
        call.params.values.flatMap { v -> PLACEHOLDER.findAll(v).map { it.groupValues[1] }.toList() }.toSet()

    fun hasReferences(call: ToolCall): Boolean = call.params.values.any { PLACEHOLDER.containsMatchIn(it) }

    fun resolve(call: ToolCall, outcomes: Map<String, StepOutcome>): Resolution {
        if (!hasReferences(call)) return Resolved(call)
        val resolved = LinkedHashMap<String, String>()
        for ((name, value) in call.params) {
            var missing: String? = null
            val replaced = PLACEHOLDER.replace(value) { m ->
                val stepId = m.groupValues[1]
                val key = m.groupValues[2]
                val data = (outcomes[stepId]?.result as? ToolResult.Success)?.data
                val found = data?.get(key)
                if (found == null) {
                    missing = "{{$stepId.$key}}"
                    ""
                } else {
                    found
                }
            }
            if (missing != null) {
                return Unresolvable("Der Wert $missing aus einem früheren Schritt liegt nicht vor.")
            }
            resolved[name] = replaced
        }
        return Resolved(call.copy(params = resolved))
    }
}
