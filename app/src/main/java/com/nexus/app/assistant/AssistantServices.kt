package com.nexus.app.assistant

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.service.voice.VoiceInteractionService
import android.service.voice.VoiceInteractionSession
import android.service.voice.VoiceInteractionSessionService
import android.speech.RecognitionService
import android.speech.SpeechRecognizer
import com.nexus.app.MainActivity

/**
 * Systemassistent-Anbindung. Android ruft [NexusVoiceInteractionSessionService] auf, wenn der Benutzer NEXUS
 * als „Digitaler Assistent“ gewählt hat und die Assistenten-Geste auslöst. NEXUS öffnet dann den Assistant
 * im Vollbild und startet auf Wunsch die Spracheingabe.
 *
 * Verfügbarkeit: Welche Geste (Home-Taste halten, Kantenwisch, Seitentaste) den Assistenten aufruft, bestimmt
 * Android/One UI – NEXUS kann das nicht selbst festlegen. Auf Samsung-Geräten lässt sich die Seitentaste unter
 * Einstellungen → Erweiterte Funktionen → Seitentaste auf „Digitaler Assistent“ stellen (herstellerabhängig,
 * nicht von NEXUS geprüft).
 */
class NexusVoiceInteractionService : VoiceInteractionService()

class NexusVoiceInteractionSessionService : VoiceInteractionSessionService() {
    override fun onNewSession(args: Bundle?): VoiceInteractionSession = NexusSession(this)
}

private class NexusSession(context: Context) : VoiceInteractionSession(context) {
    override fun onShow(args: Bundle?, showFlags: Int) {
        super.onShow(args, showFlags)
        val intent = Intent(context, MainActivity::class.java)
            .setAction(MainActivity.ACTION_ASSIST_START)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        startAssistantActivity(intent)
        hide()
    }
}

/**
 * Android verlangt für Sprachassistenten einen deklarierten Erkennungsdienst. NEXUS stellt anderen Apps
 * KEINE Spracherkennung bereit und meldet das ehrlich als Fehler. (Die eigene Spracheingabe im Assistant
 * nutzt den Android-Standarddienst über [SpeechRecognizer].)
 */
class NexusRecognitionService : RecognitionService() {
    override fun onStartListening(recognizerIntent: Intent?, listener: Callback?) {
        listener?.error(SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE)
    }

    override fun onCancel(listener: Callback?) = Unit

    override fun onStopListening(listener: Callback?) = Unit
}
