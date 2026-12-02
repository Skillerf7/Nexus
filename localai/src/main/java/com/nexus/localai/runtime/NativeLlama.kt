package com.nexus.localai.runtime

/** Empfängt erzeugten Text als UTF-8-Bytes (nur vollständige Zeichen). true = weiter, false = abbrechen. */
fun interface TokenSink {
    fun onToken(utf8: ByteArray): Boolean
}

/**
 * Schmale Schnittstelle zur nativen llama.cpp-Runtime. Die echte Implementierung ist [JniLlama];
 * in Tests wird sie durch ein Fake ersetzt.
 */
interface NativeLlama {
    val isAvailable: Boolean
    val unavailableReason: String?

    /** Lädt ein GGUF von einem echten Dateipfad. Rückgabe: Handle > 0 oder 0 bei Fehler (Grund: [lastError]). */
    fun load(path: String, contextTokens: Int, threads: Int): Long
    fun lastError(): String
    fun free(handle: Long)
    fun cancel(handle: Long)

    /** Blockierend. Rückgabe: Anzahl erzeugter Tokens oder negativer Fehlercode (siehe [GenerationError]). */
    fun generate(handle: Long, prompt: String, maxTokens: Int, temperature: Float, sink: TokenSink): Int

    /** Packt eine Nutzerfrage in das Chat-Template des Modells; null, wenn das Modell keins hat. */
    fun formatChat(handle: Long, system: String?, user: String): String?
    fun systemInfo(): String
}

object GenerationError {
    const val FAILED = -1
    const val PROMPT_TOO_LONG = -2
    const val CONTEXT_FAILED = -3
    const val DECODE_FAILED = -4
}

/** JNI-Anbindung. Fehlt die native Bibliothek (z. B. Build ohne NDK), meldet sie sich ehrlich als nicht verfügbar. */
object JniLlama : NativeLlama {

    private val loadError: String? = try {
        System.loadLibrary("nexus_llama")
        null
    } catch (e: UnsatisfiedLinkError) {
        e.message ?: "Native Bibliothek nexus_llama nicht gefunden"
    }

    override val isAvailable: Boolean get() = loadError == null
    override val unavailableReason: String? get() = loadError

    override fun load(path: String, contextTokens: Int, threads: Int): Long = nativeLoad(path, contextTokens, threads)
    override fun lastError(): String = nativeLastError()
    override fun free(handle: Long) = nativeFree(handle)
    override fun cancel(handle: Long) = nativeCancel(handle)
    override fun generate(handle: Long, prompt: String, maxTokens: Int, temperature: Float, sink: TokenSink): Int =
        nativeGenerate(handle, prompt.toByteArray(Charsets.UTF_8), maxTokens, temperature, sink)
    override fun formatChat(handle: Long, system: String?, user: String): String? =
        nativeFormatChat(handle, system?.toByteArray(Charsets.UTF_8), user.toByteArray(Charsets.UTF_8))
            ?.toString(Charsets.UTF_8)
    override fun systemInfo(): String = nativeSystemInfo()

    private external fun nativeLoad(path: String, nCtx: Int, nThreads: Int): Long
    private external fun nativeLastError(): String
    private external fun nativeFree(handle: Long)
    private external fun nativeCancel(handle: Long)
    // Texte laufen als UTF-8-Bytes über JNI (NewStringUTF/GetStringUTFChars können 4-Byte-Zeichen wie Emoji nicht sauber).
    private external fun nativeGenerate(handle: Long, promptUtf8: ByteArray, maxTokens: Int, temperature: Float, sink: TokenSink): Int
    private external fun nativeFormatChat(handle: Long, systemUtf8: ByteArray?, userUtf8: ByteArray): ByteArray?
    private external fun nativeSystemInfo(): String
}
