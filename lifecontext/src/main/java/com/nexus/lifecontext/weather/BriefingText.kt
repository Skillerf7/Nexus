package com.nexus.lifecontext.weather

import java.time.LocalDateTime

object BriefingText {

    fun build(forecast: WeatherForecast, now: LocalDateTime): String {
        val greeting = when {
            now.hour < 11 -> "Guten Morgen"
            now.hour < 18 -> "Guten Tag"
            else -> "Guten Abend"
        }
        val c = forecast.current
        val sb = StringBuilder("$greeting. In ${forecast.place.name} haben wir aktuell ${c.temperatureC.toInt()} Grad.")
        if (forecast.fromCache) sb.append(" (Hinweis: keine Verbindung – das sind gespeicherte Daten.)")

        val afternoon = forecast.hourly.firstOrNull {
            it.time.toLocalDate() == c.time.toLocalDate() && it.time.hour == 15
        }
        if (afternoon != null && c.time.hour < 15) {
            sb.append(" Heute Nachmittag werden ungefähr ${afternoon.temperatureC.toInt()} Grad erwartet.")
        }
        val window = forecast.hourly.filter { !it.time.isBefore(c.time.withMinute(0)) && it.time.isBefore(c.time.plusHours(12)) }
        val maxProb = window.maxOfOrNull { it.precipProbPct ?: 0 } ?: 0
        when {
            maxProb >= 50 -> sb.append(" Es kann zeitweise regnen.")
            maxProb >= 30 -> sb.append(" Ein Schauer ist möglich.")
        }
        return sb.toString()
    }
}
