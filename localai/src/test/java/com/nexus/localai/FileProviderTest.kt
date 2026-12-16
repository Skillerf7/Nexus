package com.nexus.localai

import com.nexus.core.result.NexusResult
import com.nexus.localai.model.AppStorageModelFileProvider
import com.nexus.localai.model.ModelDescriptor
import com.nexus.localai.model.ModelStatus
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream

class FileProviderTest {
    @get:Rule val tmp = TemporaryFolder()

    private val bytes = GgufBuilder.model()
    private fun descriptor(size: Long = bytes.size.toLong()) = ModelDescriptor(
        id = "abc", fileName = "a.gguf", uri = "content://x", sizeBytes = size, lastModified = 1,
        format = "GGUF", status = ModelStatus.COMPATIBLE, statusDetail = null
    )

    private fun provider(free: Long = Long.MAX_VALUE, data: ByteArray? = bytes) =
        AppStorageModelFileProvider(tmp.newFolder("models"), { data?.let { ByteArrayInputStream(it) } }, { free })

    @Test fun copies_verifies_and_reports_progress() = runTest {
        val seen = ArrayList<Long>()
        val r = provider().prepare(descriptor()) { done, _ -> seen.add(done) }
        val prepared = (r as NexusResult.Success).data
        assertEquals(bytes.size.toLong(), prepared.file.length())
        assertNotNull(prepared.sha256); assertFalse(prepared.fromCache)
        assertEquals(bytes.size.toLong(), seen.last())
    }

    @Test fun second_call_uses_the_cached_copy() = runTest {
        val p = provider()
        p.prepare(descriptor())
        val again = (p.prepare(descriptor()) as NexusResult.Success).data
        assertTrue(again.fromCache)
    }

    @Test fun not_enough_space_is_reported_before_copying() = runTest {
        val r = provider(free = 10).prepare(descriptor())
        assertTrue(r is NexusResult.Error && r.code == "NO_SPACE")
    }

    @Test fun changed_source_size_is_detected() = runTest {
        val r = provider().prepare(descriptor(size = bytes.size + 100L))
        assertTrue(r is NexusResult.Error && r.code == "SIZE_MISMATCH")
    }

    @Test fun unreadable_source_is_reported() = runTest {
        val r = provider(data = null).prepare(descriptor())
        assertTrue(r is NexusResult.Error && r.code == "OPEN_FAILED")
    }

    @Test fun invalid_content_is_not_kept() = runTest {
        val junk = ByteArray(bytes.size) { 7 }
        val r = provider(data = junk).prepare(descriptor())
        assertTrue(r is NexusResult.Error && r.code == "INVALID_COPY")
    }

    @Test fun prune_removes_other_copies_only() = runTest {
        val p = provider()
        val file = (p.prepare(descriptor()) as NexusResult.Success).data.file
        p.prune(setOf("other"))
        assertFalse(file.exists())
    }
}
