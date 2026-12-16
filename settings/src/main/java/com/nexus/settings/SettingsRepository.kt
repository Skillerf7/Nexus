package com.nexus.settings

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "nexus_settings")

object SettingsKeys {
    val DARK_THEME = booleanPreferencesKey("dark_theme")
    val ACCENT_COLOR = stringPreferencesKey("accent_color")
    val FIRST_LAUNCH = booleanPreferencesKey("first_launch")
    val SELECTED_AI_MODEL = stringPreferencesKey("selected_ai_model")

    // Wetterbegrüßung (standardmäßig AUS)
    val BRIEFING_ENABLED = booleanPreferencesKey("briefing_enabled")
    val BRIEFING_HOUR = intPreferencesKey("briefing_hour")
    val BRIEFING_LOCATION = stringPreferencesKey("briefing_location")
    val BRIEFING_LAST_DATE = stringPreferencesKey("briefing_last_date")

    // Sprachausgabe der Antworten (standardmäßig AUS)
    val SPEAK_REPLIES = booleanPreferencesKey("speak_replies")
}

class SettingsRepository(private val context: Context) {

    val darkTheme: Flow<Boolean> = context.dataStore.data.map { prefs ->
        prefs[SettingsKeys.DARK_THEME] ?: true
    }

    val isFirstLaunch: Flow<Boolean> = context.dataStore.data.map { prefs ->
        prefs[SettingsKeys.FIRST_LAUNCH] ?: true
    }

    val selectedAiModel: Flow<String?> = context.dataStore.data.map { prefs ->
        prefs[SettingsKeys.SELECTED_AI_MODEL]
    }

    suspend fun setDarkTheme(enabled: Boolean) {
        context.dataStore.edit { it[SettingsKeys.DARK_THEME] = enabled }
    }

    suspend fun setFirstLaunchCompleted() {
        context.dataStore.edit { it[SettingsKeys.FIRST_LAUNCH] = false }
    }

    suspend fun setSelectedAiModel(modelId: String?) {
        context.dataStore.edit {
            if (modelId == null) it.remove(SettingsKeys.SELECTED_AI_MODEL)
            else it[SettingsKeys.SELECTED_AI_MODEL] = modelId
        }
    }

    // ---- Wetterbegrüßung -------------------------------------------------------------

    val briefingEnabled: Flow<Boolean> = context.dataStore.data.map { it[SettingsKeys.BRIEFING_ENABLED] ?: false }
    val briefingHour: Flow<Int> = context.dataStore.data.map { it[SettingsKeys.BRIEFING_HOUR] ?: 7 }
    val briefingLocation: Flow<String> = context.dataStore.data.map { it[SettingsKeys.BRIEFING_LOCATION] ?: "" }
    val briefingLastDate: Flow<String> = context.dataStore.data.map { it[SettingsKeys.BRIEFING_LAST_DATE] ?: "" }

    suspend fun setBriefingEnabled(enabled: Boolean) {
        context.dataStore.edit { it[SettingsKeys.BRIEFING_ENABLED] = enabled }
    }

    suspend fun setBriefingHour(hour: Int) {
        context.dataStore.edit { it[SettingsKeys.BRIEFING_HOUR] = hour.coerceIn(0, 23) }
    }

    suspend fun setBriefingLocation(name: String) {
        context.dataStore.edit { it[SettingsKeys.BRIEFING_LOCATION] = name.trim() }
    }

    suspend fun setBriefingLastDate(isoDate: String) {
        context.dataStore.edit { it[SettingsKeys.BRIEFING_LAST_DATE] = isoDate }
    }

    // ---- Sprachausgabe -----------------------------------------------------------------

    val speakReplies: Flow<Boolean> = context.dataStore.data.map { it[SettingsKeys.SPEAK_REPLIES] ?: false }

    suspend fun setSpeakReplies(enabled: Boolean) {
        context.dataStore.edit { it[SettingsKeys.SPEAK_REPLIES] = enabled }
    }
}
