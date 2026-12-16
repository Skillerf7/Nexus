package com.nexus.lifecontext.weather

import com.nexus.core.result.NexusResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/**
 * Netzwerkzugriff auf Open-Meteo (Geocoding + Vorhersage).
 *
 * Nutzungsbedingungen (Stand der Prüfung: Dokumentation von open-meteo.com): kostenlos für nicht-kommerzielle
 * Nutzung, kein API-Schlüssel, Obergrenze von etwa 10.000 Abrufen pro Tag, Namensnennung (CC BY 4.0).
 * Diese App ruft nur auf ausdrückliche Anfrage des Benutzers ab (plus optionales Tagesbriefing) und nennt die Quelle.
 */
interface WeatherApi {
    suspend fun geocode(query: String): NexusResult<List<GeoPlace>>
    suspend fun fetchRaw(place: GeoPlace): NexusResult<String>
}

class OpenMeteoClient : WeatherApi {

    override suspend fun geocode(query: String): NexusResult<List<GeoPlace>> {
        val url = "https://geocoding-api.open-meteo.com/v1/search?name=" +
            URLEncoder.encode(query, "UTF-8") + "&count=5&language=de&format=json"
        return when (val raw = get(url)) {
            is NexusResult.Success -> try {
                NexusResult.success(OpenMeteoParser.parseGeocoding(raw.data))
            } catch (e: Exception) {
                NexusResult.error("Die Ortssuche lieferte eine unlesbare Antwort.", e)
            }
            is NexusResult.Error -> raw
            NexusResult.Loading -> NexusResult.error("Ortssuche nicht abgeschlossen.")
        }
    }

    override suspend fun fetchRaw(place: GeoPlace): NexusResult<String> {
        val url = "https://api.open-meteo.com/v1/forecast" +
            "?latitude=${place.latitude}&longitude=${place.longitude}" +
            "&current=temperature_2m,apparent_temperature,relative_humidity_2m,precipitation,weather_code,wind_speed_10m,wind_direction_10m" +
            "&hourly=temperature_2m,apparent_temperature,precipitation_probability,precipitation,weather_code,wind_speed_10m" +
            "&daily=weather_code,temperature_2m_max,temperature_2m_min,precipitation_sum,precipitation_probability_max" +
            "&timezone=auto&forecast_days=3&wind_speed_unit=kmh"
        return get(url)
    }

    private suspend fun get(url: String): NexusResult<String> = withContext(Dispatchers.IO) {
        var connection: HttpURLConnection? = null
        try {
            connection = (URL(url).openConnection() as HttpURLConnection).apply {
                connectTimeout = TIMEOUT_MS
                readTimeout = TIMEOUT_MS
                requestMethod = "GET"
                setRequestProperty("User-Agent", "NEXUS-Android (persönliche, nicht-kommerzielle App)")
                setRequestProperty("Accept", "application/json")
            }
            val code = connection.responseCode
            if (code == 429) {
                return@withContext NexusResult.error("Open-Meteo meldet zu viele Anfragen (HTTP 429). Bitte später erneut versuchen.", code = "HTTP_429")
            }
            if (code !in 200..299) {
                return@withContext NexusResult.error("Der Wetterdienst antwortete mit HTTP $code.", code = "HTTP_$code")
            }
            NexusResult.success(connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() })
        } catch (e: IOException) {
            NexusResult.error("Keine Verbindung zum Wetterdienst (${e.javaClass.simpleName}).", e, "NETWORK")
        } catch (e: SecurityException) {
            NexusResult.error("Internetzugriff nicht erlaubt.", e, "NETWORK")
        } finally {
            connection?.disconnect()
        }
    }

    private companion object {
        const val TIMEOUT_MS = 10_000
    }
}
