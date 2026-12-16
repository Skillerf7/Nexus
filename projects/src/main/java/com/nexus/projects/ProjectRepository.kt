package com.nexus.projects

import com.nexus.core.result.NexusResult
import com.nexus.database.dao.ProjectDao
import com.nexus.database.entity.ProjectEntity
import com.nexus.database.entity.TaskEntity
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

class ProjectRepository(private val projectDao: ProjectDao) {

    fun getActiveProjects(): Flow<NexusResult<List<ProjectEntity>>> {
        return projectDao.getActiveProjects()
            .map { NexusResult.success(it) }
            .catch { emit(NexusResult.error("Projekte konnten nicht geladen werden", it)) }
    }

    fun getOpenTasks(): Flow<NexusResult<List<TaskEntity>>> {
        return projectDao.getOpenTasks()
            .map { NexusResult.success(it) }
            .catch { emit(NexusResult.error("Aufgaben konnten nicht geladen werden", it)) }
    }

    fun getTasksForProject(projectId: Long): Flow<NexusResult<List<TaskEntity>>> {
        return projectDao.getTasksForProject(projectId)
            .map { NexusResult.success(it) }
            .catch { emit(NexusResult.error("Aufgaben konnten nicht geladen werden", it)) }
    }

    suspend fun createProject(name: String, description: String? = null): NexusResult<Long> {
        return try {
            val now = System.currentTimeMillis()
            val id = projectDao.insertProject(
                ProjectEntity(
                    name = name,
                    description = description,
                    createdAt = now,
                    updatedAt = now
                )
            )
            NexusResult.success(id)
        } catch (e: Exception) {
            NexusResult.error("Projekt konnte nicht erstellt werden", e)
        }
    }

    suspend fun createTask(projectId: Long, title: String): NexusResult<Long> {
        return try {
            val now = System.currentTimeMillis()
            val id = projectDao.insertTask(
                TaskEntity(
                    projectId = projectId,
                    title = title,
                    createdAt = now,
                    updatedAt = now
                )
            )
            recalculateProgress(projectId)
            NexusResult.success(id)
        } catch (e: Exception) {
            NexusResult.error("Aufgabe konnte nicht erstellt werden", e)
        }
    }

    suspend fun completeTask(task: TaskEntity): NexusResult<Unit> {
        return try {
            val now = System.currentTimeMillis()
            projectDao.updateTask(
                task.copy(
                    status = "done",
                    completedAt = now,
                    updatedAt = now
                )
            )
            recalculateProgress(task.projectId)
            NexusResult.success(Unit)
        } catch (e: Exception) {
            NexusResult.error("Aufgabe konnte nicht abgeschlossen werden", e)
        }
    }

    suspend fun reopenTask(task: TaskEntity): NexusResult<Unit> {
        return try {
            projectDao.updateTask(
                task.copy(
                    status = "todo",
                    completedAt = null,
                    updatedAt = System.currentTimeMillis()
                )
            )
            recalculateProgress(task.projectId)
            NexusResult.success(Unit)
        } catch (e: Exception) {
            NexusResult.error("Aufgabe konnte nicht wiedereröffnet werden", e)
        }
    }

    suspend fun deleteTask(task: TaskEntity): NexusResult<Unit> {
        return try {
            projectDao.deleteTask(task.id)
            recalculateProgress(task.projectId)
            NexusResult.success(Unit)
        } catch (e: Exception) {
            NexusResult.error("Aufgabe konnte nicht gelöscht werden", e)
        }
    }

    suspend fun listOpenTasksOnce(): List<TaskEntity> = projectDao.listOpenTasksOnce()
    suspend fun dueTasksUntil(until: Long) = projectDao.dueTasksUntil(until)
    suspend fun ensureProject(name: String): Long {
        projectDao.findProjectByName(name)?.let { return it.id }
        val now = System.currentTimeMillis()
        return projectDao.insertProject(ProjectEntity(name = name, description = "Persönlich", createdAt = now, updatedAt = now))
    }
    suspend fun findActiveProjectId(name: String): Long? {
        projectDao.findProjectByName(name)?.let { return it.id }
        return projectDao.getActiveProjects().first().filter { it.name.contains(name, ignoreCase = true) }.singleOrNull()?.id
    }
    suspend fun createTaskDetailed(projectId: Long, title: String, priority: Int = 0, dueDate: Long? = null, recurrence: String = "none", reminderAt: Long? = null): NexusResult<Long> = try {
        val now = System.currentTimeMillis()
        val id = projectDao.insertTask(TaskEntity(projectId = projectId, title = title, priority = priority, createdAt = now, updatedAt = now, dueDate = dueDate, recurrence = recurrence, reminderAt = reminderAt))
        recalculateProgress(projectId); NexusResult.success(id)
    } catch (e: Exception) { NexusResult.error("Aufgabe konnte nicht erstellt werden", e) }
    suspend fun findOpenTask(query: String): TaskEntity? {
        val open = projectDao.listOpenTasksOnce()
        query.toLongOrNull()?.let { id -> open.firstOrNull { it.id == id } }?.let { return it }
        open.filter { it.title.equals(query, ignoreCase = true) }.singleOrNull()?.let { return it }
        return open.filter { it.title.contains(query, ignoreCase = true) }.singleOrNull()
    }
    suspend fun completeTask(taskId: Long): NexusResult<Unit> {
        val task = projectDao.getTaskById(taskId) ?: return NexusResult.error("Aufgabe nicht gefunden")
        return completeTask(task)
    }
    private suspend fun recalculateProgress(projectId: Long) {
        val tasks = projectDao.getTasksForProject(projectId).first()
        val progress = if (tasks.isEmpty()) 0f
        else tasks.count { it.status == "done" }.toFloat() / tasks.size
        val project = projectDao.getProjectById(projectId) ?: return
        projectDao.updateProject(
            project.copy(
                progress = progress,
                updatedAt = System.currentTimeMillis()
            )
        )
    }
}
