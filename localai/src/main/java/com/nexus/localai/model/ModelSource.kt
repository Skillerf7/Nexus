package com.nexus.localai.model

import java.io.InputStream

/**
 * Abstraktion des Modellordners. Echte Implementierung: Storage Access Framework ([SafModelSource]);
 * in Tests eine In-Memory-Quelle.
 */
interface ModelSource {
    data class Entry(
        /** Eindeutige Kennung (bei SAF die content://-URI). */
        val id: String,
        val name: String,
        val size: Long,
        val lastModified: Long,
        val isDirectory: Boolean
    )

    /** Einträge eines Ordners; [dirId] = null → Wurzelordner. Wirft [SecurityException], wenn die Berechtigung fehlt. */
    fun list(dirId: String?): List<Entry>

    /** Öffnet eine Datei zum Lesen; null, wenn nicht möglich. */
    fun open(id: String): InputStream?
}
