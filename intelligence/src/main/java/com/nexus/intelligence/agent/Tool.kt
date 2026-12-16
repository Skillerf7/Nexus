package com.nexus.intelligence.agent

import kotlinx.coroutines.CancellationException
import com.nexus.core.logging.NexusLogger

/** Wie riskant eine Aktion ist. DESTRUCTIVE verlangt eine Bestätigung vor der Ausführung. */
enum class ActionRisk { READ, WRITE, DESTRUCTIVE, EXTERNAL_SEND }

data class ParamSpec(
    val name: String,
    val description: String,
    val required: Boolean = true,
    /** Rückfrage an den Benutzer, falls der Parameter fehlt. */
    val question: String? = null
)

data class ToolActionSpec(
    val name: String,
    val description: String,
    val params: List<ParamSpec> = emptyList(),
    val risk: ActionRisk = ActionRisk.READ,
    val examples: List<String> = emptyList(),
    /** Zeitlimit der Aktion in Millisekunden (Standard 60 s). Längere Aktionen (Recherche) setzen mehr. */
    val timeoutMs: Long = 60_000L
)

/** Konkreter Aufruf einer Tool-Aktion. */
data class ToolCall(
    val tool: String,
    val action: String,
    val params: Map<String, String> = emptyMap()
)

enum class FailureKind {
    INVALID_PARAMS,
    PERMISSION_MISSING,
    UNAVAILABLE,
    NOT_FOUND,
    CONFIRMATION_REQUIRED,
    EXECUTION_ERROR
}

/**
 * Ergebnis jeder Tool-Aktion. [message] ist immer ein für Menschen lesbarer deutscher Text,
 * den der Assistant direkt anzeigen kann; [data] enthält die Rohwerte.
 */
sealed interface ToolResult {
    data class Success(
        val message: String,
        val data: Map<String, String> = emptyMap()
    ) : ToolResult

    data class Failure(
        val kind: FailureKind,
        val message: String,
        val cause: Throwable? = null,
        /** Nur bei PERMISSION_MISSING: Name der fehlenden Berechtigung. */
        val permission: String? = null
    ) : ToolResult
}

/** Einheitliche Schnittstelle für alle Module, die der Agent bedienen darf. */
interface Tool {
    val id: String
    val displayName: String
    val actions: List<ToolActionSpec>
    suspend fun execute(call: ToolCall): ToolResult
}

/** Verzeichnis aller registrierten Tools. */
class ToolRegistry(tools: List<Tool> = emptyList()) {

    private val byId = LinkedHashMap<String, Tool>()

    init {
        tools.forEach { register(it) }
    }

    fun register(tool: Tool) {
        require(!byId.containsKey(tool.id)) { "Tool bereits registriert: ${tool.id}" }
        byId[tool.id] = tool
    }

    fun find(toolId: String): Tool? = byId[toolId]

    fun findAction(toolId: String, action: String): ToolActionSpec? =
        byId[toolId]?.actions?.firstOrNull { it.name == action }

    fun all(): List<Tool> = byId.values.toList()
}

sealed interface RouteResult {
    data class Routed(val tool: Tool, val spec: ToolActionSpec, val call: ToolCall) : RouteResult
    data class Rejected(val failure: ToolResult.Failure) : RouteResult
}

/**
 * Einziger Zugang des Agenten zu den Tools. Prüft Tool, Aktion und Parameter
 * und fängt Ausnahmen der Tools ab. Kein Modul wird am Router vorbei aufgerufen.
 */
class ToolRouter(private val registry: ToolRegistry) {

    fun route(call: ToolCall): RouteResult {
        val tool = registry.find(call.tool)
            ?: return reject(FailureKind.UNAVAILABLE, "Das Modul „${call.tool}“ ist nicht verfügbar.")

        val spec = tool.actions.firstOrNull { it.name == call.action }
            ?: return reject(
                FailureKind.UNAVAILABLE,
                "Das Modul „${tool.displayName}“ kennt die Aktion „${call.action}“ nicht."
            )

        val declared = spec.params.map { it.name }.toSet()
        val unknown = call.params.keys.filter { it !in declared }
        if (unknown.isNotEmpty()) {
            return reject(
                FailureKind.INVALID_PARAMS,
                "Unbekannte Parameter für ${call.tool}.${call.action}: ${unknown.joinToString()}"
            )
        }

        val missing = spec.params.filter { it.required && call.params[it.name].isNullOrBlank() }
        if (missing.isNotEmpty()) {
            return reject(
                FailureKind.INVALID_PARAMS,
                "Es fehlen Angaben für ${call.tool}.${call.action}: ${missing.joinToString { it.name }}"
            )
        }

        return RouteResult.Routed(tool, spec, call)
    }

    /** Führt eine bereits geroutete Aktion aus. Ausnahmen werden zu [ToolResult.Failure]. */
    suspend fun execute(routed: RouteResult.Routed): ToolResult {
        return try {
            routed.tool.execute(routed.call)
        } catch (e: CancellationException) {
            throw e
        } catch (e: SecurityException) {
            NexusLogger.w("Berechtigung fehlt bei ${routed.call.tool}.${routed.call.action}: ${e.message}")
            ToolResult.Failure(
                FailureKind.PERMISSION_MISSING,
                "Dafür fehlt eine Berechtigung: ${e.message ?: "unbekannt"}",
                e,
                permission = e.message
            )
        } catch (e: Exception) {
            NexusLogger.e(e, "Tool-Fehler bei ${routed.call.tool}.${routed.call.action}")
            ToolResult.Failure(
                FailureKind.EXECUTION_ERROR,
                "Die Aktion ist fehlgeschlagen: ${e.message ?: e.javaClass.simpleName}",
                e
            )
        }
    }

    /** Routen und Ausführen in einem Schritt (ohne Bestätigungslogik). */
    suspend fun dispatch(call: ToolCall): ToolResult = when (val r = route(call)) {
        is RouteResult.Routed -> execute(r)
        is RouteResult.Rejected -> r.failure
    }

    private fun reject(kind: FailureKind, message: String) =
        RouteResult.Rejected(ToolResult.Failure(kind, message))
}
