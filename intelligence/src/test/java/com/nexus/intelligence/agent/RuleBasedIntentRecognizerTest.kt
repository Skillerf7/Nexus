package com.nexus.intelligence.agent

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RuleBasedIntentRecognizerTest {

    private val recognizer = RuleBasedIntentRecognizer()

    private fun names(input: String) = recognizer.recognizeText(input).map { it.name }

    @Test fun battery_question() {
        assertEquals(listOf("device.battery"), names("Wie voll ist der Akku?"))
    }

    @Test fun storage_question() {
        assertEquals(listOf("device.storage"), names("Wie viel Speicher habe ich noch?"))
    }

    @Test fun ram_question() {
        assertEquals(listOf("device.memory"), names("Wie viel RAM ist frei?"))
    }

    @Test fun arbeitsspeicher_is_memory_not_storage() {
        assertEquals(listOf("device.memory"), names("Wie viel Arbeitsspeicher ist frei?"))
    }

    @Test fun no_substring_false_positives() {
        assertTrue(names("Zeig mir das Programm").isEmpty())
        assertTrue(names("Kamera").isEmpty())
        assertTrue(names("Wie heißt du mit Namen").isEmpty())
    }

    @Test fun compound_request_keeps_order() {
        assertEquals(listOf("device.battery", "device.storage"), names("Zeig mir Akku und Speicher"))
        assertEquals(listOf("device.storage", "device.battery"), names("Speicher und Akku bitte"))
    }

    @Test fun device_overview_expands_to_three_intents() {
        assertEquals(listOf("device.battery", "device.memory", "device.storage"), names("Gerätestatus"))
    }

    @Test fun device_info() {
        assertEquals(listOf("device.info"), names("Zeig mir die Geräteinformationen"))
    }

    @Test fun note_create_with_text() {
        val intents = recognizer.recognizeText("Neue Notiz: Milch kaufen")
        assertEquals("notes.create", intents.single().name)
        assertEquals("Milch kaufen", intents.single().params["title"])
    }

    @Test fun note_create_text_may_contain_question_words() {
        val intent = recognizer.recognizeText("Neue Notiz: Wie spät ist es").single()
        assertEquals("notes.create", intent.name)
        assertEquals("Wie spät ist es", intent.params["title"])
    }

    @Test fun note_create_without_text_has_no_title() {
        val intent = recognizer.recognizeText("Neue Notiz").single()
        assertEquals("notes.create", intent.name)
        assertTrue(intent.params.isEmpty())
    }

    @Test fun long_note_gets_short_title_and_full_content() {
        val longText = "a".repeat(120)
        val intent = recognizer.recognizeText("Notiz erstellen: $longText").single()
        assertEquals(longText, intent.params["content"])
        assertTrue(intent.params.getValue("title").length < longText.length)
    }

    @Test fun note_list() {
        assertEquals(listOf("notes.list"), names("Zeig mir meine Notizen"))
        assertEquals(listOf("notes.list"), names("Wie viele Notizen habe ich?"))
    }

    @Test fun note_search_extracts_query() {
        val intent = recognizer.recognizeText("Suche in meinen Notizen nach Milch").single()
        assertEquals("notes.search", intent.name)
        assertEquals("Milch", intent.params["query"])
    }

    @Test fun project_create_extracts_name() {
        val intent = recognizer.recognizeText("Lege ein neues Projekt Hausumbau an").single()
        assertEquals("projects.create", intent.name)
        assertEquals("Hausumbau", intent.params["name"])
    }

    @Test fun project_create_without_name_has_no_params() {
        val intent = recognizer.recognizeText("Lege ein neues Projekt an").single()
        assertEquals("projects.create", intent.name)
        assertTrue(intent.params.isEmpty())
    }

    @Test fun project_list() {
        assertEquals(listOf("projects.list"), names("Welche Projekte habe ich?"))
        assertEquals(listOf("projects.list"), names("Zeig mir meine Projekte"))
    }

    @Test fun open_tasks() {
        assertEquals(listOf("tasks.open"), names("Welche Aufgaben sind noch offen?"))
    }

    @Test fun task_with_project() {
        val intent = recognizer.recognizeText("Füge Aufgabe Fliesen bestellen zu Projekt Hausumbau hinzu").single()
        assertEquals("tasks.add", intent.name)
        assertEquals("Fliesen bestellen", intent.params["title"])
        assertEquals("Hausumbau", intent.params["project"])
    }

    @Test fun task_without_project_has_only_title() {
        val intent = recognizer.recognizeText("Neue Aufgabe: Fliesen bestellen").single()
        assertEquals("tasks.add", intent.name)
        assertEquals("Fliesen bestellen", intent.params["title"])
        assertTrue("project" !in intent.params)
    }

    @Test fun project_with_first_task() {
        val intent = recognizer.recognizeText("Lege Projekt Hausumbau an mit Aufgabe Fliesen bestellen").single()
        assertEquals("projects.create_with_task", intent.name)
        assertEquals("Hausumbau", intent.params["name"])
        assertEquals("Fliesen bestellen", intent.params["title"])
    }

    @Test fun weather_is_recognized_with_location() {
        val intent = recognizer.recognizeText("Wie wird das Wetter morgen in Köln?").single()
        assertEquals("weather.forecast", intent.name)
        assertEquals("Köln", intent.params["location"])
        assertEquals("morgen", intent.params["when"])
    }

    @Test fun web_search_is_recognized() {
        val intent = recognizer.recognizeText("Suche im Internet nach lokalen KI-Modellen").single()
        assertEquals("web.search", intent.name)
        assertEquals("lokalen KI-Modellen", intent.params["query"])
    }

    @Test fun political_news_question_is_web_research_with_the_full_question() {
        val intent = recognizer.recognizeText("Was ist aktuell politisch los?").single()
        assertEquals("web.search", intent.name)
        assertEquals("Was ist aktuell politisch los?", intent.params["query"])
    }

    @Test fun research_without_nach_passes_the_whole_sentence() {
        val intent = recognizer.recognizeText("Recherchiere aktuelle Entwicklungen in der KI.").single()
        assertEquals("web.search", intent.name)
        assertEquals("Recherchiere aktuelle Entwicklungen in der KI.", intent.params["query"])
    }

    @Test fun weather_with_aktuell_is_still_weather() {
        assertEquals("weather.forecast", recognizer.recognizeText("Wie ist das Wetter aktuell in Hamm?").single().name)
    }

    @Test fun help() {
        assertEquals(listOf("agent.help"), names("Hilfe"))
        assertEquals(listOf("agent.help"), names("Was kannst du?"))
    }

    @Test fun unknown_and_blank_input_yield_nothing() {
        assertTrue(names("").isEmpty())
        assertTrue(names("   ").isEmpty())
        assertTrue(names("asdf qwer").isEmpty())
    }

    @Test fun rule_intents_are_marked_as_rules() {
        val intent = recognizer.recognizeText("Akku").single()
        assertEquals(IntentSource.RULES, intent.source)
    }

    @Test fun greeting_triggers_the_daily_briefing() {
        assertEquals(listOf("daily.briefing"), names("Guten Morgen Nexus"))
        assertEquals(listOf("daily.briefing"), names("Moin"))
        assertEquals(listOf("daily.briefing"), names("Guten Morgen Nexus, was gibt's Neues?"))
        assertEquals(listOf("daily.briefing"), names("Was ist neu?"))
    }

    @Test fun greeting_with_another_request_keeps_the_other_request() {
        assertEquals("weather.forecast", recognizer.recognizeText("Guten Morgen, wie wird das Wetter morgen in Köln?").first().name)
    }

    @Test fun inbox_questions() {
        assertEquals(listOf("messages.new"), names("Welche Nachrichten hab ich?"))
        assertEquals(listOf("messages.new"), names("Habe ich neue Mails?"))
        assertEquals(listOf("messages.new"), names("Hab ich neue WhatsApp Nachrichten?"))
    }

    @Test fun sending_a_message_is_not_an_inbox_question() {
        assertEquals("whatsapp.send", recognizer.recognizeText("Neue Nachricht an Jason schreiben").first().name)
    }

    @Test fun news_headlines_stay_a_web_search() {
        assertEquals("web.search", recognizer.recognizeText("Was sind die aktuellen Nachrichten heute?").first().name)
    }
}
