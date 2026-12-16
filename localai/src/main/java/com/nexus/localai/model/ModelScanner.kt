package com.nexus.localai.model

import com.nexus.localai.gguf.GgufFormatException
import com.nexus.localai.gguf.GgufInfo
import com.nexus.localai.gguf.GgufReader
import com.nexus.localai.gguf.GgufTruncatedException
import java.io.BufferedInputStream
import java.io.IOException
import java.security.MessageDigest

/** Ergebnis eines Ordnerscans. */
data class ScanResult(
    val models: List<ModelDescriptor>,
    /** true, wenn die Berechtigung für den Ordner fehlt oder widerrufen wurde. */
    val permissionMissing: Boolean,
    val skippedEntries: Int
)

/**
 * Durchsucht den Modellordner (begrenzte Tiefe/Anzahl), validiert GGUF-Dateien anhand ihrer echten Struktur
 * und liest nur Header – keine Gewichte im RAM.
 */
class ModelScanner(
    private val maxDepth: Int = 3,
    private val maxEntries: Int = 2000
) {
    /**
     * @param isCancelled wird regelmäßig geprüft; true beendet den Scan mit dem bisherigen Ergebnis
     * @param onProgress (bisher geprüfte Dateien, aktueller Dateiname)
     */
    fun scan(
        source: ModelSource,
        isCancelled: () -> Boolean = { false },
        onProgress: (Int, String) -> Unit = { _, _ -> }
    ): ScanResult {
        val out = ArrayList<ModelDescriptor>()
        var visited = 0
        var skipped = 0
        val queue = ArrayDeque<Pair<String?, Int>>()
        queue.add(null to 0)
        val allNames = HashSet<String>()
        val files = ArrayList<ModelSource.Entry>()

        try {
            while (queue.isNotEmpty() && !isCancelled()) {
                val (dir, depth) = queue.removeFirst()
                for (e in source.list(dir)) {
                    if (++visited > maxEntries) { skipped++; continue }
                    if (e.isDirectory) {
                        if (depth < maxDepth) queue.add(e.id to depth + 1) else skipped++
                    } else {
                        allNames.add(e.name.lowercase())
                        files.add(e)
                    }
                }
            }
        } catch (e: SecurityException) {
            return ScanResult(emptyList(), permissionMissing = true, skippedEntries = skipped)
        }

        var checked = 0
        for (f in files) {
            if (isCancelled()) break
            val lower = f.name.lowercase()
            val d = when {
                isPartial(lower) -> descriptor(f, "GGUF", ModelStatus.INCOMPLETE, "Unvollständiger Download (${f.name}).")
                lower.endsWith(".gguf") -> {
                    onProgress(++checked, f.name)
                    inspectGguf(source, f, allNames)
                }
                else -> unsupportedFormat(lower)?.let { fmt ->
                    onProgress(++checked, f.name)
                    descriptor(f, fmt, ModelStatus.UNSUPPORTED, "$fmt wird von NEXUS nicht unterstützt (nur GGUF).")
                }
            }
            if (d != null) out.add(d)
        }
        return ScanResult(markDuplicates(out), permissionMissing = false, skippedEntries = skipped)
    }

    private fun inspectGguf(source: ModelSource, f: ModelSource.Entry, allNames: Set<String>): ModelDescriptor {
        val lower = f.name.lowercase()
        SPLIT.matchEntire(lower)?.let { m ->
            val total = m.groupValues[2].toIntOrNull() ?: 0
            return descriptor(
                f, "GGUF", ModelStatus.UNSUPPORTED,
                "Geteiltes Modell (Teil ${m.groupValues[1]} von $total) – geteilte GGUF-Dateien werden noch nicht unterstützt."
            )
        }
        val stream = try { source.open(f.id) } catch (e: SecurityException) {
            return descriptor(f, "GGUF", ModelStatus.PERMISSION_MISSING, "Keine Leseberechtigung für die Datei.")
        }
        if (stream == null) return descriptor(f, "GGUF", ModelStatus.PERMISSION_MISSING, "Datei konnte nicht geöffnet werden.")

        val info: GgufInfo = try {
            BufferedInputStream(stream, 64 * 1024).use { GgufReader.read(it, f.size) }
        } catch (e: GgufTruncatedException) {
            return descriptor(f, "GGUF", ModelStatus.INCOMPLETE, e.message)
        } catch (e: GgufFormatException) {
            return descriptor(f, "GGUF", ModelStatus.CORRUPT, "Keine gültige GGUF-Datei: ${e.message}")
        } catch (e: SecurityException) {
            return descriptor(f, "GGUF", ModelStatus.PERMISSION_MISSING, "Keine Leseberechtigung für die Datei.")
        } catch (e: IOException) {
            return descriptor(f, "GGUF", ModelStatus.CORRUPT, "Lesefehler: ${e.message}")
        }

        val arch = info.architecture
        val (status, detail) = when {
            arch == null -> ModelStatus.CORRUPT to "GGUF ohne Architekturangabe."
            arch == "clip" || "mmproj" in lower ->
                ModelStatus.UNSUPPORTED to "Bild-/Vision-Projektor, kein Textmodell."
            arch in SUPPORTED_ARCHITECTURES -> ModelStatus.COMPATIBLE to null
            else -> ModelStatus.NEEDS_CHECK to
                "Architektur „$arch“ gehört nicht zu den geprüften Architekturen; Laden wird beim Aktivieren versucht und kann scheitern."
        }
        return descriptor(f, "GGUF", status, detail).copy(
            architecture = arch, modelName = info.name, parameterLabel = info.sizeLabel,
            quantization = info.quantization, contextLength = info.contextLength, blockCount = info.blockCount,
            embeddingLength = info.embeddingLength, headCount = info.headCount, headCountKv = info.headCountKv,
            hasChatTemplate = info.hasChatTemplate
        )
    }

    private fun descriptor(f: ModelSource.Entry, format: String, status: ModelStatus, detail: String?) = ModelDescriptor(
        id = idFor(f), fileName = f.name, uri = f.id, sizeBytes = f.size, lastModified = f.lastModified,
        format = format, status = status, statusDetail = detail
    )

    private fun markDuplicates(list: List<ModelDescriptor>): List<ModelDescriptor> {
        val seen = HashMap<String, ModelDescriptor>()
        return list.map { m ->
            val key = "${m.fileName.lowercase()}:${m.sizeBytes}"
            val first = seen[key]
            if (first == null) { seen[key] = m; m } else m.copy(duplicateOf = first.uri)
        }
    }

    companion object {
        /** Architekturen, für die llama.cpp seit langem Unterstützung hat. Alles andere: NEEDS_CHECK, nicht „unsupported“. */
        val SUPPORTED_ARCHITECTURES = setOf(
            "llama", "qwen2", "qwen3", "gemma", "gemma2", "gemma3", "phi3", "phi2", "falcon", "stablelm", "starcoder2",
            "olmo", "olmo2", "mistral3", "command-r", "granite", "smollm3"
        )

        private val SPLIT = Regex(""".*-(\d{5})-of-(\d{5})\.gguf""")
        private val PARTIAL_SUFFIXES = listOf(".part", ".crdownload", ".download", ".tmp", ".partial")
        private val OTHER_FORMATS = mapOf(
            ".onnx" to "ONNX", ".tflite" to "TFLite", ".safetensors" to "Safetensors", ".litertlm" to "LiteRT-LM",
            ".task" to "MediaPipe-Task", ".ggml" to "Altes GGML"
        )

        fun isPartial(lowerName: String) = PARTIAL_SUFFIXES.any { lowerName.endsWith(it) }
        fun unsupportedFormat(lowerName: String): String? =
            OTHER_FORMATS.entries.firstOrNull { lowerName.endsWith(it.key) }?.value

        /** Stabile Kennung aus URI, Größe und Änderungszeit (ändert sich, wenn die Datei sich ändert). */
        fun idFor(f: ModelSource.Entry): String {
            val raw = "${f.id}|${f.size}|${f.lastModified}"
            val digest = MessageDigest.getInstance("SHA-256").digest(raw.toByteArray(Charsets.UTF_8))
            return digest.take(8).joinToString("") { "%02x".format(it) }
        }
    }
}
