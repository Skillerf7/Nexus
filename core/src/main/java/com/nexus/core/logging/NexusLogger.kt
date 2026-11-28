package com.nexus.core.logging

import timber.log.Timber

/**
 * Zentraler Logger für NEXUS.
 * In Debug: Timber.DebugTree
 * In Release: kann später durch einen Datei-/Crash-Logger ersetzt werden.
 */
object NexusLogger {

    fun init(debug: Boolean) {
        if (debug) {
            Timber.plant(Timber.DebugTree())
        }
        // Release: hier später einen eigenen Tree pflanzen (Datei + optional Crash-Reporting)
    }

    fun d(message: String, vararg args: Any?) = Timber.d(message, *args)
    fun i(message: String, vararg args: Any?) = Timber.i(message, *args)
    fun w(message: String, vararg args: Any?) = Timber.w(message, *args)
    fun e(throwable: Throwable? = null, message: String, vararg args: Any?) =
        Timber.e(throwable, message, *args)

    fun e(message: String, vararg args: Any?) = Timber.e(message, *args)
}
