package com.nexus.lifecontext.weather

import com.nexus.core.logging.NexusLogger
import com.nexus.core.result.NexusResult
import com.nexus.database.dao.SavedLocationDao
import com.nexus.database.dao.WeatherSnapshotDao
import com.nexus.database.entity.SavedLocationEntity
import com.nexus.database.entity.WeatherSnapshotEntity
import kotlinx.coroutines.flow.Flow

/**
 * Ortsauflösung, Wetterabruf und lokaler Cache.
 * Bei fehlender Verbindung werden NUR echte, zuvor abgerufene Daten gezeigt – mit Kennzeichnung [WeatherForecast.fromCache].
 */
class WeatherRepository(
    private val api: WeatherApi,
    private val locations: SavedLocationDao,
    private val snapshots: WeatherSnapshotDao,
    private val clock: () -> Long = { System.currentTimeMillis() }
) {

    fun observeSavedPlaces(): Flow<List<SavedLocationEntity>> = locations.observeAll()

    suspend fun savedPlaces(): List<SavedLocationEntity> = locations.getAll()

    suspend fun home(): SavedLocationEntity? = locations.getHome()

    /** Löst einen vom Benutzer genannten Ort auf: erst gespeicherte Orte, dann Geocoding. */
    suspend fun resolve(query: String): NexusResult<GeoPlace> {
        val name = query.trim()
        if (name.isEmpty()) return NexusResult.error("Es wurde kein Ort angegeben.")
        locations.findByName(name)?.let {
            return NexusResult.success(GeoPlace(it.name, it.country, null, it.latitude, it.longitude))
        }
        return when (val result = api.geocode(name)) {
            is NexusResult.Success -> {
                val first = result.data.firstOrNull()
                if (first == null) {
                    NexusResult.error("Den Ort „$name“ habe ich nicht gefunden.", code = "NOT_FOUND")
                } else {
                    NexusResult.success(first)
                }
            }
            is NexusResult.Error -> result
            NexusResult.Loading -> NexusResult.error("Ortssuche nicht abgeschlossen.")
        }
    }

    suspend fun resolveHome(): NexusResult<GeoPlace> {
        val home = locations.getHome()
            ?: return NexusResult.error(
                "Es ist kein Ort angegeben und kein Standardort gespeichert. Sag zum Beispiel „Wetter in Hamm“ " +
                    "oder „Speichere Hamm als meinen Ort“.",
                code = "NO_LOCATION"
            )
        return NexusResult.success(GeoPlace(home.name, home.country, null, home.latitude, home.longitude))
    }

    suspend fun forecast(place: GeoPlace): NexusResult<WeatherForecast> {
        val now = clock()
        return when (val raw = api.fetchRaw(place)) {
            is NexusResult.Success -> try {
                val parsed = OpenMeteoParser.parseForecast(raw.data, place, now)
                try {
                    snapshots.insert(
                        WeatherSnapshotEntity(
                            locationName = place.name,
                            latitude = place.latitude,
                            longitude = place.longitude,
                            fetchedAt = now,
                            source = "open-meteo.com",
                            summary = "${parsed.current.temperatureC.toInt()} °C, ${WeatherCodes.describe(parsed.current.weatherCode)}",
                            payloadJson = raw.data
                        )
                    )
                    snapshots.deleteOlderThan(now - RETENTION_MS)
                } catch (e: Exception) {
                    NexusLogger.w("Wetter-Cache konnte nicht gespeichert werden: ${e.message}")
                }
                NexusResult.success(parsed)
            } catch (e: Exception) {
                NexusResult.error("Die Wetterdaten waren unlesbar: ${e.message}", e)
            }
            is NexusResult.Error -> fromCache(place, raw)
            NexusResult.Loading -> NexusResult.error("Wetterabruf nicht abgeschlossen.")
        }
    }

    private suspend fun fromCache(place: GeoPlace, failure: NexusResult.Error): NexusResult<WeatherForecast> {
        val cached = try {
            snapshots.latestFor(place.name)
        } catch (e: Exception) {
            null
        } ?: return NexusResult.error(
            "${failure.message} Es sind auch keine gespeicherten Wetterdaten für ${place.name} vorhanden.",
            failure.cause,
            failure.code
        )
        return try {
            NexusResult.success(OpenMeteoParser.parseForecast(cached.payloadJson, place, cached.fetchedAt, fromCache = true))
        } catch (e: Exception) {
            NexusResult.error("${failure.message} Die gespeicherten Daten sind unlesbar.", e)
        }
    }

    /** Speichert einen Ort. [asHome] macht ihn zum Standardort (der bisherige wird zum Favoriten). */
    suspend fun savePlace(place: GeoPlace, asHome: Boolean): Long {
        if (asHome) locations.demoteHome()
        locations.findByName(place.name)?.let { locations.delete(it.id) }
        return locations.insert(
            SavedLocationEntity(
                name = place.name,
                latitude = place.latitude,
                longitude = place.longitude,
                country = place.country,
                role = if (asHome) "HOME" else "FAVORITE",
                createdAt = clock()
            )
        )
    }

    suspend fun deletePlace(id: Long) = locations.delete(id)

    private companion object {
        const val RETENTION_MS = 7L * 24 * 60 * 60 * 1000
    }
}
