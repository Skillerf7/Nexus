package com.nexus.lifecontext.clothing

import com.nexus.core.result.NexusResult
import com.nexus.database.dao.ClothingDao
import com.nexus.database.entity.ClothingImageEntity
import com.nexus.database.entity.ClothingItemEntity
import com.nexus.lifecontext.vision.ImageAnalysis
import com.nexus.lifecontext.vision.ImageStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine

/** Lokaler Kleiderschrank. Bilder bleiben im privaten App-Speicher und werden nirgendwohin übertragen. */
class ClothingRepository(
    private val dao: ClothingDao,
    private val imageStore: ImageStore,
    private val clock: () -> Long = { System.currentTimeMillis() }
) {

    fun observeAll(): Flow<List<ClothingWithImages>> =
        combine(dao.observeItems(), dao.observeImages()) { items, images ->
            val byItem = images.groupBy { it.itemId }
            items.map { ClothingWithImages(it, byItem[it.id].orEmpty()) }
        }

    suspend fun items(): List<ClothingItemEntity> = dao.getItems()

    suspend fun findByName(name: String): ClothingItemEntity? = dao.findByName(name.trim())

    suspend fun add(
        name: String,
        category: ClothingCategory,
        description: String = "",
        material: String? = null,
        warmth: Int = 0,
        windproof: Trait = Trait.UNKNOWN,
        waterproof: Trait = Trait.UNKNOWN,
        notes: String = "",
        imagePath: String? = null,
        analysis: ImageAnalysis? = null
    ): NexusResult<Long> {
        val cleanName = name.trim()
        if (cleanName.isEmpty()) return NexusResult.error("Ein Kleidungsstück braucht einen Namen.")
        if (warmth !in 0..5) return NexusResult.error("Die Wärmeangabe muss zwischen 1 und 5 liegen (0 = unbekannt).")
        return try {
            val now = clock()
            val id = dao.insertItem(
                ClothingItemEntity(
                    name = cleanName,
                    category = category.name,
                    description = description.trim(),
                    material = material?.trim()?.takeIf { it.isNotEmpty() },
                    warmth = warmth,
                    windproof = windproof.name,
                    waterproof = waterproof.name,
                    notes = notes.trim(),
                    createdAt = now,
                    updatedAt = now
                )
            )
            if (imagePath != null) addImageInternal(id, imagePath, analysis)
            NexusResult.success(id)
        } catch (e: Exception) {
            NexusResult.error("Das Kleidungsstück konnte nicht gespeichert werden: ${e.message}", e)
        }
    }

    suspend fun update(item: ClothingItemEntity): NexusResult<Unit> = try {
        dao.updateItem(item.copy(updatedAt = clock()))
        NexusResult.success(Unit)
    } catch (e: Exception) {
        NexusResult.error("Änderung nicht gespeichert: ${e.message}", e)
    }

    /** Neues Foto (z. B. erneut fotografiert) wird das Hauptbild; das alte Bild bleibt erhalten. */
    suspend fun addImage(itemId: Long, imagePath: String, analysis: ImageAnalysis?): NexusResult<Unit> = try {
        addImageInternal(itemId, imagePath, analysis)
        NexusResult.success(Unit)
    } catch (e: Exception) {
        NexusResult.error("Das Foto konnte nicht gespeichert werden: ${e.message}", e)
    }

    private suspend fun addImageInternal(itemId: Long, imagePath: String, analysis: ImageAnalysis?) {
        dao.clearPrimary(itemId)
        dao.insertImage(
            ClothingImageEntity(
                itemId = itemId,
                path = imagePath,
                createdAt = clock(),
                dominantColors = analysis?.colors?.joinToString(", ") { it.name }.orEmpty(),
                labels = analysis?.labels?.joinToString("; ") { "${it.text} ${(it.confidence * 100).toInt()}%" }.orEmpty(),
                isPrimary = true
            )
        )
    }

    /** Löscht das Stück samt Bilddateien. Aufrufer müssen vorher bestätigen lassen. */
    suspend fun delete(itemId: Long): NexusResult<Unit> = try {
        val images = dao.getImages(itemId)
        dao.deleteItem(itemId)
        images.forEach { imageStore.delete(it.path) }
        NexusResult.success(Unit)
    } catch (e: Exception) {
        NexusResult.error("Löschen fehlgeschlagen: ${e.message}", e)
    }
}
