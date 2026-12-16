package com.nexus.device

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Build
import android.os.Environment
import android.os.StatFs
import com.nexus.core.logging.NexusLogger
import com.nexus.core.result.NexusResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Echte Geräteinformationen – keine simulierten Werte.
 * Alle Daten kommen direkt von Android System Services.
 */
class DeviceInfoProvider(private val context: Context) {

    data class DeviceInfo(
        val model: String,
        val manufacturer: String,
        val androidVersion: String,
        val apiLevel: Int,
        val securityPatch: String?,
        val hardware: String?,
        val board: String?,
        val bootloader: String?,
        val display: String?,
        val fingerprint: String?
    )

    data class BatteryInfo(
        val level: Int,                 // 0-100
        val isCharging: Boolean,
        val status: String,
        val health: String,
        val plugged: String,
        val temperatureC: Float?,       // in °C
        val voltageMv: Int?,
        val technology: String?
    )

    data class MemoryInfo(
        val totalMb: Long,
        val availableMb: Long,
        val thresholdMb: Long,
        val lowMemory: Boolean
    )

    data class StorageInfo(
        val totalMb: Long,
        val availableMb: Long,
        val usedMb: Long
    )

    suspend fun getDeviceInfo(): NexusResult<DeviceInfo> = withContext(Dispatchers.IO) {
        try {
            val info = DeviceInfo(
                model = Build.MODEL,
                manufacturer = Build.MANUFACTURER,
                androidVersion = Build.VERSION.RELEASE,
                apiLevel = Build.VERSION.SDK_INT,
                securityPatch = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) Build.VERSION.SECURITY_PATCH else null,
                hardware = Build.HARDWARE,
                board = Build.BOARD,
                bootloader = Build.BOOTLOADER,
                display = Build.DISPLAY,
                fingerprint = Build.FINGERPRINT
            )
            NexusResult.success(info)
        } catch (e: Exception) {
            NexusLogger.e(e, "Failed to read device info")
            NexusResult.error("Geräteinformationen konnten nicht gelesen werden", e)
        }
    }

    suspend fun getBatteryInfo(): NexusResult<BatteryInfo> = withContext(Dispatchers.IO) {
        try {
            val intent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
                ?: return@withContext NexusResult.error("Battery Intent nicht verfügbar")

            val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
            val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, 100)
            val pct = if (level >= 0 && scale > 0) (level * 100 / scale) else -1

            val status = when (intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1)) {
                BatteryManager.BATTERY_STATUS_CHARGING -> "Charging"
                BatteryManager.BATTERY_STATUS_DISCHARGING -> "Discharging"
                BatteryManager.BATTERY_STATUS_FULL -> "Full"
                BatteryManager.BATTERY_STATUS_NOT_CHARGING -> "Not Charging"
                else -> "Unknown"
            }

            val health = when (intent.getIntExtra(BatteryManager.EXTRA_HEALTH, -1)) {
                BatteryManager.BATTERY_HEALTH_GOOD -> "Good"
                BatteryManager.BATTERY_HEALTH_OVERHEAT -> "Overheat"
                BatteryManager.BATTERY_HEALTH_DEAD -> "Dead"
                BatteryManager.BATTERY_HEALTH_OVER_VOLTAGE -> "Over Voltage"
                BatteryManager.BATTERY_HEALTH_COLD -> "Cold"
                else -> "Unknown"
            }

            val plugged = when (intent.getIntExtra(BatteryManager.EXTRA_PLUGGED, -1)) {
                BatteryManager.BATTERY_PLUGGED_AC -> "AC"
                BatteryManager.BATTERY_PLUGGED_USB -> "USB"
                BatteryManager.BATTERY_PLUGGED_WIRELESS -> "Wireless"
                else -> "None"
            }

            val temp = intent.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, Int.MIN_VALUE)
            val temperatureC = if (temp != Int.MIN_VALUE) temp / 10f else null

            val voltage = intent.getIntExtra(BatteryManager.EXTRA_VOLTAGE, -1).takeIf { it > 0 }
            val tech = intent.getStringExtra(BatteryManager.EXTRA_TECHNOLOGY)

            val info = BatteryInfo(
                level = pct,
                isCharging = status == "Charging" || status == "Full",
                status = status,
                health = health,
                plugged = plugged,
                temperatureC = temperatureC,
                voltageMv = voltage,
                technology = tech
            )
            NexusResult.success(info)
        } catch (e: Exception) {
            NexusLogger.e(e, "Failed to read battery info")
            NexusResult.error("Akkuinformationen nicht verfügbar", e)
        }
    }

    suspend fun getMemoryInfo(): NexusResult<MemoryInfo> = withContext(Dispatchers.IO) {
        try {
            val am = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
            val mi = ActivityManager.MemoryInfo()
            am.getMemoryInfo(mi)

            val totalMb = mi.totalMem / (1024 * 1024)
            val availMb = mi.availMem / (1024 * 1024)
            val thresholdMb = mi.threshold / (1024 * 1024)

            NexusResult.success(
                MemoryInfo(
                    totalMb = totalMb,
                    availableMb = availMb,
                    thresholdMb = thresholdMb,
                    lowMemory = mi.lowMemory
                )
            )
        } catch (e: Exception) {
            NexusLogger.e(e, "Failed to read memory info")
            NexusResult.error("Speicherinformationen nicht verfügbar", e)
        }
    }

    suspend fun getStorageInfo(): NexusResult<StorageInfo> = withContext(Dispatchers.IO) {
        try {
            val path = Environment.getDataDirectory()
            val stat = StatFs(path.path)
            val total = stat.totalBytes / (1024 * 1024)
            val available = stat.availableBytes / (1024 * 1024)
            val used = total - available

            NexusResult.success(
                StorageInfo(
                    totalMb = total,
                    availableMb = available,
                    usedMb = used
                )
            )
        } catch (e: Exception) {
            NexusLogger.e(e, "Failed to read storage info")
            NexusResult.error("Speicherplatzinformationen nicht verfügbar", e)
        }
    }

    data class SensorInfo(
        val name: String,
        val type: Int,
        val vendor: String?,
        val version: Int,
        val maxRange: Float,
        val resolution: Float,
        val powerMa: Float
    )

    suspend fun getAvailableSensors(): NexusResult<List<SensorInfo>> = withContext(Dispatchers.IO) {
        try {
            val sm = context.getSystemService(Context.SENSOR_SERVICE) as android.hardware.SensorManager
            val sensors = sm.getSensorList(android.hardware.Sensor.TYPE_ALL)
            val list = sensors.map { s ->
                SensorInfo(
                    name = s.name,
                    type = s.type,
                    vendor = s.vendor,
                    version = s.version,
                    maxRange = s.maximumRange,
                    resolution = s.resolution,
                    powerMa = s.power
                )
            }
            NexusResult.success(list)
        } catch (e: Exception) {
            NexusLogger.e(e, "Failed to list sensors")
            NexusResult.error("Sensorliste nicht verfügbar", e)
        }
    }
}
