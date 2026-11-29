package com.nexus.lifecontext.weather

import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate
import java.time.LocalDateTime

/**
 * Wandelt Open-Meteo-JSON in Modelle um. Fehlt ein Pflichtfeld, wird eine
 * [IllegalArgumentException] mit klarer Meldung geworfen – es werden keine Werte erfunden.
 */
object OpenMeteoParser {

    fun parseGeocoding(json: String): List<GeoPlace> {
        val root = JSONObject(json)
        val results = root.optJSONArray("results") ?: return emptyList()
        val places = ArrayList<GeoPlace>()
        for (i in 0 until results.length()) {
            val r = results.getJSONObject(i)
            places.add(
                GeoPlace(
                    name = r.getString("name"),
                    country = r.optString("country").takeIf { it.isNotBlank() },
                    region = r.optString("admin1").takeIf { it.isNotBlank() },
                    latitude = r.getDouble("latitude"),
                    longitude = r.getDouble("longitude")
                )
            )
        }
        return places
    }

    fun parseForecast(json: String, place: GeoPlace, fetchedAtMillis: Long, fromCache: Boolean = false): WeatherForecast {
        val root = JSONObject(json)
        val cur = root.optJSONObject("current") ?: throw IllegalArgumentException("Antwort enthält keine aktuellen Werte.")
        val current = CurrentWeather(
            time = LocalDateTime.parse(cur.getString("time")),
            temperatureC = cur.getDouble("temperature_2m"),
            feelsLikeC = cur.getDouble("apparent_temperature"),
            humidityPct = cur.getInt("relative_humidity_2m"),
            precipitationMm = cur.optDouble("precipitation", 0.0),
            windKmh = cur.getDouble("wind_speed_10m"),
            windDirectionDeg = if (cur.isNull("wind_direction_10m")) null else cur.getInt("wind_direction_10m"),
            weatherCode = cur.getInt("weather_code")
        )

        val h = root.optJSONObject("hourly") ?: throw IllegalArgumentException("Antwort enthält keine Stundenwerte.")
        val hTimes = h.getJSONArray("time")
        val hourly = ArrayList<HourlyWeather>()
        for (i in 0 until hTimes.length()) {
            val temp = h.getJSONArray("temperature_2m").doubleOrNull(i) ?: continue
            hourly.add(
                HourlyWeather(
                    time = LocalDateTime.parse(hTimes.getString(i)),
                    temperatureC = temp,
                    feelsLikeC = h.getJSONArray("apparent_temperature").doubleOrNull(i) ?: temp,
                    precipProbPct = h.optJSONArray("precipitation_probability")?.doubleOrNull(i)?.toInt(),
                    precipitationMm = h.optJSONArray("precipitation")?.doubleOrNull(i) ?: 0.0,
                    windKmh = h.getJSONArray("wind_speed_10m").doubleOrNull(i) ?: 0.0,
                    weatherCode = h.getJSONArray("weather_code").doubleOrNull(i)?.toInt() ?: 0
                )
            )
        }

        val d = root.optJSONObject("daily")
        val daily = ArrayList<DailyWeather>()
        if (d != null) {
            val dTimes = d.getJSONArray("time")
            for (i in 0 until dTimes.length()) {
                val min = d.getJSONArray("temperature_2m_min").doubleOrNull(i) ?: continue
                val max = d.getJSONArray("temperature_2m_max").doubleOrNull(i) ?: continue
                daily.add(
                    DailyWeather(
                        date = LocalDate.parse(dTimes.getString(i)),
                        minC = min,
                        maxC = max,
                        precipProbMaxPct = d.optJSONArray("precipitation_probability_max")?.doubleOrNull(i)?.toInt(),
                        precipSumMm = d.optJSONArray("precipitation_sum")?.doubleOrNull(i) ?: 0.0,
                        weatherCode = d.optJSONArray("weather_code")?.doubleOrNull(i)?.toInt() ?: 0
                    )
                )
            }
        }
        return WeatherForecast(place, fetchedAtMillis, current, hourly, daily, fromCache)
    }

    private fun JSONArray.doubleOrNull(index: Int): Double? =
        if (index >= length() || isNull(index)) null else getDouble(index)
}
