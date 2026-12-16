package com.nexus.intelligence.music

/**
 * Vertrag für Secret Player – keine erfundene API.
 * Solange Package/Provider unbekannt sind, bleibt die Integration deaktiviert.
 */
object SecretPlayerContract {
    /** Wird gesetzt, sobald der reale Package-Name bekannt ist. */
    const val PACKAGE_NAME: String = ""
    const val ACTION_PLAY: String = "com.secretplayer.action.PLAY"
    const val ACTION_PAUSE: String = "com.secretplayer.action.PAUSE"
    const val EXTRA_TRACK_URI: String = "track_uri"
    const val EXTRA_PLAYLIST_ID: String = "playlist_id"
    fun isConfigured(): Boolean = PACKAGE_NAME.isNotBlank()
}
