package com.nexus.intelligence.tools
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import com.nexus.intelligence.agent.*
import com.nexus.intelligence.contacts.*
import com.nexus.intelligence.context.PersonalContextEngine

class WhatsAppTool(
    private val context: Context,
    private val directory: AndroidContactDirectory,
    private val contextEngine: PersonalContextEngine
) : Tool {
    override val id = "whatsapp"
    override val displayName = "WhatsApp"
    override val actions = listOf(
        ToolActionSpec("resolve", "Kontakt auflösen", listOf(ParamSpec("name", "Name", true)), ActionRisk.READ),
        ToolActionSpec(
            "send", "Nachricht an WhatsApp übergeben (Bestätigung erforderlich)",
            listOf(ParamSpec("name", "Kontakt", true, "An wen?"), ParamSpec("message", "Nachricht", true, "Was soll ich schreiben?"), ParamSpec("phone", "Nummer falls gewählt", false)),
            ActionRisk.EXTERNAL_SEND
        ),
        ToolActionSpec("recent_incoming", "Zuletzt erfasste WhatsApp-Benachrichtigungen", emptyList(), ActionRisk.READ),
        ToolActionSpec("status", "WhatsApp-Verfügbarkeit", emptyList(), ActionRisk.READ)
    )
    override suspend fun execute(call: ToolCall): ToolResult = when (call.action) {
        "status" -> {
            val installed = isInstalled()
            ToolResult.Success(
                if (installed) "WhatsApp installiert. Senden nur nach Bestätigung via Intent."
                else "WhatsApp ist nicht installiert."
            )
        }
        "resolve" -> resolve(call.params["name"].orEmpty())
        "send" -> send(call.params)
        "recent_incoming" -> {
            val items = contextEngine.recentIncoming().filter { it.packageName.contains("whatsapp", true) }
            if (items.isEmpty()) ToolResult.Success("Keine erfassten WhatsApp-Benachrichtigungen (Notification-Zugriff nötig).")
            else ToolResult.Success(items.take(15).joinToString("\n") { "• ${it.title}: ${it.textSummary}" })
        }
        else -> ToolResult.Failure(FailureKind.UNAVAILABLE, "Unbekannte Aktion")
    }

    private fun isInstalled(): Boolean = try {
        context.packageManager.getPackageInfo("com.whatsapp", 0); true
    } catch (_: Exception) {
        try { context.packageManager.getPackageInfo("com.whatsapp.w4b", 0); true } catch (_: Exception) { false }
    }

    private fun resolve(name: String): ToolResult {
        if (name.isBlank()) return ToolResult.Failure(FailureKind.INVALID_PARAMS, "Name fehlt")
        return try {
            when (val r = ContactResolver.resolve(name, directory.loadAll())) {
                is ContactResolution.Unique -> ToolResult.Success(
                    "Kontakt: ${r.match.displayName}, Tel: ${r.match.phoneNumbers.first().number}",
                    mapOf("name" to r.match.displayName, "phone" to r.match.phoneNumbers.first().number)
                )
                is ContactResolution.NeedPhoneChoice -> ToolResult.Success(
                    "Mehrere Nummern für ${r.match.displayName}: " + r.match.phoneNumbers.joinToString { "${it.label ?: "Tel"} ${it.number}" },
                    mapOf("name" to r.match.displayName)
                )
                is ContactResolution.Ambiguous -> ToolResult.Success(
                    "Mehrdeutig „$name“: " + r.matches.joinToString { it.displayName }
                )
                is ContactResolution.NotFound -> ToolResult.Failure(FailureKind.NOT_FOUND, "Kein Kontakt „$name“")
            }
        } catch (e: SecurityException) {
            ToolResult.Failure(FailureKind.PERMISSION_MISSING, "Kontakte lesen nicht erlaubt.", permission = "android.permission.READ_CONTACTS")
        }
    }

    private suspend fun send(params: Map<String, String>): ToolResult {
        val name = params["name"].orEmpty().trim()
        val message = params["message"].orEmpty().trim()
        if (message.isBlank()) return ToolResult.Failure(FailureKind.INVALID_PARAMS, "Nachricht leer – nichts wird gesendet.")
        if (!isInstalled()) return ToolResult.Failure(FailureKind.UNAVAILABLE, "WhatsApp nicht installiert.")
        val phone = params["phone"]?.takeIf { it.isNotBlank() } ?: run {
            if (name.isBlank()) return ToolResult.Failure(FailureKind.INVALID_PARAMS, "Empfänger fehlt")
            try {
                when (val r = ContactResolver.resolve(name, directory.loadAll())) {
                    is ContactResolution.Unique -> r.match.phoneNumbers.first().number
                    is ContactResolution.NeedPhoneChoice -> return ToolResult.Failure(FailureKind.INVALID_PARAMS, "Nummer wählen: " + r.match.phoneNumbers.joinToString { it.number })
                    is ContactResolution.Ambiguous -> return ToolResult.Failure(FailureKind.INVALID_PARAMS, "Mehrdeutig: " + r.matches.joinToString { it.displayName })
                    is ContactResolution.NotFound -> return ToolResult.Failure(FailureKind.NOT_FOUND, "Kontakt nicht gefunden")
                }
            } catch (e: SecurityException) {
                return ToolResult.Failure(FailureKind.PERMISSION_MISSING, "Kontakte lesen nicht erlaubt.", permission = "android.permission.READ_CONTACTS")
            }
        }
        val digits = phone.filter { it.isDigit() }
        val uri = Uri.parse("https://api.whatsapp.com/send?phone=$digits&text=${Uri.encode(message)}")
        val intent = Intent(Intent.ACTION_VIEW, uri).apply {
            setPackage(if (isPackage("com.whatsapp")) "com.whatsapp" else "com.whatsapp.w4b")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return try {
            if (intent.resolveActivity(context.packageManager) == null) {
                ToolResult.Failure(FailureKind.UNAVAILABLE, "WhatsApp-Intent nicht auflösbar.")
            } else {
                context.startActivity(intent)
                contextEngine.recordEvent("whatsapp_intent", "Intent an $digits (${message.take(40)})")
                ToolResult.Success(
                    "WhatsApp geöffnet für $phone. Senden erfolgt erst in WhatsApp durch dich.",
                    mapOf("phone" to phone)
                )
            }
        } catch (e: Exception) {
            ToolResult.Failure(FailureKind.EXECUTION_ERROR, e.message ?: "Intent fehlgeschlagen")
        }
    }
    private fun isPackage(pkg: String) = try { context.packageManager.getPackageInfo(pkg, 0); true } catch (_: Exception) { false }
}
