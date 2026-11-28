package com.nexus.database

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import com.nexus.database.dao.AgentTaskDao
import com.nexus.database.dao.ConversationDao
import com.nexus.database.dao.DeviceSnapshotDao
import com.nexus.database.dao.NoteDao
import com.nexus.database.dao.ProjectDao
import com.nexus.database.entity.AgentExecutionLogEntity
import com.nexus.database.entity.AgentTaskEntity
import com.nexus.database.entity.AgentTaskStepEntity
import com.nexus.database.entity.ConversationEntity
import com.nexus.database.entity.DeviceSnapshotEntity
import com.nexus.database.entity.MessageEntity
import com.nexus.database.entity.NoteEntity
import com.nexus.database.entity.NoteTagCrossRef
import com.nexus.database.entity.ProjectEntity
import com.nexus.database.entity.TagEntity
import com.nexus.database.entity.TaskEntity

@Database(
    entities = [
        DeviceSnapshotEntity::class,
        ConversationEntity::class,
        MessageEntity::class,
        NoteEntity::class,
        TagEntity::class,
        NoteTagCrossRef::class,
        ProjectEntity::class,
        TaskEntity::class,
        AgentTaskEntity::class,
        AgentTaskStepEntity::class,
        AgentExecutionLogEntity::class
    ],
    version = 3,
    exportSchema = true
)
abstract class NexusDatabase : RoomDatabase() {

    abstract fun deviceSnapshotDao(): DeviceSnapshotDao
    abstract fun conversationDao(): ConversationDao
    abstract fun noteDao(): NoteDao
    abstract fun projectDao(): ProjectDao
    abstract fun agentTaskDao(): AgentTaskDao

    companion object {
        const val DATABASE_NAME = "nexus.db"

        @Volatile
        private var INSTANCE: NexusDatabase? = null

        fun getInstance(context: Context): NexusDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: buildDatabase(context).also { INSTANCE = it }
            }
        }

        private fun buildDatabase(context: Context): NexusDatabase {
            return Room.databaseBuilder(
                context.applicationContext,
                NexusDatabase::class.java,
                DATABASE_NAME
            )
                .addMigrations(*NexusMigrations.ALL)
                // Einzige verbleibende destruktive Stelle: Version 1 (frühe Entwicklungsphase).
                // Das v1-Schema ist nicht dokumentiert, daher ist keine echte Migration 1->2 möglich.
                // Ab Version 2 geht keine Migration mehr verloren (kein generischer Fallback).
                .fallbackToDestructiveMigrationFrom(1)
                .build()
        }
    }
}
