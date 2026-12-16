package com.nexus.localai.runtime

import android.app.ActivityManager
import android.content.Context
import com.nexus.core.result.NexusResult
import com.nexus.localai.LocalAiEngine
import com.nexus.localai.model.ModelDescriptor
import com.nexus.localai.model.ModelFileProvider
import com.nexus.localai.model.ModelRegistry
import com.nexus.localai.model.RamEstimator
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.Job

/** Verfügbarer Arbeitsspeicher des Geräts (nicht der theoretische). */
fun interface MemoryProbe {
    fun availableBytes(): Long
}

class ActivityManagerMemoryProbe(private val context: Context) : MemoryProbe {
    override fun availableBytes(): Long {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val info = ActivityManager.MemoryInfo()
        am.getMemoryInfo(info)
        return info.availMem
    }
}

data class EngineSettings(
    val contextTokens: Int = DEFAULT_CONTEXT,
    val threads: Int = DEFAULT_THREADS
) {
    /** Konservative Grenzen für ein Smartphone. */
    fun clamped() = EngineSettings(contextTokens.coerceIn(512, 8192), threads.coerceIn(1, 8))

    companion object {
        const val DEFAULT_CONTEXT = 2048
        const val DEFAULT_THREADS = 4
    }
}

sealed interface ActivationState {
    data object Idle : ActivationState
    data class Working(val modelId: String, val step: String, val progress: Float?) : ActivationState
    data class Failed(val modelId: String, val message: String) : ActivationState
}

/** Gemessene Werte der letzten Generierung (nichts davon wird geschätzt). */
data class GenerationStats(val tokens: Int, val millis: Long) {
    val tokensPerSecond: Double get() = if (millis > 0) tokens * 1000.0 / millis else 0.0
}

/**
 * Lokale Inferenz mit llama.cpp (GGUF) direkt in der App – kein Termux, kein HTTP-Server, keine Cloud.
 *
 * Aktivierung (Dateiauswahl ist noch keine Aktivierung): Prüfen → RAM-Abschätzung → Datei bereitstellen →
 * laden → Smoke-Test → erst dann „aktiv“. Beim Wechsel wird das alte Modell zuerst entladen; scheitert das neue,
 * wird das vorherige so weit möglich wiederhergestellt.
 */
class LlamaCppEngine(
    private val native: NativeLlama,
    private val registry: ModelRegistry,
    private val files: ModelFileProvider,
    private val memory: MemoryProbe,
    private val settings: () -> EngineSettings = { EngineSettings() },
    private val clock: () -> Long = { System.nanoTime() / 1_000_000 }
) : LocalAiEngine {

    private val lifecycle = Mutex()
    private val generationLock = Mutex()

    @Volatile private var handle: Long = 0L
    @Volatile private var loaded: LoadedModel? = null
    private var lastFailure: String? = null

    private data class LoadedModel(val descriptor: ModelDescriptor, val path: String, val contextTokens: Int, val threads: Int)

    private val _activation = MutableStateFlow<ActivationState>(ActivationState.Idle)
    val activation: StateFlow<ActivationState> = _activation.asStateFlow()

    private val _stats = MutableStateFlow<GenerationStats?>(null)
    val lastStats: StateFlow<GenerationStats?> = _stats.asStateFlow()

    override suspend fun status(): LocalAiEngine.EngineStatus {
        if (!native.isAvailable) {
            return LocalAiEngine.EngineStatus.NoBackend(native.unavailableReason ?: "Native Runtime nicht verfügbar")
        }
        val l = loaded
        if (handle != 0L && l != null) return LocalAiEngine.EngineStatus.Ready(info(l))
        lastFailure?.let { return LocalAiEngine.EngineStatus.Failed(it) }
        return LocalAiEngine.EngineStatus.NoModelLoaded
    }

    override suspend fun listAvailableModels(): NexusResult<List<LocalAiEngine.ModelInfo>> {
        val activeId = loaded?.descriptor?.id
        return NexusResult.success(
            registry.state.value.models.filter { it.isLoadable }.map { m ->
                LocalAiEngine.ModelInfo(m.id, m.displayName, m.sizeBytes, m.quantization, m.contextLength?.toInt(), m.id == activeId)
            }
        )
    }

    override suspend fun getLoadedModel(): NexusResult<LocalAiEngine.ModelInfo?> =
        NexusResult.success(loaded?.takeIf { handle != 0L }?.let { info(it) })

    override suspend fun loadModel(modelId: String): NexusResult<Unit> = lifecycle.withLock {
        withContext(Dispatchers.Default) { activate(modelId) }
    }

    override suspend fun unloadModel(): NexusResult<Unit> = lifecycle.withLock {
        withContext(Dispatchers.Default) { releaseCurrent() }
        _activation.value = ActivationState.Idle
        NexusResult.success(Unit)
    }

    /** Für onTrimMemory/Lifecycle: gibt das Modell frei, ohne die Auswahl zu verlieren. */
    suspend fun unloadForMemoryPressure() { unloadModel() }

    override suspend fun cancelGeneration() {
        val h = handle
        if (h != 0L) native.cancel(h)
    }

    override fun generate(request: LocalAiEngine.GenerationRequest): Flow<NexusResult<LocalAiEngine.GenerationChunk>> = channelFlow {
        val h = handle
        if (!native.isAvailable) {
            send(NexusResult.error("Lokale KI nicht verfügbar: ${native.unavailableReason}", code = "NO_BACKEND")); return@channelFlow
        }
        if (h == 0L) {
            send(NexusResult.error("Kein lokales Modell geladen.", code = "NO_MODEL")); return@channelFlow
        }
        if (!generationLock.tryLock()) {
            send(NexusResult.error("Es läuft bereits eine Generierung.", code = "BUSY")); return@channelFlow
        }
        val job = coroutineContext[Job]
        try {
            val prompt = native.formatChat(h, request.system, request.prompt) ?: plainPrompt(request)
            val text = StringBuilder()
            var emitted = 0
            val started = clock()
            val n = withContext(Dispatchers.Default) {
                native.generate(h, prompt, request.maxTokens.coerceIn(1, 4096), request.temperature, TokenSink { bytes ->
                    if (job?.isActive == false) return@TokenSink false
                    text.append(String(bytes, Charsets.UTF_8))
                    val stopAt = request.stopSequences.filter { it.isNotEmpty() }.map { text.indexOf(it) }.filter { it >= 0 }.minOrNull()
                    val upTo = stopAt ?: text.length
                    if (upTo > emitted) {
                        trySend(NexusResult.success(LocalAiEngine.GenerationChunk(text.substring(emitted, upTo), isFinal = false)))
                        emitted = upTo
                    }
                    stopAt == null
                })
            }
            val elapsed = clock() - started
            if (n < 0) {
                send(NexusResult.error(generationErrorText(n), code = "GENERATION_FAILED"))
            } else {
                _stats.value = GenerationStats(n, elapsed)
                send(NexusResult.success(LocalAiEngine.GenerationChunk("", isFinal = true, tokensGenerated = n)))
            }
        } finally {
            generationLock.unlock()
        }
    }

    // --- Aktivierung -------------------------------------------------------------------------------------------

    private suspend fun activate(modelId: String): NexusResult<Unit> {
        fun fail(msg: String, code: String): NexusResult<Unit> {
            _activation.value = ActivationState.Failed(modelId, msg)
            lastFailure = msg
            return NexusResult.error(msg, code = code)
        }
        if (!native.isAvailable) {
            return fail("Die native KI-Runtime ist in diesem Build nicht enthalten: ${native.unavailableReason}", "NO_BACKEND")
        }
        val model = registry.find(modelId) ?: return fail("Modell nicht gefunden – bitte Ordner neu scannen.", "NOT_FOUND")
        if (!model.isLoadable) return fail("Dieses Modell kann nicht aktiviert werden: ${model.statusDetail ?: model.status.name}", "NOT_LOADABLE")

        val cfg = settings().clamped()
        val ctx = model.contextLength?.toInt()?.let { minOf(cfg.contextTokens, it).coerceAtLeast(512) } ?: cfg.contextTokens

        // 4. RAM- und Gerätegrenzen
        _activation.value = ActivationState.Working(modelId, "Speicher prüfen", null)
        val estimate = RamEstimator.estimateBytes(model, ctx)
        val available = memory.availableBytes()
        if (available > 0 && estimate > available * 9 / 10) {
            return fail(
                "Das Modell ist für sicheres Laden zu groß: geschätzt ${estimate / MB} MB (grobe Schätzung), " +
                    "verfügbar ${available / MB} MB. Wähle ein kleineres Modell oder eine stärkere Quantisierung.",
                "TOO_LARGE"
            )
        }

        // 6. Datei bereitstellen (vor dem Entladen, damit ein Kopierfehler das aktive Modell nicht kostet)
        _activation.value = ActivationState.Working(modelId, "Datei bereitstellen", 0f)
        val prepared = when (val r = files.prepare(model) { done, total ->
            _activation.value = ActivationState.Working(modelId, "Datei kopieren", if (total > 0) done.toFloat() / total else null)
        }) {
            is NexusResult.Success -> r.data
            is NexusResult.Error -> return fail(r.message, r.code ?: "PREPARE_FAILED")
            NexusResult.Loading -> return fail("Bereitstellung nicht abgeschlossen.", "PREPARE_FAILED")
        }

        // 7. Altes Modell freigeben, neues laden
        val previous = loaded
        _activation.value = ActivationState.Working(modelId, "Modell laden", null)
        releaseCurrent()
        val newHandle = native.load(prepared.file.absolutePath, ctx, cfg.threads)
        if (newHandle == 0L) {
            val msg = "Laden fehlgeschlagen: ${native.lastError()}"
            restore(previous)
            return fail(msg + if (previous != null && handle != 0L) " Das vorherige Modell ist wieder aktiv." else "", "LOAD_FAILED")
        }

        // 9. Smoke-Test, erst danach „aktiv“
        _activation.value = ActivationState.Working(modelId, "Test", null)
        var produced = 0
        val smoke = native.generate(newHandle, SMOKE_PROMPT, 4, 0f, TokenSink { produced++; true })
        if (smoke < 0) {
            val msg = "Smoke-Test fehlgeschlagen: ${native.lastError()}"
            native.free(newHandle)
            restore(previous)
            return fail(msg, "SMOKE_FAILED")
        }

        handle = newHandle
        loaded = LoadedModel(model, prepared.file.absolutePath, ctx, cfg.threads)
        lastFailure = null
        registry.setActive(modelId)
        files.prune(setOf(modelId))
        _activation.value = ActivationState.Idle
        return NexusResult.success(Unit)
    }

    private fun restore(previous: LoadedModel?) {
        if (previous == null) return
        val h = native.load(previous.path, previous.contextTokens, previous.threads)
        if (h != 0L) {
            handle = h
            loaded = previous
        } else {
            registry.setActive(null)
        }
    }

    private fun releaseCurrent(): NexusResult<Unit> {
        val h = handle
        if (h != 0L) {
            native.cancel(h)
            native.free(h) // wartet nativ auf eine laufende Generierung
        }
        handle = 0L
        loaded = null
        return NexusResult.success(Unit)
    }

    private fun info(l: LoadedModel) = LocalAiEngine.ModelInfo(
        l.descriptor.id, l.descriptor.displayName, l.descriptor.sizeBytes, l.descriptor.quantization, l.contextTokens, true
    )

    private fun plainPrompt(r: LocalAiEngine.GenerationRequest): String =
        (r.system?.let { "$it\n\n" } ?: "") + "Nutzer: ${r.prompt}\nAssistent:"

    private fun generationErrorText(code: Int): String = when (code) {
        GenerationError.PROMPT_TOO_LONG -> "Die Anfrage ist länger als der Kontext des Modells."
        GenerationError.CONTEXT_FAILED -> "Zu wenig Speicher für die Generierung."
        else -> "Generierung fehlgeschlagen: ${native.lastError()}"
    }

    private companion object {
        const val MB = 1024L * 1024L
        const val SMOKE_PROMPT = "Hallo"
    }
}
