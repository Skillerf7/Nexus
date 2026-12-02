package com.nexus.localai

import com.nexus.core.result.NexusResult
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow

/**
 * Abstraktion der lokalen KI-Engine.
 * Konkrete Implementierungen (llama.cpp, LiteRT, …) kommen in Phase 4
 * nach realem Hardware-Test auf dem Galaxy S22+.
 *
 * Wichtig: Keine Cloud-Fallback-Logik. Wenn kein Modell geladen ist,
 * muss der Aufrufer das klar kommunizieren.
 */
interface LocalAiEngine {

    data class ModelInfo(
        val id: String,
        val name: String,
        val sizeBytes: Long,
        val quantization: String?,
        val contextLength: Int?,
        val isLoaded: Boolean
    )

    data class GenerationRequest(
        val prompt: String,
        val maxTokens: Int = 512,
        val temperature: Float = 0.7f,
        val stopSequences: List<String> = emptyList(),
        /** Optionale Systemanweisung; wird über das Chat-Template des Modells eingebaut. */
        val system: String? = null
    )

    data class GenerationChunk(
        val text: String,
        val isFinal: Boolean,
        val tokensGenerated: Int? = null
    )

    /**
     * Zustand der Engine – damit der Agent Core ehrlich melden kann, ob lokale KI nutzbar ist.
     * Die Reihenfolge der Zustände ist: kein Backend -> kein Modell geladen -> bereit.
     */
    sealed interface EngineStatus {
        /** Es ist kein KI-Backend (llama.cpp, LiteRT, ...) eingebunden. */
        data class NoBackend(val reason: String) : EngineStatus

        /** Backend vorhanden, aber kein Modell geladen. */
        data object NoModelLoaded : EngineStatus

        /** Ein Modell ist geladen und kann Text erzeugen. */
        data class Ready(val model: ModelInfo) : EngineStatus

        /** Backend meldet einen Fehler. */
        data class Failed(val reason: String) : EngineStatus
    }

    /** Liste der lokal verfügbaren Modelle */
    suspend fun listAvailableModels(): NexusResult<List<ModelInfo>>

    /** Modell laden (kann fehlschlagen bei unzureichendem RAM) */
    suspend fun loadModel(modelId: String): NexusResult<Unit>

    /** Aktuell geladenes Modell entladen */
    suspend fun unloadModel(): NexusResult<Unit>

    /** Status des aktuell geladenen Modells */
    suspend fun getLoadedModel(): NexusResult<ModelInfo?>

    /**
     * Streaming-Generierung.
     * Gibt einen Flow von Chunks zurück. Bei Fehler wird der Flow mit Exception beendet
     * oder ein Error-Result vorher zurückgegeben.
     */
    fun generate(request: GenerationRequest): Flow<NexusResult<GenerationChunk>>

    /** Laufende Generierung abbrechen */
    suspend fun cancelGeneration()

    /**
     * Aktueller Engine-Status. Die Standardimplementierung leitet ihn aus [getLoadedModel] ab;
     * Backends dürfen sie überschreiben (NoOp tut das, um "kein Backend" klar zu melden).
     */
    suspend fun status(): EngineStatus = when (val loaded = getLoadedModel()) {
        is NexusResult.Success -> {
            val model = loaded.data
            if (model != null && model.isLoaded) EngineStatus.Ready(model) else EngineStatus.NoModelLoaded
        }
        is NexusResult.Error -> EngineStatus.Failed(loaded.message)
        NexusResult.Loading -> EngineStatus.Failed("Status wird noch ermittelt")
    }
}

/**
 * Dummy-/Null-Implementierung, die klar signalisiert, dass noch kein echtes Backend
 * angebunden ist. Verhindert Fake-KI.
 */
class NoOpLocalAiEngine : LocalAiEngine {
    override suspend fun listAvailableModels(): NexusResult<List<LocalAiEngine.ModelInfo>> =
        NexusResult.success(emptyList())

    override suspend fun loadModel(modelId: String): NexusResult<Unit> =
        NexusResult.error("Kein lokales KI-Backend installiert. Phase 4 ausstehend.")

    override suspend fun unloadModel(): NexusResult<Unit> = NexusResult.success(Unit)

    override suspend fun getLoadedModel(): NexusResult<LocalAiEngine.ModelInfo?> =
        NexusResult.success(null)

    override fun generate(
        request: LocalAiEngine.GenerationRequest
    ): Flow<NexusResult<LocalAiEngine.GenerationChunk>> = flow {
        emit(NexusResult.error("Lokale KI noch nicht verfügbar (Phase 4)"))
    }

    override suspend fun cancelGeneration() = Unit

    override suspend fun status(): LocalAiEngine.EngineStatus =
        LocalAiEngine.EngineStatus.NoBackend("Kein lokales KI-Backend installiert (Phase 4 ausstehend)")
}
