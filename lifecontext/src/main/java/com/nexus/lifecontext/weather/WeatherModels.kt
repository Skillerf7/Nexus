package com.nexus.lifecontext.weather

import java.time.LocalDate
import java.time.LocalDateTime

data class GeoPlace(
    val name: String,
    val country: String?,
    val region: String?,
    val latitude: Double,
    val longitude: Double
) {
    /** Anzeigename, z. B. „Hamm (Nordrhein-Westfalen, Deutschland)“. */
    val displayName: String
        get() {
            val extra = listOfNotNull(region, country).filter { it.isNotBlank() }
            return if (extra.isEmpty()) name else "$name (${extra.joinToString(", ")})"
        }
}

data class CurrentWeather(
    val time: LocalDateTime,
    val temperatureC: Double,
    val feelsLikeC: Double,
    val humidityPct: Int,
    val precipitationMm: Double,
    val windKmh: Double,
    val windDirectionDeg: Int?,
    val weatherCode: Int
)

data class HourlyWeather(
    val time: LocalDateTime,
    val temperatureC: Double,
    val feelsLikeC: Double,
    val precipProbPct: Int?,
    val precipitationMm: Double,
    val windKmh: Double,
    val weatherCode: Int
)

data class DailyWeather(
    val date: LocalDate,
    val minC: Double,
    val maxC: Double,
    val precipProbMaxPct: Int?,
    val precipSumMm: Double,
    val weatherCode: Int
)

data class WeatherForecast(
    val place: GeoPlace,
    val fetchedAtMillis: Long,
    val current: CurrentWeather,
    val hourly: List<HourlyWeather>,
    val daily: List<DailyWeather>,
    /** true = Netzwerk nicht erreichbar, es werden zuletzt gespeicherte Daten gezeigt. */
    val fromCache: Boolean = false
)

/** Zusammenfassung eines Zeitfensters – Grundlage für Text und Outfit-Empfehlung. */
data class WeatherSummary(
    val windowLabel: String,
    val hoursCovered: Int,
    val tempMinC: Double,
    val tempMaxC: Double,
    val feelsLikeMinC: Double,
    val feelsLikeMaxC: Double,
    val windMaxKmh: Double,
    val precipProbMaxPct: Int,
    val precipSumMm: Double,
    val trend: Trend
) {
    enum class Trend { WAERMER, KAELTER, GLEICH }
}
