package com.nexus.database.entity
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "personal_preferences")
data class PersonalPreferenceEntity(@PrimaryKey val key: String, val value: String, val updatedAt: Long)

@Entity(tableName = "context_events", indices = [Index("type"), Index("createdAt")])
data class ContextEventEntity(@PrimaryKey(autoGenerate = true) val id: Long = 0, val type: String, val summary: String, val createdAt: Long, val expiresAt: Long? = null)

@Entity(tableName = "open_workflows")
data class OpenWorkflowEntity(@PrimaryKey(autoGenerate = true) val id: Long = 0, val goal: String, val status: String = "open", val stepIndex: Int = 0, val stepCount: Int = 0, val createdAt: Long, val updatedAt: Long)

@Entity(tableName = "reminders", indices = [Index(value = ["dedupeKey"], unique = true), Index("triggerAt"), Index("status")])
data class ReminderEntity(@PrimaryKey(autoGenerate = true) val id: Long = 0, val title: String, val body: String = "", val triggerAt: Long, val recurrence: String = "none", val status: String = "scheduled", val dedupeKey: String, val workRequestId: String? = null, val createdAt: Long, val updatedAt: Long)

@Entity(tableName = "incoming_notifications", indices = [Index("receivedAt")])
data class IncomingNotificationEntity(@PrimaryKey(autoGenerate = true) val id: Long = 0, val packageName: String, val title: String, val textSummary: String, val receivedAt: Long)
