package com.nexus.intelligence.tools

import com.nexus.core.result.NexusResult
import com.nexus.intelligence.agent.FailureKind
import com.nexus.intelligence.agent.ToolResult
import java.util.Locale

/** Übersetzt ein Modul-Ergebnis in ein [ToolResult]; Fehler werden nie verschluckt. */
internal inline fun <T> NexusResult<T>.toToolResult(onSuccess: (T) -> ToolResult): ToolResult =
    when (this) {
        is NexusResult.Success -> onSuccess(data)
        is NexusResult.Error -> ToolResult.Failure(FailureKind.EXECUTION_ERROR, message, cause)
        NexusResult.Loading -> ToolResult.Failure(FailureKind.EXECUTION_ERROR, "Die Daten werden noch geladen.")
    }

internal fun formatMb(mb: Long): String =
    if (mb >= 1024) String.format(Locale.GERMAN, "%.1f GB", mb / 1024.0) else "$mb MB"

internal fun formatPercent(fraction: Float): String = "${(fraction * 100).toInt()} %"
