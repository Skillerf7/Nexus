package com.nexus.lifecontext.clothing

import com.nexus.database.entity.ClothingItemEntity
import java.util.Locale
import kotlin.math.abs

/** Wetterlage, auf die ein Outfit passen soll. Alle Werte stammen aus echten Wetterdaten. */
data class WeatherNeed(
    val feelsLikeMinC: Double,
    val feelsLikeMaxC: Double,
    val windMaxKmh: Double,
    val precipProbMaxPct: Int,
    val precipSumMm: Double,
    /** Geplante Zeit im Freien in Stunden, falls bekannt. */
    val hoursOutdoors: Double? = null
) {
    val rainLikely: Boolean get() = precipProbMaxPct >= 50 || precipSumMm >= 1.0
    val windy: Boolean get() = windMaxKmh >= 30.0

    /** Bezugstemperatur: Kälte zählt stärker als Wärme. */
    val referenceC: Double get() = feelsLikeMinC + 0.3 * (feelsLikeMaxC - feelsLikeMinC)
}

data class OutfitSuggestion(
    val items: List<ClothingItemEntity>,
    val score: Double,
    val reasons: List<String>,
    val uncertainties: List<String>
)

data class OutfitResult(
    val suggestions: List<OutfitSuggestion>,
    val missing: List<String>,
    val notes: List<String>
) {
    fun toGermanText(): String {
        val sb = StringBuilder()
        if (suggestions.isEmpty()) {
            sb.append("Ich konnte keine Kombination zusammenstellen.")
        }
        suggestions.forEachIndexed { index, s ->
            sb.append(if (index == 0) "Empfehlung" else "Alternative $index").append(": ")
                .append(s.items.joinToString(" + ") { it.name }).append('\n')
            s.reasons.forEach { sb.append("  • ").append(it).append('\n') }
            s.uncertainties.forEach { sb.append("  ? ").append(it).append('\n') }
        }
        if (missing.isNotEmpty()) sb.append("Fehlt in deinem Kleiderschrank: ").append(missing.joinToString(", ")).append('\n')
        notes.forEach { sb.append(it).append('\n') }
        return sb.toString().trimEnd()
    }
}

/**
 * Regelbasierte Outfit-Auswahl. Bewertet ausschließlich Komfort und Wettertauglichkeit anhand der vom Benutzer
 * erfassten Eigenschaften – niemals Körper oder Aussehen. Unbekannte Eigenschaften werden nicht erfunden,
 * sondern mit einem Standardwert angenommen und ausdrücklich als Unsicherheit gemeldet.
 */
object OutfitEngine {

    /** Angenommene Wärme, wenn der Benutzer nichts angegeben hat. */
    private fun assumedWarmth(category: ClothingCategory) = when (category) {
        ClothingCategory.TOP -> 1.0
        ClothingCategory.SWEATER -> 2.5
        ClothingCategory.JACKET -> 3.0
        ClothingCategory.PANTS -> 2.0
        else -> 1.0
    }

    internal fun targetUpperWarmth(need: WeatherNeed): Double {
        val ref = need.referenceC
        var target = when {
            ref >= 25 -> 1.0
            ref >= 20 -> 2.0
            ref >= 15 -> 4.0
            ref >= 10 -> 5.5
            ref >= 5 -> 7.0
            ref >= 0 -> 8.5
            else -> 10.0
        }
        val hours = need.hoursOutdoors
        if (hours != null && ref < 12) {
            if (hours >= 4) target += 0.5
            if (hours <= 0.5) target -= 1.0
        }
        return target
    }

    private fun warmthOf(item: ClothingItemEntity, category: ClothingCategory): Pair<Double, Boolean> =
        if (item.warmth in 1..5) item.warmth.toDouble() to false else assumedWarmth(category) to true

    fun recommend(items: List<ClothingItemEntity>, need: WeatherNeed, maxSuggestions: Int = 3): OutfitResult {
        val notes = ArrayList<String>()
        val missing = ArrayList<String>()
        if (items.isEmpty()) {
            return OutfitResult(emptyList(), listOf("Dein Kleiderschrank ist leer – füge zuerst Kleidungsstücke hinzu."), emptyList())
        }

        fun of(category: ClothingCategory) =
            items.filter { (ClothingCategory.fromText(it.category) ?: ClothingCategory.OTHER) == category }

        val tops = of(ClothingCategory.TOP)
        val sweaters = of(ClothingCategory.SWEATER)
        val jackets = of(ClothingCategory.JACKET)
        val pants = of(ClothingCategory.PANTS)
        val shoes = of(ClothingCategory.SHOES)

        if (pants.isEmpty()) missing.add("Hose")
        if (shoes.isEmpty()) missing.add("Schuhe")
        if (tops.isEmpty() && sweaters.isEmpty()) missing.add("Oberteil")

        val target = targetUpperWarmth(need)
        val topOptions: List<ClothingItemEntity?> = if (tops.isEmpty()) listOf(null) else tops
        val sweaterOptions: List<ClothingItemEntity?> = listOf<ClothingItemEntity?>(null) + sweaters
        val jacketOptions: List<ClothingItemEntity?> = listOf<ClothingItemEntity?>(null) + jackets

        val bestPants = pants.minByOrNull { lowerPenalty(it, need) }
        val bestShoes = shoes.minByOrNull { shoePenalty(it, need) }

        data class Candidate(val layers: List<ClothingItemEntity>, val score: Double, val reasons: List<String>, val unsure: List<String>)
        val candidates = ArrayList<Candidate>()

        for (top in topOptions) for (sweater in sweaterOptions) for (jacket in jacketOptions) {
            val layers = listOfNotNull(top, sweater, jacket)
            if (layers.isEmpty()) continue
            val reasons = ArrayList<String>()
            val unsure = ArrayList<String>()
            var total = 0.0
            for ((item, cat) in listOf(top to ClothingCategory.TOP, sweater to ClothingCategory.SWEATER, jacket to ClothingCategory.JACKET)) {
                if (item == null) continue
                val (w, assumed) = warmthOf(item, cat)
                total += w
                if (assumed) unsure.add("Wärmeleistung von „${item.name}“ ist unbekannt – angenommen ${fmt(w)} von 5.")
            }
            var score = -abs(total - target)
            reasons.add("Wärme der Schichten ${fmt(total)} bei Zielwert ${fmt(target)} (gefühlt ${need.feelsLikeMinC.toInt()} bis ${need.feelsLikeMaxC.toInt()} °C).")
            score -= unsure.size * 0.4

            if (need.windy) {
                val outer = jacket ?: sweater ?: top
                if (outer == null) {
                    unsure.add("Wind bis ${need.windMaxKmh.toInt()} km/h, aber keine Schicht gewählt.")
                } else when (Trait.fromStored(outer.windproof)) {
                    Trait.YES -> { score += 0.8; reasons.add("Wind bis ${need.windMaxKmh.toInt()} km/h: „${outer.name}“ ist laut deinen Angaben winddicht.") }
                    Trait.NO -> { score -= 1.0; unsure.add("Wind bis ${need.windMaxKmh.toInt()} km/h, aber „${outer.name}“ ist nicht winddicht.") }
                    Trait.UNKNOWN -> { score -= 0.5; unsure.add("Wind bis ${need.windMaxKmh.toInt()} km/h: Winddichtigkeit der äußeren Schicht ist unbekannt.") }
                }
            }
            if (need.rainLikely) {
                if (jacket == null) {
                    score -= 1.5
                    unsure.add("Regen wahrscheinlich (${need.precipProbMaxPct} %), aber keine Jacke dabei.")
                } else when (Trait.fromStored(jacket.waterproof)) {
                    Trait.YES -> { score += 1.0; reasons.add("Regen wahrscheinlich: „${jacket.name}“ ist laut deinen Angaben wasserdicht.") }
                    Trait.NO -> { score -= 1.0; unsure.add("Regen wahrscheinlich, aber „${jacket.name}“ ist nicht wasserdicht.") }
                    Trait.UNKNOWN -> { score -= 0.5; unsure.add("Regen wahrscheinlich: Wasserdichtigkeit von „${jacket.name}“ ist unbekannt.") }
                }
            }
            candidates.add(Candidate(layers, score, reasons, unsure))
        }

        val chosen = candidates.sortedByDescending { it.score }.take(maxSuggestions)
        val suggestions = chosen.map { c ->
            val extras = ArrayList<ClothingItemEntity>()
            val reasons = ArrayList(c.reasons)
            val unsure = ArrayList(c.unsure)
            bestPants?.let {
                extras.add(it)
                if (it.warmth !in 1..5) unsure.add("Wärmeleistung von „${it.name}“ ist unbekannt.")
            }
            bestShoes?.let {
                extras.add(it)
                if (need.rainLikely) {
                    when (Trait.fromStored(it.waterproof)) {
                        Trait.YES -> reasons.add("Schuhe „${it.name}“ sind laut deinen Angaben wasserdicht.")
                        Trait.NO -> unsure.add("Regen wahrscheinlich, aber „${it.name}“ sind nicht wasserdicht.")
                        Trait.UNKNOWN -> unsure.add("Wasserdichtigkeit von „${it.name}“ ist unbekannt.")
                    }
                }
            }
            val accessories = accessoriesFor(items, need, missing)
            extras.addAll(accessories)
            if (accessories.isNotEmpty()) reasons.add("Bei ${need.referenceC.toInt()} °C gefühlt: ${accessories.joinToString { it.name }} als Ergänzung.")
            OutfitSuggestion(c.layers + extras, c.score, reasons, unsure)
        }

        if (need.hoursOutdoors == null) notes.add("Hinweis: Ich kenne die Dauer im Freien nicht und habe eine normale Aufenthaltsdauer angenommen.")
        notes.add("Die Auswahl beruht nur auf deinen Angaben zu Wärme, Wind- und Wasserdichtigkeit – aus Fotos kann ich diese Eigenschaften nicht zuverlässig bestimmen.")
        return OutfitResult(suggestions, missing.distinct(), notes)
    }

    private fun accessoriesFor(items: List<ClothingItemEntity>, need: WeatherNeed, missing: MutableList<String>): List<ClothingItemEntity> {
        val ref = need.referenceC
        val result = ArrayList<ClothingItemEntity>()
        fun pick(cat: ClothingCategory, label: String, required: Boolean) {
            val best = items.filter { ClothingCategory.fromText(it.category) == cat }.maxByOrNull { it.warmth }
            if (best != null) result.add(best) else if (required) missing.add(label)
        }
        if (ref <= 5) { pick(ClothingCategory.CAP, "Mütze/Cap", false); pick(ClothingCategory.SCARF, "Schal", false) }
        if (ref <= 0) pick(ClothingCategory.GLOVES, "Handschuhe", true)
        return result
    }

    private fun lowerPenalty(item: ClothingItemEntity, need: WeatherNeed): Double {
        val wanted = if (need.referenceC < 5) 3.0 else if (need.referenceC < 15) 2.0 else 1.0
        val w = if (item.warmth in 1..5) item.warmth.toDouble() else 2.0
        var p = abs(w - wanted)
        if (need.rainLikely && Trait.fromStored(item.waterproof) == Trait.NO) p += 0.5
        return p
    }

    private fun shoePenalty(item: ClothingItemEntity, need: WeatherNeed): Double {
        var p = 0.0
        if (need.rainLikely || need.referenceC < 3) {
            p += when (Trait.fromStored(item.waterproof)) { Trait.YES -> 0.0; Trait.UNKNOWN -> 1.0; Trait.NO -> 2.0 }
        }
        if (need.referenceC < 5 && item.warmth in 1..5) p += (3 - item.warmth).coerceAtLeast(0) * 0.3
        return p
    }

    private fun fmt(v: Double) = String.format(Locale.GERMAN, "%.1f", v)
}
