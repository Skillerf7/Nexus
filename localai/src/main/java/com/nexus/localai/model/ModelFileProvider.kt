package com.nexus.localai.model

import com.nexus.core.result.NexusResult
import com.nexus.localai.gguf.GgufFormatException
import com.nexus.localai.gguf.GgufReader
import com.nexus.localai.gguf.GgufTruncatedException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.security.MessageDigest
import kotlin.coroutines.coroutineContext

data class PreparedModel(val file: File, val sha256: String?, val fromCache: Boolean)

/** Stellt eine echte Datei für die Runtime bereit (llama.cpp braucht einen Pfad, keine content://-URI). */
interface ModelFileProvider {
    /** @param onProgress (kopierte Bytes, Gesamtbytes) */
    suspend fun prepare(model: ModelDescriptor, onProgress: (Long, Long) -> Unit = { _, _ -> }): NexusResult<PreparedModel>

    /** Löscht zwischengespeicherte Kopien (nie die Originale im Modellordner) außer den angegebenen Modell-IDs. */
    fun prune(keepIds: Set<String>)
}

/**
 * Kopiert das Modell in den app-internen Speicher: Platzprüfung, Fortschritt, Abbruch, Größen- und
 * Header-Prüfung, atomares Umbenennen. Eine bereits passende Kopie wird wiederverwendet.
 */
class AppStorageModelFileProvider(
    private val dir: File,
    private val open: (String) -> InputStream?,
    private val freeBytes: () -> Long
) : ModelFileProvider {

    override suspend fun prepare(model: ModelDescriptor, onProgress: (Long, Long) -> Unit): NexusResult<PreparedModel> =
        withContext(Dispatchers.IO) {
            try {
                dir.mkdirs()
                val target = File(dir, "${model.id}.gguf")
                if (target.isFile && target.length() == model.sizeBytes && headerOk(target)) {
                    onProgress(model.sizeBytes, model.sizeBytes)
                    return@withContext NexusResult.success(PreparedModel(target, null, fromCache = true))
                }
                val needed = model.sizeBytes + RESERVE_BYTES
                if (freeBytes() < needed) {
                    return@withContext NexusResult.error(
                        "Nicht genug freier Speicher für die Kopie: benötigt ${mb(needed)} MB, frei ${mb(freeBytes())} MB.",
                        code = "NO_SPACE"
                    )
                }
                val input = open(model.uri)
                    ?: return@withContext NexusResult.error("Die Modelldatei konnte nicht geöffnet werden (Berechtigung?).", code = "OPEN_FAILED")
                val tmp = File(dir, "${model.id}.gguf.tmp")
                val digest = MessageDigest.getInstance("SHA-256")
                var copied = 0L
                try {
                    input.use { ins ->
                        tmp.outputStream().buffered(BUFFER).use { out ->
                            val buf = ByteArray(BUFFER)
                            while (true) {
                                coroutineContext.ensureActive()
                                val n = ins.read(buf)
                                if (n < 0) break
                                out.write(buf, 0, n)
                                digest.update(buf, 0, n)
                                copied += n
                                onProgress(copied, model.sizeBytes)
                            }
                        }
                    }
                } catch (e: kotlinx.coroutines.CancellationException) {
                    tmp.delete(); throw e
                } catch (e: IOException) {
                    tmp.delete()
                    return@withContext NexusResult.error("Kopieren fehlgeschlagen: ${e.message}", e, "COPY_FAILED")
                }
                if (copied != model.sizeBytes || tmp.length() != model.sizeBytes) {
                    tmp.delete()
                    return@withContext NexusResult.error(
                        "Kopie unvollständig ($copied von ${model.sizeBytes} Bytes). Die Quelldatei wurde möglicherweise verändert – bitte neu scannen.",
                        code = "SIZE_MISMATCH"
                    )
                }
                if (!headerOk(tmp)) {
                    tmp.delete()
                    return@withContext NexusResult.error("Die kopierte Datei ist kein gültiges, vollständiges GGUF.", code = "INVALID_COPY")
                }
                if (target.exists()) target.delete()
                if (!tmp.renameTo(target)) {
                    tmp.delete()
                    return@withContext NexusResult.error("Kopie konnte nicht abgeschlossen werden.", code = "RENAME_FAILED")
                }
                NexusResult.success(PreparedModel(target, digest.digest().joinToString("") { "%02x".format(it) }, fromCache = false))
            } catch (e: SecurityException) {
                NexusResult.error("Keine Berechtigung für die Modelldatei.", e, "PERMISSION")
            }
        }

    override fun prune(keepIds: Set<String>) {
        dir.listFiles()?.forEach { f ->
            val id = f.name.removeSuffix(".tmp").removeSuffix(".gguf")
            if (id !in keepIds) f.delete()
        }
    }

    private fun headerOk(f: File): Boolean = try {
        f.inputStream().buffered().use { GgufReader.read(it, f.length()) }
        true
    } catch (e: GgufFormatException) { false } catch (e: GgufTruncatedException) { false } catch (e: IOException) { false }

    private fun mb(b: Long) = b / (1024 * 1024)

    private companion object {
        const val BUFFER = 1 shl 20
        const val RESERVE_BYTES = 256L * 1024 * 1024
    }
}
