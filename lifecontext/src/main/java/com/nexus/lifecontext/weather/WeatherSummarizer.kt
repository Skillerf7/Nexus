package com.nexus.lifecontext.weather

import java.util.Locale

/** Wählt das Zeitfenster aus der Vorhersage und formuliert deutschen Text. Reine Logik, ohne Android. */
object WeatherSummarizer {

    /**
     * @param whenWord "", "heute", "jetzt", "gerade", "aktuell", "morgen" oder "übermorgen"
     * @return null, wenn die Vorhersage für das gewünschte Fenster keine Stundenwerte enthält
     */
    fun summarize(forecast: WeatherForecast, whenWord: String): WeatherSummary? {
        val now = forecast.current.time
        val word = whenWord.trim().lowercase(Locale.GERMAN)
        val (from, to, label) = when (word) {
            "morgen" -> Triple(
                now.toLocalDate().plusDays(1).atTime(6, 0), now.toLocalDate().plusDays(1).atTime(22, 0), "morgen (6–22 Uhr)"
            )
            "übermorgen", "uebermorgen" -> Triple(
                now.toLocalDate().plusDays(2).atTime(6, 0), now.toLocalDate().plusDays(2).atTime(22, 0), "übermorgen (6–22 Uhr)"
            )
            else -> {
                val start = now.withMinute(0).withSecond(0).withNano(0)
                Triple(start, start.plusHours(12), "die nächsten 12 Stunden")
            }
        }
        val window = forecast.hourly.filter { !it.time.isBefore(from) && !it.time.isAfter(to) }
        if (window.isEmpty()) return null

        val first = window.first().temperatureC
        val last = window.last().temperatureC
        val trend = when {
            last - first >= 2.0 -> WeatherSummary.Trend.WAERMER
            first - last >= 2.0 -> WeatherSummary.Trend.KAELTER
            else -> WeatherSummary.Trend.GLEICH
        }
        return WeatherSummary(
            windowLabel = label,
            hoursCovered = window.size,
            tempMinC = window.minOf { it.temperatureC },
            tempMaxC = window.maxOf { it.temperatureC },
            feelsLikeMinC = window.minOf { it.feelsLikeC },
            feelsLikeMaxC = window.maxOf { it.feelsLikeC },
            windMaxKmh = window.maxOf { it.windKmh },
            precipProbMaxPct = window.maxOf { it.precipProbPct ?: 0 },
            precipSumMm = window.sumOf { it.precipitationMm },
            trend = trend
        )
    }

    fun degrees(value: Double): String = "${value.toInt()} °C"

    fun format(forecast: WeatherForecast, summary: WeatherSummary?, whenWord: String): String {
        val c = forecast.current
        val sb = StringBuilder()
        sb.append("Wetter in ${forecast.place.displayName}")
        if (forecast.fromCache) {
            sb.append(" – ACHTUNG: keine aktuelle Verbindung, zuletzt gespeicherte Daten vom ")
                .append(formatTime(forecast.fetchedAtMillis))
        }
        sb.append(":\n")
        sb.append("Jetzt (${c.time.toLocalTime()} Uhr Ortszeit): ${c.temperatureC.toInt()} °C, gefühlt ${c.feelsLikeC.toInt()} °C, ")
            .append(WeatherCodes.describe(c.weatherCode)).append(", Wind ${c.windKmh.toInt()} km/h")
        c.windDirectionDeg?.let { sb.append(" aus ").append(WeatherCodes.windDirection(it)) }
        sb.append(", Luftfeuchtigkeit ${c.humidityPct} %.")

        val wantsWindow = whenWord.isNotBlank() || summary != null
        if (summary != null && wantsWindow) {
            sb.append("\nFür ${summary.windowLabel}: ")
                .append("${summary.tempMinC.toInt()} bis ${summary.tempMaxC.toInt()} °C ")
                .append("(gefühlt ${summary.feelsLikeMinC.toInt()} bis ${summary.feelsLikeMaxC.toInt()} °C), ")
                .append("Regenwahrscheinlichkeit bis ${summary.precipProbMaxPct} %, ")
                .append("Niederschlag ca. ${String.format(Locale.GERMAN, "%.1f", summary.precipSumMm)} mm, ")
                .append("Wind bis ${summary.windMaxKmh.toInt()} km/h. ")
                .append(
                    when (summary.trend) {
                        WeatherSummary.Trend.WAERMER -> "Tendenz: wird wärmer."
                        WeatherSummary.Trend.KAELTER -> "Tendenz: wird kälter."
                        WeatherSummary.Trend.GLEICH -> "Tendenz: ähnlich bleibend."
                    }
                )
        } else if (summary == null && whenWord.isNotBlank()) {
            sb.append("\nFür „$whenWord“ liegen keine Stundenwerte vor.")
        }
        forecast.daily.firstOrNull()?.let {
            sb.append("\nHeute insgesamt: ${it.minC.toInt()} bis ${it.maxC.toInt()} °C, ${WeatherCodes.describe(it.weatherCode)}.")
        }
        sb.append("\nWetterwarnungen: Diese Datenquelle liefert keine amtlichen Warnungen – bei Unwetter bitte beim Deutschen Wetterdienst nachsehen.")
        sb.append("\nQuelle: Open-Meteo.com (kostenlos, ohne Konto).")
        return sb.toString()
    }

    private fun formatTime(millis: Long): String =
        java.text.SimpleDateFormat("dd.MM.yyyy HH:mm", Locale.GERMAN).format(java.util.Date(millis))
}
