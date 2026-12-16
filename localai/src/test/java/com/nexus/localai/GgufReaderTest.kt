package com.nexus.localai

import com.nexus.localai.gguf.GgufFormatException
import com.nexus.localai.gguf.GgufReader
import com.nexus.localai.gguf.GgufTruncatedException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream

class GgufReaderTest {

    private fun read(bytes: ByteArray, size: Long? = bytes.size.toLong()) = GgufReader.read(ByteArrayInputStream(bytes), size)

    @Test fun valid_header_yields_metadata() {
        val info = read(GgufBuilder.model())
        assertEquals("llama", info.architecture)
        assertEquals("Test-Modell", info.name)
        assertEquals("1B", info.sizeLabel)
        assertEquals("Q4_K_M", info.quantization)
        assertEquals(4096L, info.contextLength)
        assertEquals(2L, info.blockCount)
        assertEquals(64L, info.embeddingLength)
        assertEquals(4L, info.headCount)
        assertEquals(2L, info.headCountKv)
        assertTrue(info.hasChatTemplate)
        assertEquals(1L, info.tensorCount)
    }

    @Test fun missing_values_stay_null_instead_of_being_guessed() {
        val bytes = GgufBuilder().string("general.architecture", "llama").tensorF32("w", 8).build()
        val info = read(bytes)
        assertNull(info.name)
        assertNull(info.quantization)
        assertNull(info.contextLength)
    }

    @Test fun unknown_file_type_code_has_no_quantization_name() {
        assertNull(read(GgufBuilder.model(fileType = 99)).quantization)
    }

    @Test(expected = GgufFormatException::class) fun wrong_magic_is_rejected() {
        read("NOTGGUF-this-is-not-a-model-file-at-all".toByteArray())
    }

    @Test(expected = GgufTruncatedException::class) fun file_cut_inside_header_is_truncated() {
        val full = GgufBuilder.model()
        read(full.copyOf(40), 40L)
    }

    @Test(expected = GgufTruncatedException::class) fun missing_tensor_data_is_detected_by_size_check() {
        val full = GgufBuilder.model()
        val cut = full.copyOf(full.size - 10)
        read(cut, cut.size.toLong())
    }

    @Test fun without_size_check_a_complete_header_is_accepted() {
        val full = GgufBuilder.model()
        read(full.copyOf(full.size - 10), null)
    }

    @Test(expected = GgufTruncatedException::class) fun empty_file_is_truncated() {
        read(ByteArray(0), 0L)
    }
}
