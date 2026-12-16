package com.nexus.app.ui.assistant

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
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
import androidx.compose.material.icons.filled.AttachFile
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.filled.VolumeOff
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.AlertDialog
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Button
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CompletableDeferred
import com.nexus.intelligence.agent.ToolActionSpec
import com.nexus.intelligence.agent.ConfirmationHandler
import com.nexus.intelligence.agent.ActionRisk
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
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.nexus.app.NexusApplication
import com.nexus.app.ui.clothing.ClothingEditDialog
import com.nexus.app.ui.clothing.Thumbnail
import com.nexus.core.result.NexusResult
import com.nexus.intelligence.agent.ExecutionListener
import com.nexus.intelligence.agent.PlanStep
import com.nexus.intelligence.agent.ToolCall
import com.nexus.intelligence.agent.ToolResult
import com.nexus.intelligence.agent.TurnRole
import com.nexus.lifecontext.clothing.ClothingCategory
import com.nexus.lifecontext.clothing.Trait
import com.nexus.ui.theme.NexusCyan
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import java.util.Locale

data class ChatMessage(
    val id: Long,
    val role: String, // "user" | "assistant"
    val content: String,
    val imagePath: String? = null
)

private const val WELCOME =
    "NEXUS Assistant.\n\nSchreib „Hilfe“, dann zeige ich dir, was ich kann. " +
        "Über die Büroklammer kannst du ein Foto anhängen – ich analysiere es lokal auf dem Gerät. " +
        "Ich arbeite regelbasiert; ein lokales Sprachmodell ist noch nicht eingebunden."

private const val WAVE_BARS = 24

data class PendingConfirmation(val title: String, val detail: String, val deferred: CompletableDeferred<Boolean>, val token: Long)

@Composable
fun AssistantScreen(autoListen: Boolean = false) {
    val context = LocalContext.current
    val app = remember { context.applicationContext as NexusApplication }
    val agent = app.agent
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()

    val messages = remember { mutableStateListOf<ChatMessage>() }
    var input by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var pendingConfirm by remember { mutableStateOf<PendingConfirmation?>(null) }
    val confirmToken = remember { java.util.concurrent.atomic.AtomicLong(0) }

    var status by remember { mutableStateOf("") }
    var job by remember { mutableStateOf<Job?>(null) }
    var nextId by remember { mutableStateOf(1L) }

    var listening by remember { mutableStateOf(false) }
    val levels = remember { mutableStateListOf<Float>() }
    var showMicInfo by remember { mutableStateOf(false) }

    var lastPhoto by remember { mutableStateOf<String?>(null) }
    var lastCategory by remember { mutableStateOf<String?>(null) }
    var showSaveDialog by remember { mutableStateOf(false) }

    val speakReplies by app.settings.speakReplies.collectAsState(initial = false)
    val live by app.liveActions.state.collectAsState()

    fun addMessage(role: String, text: String, imagePath: String? = null) {
        messages.add(ChatMessage(nextId, role, text, imagePath))
        nextId += 1
    }

    // ---- Sprachausgabe (nur wenn in den Einstellungen bzw. per Lautsprecher-Symbol eingeschaltet) ----
    val ttsHolder = remember { arrayOfNulls<TextToSpeech>(1) }
    DisposableEffect(Unit) {
        ttsHolder[0] = TextToSpeech(context) { st ->
            if (st == TextToSpeech.SUCCESS) ttsHolder[0]?.setLanguage(Locale.GERMAN)
        }
        onDispose {
            ttsHolder[0]?.stop()
            ttsHolder[0]?.shutdown()
            ttsHolder[0] = null
        }
    }
    fun speak(text: String) {
        if (speakReplies) ttsHolder[0]?.speak(text.take(1500), TextToSpeech.QUEUE_FLUSH, null, "nexus-reply")
    }

    // ---- Gespeicherten Verlauf laden, dann ggf. Wetterbegrüßung ----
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
            app.weatherBriefing.dueMessage()?.let {
                addMessage("assistant", it)
                speak(it)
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

    fun formatConfirmDetail(step: PlanStep, spec: ToolActionSpec): String {
        val p = step.call.params
        val lines = mutableListOf("Aktion: ${step.description}")
        listOf(
            "name" to "An", "phone" to "Nummer", "to" to "An", "subject" to "Betreff",
            "message" to "Nachricht", "body" to "Text", "title" to "Titel", "draftId" to "Entwurf"
        ).forEach { (k, label) ->
            p[k]?.takeIf { it.isNotBlank() }?.let { lines.add("$label: $it") }
        }
        if (step.call.tool == "whatsapp") {
            lines.add("")
            lines.add("Danach öffnet sich WhatsApp mit dem vorbereiteten Text. Das Senden tippst du dort selbst.")
        }
        return lines.joinToString("\n")
    }

    fun sendText(raw: String) {
        val text = raw.trim()
        if (text.isBlank() || busy) return
        pendingConfirm?.deferred?.complete(false)
        pendingConfirm = null
        input = ""
        addMessage("user", text)
        busy = true
        status = "Verarbeite…"
        job = scope.launch {
            try {
                val confirmation = ConfirmationHandler { step, spec ->
                    val deferred = CompletableDeferred<Boolean>()
                    val token = confirmToken.incrementAndGet()
                    val detail = formatConfirmDetail(step, spec)
                    withContext(Dispatchers.Main) {
                        pendingConfirm?.let { if (it.token != token) it.deferred.complete(false) }
                        pendingConfirm = PendingConfirmation(
                            title = when (spec.risk) {
                                ActionRisk.EXTERNAL_SEND -> "Nachricht bestätigen"
                                ActionRisk.DESTRUCTIVE -> "Zerstörende Aktion bestätigen"
                                else -> "Aktion bestätigen"
                            },
                            detail = detail, deferred = deferred, token = token
                        )
                        status = "Warte auf Bestätigung…"
                    }
                    try { deferred.await() } finally {
                        withContext(Dispatchers.Main) { if (pendingConfirm?.token == token) pendingConfirm = null }
                    }
                }
                val response = agent.handle(text, statusListener, confirmation)
                addMessage("assistant", response.text)
                speak(response.text)
            } catch (e: CancellationException) {
                pendingConfirm?.deferred?.complete(false); pendingConfirm = null
                addMessage("assistant", "Abgebrochen."); throw e
            } catch (e: Exception) {
                pendingConfirm?.deferred?.complete(false); pendingConfirm = null
                addMessage("assistant", "Unerwarteter Fehler: ${e.message ?: e.javaClass.simpleName}")
            } finally {
                busy = false; status = ""; job = null
            }
        }
    }

    // ---- Spracheingabe ----
    val recognizerHolder = remember { arrayOfNulls<SpeechRecognizer>(1) }
    fun stopListening() {
        recognizerHolder[0]?.cancel()
        recognizerHolder[0]?.destroy()
        recognizerHolder[0] = null
        listening = false
        levels.clear()
    }
    DisposableEffect(Unit) { onDispose { stopListening() } }

    fun startListening() {
        if (listening || busy) return
        if (!SpeechRecognizer.isRecognitionAvailable(context)) {
            addMessage("assistant", "Auf diesem Gerät ist kein Spracherkennungsdienst verfügbar.")
            return
        }
        val recognizer = SpeechRecognizer.createSpeechRecognizer(context)
        recognizerHolder[0] = recognizer
        recognizer.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) { listening = true }
            override fun onBeginningOfSpeech() = Unit
            override fun onRmsChanged(rmsdB: Float) {
                levels.add(((rmsdB + 2f) / 12f).coerceIn(0f, 1f))
                while (levels.size > WAVE_BARS) levels.removeAt(0)
            }
            override fun onBufferReceived(buffer: ByteArray?) = Unit
            override fun onEndOfSpeech() { listening = false }
            override fun onError(error: Int) {
                val reason = when (error) {
                    SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "Ich habe nichts verstanden."
                    SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT ->
                        "Die Spracherkennung braucht hier eine Netzwerkverbindung (Offline-Sprachpaket fehlt)."
                    SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Das Mikrofon ist nicht erlaubt."
                    else -> "Spracherkennung fehlgeschlagen (Fehlercode $error)."
                }
                stopListening()
                addMessage("assistant", reason)
            }
            override fun onResults(results: Bundle?) {
                val text = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
                stopListening()
                if (text.isNullOrBlank()) addMessage("assistant", "Ich habe nichts verstanden.") else sendText(text)
            }
            override fun onPartialResults(partialResults: Bundle?) {
                partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.let { input = it }
            }
            override fun onEvent(eventType: Int, params: Bundle?) = Unit
        })
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "de-DE")
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
        }
        listening = true
        recognizer.startListening(intent)
    }

    val startHolder = remember { arrayOf<() -> Unit>({}) }
    startHolder[0] = { startListening() }
    val micPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) startHolder[0]() else addMessage("assistant", "Das Mikrofon ist nicht erlaubt – Spracheingabe bleibt aus. Du kannst tippen.")
    }
    LaunchedEffect(autoListen) {
        // Vom Systemassistenten gestartet: nur zuhören, wenn die Berechtigung ohnehin schon erteilt ist.
        if (autoListen && app.permissions.microphoneGranted()) startHolder[0]()
    }

    // ---- Foto anhängen und lokal analysieren ----
    val photoPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri: Uri? ->
        if (uri == null || busy) return@rememberLauncherForActivityResult
        busy = true
        status = "Foto wird importiert…"
        job = scope.launch {
            try {
                when (val imported = app.imageStore.importFromUri(uri)) {
                    is NexusResult.Error -> addMessage("assistant", imported.message)
                    NexusResult.Loading -> Unit
                    is NexusResult.Success -> {
                        val path = imported.data
                        addMessage("user", "Foto zur Analyse angehängt.", path)
                        val response = agent.runTool(
                            userText = "Foto zur Analyse angehängt.",
                            call = ToolCall("vision", "analyze", mapOf("image" to path)),
                            description = "Foto lokal analysieren",
                            listener = statusListener
                        )
                        addMessage("assistant", response.text)
                        speak(response.text)
                        val ok = response.report?.outcomes?.firstOrNull()?.result as? ToolResult.Success
                        if (ok != null) {
                            lastPhoto = path
                            lastCategory = ok.data["category"]
                        }
                    }
                }
            } catch (e: CancellationException) {
                addMessage("assistant", "Abgebrochen.")
                throw e
            } finally {
                busy = false
                status = ""
                job = null
            }
        }
    }

    // Kopfzeile: tatsächlicher Zustand der lokalen KI statt fest eingetragenem Text
    val aiActivation by app.localAi.activation.collectAsState()
    val aiStats by app.localAi.lastStats.collectAsState()
    var aiLabel by remember { mutableStateOf("Lokale KI wird geprüft …") }
    LaunchedEffect(aiActivation, aiStats) {
        aiLabel = when (val st = app.localAi.status()) {
            is com.nexus.localai.LocalAiEngine.EngineStatus.Ready -> "Lokales Modell: ${st.model.name}"
            com.nexus.localai.LocalAiEngine.EngineStatus.NoModelLoaded -> "Kein Modell aktiv"
            is com.nexus.localai.LocalAiEngine.EngineStatus.NoBackend -> "Lokale KI nicht verfügbar"
            is com.nexus.localai.LocalAiEngine.EngineStatus.Failed -> "Modell-Fehler"
        }
    }

    // ---------------------------------------------------------------- Oberfläche
    Column(modifier = Modifier.fillMaxSize().padding(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Assistant", style = MaterialTheme.typography.headlineMedium, color = MaterialTheme.colorScheme.primary)
                Text(
                    "Regelbasierter Agent • $aiLabel • Bildanalyse lokal",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            IconButton(onClick = { scope.launch { app.settings.setSpeakReplies(!speakReplies) } }) {
                Icon(
                    if (speakReplies) Icons.Filled.VolumeUp else Icons.Filled.VolumeOff,
                    contentDescription = if (speakReplies) "Sprachausgabe aus" else "Sprachausgabe an"
                )
            }
        }
        Spacer(Modifier.height(8.dp))

        LazyColumn(state = listState, modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(messages, key = { it.id }) { msg -> MessageBubble(msg) }
        }

        if (live.active || live.errors.isNotEmpty() || live.completed.isNotEmpty()) {
            Spacer(Modifier.height(8.dp))
            LiveActionPanel(live, onCancel = { job?.cancel() }, onClear = { app.liveActions.clear() })
        }

        if (lastPhoto != null && !busy) {
            TextButton(onClick = { showSaveDialog = true }) { Text("Dieses Foto im Kleiderschrank speichern") }
        }

        if (busy) {
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                Spacer(Modifier.width(8.dp))
                Text(status, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
                TextButton(onClick = { job?.cancel() }) { Text("Abbrechen") }
            }
        }

        if (listening) {
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Ich höre zu…", style = MaterialTheme.typography.bodySmall, color = NexusCyan)
                Spacer(Modifier.width(8.dp))
                val barColor = NexusCyan
                Canvas(Modifier.weight(1f).height(36.dp)) {
                    val slot = size.width / WAVE_BARS
                    levels.forEachIndexed { i, level ->
                        val h = (level * size.height).coerceAtLeast(4f)
                        drawRoundRect(
                            color = barColor,
                            topLeft = Offset(i * slot + 2f, (size.height - h) / 2f),
                            size = Size(slot - 4f, h),
                            cornerRadius = CornerRadius(4f, 4f)
                        )
                    }
                }
                TextButton(onClick = { stopListening() }) { Text("Stopp") }
            }
        }

        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            IconButton(
                onClick = { photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                enabled = !busy
            ) { Icon(Icons.Filled.AttachFile, contentDescription = "Foto anhängen") }
            IconButton(
                onClick = {
                    when {
                        listening -> stopListening()
                        app.permissions.microphoneGranted() -> startListening()
                        else -> showMicInfo = true
                    }
                },
                enabled = !busy
            ) { Icon(if (listening) Icons.Filled.MicOff else Icons.Filled.Mic, contentDescription = "Spracheingabe") }
            OutlinedTextField(
                value = input,
                onValueChange = { input = it },
                modifier = Modifier.weight(1f),
                placeholder = { Text("Nachricht…") },
                singleLine = true,
                enabled = !busy
            )
            IconButton(onClick = { sendText(input) }, enabled = !busy && input.isNotBlank()) {
                Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "Senden", tint = NexusCyan)
            }
        }
    }

    // Bestätigungsdialog: ohne ihn bliebe der Agent bei „Warte auf Bestätigung…“ hängen
    pendingConfirm?.let { pc ->
        AlertDialog(
            onDismissRequest = { pc.deferred.complete(false) },
            title = { Text(pc.title) },
            text = { Text(pc.detail) },
            confirmButton = { TextButton(onClick = { pc.deferred.complete(true) }) { Text("Ja") } },
            dismissButton = { TextButton(onClick = { pc.deferred.complete(false) }) { Text("Nein") } }
        )
    }

    if (showMicInfo) {
        AlertDialog(
            onDismissRequest = { showMicInfo = false },
            title = { Text("Mikrofon erlauben?") },
            text = {
                Text(
                    "NEXUS hört nur zu, solange du das Mikrofon-Symbol aktiviert hast – nie im Hintergrund. " +
                        "Die Umwandlung in Text übernimmt der Android-Spracherkennungsdienst deines Geräts; " +
                        "je nach Gerät und Sprachpaket kann das über das Internet laufen. Tippen geht immer."
                )
            },
            confirmButton = {
                TextButton(onClick = { showMicInfo = false; micPermission.launch(Manifest.permission.RECORD_AUDIO) }) { Text("Erlauben") }
            },
            dismissButton = { TextButton(onClick = { showMicInfo = false }) { Text("Nicht jetzt") } }
        )
    }

    val photo = lastPhoto
    if (showSaveDialog && photo != null) {
        ClothingEditDialog(
            title = "Kleidungsstück speichern",
            initial = null,
            suggestedCategory = ClothingCategory.fromText(lastCategory),
            hint = "Die Kategorie ist nur ein Vorschlag aus der lokalen Erkennung. Wärme sowie Wind- und Wasserdichtigkeit gib bitte selbst an – aus einem Foto lässt sich das nicht bestimmen.",
            onDismiss = { showSaveDialog = false },
            onSave = { form ->
                showSaveDialog = false
                busy = true
                status = "Speichere Kleidungsstück…"
                job = scope.launch {
                    try {
                        val params = buildMap {
                            put("name", form.name)
                            put("category", form.category.name)
                            put("image", photo)
                            if (form.material.isNotBlank()) put("material", form.material)
                            if (form.warmth > 0) put("warmth", form.warmth.toString())
                            if (form.windproof != Trait.UNKNOWN) put("windproof", if (form.windproof == Trait.YES) "ja" else "nein")
                            if (form.waterproof != Trait.UNKNOWN) put("waterproof", if (form.waterproof == Trait.YES) "ja" else "nein")
                            if (form.notes.isNotBlank()) put("notes", form.notes)
                        }
                        val response = agent.runTool(
                            userText = "Kleidungsstück „${form.name}“ speichern",
                            call = ToolCall("clothing", "add", params),
                            description = "Kleidungsstück speichern",
                            listener = statusListener
                        )
                        addMessage("assistant", response.text)
                        if (response.report?.outcomes?.firstOrNull()?.result is ToolResult.Success) lastPhoto = null
                    } catch (e: CancellationException) {
                        addMessage("assistant", "Abgebrochen.")
                        throw e
                    } finally {
                        busy = false
                        status = ""
                        job = null
                    }
                }
            }
        )
    }
}

@Composable
private fun LiveActionPanel(
    state: com.nexus.browser.LiveActionState,
    onCancel: () -> Unit,
    onClear: () -> Unit
) {
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant), modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                if (state.title.isNotBlank()) state.title else "Aktion",
                style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary
            )
            if (state.currentAction.isNotBlank()) Text("Jetzt: ${state.currentAction}", style = MaterialTheme.typography.bodySmall)
            if (state.nextStep.isNotBlank()) Text("Als Nächstes: ${state.nextStep}", style = MaterialTheme.typography.bodySmall)
            if (state.browserStatus.isNotBlank()) Text("Browser: ${state.browserStatus}", style = MaterialTheme.typography.bodySmall)
            if (state.currentSource.isNotBlank()) Text("Quelle: ${state.currentSource}", style = MaterialTheme.typography.bodySmall)
            state.completed.takeLast(5).forEach { Text("✓ $it", style = MaterialTheme.typography.bodySmall) }
            state.errors.takeLast(3).forEach { Text("⚠ $it", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error) }
            Row {
                if (state.active) TextButton(onClick = onCancel) { Text("Abbrechen") }
                else TextButton(onClick = onClear) { Text("Ausblenden") }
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
                containerColor = if (isUser) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant
            ),
            modifier = Modifier.fillMaxWidth(0.88f)
        ) {
            Column(Modifier.padding(12.dp)) {
                if (msg.imagePath != null) {
                    Thumbnail(msg.imagePath, size = 120)
                    Spacer(Modifier.height(6.dp))
                }
                Text(text = msg.content, style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}
