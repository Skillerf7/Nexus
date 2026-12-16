package com.nexus.app.background
import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.nexus.app.notifications.NexusNotifier
import com.nexus.database.NexusDatabase
import com.nexus.projects.ProjectRepository

class DueTaskWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result = try {
        val due = ProjectRepository(NexusDatabase.getInstance(applicationContext).projectDao()).dueTasksUntil(System.currentTimeMillis())
        if (due.isNotEmpty()) NexusNotifier(applicationContext).notifyTask(2001, "${due.size} fällige Aufgabe(n)", due.take(5).joinToString(", ") { it.title })
        Result.success()
    } catch (_: Exception) { Result.retry() }
}
