package com.nexus.localai

import com.nexus.localai.model.ModelRegistry
import com.nexus.localai.model.ModelStatus
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ModelRegistryTest {

    private val files = mapOf("a.gguf" to GgufBuilder.model(), "b.gguf" to GgufBuilder.model(name = "B"))

    private fun registry(scope: TestScope, store: MemoryStore, source: () -> FakeSource? = { FakeSource(files) }) =
        ModelRegistry(
            store, { source() }, io = StandardTestDispatcher(scope.testScheduler), scope = scope, clock = { 42L }
        )

    @Test fun no_folder_means_empty_state() = runTest {
        val r = registry(this, MemoryStore())
        assertNull(r.state.value.folderUri); assertTrue(r.state.value.models.isEmpty())
        r.rescan() // ohne Ordner: kein Effekt
        advanceUntilIdle()
        assertFalse(r.state.value.scanning)
    }

    @Test fun choosing_a_folder_scans_it() = runTest {
        val r = registry(this, MemoryStore())
        r.setFolder("content://tree/KI")
        advanceUntilIdle()
        assertEquals(2, r.state.value.models.size)
        assertEquals(42L, r.state.value.lastScanAt)
        assertFalse(r.state.value.scanning)
    }

    @Test fun state_survives_restart() = runTest {
        val store = MemoryStore()
        val first = registry(this, store)
        first.setFolder("content://tree/KI"); advanceUntilIdle()
        first.setActive(first.state.value.models.first().id)
        val second = registry(this, store) { null } // neue Instanz, Quelle (noch) nicht gefragt
        assertEquals("content://tree/KI", second.state.value.folderUri)
        assertEquals(2, second.state.value.models.size)
        assertEquals(first.state.value.activeModelId, second.state.value.activeModelId)
    }

    @Test fun revoked_permission_is_detected_and_old_list_is_kept() = runTest {
        val store = MemoryStore()
        val first = registry(this, store)
        first.setFolder("content://tree/KI"); advanceUntilIdle()
        val second = registry(this, store) { null }
        second.rescan(); advanceUntilIdle()
        assertTrue(second.state.value.permissionMissing)
        assertEquals(2, second.state.value.models.size)
    }

    @Test fun removing_an_entry_hides_it_but_does_not_touch_files() = runTest {
        val r = registry(this, MemoryStore())
        r.setFolder("content://tree/KI"); advanceUntilIdle()
        val id = r.state.value.models.first().id
        r.removeEntry(id)
        assertEquals(1, r.state.value.models.size)
        assertEquals(1, r.state.value.hiddenCount)
        r.rescan(); advanceUntilIdle()
        assertEquals(1, r.state.value.models.size) // bleibt ausgeblendet
        r.rescan(showHidden = true); advanceUntilIdle()
        assertEquals(2, r.state.value.models.size)
    }

    @Test fun clearing_the_folder_forgets_the_list() = runTest {
        val r = registry(this, MemoryStore())
        r.setFolder("content://tree/KI"); advanceUntilIdle()
        r.clearFolder()
        assertNull(r.state.value.folderUri); assertTrue(r.state.value.models.isEmpty())
    }

    @Test fun autoload_defaults_to_off() = runTest {
        val r = registry(this, MemoryStore())
        assertFalse(r.state.value.autoload)
        r.setAutoload(true)
        assertTrue(r.state.value.autoload)
    }

    @Test fun descriptors_survive_json_roundtrip() = runTest {
        val store = MemoryStore()
        val r = registry(this, store)
        r.setFolder("content://tree/KI"); advanceUntilIdle()
        val again = registry(this, store).state.value.models
        assertEquals(r.state.value.models, again)
        assertTrue(again.all { it.status == ModelStatus.COMPATIBLE })
    }
}
