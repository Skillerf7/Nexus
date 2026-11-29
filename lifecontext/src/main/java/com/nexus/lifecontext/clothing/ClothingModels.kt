package com.nexus.lifecontext.clothing

import com.nexus.database.entity.ClothingImageEntity
import com.nexus.database.entity.ClothingItemEntity
import java.util.Locale

enum class ClothingCategory(val label: String) {
    TOP("Oberteil"),
    SWEATER("Pullover/Hoodie"),
    JACKET("Jacke"),
    PANTS("Hose"),
    SHOES("Schuhe"),
    CAP("Cap/Mütze"),
    SCARF("Schal"),
    GLOVES("Handschuhe"),
    OTHER("Sonstiges");

    companion object {
        /** Versteht Enum-Namen und gängige deutsche Wörter. Unbekanntes ergibt null – es wird nicht geraten. */
        fun fromText(text: String?): ClothingCategory? {
            val t = text?.trim()?.lowercase(Locale.GERMAN) ?: return null
            if (t.isEmpty()) return null
            entries.firstOrNull { it.name.lowercase(Locale.GERMAN) == t || it.label.lowercase(Locale.GERMAN) == t }?.let { return it }
            return when {
                t in setOf("hose", "hosen", "jeans", "jogginghose", "shorts", "chino") -> PANTS
                t in setOf("oberteil", "oberteile", "shirt", "t-shirt", "tshirt", "hemd", "langarmshirt", "top", "bluse", "polo") -> TOP
                t in setOf("pullover", "pulli", "hoodie", "hoodies", "sweatshirt", "strickjacke", "sweater") -> SWEATER
                t in setOf("jacke", "jacken", "mantel", "parka", "regenjacke", "winterjacke", "weste") -> JACKET
                t in setOf("schuh", "schuhe", "sneaker", "stiefel", "boots") -> SHOES
                t in setOf("cap", "caps", "mütze", "muetze", "hut", "kappe") -> CAP
                t in setOf("schal", "schals", "halstuch") -> SCARF
                t in setOf("handschuh", "handschuhe") -> GLOVES
                t in setOf("accessoire", "accessoires", "sonstiges") -> OTHER
                else -> null
            }
        }
    }
}

/** Ja/Nein/Unbekannt – ausschließlich Angaben des Benutzers, nie aus einem Foto abgeleitet. */
enum class Trait {
    UNKNOWN, YES, NO;

    companion object {
        fun fromText(text: String?): Trait = when (text?.trim()?.lowercase(Locale.GERMAN)) {
            "ja", "yes", "true", "wasserdicht", "winddicht" -> YES
            "nein", "no", "false" -> NO
            else -> UNKNOWN
        }

        fun fromStored(value: String): Trait = entries.firstOrNull { it.name == value } ?: UNKNOWN
    }
}

data class ClothingWithImages(
    val item: ClothingItemEntity,
    val images: List<ClothingImageEntity>
) {
    val primaryImage: ClothingImageEntity? get() = images.firstOrNull { it.isPrimary } ?: images.lastOrNull()
    val categoryEnum: ClothingCategory get() = ClothingCategory.fromText(item.category) ?: ClothingCategory.OTHER
}
