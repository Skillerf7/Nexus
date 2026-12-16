package com.nexus.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.nexus.database.entity.ClothingImageEntity
import com.nexus.database.entity.ClothingItemEntity
import com.nexus.database.entity.ResearchSessionEntity
import com.nexus.database.entity.ResearchSourceEntity
import com.nexus.database.entity.SavedLocationEntity
import com.nexus.database.entity.WeatherSnapshotEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface SavedLocationDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(location: SavedLocationEntity): Long

    @Query("SELECT * FROM saved_locations ORDER BY role ASC, name ASC")
    fun observeAll(): Flow<List<SavedLocationEntity>>

    @Query("SELECT * FROM saved_locations ORDER BY role ASC, name ASC")
    suspend fun getAll(): List<SavedLocationEntity>

    @Query("SELECT * FROM saved_locations WHERE role = 'HOME' ORDER BY createdAt DESC LIMIT 1")
    suspend fun getHome(): SavedLocationEntity?

    @Query("SELECT * FROM saved_locations WHERE LOWER(name) = LOWER(:name) LIMIT 1")
    suspend fun findByName(name: String): SavedLocationEntity?

    @Query("UPDATE saved_locations SET role = 'FAVORITE' WHERE role = 'HOME'")
    suspend fun demoteHome()

    @Query("DELETE FROM saved_locations WHERE id = :id")
    suspend fun delete(id: Long)
}

@Dao
interface WeatherSnapshotDao {
    @Insert
    suspend fun insert(snapshot: WeatherSnapshotEntity): Long

    @Query("SELECT * FROM weather_snapshots WHERE LOWER(locationName) = LOWER(:name) ORDER BY fetchedAt DESC LIMIT 1")
    suspend fun latestFor(name: String): WeatherSnapshotEntity?

    @Query("DELETE FROM weather_snapshots WHERE fetchedAt < :before")
    suspend fun deleteOlderThan(before: Long)
}

@Dao
interface ClothingDao {
    @Insert
    suspend fun insertItem(item: ClothingItemEntity): Long

    @Update
    suspend fun updateItem(item: ClothingItemEntity)

    @Query("SELECT * FROM clothing_items ORDER BY category ASC, name ASC")
    fun observeItems(): Flow<List<ClothingItemEntity>>

    @Query("SELECT * FROM clothing_items ORDER BY category ASC, name ASC")
    suspend fun getItems(): List<ClothingItemEntity>

    @Query("SELECT * FROM clothing_items WHERE id = :id")
    suspend fun getItem(id: Long): ClothingItemEntity?

    @Query("SELECT * FROM clothing_items WHERE LOWER(name) = LOWER(:name) LIMIT 1")
    suspend fun findByName(name: String): ClothingItemEntity?

    @Query("DELETE FROM clothing_items WHERE id = :id")
    suspend fun deleteItem(id: Long)

    @Insert
    suspend fun insertImage(image: ClothingImageEntity): Long

    @Query("SELECT * FROM clothing_images ORDER BY createdAt ASC")
    fun observeImages(): Flow<List<ClothingImageEntity>>

    @Query("SELECT * FROM clothing_images WHERE itemId = :itemId ORDER BY createdAt ASC")
    suspend fun getImages(itemId: Long): List<ClothingImageEntity>

    @Query("DELETE FROM clothing_images WHERE id = :id")
    suspend fun deleteImage(id: Long)

    @Query("UPDATE clothing_images SET isPrimary = 0 WHERE itemId = :itemId")
    suspend fun clearPrimary(itemId: Long)
}

@Dao
interface ResearchDao {
    @Insert
    suspend fun insertSession(session: ResearchSessionEntity): Long

    @Query("UPDATE research_sessions SET status = :status, summary = :summary, finishedAt = :finishedAt WHERE id = :id")
    suspend fun finishSession(id: Long, status: String, summary: String?, finishedAt: Long)

    @Insert
    suspend fun insertSource(source: ResearchSourceEntity): Long

    @Query("SELECT * FROM research_sessions ORDER BY createdAt DESC LIMIT :limit")
    fun observeRecent(limit: Int): Flow<List<ResearchSessionEntity>>

    @Query("SELECT * FROM research_sources WHERE sessionId = :sessionId ORDER BY capturedAt ASC")
    suspend fun getSources(sessionId: Long): List<ResearchSourceEntity>
}
