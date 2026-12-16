package com.nexus.browser

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/** Sichtbarer Status des Agenten (Live Action Interface). Nichts hier wird vorgetäuscht – nur echte Zustände. */
data class LiveActionState(
    val active: Boolean = false,
    val title: String = "",
    val currentAction: String = "",
    val nextStep: String = "",
    val browserStatus: String = "",
    val currentSource: String = "",
    val completed: List<String> = emptyList(),
    val errors: List<String> = emptyList()
)

class LiveActionTracker {
    private val _state = MutableStateFlow(LiveActionState())
    val state: StateFlow<LiveActionState> = _state.asStateFlow()

    fun begin(title: String, firstAction: String, next: String = "") {
        _state.value = LiveActionState(active = true, title = title, currentAction = firstAction, nextStep = next)
    }

    fun action(current: String, next: String = "", browser: String? = null, source: String? = null) {
        _state.update {
            it.copy(
                currentAction = current,
                nextStep = next,
                browserStatus = browser ?: it.browserStatus,
                currentSource = source ?: it.currentSource
            )
        }
    }

    fun stepDone(text: String) = _state.update { it.copy(completed = it.completed + text) }

    fun error(text: String) = _state.update { it.copy(errors = it.errors + text) }

    /** Beendet die Anzeige der laufenden Aktion; abgeschlossene Schritte und Fehler bleiben sichtbar. */
    fun finish() = _state.update { it.copy(active = false, currentAction = "", nextStep = "") }

    fun clear() { _state.value = LiveActionState() }
}
