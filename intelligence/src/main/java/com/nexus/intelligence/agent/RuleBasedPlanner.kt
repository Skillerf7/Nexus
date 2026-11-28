package com.nexus.intelligence.agent

/**
 * Regelbasierter Planner: übersetzt Absichten über eine Vorlagen-Tabelle in Pläne.
 * Er benutzt ausschließlich Tool-Aktionen, die in der [ToolRegistry] wirklich registriert sind.
 * Ist das nötige Tool nicht registriert, meldet er ehrlich "nicht verfügbar".
 */
class RuleBasedPlanner(private val registry: ToolRegistry) : Planner {

    internal class StepTemplate(
        val key: String,
        val tool: String,
        val action: String,
        val description: String,
        val mapParams: (Map<String, String>) -> Map<String, String> = { it },
        val dependsOn: List<String> = emptyList()
    )

    internal class IntentTemplate(val goal: String, val steps: List<StepTemplate>)

    override suspend fun plan(intents: List<Intent>, context: AgentContext): PlanningResult {
        if (intents.isEmpty()) return PlanningResult.Unsupported("Es wurde keine Absicht erkannt.")

        val steps = ArrayList<PlanStep>()
        val goals = ArrayList<String>()
        val warnings = ArrayList<String>()
        val unsupportedReasons = ArrayList<String>()
        var origin = PlanOrigin.RULES

        for ((index, intent) in intents.withIndex()) {
            if (intent.source == IntentSource.LLM) origin = PlanOrigin.LLM

            val template = TEMPLATES[intent.name]
            if (template == null) {
                val reason = FUTURE_FEATURES[intent.name]
                    ?: "Die Absicht „${intent.name}“ kann ich nicht planen."
                unsupportedReasons.add(reason)
                continue
            }

            // Tool muss tatsächlich registriert sein
            val missingTool = template.steps.firstOrNull { registry.findAction(it.tool, it.action) == null }
            if (missingTool != null) {
                unsupportedReasons.add(
                    FUTURE_FEATURES[intent.name]
                        ?: "Das Modul „${missingTool.tool}“ ist nicht verfügbar."
                )
                continue
            }

            // Fehlende Pflichtparameter -> Rückfrage
            for (stepTemplate in template.steps) {
                val spec = registry.findAction(stepTemplate.tool, stepTemplate.action) ?: continue
                val params = stepTemplate.mapParams(intent.params)
                val missing = spec.params.firstOrNull { it.required && params[it.name].isNullOrBlank() }
                if (missing != null) {
                    // Rückfrage nach dem Parameter, wie er in der Absicht heißt
                    val intentParam = intentParamFor(intent.name, missing.name)
                    return PlanningResult.NeedsInput(
                        intents = intents,
                        intentIndex = index,
                        missingParam = intentParam,
                        question = missing.question ?: "Welche Angabe fehlt für „${missing.name}“?"
                    )
                }
            }

            val prefix = "i$index."
            for (stepTemplate in template.steps) {
                steps.add(
                    PlanStep(
                        id = prefix + stepTemplate.key,
                        description = stepTemplate.description,
                        call = ToolCall(
                            tool = stepTemplate.tool,
                            action = stepTemplate.action,
                            params = stepTemplate.mapParams(intent.params)
                                .filterValues { it.isNotBlank() }
                        ),
                        dependsOn = stepTemplate.dependsOn.map { prefix + it }
                    )
                )
            }
            goals.add(template.goal)
        }

        if (steps.isEmpty()) {
            return PlanningResult.Unsupported(unsupportedReasons.firstOrNull() ?: "Das kann ich noch nicht.")
        }
        warnings.addAll(unsupportedReasons)
        return PlanningResult.Planned(
            plan = Plan(goal = goals.joinToString(" + "), steps = steps, origin = origin),
            warnings = warnings
        )
    }

    /** Name des Absichts-Parameters, aus dem der fehlende Tool-Parameter gebildet wird. */
    private fun intentParamFor(intentName: String, toolParam: String): String = when {
        intentName == "projects.create_with_task" && toolParam == "project" -> "name"
        else -> toolParam
    }

    private companion object {

        val TEMPLATES: Map<String, IntentTemplate> = mapOf(
            "agent.help" to single("Hilfe anzeigen", "agent", "help", "Verfügbare Funktionen auflisten"),
            "device.battery" to single("Akkustand", "device", "battery", "Akkustand lesen"),
            "device.memory" to single("Arbeitsspeicher", "device", "memory", "Arbeitsspeicher lesen"),
            "device.storage" to single("Gerätespeicher", "device", "storage", "Speicherplatz lesen"),
            "device.info" to single("Geräteinformationen", "device", "info", "Geräteinformationen lesen"),
            "notes.list" to single("Notizen anzeigen", "notes", "list", "Notizen laden"),
            "notes.search" to single("Notizen durchsuchen", "notes", "search", "Notizen durchsuchen"),
            "notes.create" to single("Notiz anlegen", "notes", "create", "Notiz speichern"),
            "projects.list" to single("Projekte anzeigen", "projects", "list", "Projekte laden"),
            "projects.create" to single("Projekt anlegen", "projects", "create", "Projekt anlegen"),
            "tasks.open" to single("Offene Aufgaben", "projects", "open_tasks", "Offene Aufgaben laden"),
            "tasks.add" to single(
                "Aufgabe hinzufügen", "projects", "add_task", "Aufgabe zum Projekt hinzufügen"
            ),
            "projects.create_with_task" to IntentTemplate(
                goal = "Projekt mit Aufgabe anlegen",
                steps = listOf(
                    StepTemplate(
                        key = "create", tool = "projects", action = "create",
                        description = "Projekt anlegen",
                        mapParams = { mapOf("name" to (it["name"] ?: "")) }
                    ),
                    StepTemplate(
                        key = "task", tool = "projects", action = "add_task",
                        description = "Aufgabe zum neuen Projekt hinzufügen",
                        mapParams = { mapOf("project" to (it["name"] ?: ""), "title" to (it["title"] ?: "")) },
                        dependsOn = listOf("create")
                    )
                )
            )
        )

        /** Erkannte, aber noch nicht gebaute Funktionen (ehrliche Meldung statt Fake-Antwort). */
        val FUTURE_FEATURES: Map<String, String> = mapOf(
            "weather.forecast" to "Wetterabfragen sind noch nicht eingebaut (geplant: Arbeitspaket E).",
            "web.search" to "Die Internetrecherche über den Browser ist noch nicht eingebaut (geplant: Arbeitspaket D).",
            "outfit.recommend" to "Die Kleidungsempfehlung ist noch nicht eingebaut (geplant: Arbeitspaket F)."
        )

        fun single(goal: String, tool: String, action: String, description: String) = IntentTemplate(
            goal = goal,
            steps = listOf(StepTemplate(key = "run", tool = tool, action = action, description = description))
        )
    }
}
