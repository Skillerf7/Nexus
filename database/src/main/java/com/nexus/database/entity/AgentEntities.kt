package com.nexus.database.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * Ein vom Agent Core ausgeführter Auftrag (eine Benutzereingabe -> ein Plan).
 * Eingeführt mit Datenbank-Version 3 (MIGRATION_2_3).
 */
@Entity(tableName = "agent_tasks")
data class AgentTaskEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val userInput: String,
    val goal: String,
    val origin: String,             // "RULES" | "LLM"
    val status: String,             // RUNNING, COMPLETED, PARTIALLY_COMPLETED, FAILED, CANCELLED
    val createdAt: Long,
    val finishedAt: Long? = null
)

@Entity(
    tableName = "agent_task_steps",
    foreignKeys = [
        ForeignKey(
            entity = AgentTaskEntity::class,
            parentColumns = ["id"],
            childColumns = ["taskId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("taskId")]
)
data class AgentTaskStepEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val taskId: Long,
    val stepKey: String,
    val position: Int,
    val description: String,
    val tool: String,
    val action: String,
    val paramsJson: String,
    val status: String,             // PENDING, RUNNING, SUCCEEDED, FAILED, SKIPPED, CANCELLED
    val resultMessage: String? = null,
    val failureKind: String? = null,
    val startedAt: Long? = null,
    val finishedAt: Long? = null
)

@Entity(
    tableName = "agent_execution_logs",
    foreignKeys = [
        ForeignKey(
            entity = AgentTaskEntity::class,
            parentColumns = ["id"],
            childColumns = ["taskId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("taskId")]
)
data class AgentExecutionLogEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val taskId: Long,
    val timestamp: Long,
    val level: String,              // INFO, WARN, ERROR
    val message: String
)
