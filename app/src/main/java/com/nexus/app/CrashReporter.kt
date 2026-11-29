package com.nexus.app

import android.content.Context
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter

/**
 * Speichert den Stacktrace eines Absturzes lokal (nur auf dem Gerät) in eine Datei.
 * Beim nächsten Start zeigt MainActivity ihn an, damit er kopiert werden kann.
 * Es wird nichts übertragen.
 */
object CrashReporter {
    private const val FILE_NAME = "last_crash.txt"

    fun install(context: Context) {
        val app = context.applicationContext
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            try {
                val sw = StringWriter()
                error.printStackTrace(PrintWriter(sw))
                File(app.filesDir, FILE_NAME).writeText(
                    "Thread: ${thread.name}\nZeit: ${System.currentTimeMillis()}\n\n$sw"
                )
            } catch (_: Throwable) {
                // Absturzbehandlung darf selbst nie werfen
            }
            previous?.uncaughtException(thread, error)
        }
    }

    fun read(context: Context): String? {
        val f = File(context.filesDir, FILE_NAME)
        return if (f.exists()) runCatching { f.readText() }.getOrNull() else null
    }

    fun clear(context: Context) {
        runCatching { File(context.filesDir, FILE_NAME).delete() }
    }
}
