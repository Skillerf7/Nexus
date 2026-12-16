package com.nexus.localai.model

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray

data class RegistryState(
    val folderUri: String? = null,
    val models: List<ModelDescriptor> = emptyList(),
    val scanning: Boolean = false,
    val scanProgress: String? = null,
    val permissionMissing: Boolean = false,
    val activeModelId: String? = null,
    val autoload: Boolean = false,
    val lastError: String? = null,
    val lastScanAt: Long? = null,
    val hiddenCount: Int = 0
)

/**
 * Hält den gewählten Modellordner, die gefundenen Modelle und das aktive Modell. Zustand überlebt Neustarts
 * (Ordner-URI, Modellliste, Auswahl). Originaldateien werden nie verändert oder gelöscht.
 */
class ModelRegistry(
    private val store: KeyValueStore,
    /** Liefert die Quelle für eine Ordner-URI oder null, wenn die Berechtigung fehlt/widerrufen wurde. */
    private val sourceFactory: (String) -> ModelSource?,
    private val scanner: ModelScanner = ModelScanner(),
    private val io: CoroutineDispatcher = Dispatchers.IO,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default),
    private val clock: () -> Long = { System.currentTimeMillis() }
) {
    private val _state = MutableStateFlow(RegistryState())
    val state: StateFlow<RegistryState> = _state.asStateFlow()

    private var scanJob: Job? = null
    private var hidden: Set<String> = emptySet()
    private var allModels: List<ModelDescriptor> = emptyList()

    init {
        val folder = store.getString(KEY_FOLDER)
        hidden = readIds(store.getString(KEY_HIDDEN))
        allModels = readModels(store.getString(KEY_MODELS))
        _state.value = RegistryState(
            folderUri = folder,
            models = visible(),
            activeModelId = store.getString(KEY_ACTIVE),
            autoload = store.getBoolean(KEY_AUTOLOAD, false),
            lastScanAt = store.getString(KEY_SCAN_AT)?.toLongOrNull(),
            hiddenCount = allModels.count { it.id in hidden }
        )
    }

    fun find(id: String): ModelDescriptor? = allModels.firstOrNull { it.id == id }

    /** Neuen Ordner wählen: alte Liste und Ausblendungen verfallen. Aktives Modell bleibt, bis der Aufrufer es entlädt. */
    fun setFolder(uri: String) {
        cancelScan()
        hidden = emptySet(); allModels = emptyList()
        store.putString(KEY_FOLDER, uri); store.putString(KEY_HIDDEN, null); store.putString(KEY_MODELS, null)
        _state.update { it.copy(folderUri = uri, models = emptyList(), permissionMissing = false, lastError = null, hiddenCount = 0) }
        rescan()
    }

    /** Ordner entfernen. Gibt nur die Verknüpfung frei – keine Datei wird gelöscht. */
    fun clearFolder() {
        cancelScan()
        hidden = emptySet(); allModels = emptyList()
        store.putString(KEY_FOLDER, null); store.putString(KEY_HIDDEN, null); store.putString(KEY_MODELS, null)
        _state.update { it.copy(folderUri = null, models = emptyList(), permissionMissing = false, lastError = null, hiddenCount = 0, scanning = false, scanProgress = null) }
    }

    fun rescan(showHidden: Boolean = false) {
        val uri = _state.value.folderUri ?: return
        if (showHidden) { hidden = emptySet(); store.putString(KEY_HIDDEN, null) }
        cancelScan()
        _state.update { it.copy(scanning = true, scanProgress = null, lastError = null) }
        scanJob = scope.launch {
            try {
                val source = sourceFactory(uri)
                if (source == null) {
                    finishScan(ScanResult(emptyList(), permissionMissing = true, skippedEntries = 0), keepOld = true)
                    return@launch
                }
                val result = withContext(io) {
                    scanner.scan(source, isCancelled = { !isActive }) { n, name ->
                        _state.update { it.copy(scanProgress = "$n · $name") }
                    }
                }
                if (isActive) finishScan(result, keepOld = false)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update { it.copy(scanning = false, scanProgress = null, lastError = "Scan fehlgeschlagen: ${e.message}") }
            }
        }
    }

    fun cancelScan() {
        scanJob?.cancel()
        scanJob = null
        _state.update { it.copy(scanning = false, scanProgress = null) }
    }

    /** Blendet den Eintrag aus der Liste aus. Die Datei bleibt unberührt. */
    fun removeEntry(id: String) {
        hidden = hidden + id
        store.putString(KEY_HIDDEN, writeIds(hidden))
        _state.update { it.copy(models = visible(), hiddenCount = allModels.count { m -> m.id in hidden }) }
    }

    fun setActive(id: String?) {
        store.putString(KEY_ACTIVE, id)
        _state.update { it.copy(activeModelId = id) }
    }

    fun setAutoload(enabled: Boolean) {
        store.putBoolean(KEY_AUTOLOAD, enabled)
        _state.update { it.copy(autoload = enabled) }
    }

    private fun finishScan(result: ScanResult, keepOld: Boolean) {
        if (!keepOld || !result.permissionMissing) allModels = result.models
        store.putString(KEY_MODELS, writeModels(allModels))
        val now = clock()
        store.putString(KEY_SCAN_AT, now.toString())
        _state.update {
            it.copy(
                models = visible(), scanning = false, scanProgress = null, permissionMissing = result.permissionMissing,
                lastScanAt = now, hiddenCount = allModels.count { m -> m.id in hidden },
                lastError = if (result.permissionMissing) "Die Berechtigung für den Modellordner fehlt oder wurde widerrufen. Bitte den Ordner neu auswählen." else null
            )
        }
    }

    private fun visible() = allModels.filter { it.id !in hidden }

    private fun readModels(json: String?): List<ModelDescriptor> = try {
        if (json.isNullOrBlank()) emptyList() else JSONArray(json).let { a -> (0 until a.length()).map { ModelDescriptor.fromJson(a.getJSONObject(it)) } }
    } catch (e: Exception) { emptyList() }

    private fun writeModels(list: List<ModelDescriptor>): String = JSONArray().also { a -> list.forEach { a.put(it.toJson()) } }.toString()

    private fun readIds(json: String?): Set<String> = try {
        if (json.isNullOrBlank()) emptySet() else JSONArray(json).let { a -> (0 until a.length()).map { a.getString(it) }.toSet() }
    } catch (e: Exception) { emptySet() }

    private fun writeIds(ids: Set<String>): String = JSONArray().also { a -> ids.forEach { a.put(it) } }.toString()

    private companion object {
        const val KEY_FOLDER = "model_folder_uri"
        const val KEY_MODELS = "model_list_json"
        const val KEY_HIDDEN = "model_hidden_json"
        const val KEY_ACTIVE = "model_active_id"
        const val KEY_AUTOLOAD = "model_autoload"
        const val KEY_SCAN_AT = "model_scan_at"
    }
}
