package com.nexus.localai

import com.nexus.core.result.NexusResult
import com.nexus.localai.LocalAiEngine.EngineStatus
import com.nexus.localai.model.AppStorageModelFileProvider
import com.nexus.localai.model.ModelRegistry
import com.nexus.localai.runtime.GenerationError
import com.nexus.localai.runtime.LlamaCppEngine
import com.nexus.localai.runtime.MemoryProbe
import com.nexus.localai.runtime.NativeLlama
import com.nexus.localai.runtime.TokenSink
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream

/** Skript-Fake der nativen Runtime: es wird nichts „erfunden“, nur vorgegebene Teile ausgegeben. */
private class FakeNative(
    override var isAvailable: Boolean = true,
    var loadFails: Boolean = false,
    var smokeFails: Boolean = false,
    var pieces: List<String> = listOf("Hal", "lo ", "Welt", "!")
) : NativeLlama {
    override val unavailableReason: String? get() = if (isAvailable) null else "nicht gebaut"
    var nextHandle = 1L
    val live = HashSet<Long>()
    val loads = ArrayList<String>()
    var failNextLoad = false
    override fun load(path: String, contextTokens: Int, threads: Int): Long {
        loads.add(path)
        if (loadFails || failNextLoad) { failNextLoad = false; return 0 }
        return nextHandle++.also { live.add(it) }
    }
    override fun lastError() = "fehler"
    override fun free(handle: Long) { live.remove(handle) }
    override fun cancel(handle: Long) = Unit
    override fun generate(handle: Long, prompt: String, maxTokens: Int, temperature: Float, sink: TokenSink): Int {
        if (smokeFails && prompt == "Hallo") return GenerationError.FAILED
        var n = 0
        for (p in pieces) { n++; if (!sink.onToken(p.toByteArray())) break }
        return n
    }
    override fun formatChat(handle: Long, system: String?, user: String): String? = "<u>$user</u>"
    override fun systemInfo() = "fake"
}

@OptIn(ExperimentalCoroutinesApi::class)
class LlamaCppEngineTest {
    @get:Rule val tmp = TemporaryFolder()

    private class Env(val scope: TestScope, val native: FakeNative, val registry: ModelRegistry, val engine: LlamaCppEngine)

    private fun env(scope: TestScope, native: FakeNative = FakeNative(), availableMb: Long = 8000, files: Map<String, ByteArray>): Env {
        val src = FakeSource(files)
        val registry = ModelRegistry(
            MemoryStore(), { src }, io = StandardTestDispatcher(scope.testScheduler), scope = scope
        )
        val provider = AppStorageModelFileProvider(tmp.newFolder(), { id -> files[id]?.let { ByteArrayInputStream(it) } }, { Long.MAX_VALUE })
        val engine = LlamaCppEngine(native, registry, provider, MemoryProbe { availableMb * 1024 * 1024 })
        return Env(scope, native, registry, engine)
    }

    private suspend fun Env.scanned(): List<String> {
        registry.setFolder("content://tree"); scope.advanceUntilIdle()
        return registry.state.value.models.map { it.id }
    }

    private val one = mapOf("a.gguf" to GgufBuilder.model())
    private val two = mapOf("a.gguf" to GgufBuilder.model(name = "A"), "b.gguf" to GgufBuilder.model(name = "B"))

    @Test fun without_native_runtime_status_is_no_backend_and_load_is_an_honest_error() = runTest {
        val e = env(this, FakeNative(isAvailable = false), files = one)
        val ids = e.scanned()
        assertTrue(e.engine.status() is EngineStatus.NoBackend)
        assertTrue(e.engine.loadModel(ids.first()) is NexusResult.Error)
    }

    @Test fun no_model_loaded_initially() = runTest {
        val e = env(this, files = one)
        assertTrue(e.engine.status() is EngineStatus.NoModelLoaded)
    }

    @Test fun successful_activation_marks_model_active_only_after_smoke_test() = runTest {
        val e = env(this, files = one)
        val id = e.scanned().first()
        assertTrue(e.engine.loadModel(id) is NexusResult.Success)
        val st = e.engine.status()
        assertTrue(st is EngineStatus.Ready)
        assertEquals(id, e.registry.state.value.activeModelId)
    }

    @Test fun failed_smoke_test_does_not_activate() = runTest {
        val e = env(this, FakeNative(smokeFails = true), files = one)
        val id = e.scanned().first()
        assertTrue(e.engine.loadModel(id) is NexusResult.Error)
        assertFalse(e.engine.status() is EngineStatus.Ready)
        assertTrue(e.native.live.isEmpty()) // Handle wurde freigegeben
    }

    @Test fun load_failure_is_reported() = runTest {
        val e = env(this, FakeNative(loadFails = true), files = one)
        val id = e.scanned().first()
        val r = e.engine.loadModel(id)
        assertTrue(r is NexusResult.Error && r.code == "LOAD_FAILED")
    }

    @Test fun model_too_large_for_available_ram_is_refused() = runTest {
        val e = env(this, availableMb = 1, files = one) // 300 MB Overhead allein übersteigen 90 % von 1 MB
        val id = e.scanned().first()
        val r = e.engine.loadModel(id)
        assertTrue(r is NexusResult.Error && r.code == "TOO_LARGE")
        assertTrue(e.native.loads.isEmpty())
    }

    @Test fun switching_models_frees_the_old_one() = runTest {
        val e = env(this, files = two)
        val ids = e.scanned()
        e.engine.loadModel(ids[0]); e.engine.loadModel(ids[1])
        assertEquals(1, e.native.live.size)
        assertEquals(ids[1], e.registry.state.value.activeModelId)
    }

    @Test fun failed_switch_restores_previous_model() = runTest {
        val e = env(this, files = two)
        val ids = e.scanned()
        e.engine.loadModel(ids[0])
        e.native.failNextLoad = true
        val r = e.engine.loadModel(ids[1])
        assertTrue(r is NexusResult.Error)
        assertTrue(e.engine.status() is EngineStatus.Ready) // vorheriges Modell wieder da
        assertEquals(1, e.native.live.size)
    }

    @Test fun unload_releases_native_resources() = runTest {
        val e = env(this, files = one)
        e.engine.loadModel(e.scanned().first())
        e.engine.unloadModel()
        assertTrue(e.native.live.isEmpty())
        assertTrue(e.engine.status() is EngineStatus.NoModelLoaded)
    }

    @Test fun generate_streams_chunks_then_final_with_token_count() = runTest {
        val e = env(this, files = one)
        e.engine.loadModel(e.scanned().first())
        val out = e.engine.generate(LocalAiEngine.GenerationRequest("Hi")).toList()
        val text = out.filterIsInstance<NexusResult.Success<LocalAiEngine.GenerationChunk>>().joinToString("") { it.data.text }
        assertEquals("Hallo Welt!", text)
        val last = (out.last() as NexusResult.Success).data
        assertTrue(last.isFinal); assertEquals(4, last.tokensGenerated)
        assertEquals(4, e.engine.lastStats.value?.tokens)
    }

    @Test fun stop_sequence_cuts_the_output() = runTest {
        val e = env(this, files = one)
        e.engine.loadModel(e.scanned().first())
        val out = e.engine.generate(LocalAiEngine.GenerationRequest("Hi", stopSequences = listOf("Welt"))).toList()
        val text = out.filterIsInstance<NexusResult.Success<LocalAiEngine.GenerationChunk>>().joinToString("") { it.data.text }
        assertEquals("Hallo ", text)
    }

    @Test fun generate_without_model_returns_error_not_fake_text() = runTest {
        val e = env(this, files = one)
        val out = e.engine.generate(LocalAiEngine.GenerationRequest("Hi")).toList()
        assertTrue(out.single() is NexusResult.Error)
    }

    @Test fun only_loadable_models_are_listed() = runTest {
        val e = env(this, files = one + ("junk.gguf" to ByteArray(100)))
        e.scanned()
        val list = (e.engine.listAvailableModels() as NexusResult.Success).data
        assertEquals(1, list.size)
    }
}
