package com.nexus.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.nexus.database.entity.DeviceSnapshotEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface DeviceSnapshotDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(snapshot: DeviceSnapshotEntity): Long

    @Query("SELECT * FROM device_snapshots ORDER BY timestamp DESC LIMIT :limit")
    fun getRecent(limit: Int = 50): Flow<List<DeviceSnapshotEntity>>

    @Query("SELECT * FROM device_snapshots ORDER BY timestamp DESC LIMIT 1")
    fun getLatest(): Flow<DeviceSnapshotEntity?>

    @Query("DELETE FROM device_snapshots WHERE timestamp < :beforeTimestamp")
    suspend fun deleteOlderThan(beforeTimestamp: Long): Int
}
