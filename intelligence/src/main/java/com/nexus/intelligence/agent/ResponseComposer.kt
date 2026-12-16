package com.nexus.intelligence.agent

/**
 * Macht aus einem [ExecutionReport] einen verständlichen deutschen Antworttext.
 * Erfolge zeigen die Nachricht des Tools; Fehler, fehlende Berechtigungen und nicht verfügbare
 * Funktionen werden klar benannt. Es wird nichts als erledigt dargestellt, was nicht Success war.
 */
object ResponseComposer {

    fun compose(report: ExecutionReport, warnings: List<String> = emptyList()): String {
        val parts = ArrayList<String>()
        for (outcome in report.outcomes) {
            when (val result = outcome.result) {
                is ToolResult.Success -> parts.add(result.message)
                is ToolResult.Failure -> parts.add(failureText(outcome.step, result))
                null -> parts.add(
                    if (outcome.state == StepState.CANCELLED) {
                        "⚠ „${outcome.step.description}“ wurde abgebrochen."
                    } else {
                        "⚠ „${outcome.step.description}“ wurde nicht ausgeführt."
                    }
                )
            }
        }
        warnings.forEach { parts.add("Hinweis: $it") }
        return parts.joinToString("\n\n")
    }

    private fun failureText(step: PlanStep, failure: ToolResult.Failure): String = when (failure.kind) {
        FailureKind.PERMISSION_MISSING -> "⚠ Berechtigung fehlt für „${step.description}“. ${failure.message}"
        FailureKind.UNAVAILABLE -> "⚠ Nicht verfügbar: ${failure.message}"
        FailureKind.NOT_FOUND -> "⚠ ${failure.message}"
        FailureKind.INVALID_PARAMS -> "⚠ Ungültige Angabe bei „${step.description}“: ${failure.message}"
        FailureKind.CONFIRMATION_REQUIRED -> "⚠ ${failure.message}"
        FailureKind.EXECUTION_ERROR -> "⚠ Fehler bei „${step.description}“: ${failure.message}"
    }
}
