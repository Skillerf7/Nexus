package com.nexus.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.nexus.database.entity.ProjectEntity
import com.nexus.database.entity.TaskEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface ProjectDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertProject(project: ProjectEntity): Long

    @Update
    suspend fun updateProject(project: ProjectEntity)

    @Query("SELECT * FROM projects WHERE status = 'active' ORDER BY updatedAt DESC")
    fun getActiveProjects(): Flow<List<ProjectEntity>>

    @Query("SELECT * FROM projects WHERE id = :id")
    suspend fun getProjectById(id: Long): ProjectEntity?

    @Query("DELETE FROM projects WHERE id = :id")
    suspend fun deleteProject(id: Long)

    // Tasks
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertTask(task: TaskEntity): Long

    @Update
    suspend fun updateTask(task: TaskEntity)

    @Query("SELECT * FROM tasks WHERE projectId = :projectId ORDER BY priority DESC, updatedAt DESC")
    fun getTasksForProject(projectId: Long): Flow<List<TaskEntity>>

    @Query("SELECT * FROM tasks WHERE status != 'done' ORDER BY dueDate ASC")
    fun getOpenTasks(): Flow<List<TaskEntity>>

    @Query("DELETE FROM tasks WHERE id = :id")
    suspend fun deleteTask(id: Long)
    @Query("SELECT * FROM tasks WHERE id = :id LIMIT 1") suspend fun getTaskById(id: Long): TaskEntity?
    @Query("SELECT * FROM tasks WHERE status != 'done' ORDER BY priority DESC, dueDate ASC") suspend fun listOpenTasksOnce(): List<TaskEntity>
    @Query("SELECT * FROM tasks WHERE status != 'done' AND dueDate IS NOT NULL AND dueDate <= :until ORDER BY dueDate ASC") suspend fun dueTasksUntil(until: Long): List<TaskEntity>
    @Query("SELECT * FROM projects WHERE name = :name LIMIT 1") suspend fun findProjectByName(name: String): ProjectEntity?
}
