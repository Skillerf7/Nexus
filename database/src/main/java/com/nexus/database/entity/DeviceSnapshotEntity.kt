package com.nexus.database.entity

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "device_snapshots")
data class DeviceSnapshotEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val timestamp: Long,
    val batteryLevel: Int? = null,
    val batteryStatus: String? = null,
    val availableRamMb: Long? = null,
    val totalRamMb: Long? = null,
    val availableStorageMb: Long? = null,
    val totalStorageMb: Long? = null
)
