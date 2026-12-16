package com.nexus.app.ui.projects

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.nexus.core.result.NexusResult
import com.nexus.database.NexusDatabase
import com.nexus.database.entity.ProjectEntity
import com.nexus.database.entity.TaskEntity
import com.nexus.projects.ProjectRepository
import com.nexus.ui.theme.NexusCyan
import com.nexus.ui.theme.NexusSuccess
import kotlinx.coroutines.launch

@Composable
fun ProjectsScreen() {
    val context = LocalContext.current
    val db = remember { NexusDatabase.getInstance(context) }
    val repo = remember { ProjectRepository(db.projectDao()) }
    val scope = rememberCoroutineScope()

    val projectsState by repo.getActiveProjects().collectAsState(initial = NexusResult.Loading)
    var expandedProjectId by remember { mutableStateOf<Long?>(null) }
    var showCreateProject by remember { mutableStateOf(false) }
    var showCreateTaskFor by remember { mutableStateOf<Long?>(null) }
    var name by remember { mutableStateOf("") }
    var description by remember { mutableStateOf("") }
    var taskTitle by remember { mutableStateOf("") }

    Scaffold(
        floatingActionButton = {
            FloatingActionButton(
                onClick = { showCreateProject = true },
                containerColor = MaterialTheme.colorScheme.primary
            ) {
                Icon(Icons.Default.Add, contentDescription = "Neues Projekt")
            }
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(16.dp)
        ) {
            Text(
                text = "Project Manager",
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.primary
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "Projekte und Aufgaben – lokal",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(modifier = Modifier.height(16.dp))

            when (val state = projectsState) {
                is NexusResult.Loading -> Text("Lade Projekte…")
                is NexusResult.Error -> Text(state.message, color = MaterialTheme.colorScheme.error)
                is NexusResult.Success -> {
                    if (state.data.isEmpty()) {
                        Text(
                            "Noch keine Projekte.\nTippe auf + um das erste anzulegen.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            items(state.data, key = { it.id }) { project ->
                                ProjectCard(
                                    project = project,
                                    expanded = expandedProjectId == project.id,
                                    onToggle = {
                                        expandedProjectId =
                                            if (expandedProjectId == project.id) null else project.id
                                    },
                                    onAddTask = { showCreateTaskFor = project.id },
                                    repo = repo,
                                    scope = scope
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    // Create Project Dialog
    if (showCreateProject) {
        AlertDialog(
            onDismissRequest = { showCreateProject = false },
            title = { Text("Neues Projekt") },
            text = {
                Column {
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        label = { Text("Name") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    OutlinedTextField(
                        value = description,
                        onValueChange = { description = it },
                        label = { Text("Beschreibung (optional)") },
                        modifier = Modifier.fillMaxWidth(),
                        maxLines = 3
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    scope.launch {
                        if (name.isNotBlank()) {
                            repo.createProject(name.trim(), description.ifBlank { null })
                            name = ""; description = ""
                            showCreateProject = false
                        }
                    }
                }) { Text("Erstellen") }
            },
            dismissButton = {
                TextButton(onClick = { showCreateProject = false }) { Text("Abbrechen") }
            }
        )
    }

    // Create Task Dialog
    showCreateTaskFor?.let { projectId ->
        AlertDialog(
            onDismissRequest = { showCreateTaskFor = null },
            title = { Text("Neue Aufgabe") },
            text = {
                OutlinedTextField(
                    value = taskTitle,
                    onValueChange = { taskTitle = it },
                    label = { Text("Aufgabentitel") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    scope.launch {
                        if (taskTitle.isNotBlank()) {
                            repo.createTask(projectId, taskTitle.trim())
                            taskTitle = ""
                            showCreateTaskFor = null
                        }
                    }
                }) { Text("Hinzufügen") }
            },
            dismissButton = {
                TextButton(onClick = { showCreateTaskFor = null }) { Text("Abbrechen") }
            }
        )
    }
}

@Composable
private fun ProjectCard(
    project: ProjectEntity,
    expanded: Boolean,
    onToggle: () -> Unit,
    onAddTask: () -> Unit,
    repo: ProjectRepository,
    scope: kotlinx.coroutines.CoroutineScope
) {
    val tasksState by repo.getTasksForProject(project.id).collectAsState(initial = NexusResult.Loading)

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onToggle() },
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(project.name, style = MaterialTheme.typography.titleMedium)
                    project.description?.takeIf { it.isNotBlank() }?.let {
                        Text(
                            it.take(80),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Text(
                    "${(project.progress * 100).toInt()} %",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary
                )
            }
            Spacer(modifier = Modifier.height(6.dp))
            LinearProgressIndicator(
                progress = { project.progress.coerceIn(0f, 1f) },
                modifier = Modifier.fillMaxWidth().height(6.dp),
                color = NexusCyan
            )

            if (expanded) {
                Spacer(modifier = Modifier.height(12.dp))
                TextButton(onClick = onAddTask) {
                    Text("+ Aufgabe hinzufügen")
                }
                when (val ts = tasksState) {
                    is NexusResult.Success -> {
                        ts.data.forEach { task ->
                            TaskRow(task, repo, scope)
                        }
                        if (ts.data.isEmpty()) {
                            Text(
                                "Noch keine Aufgaben",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    is NexusResult.Loading -> Text("…")
                    is NexusResult.Error -> Text(ts.message, color = MaterialTheme.colorScheme.error)
                }
            }
        }
    }
}

@Composable
private fun TaskRow(
    task: TaskEntity,
    repo: ProjectRepository,
    scope: kotlinx.coroutines.CoroutineScope
) {
    val done = task.status == "done"
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconButton(onClick = {
            scope.launch {
                if (done) repo.reopenTask(task) else repo.completeTask(task)
            }
        }) {
            Icon(
                imageVector = if (done) Icons.Default.CheckCircle else Icons.Default.RadioButtonUnchecked,
                contentDescription = null,
                tint = if (done) NexusSuccess else MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Text(
            text = task.title,
            style = MaterialTheme.typography.bodyMedium,
            color = if (done) MaterialTheme.colorScheme.onSurfaceVariant
            else MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f)
        )
    }
}
