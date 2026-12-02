package com.nexus.localai.model

import org.json.JSONObject

enum class ModelStatus {
    /** Header gültig, Architektur ist in der Liste der erwarteten Architekturen. */
    COMPATIBLE,
    /** Header gültig, aber Architektur nicht in der Liste geprüfter Architekturen – Laden wird beim Aktivieren versucht. */
    NEEDS_CHECK,
    UNSUPPORTED,
    CORRUPT,
    INCOMPLETE,
    PERMISSION_MISSING
}

/** Ein im Modellordner gefundenes Modell. Unbekannte Werte sind null und werden als „Unbekannt“ angezeigt. */
data class ModelDescriptor(
    val id: String,
    val fileName: String,
    /** content://-URI der Datei (SAF). Kein Dateipfad. */
    val uri: String,
    val sizeBytes: Long,
    val lastModified: Long,
    val format: String,
    val status: ModelStatus,
    val statusDetail: String?,
    val architecture: String? = null,
    val modelName: String? = null,
    val parameterLabel: String? = null,
    val quantization: String? = null,
    val contextLength: Long? = null,
    val blockCount: Long? = null,
    val embeddingLength: Long? = null,
    val headCount: Long? = null,
    val headCountKv: Long? = null,
    val hasChatTemplate: Boolean = false,
    val duplicateOf: String? = null
) {
    val displayName: String get() = modelName ?: fileName.removeSuffix(".gguf")

    val isLoadable: Boolean get() = status == ModelStatus.COMPATIBLE || status == ModelStatus.NEEDS_CHECK

    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id); put("fileName", fileName); put("uri", uri); put("sizeBytes", sizeBytes)
        put("lastModified", lastModified); put("format", format); put("status", status.name)
        put("statusDetail", statusDetail ?: JSONObject.NULL)
        put("architecture", architecture ?: JSONObject.NULL); put("modelName", modelName ?: JSONObject.NULL)
        put("parameterLabel", parameterLabel ?: JSONObject.NULL); put("quantization", quantization ?: JSONObject.NULL)
        put("contextLength", contextLength ?: JSONObject.NULL); put("blockCount", blockCount ?: JSONObject.NULL)
        put("embeddingLength", embeddingLength ?: JSONObject.NULL); put("headCount", headCount ?: JSONObject.NULL)
        put("headCountKv", headCountKv ?: JSONObject.NULL); put("hasChatTemplate", hasChatTemplate)
        put("duplicateOf", duplicateOf ?: JSONObject.NULL)
    }

    companion object {
        fun fromJson(o: JSONObject): ModelDescriptor {
            fun str(k: String) = if (o.isNull(k)) null else o.getString(k)
            fun lng(k: String) = if (o.isNull(k)) null else o.getLong(k)
            return ModelDescriptor(
                id = o.getString("id"), fileName = o.getString("fileName"), uri = o.getString("uri"),
                sizeBytes = o.getLong("sizeBytes"), lastModified = o.getLong("lastModified"),
                format = o.getString("format"),
                status = runCatching { ModelStatus.valueOf(o.getString("status")) }.getOrDefault(ModelStatus.CORRUPT),
                statusDetail = str("statusDetail"), architecture = str("architecture"), modelName = str("modelName"),
                parameterLabel = str("parameterLabel"), quantization = str("quantization"),
                contextLength = lng("contextLength"), blockCount = lng("blockCount"),
                embeddingLength = lng("embeddingLength"), headCount = lng("headCount"), headCountKv = lng("headCountKv"),
                hasChatTemplate = o.optBoolean("hasChatTemplate", false), duplicateOf = str("duplicateOf")
            )
        }
    }
}

/** Grobe Speicherabschätzung. Immer als Schätzung kennzeichnen – die Dateigröße allein ist keine RAM-Angabe. */
object RamEstimator {
    private const val OVERHEAD_BYTES = 300L * 1024 * 1024

    /** Gewichte (≈ Dateigröße, per mmap) + F16-KV-Cache für [contextTokens] + fester Overhead. */
    fun estimateBytes(m: ModelDescriptor, contextTokens: Int): Long {
        val kv = kvCacheBytes(m, contextTokens)
            // Ohne Strukturdaten: vorsichtige Pauschale statt „0“
            ?: (contextTokens.toLong() * 256 * 1024)
        return m.sizeBytes + kv + OVERHEAD_BYTES
    }

    fun kvCacheBytes(m: ModelDescriptor, contextTokens: Int): Long? {
        val layers = m.blockCount ?: return null
        val embd = m.embeddingLength ?: return null
        val heads = m.headCount?.takeIf { it > 0 } ?: return null
        val kvHeads = m.headCountKv ?: heads
        val kvDim = embd / heads * kvHeads
        return 2L * layers * contextTokens * kvDim * 2L
    }
}
