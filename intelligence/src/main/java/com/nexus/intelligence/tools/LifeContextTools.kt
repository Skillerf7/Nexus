package com.nexus.intelligence.tools

import com.nexus.core.result.NexusResult
import com.nexus.intelligence.agent.ActionRisk
import com.nexus.intelligence.agent.FailureKind
import com.nexus.intelligence.agent.ParamSpec
import com.nexus.intelligence.agent.Tool
import com.nexus.intelligence.agent.ToolActionSpec
import com.nexus.intelligence.agent.ToolCall
import com.nexus.intelligence.agent.ToolResult
import com.nexus.lifecontext.clothing.ClothingCategory
import com.nexus.lifecontext.clothing.ClothingRepository
import com.nexus.lifecontext.clothing.OutfitEngine
import com.nexus.lifecontext.clothing.Trait
import com.nexus.lifecontext.clothing.WeatherNeed
import com.nexus.lifecontext.location.DeviceLocationProvider
import com.nexus.lifecontext.vision.ClothingSuggester
import com.nexus.lifecontext.vision.ImageAnalyzer
import com.nexus.lifecontext.vision.ImageStore
import com.nexus.lifecontext.weather.GeoPlace
import com.nexus.lifecontext.weather.WeatherCodes
import com.nexus.lifecontext.weather.WeatherRepository
import com.nexus.lifecontext.weather.WeatherSummarizer
import java.util.Locale

internal fun NexusResult.Error.toFailure(): ToolResult.Failure = when {
    code?.startsWith("PERMISSION") == true ->
        ToolResult.Failure(FailureKind.PERMISSION_MISSING, message, cause, permission = "ACCESS_COARSE_LOCATION")
    code == "NOT_FOUND" || code == "NO_LOCATION" -> ToolResult.Failure(FailureKind.NOT_FOUND, message, cause)
    code == "NETWORK" || code?.startsWith("HTTP_") == true -> ToolResult.Failure(FailureKind.UNAVAILABLE, message, cause)
    else -> ToolResult.Failure(FailureKind.EXECUTION_ERROR, message, cause)
}

private fun num(v: Double) = String.format(Locale.ROOT, "%.1f", v)

/** Wetter für beliebige Orte, gespeicherte Orte. Nur echte Daten von Open-Meteo bzw. der letzte echte Abruf (gekennzeichnet). */
class WeatherTool(
    private val weather: WeatherRepository,
    private val location: DeviceLocationProvider
) : Tool {

    override val id = "weather"
    override val displayName = "Wetter"

    override val actions = listOf(
        ToolActionSpec(
            "forecast", "Wetter für einen Ort abrufen (Temperatur, gefühlt, Wind, Regen, Luftfeuchtigkeit)",
            params = listOf(
                ParamSpec("location", "Ort; leer = Standardort, „aktuell“ = Standort des Geräts", required = false),
                ParamSpec("when", "heute, morgen, übermorgen", required = false)
            ),
            examples = listOf("Wie wird das Wetter morgen in Köln?"),
            timeoutMs = 30_000L
        ),
        ToolActionSpec(
            "save_place", "Ort speichern (Standardort oder Favorit)",
            params = listOf(
                ParamSpec("name", "Ortsname", question = "Welchen Ort soll ich speichern?"),
                ParamSpec("role", "heimat oder favorit", required = false)
            ),
            risk = ActionRisk.WRITE,
            examples = listOf("Speichere Hamm als meinen Ort"),
            timeoutMs = 30_000L
        ),
        ToolActionSpec("list_places", "Gespeicherte Orte anzeigen")
    )

    override suspend fun execute(call: ToolCall): ToolResult = when (call.action) {
        "forecast" -> forecast(call)
        "save_place" -> savePlace(call)
        "list_places" -> {
            val places = weather.savedPlaces()
            if (places.isEmpty()) ToolResult.Success("Es sind keine Orte gespeichert.", mapOf("count" to "0"))
            else ToolResult.Success(
                "Gespeicherte Orte:\n" + places.joinToString("\n") { "• ${it.name}${if (it.role == "HOME") " (Standardort)" else ""}" },
                mapOf("count" to places.size.toString())
            )
        }
        else -> ToolResult.Failure(FailureKind.UNAVAILABLE, "Unbekannte Wetter-Aktion: ${call.action}")
    }

    private suspend fun resolvePlace(raw: String): NexusResult<GeoPlace> {
        val key = raw.trim().lowercase(Locale.GERMAN)
        return when {
            key.isEmpty() -> weather.resolveHome()
            key in CURRENT_WORDS -> location.currentPlace()
            else -> weather.resolve(raw)
        }
    }

    private suspend fun forecast(call: ToolCall): ToolResult {
        val whenWord = call.params["when"].orEmpty()
        val place = when (val p = resolvePlace(call.params["location"].orEmpty())) {
            is NexusResult.Success -> p.data
            is NexusResult.Error -> return p.toFailure()
            NexusResult.Loading -> return ToolResult.Failure(FailureKind.EXECUTION_ERROR, "Ortssuche nicht abgeschlossen.")
        }
        val forecast = when (val f = weather.forecast(place)) {
            is NexusResult.Success -> f.data
            is NexusResult.Error -> return f.toFailure()
            NexusResult.Loading -> return ToolResult.Failure(FailureKind.EXECUTION_ERROR, "Wetterabruf nicht abgeschlossen.")
        }
        val summary = WeatherSummarizer.summarize(forecast, whenWord)
        val data = LinkedHashMap<String, String>()
        data["place"] = forecast.place.name
        data["temp"] = num(forecast.current.temperatureC)
        data["feels_like"] = num(forecast.current.feelsLikeC)
        data["humidity"] = forecast.current.humidityPct.toString()
        data["condition"] = WeatherCodes.describe(forecast.current.weatherCode)
        data["from_cache"] = forecast.fromCache.toString()
        if (summary != null) {
            data["feels_like_min"] = num(summary.feelsLikeMinC)
            data["feels_like_max"] = num(summary.feelsLikeMaxC)
            data["wind_max_kmh"] = num(summary.windMaxKmh)
            data["precip_prob_max"] = summary.precipProbMaxPct.toString()
            data["precip_sum_mm"] = num(summary.precipSumMm)
        }
        return ToolResult.Success(WeatherSummarizer.format(forecast, summary, whenWord), data)
    }

    private suspend fun savePlace(call: ToolCall): ToolResult {
        val name = call.params["name"].orEmpty()
        val asHome = call.params["role"].orEmpty().lowercase(Locale.GERMAN) in setOf("heimat", "home", "standard", "mein ort", "")
        val place = when (val p = weather.resolve(name)) {
            is NexusResult.Success -> p.data
            is NexusResult.Error -> return p.toFailure()
            NexusResult.Loading -> return ToolResult.Failure(FailureKind.EXECUTION_ERROR, "Ortssuche nicht abgeschlossen.")
        }
        weather.savePlace(place, asHome)
        return ToolResult.Success(
            "Ort „${place.displayName}“ gespeichert${if (asHome) " und als Standardort festgelegt" else " als Favorit"}.",
            mapOf("place" to place.name)
        )
    }

    private companion object {
        val CURRENT_WORDS = setOf("aktuell", "hier", "aktueller standort", "aktuellen aufenthaltsort", "mein standort", "aktueller aufenthaltsort")
    }
}

/** Kleiderschrank lesen/anlegen und Outfit-Empfehlung. Löschen läuft bewusst nur über die Oberfläche mit Bestätigung. */
class ClothingTool(
    private val clothing: ClothingRepository,
    private val analyzer: ImageAnalyzer,
    private val store: ImageStore
) : Tool {

    override val id = "clothing"
    override val displayName = "Kleiderschrank"

    override val actions = listOf(
        ToolActionSpec("list", "Kleidungsstücke im Kleiderschrank auflisten", examples = listOf("Zeig meinen Kleiderschrank")),
        ToolActionSpec(
            "add", "Kleidungsstück speichern (optional mit Foto aus dem Assistant)",
            params = listOf(
                ParamSpec("name", "Name", question = "Wie soll das Kleidungsstück heißen?"),
                ParamSpec("category", "Hose, Oberteil, Pullover, Jacke, Schuhe, Cap, Schal, Handschuhe", required = false),
                ParamSpec("image", "Interner Bildpfad", required = false),
                ParamSpec("material", "Material laut Etikett", required = false),
                ParamSpec("warmth", "Wärme 1 (leicht) bis 5 (sehr warm)", required = false),
                ParamSpec("windproof", "ja/nein", required = false),
                ParamSpec("waterproof", "ja/nein", required = false),
                ParamSpec("notes", "Notizen", required = false)
            ),
            risk = ActionRisk.WRITE,
            timeoutMs = 90_000L
        ),
        ToolActionSpec(
            "recommend", "Outfit aus dem Kleiderschrank passend zum Wetter vorschlagen",
            params = listOf(
                ParamSpec("feels_like_min", "Niedrigste gefühlte Temperatur"),
                ParamSpec("feels_like_max", "Höchste gefühlte Temperatur"),
                ParamSpec("wind_max_kmh", "Maximaler Wind"),
                ParamSpec("precip_prob_max", "Maximale Regenwahrscheinlichkeit in %"),
                ParamSpec("precip_sum_mm", "Niederschlagssumme in mm"),
                ParamSpec("place", "Zielort (nur Anzeige)", required = false),
                ParamSpec("orig_place", "Ausgangsort (nur Anzeige)", required = false),
                ParamSpec("orig_feels_like_min", "Gefühlte Temperatur am Ausgangsort (min)", required = false),
                ParamSpec("orig_feels_like_max", "Gefühlte Temperatur am Ausgangsort (max)", required = false),
                ParamSpec("orig_wind_max_kmh", "Wind am Ausgangsort", required = false),
                ParamSpec("orig_precip_prob_max", "Regenwahrscheinlichkeit am Ausgangsort", required = false),
                ParamSpec("orig_precip_sum_mm", "Niederschlag am Ausgangsort", required = false),
                ParamSpec("hours_outdoors", "Stunden im Freien", required = false)
            ),
            examples = listOf("Welche Kleidung soll ich für Köln anziehen?")
        )
    )

    override suspend fun execute(call: ToolCall): ToolResult = when (call.action) {
        "list" -> list()
        "add" -> add(call)
        "recommend" -> recommend(call)
        else -> ToolResult.Failure(FailureKind.UNAVAILABLE, "Unbekannte Kleiderschrank-Aktion: ${call.action}")
    }

    private suspend fun list(): ToolResult {
        val items = clothing.items()
        if (items.isEmpty()) return ToolResult.Success("Dein Kleiderschrank ist noch leer. Hänge im Assistant ein Foto an oder nutze den Bereich „Kleiderschrank“.", mapOf("count" to "0"))
        val text = items.joinToString("\n") {
            val cat = ClothingCategory.fromText(it.category)?.label ?: it.category
            "• ${it.name} ($cat${if (it.warmth in 1..5) ", Wärme ${it.warmth}/5" else ", Wärme unbekannt"})"
        }
        return ToolResult.Success("Dein Kleiderschrank (${items.size}):\n$text", mapOf("count" to items.size.toString()))
    }

    private suspend fun add(call: ToolCall): ToolResult {
        val p = call.params
        val imagePath = p["image"]?.takeIf { it.isNotBlank() }
        if (imagePath != null && !store.isOwnFile(imagePath)) {
            return ToolResult.Failure(FailureKind.INVALID_PARAMS, "Das Bild liegt nicht im App-Speicher von NEXUS.")
        }
        val name = p["name"].orEmpty()
        if (clothing.findByName(name) != null) {
            return ToolResult.Failure(FailureKind.INVALID_PARAMS, "Es gibt schon ein Kleidungsstück namens „$name“.")
        }
        val analysis = imagePath?.let { analyzer.analyze(it).getOrNull() }
        val given = ClothingCategory.fromText(p["category"])
        val suggestion = analysis?.let { ClothingSuggester.suggest(it.labels) }
        val category = given ?: suggestion?.category
            ?: return ToolResult.Failure(
                FailureKind.INVALID_PARAMS,
                "Welche Kategorie ist „$name“ (Hose, Oberteil, Pullover, Jacke, Schuhe, Cap, Schal, Handschuhe)? Aus dem Foto konnte ich sie nicht sicher bestimmen."
            )
        val warmth = p["warmth"]?.trim()?.toIntOrNull() ?: 0
        val description = analysis?.let {
            "Farben: ${it.colors.joinToString { c -> c.name }}; Oberfläche: ${it.texture.label}" +
                if (it.labels.isNotEmpty()) "; erkannt: ${it.labels.joinToString { l -> l.text }}" else ""
        }.orEmpty()
        return when (val r = clothing.add(
            name = name, category = category, description = description, material = p["material"],
            warmth = warmth, windproof = Trait.fromText(p["windproof"]), waterproof = Trait.fromText(p["waterproof"]),
            notes = p["notes"].orEmpty(), imagePath = imagePath, analysis = analysis
        )) {
            is NexusResult.Success -> {
                val unknown = buildList {
                    if (warmth !in 1..5) add("Wärmeleistung")
                    if (Trait.fromText(p["windproof"]) == Trait.UNKNOWN) add("Winddichtigkeit")
                    if (Trait.fromText(p["waterproof"]) == Trait.UNKNOWN) add("Wasserdichtigkeit")
                }
                ToolResult.Success(
                    "„$name“ gespeichert (${category.label}${if (given == null) ", Kategorie aus dem Foto vorgeschlagen" else ""})." +
                        if (unknown.isNotEmpty()) "\nUnbekannt (bitte ergänzen, ein Foto verrät das nicht): ${unknown.joinToString()}." else "",
                    mapOf("id" to r.data.toString())
                )
            }
            is NexusResult.Error -> ToolResult.Failure(FailureKind.EXECUTION_ERROR, r.message, r.cause)
            NexusResult.Loading -> ToolResult.Failure(FailureKind.EXECUTION_ERROR, "Speichern nicht abgeschlossen.")
        }
    }

    private suspend fun recommend(call: ToolCall): ToolResult {
        val p = call.params
        fun d(key: String) = p[key]?.trim()?.toDoubleOrNull()
        val min = d("feels_like_min"); val max = d("feels_like_max")
        val wind = d("wind_max_kmh"); val prob = d("precip_prob_max"); val sum = d("precip_sum_mm")
        if (min == null || max == null || wind == null || prob == null || sum == null) {
            return ToolResult.Failure(FailureKind.INVALID_PARAMS, "Die Wetterwerte sind unvollständig – ich empfehle nichts auf Verdacht.")
        }
        val oMin = d("orig_feels_like_min"); val oMax = d("orig_feels_like_max")
        val need = WeatherNeed(
            feelsLikeMinC = minOf(min, oMin ?: min),
            feelsLikeMaxC = maxOf(max, oMax ?: max),
            windMaxKmh = maxOf(wind, d("orig_wind_max_kmh") ?: wind),
            precipProbMaxPct = maxOf(prob.toInt(), d("orig_precip_prob_max")?.toInt() ?: 0),
            precipSumMm = maxOf(sum, d("orig_precip_sum_mm") ?: sum),
            hoursOutdoors = d("hours_outdoors")
        )
        val result = OutfitEngine.recommend(clothing.items(), need)
        val route = listOfNotNull(p["orig_place"], p["place"]).joinToString(" → ")
        val header = "Outfit-Empfehlung${if (route.isNotBlank()) " für $route" else ""} " +
            "(gefühlt ${need.feelsLikeMinC.toInt()} bis ${need.feelsLikeMaxC.toInt()} °C, Wind bis ${need.windMaxKmh.toInt()} km/h, " +
            "Regen bis ${need.precipProbMaxPct} %):"
        return ToolResult.Success("$header\n${result.toGermanText()}", mapOf("suggestions" to result.suggestions.size.toString()))
    }
}

/** Lokale Bildanalyse für ein angehängtes Foto. Das Bild verlässt das Gerät nie. */
class VisionTool(private val analyzer: ImageAnalyzer, private val store: ImageStore) : Tool {

    override val id = "vision"
    override val displayName = "Bildanalyse"

    override val actions = listOf(
        ToolActionSpec(
            "analyze", "Ein angehängtes Foto lokal analysieren (Objekte, Farben, Oberfläche)",
            params = listOf(ParamSpec("image", "Interner Bildpfad", question = "Hänge dazu ein Foto über die Büroklammer an.")),
            timeoutMs = 90_000L
        )
    )

    override suspend fun execute(call: ToolCall): ToolResult {
        val path = call.params["image"].orEmpty()
        if (!store.isOwnFile(path)) return ToolResult.Failure(FailureKind.INVALID_PARAMS, "Das Bild liegt nicht im App-Speicher von NEXUS.")
        return when (val r = analyzer.analyze(path)) {
            is NexusResult.Success -> {
                val suggestion = ClothingSuggester.suggest(r.data.labels)
                val extra = if (suggestion != null) {
                    "\nMögliches Kleidungsstück: ${suggestion.category.label} (aus „${suggestion.basedOn}“) – nur ein Vorschlag. " +
                        "Wärme, Material und Wind-/Wasserdichtigkeit kann ich aus einem Foto nicht bestimmen."
                } else {
                    ""
                }
                ToolResult.Success(
                    r.data.toGermanText() + extra,
                    buildMap {
                        put("colors", r.data.colors.joinToString { it.name })
                        suggestion?.let { put("category", it.category.name) }
                    }
                )
            }
            is NexusResult.Error -> ToolResult.Failure(FailureKind.EXECUTION_ERROR, r.message, r.cause)
            NexusResult.Loading -> ToolResult.Failure(FailureKind.EXECUTION_ERROR, "Analyse nicht abgeschlossen.")
        }
    }
}
