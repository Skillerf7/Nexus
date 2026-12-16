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
        val dependsOn: List<String> = emptyList(),
        /** Schritt wird nur geplant, wenn die Bedingung für die Absichts-Parameter gilt. */
        val condition: (Map<String, String>) -> Boolean = { true }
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
            val activeSteps = template.steps.filter { it.condition(intent.params) }
            val missingTool = activeSteps.firstOrNull { registry.findAction(it.tool, it.action) == null }
            if (missingTool != null) {
                unsupportedReasons.add(
                    FUTURE_FEATURES[intent.name]
                        ?: "Das Modul „${missingTool.tool}“ ist nicht verfügbar."
                )
                continue
            }

            // Fehlende Pflichtparameter -> Rückfrage
            for (stepTemplate in activeSteps) {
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
            for (stepTemplate in activeSteps) {
                steps.add(
                    PlanStep(
                        id = prefix + stepTemplate.key,
                        description = stepTemplate.description,
                        call = ToolCall(
                            tool = stepTemplate.tool,
                            action = stepTemplate.action,
                            // "{{@schlüssel.wert}}" verweist auf einen Schritt derselben Absicht (Präfix wird ergänzt)
                            params = stepTemplate.mapParams(intent.params)
                                .filterValues { it.isNotBlank() }
                                .mapValues { (_, v) -> v.replace("{{@", "{{" + prefix) }
                        ),
                        dependsOn = stepTemplate.dependsOn.filter { dep -> activeSteps.any { it.key == dep } }.map { prefix + it }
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

            "daily.briefing" to IntentTemplate(goal = "Tagesübersicht", steps = listOf(
                StepTemplate(key = "tasks", tool = "tasks", action = "list_open", description = "Aufgaben"),
                StepTemplate(key = "cal", tool = "calendar", action = "today", description = "Kalender"),
                StepTemplate(key = "brief", tool = "daily", action = "compose", description = "Übersicht", dependsOn = listOf("tasks", "cal"))
            )),
            "tasks.list_open" to single("Offene Aufgaben", "tasks", "list_open", "Aufgaben"),
            "tasks.create" to IntentTemplate(goal = "Aufgabe", steps = listOf(StepTemplate(key = "c", tool = "tasks", action = "create", description = "Anlegen",
                mapParams = { mapOf("title" to (it["title"] ?: ""), "priority" to (it["priority"] ?: ""), "due" to (it["due"] ?: ""), "recurrence" to (it["recurrence"] ?: ""), "project" to (it["project"] ?: "")) }))),
            "calendar.today" to single("Kalender", "calendar", "today", "Heute"),
            "gmail.inbox" to single("Gmail", "gmail", "inbox", "Inbox"),
            "music.library" to single("Musik", "music", "library", "Bibliothek"),
            "music.organize" to single("Musik organisieren", "music", "organize", "Organisieren"),
            "whatsapp.resolve" to IntentTemplate(goal = "WhatsApp Kontakt", steps = listOf(StepTemplate(key = "r", tool = "whatsapp", action = "resolve", description = "Kontakt",
                mapParams = { mapOf("name" to (it["name"] ?: "")) }))),
            "whatsapp.send" to IntentTemplate(goal = "WhatsApp senden", steps = listOf(StepTemplate(key = "s", tool = "whatsapp", action = "send", description = "Nachricht",
                mapParams = { mapOf("name" to (it["name"] ?: ""), "message" to (it["message"] ?: ""), "phone" to (it["phone"] ?: "")) }))),
            "reminders.schedule" to IntentTemplate(goal = "Erinnerung", steps = listOf(StepTemplate(key = "r", tool = "reminders", action = "schedule", description = "Planen",
                mapParams = { mapOf("title" to (it["title"] ?: ""), "when" to (it["when"] ?: ""), "recurrence" to (it["recurrence"] ?: ""), "body" to (it["body"] ?: "")) }))),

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
            "weather.forecast" to IntentTemplate(
                goal = "Wetter abrufen",
                steps = listOf(
                    StepTemplate(
                        key = "w", tool = "weather", action = "forecast", description = "Wetterdaten abrufen",
                        mapParams = { mapOf("location" to (it["location"] ?: ""), "when" to (it["when"] ?: "")) }
                    )
                )
            ),
            "clothing.list" to single("Kleiderschrank anzeigen", "clothing", "list", "Kleiderschrank laden"),
            "web.search" to single("Internetrecherche", "browser", "research", "Im Internet recherchieren (Brave)"),
            "browser.open" to single("Brave öffnen", "browser", "open", "Brave öffnen"),
            "outfit.recommend" to IntentTemplate(
                goal = "Wetter prüfen und Outfit empfehlen",
                steps = listOf(
                    StepTemplate(
                        key = "orig", tool = "weather", action = "forecast", description = "Wetter am Ausgangsort abrufen",
                        mapParams = { mapOf("location" to (it["origin"] ?: ""), "when" to (it["when"] ?: "")) },
                        condition = { !it["origin"].isNullOrBlank() }
                    ),
                    StepTemplate(
                        key = "dest", tool = "weather", action = "forecast", description = "Wetter am Zielort abrufen",
                        mapParams = { mapOf("location" to (it["destination"] ?: ""), "when" to (it["when"] ?: "")) }
                    ),
                    StepTemplate(
                        key = "rec", tool = "clothing", action = "recommend",
                        description = "Passende Kleidung aus dem Kleiderschrank auswählen",
                        mapParams = { p ->
                            val base = mutableMapOf(
                                "feels_like_min" to "{{@dest.feels_like_min}}",
                                "feels_like_max" to "{{@dest.feels_like_max}}",
                                "wind_max_kmh" to "{{@dest.wind_max_kmh}}",
                                "precip_prob_max" to "{{@dest.precip_prob_max}}",
                                "precip_sum_mm" to "{{@dest.precip_sum_mm}}",
                                "place" to "{{@dest.place}}"
                            )
                            if (!p["origin"].isNullOrBlank()) {
                                base["orig_feels_like_min"] = "{{@orig.feels_like_min}}"
                                base["orig_feels_like_max"] = "{{@orig.feels_like_max}}"
                                base["orig_wind_max_kmh"] = "{{@orig.wind_max_kmh}}"
                                base["orig_precip_prob_max"] = "{{@orig.precip_prob_max}}"
                                base["orig_precip_sum_mm"] = "{{@orig.precip_sum_mm}}"
                                base["orig_place"] = "{{@orig.place}}"
                            }
                            base
                        },
                        dependsOn = listOf("orig", "dest")
                    )
                )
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
            "weather.forecast" to "Das Wetter-Modul ist in dieser Installation nicht aktiv.",
            "web.search" to "Das Browser-Modul ist in dieser Installation nicht aktiv.",
            "outfit.recommend" to "Das Kleiderschrank- oder Wetter-Modul ist in dieser Installation nicht aktiv.",
            "clothing.list" to "Das Kleiderschrank-Modul ist in dieser Installation nicht aktiv.",
            "browser.open" to "Das Browser-Modul ist in dieser Installation nicht aktiv.",
            "vision.analyze" to "Foto analysieren: Hänge ein Bild über die Büroklammer neben dem Eingabefeld an, dann analysiere ich es lokal auf dem Gerät."
        )

        fun single(goal: String, tool: String, action: String, description: String) = IntentTemplate(
            goal = goal,
            steps = listOf(StepTemplate(key = "run", tool = tool, action = action, description = description))
        )
    }
}
