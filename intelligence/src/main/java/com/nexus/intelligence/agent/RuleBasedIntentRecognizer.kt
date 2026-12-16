package com.nexus.intelligence.agent

/**
 * Regelbasierte Intent-Erkennung (deutsch) auf Wortebene.
 *
 * Statt starrer Komplettsatz-Regex wird die Eingabe in Wörter zerlegt und gegen Wortlisten
 * geprüft. Dadurch gibt es keine Teilstring-Fehltreffer (z. B. "Programm" löst nicht "RAM" aus),
 * und mehrere Absichten in einem Satz werden erkannt.
 *
 * Diese Klasse ist die zuverlässige Basis. Sie erfindet nichts: Was sie nicht erkennt, liefert
 * eine leere Liste.
 */
class RuleBasedIntentRecognizer : IntentRecognizer {

    override suspend fun recognize(input: String, context: AgentContext): List<Intent> =
        recognizeText(input)

    fun recognizeText(input: String): List<Intent> {
        val text = input.trim()
        if (text.isEmpty()) return emptyList()

        val originalTokens = text.split(NON_WORD).filter { it.isNotEmpty() }
        val tokens = originalTokens.map { it.lowercase() }
        val set = tokens.toSet()

        // 1. Hilfe
        if (set.any { it in HELP_WORDS } || (("was" in set) && ("kannst" in set) && ("du" in set))) {
            return listOf(rule("agent.help"))
        }

        val noteVerbs = verbsFor(tokens, NOTE_WORDS)
        val taskVerbs = verbsFor(tokens, TASK_WORDS)
        val projectVerbs = verbsFor(tokens, PROJECT_WORDS)

        // 2. Notizen
        if (noteVerbs != null) {
            if (noteVerbs.search) {
                val query = NOTE_SEARCH_QUERY.find(text)?.groupValues?.get(1)?.let { cleanup(it) }.orEmpty()
                return listOf(rule("notes.search", paramsOf("query" to query)))
            }
            if (noteVerbs.create) {
                val body = cleanBody(NOTE_TEXT.find(text)?.groupValues?.get(1).orEmpty())
                return listOf(rule("notes.create", noteParams(body)))
            }
            return listOf(rule("notes.list"))
        }

        // 3. Projekte und Aufgaben
        if (projectVerbs != null && taskVerbs != null && (projectVerbs.create || taskVerbs.create)) {
            val inProject = TASK_IN_PROJECT.find(text)
            if (inProject != null) {
                return listOf(
                    rule(
                        "tasks.add",
                        paramsOf(
                            "title" to cleanBody(inProject.groupValues[1]),
                            "project" to cleanBody(inProject.groupValues[2])
                        )
                    )
                )
            }
            val withTask = PROJECT_WITH_TASK.find(text)
            if (withTask != null) {
                return listOf(
                    rule(
                        "projects.create_with_task",
                        paramsOf(
                            "name" to cleanBody(withTask.groupValues[1]),
                            "title" to cleanBody(withTask.groupValues[2])
                        )
                    )
                )
            }
        }
        if (taskVerbs != null && taskVerbs.create) {
            val title = cleanBody(TASK_TEXT.find(text)?.groupValues?.get(1).orEmpty())
            return listOf(rule("tasks.add", paramsOf("title" to title)))
        }
        if (projectVerbs != null && projectVerbs.create && taskVerbs == null) {
            val name = cleanBody(PROJECT_NAME.find(text)?.groupValues?.get(1).orEmpty())
            return listOf(rule("projects.create", paramsOf("name" to name)))
        }
        if (taskVerbs != null) return listOf(rule("tasks.open"))
        if (projectVerbs != null) return listOf(rule("projects.list"))

        // 3b. Begrüßung und persönlicher Posteingang („Guten Morgen Nexus“, „Was gibt’s Neues?“, „Welche Nachrichten hab ich?“)
        val generic = tokens.all { it in GENERIC_WORDS }
        if (generic && (hasGreeting(tokens) || set.any { it in GENERIC_TRIGGER_WORDS })) {
            return listOf(rule("daily.briefing"))
        }
        if (isInboxQuestion(set)) return listOf(rule("messages.new"))

        // 4. Kleiderschrank, Outfit, Wetter, Bild, Browser/Internet
        val route = ROUTE.find(text)
        val routeOrigin = route?.groupValues?.get(1)?.let { cleanup(it) }.orEmpty()
        val routeDest = route?.groupValues?.get(2)?.let { cleanup(it) }.orEmpty()

        if (set.any { it in WARDROBE_WORDS } && set.none { it in OUTFIT_WORDS }) {
            return listOf(rule("clothing.list"))
        }
        if (set.any { it in OUTFIT_WORDS }) {
            val w = weatherParams(originalTokens, tokens)
            val dest = routeDest.ifBlank { w["location"].orEmpty() }
            return listOf(rule("outfit.recommend", paramsOf("origin" to routeOrigin, "destination" to dest, "when" to w["when"].orEmpty())))
        }
        if ("wetter" in set) {
            val w = weatherParams(originalTokens, tokens)
            val loc = routeDest.ifBlank { w["location"].orEmpty() }
            return listOf(rule("weather.forecast", paramsOf("location" to loc, "when" to w["when"].orEmpty())))
        }
        if (set.any { it in IMAGE_WORDS } && set.any { it in ANALYZE_WORDS }) {
            return listOf(rule("vision.analyze"))
        }
        val webSearch = set.any { it in WEB_WORDS } ||
            (set.any { it in SEARCH_WORDS } && set.any { it in INTERNET_WORDS })
        if (webSearch) {
            // Ohne „nach/über …“ („Recherchiere aktuelle Entwicklungen in der KI“) wird der ganze Satz übergeben;
            // der QueryPlanner im Browser-Modul entfernt Füllwörter.
            val query = WEB_QUERY.find(text)?.groupValues?.get(1)?.let { cleanup(it) }.orEmpty().ifBlank { text }
            return listOf(rule("web.search", paramsOf("query" to query)))
        }
        // Aktuelle Nachrichten-/Politikfragen („Was ist aktuell politisch los?“) sind Internetrecherche.
        val newsTopic = set.any { it.startsWith("politi") || it in NEWS_WORDS }
        val newsAsk = set.any { it in NEWS_ASK_WORDS }
        if (newsTopic && newsAsk) {
            return listOf(rule("web.search", paramsOf("query" to text)))
        }
        if ("brave" in set && set.any { it in OPEN_WORDS }) {
            return listOf(rule("browser.open"))
        }

        // 5. Gerät (mehrere Absichten möglich, in Reihenfolge der Nennung)
        val found = ArrayList<Pair<Int, String>>()
        val platzContext = set.any { it in PLATZ_CONTEXT }
        tokens.forEachIndexed { index, token ->
            when {
                token in BATTERY_WORDS -> found.add(index to "device.battery")
                token in MEMORY_WORDS -> found.add(index to "device.memory")
                token in STORAGE_WORDS -> found.add(index to "device.storage")
                token == "platz" && platzContext -> found.add(index to "device.storage")
                token in OVERVIEW_WORDS -> {
                    found.add(index to "device.battery")
                    found.add(index to "device.memory")
                    found.add(index to "device.storage")
                }
            }
        }
        if (found.isNotEmpty()) {
            return found.sortedBy { it.first }.map { it.second }.distinct().map { rule(it) }
        }
        val deviceInfo = set.any { it in DEVICE_INFO_WORDS } ||
            (set.any { it in DEVICE_NOUNS } && set.any { it in INFO_WORDS }) ||
            ("android" in set && "version" in set)
        if (deviceInfo) return listOf(rule("device.info"))

        if (set.any { it in DAILY_WORDS }) return listOf(rule("daily.briefing"))
        if (set.any { it in CAL_WORDS }) return listOf(rule("calendar.today"))
        if (set.any { it in TASK_PERSONAL_WORDS } && set.any { it in SHOW_WORDS }) return listOf(rule("tasks.list_open"))
        if (set.any { it in TASK_PERSONAL_WORDS } && set.any { it in STRONG_CREATE }) {
            val title = cleanBody(TASK_TEXT.find(text)?.groupValues?.get(1).orEmpty()).ifBlank { cleanup(text) }
            return listOf(rule("tasks.create", paramsOf("title" to title)))
        }
        if (set.any { it in MAIL_WORDS }) return listOf(rule("gmail.inbox"))
        if (set.any { it in MUSIC_WORDS }) return listOf(rule("music.library"))
        messageDraft(text)?.let { return it }
        if (set.any { it in WA_WORDS }) {
            val msg = MESSAGE_TEXT.find(text)?.groupValues?.get(1)?.trim().orEmpty()
            val name = CONTACT_NAME.find(text)?.groupValues?.get(1)?.trim().orEmpty()
            if (msg.isNotBlank()) return listOf(rule("whatsapp.send", paramsOf("name" to name, "message" to msg)))
            return listOf(rule("whatsapp.resolve", paramsOf("name" to name.ifBlank { cleanup(text) })))
        }
        if (set.any { it in REMIND_WORDS }) return listOf(rule("reminders.schedule", paramsOf("title" to "", "when" to "")))

        return emptyList()
    }

    // ---------------------------------------------------------------- Hilfsfunktionen

    private data class Verbs(val create: Boolean, val search: Boolean, val show: Boolean)

    /**
     * Liefert null, wenn kein Schlüsselwort der Kategorie vorkommt. Sonst werden die Verben im
     * "Kopf" des Satzes (bis zum Schlüsselwort) und in den zwei Wörtern danach ausgewertet.
     * Dadurch beeinflusst der Text einer Notiz ("Neue Notiz: Wie spät ...") die Erkennung nicht.
     */
    private fun verbsFor(tokens: List<String>, keywords: Set<String>): Verbs? {
        val index = tokens.indexOfFirst { it in keywords }
        if (index < 0) return null
        val head = tokens.subList(0, index + 1)
        val near = tokens.subList(0, minOf(tokens.size, index + 3))
        val show = head.any { it in SHOW_WORDS }
        val strong = near.any { it in STRONG_CREATE }
        val weak = head.any { it in WEAK_CREATE }
        return Verbs(
            create = strong || (weak && !show),
            search = near.any { it in SEARCH_WORDS },
            show = show
        )
    }

    private fun rule(name: String, params: Map<String, String> = emptyMap()) =
        Intent(name, params, RULE_CONFIDENCE, IntentSource.RULES)

    /**
     * „Nachricht an Jason schreiben“, „Schreib eine Nachricht an Jason: bin gleich da“. Ohne Messenger-Angabe wird WhatsApp
     * angenommen. Fehlen Empfänger oder Text, fragt der Planer nach; gesendet wird erst nach Bestätigung im Assistenten.
     */
    private fun messageDraft(text: String): List<Intent>? {
        val colon = text.indexOf(':')
        val head = if (colon >= 0) text.substring(0, colon) else text
        val tokens = head.split(NON_WORD).filter { it.isNotEmpty() }
        val lower = tokens.map { it.lowercase() }
        if (lower.none { it in MSG_NOUNS }) return null
        if (lower.none { it in SEND_VERBS } && colon < 0) return null
        val body = if (colon >= 0) text.substring(colon + 1).trim() else MSG_BODY.find(text)?.groupValues?.get(1)?.trim().orEmpty()
        val anIdx = lower.indexOf("an")
        if (anIdx < 0) {
            // „Nachricht schreiben“: Empfänger und Text werden erfragt
            return listOf(rule("whatsapp.send", paramsOf("name" to "", "message" to body)))
        }
        val name = ArrayList<String>()
        for (i in anIdx + 1 until tokens.size) {
            if (lower[i] in SEND_VERBS || lower[i] in MSG_STOP || name.size >= 3) break
            name.add(tokens[i])
        }
        val who = name.joinToString(" ").trim()
        if (who.isBlank()) return null
        return listOf(rule("whatsapp.send", paramsOf("name" to who, "message" to body)))
    }

    private fun hasGreeting(tokens: List<String>): Boolean {
        if (tokens.any { it in GREETING_WORDS }) return true
        val i = tokens.indexOf("guten")
        if (i >= 0 && i + 1 < tokens.size && tokens[i + 1] in GREETING_PARTS) return true
        return tokens.size <= 2 && tokens.first() == "morgen"
    }

    /**
     * „Welche Nachrichten hab ich?“, „Habe ich neue Mails?“ – nicht aber „Neue Nachricht an Jason“ (Senden)
     * und nicht „aktuelle Nachrichten“ (Nachrichtenlage im Internet).
     */
    private fun isInboxQuestion(set: Set<String>): Boolean {
        if (set.any { it in SEND_VERBS || it in STRONG_CREATE }) return false
        val fresh = set.any { it in FRESH_WORDS }
        val personal = set.any { it in PERSONAL_WORDS }
        if ("an" in set && !personal) return false
        val channel = set.any { it in INBOX_CHANNEL_WORDS }
        val ask = set.any { it in INBOX_ASK_WORDS }
        if (channel && (fresh || personal || ask)) return true
        val messages = set.any { it in INBOX_MESSAGE_WORDS }
        val newsy = set.any { (it in NEWS_ASK_WORDS && it != "neues") || it.startsWith("politi") }
        return messages && !newsy && (personal || fresh)
    }

    private fun paramsOf(vararg pairs: Pair<String, String>): Map<String, String> =
        pairs.filter { it.second.isNotBlank() }.toMap()

    private fun noteParams(body: String): Map<String, String> {
        if (body.isBlank()) return emptyMap()
        return if (body.length <= NOTE_TITLE_MAX) {
            mapOf("title" to body)
        } else {
            mapOf("title" to body.take(NOTE_TITLE_CUT).trimEnd() + "…", "content" to body)
        }
    }

    private fun weatherParams(original: List<String>, lower: List<String>): Map<String, String> {
        val prepIndex = lower.indexOfFirst { it in LOCATION_PREPOSITIONS }
        val location = if (prepIndex >= 0) {
            original.drop(prepIndex + 1)
                .takeWhile { it.lowercase() !in WEATHER_STOP_WORDS }
                .joinToString(" ")
        } else {
            ""
        }
        val whenWord = lower.firstOrNull { it in TIME_WORDS }.orEmpty()
        return paramsOf("location" to location, "when" to whenWord)
    }

    private fun cleanup(s: String): String = s.trim().trimEnd('?', '!', '.', ',', ';', ':').trim()

    /** Entfernt Füllwörter und Verben am Rand eines extrahierten Textes. Leer = nichts Brauchbares. */
    private fun cleanBody(raw: String): String {
        var s = raw.replace(LEADING_PUNCT, "")
        s = s.replace(LEADING_FIELD, "")
        s = s.replace(LEADING_VERB, "")
        s = s.replace(TRAILING_VERB, "")
        s = cleanup(s)
        return if (s.isBlank() || s.lowercase() in FILLER) "" else s
    }

    private companion object {
        const val RULE_CONFIDENCE = 0.9f
        const val NOTE_TITLE_MAX = 80
        const val NOTE_TITLE_CUT = 60

        val NON_WORD = Regex("[^\\p{L}\\p{N}]+")
        val MESSAGE_TEXT = Regex("(?i)(?:schreibe?|sende?|nachricht)\\s+(.+)$")
        val CONTACT_NAME = Regex("(?i)(?:an|für|fuer)\\s+([\\wÄÖÜäöüß\\- ]{2,40})")


        val HELP_WORDS = setOf("hilfe", "help", "hilf")

        val DAILY_WORDS = setOf("tagesübersicht", "tagesuebersicht", "tagesbriefing", "briefing", "tagesplan")
        val CAL_WORDS = setOf("kalender", "termine", "termin")
        val TASK_PERSONAL_WORDS = setOf("aufgabe", "aufgaben", "todo", "todos")
        val MAIL_WORDS = setOf("gmail", "emails", "e-mails", "mails", "inbox", "posteingang")
        val MUSIC_WORDS = setOf("musik", "playlist", "songs", "lieder", "rap")
        val WA_WORDS = setOf("whatsapp", "wa")
        val MSG_NOUNS = setOf("nachricht", "sms", "message")
        val SEND_VERBS = setOf(
            "schreib", "schreibe", "schreiben", "senden", "sende", "schick", "schicke", "schicken", "verschicken", "versende", "verfassen"
        )
        val MSG_STOP = setOf("dass", "und", "mit", "bitte", "jetzt", "mal", "text", "das")
        val MSG_BODY = Regex("(?i)\\b(?:dass|mit dem text|und sag(?:e)? (?:ihm|ihr)(?: dass)?)\\s+(.+)$")
        val GREETING_WORDS = setOf("moin", "moinsen", "hallo", "hi", "hey", "servus", "huhu")
        val GREETING_PARTS = setOf("morgen", "tag", "abend")
        val GENERIC_TRIGGER_WORDS = setOf("neu", "neues", "neuigkeiten", "los", "passiert", "liegt")
        val GENERIC_WORDS = GREETING_WORDS + GREETING_PARTS + GENERIC_TRIGGER_WORDS + setOf(
            "guten", "nexus", "was", "ist", "gibt", "es", "s", "bei", "mir", "so", "denn", "eigentlich",
            "noch", "heute", "und", "jetzt", "mal", "sonst", "bitte", "an"
        )
        val FRESH_WORDS = setOf("neu", "neue", "neues", "neuen", "ungelesen", "ungelesene", "ungelesenes", "verpasst", "verpasste")
        val PERSONAL_WORDS = setOf(
            "ich", "mir", "mich", "meine", "meinen", "meiner", "hab", "habe", "hatte", "bekommen",
            "eingegangen", "geschrieben", "gemeldet", "verpasst"
        )
        val INBOX_CHANNEL_WORDS = setOf(
            "whatsapp", "gmail", "mail", "mails", "email", "emails", "inbox", "posteingang", "sms",
            "benachrichtigungen", "mitteilungen"
        )
        val INBOX_MESSAGE_WORDS = setOf("nachricht", "nachrichten")
        val INBOX_ASK_WORDS = setOf("welche", "welchen", "gibt", "hab", "habe", "wer", "hat")
        val REMIND_WORDS = setOf("erinnerung", "erinnerungen", "erinnere")
        val NOTE_WORDS = setOf("notiz", "notizen")
        val TASK_WORDS = setOf("aufgabe", "aufgaben", "task", "tasks", "todo", "todos")
        val PROJECT_WORDS = setOf("projekt", "projekte", "projekten", "projektes")

        val STRONG_CREATE = setOf(
            "erstelle", "erstellen", "erstell", "anlegen", "anlege", "lege", "leg",
            "schreibe", "schreib", "speichere", "notiere", "notier",
            "hinzufügen", "hinzufuegen", "füge", "fuege", "hinzu"
        )
        val WEAK_CREATE = setOf("neue", "neu", "neues", "neuen", "neuer")
        val SHOW_WORDS = setOf(
            "zeig", "zeige", "zeigen", "zeigt", "liste", "anzeigen", "welche", "wie", "viele", "was", "gibt"
        )
        val SEARCH_WORDS = setOf("suche", "suchen", "such", "finde", "finden", "durchsuche", "durchsuchen")

        val WEB_WORDS = setOf("recherchiere", "recherchieren", "google", "internetsuche")
        val INTERNET_WORDS = setOf("internet", "web", "online")
        val NEWS_WORDS = setOf("nachrichten", "news", "neuigkeiten", "schlagzeilen")
        val NEWS_ASK_WORDS = setOf(
            "aktuell", "aktuelle", "aktuellen", "aktuelles", "neues", "neuste", "neueste", "heute", "passiert", "los"
        )
        val WARDROBE_WORDS = setOf("kleiderschrank", "garderobe")
        val IMAGE_WORDS = setOf("bild", "bilder", "foto", "fotos")
        val ANALYZE_WORDS = setOf("analysiere", "analysieren", "erkenne", "erkennen", "untersuche", "beschreibe")
        val OPEN_WORDS = setOf("öffne", "öffnen", "starte", "starten", "oeffne")
        val ROUTE = Regex(
            """(?i)\bvon\s+(.+?)\s+nach\s+([^,.;!?]+?)(?=\s+(?:und|prüfe|pruefe|sag|stell|welche|was|wie|mit|um|am|morgen|heute|fahren|fahre|reisen|reise|gehen|fliegen)\b|[,.;!?]|$)"""
        )
        val OUTFIT_WORDS = setOf(
            "kleidung", "kleidungskombination", "kleidungskombinationen", "outfit", "outfits", "anziehen", "klamotten"
        )

        val BATTERY_WORDS = setOf("akku", "akkus", "akkustand", "akkuladung", "batterie", "batteriestand", "ladestand")
        val MEMORY_WORDS = setOf("ram", "arbeitsspeicher", "hauptspeicher")
        val STORAGE_WORDS = setOf("speicher", "speicherplatz", "storage", "festplatte")
        val PLATZ_CONTEXT = setOf("frei", "noch", "viel", "viele")
        val OVERVIEW_WORDS = setOf(
            "gerätestatus", "geraetestatus", "systemstatus",
            "geräteübersicht", "geraeteuebersicht", "systemübersicht"
        )
        val DEVICE_INFO_WORDS = setOf("geräteinfo", "geräteinfos", "geräteinformationen", "deviceinfo")
        val DEVICE_NOUNS = setOf("gerät", "geraet", "handy", "smartphone", "telefon")
        val INFO_WORDS = setOf("info", "infos", "informationen", "modell", "version", "daten", "details")

        val LOCATION_PREPOSITIONS = setOf("in", "für", "fuer", "bei")
        val TIME_WORDS = setOf("heute", "morgen", "übermorgen", "uebermorgen", "jetzt", "gerade", "aktuell")
        val WEATHER_STOP_WORDS = TIME_WORDS + setOf("am", "um", "ab", "bis", "wird", "ist", "und")

        val FILLER = setOf("an", "ein", "eine", "einen", "neu", "neue", "neues", "neuen", "hinzu", "bitte", "mal")

        val NOTE_SEARCH_QUERY = Regex("""(?i)(?:^|\s)nach\s+(.+)$""")
        val WEB_QUERY = Regex("""(?i)(?:^|\s)(?:nach|über|ueber)\s+(.+)$""")
        val NOTE_TEXT = Regex("""(?i)notiz\w*+\s*(.+)$""")
        val TASK_TEXT = Regex("""(?i)aufgabe\w*+\s*(.+)$""")
        val PROJECT_NAME = Regex("""(?i)projekt\w*+\s*(?:namens\s+|mit\s+dem\s+namen\s+|names\s+)?(.+)$""")
        val TASK_IN_PROJECT = Regex(
            """(?i)aufgabe\w*+\s*[:\-]?\s*(.+?)\s+(?:zu|in|im|für|fuer|bei|zum)\s+(?:dem\s+|das\s+)?projekt\w*+\s+(.+?)(?:\s+hinzu(?:fügen|fuegen)?)?\s*$"""
        )
        val PROJECT_WITH_TASK = Regex(
            """(?i)projekt\w*+\s*[:\-]?\s*(?:namens\s+|mit\s+dem\s+namen\s+)?(.+?)\s+(?:an\s+)?(?:mit|und)\s+(?:der\s+|einer\s+|eine\s+)?(?:ersten\s+|erste\s+)?aufgabe\w*+\s*[:\-]?\s*(.+)$"""
        )

        val LEADING_PUNCT = Regex("^[\\s:\\-]+")
        val LEADING_FIELD = Regex("""(?i)^(?:mit\s+(?:dem\s+)?)?(?:titel|inhalt|text|namen)\s*[:\-]?\s*""")
        val LEADING_VERB = Regex("""(?i)^(?:an|hinzu|hinzufügen|hinzufuegen|erstellen|anlegen)(?:\s*[:\-]\s*|\s+|$)""")
        val TRAILING_VERB = Regex("""(?i)\s+(?:an|hinzu|hinzufügen|hinzufuegen)\s*[?!.]*$""")
    }
}
