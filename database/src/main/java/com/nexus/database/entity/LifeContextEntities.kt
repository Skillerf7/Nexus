package com.nexus.database.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * Entities für LifeContext (Orte, Wetter-Cache), Kleiderschrank und Rechercheprotokoll.
 * Eingeführt mit Datenbank-Version 4 (MIGRATION_3_4). Alle Daten bleiben lokal.
 */

/** Gespeicherter Ort. [role]: HOME (Standardort), FAVORITE, DESTINATION. */
@Entity(tableName = "saved_locations", indices = [Index("name")])
data class SavedLocationEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val latitude: Double,
    val longitude: Double,
    val country: String? = null,
    val role: String,
    val createdAt: Long
)

/** Letzte erfolgreich abgerufene Wetterdaten eines Ortes (nur Cache, wird immer mit Zeitstempel angezeigt). */
@Entity(tableName = "weather_snapshots", indices = [Index("locationName")])
data class WeatherSnapshotEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val locationName: String,
    val latitude: Double,
    val longitude: Double,
    val fetchedAt: Long,
    val source: String,
    val summary: String,
    val payloadJson: String
)

/**
 * Kleidungsstück. [warmth]: 0 = unbekannt, 1 (sehr leicht) bis 5 (sehr warm) – Angabe des Benutzers.
 * [windproof] und [waterproof]: UNKNOWN, YES oder NO – nie aus einem Foto geraten.
 */
@Entity(tableName = "clothing_items", indices = [Index("category")])
data class ClothingItemEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val category: String,
    val description: String,
    val material: String? = null,
    val warmth: Int = 0,
    val windproof: String = "UNKNOWN",
    val waterproof: String = "UNKNOWN",
    val notes: String = "",
    val createdAt: Long,
    val updatedAt: Long
)

/** Lokales Foto eines Kleidungsstücks inklusive Ergebnis der lokalen Bildanalyse. */
@Entity(
    tableName = "clothing_images",
    foreignKeys = [
        ForeignKey(
            entity = ClothingItemEntity::class,
            parentColumns = ["id"],
            childColumns = ["itemId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("itemId")]
)
data class ClothingImageEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val itemId: Long,
    val path: String,
    val createdAt: Long,
    val dominantColors: String = "",
    val labels: String = "",
    val isPrimary: Boolean = true
)

@Entity(tableName = "research_sessions")
data class ResearchSessionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val query: String,
    val status: String,             // RUNNING, COMPLETED, FAILED, CANCELLED
    val summary: String? = null,
    val createdAt: Long,
    val finishedAt: Long? = null
)

@Entity(
    tableName = "research_sources",
    foreignKeys = [
        ForeignKey(
            entity = ResearchSessionEntity::class,
            parentColumns = ["id"],
            childColumns = ["sessionId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("sessionId")]
)
data class ResearchSourceEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val sessionId: Long,
    val title: String,
    val url: String? = null,
    val excerpt: String,
    val capturedAt: Long
)
