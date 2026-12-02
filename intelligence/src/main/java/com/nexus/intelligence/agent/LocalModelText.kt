package com.nexus.intelligence.agent

import com.nexus.core.result.NexusResult
import com.nexus.localai.LocalAiEngine
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withTimeoutOrNull

/** Sammelt die Ausgabe der lokalen KI als Text. null bei Fehler, Zeitüberschreitung oder leerer Ausgabe – nie erfundener Text. */
internal object LocalModelText {
    suspend fun collect(engine: LocalAiEngine, request: LocalAiEngine.GenerationRequest, timeoutMs: Long): String? {
        val out = StringBuilder()
        var failed = false
        return try {
            val finished = withTimeoutOrNull(timeoutMs) {
                engine.generate(request).collect { chunk ->
                    when (chunk) {
                        is NexusResult.Success -> out.append(chunk.data.text)
                        is NexusResult.Error -> failed = true
                        NexusResult.Loading -> Unit
                    }
                }
                true
            }
            if (finished == null) engine.cancelGeneration()
            if (finished == null || failed || out.isBlank()) null else out.toString().trim()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            null
        }
    }
}
