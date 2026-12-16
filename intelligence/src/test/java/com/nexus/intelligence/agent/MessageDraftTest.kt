package com.nexus.intelligence.agent

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MessageDraftTest {
    private val recognizer = RuleBasedIntentRecognizer()
    private fun one(input: String) = recognizer.recognizeText(input).single()

    @Test fun message_to_name_without_text_asks_later() {
        val i = one("Nachricht an jason schreiben")
        assertEquals("whatsapp.send", i.name)
        assertEquals("jason", i.params["name"]); assertTrue(i.params["message"].isNullOrBlank()) // fehlt -> Planer fragt nach
    }

    @Test fun message_with_colon_carries_the_text() {
        val i = one("Schreib eine Nachricht an Jason: bin gleich da")
        assertEquals("whatsapp.send", i.name)
        assertEquals("Jason", i.params["name"]); assertEquals("bin gleich da", i.params["message"])
    }

    @Test fun message_with_dass_carries_the_text() {
        val i = one("Schick eine Nachricht an Max Mustermann dass ich später komme")
        assertEquals("Max Mustermann", i.params["name"]); assertEquals("ich später komme", i.params["message"])
    }

    @Test fun message_without_recipient_asks_for_recipient() {
        val i = one("Nachricht schreiben")
        assertEquals("whatsapp.send", i.name); assertTrue(i.params["name"].isNullOrBlank()) // fehlt -> Planer fragt „An wen?“
    }

    @Test fun news_words_are_not_messages() {
        assertTrue(recognizer.recognizeText("Was sind die Nachrichten heute").none { it.name == "whatsapp.send" })
    }
}
