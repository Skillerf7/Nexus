package com.nexus.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Update
import com.nexus.database.entity.AgentExecutionLogEntity
import com.nexus.database.entity.AgentTaskEntity
import com.nexus.database.entity.AgentTaskStepEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface AgentTaskDao {

    @Insert
    suspend fun insertTask(task: AgentTaskEntity): Long

    @Update
    suspend fun updateTask(task: AgentTaskEntity)

    @Insert
    suspend fun insertStep(step: AgentTaskStepEntity): Long

    @Update
    suspend fun updateStep(step: AgentTaskStepEntity)

    @Insert
    suspend fun insertLog(log: AgentExecutionLogEntity): Long

    @Query("SELECT * FROM agent_tasks ORDER BY createdAt DESC LIMIT :limit")
    fun getRecentTasks(limit: Int): Flow<List<AgentTaskEntity>>

    @Query("SELECT * FROM agent_task_steps WHERE taskId = :taskId ORDER BY position ASC")
    suspend fun getSteps(taskId: Long): List<AgentTaskStepEntity>

    @Query("SELECT * FROM agent_execution_logs WHERE taskId = :taskId ORDER BY id ASC")
    suspend fun getLogs(taskId: Long): List<AgentExecutionLogEntity>

    @Query("DELETE FROM agent_tasks WHERE createdAt < :beforeTimestamp")
    suspend fun deleteOlderThan(beforeTimestamp: Long): Int
}
