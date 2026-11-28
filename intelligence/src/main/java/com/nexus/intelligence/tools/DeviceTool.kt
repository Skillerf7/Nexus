package com.nexus.intelligence.tools

import com.nexus.device.DeviceInfoProvider
import com.nexus.intelligence.agent.FailureKind
import com.nexus.intelligence.agent.Tool
import com.nexus.intelligence.agent.ToolActionSpec
import com.nexus.intelligence.agent.ToolCall
import com.nexus.intelligence.agent.ToolResult
import java.util.Locale

/** Liest echte Gerätedaten über [DeviceInfoProvider]. Nur lesend, keine Berechtigungen nötig. */
class DeviceTool(private val provider: DeviceInfoProvider) : Tool {

    override val id = "device"
    override val displayName = "Gerät"

    override val actions = listOf(
        ToolActionSpec("battery", "Akkustand, Ladezustand und Temperatur anzeigen", examples = listOf("Wie voll ist der Akku?")),
        ToolActionSpec("memory", "Freien und gesamten Arbeitsspeicher anzeigen", examples = listOf("Wie viel RAM ist frei?")),
        ToolActionSpec("storage", "Freien und gesamten Speicherplatz anzeigen", examples = listOf("Wie viel Speicher habe ich noch?")),
        ToolActionSpec("info", "Modell, Android-Version und Sicherheitspatch anzeigen", examples = listOf("Zeig mir die Geräteinformationen"))
    )

    override suspend fun execute(call: ToolCall): ToolResult = when (call.action) {
        "battery" -> provider.getBatteryInfo().toToolResult { b ->
            val level = if (b.level >= 0) "${b.level} %" else "unbekannt"
            val text = StringBuilder("Akku: $level (${statusDe(b.status)}), Zustand: ${healthDe(b.health)}")
            b.temperatureC?.let { text.append(String.format(Locale.GERMAN, ", %.1f °C", it)) }
            text.append(".")
            ToolResult.Success(
                text.toString(),
                mapOf("level" to b.level.toString(), "charging" to b.isCharging.toString())
            )
        }

        "memory" -> provider.getMemoryInfo().toToolResult { m ->
            val warning = if (m.lowMemory) " Der Arbeitsspeicher ist knapp." else ""
            ToolResult.Success(
                "Arbeitsspeicher: ${formatMb(m.availableMb)} frei von ${formatMb(m.totalMb)}.$warning",
                mapOf("availableMb" to m.availableMb.toString(), "totalMb" to m.totalMb.toString())
            )
        }

        "storage" -> provider.getStorageInfo().toToolResult { s ->
            ToolResult.Success(
                "Speicherplatz: ${formatMb(s.availableMb)} frei von ${formatMb(s.totalMb)}.",
                mapOf("availableMb" to s.availableMb.toString(), "totalMb" to s.totalMb.toString())
            )
        }

        "info" -> provider.getDeviceInfo().toToolResult { d ->
            val patch = d.securityPatch?.let { ", Sicherheitspatch $it" } ?: ""
            ToolResult.Success(
                "${d.manufacturer} ${d.model}, Android ${d.androidVersion} (API ${d.apiLevel})$patch.",
                mapOf("model" to d.model, "android" to d.androidVersion)
            )
        }

        else -> ToolResult.Failure(FailureKind.UNAVAILABLE, "Unbekannte Geräte-Aktion: ${call.action}")
    }

    private fun statusDe(status: String): String = when (status.lowercase()) {
        "charging" -> "lädt"
        "discharging" -> "entlädt"
        "full" -> "voll"
        "not charging" -> "lädt nicht"
        else -> "Status unbekannt"
    }

    private fun healthDe(health: String): String = when (health.lowercase()) {
        "good" -> "gut"
        "overheat" -> "überhitzt"
        "dead" -> "defekt"
        "over voltage" -> "Überspannung"
        "cold" -> "zu kalt"
        else -> "unbekannt"
    }
}
