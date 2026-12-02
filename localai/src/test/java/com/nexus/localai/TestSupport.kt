package com.nexus.localai

import com.nexus.localai.model.KeyValueStore
import com.nexus.localai.model.ModelSource
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream

/** Baut minimale, gültige GGUF-Dateien für Tests. */
class GgufBuilder {
    private val kv = ByteArrayOutputStream()
    private var kvCount = 0
    private val tensors = ByteArrayOutputStream()
    private var tensorCount = 0
    private var dataBytes = 0

    private fun ByteArrayOutputStream.u32(v: Long) { for (i in 0 until 4) write(((v shr (8 * i)) and 0xFF).toInt()) }
    private fun ByteArrayOutputStream.u64(v: Long) { for (i in 0 until 8) write(((v shr (8 * i)) and 0xFF).toInt()) }
    private fun ByteArrayOutputStream.str(s: String) { val b = s.toByteArray(); u64(b.size.toLong()); write(b) }

    fun string(key: String, v: String) = apply { kv.str(key); kv.u32(8); kv.str(v); kvCount++ }
    fun u32(key: String, v: Long) = apply { kv.str(key); kv.u32(4); kv.u32(v); kvCount++ }
    fun stringArray(key: String, vs: List<String>) = apply {
        kv.str(key); kv.u32(9); kv.u32(8); kv.u64(vs.size.toLong()); vs.forEach { kv.str(it) }; kvCount++
    }
    /** F32-Tensor mit [elements] Elementen. */
    fun tensorF32(name: String, elements: Int) = apply {
        tensors.str(name); tensors.u32(1); tensors.u64(elements.toLong()); tensors.u32(0); tensors.u64(dataBytes.toLong())
        dataBytes += elements * 4
        tensorCount++
    }

    fun build(): ByteArray {
        val head = ByteArrayOutputStream()
        head.write("GGUF".toByteArray()); head.u32(3); head.u64(tensorCount.toLong()); head.u64(kvCount.toLong())
        head.write(kv.toByteArray()); head.write(tensors.toByteArray())
        val pad = (32 - head.size() % 32) % 32
        head.write(ByteArray(pad))
        head.write(ByteArray(dataBytes))
        return head.toByteArray()
    }

    companion object {
        fun model(arch: String = "llama", name: String? = "Test-Modell", fileType: Long = 15): ByteArray =
            GgufBuilder()
                .string("general.architecture", arch)
                .apply { if (name != null) string("general.name", name) }
                .string("general.size_label", "1B")
                .u32("general.file_type", fileType)
                .u32("$arch.context_length", 4096)
                .u32("$arch.block_count", 2)
                .u32("$arch.embedding_length", 64)
                .u32("$arch.attention.head_count", 4)
                .u32("$arch.attention.head_count_kv", 2)
                .string("tokenizer.chat_template", "{{ messages }}")
                .stringArray("tokenizer.ggml.tokens", listOf("a", "bb", "ccc"))
                .tensorF32("w", 16)
                .build()
    }
}

class MemoryStore : KeyValueStore {
    val map = HashMap<String, Any?>()
    override fun getString(key: String) = map[key] as String?
    override fun putString(key: String, value: String?) { if (value == null) map.remove(key) else map[key] = value }
    override fun getBoolean(key: String, default: Boolean) = map[key] as Boolean? ?: default
    override fun putBoolean(key: String, value: Boolean) { map[key] = value }
}

/** In-Memory-Modellordner: Pfad -> Bytes. Ordner entstehen aus Pfadanteilen. */
class FakeSource(private val files: Map<String, ByteArray>, var denied: Boolean = false) : ModelSource {
    override fun list(dirId: String?): List<ModelSource.Entry> {
        if (denied) throw SecurityException("widerrufen")
        val prefix = dirId?.let { "$it/" } ?: ""
        val out = LinkedHashMap<String, ModelSource.Entry>()
        for ((path, bytes) in files) {
            if (!path.startsWith(prefix)) continue
            val rest = path.removePrefix(prefix)
            val first = rest.substringBefore('/')
            if (rest.contains('/')) {
                out[first] = ModelSource.Entry(prefix + first, first, 0, 0, true)
            } else {
                out[first] = ModelSource.Entry(path, first, bytes.size.toLong(), 1000L, false)
            }
        }
        return out.values.toList()
    }
    override fun open(id: String): InputStream? = files[id]?.let { ByteArrayInputStream(it) }
}
