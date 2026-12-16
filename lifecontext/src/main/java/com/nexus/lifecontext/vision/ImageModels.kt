package com.nexus.lifecontext.vision

import com.nexus.core.result.NexusResult
import com.nexus.lifecontext.clothing.ClothingCategory
import java.util.Locale

/**
 * Eigenständige, wiederverwendbare Bildanalyse. Sie kennt weder Wetter noch Kleidung;
 * Kleidungsvorschläge entstehen erst in [ClothingSuggester] aus den Ergebnissen.
 */
data class ColorShare(val name: String, val share: Float)

data class ImageLabelResult(val text: String, val confidence: Float)

enum class TextureLevel(val label: String) {
    SMOOTH("eher glatt"),
    MODERATE("leicht strukturiert"),
    STRUCTURED("deutlich strukturiert (z. B. Strick, Muster oder Falten)")
}

data class ImageAnalysis(
    val width: Int,
    val height: Int,
    val colors: List<ColorShare>,
    /** 0 = sehr dunkel, 1 = sehr hell */
    val brightness: Float,
    val texture: TextureLevel,
    val labels: List<ImageLabelResult>,
    /** Ehrliche Hinweise, z. B. warum die Objekterkennung fehlt. */
    val notes: List<String>
) {
    fun toGermanText(): String {
        val sb = StringBuilder()
        sb.append("Bild ${width}×${height} Pixel, lokal analysiert (nichts wurde hochgeladen).\n")
        if (labels.isNotEmpty()) {
            sb.append("Erkannt (lokale Objekterkennung): ")
                .append(labels.joinToString { "${it.text} (${(it.confidence * 100).toInt()} %)" }).append(".\n")
        }
        if (colors.isNotEmpty()) {
            sb.append("Hauptfarben (Bildmitte): ")
                .append(colors.joinToString { "${it.name} ${(it.share * 100).toInt()} %" }).append(".\n")
        }
        sb.append("Helligkeit: ${if (brightness < 0.35f) "dunkel" else if (brightness < 0.65f) "mittel" else "hell"}; ")
            .append("Oberfläche: ${texture.label} (grobe Schätzung aus dem Foto).")
        notes.forEach { sb.append('\n').append(it) }
        return sb.toString()
    }
}

interface ImageAnalyzer {
    suspend fun analyze(path: String): NexusResult<ImageAnalysis>
}

interface ImageLabeler {
    suspend fun label(path: String): NexusResult<List<ImageLabelResult>>
}

data class CategorySuggestion(val category: ClothingCategory, val basedOn: String, val confidence: Float)

/**
 * Leitet aus Objekterkennungs-Labels einen Kategorie-Vorschlag ab. Es ist nur ein Vorschlag –
 * der Benutzer bestätigt oder ändert ihn. Material, Wärme und Winddichtigkeit werden NICHT abgeleitet.
 */
object ClothingSuggester {

    private val RULES: List<Pair<Set<String>, ClothingCategory>> = listOf(
        setOf("jeans", "pants", "trousers", "shorts", "leggings", "sweatpants") to ClothingCategory.PANTS,
        setOf("hoodie", "sweater", "sweatshirt", "cardigan", "pullover", "hood") to ClothingCategory.SWEATER,
        setOf("jacket", "coat", "outerwear", "parka", "blazer", "raincoat", "windbreaker", "vest") to ClothingCategory.JACKET,
        setOf("shoe", "shoes", "sneakers", "footwear", "boot", "boots", "sandal", "running shoe", "walking shoe") to ClothingCategory.SHOES,
        setOf("cap", "hat", "beanie", "baseball cap", "headgear") to ClothingCategory.CAP,
        setOf("scarf") to ClothingCategory.SCARF,
        setOf("glove", "gloves") to ClothingCategory.GLOVES,
        setOf("t-shirt", "shirt", "top", "blouse", "polo shirt", "jersey", "sleeve") to ClothingCategory.TOP
    )

    fun suggest(labels: List<ImageLabelResult>, minConfidence: Float = 0.45f): CategorySuggestion? {
        for (label in labels.sortedByDescending { it.confidence }) {
            if (label.confidence < minConfidence) continue
            val key = label.text.trim().lowercase(Locale.ROOT)
            val match = RULES.firstOrNull { key in it.first }
            if (match != null) return CategorySuggestion(match.second, label.text, label.confidence)
        }
        return null
    }
}
