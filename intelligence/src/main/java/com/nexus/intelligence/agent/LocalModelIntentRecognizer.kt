package com.nexus.intelligence.agent

import com.nexus.localai.LocalAiEngine
import org.json.JSONObject

/**
 * Modellgestützte Absichtserkennung als Ergänzung zu den Regeln (sie läuft nur, wenn die Regeln nichts erkennen).
 *
 * Sicherheitsgrenzen: Das Modell darf nur aus einem festen Katalog LESENDER Absichten wählen. Anlegen, Ändern und Löschen
 * bleiben den Regeln mit eindeutigem Wortlaut vorbehalten. Jede Modellausgabe wird streng geparst und gegen den Katalog
 * geprüft; was nicht passt, wird verworfen. Der daraus entstehende Plan läuft danach durch denselben PlanValidator,
 * ToolRouter und dieselben Bestätigungen wie jeder andere Plan.
 */
class LocalModelIntentRecognizer(
    private val localAi: LocalAiEngine,
    private val timeoutMs: Long = 60_000L
) : IntentRecognizer {

    override suspend fun recognize(input: String, context: AgentContext): List<Intent> {
        // Sehr kurze Eingaben (typisch: Antworten auf Rückfragen) nicht durch das Modell schicken.
        if (input.trim().split(Regex("\\s+")).size < 3) return emptyList()
        // Smalltalk und allgemeine Fragen („wie heißt du“) gehen direkt an das Modell, nicht in die Funktionswahl:
        // kleine Modelle ordnen sie sonst gern einer Gerätefunktion zu. Klassifiziert wird nur bei Funktionsbezug.
        val lower = input.lowercase()
        if (TOOL_HINTS.none { it in lower }) return emptyList()
        if (localAi.status() !is LocalAiEngine.EngineStatus.Ready) return emptyList()
        val raw = LocalModelText.collect(
            localAi,
            LocalAiEngine.GenerationRequest(prompt(input), maxTokens = 120, temperature = 0f, system = SYSTEM),
            timeoutMs
        ) ?: return emptyList()
        return parse(raw)
    }

    internal fun prompt(input: String): String = buildString {
        appendLine("Wähle die passende Absicht für die Nutzereingabe aus dieser Liste:")
        CATALOG.forEach { (name, spec) ->
            append("- ").append(name)
            if (spec.params.isNotEmpty()) append(" {").append(spec.params.joinToString(",")).append("}")
            append(": ").appendLine(spec.description)
        }
        appendLine("Antworte NUR mit einem JSON-Objekt: {\"intent\":\"<name>\",\"params\":{\"<parameter>\":\"<wert>\"}}.")
        appendLine("Passt keine Absicht, antworte {\"intent\":\"none\"}.")
        append("Eingabe: ").append(input.trim())
    }

    internal fun parse(raw: String): List<Intent> {
        val start = raw.indexOf('{')
        val end = raw.lastIndexOf('}')
        if (start < 0 || end <= start) return emptyList()
        val obj = try { JSONObject(raw.substring(start, end + 1)) } catch (e: Exception) { return emptyList() }
        val name = obj.optString("intent", "").trim()
        val spec = CATALOG[name] ?: return emptyList()
        val params = HashMap<String, String>()
        obj.optJSONObject("params")?.let { p ->
            for (key in spec.params) {
                val v = p.optString(key, "").trim()
                if (v.isNotEmpty() && v.length <= MAX_PARAM && '\n' !in v) params[key] = v
            }
        }
        return listOf(Intent(name, params, confidence = 0.6f, source = IntentSource.LLM))
    }

    internal class Spec(val description: String, val params: List<String> = emptyList())

    companion object {
        private const val MAX_PARAM = 200

        /** Wortstücke, die auf eine Assistenten-Funktion hindeuten. Ohne Treffer wird das Modell nicht zur Funktionswahl gefragt. */
        internal val TOOL_HINTS = listOf(
            "akku", "batterie", "speicher", "gerät", "handy", "smartphone", "notiz", "projekt", "aufgabe", "todo",
            "wetter", "regen", "temperatur", "kleid", "outfit", "anziehen", "recherch", "suche", "such ", "google",
            "internet", "nachrichten", "news", "aktuell", "hilfe", "was kannst", "browser", "brave", "öffne"
        )
        private const val SYSTEM = "Du klassifizierst Eingaben für einen Smartphone-Assistenten. Du antwortest ausschließlich mit JSON."

        /** Nur lesende Absichten. Namen entsprechen den Vorlagen im RuleBasedPlanner. */
        internal val CATALOG: Map<String, Spec> = linkedMapOf(
            "device.battery" to Spec("Akkustand des Geräts"),
            "device.memory" to Spec("Arbeitsspeicher des Geräts"),
            "device.storage" to Spec("Speicherplatz des Geräts"),
            "device.info" to Spec("Geräteinformationen"),
            "notes.list" to Spec("Notizen anzeigen"),
            "notes.search" to Spec("Notizen durchsuchen", listOf("query")),
            "projects.list" to Spec("Projekte anzeigen"),
            "tasks.open" to Spec("Offene Aufgaben anzeigen"),
            "weather.forecast" to Spec("Wetter für einen Ort", listOf("location", "when")),
            "clothing.list" to Spec("Kleiderschrank anzeigen"),
            "web.search" to Spec("Im Internet recherchieren (aktuelle Nachrichten, Fakten)", listOf("query")),
            "agent.help" to Spec("Hilfe: Was kann der Assistent?")
        )
    }
}
