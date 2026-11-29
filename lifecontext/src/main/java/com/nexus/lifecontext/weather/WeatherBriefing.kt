package com.nexus.lifecontext.weather

import com.nexus.core.result.NexusResult
import com.nexus.settings.SettingsRepository
import kotlinx.coroutines.flow.first
import java.time.LocalDateTime

/**
 * Optionale Wetterbegrüßung beim ersten geeigneten Start des Tages. Läuft nur, wenn die App geöffnet wird –
 * kein Hintergrunddienst. Standardmäßig deaktiviert; Uhrzeit und Ort sind einstellbar.
 */
class WeatherBriefing(
    private val settings: SettingsRepository,
    private val weather: WeatherRepository
) {

    /** Liefert den Begrüßungstext, falls heute noch keine ausgegeben wurde und die Uhrzeit erreicht ist. */
    suspend fun dueMessage(now: LocalDateTime = LocalDateTime.now()): String? {
        if (!settings.briefingEnabled.first()) return null
        if (now.hour < settings.briefingHour.first()) return null
        val today = now.toLocalDate().toString()
        if (settings.briefingLastDate.first() == today) return null

        val configured = settings.briefingLocation.first()
        val place = when (val r = if (configured.isBlank()) weather.resolveHome() else weather.resolve(configured)) {
            is NexusResult.Success -> r.data
            is NexusResult.Error -> return "Wetterbegrüßung: ${r.message}"
            NexusResult.Loading -> return null
        }
        val forecast = when (val f = weather.forecast(place)) {
            is NexusResult.Success -> f.data
            is NexusResult.Error -> return "Wetterbegrüßung nicht möglich: ${f.message}"
            NexusResult.Loading -> return null
        }
        if (!forecast.fromCache) settings.setBriefingLastDate(today)
        return BriefingText.build(forecast, now)
    }
}
