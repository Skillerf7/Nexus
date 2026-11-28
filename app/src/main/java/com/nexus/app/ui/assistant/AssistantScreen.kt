package com.nexus.app.ui.assistant

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.nexus.app.NexusApplication
import com.nexus.intelligence.agent.ExecutionListener
import com.nexus.intelligence.agent.PlanStep
import com.nexus.intelligence.agent.TurnRole
import com.nexus.ui.theme.NexusCyan
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

data class ChatMessage(
    val id: Long,
    val role: String, // "user" | "assistant"
    val content: String
)

private const val WELCOME =
    "NEXUS Assistant.\n\nSchreib „Hilfe“, dann zeige ich dir, was ich kann. " +
        "Ich arbeite regelbasiert; eine lokale KI ist noch nicht eingebunden."

@Composable
fun AssistantScreen() {
    val context = LocalContext.current
    val agent = remember { (context.applicationContext as NexusApplication).agent }
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()

    val messages = remember { mutableStateListOf<ChatMessage>() }
    var input by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("") }
    var job by remember { mutableStateOf<Job?>(null) }
    var nextId by remember { mutableStateOf(1L) }

    fun addMessage(role: String, text: String) {
        messages.add(ChatMessage(nextId, role, text))
        nextId += 1
    }

    // Gespeicherten Gesprächsverlauf laden
    LaunchedEffect(Unit) {
        if (messages.isEmpty()) {
            val history = agent.history()
            if (history.isEmpty()) {
                addMessage("assistant", WELCOME)
            } else {
                history.forEach { turn ->
                    addMessage(if (turn.role == TurnRole.USER) "user" else "assistant", turn.text)
                }
            }
        }
    }

    LaunchedEffect(messages.size) {
        if (messages.isNotEmpty()) listState.animateScrollToItem(messages.lastIndex)
    }

    val statusListener = remember {
        object : ExecutionListener {
            override suspend fun onStepStarted(step: PlanStep) {
                status = step.description
            }
        }
    }

    fun send() {
        val text = input.trim()
        if (text.isBlank() || busy) return
        input = ""
        addMessage("user", text)
        busy = true
        status = "Verarbeite…"
        job = scope.launch {
            try {
                val response = agent.handle(text, statusListener)
                addMessage("assistant", response.text)
            } catch (e: CancellationException) {
                addMessage("assistant", "Abgebrochen.")
                throw e
            } catch (e: Exception) {
                addMessage("assistant", "Unerwarteter Fehler: ${e.message ?: e.javaClass.simpleName}")
            } finally {
                busy = false
                status = ""
                job = null
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp)
    ) {
        Text(
            text = "Assistant",
            style = MaterialTheme.typography.headlineMedium,
            color = MaterialTheme.colorScheme.primary
        )
        Text(
            text = "Regelbasierter Agent • Lokale KI nicht verfügbar",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(modifier = Modifier.height(12.dp))

        LazyColumn(
            state = listState,
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(messages, key = { it.id }) { msg ->
                MessageBubble(msg)
            }
        }

        if (busy) {
            Spacer(modifier = Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = status,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f)
                )
                TextButton(onClick = { job?.cancel() }) { Text("Abbrechen") }
            }
        }

        Spacer(modifier = Modifier.height(8.dp))
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth()
        ) {
            OutlinedTextField(
                value = input,
                onValueChange = { input = it },
                modifier = Modifier.weight(1f),
                placeholder = { Text("Nachricht…") },
                singleLine = true,
                enabled = !busy
            )
            IconButton(onClick = { send() }, enabled = !busy && input.isNotBlank()) {
                Icon(
                    Icons.AutoMirrored.Filled.Send,
                    contentDescription = "Senden",
                    tint = NexusCyan
                )
            }
        }
    }
}

@Composable
private fun MessageBubble(msg: ChatMessage) {
    val isUser = msg.role == "user"
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = if (isUser) Arrangement.End else Arrangement.Start
    ) {
        Card(
            colors = CardDefaults.cardColors(
                containerColor = if (isUser)
                    MaterialTheme.colorScheme.primaryContainer
                else
                    MaterialTheme.colorScheme.surfaceVariant
            ),
            modifier = Modifier.fillMaxWidth(0.88f)
        ) {
            Text(
                text = msg.content,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(12.dp)
            )
        }
    }
}
