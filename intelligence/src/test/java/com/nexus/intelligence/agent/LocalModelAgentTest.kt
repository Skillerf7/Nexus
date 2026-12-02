package com.nexus.intelligence.agent

import com.nexus.core.result.NexusResult
import com.nexus.localai.LocalAiEngine
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

private class ScriptedAi(
    private val ready: Boolean,
    private val output: String,
    private val error: Boolean = false
) : LocalAiEngine {
    var calls = 0
    override suspend fun listAvailableModels() = NexusResult.success(emptyList<LocalAiEngine.ModelInfo>())
    override suspend fun loadModel(modelId: String) = NexusResult.success(Unit)
    override suspend fun unloadModel() = NexusResult.success(Unit)
    override suspend fun getLoadedModel() = NexusResult.success(
        if (ready) LocalAiEngine.ModelInfo("m", "Testmodell", 1, "Q4_K_M", 2048, true) else null
    )
    override fun generate(request: LocalAiEngine.GenerationRequest): Flow<NexusResult<LocalAiEngine.GenerationChunk>> = flow {
        calls++
        if (error) emit(NexusResult.error("kaputt")) else {
            emit(NexusResult.success(LocalAiEngine.GenerationChunk(output, isFinal = false)))
            emit(NexusResult.success(LocalAiEngine.GenerationChunk("", isFinal = true, tokensGenerated = 3)))
        }
    }
    override suspend fun cancelGeneration() = Unit
}

class LocalModelAgentTest {
    private val ctx = AgentContext()

    @Test fun valid_model_output_becomes_an_llm_intent() = runTest {
        val ai = ScriptedAi(true, "Hier: {\"intent\":\"weather.forecast\",\"params\":{\"location\":\"Hamm\",\"when\":\"morgen\",\"evil\":\"x\"}}")
        val intents = LocalModelIntentRecognizer(ai).recognize("wie wird das wetter morgen in Hamm", ctx)
        val i = intents.single()
        assertEquals("weather.forecast", i.name)
        assertEquals(IntentSource.LLM, i.source)
        assertEquals(mapOf("location" to "Hamm", "when" to "morgen"), i.params) // unbekannter Parameter verworfen
    }

    @Test fun write_intents_are_never_accepted_from_the_model() = runTest {
        val ai = ScriptedAi(true, "{\"intent\":\"notes.create\",\"params\":{\"text\":\"x\"}}")
        assertTrue(LocalModelIntentRecognizer(ai).recognize("mach mir bitte eine notiz", ctx).isEmpty())
    }

    @Test fun garbage_or_none_is_ignored() = runTest {
        assertTrue(LocalModelIntentRecognizer(ScriptedAi(true, "Keine Ahnung")).recognize("zeig mir bitte das wetter", ctx).isEmpty())
        assertTrue(LocalModelIntentRecognizer(ScriptedAi(true, "{\"intent\":\"none\"}")).recognize("zeig mir bitte das wetter", ctx).isEmpty())
        assertTrue(LocalModelIntentRecognizer(ScriptedAi(true, "{kaputt")).recognize("zeig mir bitte das wetter", ctx).isEmpty())
    }

    @Test fun without_ready_model_the_model_is_not_called() = runTest {
        val ai = ScriptedAi(false, "{\"intent\":\"device.battery\"}")
        assertTrue(LocalModelIntentRecognizer(ai).recognize("wie voll ist der akku gerade", ctx).isEmpty())
        assertEquals(0, ai.calls)
    }

    @Test fun smalltalk_never_goes_to_intent_selection() = runTest {
        val ai = ScriptedAi(true, "{\"intent\":\"device.info\"}")
        assertTrue(LocalModelIntentRecognizer(ai).recognize("wie heißt du eigentlich", ctx).isEmpty())
        assertTrue(LocalModelIntentRecognizer(ai).recognize("wie geht es dir heute", ctx).isEmpty())
        assertEquals(0, ai.calls)
    }

    @Test fun very_short_inputs_skip_the_model() = runTest {
        val ai = ScriptedAi(true, "{\"intent\":\"device.battery\"}")
        assertTrue(LocalModelIntentRecognizer(ai).recognize("Hamm", ctx).isEmpty())
        assertEquals(0, ai.calls)
    }

    @Test fun engine_error_gives_no_intent_instead_of_fake_text() = runTest {
        val ai = ScriptedAi(true, "", error = true)
        assertTrue(LocalModelIntentRecognizer(ai).recognize("wie voll ist der akku gerade", ctx).isEmpty())
    }

    @Test fun prompt_lists_only_catalog_intents() {
        val p = LocalModelIntentRecognizer(ScriptedAi(true, "")).prompt("Test")
        assertTrue(p.contains("device.battery"))
        assertFalse(p.contains("notes.create"))
        assertFalse(p.contains("projects.create"))
    }
}
