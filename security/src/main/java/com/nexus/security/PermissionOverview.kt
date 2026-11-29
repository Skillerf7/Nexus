package com.nexus.security

import android.Manifest
import android.app.role.RoleManager
import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.provider.Settings
import androidx.core.content.ContextCompat

/** Eine sicherheitsrelevante Berechtigung bzw. Fähigkeit, die der Benutzer bewusst aktivieren muss. */
data class PermissionStatus(
    val id: String,
    val title: String,
    val explanation: String,
    val granted: Boolean
)

/**
 * Zeigt dem Benutzer jederzeit, was NEXUS gerade darf. Es wird nur gelesen – Berechtigungen werden hier
 * nie selbst erteilt; das passiert ausschließlich durch den Benutzer (Systemdialog bzw. Systemeinstellungen).
 */
class PermissionOverview(private val context: Context) {

    fun microphoneGranted(): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

    fun locationGranted(): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED

    /** Ist NEXUS' Bedienungshilfe-Dienst unter Einstellungen → Bedienungshilfen eingeschaltet? */
    fun accessibilityEnabled(serviceClassName: String): Boolean {
        val enabled = Settings.Secure.getString(context.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
            ?: return false
        val expected = ComponentName(context.packageName, serviceClassName)
        return enabled.split(':').any { entry ->
            ComponentName.unflattenFromString(entry) == expected
        }
    }

    fun assistantRoleHeld(): Boolean {
        val roles = context.getSystemService(Context.ROLE_SERVICE) as? RoleManager ?: return false
        return roles.isRoleAvailable(RoleManager.ROLE_ASSISTANT) && roles.isRoleHeld(RoleManager.ROLE_ASSISTANT)
    }

    fun list(accessibilityServiceClass: String): List<PermissionStatus> = listOf(
        PermissionStatus(
            "microphone", "Mikrofon",
            "Nur für die Spracheingabe, wenn du das Mikrofon-Symbol im Assistant tippst. Keine Aufnahme im Hintergrund.",
            microphoneGranted()
        ),
        PermissionStatus(
            "location", "Standort (grob)",
            "Nur für „Wetter hier“. Einmalige Abfrage auf Anfrage, keine Dauerüberwachung. Orte kannst du immer auch eintippen.",
            locationGranted()
        ),
        PermissionStatus(
            "accessibility", "Browser-Steuerung (Bedienungshilfe)",
            "Erlaubt NEXUS, Brave sichtbar zu lesen und Suchergebnisse zu öffnen. Nur Brave, nur während einer Recherche.",
            accessibilityEnabled(accessibilityServiceClass)
        ),
        PermissionStatus(
            "assistant", "Standard-Assistent",
            "Macht NEXUS zum digitalen Assistenten (Assistenten-Geste). Wird in den Android-Einstellungen gewählt.",
            assistantRoleHeld()
        )
    )
}
