package com.nexus.lifecontext.location

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import android.os.CancellationSignal
import androidx.core.content.ContextCompat
import com.nexus.core.result.NexusResult
import com.nexus.lifecontext.weather.GeoPlace
import kotlinx.coroutines.suspendCancellableCoroutine
import java.util.concurrent.Executors
import kotlin.coroutines.resume

/**
 * Einmalige Standortabfrage – nur mit ausdrücklich erteilter Berechtigung, nur auf Anfrage,
 * keine dauerhafte Überwachung. Es wird der grobe Netzwerkstandort verwendet.
 */
class DeviceLocationProvider(private val context: Context) {

    fun hasPermission(): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED

    @SuppressLint("MissingPermission")
    suspend fun currentPlace(): NexusResult<GeoPlace> {
        if (!hasPermission()) {
            return NexusResult.error(
                "Der Standortzugriff ist nicht erlaubt. Aktiviere ihn unter Einstellungen → Berechtigungen, " +
                    "oder nenne mir den Ort.",
                code = "PERMISSION_LOCATION"
            )
        }
        val manager = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
            ?: return NexusResult.error("Der Standortdienst ist auf diesem Gerät nicht verfügbar.")
        val provider = when {
            manager.isProviderEnabled(LocationManager.NETWORK_PROVIDER) -> LocationManager.NETWORK_PROVIDER
            manager.isProviderEnabled(LocationManager.GPS_PROVIDER) -> LocationManager.GPS_PROVIDER
            else -> return NexusResult.error("Die Standortdienste des Geräts sind ausgeschaltet. Nenne mir stattdessen den Ort.")
        }
        return try {
            val fresh = requestFreshLocation(manager, provider)
            val location: Location? = fresh ?: manager.getLastKnownLocation(provider)

            if (location == null) {
                NexusResult.error("Der aktuelle Standort konnte nicht bestimmt werden. Nenne mir den Ort.")
            } else {
                NexusResult.success(GeoPlace("Aktueller Standort", null, null, location.latitude, location.longitude))
            }
        } catch (e: SecurityException) {
            NexusResult.error("Der Standortzugriff wurde verweigert.", e, "PERMISSION_LOCATION")
        }
    }

    @SuppressLint("MissingPermission")
    private suspend fun requestFreshLocation(manager: LocationManager, provider: String): Location? {
        val executor = Executors.newSingleThreadExecutor()
        try {
            return suspendCancellableCoroutine<Location?> { cont ->
                val signal = CancellationSignal()
                cont.invokeOnCancellation { signal.cancel() }
                manager.getCurrentLocation(provider, signal, executor) { loc ->
                    if (cont.isActive) cont.resume(loc)
                }
            }
        } finally {
            executor.shutdown()
        }
    }
}
