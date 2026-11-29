package com.nexus.browser

import com.nexus.core.result.NexusResult

/** Öffnet Webseiten sichtbar im Browser des Benutzers. */
interface BrowserOpener {
    fun isInstalled(): Boolean
    fun open(url: String): NexusResult<Unit>
    fun searchUrl(query: String): String
}

/** Lesender und klickender Zugriff auf den sichtbaren Browser. Echte Implementierung: Bedienungshilfe-Dienst. */
interface BrowserDriver {
    /** true, wenn der Bedienungshilfe-Dienst vom Benutzer aktiviert und verbunden ist. */
    val isConnected: Boolean

    /** Sichtbare Texte der aktuellen Brave-Seite, oder leer, wenn Brave nicht im Vordergrund ist. */
    fun visibleTexts(): List<String>

    /** Inhalt der Adressleiste, falls lesbar. */
    fun currentUrl(): String?

    /** Klickbare Elemente, die wie Suchergebnisse aussehen (Titel). */
    fun resultCandidates(): List<String>

    /** Klickt das Element mit diesem Titel. false = nicht gefunden oder Klick nicht möglich. */
    fun clickByTitle(title: String): Boolean

    fun goBack(): Boolean
}

object BrowserConstants {
    const val BRAVE_PACKAGE = "com.brave.browser"
    const val NOT_INSTALLED =
        "Brave ist nicht installiert (Paket com.brave.browser). Installiere Brave, dann kann ich damit recherchieren."
}
