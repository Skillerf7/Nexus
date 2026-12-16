package com.nexus.network

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.wifi.WifiManager
import com.nexus.core.logging.NexusLogger
import com.nexus.core.result.NexusResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.InetAddress

class NetworkDiagnostics(private val context: Context) {

    data class ConnectionInfo(
        val isConnected: Boolean,
        val transport: String,
        val hasInternet: Boolean,
        val wifiSsid: String?,
        val linkSpeedMbps: Int?,
        val rssi: Int?
    )

    suspend fun getConnectionInfo(): NexusResult<ConnectionInfo> = withContext(Dispatchers.IO) {
        try {
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
            val network = cm.activeNetwork
            val caps = network?.let { cm.getNetworkCapabilities(it) }

            val transport = when {
                caps == null -> "None"
                caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "WiFi"
                caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "Cellular"
                caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "Ethernet"
                else -> "Other"
            }

            val hasInternet = caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
                    && caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)

            var ssid: String? = null
            var linkSpeed: Int? = null
            var rssi: Int? = null
            if (transport == "WiFi") {
                try {
                    @Suppress("DEPRECATION")
                    val wm = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
                    @Suppress("DEPRECATION")
                    val info = wm.connectionInfo
                    ssid = info?.ssid?.trim('"')
                    linkSpeed = info?.linkSpeed
                    rssi = info?.rssi
                } catch (e: Exception) {
                    NexusLogger.w("WiFi details limited: ${e.message}")
                }
            }

            NexusResult.success(
                ConnectionInfo(
                    isConnected = network != null,
                    transport = transport,
                    hasInternet = hasInternet,
                    wifiSsid = ssid,
                    linkSpeedMbps = linkSpeed,
                    rssi = rssi
                )
            )
        } catch (e: Exception) {
            NexusLogger.e(e, "Network info failed")
            NexusResult.error("Netzwerkinfo nicht verfügbar", e)
        }
    }

    suspend fun pingHost(host: String = "8.8.8.8", timeoutMs: Int = 3000): NexusResult<Long> =
        withContext(Dispatchers.IO) {
            try {
                val start = System.currentTimeMillis()
                val reachable = InetAddress.getByName(host).isReachable(timeoutMs)
                val latency = System.currentTimeMillis() - start
                if (reachable) NexusResult.success(latency)
                else NexusResult.error("Host nicht erreichbar")
            } catch (e: Exception) {
                NexusResult.error("Ping fehlgeschlagen: ${e.message}", e)
            }
        }
}
