package com.nexus.localai

import com.nexus.localai.model.ModelScanner
import com.nexus.localai.model.ModelStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ModelScannerTest {

    private val scanner = ModelScanner()
    private fun scan(files: Map<String, ByteArray>) = scanner.scan(FakeSource(files))
    private fun byName(r: com.nexus.localai.model.ScanResult, name: String) = r.models.first { it.fileName == name }

    @Test fun empty_folder_gives_empty_list() {
        val r = scan(emptyMap())
        assertTrue(r.models.isEmpty()); assertFalse(r.permissionMissing)
    }

    @Test fun valid_gguf_is_compatible_with_real_metadata() {
        val m = byName(scan(mapOf("a.gguf" to GgufBuilder.model())), "a.gguf")
        assertEquals(ModelStatus.COMPATIBLE, m.status)
        assertEquals("llama", m.architecture); assertEquals("Q4_K_M", m.quantization); assertEquals(4096L, m.contextLength)
        assertEquals("Test-Modell", m.displayName)
    }

    @Test fun fake_gguf_extension_is_corrupt() {
        val m = byName(scan(mapOf("fake.gguf" to "Das ist nur Text, kein Modell, wirklich nicht.".toByteArray())), "fake.gguf")
        assertEquals(ModelStatus.CORRUPT, m.status)
    }

    @Test fun truncated_gguf_is_incomplete() {
        val full = GgufBuilder.model()
        val m = byName(scan(mapOf("cut.gguf" to full.copyOf(full.size - 10))), "cut.gguf")
        assertEquals(ModelStatus.INCOMPLETE, m.status)
    }

    @Test fun partial_download_is_incomplete_without_reading() {
        val m = byName(scan(mapOf("big.gguf.part" to ByteArray(10))), "big.gguf.part")
        assertEquals(ModelStatus.INCOMPLETE, m.status)
    }

    @Test fun other_formats_are_marked_unsupported() {
        val r = scan(mapOf("m.onnx" to ByteArray(4), "m.tflite" to ByteArray(4), "notes.txt" to ByteArray(4)))
        assertEquals(ModelStatus.UNSUPPORTED, byName(r, "m.onnx").status)
        assertEquals(ModelStatus.UNSUPPORTED, byName(r, "m.tflite").status)
        assertEquals(2, r.models.size) // .txt wird ignoriert
    }

    @Test fun split_model_is_unsupported() {
        val m = byName(scan(mapOf("big-00001-of-00003.gguf" to GgufBuilder.model())), "big-00001-of-00003.gguf")
        assertEquals(ModelStatus.UNSUPPORTED, m.status)
    }

    @Test fun unknown_architecture_needs_check_but_is_loadable() {
        val m = byName(scan(mapOf("n.gguf" to GgufBuilder.model(arch = "futuremodel"))), "n.gguf")
        assertEquals(ModelStatus.NEEDS_CHECK, m.status); assertTrue(m.isLoadable)
    }

    @Test fun clip_projector_is_unsupported() {
        val m = byName(scan(mapOf("mmproj-x.gguf" to GgufBuilder.model(arch = "clip"))), "mmproj-x.gguf")
        assertEquals(ModelStatus.UNSUPPORTED, m.status)
    }

    @Test fun subfolders_are_scanned_and_duplicates_marked() {
        val bytes = GgufBuilder.model()
        val r = scan(mapOf("a.gguf" to bytes, "sub/a.gguf" to bytes))
        assertEquals(2, r.models.size)
        assertEquals(1, r.models.count { it.duplicateOf != null })
    }

    @Test fun revoked_permission_is_reported() {
        val r = scanner.scan(FakeSource(mapOf("a.gguf" to GgufBuilder.model()), denied = true))
        assertTrue(r.permissionMissing); assertTrue(r.models.isEmpty())
    }

    @Test fun depth_is_limited() {
        val r = ModelScanner(maxDepth = 1).scan(FakeSource(mapOf("a/b/c/deep.gguf" to GgufBuilder.model())))
        assertTrue(r.models.isEmpty()); assertTrue(r.skippedEntries > 0)
    }

    @Test fun cancel_stops_the_scan() {
        val r = scanner.scan(FakeSource(mapOf("a.gguf" to GgufBuilder.model())), isCancelled = { true })
        assertTrue(r.models.isEmpty())
    }

    @Test fun progress_is_reported_per_checked_file() {
        val seen = ArrayList<String>()
        scanner.scan(FakeSource(mapOf("a.gguf" to GgufBuilder.model(), "b.gguf" to GgufBuilder.model(name = "B")))) { _, n -> seen.add(n) }
        assertEquals(listOf("a.gguf", "b.gguf"), seen)
    }

    @Test fun ids_change_when_the_file_changes() {
        val a = com.nexus.localai.model.ModelSource.Entry("u", "n", 10, 1, false)
        assertNotNull(ModelScanner.idFor(a))
        assertFalse(ModelScanner.idFor(a) == ModelScanner.idFor(a.copy(size = 11)))
        assertNull(null)
    }
}
